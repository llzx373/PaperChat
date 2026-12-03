# PaperChat 功能路线图

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.0 |
| 日期 | 2026-11-19 |
| 状态 | 候选池；只表达优先级，不代表排期承诺 |
| 基线版本 | `0.4.0-31` |
| 目标版本 | `1.0.0` |
| 关联文档 | [README](../README.md)、[功能介绍](./FEATURES.md)、[需求与设计](./PRD-and-Design.md) |

本文回答一个问题：在「把 AI 对话放回纸上」这个目标下，接下来还值得做什么。

每项功能已展开为独立需求文档，见 [需求文档集](./roadmap/README.md)。真正开工时，以对应需求文档为准补齐协议、数据模型、迁移、测试与文档同步，完成后按约定并入 `FEATURES.md`、`USER-GUIDE.md` 与 `PRD-and-Design.md`，一次性实施计划移入 [archive](./archive/README.md)。

---

## 1. 现状判断

当前版本已经把「问」和「看」做得很深：多供应商流式对话、消息分支、Context Compact、澄清、搜索与引用、地图、离线公式与 Mermaid、附件、备份、使用统计。

真正的缺口不在对话能力，而在**纸上的第二层：读、摘、找、存**。

- 回答读得完，但读到的句子留不下来：引用是整条消息级，选中文本只能走系统复制。
- 文档每次都要重新投喂：同一份 PDF 换个问题就要再传一次。
- 搜索来源点开就离开应用：`[n]` 跳到浏览器，阅读与追问被切断。
- 长对话只能靠滚：全局会话搜索有，会话内定位没有；长回答没有目录。
- 草稿只在内存：进程回收即丢失。
- 统计只有 Token，没有钱。

这些都不是「加一个聊天功能」，而是让一次对话变成可复用资料。它们与现有设计原则天然一致，不需要引入 Tab、卡片流或新的首页。

## 2. 优先级原则

1. **加强「纸」，而不是增加「应用」。** 新能力优先做成同一张纸上的一个页面、一段浮层或一个动作，不新增导航层级。
2. **阅读与写作闭环优先于更多模型能力。** 用户已经能问到答案，下一步是让答案可读、可摘、可找、可带走。
3. **本地可解释优先于自动化魔法。** 宁可是用户手写的一页记忆，也不要静默抽取、无法解释的「智能」。
4. **先做小改动验证价值。** 能用一次选中、一个按钮解决的事，不先建索引、不先上向量库。
5. **不破坏既有承诺。** 本地优先、BYOK、权限最小化、`.paperchat` 可备份、不接第三方统计，任何新功能都不能牺牲这些。

明确不做的方向见 §5。

## 3. 总览

状态标记与 PRD 一致：`[ ]` 未开始；`[~]` 进行中；`[x]` 已交付。

| ID | 功能 | 阶段 | 用户价值 | 成本 | 需求文档 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| R-01 | 划词动作层 | 近期 | 选中即用，打通引用、摘抄与改写 | 小 | [R-01](./roadmap/R-01-selection-actions.md) | `[x]` |
| R-02 | 摘抄本 | 近期 | 把读到的句子沉淀成自己的资料 | 小–中 | [R-02](./roadmap/R-02-excerpt-book.md) | `[x]` |
| R-03 | 会话内查找与长回答大纲 | 近期 | 长对话与长回答可定位 | 小 | [R-03](./roadmap/R-03-find-and-outline.md) | `[x]` |
| R-04 | 草稿持久化 | 近期 | 进程回收不丢输入与草稿附件 | 小 | [R-04](./roadmap/R-04-draft-persistence.md) | `[x]` |
| R-05 | 表格与图表动作 | 近期 | 表格可复制、图表可存图 | 小 | [R-05](./roadmap/R-05-table-and-figure-actions.md) | `[x]` |
| R-06 | 资料架 | 中期 | 文档一次导入、跨会话复用 | 中 | [R-06](./roadmap/R-06-document-library.md) | `[x]` |
| R-07 | 来源阅读页 | 中期 | 不离开应用就能读来源并追问 | 中 | [R-07](./roadmap/R-07-source-reader.md) | `[x]` |
| R-08 | 使用成本估算 | 中期 | BYOK 用户看得到每条回答花了多少 | 中 | [R-08](./roadmap/R-08-cost-estimate.md) | `[x]` |
| R-09 | 长期记忆页 | 中期 | 跨会话的稳定偏好，可看可改可删 | 小–中 | [R-09](./roadmap/R-09-memory-page.md) | `[x]` |
| R-10 | CSV / XLSX / PPTX 附件 | 中期 | 表格与演示文稿直接丢进来问 | 小–中 | [R-10](./roadmap/R-10-office-formats.md) | `[x]` |
| R-11 | 平板与横屏双栏 | 中期 | 大屏阅读时列表与正文并存 | 中 | [R-11](./roadmap/R-11-adaptive-two-pane.md) | `[x]` |
| R-12 | 显式换模型重答 | 中期 | 失败或不满意的回答可换模型重来 | 小 | [R-12](./roadmap/R-12-explicit-model-switch.md) | `[x]` |
| R-13 | PDF 阅读页 | 远期 | 论文逐页阅读、选段提问 | 大 | [R-13](./roadmap/R-13-pdf-reader.md) | `[x]` |
| R-14 | 历史会话检索工具 | 远期 | 让模型在本地历史里找答案并给出处 | 大 | [R-14](./roadmap/R-14-history-search.md) | `[x]` |
| R-15 | 阅读闭环补全 | 近期 | 读完来源可整篇追问、存入资料架；PDF 可目录定位与查找 | 中 | [R-15](./roadmap/R-15-reading-loop.md) | `[x]` |
| R-16 | 回合导航 | 近期 | 长会话右缘刻度定位每一轮 | 小 | [R-16](./roadmap/R-16-round-rail.md) | `[x]` |

