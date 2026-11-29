package dev.moritomo.dictionary.data.dictionary

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import dev.moritomo.dictionary.domain.model.PackInfo
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

@Serializable
data class PackCatalog(
    @SerialName("schemaVersion") val schemaVersion: Int,
    @SerialName("packId") val packId: String,
    @SerialName("packVersion") val packVersion: String,
    @SerialName("title") val title: String,
    @SerialName("url") val url: String,
    @SerialName("sha256") val sha256: String,
    @SerialName("size") val size: Long = 0,
    @SerialName("bundledParts") val bundledParts: Int = 1,
)

data class InstalledPack(
    val info: PackInfo,
    val databaseFile: File,
)

sealed interface PackState {
    data object Loading : PackState
    data object Installing : PackState
    data class Ready(val pack: InstalledPack) : PackState
    data class Failed(val message: String) : PackState
}

class PackManager(
    private val context: Context,
    private val httpClient: HttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val root = File(context.filesDir, "dictionaries")
    private val fullDirectory = File(root, "full")
    private val seedDirectory = File(root, "seed")
    private val preferences = context.getSharedPreferences("dictionary-pack", Context.MODE_PRIVATE)
    private val state = MutableStateFlow<PackState>(PackState.Loading)
    val packState: StateFlow<PackState> = state.asStateFlow()
    private var lastReady: InstalledPack? = null
    private val initializationMutex = Mutex()

    suspend fun initialize() = initializationMutex.withLock {
        val ready = state.value as? PackState.Ready
        if (ready?.pack?.databaseFile?.exists() == true) return@withLock
        withContext(Dispatchers.IO) {
            try {
            root.mkdirs()
            fullDirectory.mkdirs()
            seedDirectory.mkdirs()
            val newestFull = fullDirectory.listFiles()
                ?.filter { it.extension == "sqlite" }
                ?.maxByOrNull { it.lastModified() }
            val bundledCatalog = runCatching { readBundledCatalog() }.getOrNull()
            val bundledMarker = preferences.getString(BUNDLED_VERSION_KEY, null)
            val installed = newestFull?.let { runCatching { openInstalled(it, isSeed = false) }.getOrNull() }
            if (installed != null && (bundledCatalog == null || bundledMarker == bundledCatalog.packVersion)) {
                setReady(installed)
                return@withContext
            }
            installBundledCore(bundledCatalog)?.let {
                bundledCatalog?.let { catalog ->
                    preferences.edit().putString(BUNDLED_VERSION_KEY, catalog.packVersion).apply()
                }
                setReady(it)
                return@withContext
            }
            if (installed != null) {
                setReady(installed)
                return@withContext
            }
            val seedFile = File(seedDirectory, "mori-seed-v1.sqlite")
            if (!seedFile.exists() || seedFile.length() == 0L) {
                val temp = File(seedDirectory, "${seedFile.name}.tmp")
                copyStream(context.assets.open("seed/mori-seed-v1.sqlite"), temp)
                temp.renameTo(seedFile)
            }
            setReady(openInstalled(seedFile, isSeed = true))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                state.value = PackState.Failed(error.message ?: "无法加载词典包")
            }
        }
    }

    private fun installBundledCore(catalog: PackCatalog?): InstalledPack? {
        val gzipTemp = File(fullDirectory, "bundled-core.pack.tmp")
        val databaseTemp = File(fullDirectory, "bundled-core.sqlite.tmp")
        return try {
            val parts = catalog?.bundledParts?.coerceAtLeast(1) ?: 1
            FileOutputStream(gzipTemp).use { output ->
                for (part in 1..parts) {
                    val assetName = if (parts == 1) {
                        "packs/mori-core-v1.pack"
                    } else {
                        "packs/mori-core-v1.pack.${part.toString().padStart(3, '0')}"
                    }
                    context.assets.open(assetName).use { input -> input.copyTo(output) }
                }
            }
            copyPossiblyGzip(FileInputStream(gzipTemp), databaseTemp)
            val info = readPackInfo(databaseTemp, isSeed = false)
            val target = File(fullDirectory, "${info.packId}-${info.version}.sqlite")
            if (target.exists()) target.delete()
            check(databaseTemp.renameTo(target)) { "无法安装内置完整词典" }
            cleanOldPacks(target)
            InstalledPack(info, target)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            null
        } finally {
            gzipTemp.delete()
            databaseTemp.delete()
        }
    }

    suspend fun importFromUri(uri: Uri) = withContext(Dispatchers.IO) {
        state.value = PackState.Installing
        val temp = File(fullDirectory, "import-${System.currentTimeMillis()}.tmp")
        try {
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "无法读取所选文件" }
                copyPossiblyGzip(input, temp)
            }
            installPrepared(temp)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            temp.delete()
            state.value = restoreOrFailed(error.message ?: "词典包导入失败")
            throw error
        }
    }

    suspend fun installFromCatalog(catalogUrl: String) = withContext(Dispatchers.IO) {
        state.value = PackState.Installing
        val temp = File(fullDirectory, "download-${System.currentTimeMillis()}.tmp")
        try {
            require(catalogUrl.startsWith("https://")) { "词典目录地址必须使用 HTTPS" }
            val catalog = json.decodeFromString<PackCatalog>(httpClient.get(catalogUrl).bodyAsText())
            require(catalog.schemaVersion == 1) { "不支持的词典目录版本" }
            val packUrl = URI(catalogUrl).resolve(catalog.url).toString()
            require(packUrl.startsWith("https://")) { "词典包地址必须使用 HTTPS" }
            val response = httpClient.get(packUrl)
            require(response.status.value in 200..299) {
                "词典包下载失败：HTTP ${response.status.value}"
            }
            val bytes = response.body<ByteArray>()
            val actualHash = sha256(bytes)
            require(actualHash.equals(catalog.sha256, ignoreCase = true)) {
                "词典包校验失败，下载文件可能不完整"
            }
            temp.writeBytes(bytes)
            val databaseTemp = File(fullDirectory, "download-${System.currentTimeMillis()}.sqlite")
            try {
                copyPossiblyGzip(FileInputStream(temp), databaseTemp)
                installPrepared(databaseTemp, preferredName = "${catalog.packId}-${catalog.packVersion}.sqlite")
            } finally {
                temp.delete()
                if (databaseTemp.exists()) databaseTemp.delete()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            temp.delete()
            state.value = restoreOrFailed(error.message ?: "词典包下载失败")
            throw error
        }
    }

    fun activePack(): InstalledPack? = (state.value as? PackState.Ready)?.pack

    private fun installPrepared(temp: File, preferredName: String? = null) {
        val info = readPackInfo(temp, isSeed = false)
        val safeName = preferredName?.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(
            fullDirectory,
            safeName ?: "${info.packId}-${info.version}-${System.currentTimeMillis()}.sqlite",
        )
        if (target.exists()) target.delete()
        check(temp.renameTo(target)) { "无法安装词典包" }
        cleanOldPacks(target)
        setReady(InstalledPack(info, target))
    }

    private fun openInstalled(file: File, isSeed: Boolean): InstalledPack {
        val info = readPackInfo(file, isSeed)
        return InstalledPack(info, file)
    }

    private fun readPackInfo(file: File, isSeed: Boolean): PackInfo {
        val database = SQLiteDatabase.openDatabase(
            file.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
        try {
            val values = mutableMapOf<String, String>()
            database.rawQuery("SELECT key, value FROM meta", null).use { cursor ->
                while (cursor.moveToNext()) values[cursor.getString(0)] = cursor.getString(1)
            }
            require(values["schema_version"] == "1") { "词典包结构版本不兼容" }
            return PackInfo(
                packId = values["pack_id"] ?: "unknown",
                version = values["pack_version"] ?: "unknown",
                title = values["title"] ?: "MoriTomo Dictionary",
                entryCount = values["entry_count"]?.toLongOrNull() ?: 0,
                senseCount = values["sense_count"]?.toLongOrNull() ?: 0,
                exampleCount = values["example_count"]?.toLongOrNull() ?: 0,
                kanjiCount = values["kanji_count"]?.toLongOrNull() ?: 0,
                isSeed = isSeed || values["pack_id"] == "mori-seed",
            )
        } finally {
            database.close()
        }
    }

    private fun copyPossiblyGzip(input: InputStream, output: File) {
        val buffered = input.buffered()
        buffered.mark(2)
        val first = buffered.read()
        val second = buffered.read()
        buffered.reset()
        val source = if (first == 0x1f && second == 0x8b) GZIPInputStream(buffered) else buffered
        source.use { inputStream ->
            FileOutputStream(output).use { outputStream -> inputStream.copyTo(outputStream) }
        }
    }

    private fun copyStream(input: InputStream, output: File) {
        input.buffered().use { source ->
            FileOutputStream(output).use { file -> source.copyTo(file) }
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun readBundledCatalog(): PackCatalog =
        json.decodeFromString(
            context.assets.open("packs/mori-core-v1.manifest.json")
                .bufferedReader()
                .use { it.readText() },
        )

    private fun cleanOldPacks(active: File) {
        fullDirectory.listFiles()
            ?.filter { it != active && (it.extension == "sqlite" || it.name.endsWith(".tmp")) }
            ?.forEach { it.delete() }
    }

    private fun restoreOrFailed(message: String): PackState {
        return lastReady?.let(PackState::Ready) ?: PackState.Failed(message)
    }

    private fun setReady(pack: InstalledPack) {
        lastReady = pack
        state.value = PackState.Ready(pack)
    }

    private companion object {
        const val BUNDLED_VERSION_KEY = "installed_bundled_version"
    }
}

