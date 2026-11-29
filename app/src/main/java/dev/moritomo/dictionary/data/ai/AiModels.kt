package dev.moritomo.dictionary.data.ai

import dev.moritomo.dictionary.domain.model.DictionaryEntry

data class AiExplanation(
    val query: String,
    val entry: DictionaryEntry,
    val model: String,
    val cached: Boolean,
    val createdAt: Long,
)

class AiException(message: String, cause: Throwable? = null) : Exception(message, cause)

