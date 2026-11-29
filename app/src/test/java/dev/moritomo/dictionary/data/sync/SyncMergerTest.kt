package dev.moritomo.dictionary.data.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergerTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun event(
        id: String,
        opId: String,
        hlc: String,
        entityId: String = "entry-1",
        deleted: Boolean = false,
        patch: String = "{}",
    ) = SyncEnvelope(
        opId = opId,
        deviceId = "device-$id",
        entityId = entityId,
        hlc = hlc,
        deleted = deleted,
        patch = json.decodeFromString<JsonObject>(patch),
    )

    @Test
    fun mergesDifferentFieldsFromTwoDevices() {
        val base = event(
            id = "a",
            opId = "op-1",
            hlc = "0000000000000001:00000000:a",
            patch = """
                {"headword":"食べる","reading":"たべる","note":"","updatedAt":1,
                 "snapshot":{"headword":"食べる","reading":"たべる","partsOfSpeech":[],"senses":[],"examples":[]}}
            """.trimIndent(),
        )
        val note = event(
            id = "a",
            opId = "op-2",
            hlc = "0000000000000002:00000000:a",
            patch = """{"note":"デバイスAのメモ","updatedAt":2}""",
        )
        val tags = event(
            id = "b",
            opId = "op-3",
            hlc = "0000000000000003:00000000:b",
            patch = """{"tags":["N5","動詞"],"updatedAt":3}""",
        )

        val result = SyncMerger.merge(listOf(base, note, tags))

        assertEquals(1, result.active.size)
        assertEquals("デバイスAのメモ", result.active.single().note)
        assertTrue(result.active.single().tagsJson.contains("N5"))
        assertEquals(3, result.active.single().updatedAt)
    }

    @Test
    fun deletionWithNewestClockIsTombstoned() {
        val base = event(
            id = "a",
            opId = "op-1",
            hlc = "0000000000000001:00000000:a",
            patch = """{"headword":"本","reading":"ほん","updatedAt":1}""",
        )
        val deleted = event(
            id = "b",
            opId = "op-2",
            hlc = "0000000000000003:00000000:b",
            deleted = true,
        )

        val result = SyncMerger.merge(listOf(base, deleted))

        assertTrue(result.active.isEmpty())
        assertEquals(setOf("entry-1"), result.deletedIds)
    }

    @Test
    fun duplicateOperationsAreAppliedOnceByCallerDeduplication() {
        val first = event(
            id = "a",
            opId = "same",
            hlc = "0000000000000001:00000000:a",
            patch = """{"headword":"犬","reading":"いぬ","updatedAt":1,"note":"first"}""",
        )
        val second = first.copy(
            patch = json.decodeFromString<JsonObject>(
                """{"headword":"犬","reading":"いぬ","updatedAt":1,"note":"second"}""",
            ),
        )
        val events = listOf(first, second).distinctBy { it.opId }

        val result = SyncMerger.merge(events)

        assertEquals("first", result.active.single().note)
    }

    @Test
    fun duplicateHeadwordsCollapseToOneMostRecentlyUpdatedRecord() {
        val older = event(
            id = "a",
            opId = "op-older",
            hlc = "0000000000000001:00000000:a",
            entityId = "entry-older",
            patch = """{"headword":"猫","reading":"ねこ","updatedAt":10,"note":"old"}""",
        )
        val newer = event(
            id = "b",
            opId = "op-newer",
            hlc = "0000000000000002:00000000:b",
            entityId = "entry-newer",
            patch = """{"headword":"猫","reading":"ねこ","updatedAt":20,"note":"new"}""",
        )

        val result = SyncMerger.merge(listOf(older, newer))

        assertEquals(1, result.active.size)
        assertEquals("new", result.active.single().note)
        assertTrue("entry-older" in result.deletedIds)
    }
}
