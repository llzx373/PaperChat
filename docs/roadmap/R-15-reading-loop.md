# R-15 阅读闭环补全 设计文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.1（已交付） |
| 日期 | 2026-11-19 |
| 状态 | `[x]` 已交付（`0.4.0-27` 开发版；四个切片） |
| 当前版本 | `0.4.0-27` |
| 当前数据库 | Room v22 |
| 当前备份格式 | `.paperchat` v8 |
| 关联需求 | R-06 资料架、R-07 来源阅读页、R-13 PDF 阅读页 |
| 影响面 | 来源阅读页、聊天附件管道、资料架、PDF 阅读页、Room v22、备份 v8 |
| 新权限 / 新网络 / 新依赖 | 无 / 无 / 无 |

本文把三件事合并成一份可独立切片实施的设计：

- **R-15A 来源「问整篇」**：读完一篇网页来源后，把整篇作为文档草稿加入当前会话，再输入问题发送。
- **R-15B 来源「存入资料架」**：把网页来源的标题、正文与原始 URL 存成本地资料，跨会话复用。
- **R-15C PDF 目录与查找**：读取 PDF 大纲生成目录；在文本层内按全文或本页查找，结果可跳页。

三件事都只扩展已有页面与已有管道，不新增 `PaperPage` 分支、不新增导航层级、不引入 WebView / OCR / 向量检索。

---

## 1. 背景与问题

### 1.1 来源阅读页只读，不能整篇追问

R-07 已把网页来源变成应用内可读的纯文本，但阅读页的动作只有「在浏览器打开 / 刷新 / 复制链接」与划词动作。用户读完整篇文章后，想整体追问「这篇文章的核心论点是什么」「和上面第 3 条来源矛盾吗」，只能：

1. 逐段选中、引用到输入框，操作多次；
2. 或回到浏览器复制全文，再粘贴进输入框。

前者颗粒度太细，后者会把十万字正文直接塞进输入框，既超上下文预算，也让草稿难以编辑。

### 1.2 网页来源读完即走，不能沉淀

R-06 的资料架只接受本地文件导入；R-07 的正文只存在 7 天缓存里，不进入 Room、备份与模型上下文。用户读到一个值得反复引用的网页，无法把它变成和 PDF / DOCX 一样的「资料」，下次换会话还要重新搜索、重新点开。

### 1.3 PDF 只能逐页翻，不能定位

R-13 的 PDF 阅读页已有翻页、跳页、缩放、本页文字与「问这一页」，但没有：

- 目录：论文通常有 3–4 级大纲，逐页翻找一节很慢；
- 查找：想找正文里的一个术语、一句结论，只能一页页打开「本页文字」。

R-13 把「目录识别 / 全文搜索」列为非目标；本设计明确把这两项纳入下一阶段，并保持「只读、不 OCR、不批注」的边界。

---

## 2. 目标与非目标

### 2.1 总目标

1. 让「读到的来源」可以直接变成一次提问的上下文，而不是先复制粘贴。
2. 让「读到的来源」可以变成资料架里的一份资料，跨会话复用、随备份迁移。
3. 让「读一份 PDF」具备目录定位与文本查找，不再只能逐页翻。
4. 全部改动复用现有附件、资料架、备份、PDF 文本提取与页面转场；不新增权限、不新增网络请求、不新增第三方库。

### 2.2 总非目标

- 不做网页正文的自动分块、向量索引、RAG 或「自动摘要整篇」。
- 不做网页登录、付费墙绕过、动态渲染、图片 / 脚本加载；正文仍来自 R-07 的纯文本提取结果。
- 不做 OCR；扫描版 PDF 没有文本层时，查找与目录只按 PDF 自带大纲工作，不生成文字。
- 不做 PDF 批注、手写、书签、跨页选择、连续滚动、页面旋转、夜间反色。
- 不做资料架正文的向量检索；资料仍是「整篇提取文本 + 元数据」。
- 不做自动保存 / 定时抓取来源；「存入资料架」只在用户点击时发生。
- 不改变现有附件发送、`.paperchat` 旧版本兼容、资料架删除语义与 PDF 阅读页的缩放 / 翻页行为。

### 2.3 与既有需求文档的差异

| 文档 | 原边界 | 本设计的调整 |
| --- | --- | --- |
| R-07 | 明确不做「问整篇」，避免一次发送超长正文 | R-15A 以**文档草稿附件**形式加入，不把正文写进输入框；仍不自动发送 |
| R-13 | 明确不做目录识别与全文搜索 | R-15C 增加 PDF 自带大纲目录与文本层查找；仍不做 OCR / 批注 |
| R-06 | 资料只从本地文件导入 | R-15B 增加「网页来源 → 资料」入口；资料格式仍是受支持的 `md`，文件与备份管道不变 |

---

## 3. 总体设计

### 3.1 三个子项的关系

```text
R-07 来源阅读页
  ├── R-15A 问整篇 ──→ 聊天附件管道（DOCUMENT 草稿）
  └── R-15B 存入资料架 ──→ 资料架（md + sourceUrl）──→ R-06 挂载 / 备份

R-13 PDF 阅读页
  └── R-15C 目录 + 查找 ──→ PDFBox 大纲 / 逐页文本
```

- R-15A 与 R-15B 共用「来源文章」这个输入模型，但落点不同：前者进入会话附件，后者进入资料库。
- R-15C 与 R-15A/B 没有数据依赖，可并行实施；共用 `PdfPageTextReader` 的文档实例。
- 三者都不改变页面栈：来源阅读页与 PDF 阅读页仍是已有 `PaperPage` 分支，新增交互只使用页内动作行与底部弹层。

### 3.2 设计原则对齐

| 原则 | 落地 |
| --- | --- |
| 纸是唯一容器 | 不新增首页、Tab、卡片流；动作行与底部弹层都在现有纸面上 |
| 浮现，而非弹出 | 新按钮用文字按钮；弹层使用现有 `ModalBottomSheet`；不新增整页转场 |
| 阅读优先 | 来源动作行不挤压正文；PDF 目录 / 查找默认不遮挡页面，用户主动打开 |
| 本地可解释 | 保存到资料架是显式动作；不做静默抓取、自动摘要、不可见缓存 |
| 不破坏承诺 | 无新权限、无新网络、无第三方 SDK；来源 URL 与正文只存本机 |

### 3.3 页面与导航

| 页面 | 变化 | 转场 |
| --- | --- | --- |
| `PaperPage.Reader` | 副标题下新增动作行：「问整篇」「存入资料架」 | 不变：`COVER_FROM_RIGHT` / `EXIT_TO_RIGHT` |
| `PaperPage.Library` | 行副标题增加来源域名；预览弹窗可选显示域名 | 不变 |
| `PaperPage.PdfReader` | 顶栏 `end` 增加「目录」「查找」文字按钮；新增两个 `ModalBottomSheet` | 不变：全幅页面，`COVER_FROM_RIGHT` / `EXIT_TO_RIGHT` |
| `PaperPage.Chat` | 接收整篇文章草稿并聚焦输入框 | 不变 |