阶段只表示建议顺序：近期是下一批可独立交付的小步；中期需要一次完整的设计；远期需要先做技术验证再决定是否立项。

---

## 4. 条目

### R-01 划词动作层 `[x]`

- **交付**：0.4.0-26 开发版。自定义项并入系统文本菜单（不新造动作条 / 悬浮球），实现口径见 [`PRD §3.15`](./PRD-and-Design.md) 与 [R-01 文档](./roadmap/R-01-selection-actions.md)，纯逻辑单测见 `SelectionActionsTest`。
- **痛点**：回答里的好句子只能复制；「引用」是整条消息级，想就一句话追问要先手动复制、回到输入框、再粘贴。
- **方案**：正文文本选中后，在系统文本菜单（复制 / 全选）之后追加自定义项：摘抄、引用到输入框、解释、翻译、接着写。动作复用现有引用与发送管道，不新造编辑器，也不画独立动作条。
- **边界**：不引入悬浮球、长按菜单改版或富文本编辑；不自动执行动作，所有结果都先落进输入框，由用户确认发送。
- **验收**：选中一段中文、英文、代码分别可用；引用后输入框出现带出处的引用块；菜单项在流式 / 澄清 / 编辑态按文档隐藏；与分支、流式、澄清期间的状态互斥规则一致。
- **依赖**：R-02（摘抄动作）、现有 `Modifier.selection` 与 `LocalClipboardManager`。

### R-02 摘抄本 `[x]`

- **痛点**：读到的内容无法沉淀。现有导出是整段会话，颗粒度太粗。
- **方案**：新增本地「摘抄本」页：一条摘抄 = 选中文本 + 来源会话 / 消息 / 引用 + 时间 + 可选一句自己的批注。支持按时间与会话查看、全文搜索、导出 Markdown。入口只放在会话列表或设置里的一行，不做常驻入口。
- **边界**：不做标签体系、不做卡片瀑布流、不做云同步；摘抄不进入模型上下文，除非用户主动引用回输入框。
- **验收**：摘抄随 `.paperchat` 备份导出与恢复；删除会话不删除摘抄（只标记来源失效）；搜索结果可跳回原消息并激活所在分支。
- **依赖**：Room 迁移、备份格式扩展、`ConversationRepository` 搜索；需要更新 `PRD` 数据模型与 `PRIVACY`。

### R-03 会话内查找与长回答大纲 `[x]`

- **交付**：0.4.0-26 开发版。查找栏与长回答目录的实现口径见 [`PRD §3.16`](./PRD-and-Design.md)，纯逻辑单测见 `ConversationFindTest`；标题锚点复用 `BringIntoViewRequester` 并带「滚不到就退回消息顶部」的自检与降级。
- **痛点**：全局搜索能找会话，但找不着「当前这段长回答里的那句话」。顶栏现有放大镜是搜索开关，不是查找。
- **方案**：会话页新增「本会话内查找」：输入即高亮，显示第 N / 共 M 个命中，上一个 / 下一个跳转并滚动定位。长回答按已有标题块生成一份页边目录，点击跳转。两者共用现有滚动定位与高亮机制。
- **边界**：不替换全局会话搜索，不建 FTS 索引（`Fts-Spike.md` 已评估不实施）；大纲只取标题，不解析正文语义。
- **验收**：中文、英文、代码块内文本可命中；命中计数准确；跳转后目标消息在视口内且高亮可消退；流式期间不卡顿、不重复解析。
- **依赖**：`MarkdownParser` 的 heading 块、`ChatScreen` 的 `LazyColumn` 定位逻辑。

### R-04 草稿持久化 `[x]`

