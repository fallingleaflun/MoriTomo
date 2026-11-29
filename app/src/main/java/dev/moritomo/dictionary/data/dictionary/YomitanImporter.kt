package dev.moritomo.dictionary.data.dictionary

import android.content.Context
import android.net.Uri
import dev.moritomo.dictionary.data.database.MoriTomoDatabase
import dev.moritomo.dictionary.data.database.UserDictionaryEntity
import dev.moritomo.dictionary.data.database.UserEntryEntity
import dev.moritomo.dictionary.data.database.UserSenseEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

data class YomitanImportResult(
    val dictionaryId: String,
    val title: String,
    val entryCount: Int,
)

class YomitanImporter(
    private val context: Context,
    private val database: MoriTomoDatabase,
) {
    suspend fun import(uri: Uri): YomitanImportResult = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri).use { raw ->
                requireNotNull(raw) { "无法打开 Yomitan 词典文件" }
                parseZip(raw)
            }
        } catch (error: Throwable) {
            cleanupIncompleteImports()
            throw error
        }
    }

    private suspend fun parseZip(input: InputStream): YomitanImportResult {
        val dictionaryId = UUID.randomUUID().toString()
        var title = "Yomitan 用户词典"
        var revision = ""
        var totalEntries = 0
        val zip = ZipInputStream(input.buffered())
        var entry = zip.nextEntry
        while (entry != null) {
            if (entry.isDirectory) {
                entry = zip.nextEntry
                continue
            }
            val name = entry.name.substringAfterLast('/')
            when {
                name == "index.json" -> {
                    val index = JSONObject(readEntry(zip, MAX_SINGLE_FILE_BYTES))
                    title = index.optString("title").ifBlank { title }
                    revision = index.optString("revision")
                }
                name.startsWith("term_bank_") && name.endsWith(".json") -> {
                    val array = JSONArray(readEntry(zip, MAX_SINGLE_FILE_BYTES))
                    val imported = importTermBank(dictionaryId, array)
                    totalEntries += imported
                }
            }
            zip.closeEntry()
            entry = zip.nextEntry
        }
        require(totalEntries > 0) { "词典中没有可导入的文本词条" }
        database.userDictionaryDao().insertDictionary(
            UserDictionaryEntity(
                id = dictionaryId,
                title = title,
                revision = revision,
                enabled = true,
                entryCount = totalEntries,
                importedAt = System.currentTimeMillis(),
            ),
        )
        return YomitanImportResult(dictionaryId, title, totalEntries)
    }

    private suspend fun importTermBank(dictionaryId: String, array: JSONArray): Int {
        val entries = mutableListOf<UserEntryEntity>()
        val senses = mutableListOf<UserSenseEntity>()
        for (index in 0 until array.length()) {
            val row = array.optJSONArray(index) ?: continue
            val headword = row.optString(0)
            if (headword.isBlank()) continue
            val reading = row.optString(1).ifBlank { headword }
            val tags = listOfNotNull(
                row.optString(2).takeIf { it.isNotBlank() },
                row.optString(3).takeIf { it.isNotBlank() },
                row.optString(7).takeIf { it.isNotBlank() },
            ).joinToString(" ")
            val score = row.optInt(4, 1)
            val fifth = row.opt(5)
            val definitions = if (fifth is JSONArray) {
                extractDefinitions(fifth)
            } else {
                buildList {
                    for (glossaryIndex in 5 until row.length()) {
                        addAll(extractDefinitions(row.opt(glossaryIndex)))
                    }
                }.distinct()
            }
            if (definitions.isEmpty()) continue
            val entryId = "y:$dictionaryId:$index"
            entries += UserEntryEntity(
                id = entryId,
                dictionaryId = dictionaryId,
                headword = headword,
                reading = reading,
                normalizedHeadword = SearchNormalizer.normalize(headword),
                normalizedReading = SearchNormalizer.normalize(reading),
                tags = tags,
                score = score,
            )
            definitions.take(12).forEachIndexed { senseIndex, definition ->
                senses += UserSenseEntity(
                    id = "ys:$dictionaryId:$index:$senseIndex",
                    entryId = entryId,
                    definition = definition,
                    orderIndex = senseIndex,
                )
            }
        }
        entries.chunked(500).forEach { database.userDictionaryDao().insertEntries(it) }
        senses.chunked(1_000).forEach { database.userDictionaryDao().insertSenses(it) }
        return entries.size
    }

    private fun extractDefinitions(value: Any?): List<String> {
        val result = mutableListOf<String>()
        when (value) {
            is String -> if (value.isNotBlank()) result += value.trim()
            is JSONArray -> {
                for (index in 0 until value.length()) result += extractDefinitions(value.opt(index))
            }
            is JSONObject -> {
                when (value.optString("type")) {
                    "text" -> extractDefinitions(value.opt("text")).forEach(result::add)
                    "structured-content" -> extractStructuredText(value.opt("content")).forEach(result::add)
                    "image" -> Unit
                    else -> Unit
                }
            }
        }
        return result.distinct()
    }

    private fun extractStructuredText(value: Any?): List<String> {
        val result = mutableListOf<String>()
        when (value) {
            is String -> if (value.isNotBlank()) result += value.trim()
            is JSONArray -> for (index in 0 until value.length()) result += extractStructuredText(value.opt(index))
            is JSONObject -> {
                if (!value.optString("text").isNullOrBlank()) result += value.optString("text").trim()
                extractStructuredText(value.opt("content")).forEach(result::add)
            }
        }
        return result.filter { it.isNotBlank() }
    }

    private fun readEntry(input: InputStream, maxBytes: Int): String {
        val buffer = ByteArray(16 * 1024)
        val output = java.io.ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            require(total <= maxBytes) { "Yomitan 词典内部文件过大" }
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private suspend fun cleanupIncompleteImports() {
        val dao = database.userDictionaryDao()
        val known = dao.getDictionaryIds().toSet()
        database.query(
            "SELECT DISTINCT dictionaryId FROM user_entries",
            emptyArray(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                if (id !in known) {
                    dao.deleteSenses(id)
                    dao.deleteEntries(id)
                }
            }
        }
    }

    private companion object {
        const val MAX_SINGLE_FILE_BYTES = 128 * 1024 * 1024
    }
}
