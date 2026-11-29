package dev.moritomo.dictionary.data.vocabulary

import androidx.room.withTransaction
import dev.moritomo.dictionary.data.database.MoriTomoDatabase
import dev.moritomo.dictionary.data.database.SearchHistoryEntity
import dev.moritomo.dictionary.data.database.SyncEventEntity
import dev.moritomo.dictionary.data.database.VocabularyEntity
import dev.moritomo.dictionary.data.settings.SettingsRepository
import dev.moritomo.dictionary.data.sync.HybridClock
import dev.moritomo.dictionary.domain.model.DictionaryEntry
import dev.moritomo.dictionary.domain.model.VocabularyRecord
import dev.moritomo.dictionary.domain.model.VocabularyNote
import dev.moritomo.dictionary.domain.model.VocabularyPitchAccent
import dev.moritomo.dictionary.domain.model.VocabularySense
import dev.moritomo.dictionary.domain.model.VocabularySnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

@Serializable
private data class StoredSnapshot(
    val headword: String,
    val reading: String,
    val partsOfSpeech: List<String>,
    val senses: List<StoredSense>,
    val examples: List<String>,
    val notes: List<StoredNote> = emptyList(),
    val relations: List<String> = emptyList(),
    val pitchAccents: List<StoredPitchAccent> = emptyList(),
    val isAiGenerated: Boolean = false,
    val aiModel: String? = null,
)

@Serializable
private data class StoredSense(
    val source: String,
    val language: String,
    val definition: String,
    val secondaryLanguage: String? = null,
    val secondaryDefinition: String? = null,
)

@Serializable
private data class StoredNote(
    val label: String,
    val content: String,
    val source: String,
    val sourceUrl: String? = null,
)

@Serializable
private data class StoredPitchAccent(
    val reading: String,
    val accents: List<Int>,
    val source: String,
)

@Serializable
private data class VocabularyBackup(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val records: List<BackupRecord>,
)

