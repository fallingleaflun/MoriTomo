package dev.moritomo.dictionary.data.dictionary

object Deinflector {
    private val politeness = listOf("ませんでした", "ません", "ました", "ます")
    private val adjectiveSuffixes = listOf(
        "くなかった",
        "くありませんでした",
        "くありません",
        "かった",
        "くない",
        "くて",
        "く",
    )
    private val ichidanSuffixes = listOf(
        "させられる",
        "させない",
        "させた",
        "られる",
        "られた",
        "られない",
        "ない",
        "なかった",
        "た",
        "て",
        "ば",
        "よう",
    )

    fun candidates(input: String): List<String> = buildSet {
        val normalized = SearchNormalizer.normalize(input)
        add(normalized)

        for (suffix in politeness) {
            if (normalized.endsWith(suffix) && normalized.length > suffix.length) {
                val stem = normalized.dropLast(suffix.length)
                addIchidanAndGodan(stem)
            }
        }
        for (suffix in adjectiveSuffixes) {
            if (normalized.endsWith(suffix) && normalized.length > suffix.length) {
                add(normalized.dropLast(suffix.length) + "い")
            }
        }
        for (suffix in ichidanSuffixes) {
            if (normalized.endsWith(suffix) && normalized.length > suffix.length) {
                val stem = normalized.dropLast(suffix.length)
                add(stem + "る")
                addGodanPastOrTe(normalized)
            }
        }
        addGodanPastOrTe(normalized)
        if (normalized.endsWith("る")) add(normalized.dropLast(1))
    }.filter { it.isNotBlank() }.toList()

    private fun MutableSet<String>.addIchidanAndGodan(stem: String) {
        add(stem + "る")
        val last = stem.lastOrNull() ?: return
        val base = when (last) {
            'い' -> 'う'
            'き' -> 'く'
            'ぎ' -> 'ぐ'
            'し' -> 'す'
            'ち' -> 'つ'
            'に' -> 'ぬ'
            'び' -> 'ぶ'
            'み' -> 'む'
            'り' -> 'る'
            else -> null
        }
        if (base != null) add(stem.dropLast(1) + base)
    }

    private fun MutableSet<String>.addGodanPastOrTe(word: String) {
        val mappings = listOf(
            "かった" to "い",
            "った" to "う",
            "った" to "つ",
            "った" to "る",
            "んだ" to "ぬ",
            "んだ" to "ぶ",
            "んだ" to "む",
            "いた" to "く",
            "いだ" to "ぐ",
            "した" to "す",
            "って" to "う",
            "って" to "つ",
            "って" to "る",
            "んで" to "ぬ",
            "んで" to "ぶ",
            "んで" to "む",
            "いて" to "く",
            "いで" to "ぐ",
            "して" to "す",
        )
        for ((suffix, base) in mappings) {
            if (word.endsWith(suffix) && word.length > suffix.length) {
                add(word.dropLast(suffix.length) + base)
            }
        }
        if (word.startsWith("行") && (word.endsWith("った") || word.endsWith("って"))) {
            add("行く")
        }
    }
}