- **状态**：已交付（开发版）。实施口径见 [R-04 草稿持久化](./roadmap/R-04-draft-persistence.md) 与 `PRD-and-Design.md` §3.17；JVM 单测与仪器测试已编译，设备侧运行未执行。
- **痛点**：输入文本与草稿附件只存在 `ChatUiState`，进程回收、系统杀后台或崩溃后全部丢失。
- **方案**：按会话保存草稿文本与草稿附件引用；重新进入会话或冷启动时恢复；发送成功、手动清空或删除会话时删除草稿。
- **边界**：不同步到备份（草稿不是资料）；不为草稿新建附件文件，只引用已落盘的草稿文件；编辑历史消息时不恢复旧草稿。
- **验收**：输入后强杀进程，重进会话文本与附件仍在；发送成功后草稿为空；删除会话后草稿文件和记录一并清理；不产生孤儿文件。
- **依赖**：Room 迁移或 DataStore；启动时孤儿文件清理逻辑需要覆盖草稿。

### R-05 表格与图表动作 `[x]`

- **交付**：0.4.0-26 开发版。表格上方 40dp 工具条提供「复制为 Markdown / CSV」；Mermaid 与块级公式的复制按钮改为「更多」菜单并新增「存为图片」（纸色背景 + 24dp 留白，写入 `Pictures/PaperChat/`）。相册写入统一收敛到 `ui/component/GallerySaver.kt`。纯逻辑单测见 `TableExportTest`，Compose 仪器测试见 `TableActionsTest`，实现口径见 [`PRD §3.4 FR-RENDER-07`](./PRD-and-Design.md)。
- **痛点**：代码块、Mermaid、公式都有「复制」，表格没有；图表只能看，带不走。
- **方案**：表格块补「复制为 Markdown / CSV」；Mermaid 与块级公式补「存为图片」，走现有保存到相册能力；流式未闭合时动作不出现。
- **边界**：不做表格内编辑、排序与筛选；不做图表缩放交互；不改变现有渲染布局。
- **验收**：宽表复制后 Markdown 结构正确、CSV 转义符合 RFC 4180；深色模式下存图仍是纸色主题；动作只在块完整时出现。
- **依赖**：`MarkdownBlockView` 的块级容器、现有相册写入代码。

### R-06 资料架 `[x]`

- **痛点**：文档是「随消息一次性投喂」。同一份 PDF 每问一次都要重新选择、重新提取，且重复占用附件存储。
- **方案**：把导入的文档保存为本地「资料」：按内容哈希去重，保留提取文本与原文件引用；对话输入区的附件面板增加「从资料架选择」；资料可重命名、删除、查看提取文本；随 `.paperchat` 备份导出。
- **边界**：不做分块、不做向量索引、不做自动摘要；资料架只是让同一份文档可被多次挂载，上下文预算仍按现有规则计算；不新增云端存储。
- **验收**：同一文件重复导入只保留一份并提示；删除被会话引用的资料时有明确确认且不影响历史消息；备份恢复后资料与附件引用有效；存储占用统计包含资料。
- **依赖**：Room 迁移、附件文件管理、备份格式、`AttachmentProcessor`。
- **交付**（开发版）：Room v20 + `library_documents`；`LibraryStore`（`filesDir/library/`）；`DocumentTextExtractor` 与聊天附件共用解析；备份格式 v4；页面 `PaperPage.Library(fromChat)`；扫描版 PDF 拒绝入库；导入 500 份 / 1GB 配额与取消回滚。

### R-07 来源阅读页 `[x]`

- **痛点**：点 `[n]` 直接跳浏览器，阅读与追问被打断，回来还要重新找位置。
- **方案**：点来源先进入纸面阅读页：标题、域名、正文纯文本、原文链接；支持选中文本提问与摘抄（复用 R-01 / R-02）；按 URL 缓存提取结果，可手动刷新。
- **边界**：不引入 WebView、不执行页面脚本、不保存完整 HTML；只保留提取后的纯文本与标题，单篇有长度上限；不绕过付费墙或登录；外链仍只允许 HTTP / HTTPS。
- **验收**：断网时显示缓存正文或明确失败态，不白屏；正文提取失败可一键回退浏览器；阅读页可返回原消息位置；缓存可清理且计入存储占用。
- **依赖**：现有网页正文抓取、一套 HTML → 文本的纯 JVM 提取器、`PaperPage` 新增分支与统一转场。
- **交付**（开发版）：`data/reader/`（`ReaderUrls` 规范化与安全校验、纯 JVM `HtmlReader`、`ReaderCache`（`cacheDir/reader/`，7 天 / 200 条 / 20 MB / LRU）、`DirectPageFetcher`（https + 443、2MB、3 跳、无 Cookie / Authorization / Referer、防 DNS 重绑定）、`ReaderRepository`（缓存 → DeepSeek `/v1/tools/fetch` → 直连，并发合并））；页面 `PaperPage.Reader(url, title, domain, messageId, citationIdx)` + `ReaderViewModel` + `ReaderPage`（760dp、覆盖进入 / 向右退出、顶栏「在浏览器打开」与「更多」、缓存标记、选中复用 `MarkdownSelectionAction`）；`SourceRow` 点击进入阅读页、非法 URL 行内提示并保留浏览器入口，`[n]` 上标与地点 / 路线卡行为不变；来源区展开状态提升到 `ChatScreen`，返回后保持；摘抄 `sourceTitle` 用来源标题。无新增权限、无 Room / 备份变更。实施口径见 [R-07 文档](./roadmap/R-07-source-reader.md) 与 `PRD-and-Design.md` §3.5 FR-SEARCH-05；JVM 单测 `HtmlReaderTest` / `ReaderUrlsTest` / `ReaderCacheTest` / `ReaderRepositoryTest` / `DirectPageFetcherTest` / `ReaderPageStateTest`，Compose 仪器测试 `ReaderPageTest` 已编译，设备侧运行未执行。