@Serializable
private data class BackupRecord(
    val id: String,
    val headword: String,
    val reading: String,
    val note: String,
    val tagsJson: String,
    val snapshotJson: String,
    val aiExplanation: String?,
    val aiModel: String?,
    val sourceEntryId: String?,
    val contextSentence: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

class VocabularyRepository(
    private val database: MoriTomoDatabase,
    private val settingsRepository: SettingsRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var deviceClock: HybridClock? = null

    val records: Flow<List<VocabularyRecord>> = database.vocabularyDao()
        .observeAll()
        .map { entities -> entities.map(::toRecord) }

    fun recentSearches(): Flow<List<String>> = database.searchHistoryDao()
        .observeRecent()
        .map { list -> list.map { it.query } }

    suspend fun addFromEntry(entry: DictionaryEntry): VocabularyRecord =
        database.withTransaction {
            database.vocabularyDao().findByHeadword(entry.headword.trim()).firstOrNull()?.let {
                return@withTransaction toRecord(it)
            }
            val now = System.currentTimeMillis()
            val snapshot = VocabularySnapshot(
                headword = entry.headword,
                reading = entry.reading,
                partsOfSpeech = entry.partsOfSpeech,
                senses = entry.senses.map {
                    VocabularySense(
                        source = it.source,
                        language = it.language,
                        definition = it.definition,
                        secondaryLanguage = it.secondaryLanguage,
                        secondaryDefinition = it.secondaryDefinition,
                    )
                },
                examples = entry.examples.take(5).map { it.japanese },
                notes = entry.notes.map {
                    VocabularyNote(
                        label = it.label,
                        content = it.content,
                        source = it.source,
                        sourceUrl = it.sourceUrl,
                    )
                },
                relations = entry.relations,
                pitchAccents = entry.pitchAccents.map {
                    VocabularyPitchAccent(
                        reading = it.reading,
                        accents = it.accents,
                        source = it.source,
                    )
                },
                isAiGenerated = entry.isAiGenerated,
                aiModel = entry.aiModel,
            )
            val entity = VocabularyEntity(
                id = UUID.randomUUID().toString(),
                headword = entry.headword,
                reading = entry.reading,
                note = "",
                tagsJson = "[]",
                snapshotJson = json.encodeToString(StoredSnapshot.serializer(), snapshot.toStored()),
                aiExplanation = null,
                aiModel = null,
                sourceEntryId = entry.id,
                contextSentence = null,
                createdAt = now,
                updatedAt = now,
            )
            database.vocabularyDao().upsert(entity)
            appendEvent(
                entityId = entity.id,
                deleted = false,
                patch = buildJsonObject {
                    put("headword", entity.headword)
                    put("reading", entity.reading)
                    put("note", entity.note)
                    put("tags", json.parseToJsonElement(entity.tagsJson))
                    put("snapshot", json.parseToJsonElement(entity.snapshotJson))
                    put("sourceEntryId", entity.sourceEntryId)
                    put("createdAt", entity.createdAt)
                    put("updatedAt", entity.updatedAt)
                },
            )
            toRecord(entity)
        }

    suspend fun saveAiExplanation(id: String, content: String, model: String) {
        database.withTransaction {
            val current = database.vocabularyDao().getById(id) ?: return@withTransaction
            val updated = current.copy(
                aiExplanation = content,
                aiModel = model,
                updatedAt = System.currentTimeMillis(),
            )
            database.vocabularyDao().upsert(updated)
            appendEvent(
                entityId = id,
                deleted = false,
                patch = buildJsonObject {
                    put("aiExplanation", content)
                    put("aiModel", model)
                    put("updatedAt", updated.updatedAt)
                },
            )
        }
    }

    suspend fun updateNote(id: String, note: String) {
        database.withTransaction {
            val current = database.vocabularyDao().getById(id) ?: return@withTransaction
            val updated = current.copy(note = note.trim(), updatedAt = System.currentTimeMillis())
            database.vocabularyDao().upsert(updated)
            appendEvent(
                entityId = id,
                deleted = false,
                patch = buildJsonObject {
                    put("note", updated.note)
                    put("updatedAt", updated.updatedAt)
                },
            )
        }
    }

    suspend fun updateTags(id: String, tags: List<String>) {
        database.withTransaction {
            val current = database.vocabularyDao().getById(id) ?: return@withTransaction
            val normalized = tags.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            val updated = current.copy(
                tagsJson = json.encodeToString(normalized),
                updatedAt = System.currentTimeMillis(),
            )
            database.vocabularyDao().upsert(updated)
            appendEvent(
                entityId = id,
                deleted = false,
                patch = buildJsonObject {
                    put("tags", json.parseToJsonElement(updated.tagsJson))
                    put("updatedAt", updated.updatedAt)
                },
            )
        }
    }

    suspend fun delete(id: String) {
        database.withTransaction {
            database.vocabularyDao().deleteById(id)
            appendEvent(entityId = id, deleted = true, patch = JsonObject(emptyMap()))
        }
    }

    suspend fun recordSearch(query: String) {
        if (query.isBlank()) return
        database.searchHistoryDao().upsert(
            SearchHistoryEntity(query = query.trim(), lastUsedAt = System.currentTimeMillis()),
        )
    }

    suspend fun clearSearchHistory() {
        database.searchHistoryDao().clear()
    }

    suspend fun replaceAll(records: List<VocabularyEntity>) {
        database.withTransaction {
            database.vocabularyDao().upsertAll(records)
        }
    }

    suspend fun replaceFromSync(records: List<VocabularyEntity>, deletedIds: Set<String>) {
        database.withTransaction {
            database.vocabularyDao().upsertAll(records)
            deletedIds.forEach { database.vocabularyDao().deleteById(it) }
        }
    }

    suspend fun deduplicateByHeadword(): Int {
        var removed = 0
        database.withTransaction {
            val duplicates = database.vocabularyDao().getAll()
                .groupBy { it.headword.trim() }
                .values
                .flatMap { group -> group.drop(1) }
            duplicates.forEach { duplicate ->
                database.vocabularyDao().deleteById(duplicate.id)
                appendEvent(duplicate.id, deleted = true, patch = JsonObject(emptyMap()))
                removed += 1
            }
        }
        return removed
    }

    suspend fun allEntities(): List<VocabularyEntity> = database.vocabularyDao().getAll()

    suspend fun exportJson(): Pair<String, Int> {
        val entities = database.vocabularyDao().getAll()
        val backup = VocabularyBackup(
            exportedAt = System.currentTimeMillis(),
            records = entities.map {
                BackupRecord(
                    id = it.id,
                    headword = it.headword,
                    reading = it.reading,
                    note = it.note,
                    tagsJson = it.tagsJson,
                    snapshotJson = it.snapshotJson,
                    aiExplanation = it.aiExplanation,
                    aiModel = it.aiModel,
                    sourceEntryId = it.sourceEntryId,
                    contextSentence = it.contextSentence,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt,
                )
            },
        )
        return Json { prettyPrint = true }.encodeToString(backup) to entities.size
    }

    suspend fun importJson(raw: String): Int {
        val backup = Json { ignoreUnknownKeys = true }.decodeFromString<VocabularyBackup>(raw)
        require(backup.schemaVersion == 1) { "不支持的生词本备份版本" }
        database.withTransaction {
            backup.records.forEach { record ->
                val existing = database.vocabularyDao().findByHeadword(record.headword.trim()).firstOrNull()
                if (existing != null && existing.id != record.id) return@forEach
                val entity = VocabularyEntity(
                    id = record.id,
                    headword = record.headword,
                    reading = record.reading,
                    note = record.note,
                    tagsJson = record.tagsJson,
                    snapshotJson = record.snapshotJson,
                    aiExplanation = record.aiExplanation,
                    aiModel = record.aiModel,
                    sourceEntryId = record.sourceEntryId,
                    contextSentence = record.contextSentence,
                    createdAt = record.createdAt,
                    updatedAt = System.currentTimeMillis(),
                )
                database.vocabularyDao().upsert(entity)
                appendEvent(
                    entityId = entity.id,
                    deleted = false,
                    patch = buildJsonObject {
                        put("headword", entity.headword)
                        put("reading", entity.reading)
                        put("note", entity.note)
                        put("tags", json.parseToJsonElement(entity.tagsJson))
                        put("snapshot", json.parseToJsonElement(entity.snapshotJson))
                        put("sourceEntryId", entity.sourceEntryId)
                        put("createdAt", entity.createdAt)
                        put("updatedAt", entity.updatedAt)
                        entity.aiExplanation?.let { put("aiExplanation", it) }
                        entity.aiModel?.let { put("aiModel", it) }
                        entity.contextSentence?.let { put("contextSentence", it) }
                    },
                )
            }
        }
        return backup.records.size
    }

    private suspend fun appendEvent(entityId: String, deleted: Boolean, patch: JsonObject) {
        val deviceId = settingsRepository.deviceId()
        val clock = deviceClock ?: HybridClock(deviceId).also { deviceClock = it }
        val localClock = clock.next()
        database.syncEventDao().insert(
            SyncEventEntity(
                opId = UUID.randomUUID().toString(),
                entityId = entityId,
                deviceId = deviceId,
                hlc = localClock,
                deleted = deleted,
                patchJson = patch.toString(),
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun toRecord(entity: VocabularyEntity): VocabularyRecord {
        val tags = runCatching {
            json.decodeFromString<List<String>>(entity.tagsJson)
        }.getOrDefault(emptyList())
        val snapshot = runCatching {
            json.decodeFromString(StoredSnapshot.serializer(), entity.snapshotJson)
        }.getOrNull() ?: StoredSnapshot(
            headword = entity.headword,
            reading = entity.reading,
            partsOfSpeech = emptyList(),
            senses = emptyList(),
            examples = emptyList(),
        )
        return VocabularyRecord(
            id = entity.id,
            headword = entity.headword,
            reading = entity.reading,
            note = entity.note,
            tags = tags,
            aiExplanation = entity.aiExplanation,
            aiModel = entity.aiModel,
            sourceEntryId = entity.sourceEntryId,
            contextSentence = entity.contextSentence,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt,
            snapshot = snapshot.toDomain(),
        )
    }

    private fun VocabularySnapshot.toStored() = StoredSnapshot(
        headword = headword,
        reading = reading,
        partsOfSpeech = partsOfSpeech,
        senses = senses.map {
            StoredSense(
                source = it.source,
                language = it.language,
                definition = it.definition,
                secondaryLanguage = it.secondaryLanguage,
                secondaryDefinition = it.secondaryDefinition,
            )
        },
        examples = examples,
        notes = notes.map { StoredNote(it.label, it.content, it.source, it.sourceUrl) },
        relations = relations,
        pitchAccents = pitchAccents.map {
            StoredPitchAccent(it.reading, it.accents, it.source)
        },
        isAiGenerated = isAiGenerated,
        aiModel = aiModel,
    )

    private fun StoredSnapshot.toDomain() = VocabularySnapshot(
        headword = headword,
        reading = reading,
        partsOfSpeech = partsOfSpeech,
        senses = senses.map {
            VocabularySense(
                source = it.source,
                language = it.language,
                definition = it.definition,
                secondaryLanguage = it.secondaryLanguage,
                secondaryDefinition = it.secondaryDefinition,
            )
        },
        examples = examples,
        notes = notes.map { VocabularyNote(it.label, it.content, it.source, it.sourceUrl) },
        relations = relations,
        pitchAccents = pitchAccents.map {
            VocabularyPitchAccent(it.reading, it.accents, it.source)
        },
        isAiGenerated = isAiGenerated,
        aiModel = aiModel,
    )
}
