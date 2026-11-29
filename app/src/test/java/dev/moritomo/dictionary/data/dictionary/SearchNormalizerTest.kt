package dev.moritomo.dictionary.data.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchNormalizerTest {
    @Test
    fun normalizesKanaWidthAndSpaces() {
        assertEquals("abcかたかな", SearchNormalizer.normalize(" ＡＢＣ カタカナ "))
    }

    @Test
    fun deinflectsCommonJapaneseForms() {
        assertTrue("食べる" in Deinflector.candidates("食べました"))
        assertTrue("行く" in Deinflector.candidates("行った"))
        assertTrue("美しい" in Deinflector.candidates("美しくない"))
        assertTrue("書く" in Deinflector.candidates("書いた"))
    }
}
