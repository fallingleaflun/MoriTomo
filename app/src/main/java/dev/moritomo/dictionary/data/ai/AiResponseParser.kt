package dev.moritomo.dictionary.data.ai

import dev.moritomo.dictionary.domain.model.DictionaryEntry
import dev.moritomo.dictionary.domain.model.DictionaryExample
import dev.moritomo.dictionary.domain.model.DictionaryNote
import dev.moritomo.dictionary.domain.model.DictionarySense
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class AiStructuredResponse(
    val headword: String = "",
    val reading: String = "",
    val partsOfSpeech: List<String> = emptyList(),
    val senses: List<AiStructuredSense> = emptyList(),
    val examples: List<AiStructuredExample> = emptyList(),
    val notes: List<AiStructuredNote> = emptyList(),
    val relations: List<String> = emptyList(),
)

@Serializable
internal data class AiStructuredSense(
    val definitionJa: String = "",
    val definitionZh: String = "",
    val tags: List<String> = emptyList(),
)

@Serializable
internal data class AiStructuredExample(
    val japanese: String,
    val translation: String = "",
)

@Serializable
internal data class AiStructuredNote(
    val labelJa: String = "",
    val labelZh: String = "",
    val contentJa: String = "",
    val contentZh: String = "",
)

internal object AiResponseParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(
        query: String,
        rawResponse: String,
        model: String,
        cacheKey: String,
    ): DictionaryEntry {
        val response = runCatching {
            json.decodeFromString<AiStructuredResponse>(extractJson(rawResponse))
        }.getOrElse {
            throw AiException("AI 返回内容不是有效的结构化词条", it)
        }
        val headword = response.headword.trim().ifBlank { query.trim() }
        val senses = response.senses
            .filter { it.definitionJa.isNotBlank() || it.definitionZh.isNotBlank() }
            .mapIndexed { index, sense ->
                DictionarySense(
                    id = "ai:$cacheKey:$index",
                    source = "AI生成",
                    language = "ja",
                    definition = sense.definitionJa.trim(),
                    tags = sense.tags.map(String::trim).filter(String::isNotBlank),
                    secondaryLanguage = "zh",
                    secondaryDefinition = sense.definitionZh.trim(),
                )
            }
        if (senses.isEmpty()) {
            throw AiException("AI 没有返回可显示的词义")
        }
        return DictionaryEntry(
            id = "ai:$cacheKey",
            headword = headword,
            reading = response.reading.trim(),
            isCommon = false,
            partsOfSpeech = response.partsOfSpeech.map(String::trim).filter(String::isNotBlank),
            senses = senses,
            examples = response.examples
                .filter { it.japanese.isNotBlank() }
                .map {
                    DictionaryExample(
                        source = "AI生成",
                        japanese = it.japanese.trim(),
                        translation = it.translation.trim(),
                    )
                },
            notes = response.notes.flatMap { note ->
                buildList {
                    if (note.contentJa.isNotBlank()) {
                        add(
                            DictionaryNote(
                                label = note.labelJa.trim().ifBlank { "日本語" },
                                content = note.contentJa.trim(),
                                source = "AI生成",
                            ),
                        )
                    }
                    if (note.contentZh.isNotBlank()) {
                        add(
                            DictionaryNote(
                                label = note.labelZh.trim().ifBlank { "中文" },
                                content = note.contentZh.trim(),
                                source = "AI生成",
                            ),
                        )
                    }
                }
            },
            relations = response.relations.map(String::trim).filter(String::isNotBlank),
            isAiGenerated = true,
            aiModel = model,
        )
    }

    private fun extractJson(value: String): String {
        val trimmed = value.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) {
            throw AiException("AI 返回内容中找不到结构化 JSON")
        }
        return trimmed.substring(start, end + 1)
    }
}
