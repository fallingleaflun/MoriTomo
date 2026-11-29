package dev.moritomo.dictionary.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.moritomo.dictionary.data.security.SecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.settingsDataStore by preferencesDataStore(name = "moritomo-settings")

data class LlmConfig(
    val baseUrl: String,
    val model: String,
    val apiKey: String,
    val headersJson: String,
    val systemPrompt: String,
    val reasoningEffort: String = "",
) {
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && model.isNotBlank()
}

data class GitHubConfig(
    val owner: String,
    val repo: String,
    val branch: String,
    val token: String,
) {
    val isConfigured: Boolean
        get() = owner.isNotBlank() && repo.isNotBlank() && token.isNotBlank()
}

data class AppSettings(
    val llmBaseUrl: String,
    val llmModel: String,
    val llmSystemPrompt: String,
    val llmReasoningEffort: String,
    val llmHeadersJson: String,
    val llmHasKey: Boolean,
    val githubOwner: String,
    val githubRepo: String,
    val githubBranch: String,
    val githubHasToken: Boolean,
    val catalogUrl: String,
)

class SettingsRepository(
    private val context: Context,
    private val secretStore: SecretStore,
) {
    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { preferences ->
        AppSettings(
            llmBaseUrl = preferences[LLM_BASE_URL].orEmpty(),
            llmModel = preferences[LLM_MODEL].orEmpty(),
            llmSystemPrompt = preferences[LLM_SYSTEM_PROMPT].orEmpty(),
            llmReasoningEffort = preferences[LLM_REASONING_EFFORT].orEmpty(),
            llmHeadersJson = preferences[LLM_HEADERS].orEmpty(),
            llmHasKey = !preferences[LLM_KEY].isNullOrBlank(),
            githubOwner = preferences[GITHUB_OWNER].orEmpty(),
            githubRepo = preferences[GITHUB_REPO].orEmpty(),
            githubBranch = preferences[GITHUB_BRANCH] ?: "main",
            githubHasToken = !preferences[GITHUB_TOKEN].isNullOrBlank(),
            catalogUrl = preferences[CATALOG_URL].orEmpty(),
        )
    }

    suspend fun getLlmConfig(): LlmConfig {
        val preferences = context.settingsDataStore.data.first()
        val encryptedKey = preferences[LLM_KEY]
        return LlmConfig(
            baseUrl = preferences[LLM_BASE_URL].orEmpty(),
            model = preferences[LLM_MODEL].orEmpty(),
            apiKey = encryptedKey?.let(secretStore::decrypt).orEmpty(),
            headersJson = preferences[LLM_HEADERS].orEmpty(),
            systemPrompt = preferences[LLM_SYSTEM_PROMPT].orEmpty(),
            reasoningEffort = preferences[LLM_REASONING_EFFORT].orEmpty(),
        )
    }

    suspend fun saveLlmConfig(config: LlmConfig) {
        context.settingsDataStore.edit { preferences ->
            preferences[LLM_BASE_URL] = normalizeBaseUrl(config.baseUrl)
            preferences[LLM_MODEL] = config.model.trim()
            preferences[LLM_SYSTEM_PROMPT] = config.systemPrompt.trim()
            preferences[LLM_REASONING_EFFORT] = config.reasoningEffort.trim().take(64)
            preferences[LLM_HEADERS] = config.headersJson.trim()
            if (config.apiKey.isNotBlank()) {
                preferences[LLM_KEY] = secretStore.encrypt(config.apiKey.trim())
            }
        }
    }

    suspend fun clearLlmKey() {
        context.settingsDataStore.edit { it.remove(LLM_KEY) }
    }

    suspend fun getGitHubConfig(): GitHubConfig {
        val preferences = context.settingsDataStore.data.first()
        val encryptedToken = preferences[GITHUB_TOKEN]
        return GitHubConfig(
            owner = preferences[GITHUB_OWNER].orEmpty(),
            repo = preferences[GITHUB_REPO].orEmpty(),
            branch = preferences[GITHUB_BRANCH] ?: "main",
            token = encryptedToken?.let(secretStore::decrypt).orEmpty(),
        )
    }

    suspend fun saveGitHubConfig(config: GitHubConfig) {
        context.settingsDataStore.edit { preferences ->
            preferences[GITHUB_OWNER] = config.owner.trim()
            preferences[GITHUB_REPO] = config.repo.trim()
            preferences[GITHUB_BRANCH] = config.branch.trim().ifBlank { "main" }
            if (config.token.isNotBlank()) {
                preferences[GITHUB_TOKEN] = secretStore.encrypt(config.token.trim())
            }
        }
    }

    suspend fun clearGitHubToken() {
        context.settingsDataStore.edit { it.remove(GITHUB_TOKEN) }
    }

    suspend fun saveCatalogUrl(value: String) {
        context.settingsDataStore.edit { it[CATALOG_URL] = value.trim() }
    }

    suspend fun deviceId(): String {
        val existing = context.settingsDataStore.data.first()[DEVICE_ID]
        if (existing != null) return existing
        val generated = UUID.randomUUID().toString()
        context.settingsDataStore.edit { it[DEVICE_ID] = generated }
        return generated
    }

    private fun normalizeBaseUrl(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isBlank()) return ""
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    private companion object {
        val LLM_BASE_URL = stringPreferencesKey("llm_base_url")
        val LLM_MODEL = stringPreferencesKey("llm_model")
        val LLM_KEY = stringPreferencesKey("llm_key_cipher")
        val LLM_HEADERS = stringPreferencesKey("llm_headers")
        val LLM_SYSTEM_PROMPT = stringPreferencesKey("llm_system_prompt")
        val LLM_REASONING_EFFORT = stringPreferencesKey("llm_reasoning_effort")
        val GITHUB_OWNER = stringPreferencesKey("github_owner")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val GITHUB_BRANCH = stringPreferencesKey("github_branch")
        val GITHUB_TOKEN = stringPreferencesKey("github_token_cipher")
        val CATALOG_URL = stringPreferencesKey("catalog_url")
        val DEVICE_ID = stringPreferencesKey("device_id")
    }
}