- 不新增 `PaperPage` 值；`when` 的穷尽性不变。
- PDF 目录 / 查找弹层与「本页文字」弹层互斥，同一时刻只显示一个。
- 弹层进出使用 `ModalBottomSheet` 自带动画；页内动作行出现 / 消失使用 `Modifier.inkDissolve`，不套整页转场。

### 3.4 影响面矩阵

| 子项 | Room | 备份格式 | 新权限 | 新网络请求 | 新第三方库 |
| --- | --- | --- | --- | --- | --- |
| R-15A 问整篇 | 否 | 否（复用附件备份） | 否 | 否 | 否 |
| R-15B 存入资料架 | 是（v21→v22，`sourceUrl`） | 是（v7→v8） | 否 | 否 | 否 |
| R-15C 目录 / 查找 | 否 | 否 | 否 | 否 | 否 |

### 3.5 新增与改动文件

| 层 | 文件 | 变化 |
| --- | --- | --- |
| 来源文章规则 | `data/reader/ReaderArticle.kt`（新） | `ReaderArticle`、`ReaderArticleRules`（文件名、40,000 字截断、哈希、来源 URL） |
| 来源阅读页 | `feature/chat/ReaderPage.kt`、`ReaderViewModel.kt` | 动作行、忙碌态、结果提示；不直接持有资料 / 聊天仓储 |
| 聊天附件 | `data/attachments/AttachmentProcessor.kt` | `importReaderArticle` |
| 聊天状态 | `feature/chat/ChatViewModel.kt` | `attachReaderArticle` 与门控 |
| 资料实体 | `data/library/LibraryDocumentEntity.kt` | 可空 `sourceUrl` + 索引 |
| 资料仓储 | `data/library/LibraryRepository.kt`、`LibraryDao.kt`、`LibraryRules.kt` | `saveReaderPage`、按 URL 查询、来源 URL 校验、文件名 |
| 资料页面 | `feature/library/LibraryPage.kt`、`LibraryViewModel.kt` | 来源域名副标题、保存入口回调 |
| 数据库 | `data/PaperChatDatabase.kt`、`data/DatabaseMigrations.kt`、`app/schemas/.../22.json` | `DATABASE_VERSION = 22`、`MIGRATION_21_22` |
| 备份 | `data/backup/BackupModels.kt`、`BackupCodec.kt`、`BackupService.kt` | `BackupLibraryDocument.sourceUrl`、`FORMAT_VERSION = 8`、MERGE 去重 |
| PDF 规则 | `data/pdf/PdfOutline.kt`（新）、`PdfSearch.kt`（新） | 大纲条目、查找命中、片段、索引上限 |
| PDF 读取 | `data/pdf/PdfPageTextReader.kt` | 增加 `outline()`；`PDDocument` 复用 |
| PDF 状态 | `feature/chat/PdfReaderViewModel.kt` | 大纲加载、查找状态机、索引与取消 |
| PDF 页面 | `feature/chat/PdfReaderPage.kt` | 顶栏按钮、目录弹层、查找弹层 |
| 页面接线 | `feature/chat/ChatScreen.kt` | 传入来源动作回调、保存资料回调、PDF 事件 |

---

## 4. R-15A 来源「问整篇」

### 4.1 用户场景

1. 读到一篇长文，点「问整篇」，返回对话页，输入「用三点总结这篇文章的论证结构」并发送。
2. 文章较长被截断，输入区文档卡片标注「已截取前 40,000 字」，用户知道模型看到的是哪一段。
3. 当前专家关闭了附件规则，「问整篇」不显示，用户仍可继续划词引用。
4. 正在生成回答时点「问整篇」，阅读页留在原地并提示「正在生成回复，暂时无法添加附件」。

### 4.2 输入模型

新增纯 JVM 模型：

```kotlin
data class ReaderArticle(
    val url: String,
    val title: String,
    val domain: String,
    val text: String,
    val truncated: Boolean,
)

object ReaderArticleRules {
    const val MAX_EXTRACTED_CHARS = 40_000
    const val MAX_FILE_NAME_CHARS = 80

    fun displayName(title: String): String
    fun fileName(title: String): String          // "<清洗后的标题>.md"
    fun contentHash(text: String): String        // SHA-256(UTF-8)
    fun extractedText(text: String): String      // take(40_000)
    fun isTruncated(text: String, sourceTruncated: Boolean): Boolean
}
```

- `ReaderArticle` 由 `ReaderStatus.Content.page` 构造，`title` 优先 `page.title`，为空时退 `state.title` / `domain`。
- 正文沿用 R-07 的 100,000 字上限；`extractedText` 只取前 40,000 字，与现有文档附件 / 资料架口径一致。
- `fileName` 清洗 `/ \ : * ? " < > |` 与控制字符，去掉首尾点与空格，空标题回退「来源文章」，最多 80 字后补 `.md`。

### 4.3 入口与门控

动作行只在 `ReaderStatus.Content` 时出现，位于副标题与正文之间：

```text
[问整篇]  [存入资料架]                     ← 仅正文就绪时
```

- 「问整篇」显示条件：`attachmentsAllowed == true` 且正文非空。
- 「问整篇」可用条件：`hasConversation == true`；没有会话时禁用，并在动作行下方显示「请先打开一个会话」。
- 生成中、编辑历史消息、附件导入中、当前专家关闭附件：按钮仍可见，点击后由 `ChatViewModel` 返回 `UNAVAILABLE` 与既有提示文案，阅读页用行内提示显示，留在原页。
- 同一时刻只允许一个来源动作执行；执行中两个按钮都禁用，文字改为「正在加入…」/「正在保存…」。

### 4.4 交互流程

```text
ReaderPage                    ChatScreen / ChatViewModel              AttachmentProcessor
   │ 点「问整篇」                    │                                      │
   ├── actionBusy = true ──────────→│                                      │
   │                              ├── attachReaderArticle(article) ──────→│
   │                              │   ① 门控：会话 / 编辑 / 专家 / 流式 / busy
   │                              │   ② importReaderArticle(...)          │
   │                              │      · 写 .md 文件                    │
   │                              │      · 生成 DOCUMENT DraftAttachment │
   │                              │   ③ applyImported(...)                │
   │←── ADDED / UNAVAILABLE / FAILED ─────────────────────────────────────┤
   │                              │                                      │
   ├── ADDED：返回对话页，聚焦输入框；输入区显示文档卡片
   └── 其他：留在阅读页，显示行内提示
```

- 成功不自动发送、不自动写入指令文本；输入框保持用户原有内容，只把焦点送回输入框。
- 成功后在对话页输入区上方显示一次行内提示：「已把整篇来源加入草稿」；正文被截断时改为「文章较长，已截取前 40,000 字」。
- `ChatScreen` 递增 `composerFocusSignal`，让光标落在输入框末尾；是否弹键盘沿用「保持键盘」设置，不强制。

### 4.5 文档草稿口径

