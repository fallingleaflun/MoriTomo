package dev.moritomo.dictionary.domain.model

data class DictionaryEntry(
    val id: String,
    val headword: String,
    val reading: String,
    val isCommon: Boolean,
    val partsOfSpeech: List<String>,
    val senses: List<DictionarySense>,
    val examples: List<DictionaryExample>,
    val notes: List<DictionaryNote> = emptyList(),
    val relations: List<String> = emptyList(),
    val pitchAccents: List<PitchAccent> = emptyList(),
    val isAiGenerated: Boolean = false,
    val aiModel: String? = null,
) {
    val japaneseSenses: List<DictionarySense>
        get() = senses.filter { it.language == "ja" }
}

data class DictionaryNote(
    val label: String,
    val content: String,
    val source: String,
    val sourceUrl: String? = null,
)

data class PitchAccent(
    val reading: String,
    val accents: List<Int>,
    val source: String,
)

data class DictionarySense(
    val id: String,
    val source: String,
    val language: String,
    val definition: String,
    val tags: List<String>,
    val secondaryLanguage: String? = null,
    val secondaryDefinition: String? = null,
)

data class DictionaryExample(
    val source: String,
    val japanese: String,
    val translation: String = "",
)

data class EntrySummary(
    val id: String,
    val headword: String,
    val reading: String,
    val isCommon: Boolean,
    val score: Int,
    val preview: String,
)

data class KanjiInfo(
    val literal: String,
    val onyomi: List<String>,
    val kunyomi: List<String>,
    val meanings: List<String>,
    val nanori: List<String>,
    val strokeCount: Int?,
    val grade: Int?,
    val frequency: Int?,
    val jlpt: Int?,
    val radical: Int?,
)

data class PackInfo(
    val packId: String,
    val version: String,
    val title: String,
    val entryCount: Long,
    val senseCount: Long,
    val exampleCount: Long,
    val kanjiCount: Long,
    val isSeed: Boolean,
)

