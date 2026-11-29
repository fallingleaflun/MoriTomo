package dev.moritomo.dictionary.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VocabularyDao {
    @Query("SELECT * FROM vocabulary ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<VocabularyEntity>>

    @Query("SELECT * FROM vocabulary ORDER BY updatedAt DESC")
    suspend fun getAll(): List<VocabularyEntity>

    @Query("SELECT * FROM vocabulary WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VocabularyEntity?

    @Query("SELECT * FROM vocabulary WHERE headword = :headword ORDER BY updatedAt DESC")
    suspend fun findByHeadword(headword: String): List<VocabularyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VocabularyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<VocabularyEntity>)

    @Query("DELETE FROM vocabulary WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY lastUsedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 12): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clear()
}

@Dao
interface AiCacheDao {
    @Query("SELECT * FROM ai_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): AiCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AiCacheEntity)
}

@Dao
interface SyncEventDao {
    @Query("SELECT * FROM sync_events ORDER BY hlc, opId")
    suspend fun getAll(): List<SyncEventEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(events: List<SyncEventEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: SyncEventEntity)
}

@Dao
interface UserDictionaryDao {
    @Query("SELECT * FROM user_dictionaries ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<UserDictionaryEntity>>

    @Query("SELECT id FROM user_dictionaries")
    suspend fun getDictionaryIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDictionary(entity: UserDictionaryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<UserEntryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSenses(senses: List<UserSenseEntity>)

    @Query(
        """
        SELECT e.* FROM user_entries e
        JOIN user_dictionaries d ON d.id = e.dictionaryId
        WHERE d.enabled = 1
          AND (e.normalizedHeadword LIKE :pattern OR e.normalizedReading LIKE :pattern)
        ORDER BY e.score DESC, length(e.headword), e.headword
        LIMIT :limit
        """,
    )
    suspend fun search(pattern: String, limit: Int): List<UserEntryEntity>

    @Query(
        """
        SELECT e.* FROM user_entries e
        WHERE e.id = :entryId LIMIT 1
        """,
    )
    suspend fun getEntry(entryId: String): UserEntryEntity?

    @Query("SELECT * FROM user_senses WHERE entryId = :entryId ORDER BY orderIndex")
    suspend fun getSenses(entryId: String): List<UserSenseEntity>

    @Query("SELECT title FROM user_dictionaries WHERE id = :dictionaryId LIMIT 1")
    suspend fun getDictionaryTitle(dictionaryId: String): String?

    @Query("UPDATE user_dictionaries SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM user_senses WHERE entryId IN (SELECT id FROM user_entries WHERE dictionaryId = :id)")
    suspend fun deleteSenses(id: String)

    @Query("DELETE FROM user_entries WHERE dictionaryId = :id")
    suspend fun deleteEntries(id: String)

    @Query("DELETE FROM user_dictionaries WHERE id = :id")
    suspend fun deleteDictionary(id: String)
}

