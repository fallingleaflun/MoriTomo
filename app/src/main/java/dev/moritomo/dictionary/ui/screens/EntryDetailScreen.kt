package dev.moritomo.dictionary.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.moritomo.dictionary.domain.model.DictionaryEntry
import dev.moritomo.dictionary.domain.model.DictionarySense
import dev.moritomo.dictionary.domain.model.KanjiInfo
import dev.moritomo.dictionary.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntryDetailScreen(
    viewModel: MainViewModel,
    id: String,
    onBack: () -> Unit,
) {
    val packState by viewModel.packState.collectAsState()
    LaunchedEffect(id) { viewModel.openEntry(id) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("词条详情") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
        )
        val entry = viewModel.selectedEntry
        if (entry == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(10.dp))
                Text("正在加载词条…")
            }
            return@Column
        }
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
                EntryHeader(entry)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = viewModel::addCurrentToVocabulary,
                        enabled = !viewModel.isBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("加入生词本")
                    }
                    FilledTonalButton(
                        onClick = viewModel::explainCurrent,
                        enabled = !viewModel.isAiLoading,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (viewModel.isAiLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        }
                        Spacer(Modifier.size(8.dp))
                        Text(if (viewModel.isAiLoading) "生成中" else "AI 解释")
                    }
                }
            }

            val groupedSenses = entry.senses.groupBy { it.source }
            groupedSenses.forEach { (source, senses) ->
                item(key = "source:$source") {
                    SenseSection(source, senses)
                }
            }

            if (entry.examples.isNotEmpty()) {
                item {
                    Text("例句", style = MaterialTheme.typography.titleMedium)
                }
                items(entry.examples, key = { "${it.source}:${it.japanese}" }) { example ->
                    Card {
                        Column(modifier = Modifier.padding(14.dp)) {
                            SelectionContainer {
                                Text(example.japanese, style = MaterialTheme.typography.bodyLarge)
                            }
                            if (example.translation.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    example.translation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (viewModel.selectedKanji.isNotEmpty()) {
                item {
                    Text("汉字", style = MaterialTheme.typography.titleMedium)
                }
                items(viewModel.selectedKanji.values.toList(), key = { it.literal }) { kanji ->
                    KanjiCard(kanji)
                }
            }

            viewModel.aiExplanation?.let { explanation ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text("AI 生成解释", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    explanation.model,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            SelectionContainer {
                                Text(
                                    explanation.content,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            OutlinedButton(
                                onClick = viewModel::saveAiToVocabulary,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text("保存到生词本")
                            }
                        }
                    }
                }
            }

            item {
                HorizontalDivider()
                Text(
                    text = when {
                        (packState as? dev.moritomo.dictionary.data.dictionary.PackState.Ready)
                            ?.pack?.info?.isSeed == true ->
                            "提示：当前使用内置演示词典。完整词典包含 11 万词条，可从设置页导入。"
                        else -> "释义来自本地开放词典；AI 内容为生成结果，不应视为原词典原文。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryHeader(entry: DictionaryEntry) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                entry.headword,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                entry.reading,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
            )
            if (entry.partsOfSpeech.isNotEmpty() || entry.isCommon) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (entry.isCommon) {
                        AssistChip(onClick = {}, label = { Text("常用") })
                    }
                    entry.partsOfSpeech.take(8).forEach { tag ->
                        AssistChip(onClick = {}, label = { Text(tag) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SenseSection(source: String, senses: List<DictionarySense>) {
    Card {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(source, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            senses.forEachIndexed { index, sense ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "${index + 1}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        SelectionContainer {
                            Text(sense.definition, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (sense.language != "ja") {
                            Text(
                                "参考语言：${if (sense.language == "en") "英语" else sense.language}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (index != senses.lastIndex) Spacer(Modifier.height(9.dp))
            }
        }
    }
}

@Composable
private fun KanjiCard(kanji: KanjiInfo) {
    Card {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                kanji.literal,
                style = MaterialTheme.typography.displayMedium,
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.shapes.medium,
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Spacer(Modifier.size(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (kanji.onyomi.isNotEmpty()) {
                    Text("音：${kanji.onyomi.take(6).joinToString("、")}")
                }
                if (kanji.kunyomi.isNotEmpty()) {
                    Text("訓：${kanji.kunyomi.take(6).joinToString("、")}")
                }
                Text(
                    listOfNotNull(
                        kanji.strokeCount?.let { "$it 画" },
                        kanji.grade?.let { "学年 $it" },
                        kanji.jlpt?.let { "JLPT $it" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (kanji.meanings.isNotEmpty()) {
                    Text(
                        kanji.meanings.take(5).joinToString("; "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