`AttachmentProcessor.importReaderArticle` 与现有 `documentDraft` 保持同一口径：

| 字段 | 值 |
| --- | --- |
| `kind` | `AttachmentKind.DOCUMENT` |
| `fileName` | `ReaderArticleRules.fileName(title)`，如 `Attention Is All You Need.md` |
| `mimeType` | `text/markdown` |
| `sizeBytes` | `.md` 文件实际字节数 |
| `localPath` | `attachments/<conversationId>/<UUID>.md` |
| `sendPath` | `null`（发送走 `extractedText`，与现有文档附件一致） |
| `extractedText` | 正文前 40,000 字 |
| `textTruncated` | `source.truncated || text.length > 40_000` |
| `width` / `height` | `null` |

- `.md` 文件写入完整正文（最多 100,000 字），用于本地预览与后续备份；模型只收到 `extractedText`。
- 写文件失败、超过 20MB（理论上不会，100,000 字 UTF-8 远小于 20MB）按失败处理，删除半成品文件。
- 不占图片配额；不受 `MAX_IMAGES` / `MAX_TOTAL_IMAGES` 限制。
- 草稿附件随 R-04 立即写入 `draft_attachments`；发送成功、删除草稿、删除会话的语义完全复用现有路径。

### 4.6 上下文与预算

- 文档附件按 `AttachmentBudget` 计算：`TokenEstimator.estimate(extractedText) + 24`，与现有 PDF / DOCX 附件一致。
- 40,000 字是现有文档附件的统一上限，不新增第二套预算规则；如果模型窗口偏小，由现有上下文裁剪 / 超限重试处理。
- 不做「整篇分块注入」：本版只把前 40,000 字作为一次附件；用户对更长的文章可以「存入资料架」后按资料挂载，或使用划词引用。
- 输入区文档卡片可点击预览提取文本；超过 40,000 字显示现有截断提示。

### 4.7 失败与降级

| 情况 | 行为 | 文案 |
| --- | --- | --- |
| 无活动会话 | 不创建草稿，留在阅读页 | 请先打开一个会话 |
| 正在编辑历史消息 | 不创建草稿 | 编辑消息时不能添加附件 |
| 专家关闭附件规则 | 不创建草稿；按钮本身不显示 | —（动作行无「问整篇」） |
| 正在生成回答 | 不创建草稿 | 正在生成回复，暂时无法添加附件 |
| 正在导入其他附件 | 不创建草稿 | 正在处理附件，请稍候 |
| 正文为空 / 加载中 | 动作行不出现 | — |
| 写入文件失败 | 删除半成品，留在阅读页 | 整篇文章加入失败 |
| 导入期间切换会话 | 删除已生成草稿，留在阅读页 | 会话已切换，整篇文章未加入 |

### 4.8 隐私

- 「问整篇」只在本机把阅读页当前显示的正文写成 `.md` 草稿；不新增网络请求。
- 只有用户主动发送后，`extractedText` 才随对话请求发送给当前供应商；与普通文档附件一致。
- 正文不写日志；`.md` 文件不进入搜索、统计、摘抄本或 Markdown 导出。

### 4.9 测试

| 类型 | 覆盖 |
| --- | --- |
| JVM 单测 | `ReaderArticleRulesTest`：文件名清洗 / 空标题 / 80 字截断 / 40,000 字截断 / 哈希稳定 / 截断标记 |
| ViewModel / 仪器 | `ChatViewModelTest`：无会话、编辑中、专家关闭附件、流式中、busy、成功加入、切换会话竞态 |
| Compose | `ReaderPageTest`：动作行显隐、无会话提示、忙碌态、成功回调、失败提示 |
| 回归 | 现有 PDF / DOCX / 资料架附件发送、草稿恢复、备份附件、孤儿清理 |

### 4.10 验收

- [x] 阅读页正文就绪时出现「问整篇」；无会话时禁用并提示。
- [x] 点击后当前会话出现一个 `DOCUMENT` 草稿，文件名以 `.md` 结尾，预览能看到正文，**不自动发送**。
- [x] 正文超过 40,000 字时 `textTruncated` 为真，输入区提示截断。
- [x] 生成中 / 编辑中 / 专家关闭附件 / 导入中都有可读行内提示，且不产生半个附件。
- [x] 无 Room / 备份格式 / 权限 / 网络变更；草稿随现有附件路径进入备份。

---

## 5. R-15B 来源「存入资料架」

### 5.1 用户场景

1. 读到一篇好文章，点「存入资料架」，阅读页提示「已存入资料架」，之后在任意会话从附件菜单挂载。
2. 同一篇文章再次保存，提示「这个来源已在资料架」，不产生重复条目。
3. 文章更新后重新抓取，再保存：本版不覆盖旧资料，提示已存在；用户可删除旧资料后重新保存。
4. 恢复 `.paperchat` 后，网页来源资料与本地导入的 PDF / DOCX 一样可用，行副标题显示原始域名。

### 5.2 入口与门控

- 入口：来源阅读页动作行「存入资料架」，与「问整篇」并列。
- 只要求 `ReaderStatus.Content` 且正文非空；不要求当前有会话、不要求专家允许附件、不要求模型支持工具。
- 执行中按钮禁用，文字改为「正在保存…」。
- 成功后留在阅读页，显示行内提示「已存入资料架」；失败显示具体原因。
- 不自动挂载到当前会话；需要时由用户从资料架选择。

### 5.3 数据模型

#### 5.3.1 `LibraryDocumentEntity`

```kotlin
@Entity(
    tableName = "library_documents",
    indices = [
        Index(value = ["contentHash"], unique = true),
        Index(value = ["lastUsedAt"]),
        Index(value = ["displayName"]),
        Index(value = ["sourceUrl"]),
    ],
)
data class LibraryDocumentEntity(
    // 既有字段不变
    val sourceUrl: String? = null,
)
```

- `sourceUrl` 是规范化后的原始网页 URL（无 fragment、保留查询参数），不是展示文本。
- 本地文件导入的资料与旧数据为 `null`；不写空字符串，避免出现「有 URL 但为空」的歧义。
- URL 只存本机与备份，不写日志、不进入 Markdown 导出、不发送给模型。

#### 5.3.2 Room v22

```kotlin
const val DATABASE_VERSION = 22

val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE library_documents ADD COLUMN sourceUrl TEXT")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_library_documents_sourceUrl " +
                "ON library_documents (sourceUrl)",
        )
    }
}
```

- 旧行 `sourceUrl = NULL`；不回填、不猜测。
- 提交 `app/schemas/.../22.json`，扩展 `DatabaseMigrationTest` 的 21→22 用例（旧资料仍可读、新字段为 null、新资料写入 / 查询正常）。

#### 5.3.3 DAO

