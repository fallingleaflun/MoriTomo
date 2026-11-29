package dev.moritomo.dictionary.data.sync

import android.util.Base64
import dev.moritomo.dictionary.data.database.SyncEventEntity
import dev.moritomo.dictionary.data.database.VocabularyEntity
import dev.moritomo.dictionary.data.database.MoriTomoDatabase
import dev.moritomo.dictionary.data.settings.GitHubConfig
import dev.moritomo.dictionary.data.settings.SettingsRepository
import dev.moritomo.dictionary.data.vocabulary.VocabularyRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder

@Serializable
data class SyncEnvelope(
    @SerialName("schemaVersion") val schemaVersion: Int = 1,
    @SerialName("opId") val opId: String,
    @SerialName("deviceId") val deviceId: String,
    @SerialName("entityId") val entityId: String,
    @SerialName("hlc") val hlc: String,
    @SerialName("deleted") val deleted: Boolean,
    @SerialName("patch") val patch: JsonObject,
)

sealed interface SyncResult {
    data class Success(val uploadedEvents: Int, val remoteEvents: Int) : SyncResult
    data object NoChanges : SyncResult
    data class Failed(val message: String) : SyncResult
}

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Running : SyncStatus
    data class Complete(val message: String, val successful: Boolean) : SyncStatus
}

