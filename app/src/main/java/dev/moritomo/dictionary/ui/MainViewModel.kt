package dev.moritomo.dictionary.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.moritomo.dictionary.MoriTomoApplication
import dev.moritomo.dictionary.data.AppContainer
import dev.moritomo.dictionary.data.database.UserDictionaryEntity
import dev.moritomo.dictionary.data.dictionary.PackState
import dev.moritomo.dictionary.data.settings.GitHubConfig
import dev.moritomo.dictionary.data.settings.LlmConfig
import dev.moritomo.dictionary.data.sync.SyncStatus
import dev.moritomo.dictionary.domain.model.DictionaryEntry
import dev.moritomo.dictionary.domain.model.EntrySummary
import dev.moritomo.dictionary.domain.model.KanjiInfo
import dev.moritomo.dictionary.domain.model.VocabularyRecord
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(
    private val container: AppContainer,
) : ViewModel() {
    val packState: StateFlow<PackState> = container.packManager.packState
    val settings = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val vocabulary = container.vocabularyRepository.records
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val recentSearches = container.vocabularyRepository.recentSearches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val userDictionaries = container.database.userDictionaryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val syncStatus: StateFlow<SyncStatus> = container.githubSyncService.syncStatus

    var searchQuery by mutableStateOf("")
        private set
    var searchResults by mutableStateOf<List<EntrySummary>>(emptyList())
        private set
    var isSearching by mutableStateOf(false)
        private set
    var selectedEntry by mutableStateOf<DictionaryEntry?>(null)
        private set
    var selectedKanji by mutableStateOf<Map<String, KanjiInfo>>(emptyMap())
        private set
    var aiSearchEntry by mutableStateOf<DictionaryEntry?>(null)
        private set
    var isAiSearchLoading by mutableStateOf(false)
        private set
    var isBusy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    private var searchJob: Job? = null
    private var searchGeneration = 0

    fun updateSearchQuery(value: String) {
        searchQuery = value
        aiSearchEntry = null
        val generation = ++searchGeneration
        searchJob?.cancel()
        if (value.trim().isEmpty()) {
            searchResults = emptyList()
            isSearching = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(220)
            performSearch(value, generation)
        }
    }

    fun submitSearch() {
        val generation = ++searchGeneration
        searchJob?.cancel()
        searchJob = viewModelScope.launch { performSearch(searchQuery, generation) }
    }

    fun useRecentQuery(query: String) {
        searchQuery = query
        submitSearch()
    }

    fun openEntry(id: String) {
        if (id.startsWith("ai:")) {
            val aiEntry = aiSearchEntry?.takeIf { it.id == id }
            if (aiEntry == null) {
                message = "AI 查询结果已失效，请重新查询"
                return
            }
            viewModelScope.launch {
                selectedEntry = aiEntry
                selectedKanji = loadKanji(aiEntry.headword)
                container.vocabularyRepository.recordSearch(searchQuery)
            }
            return
        }
        viewModelScope.launch {
            isSearching = true
            selectedEntry = null
            selectedKanji = emptyMap()
            try {
                selectedEntry = container.dictionaryRepository.getEntry(id)
                selectedKanji = loadKanji(selectedEntry?.headword.orEmpty())
                container.vocabularyRepository.recordSearch(searchQuery)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                message = error.message ?: "无法加载词条"
            } finally {
                isSearching = false
            }
        }
    }

    fun clearSelectedEntry() {
        selectedEntry = null
        selectedKanji = emptyMap()
    }

    fun addCurrentToVocabulary() {
        val entry = selectedEntry ?: return
        val existing = vocabulary.value.firstOrNull {
            it.headword.trim() == entry.headword.trim()
        }
        if (existing != null) {
            message = "该词已在生词本中"
            return
        }
        viewModelScope.launch {
            isBusy = true
            try {
                container.vocabularyRepository.addFromEntry(entry)
                container.syncScheduler.syncSoon()
                message = "已加入生词本"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                message = error.message ?: "加入生词本失败"
            } finally {
                isBusy = false
            }
        }
    }

    fun runAiSearch() {
        val query = searchQuery.trim()
        if (query.isBlank()) {
            message = "请先输入要查询的词"
            return
        }
        viewModelScope.launch {
            aiSearchEntry = null
            isAiSearchLoading = true
            try {
                aiSearchEntry = container.aiRepository.explain(query = query).entry
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                message = error.message ?: "AI 查询失败"
            } finally {
                isAiSearchLoading = false
            }
        }
    }

    fun updateVocabulary(id: String, note: String, tags: List<String>) {
        viewModelScope.launch {
            runCatchingCancellable {
                container.vocabularyRepository.updateNote(id, note)
                container.vocabularyRepository.updateTags(id, tags)
                container.syncScheduler.syncSoon()
            }.onSuccess {
                message = "生词记录已更新"
            }.onFailure {
                message = it.message ?: "更新失败"
            }
        }
    }

    fun deleteVocabulary(id: String) {
        viewModelScope.launch {
            runCatchingCancellable {
                container.vocabularyRepository.delete(id)
                container.syncScheduler.syncSoon()
            }.onSuccess {
                message = "已从生词本删除"
            }.onFailure {
                message = it.message ?: "删除失败"
            }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            container.vocabularyRepository.clearSearchHistory()
            message = "查询历史已清空"
        }
    }

    fun saveLlm(config: LlmConfig) {
        viewModelScope.launch {
            runCatchingCancellable { container.settingsRepository.saveLlmConfig(config) }
                .onSuccess { message = "AI 配置已保存" }
                .onFailure { message = it.message ?: "保存 AI 配置失败" }
        }
    }

    fun testLlm(config: LlmConfig) {
        viewModelScope.launch {
            isBusy = true
            try {
                val saved = container.settingsRepository.getLlmConfig()
                val effective = config.copy(apiKey = config.apiKey.ifBlank { saved.apiKey })
                container.settingsRepository.saveLlmConfig(effective)
                val response = container.aiRepository.testConnection(effective)
                message = "连接成功：${response.take(80)}"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                message = error.message ?: "连接测试失败"
            } finally {
                isBusy = false
            }
        }
    }

    fun saveGitHub(config: GitHubConfig) {
        viewModelScope.launch {
            runCatchingCancellable { container.settingsRepository.saveGitHubConfig(config) }
                .onSuccess {
                    container.syncScheduler.schedulePeriodic()
                    message = "GitHub 配置已保存"
                }
                .onFailure { message = it.message ?: "保存 GitHub 配置失败" }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            isBusy = true
            try {
                container.githubSyncService.syncNow()
            } finally {
                isBusy = false
            }
        }
    }

    fun importPack(uri: Uri) {
        viewModelScope.launch {
            isBusy = true
            try {
                container.packManager.importFromUri(uri)
                message = "词典包安装完成"
            } catch (error: CancellationException) {
                throw error
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                message = error.message ?: "词典包安装失败"
            } finally {
                isBusy = false
            }
        }
    }

    fun downloadPack(catalogUrl: String) {
        viewModelScope.launch {
            isBusy = true
            try {
                container.settingsRepository.saveCatalogUrl(catalogUrl)
                container.packManager.installFromCatalog(catalogUrl)
                message = "词典包下载并安装完成"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                message = error.message ?: "词典包下载失败"
            } finally {
                isBusy = false
            }
        }
    }

    fun importYomitan(uri: Uri) {
        viewModelScope.launch {
            isBusy = true
            try {
                val result = container.yomitanImporter.import(uri)
                message = "已导入《${result.title}》：${result.entryCount} 个词条"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                message = error.message ?: "Yomitan 词典导入失败"
            } finally {
                isBusy = false
            }
        }
    }

    fun setUserDictionaryEnabled(dictionary: UserDictionaryEntity, enabled: Boolean) {
        viewModelScope.launch {
            container.database.userDictionaryDao().setEnabled(dictionary.id, enabled)
        }
    }

    fun deleteUserDictionary(dictionary: UserDictionaryEntity) {
        viewModelScope.launch {
            val dao = container.database.userDictionaryDao()
            dao.deleteSenses(dictionary.id)
            dao.deleteEntries(dictionary.id)
            dao.deleteDictionary(dictionary.id)
            message = "已删除《${dictionary.title}》"
        }
    }

    fun consumeMessage() {
        message = null
    }

    fun exportVocabulary(uri: Uri) {
        viewModelScope.launch {
            isBusy = true
            try {
                val (content, count) = container.vocabularyRepository.exportJson()
                withContext(Dispatchers.IO) {
                    container.applicationContext.contentResolver.openOutputStream(uri)?.bufferedWriter()
                        ?.use { it.write(content) }
                        ?: error("无法创建导出文件")
                }
                message = "已导出 $count 个生词"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                message = error.message ?: "生词本导出失败"
            } finally {
                isBusy = false
            }
        }
    }

    fun importVocabulary(uri: Uri) {
        viewModelScope.launch {
            isBusy = true
            try {
                val raw = withContext(Dispatchers.IO) {
                    container.applicationContext.contentResolver.openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        ?: error("无法读取生词本文件")
                }
                val count = container.vocabularyRepository.importJson(raw)
                container.syncScheduler.syncSoon()
                message = "已导入 $count 个生词"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                message = error.message ?: "生词本导入失败"
            } finally {
                isBusy = false
            }
        }
    }

    private suspend fun performSearch(rawQuery: String, generation: Int) {
        if (generation != searchGeneration) return
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            searchResults = emptyList()
            aiSearchEntry = null
            return
        }
        isSearching = true
        try {
            val results = container.dictionaryRepository.search(query)
            if (generation == searchGeneration) searchResults = results
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (generation == searchGeneration) message = error.message ?: "搜索失败"
        } finally {
            if (generation == searchGeneration) isSearching = false
        }
    }

    private suspend fun loadKanji(headword: String): Map<String, KanjiInfo> =
        headword.toSet().mapNotNull { character ->
            container.dictionaryRepository.getKanji(character.toString())
                ?.let { character.toString() to it }
        }.toMap()

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Result.failure(error)
        }

    companion object {
        fun factory(application: MoriTomoApplication): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(application.container) as T
                }
            }
    }
}
