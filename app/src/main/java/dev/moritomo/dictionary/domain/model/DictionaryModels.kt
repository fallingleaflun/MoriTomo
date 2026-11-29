package dev.moritomo.dictionary.domain.model

data class DictionaryEntry(
    val id: String,
    val headword: String,
    val reading: String,
    val isCommon: Boolean,
    val partsOfSpeech: List<String>,
    val senses: List<DictionarySense>,
    val examples: List<DictionaryExample>,
) {
    val japaneseSenses: List<DictionarySense>
        get() = senses.filter { it.language == "ja" }
}

data class DictionarySense(
    val id: String,
    val source: String,
    val language: String,
    val definition: String,
    val tags: List<String>,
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

