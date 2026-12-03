# PaperChat

把 AI 对话放回纸上的 Android 助手。

A paper-first, local-first Android AI assistant with BYOK and streaming Markdown.

[![Security](https://github.com/llzx373/PaperChat/actions/workflows/security.yml/badge.svg)](https://github.com/llzx373/PaperChat/actions/workflows/security.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](./LICENSE)
[![Android 15+](https://img.shields.io/badge/Android-15%2B-3DDC84?logo=android&logoColor=white)](#快速开始)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)](#技术栈)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](#技术栈)

最新开发版 **0.4.0-31**。打开应用只有一页纸：纸面、墨迹、光。对话、搜索、文档阅读、专家、会话管理与设置都在同一张纸上完成，不依赖底部 Tab 或卡片流。

公开 APK 尚未发布；当前请从源码构建（见下方[快速开始](#快速开始)），后续版本会发布到 GitHub Releases。

## 界面

| 新纸 | 对话 | 夜纸 |
| :---: | :---: | :---: |
| <img src="./docs/screenshots/empty-light.png" width="240" alt="新纸空状态与推荐问题" /> | <img src="./docs/screenshots/chat-light.png" width="240" alt="对话、玻璃顶栏与浮动输入条" /> | <img src="./docs/screenshots/chat-dark.png" width="240" alt="夜纸深色对话" /> |
| 新纸上的空状态与推荐问题 | 玻璃顶栏、流式正文与浮动输入条 | 深色夜纸下的同一套纸面 |

## 为什么是 PaperChat

- **一页纸，而不是聊天列表**：没有底部 Tab、卡片流和满屏弹窗；对话、搜索、阅读、设置都在同一张纸上完成，页面切换只用墨迹覆盖。纸张、夜纸、字号与玻璃通透度都可以按自己的手感调。
- **把回答读成文档**：块级 Markdown、代码高亮、自适应表格、LaTeX、Mermaid 与来源引用都直接长在正文里；划词即可摘抄 / 引用 / 解释 / 翻译 / 接着写，长回答自动生成目录。
- **BYOK，多供应商**：DeepSeek、OpenAI 兼容、OpenAI Responses、Anthropic，以及 Ollama / LM Studio 本地模型。服务商、端点、模型和 Key 都由你管理，Key 用 Android Keystore 加密。
- **本地优先**：会话、附件、资料架、摘抄、统计和备份都在本机；没有第三方统计 / 崩溃上报 SDK，`.paperchat` 备份不包含 API Key。
- **长对话不丢线索**：上下文预算、非破坏性压缩、消息分支、编辑重发、换模型重答与先澄清后回答，让长对话始终可回退、可追溯。
- **公开 Release 默认安全**：不内置任何 API Key，地图能力默认关闭；需要地图时自行编译并携带自己的高德 Key。

如果你每天在手机上读论文、长文或技术文档，希望 AI 回答像一页可批注的纸，而不是一条条聊天气泡，PaperChat 就是为这个场景做的。

## 能做什么

- **纸面体验**：暖白纸色、纸纹、桌面阴影与启动纸面展开；10 种纸张背景、自定义对话背景、深色「夜纸」、字号与玻璃通透度。
- **多供应商对话**：DeepSeek（Responses API，默认）、OpenAI 兼容、OpenAI Responses、Anthropic；支持 Ollama / LM Studio 本地模型。
- **模型管理**：自动拉取模型列表、2026 模型能力预设、启用 / 禁用、设为默认、编辑上下文与输出、添加自定义模型、隐藏 / 恢复。
- **流式阅读**：自研块级 Markdown 渲染、多语言代码高亮、表格自适应列宽、图片、链接、任务列表、引用上标，以及离线 LaTeX 公式与 Mermaid 图表。助手回答里选中文本即可「摘抄 / 引用 / 解释 / 翻译 / 接着写」：只写输入框或摘抄本，绝不自动发送。表格上方可「复制为 Markdown / CSV」；Mermaid 图表与块级公式可「存为图片」到相册 `Pictures/PaperChat/`（纸色背景、24dp 留白）。
- **输入与附件**：图片（相册 / 相机，单条最多 4 张）、PDF 文本层与扫描页、DOCX、CSV（自动识别分隔符，转 Markdown 表格）、XLSX（多工作表按序输出）、PPTX（按页输出文字）、TXT / Markdown；附件随消息持久化并计入上下文预算。
- **草稿持久化**：输入文字与草稿附件按会话保存在本机，切走会话、按 Home 键、进程被系统回收或冷启动后都还在；切回来自动恢复，光标落在末尾、不弹键盘。草稿不进入 `.paperchat`、搜索与统计。
- **资料架**：会话列表（手机全页「会话」或宽屏左栏「纸页」）头部的资料架图标直达，也可从输入区附件菜单「从资料架选择」或设置 → 数据进入。把 PDF（文本层）、DOCX、TXT / Markdown、CSV、XLSX、PPTX 导入本机资料库，按内容哈希去重，之后在任意会话一键挂载：复用已提取文本，不重复解析。可预览、重命名（1–120 字）、删除；扫描版 PDF 与无文字文档拒绝入库（提示直接在会话中发送）。最多 500 份 / 1GB，单文件 ≤ 20MB；导入进度可取消并回滚本次新增。**网页来源也可从阅读页「存入资料架」**：正文保存为 `.md`，新增可空 `sourceUrl` 记录原始域名，同一 URL 或同一正文不重复保存；随 `.paperchat` v8 导出恢复。删除资料不影响历史消息附件，删除会话也不影响资料。
- **PDF 阅读页**：附件预览底部「阅读原文」、资料架 PDF 行内「阅读」进入全幅阅读页（不套 760dp 阅读列，宽度为屏幕减 32dp、最大 1,000dp）。逐页翻页、页码跳转、双指 1×–4× 缩放与双击 2×，记住上次读到第几页（单独 `pdf_reader` 偏好，不进备份）。**顶栏「目录」读取 PDF 自带大纲**，按层级缩进、点击跳页；**「查找」支持全文 / 本页文本层搜索**，先索引当前页再顺序补齐，显示进度与命中片段，可取消、可点结果跳页；扫描件会明确提示没有可搜索的文字层。「本页文字」按页提取文本、可复制或引用到输入框；「问这一页」有文本层时把本页引用块写进输入框（最多 4,000 字，**不自动发送**），扫描页在支持视觉的模型下把当前页作为图片草稿附件加入（遵守单条 4 张 / 总量 10 张）。扫描版 PDF 导入后不再删除原始 PDF，额外保留一个文档附件用于阅读；加密 / 损坏 / 文件丢失有明确错误态与「在系统中打开」。不上传整份 PDF，无新增权限、Room 表、备份字段与第三方库。
- **网页搜索**：DeepSeek Search（默认）与 Bocha；搜索开 / 关两态，首次开启有隐私提示，回答带来源列表与可点击引用。
- **来源阅读页**：点网页来源行即在应用内读纯文本正文（不加载图片、不执行脚本），标题、域名与抓取时间都在顶栏；抓取按「本地缓存 → DeepSeek 正文抓取 → 设备直连」回退，失败给出具体原因与「重试 / 在浏览器打开」。缓存 7 天、200 条 / 20 MB，断网可回看并标「缓存」/「缓存已过期」；正文可选中，复用划词动作（引用写回输入框但不关页、摘抄来源用文章标题）。**读完可点「问整篇」把整篇作为 `.md` 文档草稿加入当前会话**（模型只取前 40,000 字，不自动发送），或点「存入资料架」把正文与原始 URL 存成可跨会话复用的资料。只读 http / https，拒绝带用户名密码与本机 / 内网地址。
- **地图与地点**：`map_search` 工具按关键词或周边检索真实地点，与网页结果共用同一套 `[n]` 引用；首次使用需同意高德隐私政策，未同意时不声明地图工具、不加载地点 / 路线缩略图。设置「地理参照」城市后，「附近」才有确定含义。不申请定位权限。**公开 Release 默认关闭地图能力；如需自编译启用，见下方「地图能力」。**
- **专家系统**：内置写作、翻译、编程、学习、总结、旅行规划 6 位专家；专家由系统提示词与排版 / 事实 / 附件 / 搜索 / 地图 / 澄清规则组成，规则可门控对应入口。
- **先澄清后回答**：发送前识别矛盾、歧义与缺失前提，用一题一屏的多 tab 卡片收集答案；可跳过、取消、恢复，失败时静默降级为直接回答。
- **长对话能力**：上下文预算与裁剪提示、非破坏性 Context Compact 摘要胶囊、非破坏性消息分支、全局与会话级生成参数、继续生成。设置页「生成参数」与「上下文与澄清」各自独立成页。
- **设置页**：只保留高频项（服务商与模型、生成参数、专家、外观、对话开关、资料架、使用统计、存储与备份），按六个分区可折叠，默认展开 AI 服务、外观、对话。
- **显式换模型重答**：回答底部「复制 / 引用 / 重写」之后新增「换模型」，可重试的错误条也有入口（401 / 402、附件不支持、无模型与本地校验错误不显示）。选定后本会话模型立即切换、顶栏同步更新，并以原回答的同级分支重写，原回答与后续分支完整保留，随时可切回。历史含图片时非视觉模型置灰并说明原因；搜索开启而不支持工具的模型只提示「本会话搜索将不可用」；上下文窗口偏小时淡色提示。明确**不做**静默故障转移；无 Room / 备份 / 权限 / 网络变更，用量仍按实际供应商与模型记录。
- **会话内查找与长回答目录**：顶栏「在会话中查找」（消息数 ≥ 8 时出现）按消息逐个跳转并高亮，计数「第 N / 共 M 条」、上一个 / 下一个循环；更早消息未加载时明确提示而不是假装无结果。长回答（≥ 800 字且 ≥ 3 个 H1–H3）在正文顶部生成「目录 · N」，点击滚到对应标题块并高亮。纯本地计算，不建索引、不记录查询历史。
- **会话管理**：搜索（标题 / 预览 / 消息正文 / 澄清答案，结果带命中片段与最近搜索）、置顶、归档、重命名、删除、清空全部、导出 Markdown 或含附件的会话包。
- **历史会话检索**：设置 → 对话 → 「检索历史会话」，默认关闭，首次开启有隐私确认。开启且当前模型支持工具时，模型可调用 `history_search` 在本机过往会话中取证，回答用独立的 `[h1]`…`[h10]` 标注来源；点击历史来源可切回原会话、激活命中分支并高亮。只查本机 Room，排除当前 / 归档会话与附件、推理、澄清、摘要；单次最多 5 条、同会话 2 条，2 秒超时降级。命中片段会随请求发送给当前供应商；关闭后新请求不再声明工具，已有来源仍可回看。引用随 `.paperchat` v8 导出恢复。
- **摘抄本**：会话列表底部「摘抄本 · N」或头部摘抄本图标进入，按天回看摘抄，搜索原文 / 批注 / 来源，补写批注、复制、引用回输入框、导出 Markdown；删除会话不删除摘抄（来源显示失效、保留标题快照），摘抄随 `.paperchat` 备份导出与恢复。入口是助手回答里的划词「摘抄」，一次点击写入，重复内容不重复收录。
- **平板与横屏双栏**：可用宽度 ≥ 840dp 时聊天页左侧常驻会话列表（标题 / 新建 / 摘抄本 / 资料架 / 设置、搜索、置顶与归档折叠、底部「摘抄本 · N」），右侧保留 480–760dp 阅读列，左右用 1px 淡墨线分隔。点左栏会话右侧直接换页，不跳页、不横滑，草稿与滚动位置保留；设置等其他页面仍是 760dp 单列，地图保持全幅。< 840dp 的手机竖屏布局与交互完全没有变化。
- **长期记忆**：设置 → 对话 → 「长期记忆」写一页「关于我」（称呼、语言、职业、回答偏好，最多 4,000 字），开启后随每次对话请求注入系统提示，任何专家下都生效。页面显示字数与 Token 估算、350ms 防抖自动保存、清空需二次确认；上下文弹窗单独列出「其中长期记忆」。记忆只存本机与 `.paperchat` 备份，**每次请求都会发送给当前模型供应商**，关闭后立即不再发送。
- **本地优先**：Room 本地持久化、Keystore 加密密钥、无第三方统计 SDK；`.paperchat` 版本化备份（不含 API Key），以及本地使用统计、年度热力图与按模型单价估算的使用成本。

完整的参数、限制与实现说明见 [功能介绍](./docs/FEATURES.md)。逐步骤操作说明见 [使用手册](./docs/USER-GUIDE.md)。

## 技术栈

- Kotlin 2.4 · Jetpack Compose · Material 3 · 单 Activity 全 Compose
- Room 本地持久化 · OkHttp + Kotlin Serialization 流式协议 · Coil 图片
- 自研块级 Markdown / LaTeX / Mermaid 渲染与流式解析
- Android Keystore AES-GCM 密钥 · 无第三方统计 / 崩溃上报 SDK
- PDFBox 文本与扫描页 · 可选高德地图（自编译启用）；公开 Release 零 Key

## 快速开始

环境：JDK 21、Android SDK、Android 15（API 35）及以上设备或模拟器。

```powershell
# 1. 可选：准备仓库根目录 .env（仅 Debug 构建读取；公开 Release 不读取）
# DEEPSEEK_API_KEY=...
# BOCHA_API_KEY=...
# SILICONFLOW_API_KEY=...
# AMAP_WEB_KEY=...          # 高德 Web 服务 Key，用于地点搜索
# AMAP_ANDROID_SDK_KEY=...  # 高德 Android SDK Key，用于 3dmap 渲染

# 2. 构建
$env:JAVA_HOME='F:\SDK\jdk-21'
.\gradlew.bat :app:assembleDebug

# 3. 安装（小米 / HyperOS 自动确认 USB 安装弹窗）
.\scripts\install-apk.ps1 app\build\outputs\apk\debug\PaperChat-0.4.0-31-debug.apk
```

`scripts/install-apk.ps1` 会在安装期间自动点击小米安全中心的「继续安装」，非小米设备或无需确认时行为与 `adb install -r` 一致。

首次启动会展示三条说明：AI 可能出错、数据仅存本机、搜索与地图会联网。随后在「设置 → 服务商与模型」中配置供应商与模型；Debug 构建检测到 `.env` 中的 DeepSeek Key 时会自动预置可用服务。

> Debug APK 内含 `.env` 中的开发用 Key，仅用于本地体验，不要公开分发。公开 Release 不读取 `.env`、不内置任何 Key，地图能力默认关闭。

### 地图能力（默认关闭）

公开 Release 不包含任何高德 Key，地点检索、地点卡、路线与 3D 地图均不启用。需要地图时自行编译并携带自己的高德 Key：

```powershell
# Debug：在根目录 .env 填 AMAP_WEB_KEY / AMAP_ANDROID_SDK_KEY 后构建
.\gradlew.bat :app:assembleDebug

# Release：显式开启地图并传入两把 Key；Release 不读取 .env，缺一会直接构建失败
.\gradlew.bat :app:assembleRelease `
  "-PenableMap=true" `
  "-PamapWebKey=<你的高德 Web 服务 Key>" `
  "-PamapAndroidSdkKey=<你的高德 Android SDK Key>"
```

高德 Web Key 会随 APK 分发，任何人都能提取；请自行限制配额、监控用量并定期轮换，不要把带 Key 的 APK 公开分发。高德 Android SDK Key 需要按包名与签名 SHA1 在高德控制台登记。

## 文档

| 文档 | 内容 |
| --- | --- |
| [功能介绍](./docs/FEATURES.md) | 按模块说明当前版本已实现的能力、默认值与限制 |
| [使用手册](./docs/USER-GUIDE.md) | 从安装、配置供应商到搜索、专家、备份与故障排查 |
| [需求与设计](./docs/PRD-and-Design.md) | 产品目标、功能需求、视觉规范、数据模型、架构与测试现状 |
| [功能路线图](./docs/ROADMAP.md) | 候选功能池、优先级、边界与验收口径 |
| [需求文档集](./docs/roadmap/README.md) | 路线图逐项展开的行为、数据、边界与验收 |
| [地图接入](./docs/AMap-3DMap-Requirements.md) | 高德地图需求、实施记录与剩余工作清单（Backlog） |
| [构建与发布](./docs/RELEASE.md) | 单元测试、仪器测试、Baseline Profile、Macrobenchmark 与签名发布 |
| [隐私说明](./docs/PRIVACY.md) | 本地数据、Key、网络请求、统计与删除方式 |
| [历史文档归档](./docs/archive/README.md) | 已完成的实施计划与一次性验证记录，仅作历史参考 |

## 开发约定

- **页面切换统一走 `ui/motion/InkPageTransition`**，不要在页面里直接写 `Crossfade`、`AnimatedVisibility`、`AnimatedContent` 或横滑转场。
- 新增页面只需要增加 `PaperPage` 分支和对应的 `when` 分支；时长、覆盖方向、接缝阴影等集中在 `InkTransitionDefaults`，不要在调用点硬编码。
- 当前运行层固定使用 `MotionScale.REDUCED` + `PageTransitionStyle.PAGE_COVER`；`INK_BLUR` 代码保留但关闭入口，恢复前必须重新评审。
- 会话列表从左侧覆盖并向左退出；设置、详情页与摘抄本从右侧覆盖并向右退出；选择其他会话或新建会话从右侧进入。
- 单个元素（列表项、提示条、按钮）的进出使用 `Modifier.inkDissolve`，不要套整页转场。
- **宽屏双栏只走 `feature/chat/AdaptiveChatScaffold` + `ChatPaneLayout.chatPaneFrame`**：可用宽度 ≥ 840dp 时聊天页双栏（左栏 280dp，字体 ≥ 150% 时 320dp；1px `rule` 分隔线；24dp 间距；右栏夹在 480–760dp；整体 ≤ 1,120dp 居中），< 840dp 与 `PaperAdaptivePage` 完全一致；其他页面仍走 `PaperAdaptivePage`，地图保持全幅。不要在页面内各自判断宽度，也不要在调用点硬编码栏宽。
- 宽屏在左栏切换会话不触发页面转场：右栏内容层用 `Modifier.inkDissolve`（`InkTransitionDefaults.PaneSwapDurationMillis`），顶栏标题与左栏选中态立即更新。
- `PaperSurface` 只画一次；页面内容不再自带纸张背景、阴影或圆角。
- **玻璃分三级、静息用纸纱**：`PaperGlassWeight` 的 `Sheet`（顶栏薄带）/ `Thick`（标题、按钮、浮动输入条）之外，`Quiet` 是背后无内容时的静息层级。背后的 Haze 源没有可模糊的内容时传 `quiet = true`（`paperGlass` 内部按 240ms 缓动降到低填充 + `paper` 底色），不要为此另写一套背景色；嵌套控件由 `LocalPaperGlassNestedQuiet` 自动跟随。设置对话背景图的页面不降级。
- 回合导航（R-16）的纯逻辑只在 `feature/chat/ConversationRounds.kt`（分轮 / 首行标题 / 下标映射 / 跳转方式，纯 JVM 可测），界面在 `feature/chat/RoundRail.kt`，尺寸与时长集中在 `RoundRailTokens`。它是对话页的覆盖层，不进 `PaperPage`、不触发页面转场；只导航已加载窗口，不扩窗、不写库、不建索引。新增「当前轮 / 选中轮」口径时改 `ConversationRounds.kt`，不要在 `ChatScreen` 里另写一套。「最少的轮数才显示刻度」的值域与默认值只在 `data/settings/RoundRailRange.kt`（默认 1、范围 1–20），设置读写与纯逻辑都引用它，不要在两处各写一份数字。
- 功能变更时同步更新 `README.md`、`docs/FEATURES.md`、`docs/USER-GUIDE.md` 与 `docs/PRD-and-Design.md` 中受影响的部分；已完成的一次性计划移入 `docs/archive/`。
- 草稿、缓存与临时文件**不进入** `.paperchat` 备份：草稿只存本机 Room 与内部存储，不进入模型上下文、搜索与统计；新增带文件的实体必须进入 `cleanupOrphans` 的已知路径集合。
- 资料架文件在 `filesDir/library/`，与 `filesDir/attachments/` 分开：清理缓存不删资料，孤儿清理只删不在 `library_documents` 里的文件；文档文本提取只走 `DocumentTextExtractor`，资料架与聊天附件共用，不要复制第二套解析。
- 模型单价（`model_prices`）与估算成本是本地派生数据：不新增 Room 表、不改 `UsageRecordEntity`、不新增权限或网络请求；价格按 `(providerName, modelApiName)` 名称快照匹配，成本只用输入 / 输出 Token 线性估算，不参与 `totalTokens`，展示必须带「≈」并标注「估算」。改价后全部历史重算，不缓存结果；不把成本写入 Markdown 导出或会话内容。
- 长期记忆（`memory_enabled` / `memory_text`）是设置数据：上限 4,000 字、不建 Room 表、不进日志 / 统计 / 搜索 / Markdown 导出；注入统一走 `SystemPromptBuilder.build(memory = ...)`，只有对话请求传值，澄清判定、压缩、连接测试等内部请求一律不传。用户原文必须经 `SystemPromptBuilder.memoryBlock` 包 `<user_profile>` 并转义 `</user_profile>`，开关关闭或空文本不产生任何字符与空行；备份字段随 `FORMAT_VERSION` 演进（当前 v8）。
- 换模型重答（R-12）的判定只有一个来源：`feature/chat/ModelSwitch.kt` 的 `ModelSwitchRules`（入口门控、错误可重试分类、不兼容 / 上下文 / 工具提示）。不要在 `MessageItem`、`ErrorBanner` 或 `ChatScreen` 里另写 `if`。模型是**会话级**设置：切换后顶栏立即更新、不同步全局默认模型、不回填历史统计；`ChatViewModel.confirmModelSwitch` 先复用 `applyModelSelection`（`selectModel` 的校验写库）再走 `regenerate` 的同级分支，失败不回滚。不做静默故障转移。
- 来源阅读页（R-07）的抓取与缓存只走 `data/reader/`：URL 安全与规范化在 `ReaderUrls`、HTML → 文本在纯 JVM 的 `HtmlReader`、缓存在 `ReaderCache`（`cacheDir/reader/`）、顺序与回退在 `ReaderRepository`、直连传输规则在 `DirectPageFetcher`。不要在页面里另写一套 URL 判断或正文提取；阅读页不引入 WebView、不加载图片 / 脚本，缓存不进入 `.paperchat`、备份、统计与模型上下文。来源行点击只走 `MessageItem(onOpenWebSource)`，`[n]` 上标仍只展开来源。
- PDF 阅读页（R-13）的纯规则只在 `data/pdf/PdfReaderRules.kt`（sourceKey、页码边界、跳页校验、4,000 / 20,000 字截断、`文件名 · 第 N 页`、问这一页草稿拼接、图片配额判定），渲染在 `PdfPageRenderer`（`PdfRenderer` + `ParcelFileDescriptor`，单线程 + 锁，最长边 2,048px、白底 ARGB_8888、`RENDER_MODE_FOR_DISPLAY`），本页文字在 `PdfPageTextReader`（PDFBox `PDFTextStripper` 单页），页码偏好在 `PdfPagePreferences`（`pdf_reader` SharedPreferences，仅按 `attachment:<id>` / `library:<id>` 记录页码，不进备份）。`PaperPage.PdfReader` 与地图一样是全幅特例，放在 `PaperAdaptivePage` 之外；`AttachmentViewerDialog` 与资料架只在「PDF 且本地文件可读」（`PdfReaderRules.canReadPdf`）时显示阅读入口，旧扫描件没有原始 PDF 时自然不显示。扫描版导入保留源 PDF 与额外 `DOCUMENT` 附件的行为在 `AttachmentProcessor.importPdf`，不要改回删除源文件。
- 阅读闭环（R-15）的纯规则集中在 `ReaderArticleRules`（文件名 / 40,000 字截断 / 哈希 / 门控）、`PdfOutlineRules`（目录扁平化与上限）、`PdfSearchRules` / `PdfSearchIndex`（查找归一化、命中、片段与稀疏索引）。「问整篇」只走 `AttachmentProcessor.importReaderArticle` 生成 `DOCUMENT` 草稿，不写输入框、不自动发送；「存入资料架」只走 `LibraryRepository.saveReaderPage`，先按 URL 再按内容哈希去重，`sourceUrl` 随 Room v22 / `.paperchat` v8 迁移。PDF 目录只读自带大纲；查找先索引当前页再顺序补齐，索引与结果不写数据库、不进备份。不要把正文直接塞进输入框，也不要在调用点另写第二套去重 / 截断规则。
- **本地二进制依赖（`app/libs/*.aar`）必须通过 `.\scripts\verify-local-libs.ps1` 校验**：校验和、用途与来源记录在 `app/libs/README.md`，替换 AAR 后必须重新计算校验和、更新该文件并跑 Mermaid 相关测试。

## 测试与发布

```powershell
# 单元测试
.\gradlew.bat :app:testDebugUnitTest

# 仪器测试（Room、迁移、Compose UI）
.\gradlew.bat :app:connectedDebugAndroidTest

# Lint
.\gradlew.bat :app:lintDebug

# Debug 构建
.\gradlew.bat :app:assembleDebug

# 发布前校验：APK 不含任何 Key，且不是 Debug 签名
.\scripts\verify-release-apk.ps1 -ApkPath app\build\outputs\apk\release\PaperChat-0.4.0-31-release.apk
```

版本号采用 `n.n.n-x`，除非明确要求否则只递增 `x`；开发版仍使用 Debug 构建，对外发布使用无 Key 的 Release 构建并配置正式签名。Baseline Profile、Macrobenchmark、Release 构建与 GitHub Releases 发布流程见 [构建与发布](./docs/RELEASE.md)。

## 反馈

- Bug、功能建议：请提交 GitHub Issues。
- 安全漏洞或密钥泄露：不要公开贴 Key，请按 [SECURITY.md](./SECURITY.md) 私密报告。

## 本版暂未包含

语音输入与朗读、定时备份、跨设备同步、分享、外部平台导入、应用商店上架。Gemini 不再支持；Anthropic 协议仍可作为自定义供应商协议使用。完整限制见 [功能介绍](./docs/FEATURES.md#13-暂未包含)。

## License

[MIT](./LICENSE) © 2026 PaperChat contributors
