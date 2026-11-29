package dev.moritomo.dictionary.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "vocabulary")
data class VocabularyEntity(
    @PrimaryKey val id: String,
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

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val lastUsedAt: Long,
)

@Entity(tableName = "ai_cache")
data class AiCacheEntity(
    @PrimaryKey val cacheKey: String,
    val content: String,
    val model: String,
    val language: String,
    val createdAt: Long,
)

@Entity(tableName = "sync_events")
data class SyncEventEntity(
    @PrimaryKey val opId: String,
    val entityId: String,
    val deviceId: String,
    val hlc: String,
    val deleted: Boolean,
    val patchJson: String,
    val createdAt: Long,
)

@Entity(tableName = "user_dictionaries")
data class UserDictionaryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val revision: String,
    val enabled: Boolean,
    val entryCount: Int,
    val importedAt: Long,
)

@Entity(tableName = "user_entries")
data class UserEntryEntity(
    @PrimaryKey val id: String,
    val dictionaryId: String,
    val headword: String,
    val reading: String,
    val normalizedHeadword: String,
    val normalizedReading: String,
    val tags: String,
    val score: Int,
)

@Entity(tableName = "user_senses")
data class UserSenseEntity(
    @PrimaryKey val id: String,
    val entryId: String,
    val definition: String,
    val orderIndex: Int,
)