class GitHubSyncService(
    private val httpClient: HttpClient,
    private val database: MoriTomoDatabase,
    private val vocabularyRepository: VocabularyRepository,
    private val settingsRepository: SettingsRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = status.asStateFlow()

    suspend fun syncNow(): SyncResult {
        status.value = SyncStatus.Running
        val result = runCatching { executeSync() }
            .getOrElse { error ->
                SyncResult.Failed(friendlyError(error))
            }
        status.value = SyncStatus.Complete(
            message = when (result) {
                is SyncResult.Success -> "同步完成：本地 ${result.uploadedEvents} 条，远端 ${result.remoteEvents} 条"
                SyncResult.NoChanges -> "生词本已是最新状态"
                is SyncResult.Failed -> result.message
            },
            successful = result !is SyncResult.Failed,
        )
        return result
    }

    private suspend fun executeSync(): SyncResult {
        val config = settingsRepository.getGitHubConfig()
        if (!config.isConfigured) return SyncResult.Failed("请先配置 GitHub 仓库和 PAT")
        validateGitHubConfig(config)

        val localEvents = database.syncEventDao().getAll().map(::toEnvelope)
        val remoteFiles = listRemoteDeviceFiles(config)
        val remoteEvents = remoteFiles.flatMap { fetchRemoteEvents(config, it.path) }
        val allEvents = (remoteEvents + localEvents)
            .distinctBy { it.opId }
            .sortedWith(compareBy<SyncEnvelope> { it.hlc }.thenBy { it.opId })
        val merged = SyncMerger.merge(allEvents)
        vocabularyRepository.replaceFromSync(merged.active, merged.deletedIds)

        if (localEvents.isEmpty()) {
            return if (remoteEvents.isEmpty()) SyncResult.NoChanges
            else SyncResult.Success(uploadedEvents = 0, remoteEvents = remoteEvents.size)
        }
        val uploaded = uploadWithRetry(config, localEvents)
        if (!uploaded) return SyncResult.Failed("GitHub 并发冲突，请稍后重试")
        return if (remoteEvents.isEmpty() && localEvents.isEmpty()) {
            SyncResult.NoChanges
        } else {
            SyncResult.Success(uploadedEvents = localEvents.size, remoteEvents = remoteEvents.size)
        }
    }

    private suspend fun listRemoteDeviceFiles(config: GitHubConfig): List<GitHubContent> {
        val response = httpClient.get(
            "${apiBase(config)}/contents/moritomo/vocabulary/v1/devices?ref=${encode(config.branch)}",
        ) {
            githubHeaders(config)
        }
        if (response.status == HttpStatusCode.NotFound) return emptyList()
        if (response.status.value !in 200..299) {
            throw IllegalStateException("读取 GitHub 目录失败：HTTP ${response.status.value}")
        }
        return json.decodeFromString<List<GitHubContent>>(response.bodyAsText())
            .filter { it.type == "file" && it.name.endsWith(".jsonl") }
    }

    private suspend fun fetchRemoteEvents(config: GitHubConfig, path: String): List<SyncEnvelope> {
        val response = httpClient.get(
            "${apiBase(config)}/contents/${path}?ref=${encode(config.branch)}",
        ) {
            githubHeaders(config)
        }
        if (response.status == HttpStatusCode.NotFound) return emptyList()
        if (response.status.value !in 200..299) {
            throw IllegalStateException("读取 GitHub 日志失败：HTTP ${response.status.value}")
        }
        val file = json.decodeFromString<GitHubContent>(response.bodyAsText())
        val encoded = file.content?.replace("\n", "") ?: return emptyList()
        val raw = String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                runCatching { json.decodeFromString<SyncEnvelope>(line) }.getOrNull()
            }
            .filter { it.schemaVersion == 1 }
            .toList()
    }

    private suspend fun uploadWithRetry(config: GitHubConfig, events: List<SyncEnvelope>): Boolean {
        val deviceId = settingsRepository.deviceId()
        val path = "moritomo/vocabulary/v1/devices/$deviceId.jsonl"
        val body = events.joinToString("\n", postfix = "\n") { json.encodeToString(it) }
        repeat(3) { attempt ->
            if (attempt > 0) delay(500L * attempt)
            val existing = getFile(config, path)
            val request = GitHubPutRequest(
                message = "chore(sync): 同步生词本变更（${events.size} 条）",
                content = Base64.encodeToString(body.toByteArray(Charsets.UTF_8), Base64.NO_WRAP),
                branch = config.branch,
                sha = existing?.sha,
            )
            val response = httpClient.put("${apiBase(config)}/contents/$path") {
                githubHeaders(config)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(request))
            }
            if (response.status.value in 200..299) return true
            if (response.status.value != 409 && response.status.value != 422) {
                throw IllegalStateException("写入 GitHub 失败：HTTP ${response.status.value}")
            }
        }
        return false
    }

    private suspend fun getFile(config: GitHubConfig, path: String): GitHubContent? {
        val response = httpClient.get(
            "${apiBase(config)}/contents/$path?ref=${encode(config.branch)}",
        ) {
            githubHeaders(config)
        }
        return when (response.status) {
            HttpStatusCode.NotFound -> null
            HttpStatusCode.OK -> json.decodeFromString<GitHubContent>(response.bodyAsText())
            else -> throw IllegalStateException("读取 GitHub 文件失败：HTTP ${response.status.value}")
        }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.githubHeaders(config: GitHubConfig) {
        header("Authorization", "Bearer ${config.token}")
        header("Accept", "application/vnd.github+json")
        header("X-GitHub-Api-Version", "2022-11-28")
        header("User-Agent", "MoriTomo-Android")
    }

    private fun apiBase(config: GitHubConfig): String =
        "https://api.github.com/repos/${encode(config.owner)}/${encode(config.repo)}"

    private fun validateGitHubConfig(config: GitHubConfig) {
        val valid = Regex("[A-Za-z0-9_.-]+")
        require(valid.matches(config.owner)) { "GitHub owner 格式无效" }
        require(valid.matches(config.repo)) { "GitHub repo 格式无效" }
        require(config.branch.isNotBlank() && !config.branch.contains("..")) { "GitHub branch 格式无效" }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun toEnvelope(entity: SyncEventEntity) = SyncEnvelope(
        opId = entity.opId,
        deviceId = entity.deviceId,
        entityId = entity.entityId,
        hlc = entity.hlc,
        deleted = entity.deleted,
        patch = json.parseToJsonElement(entity.patchJson) as JsonObject,
    )

    private fun friendlyError(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("401") -> "GitHub PAT 无效或已经过期"
            message.contains("403") -> "GitHub 权限或速率限制导致失败"
            message.contains("409") || message.contains("422") -> "GitHub 并发冲突，请稍后重试"
            else -> "GitHub 同步失败：${message.take(240)}"
        }
    }

}

@Serializable
private data class GitHubContent(
    val name: String = "",
    val path: String,
    val sha: String = "",
    val type: String = "",
    val content: String? = null,
)

@Serializable
private data class GitHubPutRequest(
    val message: String,
    val content: String,
    val branch: String,
    val sha: String? = null,
)
