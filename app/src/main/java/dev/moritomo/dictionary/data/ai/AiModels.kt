package dev.moritomo.dictionary.data.ai

data class AiExplanation(
    val query: String,
    val content: String,
    val model: String,
    val language: String,
    val cached: Boolean,
    val createdAt: Long,
)

class AiException(message: String, cause: Throwable? = null) : Exception(message, cause)

