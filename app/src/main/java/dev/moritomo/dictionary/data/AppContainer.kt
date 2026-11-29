package dev.moritomo.dictionary.data

import android.content.Context
import dev.moritomo.dictionary.data.ai.AiRepository
import dev.moritomo.dictionary.data.database.MoriTomoDatabase
import dev.moritomo.dictionary.data.dictionary.DictionaryRepository
import dev.moritomo.dictionary.data.dictionary.PackManager
import dev.moritomo.dictionary.data.dictionary.YomitanImporter
import dev.moritomo.dictionary.data.security.SecretStore
import dev.moritomo.dictionary.data.settings.SettingsRepository
import dev.moritomo.dictionary.data.sync.GitHubSyncService
import dev.moritomo.dictionary.data.sync.SyncScheduler
import dev.moritomo.dictionary.data.vocabulary.VocabularyRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val applicationContext: Context = appContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    val httpClient = HttpClient(OkHttp) {
        expectSuccess = false
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 20_000
            requestTimeoutMillis = 180_000
            socketTimeoutMillis = 180_000
        }
        install(Logging) {
            level = LogLevel.NONE
        }
    }

    private val secretStore = SecretStore()
    val settingsRepository = SettingsRepository(appContext, secretStore)
    val database = MoriTomoDatabase.create(appContext)
    val packManager = PackManager(appContext, httpClient)
    val dictionaryRepository = DictionaryRepository(packManager, database.userDictionaryDao())
    val yomitanImporter = YomitanImporter(appContext, database)
    val vocabularyRepository = VocabularyRepository(database, settingsRepository)
    val aiRepository = AiRepository(
        settingsRepository = settingsRepository,
        dictionaryRepository = dictionaryRepository,
        cacheDao = database.aiCacheDao(),
    )
    val syncScheduler = SyncScheduler(appContext)
    val githubSyncService = GitHubSyncService(
        httpClient = httpClient,
        database = database,
        vocabularyRepository = vocabularyRepository,
        settingsRepository = settingsRepository,
    )

    init {
        applicationScope.launch {
            packManager.initialize()
            vocabularyRepository.deduplicateByHeadword()
            syncScheduler.schedulePeriodic()
            if (settingsRepository.getGitHubConfig().isConfigured) {
                syncScheduler.syncSoon()
            }
        }
    }
}
