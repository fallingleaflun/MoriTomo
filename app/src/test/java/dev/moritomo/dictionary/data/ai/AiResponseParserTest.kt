package dev.moritomo.dictionary.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiResponseParserTest {
    @Test
    fun parsesStructuredAiResultIntoDictionaryEntry() {
        val entry = AiResponseParser.parse(
            query = "食べる",
            rawResponse = """
                ```json
                {
                  "headword": "食べる",
                  "reading": "たべる",
                  "partsOfSpeech": ["一段動詞"],
                  "senses": [
                    {
                      "definitionJa": "食物を口に入れてかむ。",
                      "definitionZh": "把食物放入口中咀嚼。",
                      "tags": ["基本義"]
                    }
                  ],
                  "examples": [
                    {"japanese": "朝ご飯を食べる。", "translation": "吃早饭。"}
                  ],
                  "notes": [
                    {
                      "labelJa": "使い方",
                      "labelZh": "用法",
                      "contentJa": "目的語には「を」を使う。",
                      "contentZh": "宾语使用助词「を」。"
                    }
                  ],
                  "relations": ["食う", "食事"]
                }
                ```
            """.trimIndent(),
            model = "test-model",
            cacheKey = "cache-1",
        )

        assertEquals("ai:cache-1", entry.id)
        assertEquals("食べる", entry.headword)
        assertEquals("たべる", entry.reading)
        assertEquals("AI生成", entry.senses.single().source)
        assertEquals("ai:cache-1:0", entry.senses.single().id)
        assertEquals("把食物放入口中咀嚼。", entry.senses.single().secondaryDefinition)
        assertEquals("朝ご飯を食べる。", entry.examples.single().japanese)
        assertEquals(2, entry.notes.size)
        assertTrue(entry.isAiGenerated)
        assertEquals("test-model", entry.aiModel)
    }

    @Test(expected = AiException::class)
    fun rejectsResponseWithoutSenses() {
        AiResponseParser.parse(
            query = "言葉",
            rawResponse = """{"headword":"言葉","senses":[]}""",
            model = "test-model",
            cacheKey = "cache-2",
        )
    }
}
