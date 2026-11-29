package dev.moritomo.dictionary.data.sync

import dev.moritomo.dictionary.data.database.VocabularyEntity
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class SyncMergeResult(
    val active: List<VocabularyEntity>,
    val deletedIds: Set<String>,
)

object SyncMerger {
    fun merge(events: List<SyncEnvelope>): SyncMergeResult {
        val active = mutableListOf<VocabularyEntity>()
        val deletedIds = mutableSetOf<String>()
        for ((entityId, entityEvents) in events.groupBy { it.entityId }) {
            val fields = linkedMapOf<String, Pair<String, JsonElement>>()
            var deletionClock = ""
            for (event in entityEvents.sortedWith(compareBy<SyncEnvelope> { it.hlc }.thenBy { it.opId })) {
                if (event.deleted) {
                    if (event.hlc > deletionClock) deletionClock = event.hlc
                    continue
                }
                for ((field, value) in event.patch) {
                    val previous = fields[field]
                    if (previous == null || event.hlc > previous.first) {
                        fields[field] = event.hlc to value
                    }
                }
            }
            val latestFieldClock = fields.values.maxOfOrNull { it.first }.orEmpty()
            if (deletionClock > latestFieldClock) {
                deletedIds += entityId
                continue
            }
            val value = fields.mapValues { it.value.second }
            val headword = value["headword"]?.jsonPrimitive?.contentOrNull ?: continue
            val reading = value["reading"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val tags = (value["tags"] as? JsonArray)?.toString() ?: "[]"
            val snapshot = value["snapshot"]?.toString() ?: minimalSnapshot(headword, reading)
            val updatedAt = value["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0
            active += VocabularyEntity(
                id = entityId,
                headword = headword,
                reading = reading,
                note = value["note"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                tagsJson = tags,
                snapshotJson = snapshot,
                aiExplanation = value["aiExplanation"]?.jsonPrimitive?.contentOrNull,
                aiModel = value["aiModel"]?.jsonPrimitive?.contentOrNull,
                sourceEntryId = value["sourceEntryId"]?.jsonPrimitive?.contentOrNull,
                contextSentence = value["contextSentence"]?.jsonPrimitive?.contentOrNull,
                createdAt = value["createdAt"]?.jsonPrimitive?.longOrNull ?: updatedAt,
                updatedAt = updatedAt,
            )
        }
        val unique = mutableListOf<VocabularyEntity>()
        val duplicateIds = mutableSetOf<String>()
        for ((headword, records) in active.groupBy { it.headword.trim() }) {
            val ordered = records.sortedByDescending { it.updatedAt }
            ordered.firstOrNull()?.let { unique += it }
            ordered.drop(1).forEach { duplicateIds += it.id }
        }
        return SyncMergeResult(
            unique.sortedByDescending { it.updatedAt },
            deletedIds + duplicateIds,
        )
    }

    private fun minimalSnapshot(headword: String, reading: String): String =
        """{"headword":"${escape(headword)}","reading":"${escape(reading)}","partsOfSpeech":[],"senses":[],"examples":[]}"""

    private fun escape(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
}