```kotlin
@Query("SELECT * FROM library_documents WHERE sourceUrl = :sourceUrl LIMIT 1")
suspend fun getBySourceUrl(sourceUrl: String): LibraryDocumentEntity?

@Query(
    """
    SELECT * FROM library_documents
    WHERE displayName LIKE :pattern ESCAPE '\'
       OR fileName LIKE :pattern ESCAPE '\'
       OR sourceUrl LIKE :pattern ESCAPE '\'
    ORDER BY COALESCE(lastUsedAt, createdAt) DESC, createdAt DESC
    """,
)
fun searchByName(pattern: String): Flow<List<LibraryDocumentEntity>>
```

- 搜索增加 `sourceUrl`，用户可以用域名（如 `example.com`）找到网页来源资料。
- `contentHash` 唯一索引保持不变；`sourceUrl` 不设唯一索引，去重由仓储层保证。

### 5.4 保存规则

`LibraryRules` 新增：

```kotlin
const val MAX_SOURCE_URL_CHARS = 2_048

/** 规范化网页来源 URL；非法 / 非 HTTP(S) / 带用户信息返回 null。 */
fun safeSourceUrl(raw: String): String?

/** 资料架行副标题用的域名；解析失败返回 null。 */
fun sourceHost(sourceUrl: String?): String?
```

`LibraryRepository.saveReaderPage(article: ReaderArticle): LibrarySaveResult`

```kotlin
sealed interface LibrarySaveResult {
    data class Saved(val document: LibraryDocumentEntity) : LibrarySaveResult
    data class Duplicate(val existing: LibraryDocumentEntity) : LibrarySaveResult
    data class Failed(val message: String) : LibrarySaveResult
}
```

执行顺序：

1. 规范化 URL：`ReaderUrls.normalize(article.url)`；非法或非 HTTP(S) → `Failed("链接无效，无法保存")`。备份恢复与资料架显示复用 `LibraryRules.safeSourceUrl(raw)`（内部调 `ReaderUrls.normalize`，非法返回 `null`）。
2. 正文 trim 后为空 → `Failed("正文为空，无法保存")`。
3. 去重（先 URL，后内容哈希）：
   - `dao.getBySourceUrl(normalizedUrl)` 命中 → `Duplicate(existing)`；
   - `dao.getByHash(ReaderArticleRules.contentHash(text))` 命中 → `Duplicate(existing)`；
   - 先查 URL 是为了避免「同一来源更新后出现两份」；先查哈希是为了避免「同一文章从不同 URL 重复保存」。
4. 配额：`LibraryRules.quota(dao.count(), dao.totalBytes(), bytes)`；超限 → `Failed(LibraryRules.quotaMessage(quota))`。
5. 生成 `id = UUID`，`store.newFile(id, "md")`，以 UTF-8 写入完整正文。
6. 构造实体：

| 字段 | 值 |
| --- | --- |
| `displayName` | `ReaderArticleRules.displayName(title)`，≤ 120 字，空标题回退「来源文章」 |
| `fileName` | `ReaderArticleRules.fileName(title)`，≤ 255 字 |
| `mimeType` | `text/markdown` |
| `format` | `md` |
| `sizeBytes` | 写入后的文件长度 |
| `contentHash` | `SHA-256(text UTF-8)` |
| `storedPath` | `filesDir/library/<id>.md` |
| `extractedText` | 前 40,000 字 |
| `textTruncated` | `article.truncated || text.length > 40_000` |
| `pageCount` | `null` |
| `sourceUrl` | 规范化 URL |
| `createdAt` | 当前时间 |
| `lastUsedAt` / `useCount` | `null` / `0` |

7. `dao.insert(entity)`；唯一哈希冲突 → 删除文件，按 `Duplicate` 返回；其他写库失败 → 删除文件，`Failed`。
8. 成功返回 `Saved`；资料架 Flow 自动刷新。

边界：

- 同一 URL、不同正文：返回 `Duplicate`，不覆盖旧资料。理由：覆盖会改变已挂载附件的来源语义，且需要重算哈希 / 配额；本版保持「资料是不可变快照」。
- 同一正文、不同 URL：返回 `Duplicate`，复用已有资料。
- 保存网页来源不更新 `lastUsedAt` / `useCount`；只有挂载才更新。
- 删除资料与删除会话的语义不变：删除资料只删资料文件与记录，已发送消息里的附件不受影响。

### 5.5 UI

#### 5.5.1 来源阅读页

- 动作行「存入资料架」使用 `inkSecondary` 文字按钮；执行中禁用并显示「正在保存…」。
- 成功 / 失败 / 重复都通过现有 `ReaderNotice` 行内提示，不弹 Toast、不弹对话框。
- 正文加载中或失败时不显示动作行。

#### 5.5.2 资料架

- 行副标题：`sourceUrl` 非空时以域名开头，例如：

  ```text
  example.com · 12 KB · 2026-11-19 · 使用 2 次
  ```

  域名由 `ReaderUrls.parse(sourceUrl)?.host` 得出；解析失败时不显示域名，不报错。
- 格式徽标仍是 `MD`；搜索可命中域名。
- 预览弹窗复用 `DocumentAttachmentDialog`；可选增加一行 `subtitle` 显示域名（默认 `null`，本地文件资料不显示）。
- 挂载、重命名、删除、文件丢失标记、PDF「阅读」入口的行为不变；网页来源不是 PDF，因此没有「阅读」入口。

### 5.6 备份 v8

#### 5.6.1 模型

```kotlin
const val FORMAT_VERSION = 8

@Serializable
data class BackupLibraryDocument(
    // 既有字段不变
    val sourceUrl: String? = null,
)
```

- 旧 v1–v7 备份缺省 `null`；新格式备份不被旧版本接受，按现有版本提示处理。
- 导出：`sourceUrl = document.sourceUrl`。
- 恢复：原样写回；`sourceUrl` 非法（非 HTTP(S)、超过 2,048 字、带用户名密码）时置 `null`，不阻断整份备份。

#### 5.6.2 校验

`BackupCodec.validateLibrary` 增加：

- `sourceUrl != null` 时长度 ≤ `LibraryRules.MAX_SOURCE_URL_CHARS`（2,048）；
- 不要求 URL 可解析（旧备份 / 手工编辑的备份不应因一个元数据字段失败）；
- 真正写库前由 `LibraryRules.safeSourceUrl` 归一化，非法值置空。

#### 5.6.3 MERGE / REPLACE

- **REPLACE**：按原 ID 替换资料，`sourceUrl` 原样恢复；文件仍写 `library/<id>/original.md` 的新路径。
- **MERGE**：按 `contentHash` 去重；如果哈希未命中，再按 `sourceUrl` 与本地资料比对，命中同样跳过。这样同一网页的旧快照与新快照不会在合并后变成两条。
- 备份文件条目、清单计数、2GB 上限、旧版本兼容逻辑不变。

### 5.7 配额、清理与删除

- 网页来源资料计入现有 500 份 / 1GB 配额；`.md` 文件通常很小，但仍按实际字节数计算。
- 孤儿清理只认 `library_documents.storedPath`，新资料自动进入已知路径集合；无需新增清理规则。
- 删除资料只删 `.md` 文件与记录；已挂载到会话的附件是复制品，不受影响。
- 「清理缓存」不动 `filesDir/library/`；阅读缓存 `cacheDir/reader/` 与资料文件互不影响。

