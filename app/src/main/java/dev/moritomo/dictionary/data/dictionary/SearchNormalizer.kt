package dev.moritomo.dictionary.data.dictionary

import java.text.Normalizer

object SearchNormalizer {
    fun normalize(value: String): String = buildString {
        val normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase()
        normalized.forEach { char ->
            val code = char.code
            val transformed = when {
                code in 0x30A1..0x30F6 -> (code - 0x60).toChar()
                char.isWhitespace() -> null
                else -> char
            }
            if (transformed != null) append(transformed)
        }
    }

    fun romanize(value: String): String {
        val normalized = normalize(value)
        val output = StringBuilder()
        var index = 0
        while (index < normalized.length) {
            val current = normalized[index]
            val next = normalized.getOrNull(index + 1)
            val afterNext = normalized.getOrNull(index + 2)
            val trigraph = afterNext?.let { ROMAJI["$current$next$it"] }
            val digraph = next?.let { ROMAJI["$current$it"] }
            if (trigraph != null) {
                output.append(trigraph)
                index += 3
            } else if (digraph != null) {
                output.append(digraph)
                index += 2
            } else {
                output.append(ROMAJI[current.toString()] ?: current)
                index += 1
            }
        }
        return output.toString()
    }

    private val ROMAJI = mapOf(
        "あ" to "a", "い" to "i", "う" to "u", "え" to "e", "お" to "o",
        "か" to "ka", "き" to "ki", "く" to "ku", "け" to "ke", "こ" to "ko",
        "さ" to "sa", "し" to "shi", "す" to "su", "せ" to "se", "そ" to "so",
        "た" to "ta", "ち" to "chi", "つ" to "tsu", "て" to "te", "と" to "to",
        "な" to "na", "に" to "ni", "ぬ" to "nu", "ね" to "ne", "の" to "no",
        "は" to "ha", "ひ" to "hi", "ふ" to "fu", "へ" to "he", "ほ" to "ho",
        "ま" to "ma", "み" to "mi", "む" to "mu", "め" to "me", "も" to "mo",
        "や" to "ya", "ゆ" to "yu", "よ" to "yo",
        "ら" to "ra", "り" to "ri", "る" to "ru", "れ" to "re", "ろ" to "ro",
        "わ" to "wa", "を" to "wo", "ん" to "n",
        "が" to "ga", "ぎ" to "gi", "ぐ" to "gu", "げ" to "ge", "ご" to "go",
        "ざ" to "za", "じ" to "ji", "ず" to "zu", "ぜ" to "ze", "ぞ" to "zo",
        "だ" to "da", "ぢ" to "ji", "づ" to "zu", "で" to "de", "ど" to "do",
        "ば" to "ba", "び" to "bi", "ぶ" to "bu", "べ" to "be", "ぼ" to "bo",
        "ぱ" to "pa", "ぴ" to "pi", "ぷ" to "pu", "ぺ" to "pe", "ぽ" to "po",
        "ぁ" to "a", "ぃ" to "i", "ぅ" to "u", "ぇ" to "e", "ぉ" to "o",
        "ゃ" to "ya", "ゅ" to "yu", "ょ" to "yo", "っ" to "", "ー" to "-",
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo",
        "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho",
        "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo",
        "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo",
        "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "じゃ" to "ja", "じゅ" to "ju", "じょ" to "jo",
        "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo",
    )
}