### R-08 使用成本估算 `[x]`

- **痛点**：统计已经有 Token 与模型，但用户不知道「这条回答花了多少钱」，BYOK 下这是最实际的反馈。
- **方案**：为每个模型维护一张本地单价表（输入 / 输出，每百万 Token，币种），支持手动编辑与恢复空值；回答底部与统计页显示估算成本；没有单价时显示「未设置单价」，不按 0 处理。
- **边界**：不做联网汇率、不从服务商拉取账单、不把估算当作结算依据；不改变现有用量记录结构，成本是展示层与设置层的派生值。
- **验收**：单价修改后历史统计按当前单价重算并明确标注「估算」；缓存命中价等复杂计费只作为可选字段，缺省不猜；备份包含单价表。
- **依赖**：`UsageRecordEntity`、设置存储与备份模型；单价表 UI 可放在模型编辑页。
- **交付**（开发版）：`ModelPrice` / `ModelPrices`（`SettingsStore` key `model_prices`，无 Room 表）；纯函数 `data/usage/CostCalculator.kt`；价格编辑页 `PaperPage.ModelPrices`（统计页右上角「单价」进入，含历史模型与搜索）；统计页「估算成本」行与模型行金额、上下文弹窗「本会话估算成本」、单条回答 ` · ≈¥0.0042`；备份格式 v5（`settings.modelPricesJson`，REPLACE 替换 / MERGE 本地优先）。实施口径见 [R-08 文档](./roadmap/R-08-cost-estimate.md) 与 `PRD-and-Design.md` §3.10 FR-USAGE-02；JVM 单测 `CostCalculatorTest` / `ModelPricesTest` / `ModelPricesBackupTest`，Compose 仪器测试已编译，设备侧运行未执行。

### R-09 长期记忆页 `[x]`

- **交付**（开发版）：`SettingsStore` 新增 `memory_enabled` / `memory_text`（无 Room 表，写入按 Unicode 码点截断到 4,000 字）；`SystemPromptBuilder.build(memory)` 注入 `<user_profile>` 块（无专家「身份 → 记忆 → 排版 → 事实 → 附件 → 续写 → 搜索 → 地图 / 时间」，有专家「专家原文 → 记忆 → 已启用规则」，澄清判定 / 压缩 / 连接测试等内部请求不注入）；新页面 `PaperPage.Memory`（开关、多行编辑器、字数与 Token、清空二次确认、350ms 防抖自动保存）；`ContextUsage.memoryTokens` 与弹窗「其中长期记忆 ≈ N tokens」（已含在系统提示内，不重复计入）；备份格式 v6（REPLACE 用备份值，MERGE 本地优先且开关取 OR）。实施口径见 [R-09 文档](./roadmap/R-09-memory-page.md) 与 `PRD-and-Design.md` §3.2 FR-CHAT-11；JVM 单测 `MemoryPromptTest` / `MemoryUsageTest` / `MemoryBackupTest`，Compose 仪器测试已编译，设备侧运行未执行。
- **痛点**：称呼、语言、职业、写作偏好每开一个新会话都要重复交代。专家解决的是「角色」，不是「我是谁」。
- **方案**：设置中新增一页可编辑的「关于我」，若干条自由文本；开启后注入系统提示，并在上下文用量弹窗中单独列出占用。支持临时关闭，不改动历史请求。
- **边界**：**不做静默自动记忆、不做后台抽取、不做向量检索**；内容只保存在本机，随备份导出；不覆盖专家提示词，只作为附加层；用户必须能看到实际注入了什么。
- **验收**：开启 / 关闭后新请求的系统提示正确；内容变化实时生效但不重写历史消息；超长时有字数上限与提示；导出的 Markdown 不含记忆内容（除非用户主动勾选）。
- **依赖**：`SystemPromptBuilder`、`SettingsStore`、上下文预算展示。

### R-10 CSV / XLSX / PPTX 附件 `[x]`