### 5.8 隐私

- 保存动作完全本地，不发起网络请求；正文来自 R-07 阅读页当前显示的内容。
- `sourceUrl` 是用户主动保存的本地元数据，只进入 Room 与 `.paperchat` 备份，不进入日志、统计、Markdown 导出或模型上下文。
- 资料被挂载并发送后，`extractedText` 随对话请求发送给当前供应商；这是资料架既有行为，不新增披露面。
- `PRIVACY.md` 增加一句：网页来源可保存为本地资料，原始 URL 与正文只存本机，随备份迁移。

### 5.9 测试

| 类型 | 覆盖 |
| --- | --- |
| JVM 单测 | `LibraryReaderRulesTest`：文件名 / 显示名 / 40,000 字截断 / 哈希 / URL 归一化 / 去重判定 / 配额消息 |
| Room | `DatabaseMigrationTest` 21→22；`LibraryDaoTest` 按 `sourceUrl` 查询与搜索命中 |
| 备份 | `BackupServiceTest` v7→v8 缺省 null、v8 往返、REPLACE 保留 URL、MERGE 按 URL 跳过、非法 URL 置空 |
| Compose | `LibraryPageTest` 域名副标题与搜索；`ReaderPageTest` 保存成功 / 重复 / 失败提示 |
| 手动 | 保存长文、重复保存、删除后重存、备份恢复、200% 字体、深色夜纸 |

### 5.10 验收

- [x] 来源阅读页可将网页正文存入资料架，生成 `md` 资料并在列表中出现。
- [x] 同一 URL 或同一正文再次保存被识别为重复，不新增条目。
- [x] 资料架行显示来源域名；搜索可用域名命中；预览与挂载正常。
- [x] Room 21→22 迁移通过，旧资料 `sourceUrl` 为 null。
- [x] `.paperchat` v8 导出 / 恢复保留 `sourceUrl`；v1–v7 备份仍可导入。
- [x] 无新增权限、网络请求与第三方库；删除语义与配额不变。

---

## 6. R-15C PDF 目录与查找

### 6.1 用户场景

1. 打开一篇论文，点「目录」，看到「1 Introduction / 2 Related Work / 3 Method …」，点「3.2 Attention」直接跳到第 4 页。
2. 想找正文里的「ablation」，点「查找」，输入关键词，看到「第 7 页 · 3 处」与摘要片段，点结果跳页。
3. 只想在当前页找一句结论，切到「本页」范围，结果只来自当前页。
4. 500 页的书籍扫描件没有文本层，查找提示「这份 PDF 没有可搜索的文字层」，不长时间空转。
5. 搜索过程中返回上一页，扫描取消；再次打开同一 PDF，已建立的页文本索引在本次阅读会话内复用。

### 6.2 目录

#### 6.2.1 数据与规则

新增 `data/pdf/PdfOutline.kt`：

```kotlin
data class RawOutlineItem(
    val title: String,
    val pageIndex: Int?,          // null = 无法解析页码
    val children: List<RawOutlineItem>,
)

data class PdfOutlineEntry(
    val title: String,
    val pageIndex: Int,   // 0 基
    val depth: Int,       // 0 为顶层
)

object PdfOutlineRules {
    const val MAX_ITEMS = 500
    const val MAX_DEPTH = 4          // 0..3
    const val MAX_TITLE_CHARS = 100

    fun normalizeTitle(raw: String): String
    fun flatten(roots: List<RawOutlineItem>): List<PdfOutlineEntry>
}
```

- `RawOutlineItem` 是 PDFBox 遍历后的中间结构（标题、页码或 null、子节点），`flatten` 是纯函数，便于 JVM 单测。
- 标题：trim、连续空白折叠为一个空格、最多 100 字；空标题回退「未命名章节」。
- 深度：顶层为 0；超过 `MAX_DEPTH - 1` 的子项不再显示。
- 页码：优先 `PDOutlineItem.findDestinationPage(document)`；失败时尝试 `destination` 的页；仍失败则跳过该条目本身，但其子条目提升到该条目的层级继续遍历。
- 最多 500 项；达到上限后停止遍历，目录弹层底部显示「仅显示前 500 项」。

#### 6.2.2 提取

在 `PdfPageTextReader` 增加：

```kotlin
@Synchronized
fun outline(): List<RawOutlineItem>
```

- 与 `pageText` 共用同一个 `PDDocument`；第一次调用时惰性打开文档。
- 在 `PdfReaderViewModel` 的 `textDispatcher` 上执行；`openRenderer` 成功后异步加载，不阻塞首屏渲染。
- 结果只缓存在 ViewModel（`outline: List<PdfOutlineEntry>`、`outlineLoaded: Boolean`），不写数据库、不写偏好、不进入备份。
- 提取失败、没有大纲、全部条目无法解析页码：`outline = emptyList()`，`outlineLoaded = true`；界面不显示「目录」按钮，不报错。

#### 6.2.3 UI

- `PdfReaderScreen` 顶栏 `end` 增加文字按钮「目录」，仅在 `outline.isNotEmpty()` 时显示。
- 点击打开 `ModalBottomSheet`：
  - 标题「目录」+ 副标题「共 N 项」；
  - `LazyColumn`，`heightIn(max = 420.dp)`；
  - 每项高度 ≥ 44dp，缩进 `min(depth, 3) * 12.dp`，标题单行省略，右侧「第 N 页」用 `inkTertiary`；
  - 点击 → 关闭弹层 → `goToPage(pageIndex)`；渲染失败沿用现有行内提示；
  - 当前页所在条目不额外高亮（本版不做章节定位推算），只提供跳转。
- 字体 200% 时标题可单行省略、页码不换行；弹层内部可滚动，不挤压页面主体。
- 与「本页文字」「查找」弹层互斥：打开目录时关闭另外两个。

#### 6.2.4 测试与验收

| 类型 | 覆盖 |
| --- | --- |
| JVM | `PdfOutlineRulesTest`：嵌套扁平化、深度上限、未解析页码跳过、子项提升、空标题、100 字截断、500 项上限 |
| 仪器 | `PdfReaderPageTest`：有 / 无目录按钮、弹层缩进与页码、点击跳页、200% 字体 |
| 手动 | 真实论文（3–4 级大纲）、无大纲 PDF、扫描件、深色夜纸 |

验收：

- [x] 有 PDF 大纲时显示「目录」，点击可跳页；无大纲时不显示按钮、不报错。
- [x] 目录深度、数量、标题长度有上限，超出时给出说明。
- [x] 目录不写数据库、不进入备份；关闭页面即释放。

### 6.3 查找

#### 6.3.1 语义与范围

本版把「页内搜索」实现为**文本层查找**，提供两个范围：

