package dev.moritomo.dictionary

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.moritomo.dictionary.data.dictionary.Deinflector
import dev.moritomo.dictionary.quicklookup.QuickLookupActivity
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MoriTomoFlowTest {
    @Test
    fun launchesActivityWithBundledDictionary() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                assertTrue(!activity.isFinishing)
            }
        }
    }

    @Test
    fun launchesQuickLookupOverlay() {
        ActivityScenario.launch(QuickLookupActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                assertTrue(!activity.isFinishing)
            }
        }
    }

    @Test
    fun bundledDictionarySupportsInflectedSearch() = runBlocking {
        val application = ApplicationProvider.getApplicationContext<MoriTomoApplication>()
        application.container.packManager.initialize()
        val results = application.container.dictionaryRepository.search("食べました")
        val taberuEntry = results.firstOrNull { it.headword == "食べる" }
            ?.let { application.container.dictionaryRepository.getEntry(it.id) }
        val wiktionaryResults = application.container.dictionaryRepository.search("杞憂")
        val wiktionaryEntry = wiktionaryResults.firstOrNull()
            ?.let { application.container.dictionaryRepository.getEntry(it.id) }

        assertTrue(Deinflector.candidates("食べました").contains("食べる"))
        assertTrue(results.any { it.headword == "食べる" })
        assertEquals(listOf(2), taberuEntry?.pitchAccents?.firstOrNull()?.accents)
        assertTrue(wiktionaryResults.any { it.headword == "杞憂" })
        assertEquals("きゆう", wiktionaryEntry?.reading)
        assertTrue(wiktionaryEntry?.senses.orEmpty().any { it.source == "Wiktionary" })
        assertTrue(
            wiktionaryEntry?.notes.orEmpty().any {
                it.source == "Wiktionary" && it.sourceUrl?.startsWith("https://ja.wiktionary.org/wiki/") == true
            },
        )
        assertEquals(217_996L, application.container.packManager.activePack()?.info?.entryCount)
    }
}