- **交付**：0.4.0-26 开发版。三种格式都走 `AttachmentKind.DOCUMENT`，解析器位于 `data/attachments/office/`（纯 JVM，可单测）；CSV 用 RFC 4180 状态机，XLSX / PPTX 用 `ZipFile` + 自写 XML 扫描器（不引入依赖、不解析 DTD 与外部实体）。限制与回归口径见 [`FEATURES §3.2 / §3.3`](./FEATURES.md)、[`PRD FR-INPUT-03`](./PRD-and-Design.md) 与 [R-10 文档](./roadmap/R-10-office-formats.md)；JVM 单测 `CsvParserTest` / `XlsxParserTest` / `PptxParserTest` / `OfficeZipSecurityTest`，仪器测试已编译，设备侧运行未执行。
- **痛点**：附件只到 PDF / DOCX / TXT / Markdown。表格与演示文稿是学生和知识工作者的高频输入。
- **方案**：CSV 按 RFC 4180 解析，自动识别逗号 / 制表符 / 分号与 UTF-8 / UTF-16 / GB18030；XLSX 读取共享字符串与单元格文本；PPTX 读取每页文本。统一转为文本或 Markdown 表格，套用现有 20MB / 40,000 字符限制。
- **边界**：不计算公式、不渲染图表、不提取嵌入图片与批注；扫描件仍走 PDF 渲染为图片的现有路径；不新增第三方重型解析库，优先复用现有 ZIP / XML 能力。
- **验收**：中文 CSV、含引号与换行的字段解析正确；多工作表按顺序输出并标注表名；超大表格截断有提示；类型识别失败时回退为纯文本并提示。
- **依赖**：`AttachmentProcessor`、`AttachmentKind`、附件展示与导出。

### R-11 平板与横屏双栏 `[x]`

- **交付**：0.4.0-26 开发版。聊天页改走 `feature/chat/AdaptiveChatScaffold`，断点与尺寸集中在 `ChatPaneLayout.kt`（`ChatPaneTokens` / `chatPaneFrame`）：≥ 840dp 双栏（左栏 280dp、字体 ≥ 150% 时 320dp；1px `rule` 分隔线 + 24dp 间距；右栏 480–760dp；整体 ≤ 1,120dp 居中），< 840dp 与 `PaperAdaptivePage` 完全一致；其余页面仍单列居中，地图保持全幅。会话列表内容抽成 `ConversationListContent`，手机页 `ConversationsPage` 与左栏 `ConversationPane` 共用；左栏切换会话只换右栏内容（`inkDissolve`，`InkTransitionDefaults.PaneSwapDurationMillis` = 180ms），不调用 `navigateTo`、不触发页面转场。验证：JVM 单测 `ChatPaneLayoutTest`；仪器测试 `AdaptiveTwoPaneTest`（839 / 840dp、左栏选中态、搜索、新建、切换会话、断点切换保持输入，已编译、无设备未运行）；`testDebugUnitTest` / `assembleDebug` / `compileDebugAndroidTestKotlin` 通过。详见 [`FEATURES §2.9`](./FEATURES.md)、[`PRD §4.5.7`](./PRD-and-Design.md) 与 [R-11 文档](./roadmap/R-11-adaptive-two-pane.md)。
- **痛点**：平板与横屏下正文仍是一条窄列，左侧空间被浪费；阅读长回答时缺少上下文导航。
- **方案**：按窗口宽度分级：≥ 840dp 时左侧常驻会话列表、右侧保持最多 760dp 阅读列；窄屏行为完全不变。左栏不放大纲，长回答目录仍由 R-03 在消息内提供。
- **边界**：不引入底部 Tab、三栏、拖拽分栏或新导航栈；不引入 Material3 Adaptive 或新导航库；不改变页面转场模块；其他页面不显示左栏，地图仍全幅。
- **验收**：折叠 / 展开窗口时状态不丢；双栏下切换会话不跳页、草稿与滚动位置正确；页面转场仍走 `InkPageTransition`；系统字体 200% 与横屏组合不截断；手机竖屏零回归。
- **依赖**：`PaperAdaptivePage`（其他页面复用）、`InkPageTransition` / `inkDissolve`、`ChatViewModel.selectConversation`；折叠屏、分屏与字体 200% 仍需真机人工验收。

### R-12 显式换模型重答 `[x]`

- **痛点**：回答失败或不满意时，只能在顶栏切模型后重新提问；没有「保留这次问题、换个模型再答一次」的动作。
- **方案**：错误条与助手消息菜单增加「换模型重答」，打开已启用模型列表，选定后以同一父节点创建新的助手分支，并记录使用的模型。
- **边界**：**不做静默故障转移**——不允许在用户不知情时切换模型或供应商；不在流式中途切换；不改写已有分支。
- **验收**：重答生成同级分支，原回答完整保留；分支切换器显示正确；统计按实际模型记录；未配置其它模型时入口不出现。
- **依赖**：消息分支、`ProviderRepository`、`ChatViewModel.rewrite` 路径。
- **交付**：0.4.0-26 开发版。判定集中在 `feature/chat/ModelSwitch.kt`（`ModelSwitchRules` 纯逻辑：入口门控、错误可重试分类 `ModelSwitchErrorKind`、不兼容 / 上下文 / 工具提示的列表计划）；对话框 `ModelSwitchDialog`（独立 `Dialog`、纸色圆角 20dp、最高 70% 屏、内部 `LazyColumn`）；`ChatViewModel.openModelSwitch` / `confirmModelSwitch` / `dismissModelSwitch` 复用 `selectModel` 的校验写库与 `regenerate` 的同级分支重写。验证：JVM 单测 `ModelSwitchRulesTest`；仪器测试 `ChatViewModelTest`（R-12 四例）、`ModelSwitchDialogTest`、`MessageSwitchModelEntryTest`、`ErrorBannerSwitchModelTest`（已编译、无设备未运行）；`testDebugUnitTest` / `assembleDebug` / `compileDebugAndroidTestKotlin` 通过。详见 [`FEATURES §2.1`](./FEATURES.md)、[`PRD FR-CHAT-12`](./PRD-and-Design.md) 与 [R-12 文档](./roadmap/R-12-explicit-model-switch.md)。

