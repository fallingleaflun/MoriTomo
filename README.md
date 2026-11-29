# MoriTomo

MoriTomo 是一个个人优先、离线优先的 Android 日语词典，使用日语解释日语，并支持用户自带 LLM API 与 GitHub 私有仓库同步生词本。

当前版本为 `0.5.1`。

## 功能

- Japanese WordNet 2.1 日语释义与例句
- JMdict 词形、读音、词性和英文参考释义
- KANJIDIC2 汉字读音、笔画、年级和 JLPT 信息
- Japanese Wiktionary 补充词条、日语释义、词性、例句和惯用表达
- Kanjium 补充数字形式的日语标准音调，有数据时显示，缺失时隐藏
- Wiktionary 词源摘录、来源标记和原页面链接，便于核对可靠性
- 平假名/片假名规范化、常见活用还原和 n-gram 搜索
- APK 内置完整开放词典包，首次启动自动解压安装
- 合法持有的 Yomitan ZIP 用户词典导入、启停和删除
- 生词本、笔记、标签、AI 解释快照和 JSON 导入导出
- 控制中心快捷设置磁贴提供深色半透明吸顶查词面板，默认本地查询，右侧按钮触发 AI，词条详情可直接加入或移出生词本
- 底部搜索栏左侧主动触发 AI 查询，固定返回中日双语结构化词条，展示样式与本地词典一致
- OpenAI-compatible Chat Completions，自定义 Base URL、模型、Key 和 Header
- GitHub 私有仓库同步，设备独立 JSONL 日志与字段级冲突合并

## 技术栈

- Kotlin 2.0.21
- Jetpack Compose Material 3
- Room、DataStore、WorkManager
- Ktor、kotlinx.serialization
- [openai-kotlin](https://github.com/aallam/openai-kotlin) 4.2.0
- Android API 29–35

## 构建

本机 Android Studio 自带 JDK 位于：

```text
E:\Program Files\AS\jbr
```

Android SDK 位于：

```text
E:\AndroidSDK
```

PowerShell：

```powershell
$env:JAVA_HOME='E:\Program Files\AS\jbr'
$env:ANDROID_HOME='E:\AndroidSDK'
$env:ANDROID_SDK_ROOT='E:\AndroidSDK'
.\gradlew.bat assembleDebug testDebugUnitTest
```

APK 输出：

```text
app\build\outputs\apk\debug\app-debug.apk
```

安装到已授权的真机：

```powershell
E:\AndroidSDK\platform-tools\adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
```

## 词典包说明

完整开放词典包会随 APK 提供，用户不需要手工下载或导入。当前完整包包含约 217,996 词条、459,876 义项、124,577 例句、72,107 条数字音调记录和 832 条 Wiktionary 词源；首次启动时会解压约 399 MB 的只读 SQLite 数据库到应用私有目录。内置压缩数据约 114 MB，并以多个资源分片保存，避免超过 GitHub 单文件限制。

设置页仍支持导入新版词典包和用户自己的 Yomitan ZIP，作为更新或扩展。

## 重新生成完整词典包

词典源文件已经锁定在 `tools/pack-builder/sources.lock.json`。原始文件放入 `tools/.cache/sources` 并解压到 `tools/.cache/sources/extracted` 后运行：

```powershell
node --max-old-space-size=4096 tools/pack-builder/build.mjs
node tools/pack-builder/make-seed.mjs
```

完整输出：

```text
tools\dist\mori-dict-v1.sqlite.gz
tools\dist\mori-dict-v1.manifest.json
```

构建脚本同时更新 APK 内置资源 `app/src/main/assets/packs/mori-core-v1.pack`。手机端不再需要手工导入核心词典。

完整包约有 11.12 万词条、27.25 万义项、10.44 万条例句和 1.04 万汉字。最终内置包会提交到 Git，以保证仓库可以直接构建出开箱可用的 APK。

## AI 配置

在“设置 → AI 查词”中填写：

```text
Base URL: https://服务商地址/v1/
Model: 服务商支持的模型名
API Key: 你的 Key
Reasoning effort: 可选，留空则使用服务商默认值
```

只使用 OpenAI-compatible `POST /chat/completions`。AI 查询固定返回日语和中文两种释义、双语补充说明及带中文翻译的日语例句，不再要求用户选择语言。API Key 使用 Android Keystore 加密，不进入日志或 GitHub。

## GitHub 同步

1. 创建一个只用于 MoriTomo 的 GitHub 私有仓库。
2. 创建 Fine-grained PAT，只授予该仓库的 `Contents: Read and write`。
3. 在设置中填写 owner、repo、branch 和 PAT。

同步文件路径：

```text
moritomo/vocabulary/v1/devices/<deviceId>.jsonl
```

仓库内容为明文。同步使用字段级 HLC 合并，删除使用墓碑事件，不会直接上传 Room 数据库。

## 测试

```powershell
.\gradlew.bat testDebugUnitTest
node --test tools/pack-builder/test/*.test.mjs
```

连接并授权真机后：

```powershell
.\gradlew.bat connectedDebugAndroidTest
```

## 数据许可

- Japanese WordNet 2.1：WordNet-style permissive license
- JMdict / KANJIDIC2 / jmdict-simplified / Japanese Wiktionary：CC BY-SA 4.0
- Kanjium Pitch Accents：CC BY-SA 4.0

完整声明见 [THIRD_PARTY_NOTICES.txt](app/src/main/assets/licenses/THIRD_PARTY_NOTICES.txt)。

MoriTomo 不包含、抓取或分发《大辞林》《広辞苑》等未授权商业词典。用户导入词典时必须自行确认其授权范围。

