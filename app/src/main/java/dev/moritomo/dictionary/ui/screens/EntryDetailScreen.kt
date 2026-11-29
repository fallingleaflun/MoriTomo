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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.moritomo.dictionary.domain.model.DictionaryEntry
import dev.moritomo.dictionary.domain.model.DictionaryNote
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
    LaunchedEffect(id) { viewModel.openEntry(id) }
    val vocabulary by viewModel.vocabulary.collectAsState()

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
                DictionaryEntryHeader(entry)
            }
            item {
                val savedRecord = vocabulary.firstOrNull {
                    it.headword.trim() == entry.headword.trim()
                }
                if (savedRecord == null) {
                    Button(
                        onClick = viewModel::addCurrentToVocabulary,
                        enabled = !viewModel.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("加入生词本")
                    }
                } else {
                    OutlinedButton(
                        onClick = { viewModel.deleteVocabulary(savedRecord.id) },
                        enabled = !viewModel.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.BookmarkRemove, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("移出生词本")
                    }
                }
            }

            val groupedSenses = entry.senses.groupBy { it.source }
            groupedSenses.forEach { (source, senses) ->
                item(key = "source:$source") {
                    DictionarySenseSection(source, senses)
                }
            }

            if (entry.notes.isNotEmpty()) {
                item {
                    Text("补充说明", style = MaterialTheme.typography.titleMedium)
                }
                item {
                    DictionaryNotesSection(entry.notes)
                }
            }

            if (entry.relations.isNotEmpty()) {
                item {
                    Text("关联词", style = MaterialTheme.typography.titleMedium)
                }
                item {
                    DictionaryRelationsSection(entry.relations)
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
                    DictionaryKanjiCard(kanji)
                }
            }

            item {
                HorizontalDivider()
                Text(
                    text = if (entry.isAiGenerated) {
                        "此词条由 AI 结构化生成，可能与权威词典存在差异。"
                    } else {
                        "释义来自本地开放词典；AI 内容为生成结果，不应视为原词典原文。"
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
internal fun DictionaryEntryHeader(entry: DictionaryEntry) {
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
            if (entry.pitchAccents.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                entry.pitchAccents.forEach { pitch ->
                    Text(
                        if (entry.pitchAccents.size > 1) {
                            "${pitch.reading}  音調 ${pitch.accents.joinToString(" / ")}"
                        } else {
                            "音調 ${pitch.accents.joinToString(" / ")}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            if (entry.partsOfSpeech.isNotEmpty() || entry.isCommon || entry.isAiGenerated) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (entry.isAiGenerated) {
                        AssistChip(
                            onClick = {},
                            label = { Text("AI 生成 · ${entry.aiModel.orEmpty()}") },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                        )
                    }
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
internal fun DictionarySenseSection(source: String, senses: List<DictionarySense>) {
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
                            val languageLabel = when (sense.language) {
                                "en" -> "英语"
                                "zh" -> "中文"
                                else -> sense.language
                            }
                            Text(
                                "参考语言：$languageLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        sense.secondaryDefinition?.takeIf { it.isNotBlank() }?.let { secondary ->
                            Spacer(Modifier.height(6.dp))
                            Text(
                                when (sense.secondaryLanguage) {
                                    "zh" -> "中文"
                                    "en" -> "英语"
                                    else -> sense.secondaryLanguage.orEmpty()
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SelectionContainer {
                                Text(secondary, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                if (index != senses.lastIndex) Spacer(Modifier.height(9.dp))
            }
        }
    }
}

@Composable
internal fun DictionaryKanjiCard(kanji: KanjiInfo) {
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

@Composable
internal fun DictionaryNotesSection(notes: List<DictionaryNote>) {
    val uriHandler = LocalUriHandler.current
    Card {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            notes.forEachIndexed { index, note ->
                if (note.label.isNotBlank()) {
                    Text(note.label, style = MaterialTheme.typography.titleSmall)
                }
                SelectionContainer {
                    Text(note.content, style = MaterialTheme.typography.bodyLarge)
                }
                Text(
                    buildString {
                        append("来源：${note.source}")
                        if (note.source == "Wiktionary") {
                            append("（社区编辑内容，请核对原文）")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                note.sourceUrl?.let { url ->
                    TextButton(onClick = { uriHandler.openUri(url) }) {
                        Text("查看 Wiktionary 原文")
                    }
                }
                if (index != notes.lastIndex) HorizontalDivider()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DictionaryRelationsSection(relations: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        relations.distinct().forEach { relation ->
            AssistChip(onClick = {}, label = { Text(relation) })
        }
    }
}