### R-13 PDF 阅读页 `[x]`

- **交付**（开发版，0.4.0-26 代码线）：`data/pdf/` 纯规则 + `PdfRenderer` 单页渲染 + PDFBox 单页文本 + `pdf_reader` 页码偏好；`PaperPage.PdfReader` 全幅阅读页（翻页 / 跳页 / 1×–4× 缩放 / 本页文字弹层 / 问这一页）；扫描版 PDF 导入保留源文件并额外生成 `DOCUMENT` 附件；附件预览「阅读原文」与资料架「阅读」入口。无新增权限、Room 表、备份字段与第三方库。限制与回归口径见 [`FEATURES §3.5`](./FEATURES.md)、[`PRD FR-INPUT-06`](./PRD-and-Design.md) 与 [R-13 文档](./roadmap/R-13-pdf-reader.md)。

- **痛点**：现在 PDF 只提取前 10 页、最多 40,000 字符，扫描件按页转图。用户看不到原文，也无法就某一页追问。
- **方案**：新增 PDF 阅读页：`PdfRenderer` 逐页渲染、页码跳转、缩放；有文本层时支持选段提问 / 摘抄，扫描页支持「问这一页」（按现有图片上限发送）；记住上次阅读页。
- **边界**：不做批注、手写、目录识别、跨页文本选择；不常驻多页位图，只缓存当前页与相邻页；不替代系统 PDF 阅读器，也不承诺完整文档解析。
- **验收**：100 页文档可稳定翻页，内存不随页数线性增长；旋转与返回重进不崩；扫描页提问遵守单条 4 张 / 总量 10 张限制；大文件有明确上限与提示。
- **依赖**：`PdfRenderer`、`PaperPage` 新分支、附件查看器；需要真机内存与低端机验证。

### R-14 历史会话检索工具 `[x]`

- **交付**：0.4.0-26 开发版。`history_search` 默认关闭，首次开启需隐私确认；仅在开关开启且模型支持工具时声明，与网页 / 地图工具共享轮次上限。查询只读本机 Room（排除当前与归档会话，同会话最多 2 条、总数最多 5 条、2 秒超时降级），结果以 `<history_results>` 数据块注入；回答使用独立 `[hN]` 编号，来源区新增「历史会话」分组，点击可切换会话、激活命中分支并高亮。Room v21 增加历史引用字段，`.paperchat` v7 支持引用映射与源缺失丢弃。纯逻辑见 `data/history/HistorySearch.kt`，测试见 `HistorySearchTest` / `HistoryBackupCodecTest`，实现口径见 [`PRD FR-CHAT-13`](./PRD-and-Design.md) 与 [R-14 文档](./roadmap/R-14-history-search.md)。

- **痛点**：过去问过的结论找不回来；全局搜索是给人看的，模型无法在自己的历史里取证。
- **方案**：新增本地工具 `history_search`：按关键词检索会话标题与消息正文，返回带会话标题、时间、消息 ID 的片段；模型在回答中以 `[h1]` 引用，点击跳回原消息并激活分支。默认关闭，开启时明确告知「检索结果会随请求发送给当前供应商」。
- **边界**：只查本机 Room，不上传索引、不建向量库、不做跨设备；不做自动记忆写入；关闭搜索或专家规则不允许时不声明该工具；结果条数与长度受限。
- **验收**：命中可跳转且分支正确；删除会话后不再命中；工具结果注入不突破现有上下文预算；关闭开关后请求中不再出现工具声明。
- **依赖**：Room 查询、引用渲染扩展、隐私提示与 `PRIVACY.md` 更新；建议先做一次只读原型验证召回质量。

---

### R-15 阅读闭环补全 `[x]`

- **交付**：`0.4.0-27` 开发版。三件事合并为一个候选、四个切片实施：
  - **R-15A 来源「问整篇」**：阅读页把整篇正文写成 `.md` 的 `DOCUMENT` 草稿附件；完整正文落盘、模型可见前 40,000 字，成功返回对话页并聚焦输入框，不自动发送。
  - **R-15B 来源「存入资料架」**：正文保存为 `md` 资料并记录可空 `sourceUrl`；Room v22、`.paperchat` v8；先按 URL、再按内容哈希去重，同一来源不覆盖旧快照。
  - **R-15C PDF 目录与查找**：目录读取 PDF 自带大纲；查找支持全文 / 本页文本层搜索，先索引当前页再顺序补齐，可取消、可点结果跳页，带页数 / 字符 / 时间上限。
