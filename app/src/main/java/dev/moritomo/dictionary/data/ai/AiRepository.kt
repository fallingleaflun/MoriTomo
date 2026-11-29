package dev.moritomo.dictionary.data.ai

import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import com.aallam.openai.api.chat.Effort
import com.aallam.openai.api.http.Timeout
import com.aallam.openai.api.logging.LogLevel
import com.aallam.openai.api.model.ModelId
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.aallam.openai.client.LoggingConfig
import dev.moritomo.dictionary.data.database.AiCacheDao
import dev.moritomo.dictionary.data.database.AiCacheEntity
import dev.moritomo.dictionary.data.dictionary.DictionaryRepository
import dev.moritomo.dictionary.data.settings.LlmConfig
import dev.moritomo.dictionary.data.settings.SettingsRepository
import dev.moritomo.dictionary.domain.model.DictionaryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.security.MessageDigest
import kotlin.time.Duration.Companion.seconds

class AiRepository(
    private val settingsRepository: SettingsRepository,
    private val dictionaryRepository: DictionaryRepository,
    private val cacheDao: AiCacheDao,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun explain(query: String, entry: DictionaryEntry? = null): AiExplanation =
        withContext(Dispatchers.IO) {
            val cleanQuery = query.trim().ifBlank { entry?.headword.orEmpty() }
            if (cleanQuery.isBlank()) throw AiException("请输入要解释的词")
            val config = settingsRepository.getLlmConfig()
            ensureConfigured(config)
            val prompt = buildPrompt(cleanQuery, entry, config)
            val cacheKey = sha256(
                listOf(
                    PROMPT_VERSION,
                    config.baseUrl,
                    config.model,
                    config.reasoningEffort,
                    cleanQuery,
                    entry?.id.orEmpty(),
                    prompt.localContext,
                ).joinToString("|"),
            )
            cacheDao.get(cacheKey)?.let { cached ->
                val entry = AiResponseParser.parse(
                    query = cleanQuery,
                    rawResponse = cached.content,
                    model = cached.model,
                    cacheKey = cacheKey,
                )
                return@withContext AiExplanation(
                    query = cleanQuery,
                    entry = entry,
                    model = cached.model,
                    cached = true,
                    createdAt = cached.createdAt,
                )
            }
            val response = request(config, prompt.system, prompt.user, MASTER_MAX_TOKENS)
            val entry = AiResponseParser.parse(
                query = cleanQuery,
                rawResponse = response,
                model = config.model,
                cacheKey = cacheKey,
            )
            val now = System.currentTimeMillis()
            cacheDao.upsert(
                AiCacheEntity(
                    cacheKey = cacheKey,
                    content = response,
                    model = config.model,
                    language = "bilingual",
                    createdAt = now,
                ),
            )
            AiExplanation(
                query = cleanQuery,
                entry = entry,
                model = config.model,
                cached = false,
                createdAt = now,
            )
        }

    suspend fun testConnection(config: LlmConfig): String = withContext(Dispatchers.IO) {
        ensureConfigured(config)
        request(
            config = config,
            system = "簡潔に返答してください。",
            user = "接続テストです。「接続OK」とだけ返してください。",
            maxTokens = 24,
        )
    }

    private fun ensureConfigured(config: LlmConfig) {
        if (!config.baseUrl.startsWith("https://")) {
            throw AiException("LLM Base URL 必须使用 HTTPS")
        }
        if (config.model.isBlank()) throw AiException("请先配置模型名称")
    }

    private suspend fun request(
        config: LlmConfig,
        system: String,
        user: String,
        maxTokens: Int,
    ): String {
        val headers = parseHeaders(config.headersJson)
        val openAiConfig = OpenAIConfig(
            token = config.apiKey,
            logging = LoggingConfig(logLevel = LogLevel.None),
            timeout = Timeout(socket = 120.seconds),
            headers = headers,
            host = OpenAIHost(config.baseUrl),
            httpClientConfig = { expectSuccess = true },
        )
        return try {
            OpenAI(openAiConfig).use { client ->
                val completion = client.chatCompletion(
                    ChatCompletionRequest(
                        model = ModelId(config.model),
                        messages = listOf(
                            ChatMessage(role = ChatRole.System, content = system),
                            ChatMessage(role = ChatRole.User, content = user),
                        ),
                        reasoningEffort = config.reasoningEffort
                            .trim()
                            .takeIf { it.isNotEmpty() }
                            ?.let(::Effort),
                        temperature = 0.35,
                        maxTokens = maxTokens,
                    ),
                )
                completion.choices.firstOrNull()?.message?.content?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: throw AiException("模型没有返回可显示的内容")
            }
        } catch (error: AiException) {
            throw error
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            throw AiException(friendlyError(error), error)
        }
    }

    private suspend fun buildPrompt(query: String, entry: DictionaryEntry?, config: LlmConfig): Prompt {
        val context = if (entry != null) {
            buildString {
                appendLine("見出し語: ${entry.headword}")
                appendLine("読み: ${entry.reading}")
                if (entry.partsOfSpeech.isNotEmpty()) appendLine("品詞: ${entry.partsOfSpeech.joinToString()}")
                entry.senses.take(8).forEachIndexed { index, sense ->
                    val language = if (sense.language == "ja") "日本語" else "英語参考"
                    appendLine("${index + 1}. [$language/${sense.source}] ${sense.definition}")
                }
                entry.examples.take(5).forEach { appendLine("例文: ${it.japanese}") }
            }
        } else {
            val results = dictionaryRepository.search(query, 5)
            results.joinToString("\n") { "${it.headword}（${it.reading}）: ${it.preview}" }
        }
        val system = buildString {
            appendLine("あなたは日本語辞書の編集者です。学習者に正確で読みやすい語義解説を提供します。")
            appendLine("ローカル辞書の候補を最優先し、確認できない語源・読み・引用を捏造しないでください。")
            appendLine("語源はローカル候補に明記されている場合だけ触れ、推測で生成しないでください。")
            appendLine("AI自身の説明と辞書由来の情報を混同しないでください。不明点は不明と書いてください。")
            appendLine("語義と説明は必ず日本語と中国語の両方を返してください。どちらも省略しないでください。")
            if (config.systemPrompt.isNotBlank()) appendLine(config.systemPrompt.trim())
        }
        val user = buildString {
            appendLine("次の語を辞書風に説明してください：$query")
            appendLine()
            appendLine("ローカル辞書候補:")
            appendLine(context.ifBlank { "該当するローカル候補はありません。" })
            appendLine()
            appendLine("次のキーを持つ JSON オブジェクトだけを返してください。Markdown や説明文は禁止です。")
            appendLine(
                """
                {
                  "headword": "見出し語",
                  "reading": "読み。不明なら空文字",
                  "partsOfSpeech": ["品詞"],
                  "senses": [
                    {
                      "definitionJa": "日本語の語義",
                      "definitionZh": "对应的中文释义",
                      "tags": ["補足ラベル"]
                    }
                  ],
                  "examples": [
                    {"japanese": "日本語の例文", "translation": "例文的中文翻译"}
                  ],
                  "notes": [
                    {
                      "labelJa": "使い方",
                      "labelZh": "用法",
                      "contentJa": "日本語での説明",
                      "contentZh": "对应的中文说明"
                    }
                  ],
                  "relations": ["関連語"]
                }
                """.trimIndent(),
            )
            appendLine("senses は最低1件必要です。definitionJa と definitionZh は両方必須です。")
        }
        return Prompt(system = system, user = user, localContext = context)
    }

    private fun parseHeaders(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val parsed = runCatching { json.parseToJsonElement(raw) as JsonObject }
            .getOrElse { throw AiException("自定义 Header 必须是 JSON 对象") }
        return parsed.mapNotNull { (key, value) ->
            val text = (value as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            key to text
        }.toMap()
    }

    private fun friendlyError(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("401") || message.contains("Unauthorized", ignoreCase = true) ->
                "API Key 无效或没有访问该模型的权限"
            message.contains("403") -> "服务商拒绝请求，请检查权限、区域或模型访问资格"
            message.contains("404") -> "Endpoint 或模型不存在，请检查 Base URL 和模型名称"
            message.contains("429") -> "请求过于频繁或额度不足，请稍后再试"
            message.contains("timeout", ignoreCase = true) || message.contains("timed out", ignoreCase = true) ->
                "LLM 请求超时"
            else -> "AI 请求失败：${message.take(240)}"
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private data class Prompt(
        val system: String,
        val user: String,
        val localContext: String,
    )

    private companion object {
        const val PROMPT_VERSION = "moritomo-ai-bilingual-v3"
        const val MASTER_MAX_TOKENS = 2600
    }
}
