package dev.moritomo.dictionary.data.dictionary

import android.database.sqlite.SQLiteDatabase
import dev.moritomo.dictionary.data.database.UserDictionaryDao
import dev.moritomo.dictionary.domain.model.DictionaryEntry
import dev.moritomo.dictionary.domain.model.DictionaryExample
import dev.moritomo.dictionary.domain.model.DictionaryNote
import dev.moritomo.dictionary.domain.model.DictionarySense
import dev.moritomo.dictionary.domain.model.EntrySummary
import dev.moritomo.dictionary.domain.model.KanjiInfo
import dev.moritomo.dictionary.domain.model.PitchAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

class DictionaryRepository(
    private val packManager: PackManager,
    private val userDictionaryDao: UserDictionaryDao? = null,
) {
    private var cachedPath: String? = null
    private var cachedDatabase: SQLiteDatabase? = null

    suspend fun search(query: String, limit: Int = 30): List<EntrySummary> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val database = activeDatabase() ?: return@withContext emptyList()
        val normalized = SearchNormalizer.normalize(query)
        val candidates = (Deinflector.candidates(query) + SearchNormalizer.romanize(query))
            .distinct()
            .take(24)
        if (candidates.isEmpty()) return@withContext emptyList()
        val placeholders = candidates.joinToString(",") { "?" }
        val safeLimit = limit.coerceIn(1, 100)
        val sql = """
            SELECT e.id, e.headword, e.reading, e.common, MAX(t.weight) AS score
            FROM search_terms t
            JOIN entries e ON e.id = t.entry_id
            WHERE t.term IN ($placeholders)
            GROUP BY e.id
            ORDER BY score DESC, e.common DESC, length(e.headword), e.headword
            LIMIT $safeLimit
        """.trimIndent()
        val rows = mutableListOf<EntrySummary>()
        database.rawQuery(sql, candidates.toTypedArray()).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                rows += EntrySummary(
                    id = id,
                    headword = cursor.getString(1),
                    reading = cursor.getString(2),
                    isCommon = cursor.getInt(3) == 1,
                    score = cursor.getInt(4),
                    preview = previewFor(database, id),
                )
            }
        }
        if (rows.isEmpty()) {
            val like = "$normalized%"
            database.rawQuery(
                """
                SELECT id, headword, reading, common
                FROM entries
                WHERE normalized_headword LIKE ? OR normalized_reading LIKE ?
                ORDER BY common DESC, length(headword), headword
                LIMIT ?
                """.trimIndent(),
                arrayOf(like, like, safeLimit.toString()),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    rows += EntrySummary(
                        id = id,
                        headword = cursor.getString(1),
                        reading = cursor.getString(2),
                        isCommon = cursor.getInt(3) == 1,
                        score = 13,
                        preview = previewFor(database, id),
                    )
                }
            }
        }
        val userRows = userDictionaryDao?.search("$normalized%", safeLimit - rows.size)
            ?.map { entity ->
                EntrySummary(
                    id = entity.id,
                    headword = entity.headword,
                    reading = entity.reading,
                    isCommon = false,
                    score = 105,
                    preview = userDictionaryDao.getSenses(entity.id).firstOrNull()?.definition?.take(120).orEmpty(),
                )
            }
            .orEmpty()
        (rows + userRows).distinctBy { it.id }.take(safeLimit)
    }

    suspend fun getEntry(id: String): DictionaryEntry? = withContext(Dispatchers.IO) {
        val database = activeDatabase() ?: return@withContext null
        var entry: DictionaryEntry? = null
        database.rawQuery(
            "SELECT id, headword, reading, common, pos_json FROM entries WHERE id = ? LIMIT 1",
            arrayOf(id),
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                entry = DictionaryEntry(
                    id = cursor.getString(0),
                    headword = cursor.getString(1),
                    reading = cursor.getString(2),
                    isCommon = cursor.getInt(3) == 1,
                    partsOfSpeech = parseStringArray(cursor.getString(4)),
                    senses = emptyList(),
                    examples = emptyList(),
                )
            }
        }
        val base = entry ?: return@withContext userEntry(id)
        val senses = mutableListOf<DictionarySense>()
        database.rawQuery(
            """
            SELECT id, source, definition_language, definition, tags_json
            FROM senses WHERE entry_id = ? ORDER BY order_index
            """.trimIndent(),
            arrayOf(id),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                senses += DictionarySense(
                    id = cursor.getString(0),
                    source = cursor.getString(1),
                    language = cursor.getString(2),
                    definition = cursor.getString(3),
                    tags = parseStringArray(cursor.getString(4)),
                )
            }
        }
        val examples = mutableListOf<DictionaryExample>()
        database.rawQuery(
            "SELECT source, japanese, translation FROM examples WHERE entry_id = ? LIMIT 12",
            arrayOf(id),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                examples += DictionaryExample(
                    source = cursor.getString(0),
                    japanese = cursor.getString(1),
                    translation = cursor.getString(2),
                )
            }
        }
        val pitchAccents = mutableListOf<PitchAccent>()
        runCatching {
            database.rawQuery(
                """
                SELECT reading, accents_json, source
                FROM pitch_accents WHERE entry_id = ? ORDER BY id
                """.trimIndent(),
                arrayOf(id),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val accents = runCatching {
                        val array = JSONArray(cursor.getString(1))
                        List(array.length()) { index -> array.optInt(index) }
                    }.getOrDefault(emptyList())
                    if (accents.isNotEmpty()) {
                        pitchAccents += PitchAccent(
                            reading = cursor.getString(0),
                            accents = accents.distinct(),
                            source = cursor.getString(2),
                        )
                    }
                }
            }
        }
        val notes = mutableListOf<DictionaryNote>()
        runCatching {
            database.rawQuery(
                """
                SELECT label, content, source, source_url
                FROM entry_notes WHERE entry_id = ? ORDER BY id
                """.trimIndent(),
                arrayOf(id),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    notes += DictionaryNote(
                        label = cursor.getString(0),
                        content = cursor.getString(1),
                        source = cursor.getString(2),
                        sourceUrl = if (cursor.isNull(3)) null else cursor.getString(3),
                    )
                }
            }
        }
        base.copy(
            senses = senses,
            examples = examples,
            notes = notes,
            pitchAccents = pitchAccents,
        )
    }

    private suspend fun userEntry(id: String): DictionaryEntry? {
        val dao = userDictionaryDao ?: return null
        val entity = dao.getEntry(id) ?: return null
        val source = dao.getDictionaryTitle(entity.dictionaryId) ?: "用户词典"
        return DictionaryEntry(
            id = entity.id,
            headword = entity.headword,
            reading = entity.reading,
            isCommon = false,
            partsOfSpeech = parseStringArray(entity.tags),
            senses = dao.getSenses(entity.id).map {
                DictionarySense(
                    id = it.id,
                    source = source,
                    language = "ja",
                    definition = it.definition,
                    tags = emptyList(),
                )
            },
            examples = emptyList(),
        )
    }

    suspend fun getKanji(character: String): KanjiInfo? = withContext(Dispatchers.IO) {
        if (character.length != 1) return@withContext null
        val database = activeDatabase() ?: return@withContext null
        database.rawQuery(
            """
            SELECT literal, onyomi_json, kunyomi_json, meanings_json, nanori_json,
                   stroke_count, grade, frequency, jlpt, radical
            FROM kanji WHERE literal = ? LIMIT 1
            """.trimIndent(),
            arrayOf(character),
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@withContext null
            KanjiInfo(
                literal = cursor.getString(0),
                onyomi = parseStringArray(cursor.getString(1)),
                kunyomi = parseStringArray(cursor.getString(2)),
                meanings = parseStringArray(cursor.getString(3)),
                nanori = parseStringArray(cursor.getString(4)),
                strokeCount = cursor.nullableInt(5),
                grade = cursor.nullableInt(6),
                frequency = cursor.nullableInt(7),
                jlpt = cursor.nullableInt(8),
                radical = cursor.nullableInt(9),
            )
        }
    }

    private fun activeDatabase(): SQLiteDatabase? {
        val pack = packManager.activePack() ?: return null
        if (cachedPath != pack.databaseFile.absolutePath) {
            cachedDatabase?.close()
            cachedDatabase = SQLiteDatabase.openDatabase(
                pack.databaseFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            )
            cachedPath = pack.databaseFile.absolutePath
        }
        return cachedDatabase
    }

    private fun previewFor(database: SQLiteDatabase, id: String): String {
        database.rawQuery(
            """
            SELECT definition FROM senses
            WHERE entry_id = ? AND definition_language = 'ja'
            ORDER BY order_index LIMIT 1
            """.trimIndent(),
            arrayOf(id),
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0).take(120) else ""
        }
    }

    private fun parseStringArray(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index -> array.optString(index) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun android.database.Cursor.nullableInt(index: Int): Int? =
        if (isNull(index)) null else getInt(index)
}