- **边界**：不做网页自动分块 / RAG、不做 OCR、不做 PDF 批注 / 连续滚动 / 持久索引；无新增权限、网络请求或第三方库。
- **验收**：`testDebugUnitTest`（739 个 `@Test`，本次实际运行 726 个用例）、`assembleDebug`、`compileDebugAndroidTestKotlin`、`lintDebug` 通过；仪器测试与真机性能、字体 200%、TalkBack 仍按现有搁置策略待执行。
- **文档**：[R-15 设计文档](./roadmap/R-15-reading-loop.md)、[`PRD §3.18`](./PRD-and-Design.md)。

---

### R-16 回合导航 `[x]`

- **交付**：`0.4.0-29` 开发版。对话页右缘一列淡墨刻度标出已加载窗口内的每一轮，点开是贴右缘的横条面板，点行跳到那一轮；轮次由 `feature/chat/ConversationRounds.kt` 从已加载消息现算，界面在 `feature/chat/RoundRail.kt`，尺寸与时长集中在 `RoundRailTokens`。刻度显隐门槛为可设置项（默认 1 轮，范围 1–20，定义在 `data/settings/RoundRailRange.kt`）。
- **边界**：只导航已加载窗口（初始 30 条），更早的消息由面板顶部「加载更早」显式触发；无 Room 表、无索引、无网络请求，仅在备份里新增两个设置字段 `roundRailEnabled` 与 `roundRailMinRounds`。无拖拽擦洗、缩略图、失败轮标记。
- **验收**：JVM 单测 `ConversationRoundsTest`（分轮、首行标题、Markdown 清洗、截断不切代理对、下标映射、越界回退、跳转方式、刻度布局不溢出）与 `RoundRailRangeTest`（门槛默认 1、值域 1–20、越界夹紧）；仪器测试 `RoundRailTest` 已编译、无设备未运行；`testDebugUnitTest` / `compileDebugAndroidTestKotlin` / `lintDebug` 通过。手动验收项（真机刻度位置、面板滚动、远近跳转手感、双栏与横屏）按现有搁置策略待执行。
- **文档**：[R-16 设计文档](./roadmap/R-16-round-rail.md)、[`PRD §4.5.2`](./PRD-and-Design.md)、[`FEATURES §2.11`](./FEATURES.md)。

---

### R-17 玻璃纸面与输入条重排 `[x]`

- **交付**：`0.4.0-31` 开发版，两个切片。
  - **R-17A 顶栏玻璃带与浮动输入条**：顶栏改为薄玻璃带（Haze 采样正文），标题 / 专家 / 模型与顶栏按钮叠厚玻璃片；输入条脱离消息流，由 `feature/chat/ComposerDock.kt` 浮在正文之上，列表底部按实测高度留白，提示条、错误条与澄清状态共用同一块玻璃并向上长高。玻璃令牌集中在 `ui/paper/PaperGlass.kt`（薄带与厚片分级填充、顶部高光、底部暗缘、1–2dp 中性阴影），玻璃带内部控件不再各自采样模糊。「对话按钮不透明度」改为「玻璃通透度」，100% 时玻璃仍可见、模糊常开。
  - **R-17B 新建会话按钮移位**：入口从顶栏移到输入条最左侧（`Icons.Outlined.AddComment` 气泡加号），点击后新建会话并把焦点与键盘送回输入框；`ChatTopBarEnd` 去掉「新对话」图标与窄屏溢出菜单项。
- **边界**：不改消息渲染、不改生成与草稿逻辑；玻璃只有薄带与厚玻璃片两级，不扩展到页面卡片或对话框。宽屏左栏的新建按钮保持原样。
- **验收**：`testDebugUnitTest`（含 `PaperGlassTest`：薄带 0.72 / 厚片 0.88 浅色与 0.80 / 0.92 深色上限、随通透度线性缩放、越界夹紧）、`assembleDebug`、`compileDebugAndroidTestKotlin` 通过；仪器测试 `PaperComposerTest`（新按钮位于输入框左侧并触发回调）与 `ConversationFindTest` 在 Pixel 9 Pro XL (API 36) 上全部通过。深色 / 浅色实机截图人工确认按钮位置与图标风格。
- **文档**：[`PRD §4.1 / §4.2 / §4.5.3`](./PRD-and-Design.md)、[`FEATURES §9`](./FEATURES.md)、[`USER-GUIDE §3.2`](./USER-GUIDE.md)。

---

### R-18 玻璃静息纸纱 `[x]`

