package dev.moritomo.dictionary.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.moritomo.dictionary.domain.model.VocabularyRecord
import dev.moritomo.dictionary.data.dictionary.SearchNormalizer
import dev.moritomo.dictionary.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocabularyScreen(viewModel: MainViewModel, onOpenRecord: (String) -> Unit) {
    val records by viewModel.vocabulary.collectAsState()
    var editing by remember { mutableStateOf<VocabularyRecord?>(null) }
    var deleting by remember { mutableStateOf<VocabularyRecord?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val normalizedQuery = SearchNormalizer.normalize(query)
    val filteredRecords = if (normalizedQuery.isBlank()) {
        records
    } else {
        records.filter { record ->
            buildList {
                add(record.headword)
                add(record.reading)
                add(record.note)
                addAll(record.tags)
                addAll(record.snapshot.senses.map { it.definition })
                addAll(record.snapshot.notes.map { it.content })
            }.any { SearchNormalizer.normalize(it).contains(normalizedQuery) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("生词本") })
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("搜索生词、读音、笔记或标签") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "清空生词搜索")
                    }
                }
            },
            singleLine = true,
        )
        if (records.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("还没有生词", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    "在词条详情页点击“加入生词本”，释义和 AI 解释会保存为快照。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (filteredRecords.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("没有匹配的生词", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    "可以搜索词形、读音、笔记、标签或释义。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        if (query.isBlank()) "共 ${records.size} 个生词" else "找到 ${filteredRecords.size} 个生词",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(filteredRecords, key = { it.id }) { record ->
                    VocabularyCard(
                        record = record,
                        onClick = { onOpenRecord(record.id) },
                        onEdit = { editing = record },
                        onDelete = { deleting = record },
                    )
                }
            }
        }
    }

    editing?.let { record ->
        EditVocabularyDialog(
            record = record,
            onDismiss = { editing = null },
            onSave = { note, tags ->
                viewModel.updateVocabulary(record.id, note, tags)
                editing = null
            },
        )
    }
    deleting?.let { record ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除生词？") },
            text = { Text("“${record.headword}”及其笔记、AI 解释将从本机删除，并通过墓碑同步到其他设备。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteVocabulary(record.id)
                        deleting = null
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun VocabularyCard(
    record: VocabularyRecord,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        record.headword,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (record.reading.isNotBlank()) {
                        Text(
                            record.reading,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    record.snapshot.partsOfSpeech.take(4).takeIf { it.isNotEmpty() }?.let {
                        Text(
                            it.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "编辑")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "删除")
                }
            }

            record.snapshot.senses.firstOrNull()?.let { sense ->
                Spacer(Modifier.height(8.dp))
                SelectionContainer {
                    Text(
                        sense.definition,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                    )
                }
            }

            if (record.note.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text("笔记", style = MaterialTheme.typography.labelMedium)
                Text(record.note, style = MaterialTheme.typography.bodyMedium)
            }
            if (record.tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    record.tags.forEach { tag ->
                        AssistChip(onClick = {}, label = { Text("#$tag") })
                    }
                }
            }
            if (!record.aiExplanation.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "含 AI 解释 · ${record.aiModel.orEmpty()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
internal fun EditVocabularyDialog(
    record: VocabularyRecord,
    onDismiss: () -> Unit,
    onSave: (String, List<String>) -> Unit,
) {
    var note by remember(record.id) { mutableStateOf(record.note) }
    var tags by remember(record.id) { mutableStateOf(record.tags.joinToString(", ")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑 ${record.headword}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("笔记") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("标签（逗号分隔）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        note,
                        tags.split(",", "，").map { it.trim() }.filter { it.isNotBlank() },
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