| 范围 | 行为 |
| --- | --- |
| 全文（默认） | 逐页扫描当前 PDF 的文本层，按页返回命中；支持进度、取消与结果跳页 |
| 本页 | 只读取当前页文本并返回命中；不扫描其他页 |

- 只搜文本层：扫描页没有文字时不产生命中，不调用 OCR。
- 大小写不敏感；查询与正文都做「连续空白折叠为一个空格」后匹配，解决 PDF 换行把词组拆开的问题。
- 查询 trim 后为空不搜索；最多 128 字，超出截断。
- 结果按页升序；每页一条结果，显示该页命中总数与前 1 条命中片段；最多 200 页结果。
- 不写数据库、不写偏好、不进入搜索历史、不进入模型上下文。

#### 6.3.2 纯逻辑

新增 `data/pdf/PdfSearch.kt`：

```kotlin
enum class PdfSearchScope { DOCUMENT, CURRENT_PAGE }

data class PdfTextHit(val offset: Int, val length: Int)

data class PdfSearchResult(
    val pageIndex: Int,
    val hitCount: Int,
    val snippet: String,
)

object PdfSearchRules {
    const val MAX_QUERY_CHARS = 128
    const val MAX_RESULT_PAGES = 200
    const val MAX_HITS_PER_PAGE = 999
    const val SNIPPET_RADIUS = 40
    const val MAX_INDEX_CHARS = 8_000_000
    const val MAX_INDEX_PAGES = 5_000
    const val TIME_BUDGET_MS = 60_000L

    fun normalizeQuery(raw: String): String?
    fun normalizeText(text: String): String
    fun findPage(text: String, query: String): Pair<Int, PdfTextHit?>  // 命中数 + 第一条
    fun snippet(text: String, hit: PdfTextHit): String
}

class PdfSearchIndex(
    private val maxChars: Int = PdfSearchRules.MAX_INDEX_CHARS,
    private val maxPages: Int = PdfSearchRules.MAX_INDEX_PAGES,
) {
    fun get(pageIndex: Int): String?          // null = 未索引；"" = 已索引但无文字
    fun put(pageIndex: Int, text: String)
    val indexedPages: Int
    val charCount: Int
    val isFull: Boolean
}
```

索引允许稀疏：`PdfSearchIndex` 只负责按页号存取与上限，不假设页面按顺序写入；扫描游标由 ViewModel 维护。单页文本超过剩余容量时截断到剩余容量（该页前半部分仍可搜索），并把索引标记为已满；不因为一页过大而丢掉整页。

匹配细节：

- `normalizeText`：`\r\n` / `\r` 归一为 `\n`，连续空白（含换行、制表符）折叠为单个空格，首尾 trim。
- `findPage`：在归一化文本上用 `indexOf(query, startIndex, ignoreCase = true)` 循环；每次前进至少 1 个字符，避免空查询死循环；`hitCount` 最多计到 999。
- 片段：命中位置前后各 40 字，折叠空白，截断处加 `…`；片段内不重新高亮（弹层用普通文本展示，避免半截 HTML / 样式）。
- 查询过长按 128 字截断；中文、英文、代码片段都按同一规则。

#### 6.3.3 索引与扫描

`PdfReaderViewModel` 持有一个 `PdfSearchIndex`，只在当前 PDF 阅读会话内有效：

1. 首次全文查找时，**先索引当前页并立即计算命中**，让用户不必等扫描到当前页；随后从第 1 页开始按页号顺序补齐未索引页。索引允许稀疏，ViewModel 维护 `nextPageToScan` 游标。
2. 每页文本先写入 `PdfPageTextCache`（与「本页文字」共用），再写入 `PdfSearchIndex`；空文本也写入 `""`，表示「已索引且无文字」。
3. 每索引一页，就用当前查询计算该页命中并追加结果；结果重新按页升序排列。
4. 用户提交新查询时：
   - 取消上一个搜索任务，递增 `searchSeq`，旧结果丢弃；
   - 先对已索引页面重新计算命中并立即显示；
   - 再从 `nextPageToScan` 继续扫描尚未索引的页面。
5. 用户取消、关闭弹层、关闭 PDF、`onTrimMemory` 时取消任务；已建立的索引保留到关闭 PDF 或内存压力清空。

停止条件（任一满足即停止并给出说明）：

| 条件 | 说明 |
| --- | --- |
| 已扫描完 `pageCount` | 正常完成 |
| 结果达到 200 页 | 「结果过多，仅显示前 200 页」 |
| 索引达到 5,000 页 | 「文档过长，仅搜索前 5,000 页」 |
| 索引达到 8,000,000 字 | 「文档内容较多，仅搜索已读取的部分」 |
| 已用时 60 秒 | 「搜索时间较长，已搜索前 N / M 页」 |
| 用户取消 | 「已停止搜索，显示已找到的 N 页」 |

异常处理：

- 单页 `pageText` 抛异常：跳过该页，计入 `failedPages`，继续下一页。
- 全部页面都失败且没有任何索引：`Failed("PDF 文字读取失败")`。
- 扫描件全部为空文本：`Done` 且 `pagesWithoutText == totalPages`，提示「这份 PDF 没有可搜索的文字层」。
- 混合文档：有结果的页正常显示；底部提示「N 页没有文字层，N 页读取失败，未参与搜索」。

性能目标：

- 500 页文本层 PDF 全文扫描 ≤ 10 秒（中端机）；本页查找 ≤ 300 毫秒；已建立索引后再次查找 ≤ 500 毫秒。
- 索引内存上限 8,000,000 字符（约 16MB，UTF-16）+ 页表开销；超过即停止，不 OOM。
- 扫描在 `textDispatcher`（单线程 IO）执行，不阻塞页面渲染与缩放；进度更新每 10 页或每 100ms 一次，避免重组风暴。

#### 6.3.4 状态机

```kotlin
data class PdfSearchUiState(
    val query: String = "",
    val scope: PdfSearchScope = PdfSearchScope.DOCUMENT,
    val running: Boolean = false,
    val scannedPages: Int = 0,
    val totalPages: Int = 0,
    val results: List<PdfSearchResult> = emptyList(),
    val pagesWithoutText: Int = 0,
    val failedPages: Int = 0,
    val note: String? = null,          // 结果过多 / 文档过长 / 已取消 / 内存不足
    val error: String? = null,         // 读取失败
)
```

- `PdfReaderUiState` 增加 `outline`、`outlineLoaded`、`search: PdfSearchUiState?`。
- `openSearch()`：`sheet = null`，`search = PdfSearchUiState()`。
- `closeSearch()`：取消任务，`search = null`；索引保留。
- `setSearchQuery` / `setSearchScope`：清空旧结果与 note，回到未搜索状态；不自动扫描。
- `startSearch()`：按当前查询与范围执行；同一时刻只有一个 `searchJob`。
- `jumpToSearchResult(pageIndex)`：关闭弹层，`goToPage(pageIndex)`，显示一次性提示「已跳到第 N 页」。

#### 6.3.5 UI

顶栏 `end`：

```text
[目录]  [查找]
```