- **交付**：`0.4.0-31` 开发版。玻璃新增第三级 `PaperGlassWeight.Quiet`：空会话首屏（输入条）与列表停在顶部（顶栏玻璃带）时，背后是平整纸面、Haze 采不到可模糊内容，玻璃按 240ms 缓动降到低填充纸纱（浅色 50% / 深色 56%、底色改 `paper`、高光 ×0.55、描边 ×0.45、阴影 0.75dp），有内容滚到背后再回到薄带或厚玻璃。过渡是连续量（`glassEffectAlphaBlend`），不是二值开关；`LocalPaperGlassNestedQuiet` 让带内标题、专家、模型与按钮厚片一起跟随。令牌集中在 `ui/paper/PaperGlass.kt`，颜色语义在 `PaperColors.glassQuietFill`。
- **边界**：只作用于对话页的顶栏玻璃带与浮动输入条；其他页面的 `PaperTopBar` 不传 `quiet`，行为不变。设置对话背景图时不降级（照片上低填充会伤可读性）。不改消息渲染、生成逻辑与「玻璃通透度」滑杆的线性缩放关系。
- **验收**：`testDebugUnitTest`（`PaperGlassTest` 8 项：薄带 0.72/0.80、厚片 0.88/0.92、静息 0.50/0.56、线性缩放、连续过渡与越界夹紧）与 `assembleDebug` 通过；在小米 25053RP5CC 真机截图确认空会话浅色/深色、输入中、有消息时厚玻璃、滚到顶部恢复纸纱五个状态。
- **文档**：[`PRD §4.2 透明层级`](./PRD-and-Design.md)、[`FEATURES §10`](./FEATURES.md)、[`USER-GUIDE §3.2`](./USER-GUIDE.md)、[`README 开发约定`](../README.md)。

---

## 5. 非目标

以下方向听起来合理，但与 [PRD §1.5](./PRD-and-Design.md) 或现有设计原则冲突，本路线图不纳入：

| 方向 | 不做的原因 |
| --- | --- |
| 语音输入、语音朗读 | PRD 明确非目标；会改变「安静阅读」的产品形态 |
| 跨设备同步、云端账号、团队协作 | 本地优先是核心承诺，账号体系会重写信任模型 |
| 对外分享、外部平台导入 | PRD 明确非目标；现有导出已覆盖「带走」需求 |
| 自定义搜索提供商（Tavily / Brave / Serper 等） | 搜索面保持两家，避免配置复杂度与合规面扩大 |
| 插件市场、MCP、Agent 编排 | 与「一页纸、少配置」冲突，且会引入不可控的权限与网络行为 |
| 应用内导航、后台定位、足迹记录 | 地图只服务检索与阅读；不申请定位权限 |
| 卡片流首页、每日简报、红点与推送 | 违反「纸是唯一容器」「安静」两条原则 |
| 静默自动记忆、不可见的后台抽取 | 记忆必须可看、可改、可删，否则无法解释模型为什么这么答 |
| 静默模型故障转移 | 换模型会改变回答质量，必须由用户显式触发 |
| 第三方统计、广告、崩溃上报 SDK | 隐私承诺不允许 |

## 6. 取舍建议

如果只能先做三件事：

1. **R-01 + R-02（划词动作与摘抄本）**：一次改动同时解决「读到的留不下」和「追问要复制粘贴」，且能验证摘抄是否真的被使用。
2. **R-06（资料架）**：直击研究者与学生最高频的重复劳动，也是后续 PDF 阅读页的基础。
3. **R-03 + R-04（会话内查找与草稿持久化）**：低成本补齐长对话与随手记录的硬伤，几乎没有设计争议。

不建议同时启动 R-13 与 R-14。两者都需要新的技术验证（PDF 渲染内存、历史检索召回），先各做一个只读原型，再决定是否进入完整设计。

## 7. 完成定义

任何条目交付时至少满足：

- 设计：`PRD-and-Design.md` 增补对应 FR 与数据模型；涉及隐私的功能同步 `PRIVACY.md`。
- 数据：Room 迁移可回滚、旧数据可升级；涉及备份的扩展 `.paperchat` 格式并保留旧版本导入。
- 测试：纯逻辑有 JVM 单测；Room、Compose 与新页面有仪器测试；性能敏感项（PDF、长列表、全文检索）有 Macrobenchmark 或真机验证记录。
- 体验：页面切换走 `InkPageTransition`，元素进出走 `inkDissolve`；触控区域 ≥ 48dp；支持系统字体 200%。
- 文档：同步 `README.md`、`FEATURES.md`、`USER-GUIDE.md`；一次性实施计划完成后移入 `docs/archive/`。
- 状态：本文件把条目改为 `[x]` 并注明交付版本；未交付的边界条件不得静默删除。

## 8. 维护约定

- 本文件只维护**未交付候选**。已交付条目保留一行结论并指向当前文档，不在此重复参数与限制。
- 新增候选必须写清「痛点、方案、边界、验收、依赖」；只写功能名不进入总览表。
- 优先级调整直接改阶段列，不引入日期承诺。
- 与非目标冲突的提议，先在 §5 记录结论，不进入候选池。
