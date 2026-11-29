package dev.moritomo.dictionary.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.moritomo.dictionary.domain.model.DictionaryEntry
import dev.moritomo.dictionary.domain.model.DictionaryExample
import dev.moritomo.dictionary.domain.model.DictionaryNote
import dev.moritomo.dictionary.domain.model.DictionarySense
import dev.moritomo.dictionary.domain.model.VocabularyRecord
import dev.moritomo.dictionary.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VocabularyDetailScreen(
    viewModel: MainViewModel,
    id: String,
    onBack: () -> Unit,
) {
    val records by viewModel.vocabulary.collectAsState()
    val record = records.firstOrNull { it.id == id }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("生词详情") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
            actions = {
                if (record != null) {
                    IconButton(onClick = { editing = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "编辑")
                    }
                    IconButton(onClick = { deleting = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "删除")
                    }
                }
            },
        )
        if (record == null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(28.dp),
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("生词记录不存在或已被删除", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onBack) { Text("返回生词本") }
            }
            return@Column
        }
        val entry = remember(record) { record.toDictionaryEntry() }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 18.dp,
                top = 8.dp,
                end = 18.dp,
                bottom = 36.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                DictionaryEntryHeader(entry)
            }
            if (record.note.isNotBlank() || record.tags.isNotEmpty()) {
                item {
                    PersonalNoteCard(record)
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
            if (entry.relations.isNotEmpty()) {
                item { Text("关联词", style = MaterialTheme.typography.titleMedium) }
                item { DictionaryRelationsSection(entry.relations) }
            }
            if (entry.examples.isNotEmpty()) {
                item { Text("例句", style = MaterialTheme.typography.titleMedium) }
                items(entry.examples, key = { "${it.source}:${it.japanese}" }) { example ->
                    Card {
                        SelectionContainer {
                            Text(
                                example.japanese,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }
            }
            if (!record.aiExplanation.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.height(8.dp))
                            Text("旧版 AI 解释快照", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(6.dp))
                            SelectionContainer { Text(record.aiExplanation) }
                        }
                    }
                }
            }
        }
    }

    if (editing && record != null) {
        EditVocabularyDialog(
            record = record,
            onDismiss = { editing = false },
            onSave = { note, tags ->
                viewModel.updateVocabulary(record.id, note, tags)
                editing = false
            },
        )
    }
    if (deleting && record != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("删除生词？") },
            text = { Text("“${record.headword}”及其笔记和快照将被删除。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = false
                        viewModel.deleteVocabulary(record.id)
                        onBack()
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonalNoteCard(record: VocabularyRecord) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("我的笔记", style = MaterialTheme.typography.titleSmall)
            if (record.note.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(record.note, style = MaterialTheme.typography.bodyLarge)
            }
            if (record.tags.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    record.tags.forEach { AssistChip(onClick = {}, label = { Text("#$it") }) }
                }
            }
        }
    }
}

private fun VocabularyRecord.toDictionaryEntry(): DictionaryEntry = DictionaryEntry(
    id = sourceEntryId ?: id,
    headword = snapshot.headword,
    reading = snapshot.reading,
    isCommon = false,
    partsOfSpeech = snapshot.partsOfSpeech,
    senses = snapshot.senses.mapIndexed { index, sense ->
        DictionarySense(
            id = "$id:$index",
            source = sense.source,
            language = sense.language,
            definition = sense.definition,
            tags = emptyList(),
            secondaryLanguage = sense.secondaryLanguage,
            secondaryDefinition = sense.secondaryDefinition,
        )
    },
    examples = snapshot.examples.map {
        DictionaryExample(source = "生词快照", japanese = it)
    },
    notes = snapshot.notes.map {
        DictionaryNote(label = it.label, content = it.content, source = it.source)
    },
    relations = snapshot.relations,
    isAiGenerated = snapshot.isAiGenerated,
    aiModel = snapshot.aiModel,
)
