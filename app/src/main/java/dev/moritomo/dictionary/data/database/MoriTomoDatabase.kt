package dev.moritomo.dictionary.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VocabularyEntity::class,
        SearchHistoryEntity::class,
        AiCacheEntity::class,
        SyncEventEntity::class,
        UserDictionaryEntity::class,
        UserEntryEntity::class,
        UserSenseEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class MoriTomoDatabase : RoomDatabase() {
    abstract fun vocabularyDao(): VocabularyDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun aiCacheDao(): AiCacheDao
    abstract fun syncEventDao(): SyncEventDao
    abstract fun userDictionaryDao(): UserDictionaryDao

    companion object {
        fun create(context: Context): MoriTomoDatabase = Room.databaseBuilder(
            context.applicationContext,
            MoriTomoDatabase::class.java,
            "moritomo.db",
        ).build()
    }
}

