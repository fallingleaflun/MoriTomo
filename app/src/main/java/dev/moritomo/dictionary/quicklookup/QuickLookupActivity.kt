package dev.moritomo.dictionary.quicklookup

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.moritomo.dictionary.MoriTomoApplication
import dev.moritomo.dictionary.domain.model.DictionaryEntry
import dev.moritomo.dictionary.domain.model.EntrySummary
import dev.moritomo.dictionary.domain.model.VocabularyRecord
import dev.moritomo.dictionary.ui.MainViewModel
import dev.moritomo.dictionary.ui.screens.DictionaryEntryHeader
import dev.moritomo.dictionary.ui.screens.DictionaryNotesSection
import dev.moritomo.dictionary.ui.screens.DictionarySenseSection
import dev.moritomo.dictionary.ui.theme.MoriTomoTheme

class QuickLookupActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(application as MoriTomoApplication)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MoriTomoTheme(darkTheme = true) {
                QuickLookupScreen(
                    viewModel = viewModel,
                    onClose = { finish() },
                )
            }
        }
    }
}

@Composable
private fun QuickLookupScreen(
    viewModel: MainViewModel,
    onClose: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val selectedEntry = viewModel.selectedEntry
    val vocabulary by viewModel.vocabulary.collectAsState()

    BackHandler {
        if (selectedEntry != null) {
            viewModel.clearSelectedEntry()
        } else {
            onClose()
        }
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .imePadding(),
            shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, top = 14.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selectedEntry != null) {
                        IconButton(onClick = viewModel::clearSelectedEntry) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回查询",
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Text(
                        if (selectedEntry == null) "MoriTomo 查词" else "词条详情",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClose) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (selectedEntry == null) {
                    QuickLookupInput(
                        viewModel = viewModel,
                        focusRequester = focusRequester,
                    )
                    HorizontalDivider()
                    QuickLookupResults(viewModel)
                } else {
                    QuickLookupEntry(
                        entry = selectedEntry,
                        vocabulary = vocabulary,
                        isBusy = viewModel.isBusy,
                        onAdd = viewModel::addCurrentToVocabulary,
                        onRemove = viewModel::deleteVocabulary,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickLookupInput(
    viewModel: MainViewModel,
    focusRequester: FocusRequester,
) {
    val focusManager = LocalFocusManager.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = viewModel.searchQuery,
            onValueChange = viewModel::updateSearchQuery,
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
            placeholder = { Text("查日语词") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (viewModel.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "清空")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    focusManager.clearFocus()
                    viewModel.submitSearch()
                },
            ),
        )
        Spacer(Modifier.size(8.dp))
        FilledTonalButton(
            onClick = viewModel::runAiSearch,
            enabled = viewModel.searchQuery.isNotBlank() && !viewModel.isAiSearchLoading,
            modifier = Modifier.height(56.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) {
            if (viewModel.isAiSearchLoading) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(Modifier.size(4.dp))
                Text("AI")
            }
        }
    }
}

@Composable
private fun QuickLookupResults(viewModel: MainViewModel) {
    when {
        viewModel.isSearching -> CenteredQuickMessage("正在查询…", showProgress = true)
        viewModel.aiSearchEntry != null || viewModel.searchResults.isNotEmpty() -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                viewModel.aiSearchEntry?.let { entry ->
                    item {
                        Text(
                            "AI 查询 · ${entry.aiModel.orEmpty()}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    item {
                        QuickAiCard(entry) { viewModel.openEntry(entry.id) }
                    }
                }
                if (viewModel.searchResults.isNotEmpty()) {
                    item {
                        Text(
                            "词典结果",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(viewModel.searchResults, key = { it.id }) { result ->
                    QuickResultCard(result) { viewModel.openEntry(result.id) }
                }
            }
        }
        viewModel.searchQuery.isBlank() -> CenteredQuickMessage("输入词语即可查询")
        else -> CenteredQuickMessage("没有找到词条")
    }
}

@Composable
private fun QuickLookupEntry(
    entry: DictionaryEntry,
    vocabulary: List<VocabularyRecord>,
    isBusy: Boolean,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
) {
    val savedRecord = vocabulary.firstOrNull {
        it.headword.trim() == entry.headword.trim()
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { DictionaryEntryHeader(entry) }
        item {
            if (savedRecord == null) {
                Button(
                    onClick = onAdd,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("加入生词本")
                }
            } else {
                OutlinedButton(
                    onClick = { onRemove(savedRecord.id) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.BookmarkRemove, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("移出生词本")
                }
            }
        }
        entry.senses.groupBy { it.source }.forEach { (source, senses) ->
            item(key = "source:$source") {
                DictionarySenseSection(source, senses)
            }
        }
        if (entry.notes.isNotEmpty()) {
            item { Text("补充说明", style = MaterialTheme.typography.titleMedium) }
            item { DictionaryNotesSection(entry.notes) }
        }
    }
}

@Composable
private fun QuickResultCard(result: EntrySummary, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                result.headword,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                result.reading,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (result.preview.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    result.preview,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun QuickAiCard(entry: DictionaryEntry, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(entry.headword, style = MaterialTheme.typography.titleMedium)
            Text(entry.reading, style = MaterialTheme.typography.bodySmall)
            entry.senses.firstOrNull()?.let {
                Spacer(Modifier.height(5.dp))
                Text(it.definition, maxLines = 2, overflow = TextOverflow.Ellipsis)
                it.secondaryDefinition?.let { zh ->
                    Text(zh, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CenteredQuickMessage(message: String, showProgress: Boolean = false) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (showProgress) CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