- 「查找」在 PDF 就绪后始终显示；「目录」仅在有目录时显示。
- 点击「查找」打开 `ModalBottomSheet`：

  ```text
  查找
  ┌──────────────────────────────────────┐
  │ 查找文本…                        [清除] │
  └──────────────────────────────────────┘
  [全文] [本页]                    [搜索]
  正在搜索 120 / 500 页 ────────────────
  第 7 页 · 3 处
  …the ablation study shows that…
  第 12 页 · 1 处
  …we further ablate the…
  ```

- 组成：
  - `PaperTextField`，占位「查找文本…」，最多 128 字，键盘 `ImeAction.Search`；
  - 范围切换：两个文字按钮 / 纸色 chip，「全文」默认，选中态 `accent`；
  - 「搜索」按钮；运行中改为「取消」；
  - 进度行：「正在搜索 N / M 页」+ 2dp 细进度线；
  - 结果 `LazyColumn`，`heightIn(max = 360.dp)`；每行页码（`labelLarge`、tnum）+ 片段（`bodySmall`、`inkSecondary`、最多 2 行）+ 命中数「N 处」；
  - 底部说明：结果过多 / 文档过长 / 无文字层 / 读取失败。
- 空状态：
  - 未搜索：「输入关键词，搜索这份 PDF 的文字层」；
  - 无结果：「没有找到匹配的文字」；
  - 无文本层：「这份 PDF 没有可搜索的文字层」。
- 点击结果行：关闭弹层、跳页；不影响缩放状态（翻页按现有规则重置为 1×）。
- 编辑查询后旧结果清空，必须重新点「搜索」；避免每输入一个字就全量扫描。
- 字体 200% 时：范围与搜索按钮可换行；结果片段最多 3 行；弹层整体可滚动。
- TalkBack：进度 `liveRegion = Polite`；结果行描述「第 N 页，N 处匹配」+ 片段；按钮有文字标签。

#### 6.3.6 与现有功能互斥

| 事件 | 行为 |
| --- | --- |
| 打开「本页文字」 | 关闭查找弹层，取消扫描；索引保留 |
| 打开「目录」 | 关闭查找弹层，取消扫描 |
| 打开「查找」 | 关闭本页文字 / 目录弹层 |
| 翻页 / 跳页 | 不取消已完成的搜索；运行中的搜索继续；「本页」范围的结果只针对发起搜索时的当前页 |
| 关闭 PDF / 返回 | 取消搜索任务，清空索引、目录与弹层 |
| `onTrimMemory(RUNNING_LOW)` | 取消搜索，清空索引与页文本缓存；若弹层打开，显示「内存不足，搜索已停止」；目录保留（小） |

#### 6.3.7 测试与验收

| 类型 | 覆盖 |
| --- | --- |
| JVM | `PdfSearchRulesTest`：空白折叠、换行词组、大小写、中文、重叠命中、命中数上限、片段前后缀、128 字截断；`PdfSearchIndexTest`：页数 / 字符上限、空页与未索引区分、重复写入 |
| 仪器 | `PdfReaderPageTest`：目录 / 查找按钮显隐、范围切换、进度、结果点击跳页、无文字层提示、取消；`PdfReaderInstrumentedTest`：真实文本 PDF 的全文查找、扫描件无结果 |
| 性能 | 500 页文本 PDF 全文扫描、10,000 页上限、内存占用；本页查找延迟 |
| 手动 | 论文大纲、无大纲、扫描件、混合文本层、200% 字体、深色、旋转、取消后重开 |

验收：

- [x] 有文本层的 PDF 可以按「全文」或「本页」查找，结果按页显示片段与命中数。
- [x] 点击结果跳页；进度、取消、无结果、无文字层、读取失败都有明确状态。
- [ ] 500 页文档全文扫描达到性能目标，可取消，不 OOM；索引不写数据库、不进入备份（真机性能待验）。
- [x] 目录与查找弹层互斥；关闭 PDF 后释放索引与 `PDDocument`。
- [x] 扫描件不假装有结果，明确提示没有文本层。

---

## 7. 实施切片与顺序

建议拆成四个独立可交付切片，每个切片单独提交、单独递增版本号 `x`，不混入其他功能：

| 切片 | 内容 | 数据变更 | 独立价值 | 建议顺序 |
| --- | --- | --- | --- | --- |
| S1 | R-15A 问整篇 | 无 | 读完即可整篇追问 | 1 |
| S2 | R-15C-1 PDF 目录 | 无 | 论文按章节跳转 | 2 |
| S3 | R-15B 存入资料架 | Room v22、备份 v8 | 网页来源跨会话复用 | 3 |
| S4 | R-15C-2 PDF 查找 | 无 | 长文档定位 | 4 |

顺序理由：

- S1 / S2 不碰数据库与备份，风险最低，先验证交互。
- S3 是唯一需要迁移与备份升级的切片，单独提交便于回滚与迁移测试。
- S4 逻辑最多（索引、取消、性能），放在最后，不阻塞前三项。

如果希望一次交付「来源闭环」，也可以合并 S1 + S3；但迁移与备份必须单独有一个可回滚的提交边界。

每个切片的完成条件：

1. 先更新本设计文档对应小节与 `ROADMAP.md` 状态；
2. 实现 + JVM 单测 + 相关 Compose / Room 测试编译；
3. `:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:compileDebugAndroidTestKotlin` 通过；
4. 同步 `README.md`、`docs/FEATURES.md`、`docs/USER-GUIDE.md`、`docs/PRD-and-Design.md`；涉及隐私时同步 `docs/PRIVACY.md`；
5. 不在本轮恢复正式签名、真机矩阵与对外发布。

---

## 8. 测试矩阵

| 层 | 工具 | 覆盖 |
| --- | --- | --- |
| 纯规则 | JVM 单测 | `ReaderArticleRules`、`LibraryReaderRules`、`PdfOutlineRules`、`PdfSearchRules`、`PdfSearchIndex` |
| 数据库 | Room in-memory + MigrationTestHelper | 21→22 旧资料保留、`sourceUrl` 为 null、新资料按 URL 查询 |
| 备份 | `BackupServiceTest` / `BackupCodecTest` | v7→v8 缺省、v8 往返、REPLACE / MERGE、非法 URL 置空、旧备份兼容 |
| 聊天 / 资料 | ViewModel / Repository 测试 | 整篇草稿门控、切换会话竞态、保存去重、配额、挂载回归 |
| Compose | `ReaderPageTest`、`LibraryPageTest`、`PdfReaderPageTest` | 动作行、忙碌态、域名副标题、目录 / 查找弹层、结果跳页 |
| 性能 | 真机或 Macrobenchmark（按当前搁置策略可只做编译 + 手工） | 500 页全文扫描、索引内存、本页查找延迟 |
| 手动 | — | 长文截断、重复保存、备份恢复、扫描件、200% 字体、深色夜纸 |

---

## 9. 风险与未决

