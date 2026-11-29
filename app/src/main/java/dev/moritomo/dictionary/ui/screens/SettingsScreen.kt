package dev.moritomo.dictionary.ui.screens

import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.moritomo.dictionary.BuildConfig
import dev.moritomo.dictionary.R
import dev.moritomo.dictionary.quicklookup.LookupTileService
import dev.moritomo.dictionary.data.dictionary.PackState
import dev.moritomo.dictionary.data.settings.AppSettings
import dev.moritomo.dictionary.data.settings.GitHubConfig
import dev.moritomo.dictionary.data.settings.LlmConfig
import dev.moritomo.dictionary.data.sync.SyncStatus
import dev.moritomo.dictionary.domain.model.PackInfo
import dev.moritomo.dictionary.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsState()
    val packState by viewModel.packState.collectAsState()
    val dictionaries by viewModel.userDictionaries.collectAsState()
    val syncStatus by viewModel.syncStatus.collectAsState()
    val packPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importPack)
    }
    val yomitanPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importYomitan)
    }
    val vocabularyImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importVocabulary)
    }
    val vocabularyExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        uri?.let(viewModel::exportVocabulary)
    }

    var catalogUrl by remember { mutableStateOf("") }
    var llmBaseUrl by remember { mutableStateOf("") }
    var llmModel by remember { mutableStateOf("") }
    var llmKey by remember { mutableStateOf("") }
    var llmHeaders by remember { mutableStateOf("") }
    var llmSystemPrompt by remember { mutableStateOf("") }
    var llmReasoningEffort by remember { mutableStateOf("") }
    var githubOwner by remember { mutableStateOf("") }
    var githubRepo by remember { mutableStateOf("") }
    var githubBranch by remember { mutableStateOf("main") }
    var githubToken by remember { mutableStateOf("") }
    var showLicenses by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(settings) {
        settings?.let { value ->
            catalogUrl = value.catalogUrl
            llmBaseUrl = value.llmBaseUrl
            llmModel = value.llmModel
            llmHeaders = value.llmHeadersJson
            llmSystemPrompt = value.llmSystemPrompt
            llmReasoningEffort = value.llmReasoningEffort
            githubOwner = value.githubOwner
            githubRepo = value.githubRepo
            githubBranch = value.githubBranch
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("设置") })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                PackSettingsCard(
                    state = packState,
                    catalogUrl = catalogUrl,
                    onCatalogUrlChange = { catalogUrl = it },
                    onPickFile = {
                        packPicker.launch(arrayOf("application/gzip", "application/octet-stream", "*/*"))
                    },
                    onDownload = { viewModel.downloadPack(catalogUrl) },
                )
            }
            item {
                SettingsCard(title = "用户词典") {
                    Text(
                        "导入合法持有的 Yomitan ZIP 词典。首版读取文本释义，图片与音频不会导入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { yomitanPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text("导入 Yomitan ZIP")
                    }
                    if (dictionaries.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        dictionaries.forEach { dictionary ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dictionary.title, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${dictionary.entryCount} 词 · ${dictionary.revision.ifBlank { "未标版本" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = dictionary.enabled,
                                    onCheckedChange = {
                                        viewModel.setUserDictionaryEnabled(dictionary, it)
                                    },
                                )
                                IconButton(onClick = { viewModel.deleteUserDictionary(dictionary) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "删除用户词典")
                                }
                            }
                        }
                    }
                }
            }
            item {
                SettingsCard(title = "AI 查词") {
                    Text(
                        "支持 OpenAI-compatible Chat Completions。API Key 使用 Android Keystore 加密保存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = llmBaseUrl,
                        onValueChange = { llmBaseUrl = it },
                        label = { Text("Base URL，例如 https://api.example.com/v1/") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = llmModel,
                        onValueChange = { llmModel = it },
                        label = { Text("模型名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = llmKey,
                        onValueChange = { llmKey = it },
                        label = {
                            Text(if (settings?.llmHasKey == true) "API Key（留空保持不变）" else "API Key")
                        },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = llmHeaders,
                        onValueChange = { llmHeaders = it },
                        label = { Text("自定义 Header JSON（可选）") },
                        placeholder = { Text("{\"X-Custom\":\"value\"}") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = llmSystemPrompt,
                        onValueChange = { llmSystemPrompt = it },
                        label = { Text("额外系统提示词（可选）") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = llmReasoningEffort,
                        onValueChange = { llmReasoningEffort = it.take(64) },
                        label = { Text("思考强度 / reasoning_effort（可选）") },
                        placeholder = { Text("low / medium / high / 自定义值") },
                        supportingText = {
                            Text("留空则不发送；服务商不支持的取值可能直接报错，由用户自行负责。")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.saveLlm(
                                    LlmConfig(
                                        baseUrl = llmBaseUrl,
                                        model = llmModel,
                                        apiKey = llmKey,
                                        headersJson = llmHeaders,
                                        systemPrompt = llmSystemPrompt,
                                        reasoningEffort = llmReasoningEffort,
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("保存") }
                        OutlinedButton(
                            onClick = {
                                viewModel.testLlm(
                                    LlmConfig(
                                        baseUrl = llmBaseUrl,
                                        model = llmModel,
                                        apiKey = llmKey,
                                        headersJson = llmHeaders,
                                        systemPrompt = llmSystemPrompt,
                                        reasoningEffort = llmReasoningEffort,
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("测试连接") }
                    }
                }
            }
            item {
                SettingsCard(title = "GitHub 生词本同步") {
                    Text(
                        "使用私有仓库和 Fine-grained PAT（Contents: Read and write）。仓库内为明文 JSONL，GitHub 可读取内容。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = githubOwner,
                        onValueChange = { githubOwner = it },
                        label = { Text("GitHub 用户名 / owner") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = githubRepo,
                        onValueChange = { githubRepo = it },
                        label = { Text("私有仓库名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = githubBranch,
                        onValueChange = { githubBranch = it },
                        label = { Text("分支") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = githubToken,
                        onValueChange = { githubToken = it },
                        label = {
                            Text(if (settings?.githubHasToken == true) "PAT（留空保持不变）" else "Fine-grained PAT")
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.saveGitHub(
                                    GitHubConfig(
                                        owner = githubOwner,
                                        repo = githubRepo,
                                        branch = githubBranch,
                                        token = githubToken,
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("保存") }
                        OutlinedButton(
                            onClick = viewModel::syncNow,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null)
                            Spacer(Modifier.padding(4.dp))
                            Text("立即同步")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = when (val state = syncStatus) {
                            SyncStatus.Idle -> "尚未执行同步"
                            SyncStatus.Running -> "正在同步…"
                            is SyncStatus.Complete -> state.message
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if ((syncStatus as? SyncStatus.Complete)?.successful == false) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            item {
                SettingsCard(title = "通知栏快捷查词") {
                    Text(
                        "在快捷设置中添加“MoriTomo 查词”磁贴。下拉通知栏点击后可查词，右侧 AI 按钮用于发起 AI 查询。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                val statusBarManager = context.getSystemService(StatusBarManager::class.java)
                                statusBarManager?.requestAddTileService(
                                    ComponentName(context, LookupTileService::class.java),
                                    "MoriTomo 查词",
                                    Icon.createWithResource(context, R.drawable.ic_quick_lookup),
                                    context.mainExecutor,
                                ) { _ ->
                                    Toast.makeText(context, "已请求添加查词磁贴", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(
                                    context,
                                    "请在快捷设置中手动添加 MoriTomo 查词",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("添加到快捷设置")
                    }
                }
            }
            item {
                SettingsCard(title = "数据与许可证") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { vocabularyImportPicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                            modifier = Modifier.weight(1f),
                        ) { Text("导入生词本") }
                        OutlinedButton(
                            onClick = { vocabularyExportLauncher.launch("moritomo-vocabulary.json") },
                            modifier = Modifier.weight(1f),
                        ) { Text("导出生词本") }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "MoriTomo ${BuildConfig.VERSION_NAME} · Personal-first offline Japanese dictionary",
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Japanese WordNet 2.1 按 WordNet-style permissive license 使用；JMdict、KANJIDIC2、Japanese Wiktionary 和 Kanjium 音调数据按 CC BY-SA 4.0 使用。转换后的词典包保留来源与许可证信息。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "专有词典如《大辞林》《広辞苑》未被内置或抓取。用户导入词典时应自行确认授权。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { showLicenses = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("查看完整第三方许可") }
                }
            }
        }
    }
    if (showLicenses) {
        val text = remember {
            context.assets.open("licenses/THIRD_PARTY_NOTICES.txt")
                .bufferedReader()
                .use { it.readText() }
        }
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text("第三方许可") },
            text = {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun PackSettingsCard(
    state: PackState,
    catalogUrl: String,
    onCatalogUrlChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onDownload: () -> Unit,
) {
    SettingsCard(title = "离线词典包") {
        when (state) {
            PackState.Loading -> Text("正在加载内置词典…")
            PackState.Installing -> Text("正在安装词典包…")
            is PackState.Failed -> Text(
                "加载失败：${state.message}",
                color = MaterialTheme.colorScheme.error,
            )
            is PackState.Ready -> {
                PackRow(state.pack.info)
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onPickFile, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.FileOpen, contentDescription = null)
            Spacer(Modifier.padding(4.dp))
            Text("导入 .sqlite.gz 词典包")
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider()
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = catalogUrl,
            onValueChange = onCatalogUrlChange,
            label = { Text("catalog.json 地址") },
            placeholder = { Text("https://example.com/mori-dict-v1.manifest.json") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onDownload,
            enabled = catalogUrl.startsWith("https://"),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.Download, contentDescription = null)
            Spacer(Modifier.padding(4.dp))
            Text("下载并安装")
        }
    }
}

@Composable
private fun PackRow(info: PackInfo) {
    Card {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(info.title, fontWeight = FontWeight.SemiBold)
            Text(
                if (info.isSeed) {
                    "内置演示包 · ${info.entryCount} 词条"
                } else {
                    "版本 ${info.version} · ${info.entryCount} 词条 · ${info.senseCount} 义项"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "例句 ${info.exampleCount} · 汉字 ${info.kanjiCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
