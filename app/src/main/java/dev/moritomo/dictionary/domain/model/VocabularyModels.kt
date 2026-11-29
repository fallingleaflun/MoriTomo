package dev.moritomo.dictionary.domain.model

data class VocabularyRecord(
    val id: String,
    val headword: String,
    val reading: String,
    val note: String,
    val tags: List<String>,
    val aiExplanation: String?,
    val aiModel: String?,
    val sourceEntryId: String?,
    val contextSentence: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val snapshot: VocabularySnapshot,
)

data class VocabularySnapshot(
    val headword: String,
    val reading: String,
    val partsOfSpeech: List<String>,
    val senses: List<VocabularySense>,
    val examples: List<String>,
    val notes: List<VocabularyNote> = emptyList(),
    val relations: List<String> = emptyList(),
    val pitchAccents: List<VocabularyPitchAccent> = emptyList(),
    val isAiGenerated: Boolean = false,
    val aiModel: String? = null,
)

data class VocabularySense(
    val source: String,
    val language: String,
    val definition: String,
    val secondaryLanguage: String? = null,
    val secondaryDefinition: String? = null,
)

data class VocabularyNote(
    val label: String,
    val content: String,
    val source: String,
    val sourceUrl: String? = null,
)

data class VocabularyPitchAccent(
    val reading: String,
    val accents: List<Int>,
    val source: String,
)