| 风险 | 影响 | 处置 |
| --- | --- | --- |
| 40,000 字截断 | 超长文章后半段模型看不到 | 明确提示；资料架保存完整文件；后续可评估分块检索，不在本版 |
| 资料不可变快照 | 网页更新后资料仍是旧正文 | 同一 URL 返回「已存在」；用户删除后重存；不自动覆盖 |
| 备份 URL 校验 | 非法 `sourceUrl` 可能污染资料 | 只做长度 / 协议校验，恢复时非法值置空，不阻断备份 |
| PDF 大纲质量 | 部分 PDF 没有大纲或页码无法解析 | 无目录时隐藏按钮；跳过无法解析的条目，不报错 |
| 全文扫描耗时 | 大文档搜索慢 | 逐页扫描、增量结果、可取消、60 秒 / 5,000 页 / 8,000,000 字上限 |
| 索引内存 | 大文档占用高 | 8,000,000 字符上限；关闭 PDF / trim 清空；不写数据库 |
| 与「本页文字」共用文档 | 两个任务同时读 PDFBox 文档 | `PdfPageTextReader` 的 `@Synchronized` 串行；搜索逐页让出，可取消 |
| 扫描件 | 查找永远无结果 | 明确提示「没有可搜索的文字层」，不假装搜索成功 |
| 来源 URL 隐私 | 备份中出现用户读过的网址 | 属于用户主动保存的本地资料；不写入日志 / 导出；`PRIVACY.md` 说明 |
| 页面顶栏拥挤 | 200% 字体下标题被压缩 | 顶栏只放两个文字按钮；标题单行省略；弹层承载完整信息 |

未决问题（建议默认值，评审时确认）：

1. **「问整篇」是否要同时插入一句提问模板？** 建议不插入，只加文档附件并聚焦输入框；避免用户没注意就发送半句话。
2. **同一 URL 更新后是否覆盖资料？** 建议不覆盖，保持资料不可变；后续如需更新，单独做「重新抓取并替换」。
3. **PDF 查找默认范围？** 建议默认全文；「本页」作为显式切换，覆盖只想找当前页的场景。
4. **目录是否显示当前章节？** 本版不做章节推算；后续可根据当前页与目录页码做高亮。

---

## 10. 决策记录

| 编号 | 决策 |
| --- | --- |
| D-R15-1 | 「问整篇」以 `DOCUMENT` 草稿附件加入，不把正文写进输入框；仍不自动发送 |
| D-R15-2 | 整篇文章文件用 `.md`，`extractedText` 截断到 40,000 字，与现有文档附件 / 资料架同一口径 |
| D-R15-3 | 「存入资料架」生成 `md` 资料并新增可空 `sourceUrl`；Room v22、备份 v8 |
| D-R15-4 | 资料去重先按 URL、再按内容哈希；同一 URL 不覆盖旧资料 |
| D-R15-5 | PDF「页内搜索」实现为文本层全文查找 + 「本页」范围；不做 OCR、不建持久索引 |
| D-R15-6 | PDF 目录只读 PDF 自带大纲；不解析正文标题、不做版面分析 |
| D-R15-7 | 不新增 `PaperPage` 分支、不新增权限、不新增网络请求与第三方库 |
| D-R15-8 | 四个切片独立提交；S3 是唯一带数据库 / 备份迁移的切片 |

---

## 11. 文档同步与完成定义

交付每个切片时至少更新：

- `README.md`：来源阅读页动作、网页来源资料、PDF 目录 / 查找的一句话说明；
- `docs/FEATURES.md`：入口、限制、默认值与截断 / 搜索上限；
- `docs/USER-GUIDE.md`：操作步骤与失败排查；
- `docs/PRD-and-Design.md`：新增 FR 条目、数据模型、备份格式、已知限制；
- `docs/PRIVACY.md`：网页来源保存为资料、原始 URL 与正文的本地存储与备份范围；
- `docs/ROADMAP.md` 与 `docs/roadmap/README.md`：把 R-15 拆成对应条目并标记状态；交付后移入归档。

完成定义：

- 纯逻辑有 JVM 单测；Room 迁移、备份往返、Compose 页面有对应测试或明确的编译 / 手工验收记录；
- 旧备份可导入，旧资料可读，旧 PDF 阅读 / 缩放 / 问这一页不回归；
- 无新增权限、无第三方统计 / 广告 / 崩溃 SDK、无 API Key 进入新路径；
- 页面转场仍走 `InkPageTransition`，页内元素进出使用 `inkDissolve`；
- 触控区域 ≥ 48dp，字体 200% 与深色夜纸不截断、不重叠。

---

## 12. 交付记录（`0.4.0-27` 开发版）

按 S1 → S2 → S3 → S4 顺序实施：

| 切片 | 主要落点 |
| --- | --- |
| S1 R-15A | `data/reader/ReaderArticle.kt`、`AttachmentProcessor.importReaderArticle`、`ChatViewModel.attachReaderArticle`、`ReaderPage` 动作行与 `ChatScreen` 接线 |
| S2 R-15C-1 | `data/pdf/PdfOutline.kt`、`PdfPageTextReader.outline()`、`PdfReaderViewModel` 目录加载、`PdfReaderPage` 目录弹层 |
| S3 R-15B | `LibraryDocumentEntity.sourceUrl`、`LibraryDao`、`LibraryRules`、`LibraryRepository.saveReaderPage`、`LibraryViewModel`、`ReaderPage` 保存动作、Room v22 / `MIGRATION_21_22`、备份 v8 |
| S4 R-15C-2 | `data/pdf/PdfSearch.kt`、`PdfReaderViewModel` 稀疏索引 / 扫描状态机 / 取消、`PdfReaderPage` 查找弹层、`PaperTextField` 键盘搜索动作 |

验证：

- `.\gradlew.bat :app:testDebugUnitTest --rerun-tasks`：726 个用例通过（含新增 `ReaderArticleRulesTest`、`PdfOutlineRulesTest`、`PdfSearchRulesTest`、`PdfSearchIndexTest`，以及 `LibraryRulesTest` 的 `safeSourceUrl` / `sourceHost` 用例）。
- `.\gradlew.bat :app:compileDebugAndroidTestKotlin`：通过（含 `DatabaseMigrationTest` 1→22 / 21→22、`ReaderPageTest` 问整篇与存入资料架、`LibraryPageTest` 域名、`LibraryReaderSaveTest` 保存 / 去重 / 校验、`PdfReaderPageTest` 目录与查找、`PdfReaderInstrumentedTest` 大纲 / 查找 / 扫描件、`BackupServiceTest` 的 `sourceUrl` 往返与按 URL 去重用例）。
- `.\gradlew.bat :app:assembleDebug`、`.\gradlew.bat :app:lintDebug`：通过。
- Room schema `app/schemas/com.paperchat.data.PaperChatDatabase/22.json` 已生成。
- 未执行：真机 500 页全文查找性能、真实文章保存 / 备份恢复、字体 200%、深色夜纸、TalkBack、低内存；按当前搁置策略保留为人工验收项。
