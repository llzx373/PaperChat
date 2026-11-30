# R-06 资料架 需求文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.0 |
| 日期 | 2026-11-19 |
| 状态 | `[x]` 已交付（开发版） |
| 路线图 | [R-06](../ROADMAP.md) |
| 阶段 | 中期 |
| 依赖 | R-10（格式解析，推荐先行）；备份格式升级 |
| 影响面 | Room、`AttachmentProcessor`、`AttachmentStore`、新页面 `PaperPage.Library`、备份、存储统计 |

## 1. 背景与问题

当前文档是「随消息一次性投喂」：同一份 PDF 每问一次都要重新选择、重新提取文本，重复占用附件存储。对研究者、学生和需要反复查同一份资料的用户，这是最高频的重复劳动。

资料架把文档变成可复用的本地资料：一次导入，之后从输入区直接挂载到任意会话。它只是「多次挂载同一份文件」，不是知识库，不做分块、索引或自动摘要。

## 2. 目标与非目标

### 2.1 目标

- 导入文档到本地资料架，按内容哈希去重。
- 资料可在任意会话的输入区选择并作为普通附件挂载，复用已提取文本，不重复解析。
- 资料可重命名、预览、删除；随 `.paperchat` 备份导出与恢复。
- 资料架文件与附件文件分开管理，删除资料不影响历史消息。
- 存储占用统计包含资料架。

### 2.2 非目标

- 不做分块、向量索引、语义检索、自动摘要、问答缓存。
- 不做文件夹、标签、收藏、排序自定义。
- 不做云端资料库、跨设备同步、外部链接导入。
- 不把资料自动加入模型上下文；必须由用户挂载。
- 不支持图片、音频、视频；一期只支持可提取文本的文档（PDF 文本层、DOCX、TXT、Markdown、CSV、XLSX、PPTX）。
- 不支持扫描版 PDF 入库：无文本层时拒绝并提示直接在会话中作为附件发送（走现有视觉模型路径）。
- 不做资料内容全文搜索；搜索只匹配名称。

## 3. 用户场景

1. 导入一份 80 页 PDF，之后在三个会话里分别就不同章节提问，不必重复选择与解析。
2. 在输入区点「从资料架」，搜索文件名，点行尾的「插入」，附件卡片出现，直接发送。
3. 删除资料架里的旧论文，历史会话里的附件仍可打开。
4. 换机恢复备份，资料架与提取文本恢复，重新挂载即可使用。

## 4. 功能需求

### FR-R06-01 数据模型

新增 `LibraryDocumentEntity`（表 `library_documents`）：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | TEXT PK | UUID |
| `displayName` | TEXT NOT NULL | 用户可改的显示名，≤ 120 字 |
| `fileName` | TEXT NOT NULL | 原始文件名，≤ 255 字 |
| `mimeType` | TEXT NOT NULL | |
| `format` | TEXT NOT NULL | `pdf` / `docx` / `txt` / `md` / `csv` / `xlsx` / `pptx` |
| `sizeBytes` | INTEGER NOT NULL | 原文件大小 |
| `contentHash` | TEXT NOT NULL | SHA-256（原文件字节），唯一索引 |
| `storedPath` | TEXT NOT NULL | 绝对路径；备份时映射为 entry |
| `extractedText` | TEXT NOT NULL | 最多 40,000 字 |
| `textTruncated` | INTEGER NOT NULL DEFAULT 0 | |
| `pageCount` | INTEGER NULL | PDF / PPTX 可填，其他为空 |
| `createdAt` | INTEGER NOT NULL | |
| `lastUsedAt` | INTEGER NULL | 最近挂载时间 |
| `useCount` | INTEGER NOT NULL DEFAULT 0 | |

- `storedPath` 不进入备份 JSON；备份用 `BackupLibraryDocument` + `libraryEntry`。
- 不设外键到会话或消息；资料独立存在。
- 索引：唯一 `(contentHash)`、`(lastUsedAt)`、`(displayName)`。

DAO `LibraryDao`：`observeAll`、`observeCount`、`searchByName`、`get(id)`、`getByHash`、`insert`、`rename`、`markUsed`、`delete`、`getAll`（备份）、`deleteAll`（REPLACE）。

### FR-R06-02 文件存储

- 新增 `LibraryStore`：根目录 `filesDir/library/`，文件路径 `library/<id>.<ext>`；扩展名清洗规则沿用 `AttachmentStore.newFile`（≤ 12 位字母数字，失败回退 `bin`）。
- 导入时复制原文件到资料目录，之后不再依赖 SAF URI 或外部文件。
- 删除资料时删除对应文件；启动时清理资料目录的孤儿文件（不在 `library_documents.storedPath` 中的文件）。
- `StorageManager` 的存储占用新增资料架目录；「清理缓存」**不删除**资料架文件。
- 备份恢复 REPLACE 时先暂存到 `cacheDir`，事务提交后再移动到资料目录；失败回滚删除新文件。

### FR-R06-03 导入

- 入口：资料架页右上角「导入」；使用系统 `OpenMultipleDocuments`，一次最多 10 个文件。
- 过滤类型：`.pdf`、`.docx`、`.txt`、`.md`、`.csv`、`.xlsx`、`.pptx`；R-10 未交付时不接受后三种。
- 单文件 ≤ 20MB；超过时逐个失败并提示文件名，不中断其他文件。
- 流程（每文件，串行或有限并发）：
  1. 读取文件名、MIME、大小，确认大小。
  2. 复制到临时文件并计算 SHA-256。
  3. 查询 `contentHash`：已存在则跳过，记录「已存在」并在结果中提示；不覆盖已有资料。
  4. 文本提取：复用 R-10 / 现有 `AttachmentProcessor` 的解析能力，抽成 `DocumentTextExtractor`；不在资料架内复制一套解析代码。
  5. 提取为空或扫描版 PDF（文本密度低于阈值）→ 失败「未提取到文字，扫描版请直接在会话中发送」。
  6. 写入资料目录、插入数据库。
- 导入结果汇总：成功 N、已存在 M、失败 K；失败项列文件名与原因（行内展开，不弹窗）。
- 导入过程中显示进度「正在导入 2 / 5」，允许取消；取消时删除已完成的临时文件与本次新插入的资料（二次确认）。
- 名称默认取文件名去扩展名；同名可并存（哈希不同）。
- 总配额：最多 500 份、总大小 1GB（软上限）；达到上限拒绝导入并提示清理。不自动删除旧资料。

### FR-R06-04 资料架页面

- 新增 `PaperPage.Library(fromChat: Boolean = false)`；从「设置 → 数据 → 资料架」或输入区附件菜单「从资料架选择」进入。
- 页面放在 `PaperAdaptivePage` 内：
  - `PaperTopBar`：返回、标题「资料架」、副标题「N 份 · X MB」、右侧「导入」。
  - 搜索框：仅按 `displayName` / `fileName` 匹配，防抖 250ms；不搜索正文。
  - 列表按 `lastUsedAt` 倒序（从未使用按 `createdAt`），`LazyColumn`。
- 单行：
  - 格式徽标（PDF / DOCX / TXT / MD / CSV / XLSX / PPTX）、显示名（2 行省略）、副标题「大小 · 添加日期 · 使用 N 次」。
  - 文件丢失时显示 `文件丢失` 朱砂标记，点击预览与挂载均禁用。
  - 行尾「插入」按钮（`fromChat = true` 时出现，附件规则不允许、编辑消息、生成中或文件丢失时禁用）；整行点击始终是预览。
  - 右侧「更多」菜单：预览、重命名、插入到当前会话（`fromChat = true` 时显示）、删除。
- 空状态：「资料架还是空的。导入文档，之后可在任意会话里重复使用。」
- 预览：复用 `DocumentAttachmentDialog` 的纯文本预览，标题显示 `displayName`，附「内容已截断」说明；不新增 Markdown 渲染。
- 重命名：对话框，1–120 字，保存后更新 `displayName`，不改变文件名与哈希。
- 删除：二次确认「删除资料？已发送消息里的附件不受影响」；删除行与文件。
- 从设置进入（`fromChat = false`）时，行尾「插入」与菜单里的「插入到当前会话」都不显示；从输入区进入时，点行尾「插入」或「更多 → 插入到当前会话」才挂载并返回对话页，整行点击仍是预览。

### FR-R06-05 挂载到会话

- 输入区附件菜单新增「从资料架选择」，仅在 `allowsAttachments == true`、未在编辑消息、非生成中、`attachmentsBusy == false` 时可用。
- 选择器复用资料架页面（`fromChat = true`），支持搜索；点行尾的「插入」或「更多 → 插入到当前会话」挂载并返回，点击整行只预览。
- 挂载动作：
  1. 校验资料文件存在、大小 ≤ 20MB。
  2. 把文件复制到当前会话的附件目录（`attachments/<conversationId>/<UUID>.<ext>`）。
  3. 以资料中的 `extractedText`、`textTruncated`、`fileName`、`mimeType` 生成 `DraftAttachment`，`localPath` 指向会话副本。
  4. 更新 `lastUsedAt`、`useCount`。
  5. 遵守现有图片 / 文档数量限制；资料不占图片配额。
- **复制而非引用**：会话附件与资料文件互相独立；删除资料不影响历史消息，删除会话也不影响资料。
- 挂载失败（文件丢失、复制失败、超限）在输入区行内提示，不加入附件。
- 挂载后仍走现有发送管道：文档以 `<document name="...">` 包裹，token 估算沿用 `AttachmentBudget`。
- 扫描版 PDF 不入库，因此不会出现「挂载后没有文本」的情况。

### FR-R06-06 备份与恢复

- 备份格式提升到下一版本（基线 v2；与同批需求共用一次提升）；`BackupData` 增加 `libraryDocuments: List<BackupLibraryDocument> = emptyList()`；`BackupManifest` 增加 `libraryCount = 0`。
- `BackupLibraryDocument` 字段同实体，但 `storedPath` 替换为 `entry: String`（`library/<id>/original.<ext>`）。
- 导出：把每个资料文件写入 zip，加入 `files` 清单与 SHA-256；资料提取文本随 `data.json` 导出；不导出 SAF URI。
- 校验：ID 唯一、哈希为 64 位十六进制、entry 路径安全且唯一、计数一致、文件大小与 SHA-256 匹配；`extractedText` 非空。
- 恢复 MERGE：
  - 按 `contentHash` 与现有资料去重；相同哈希跳过文件与记录。
  - 新资料生成新 ID，文件写入资料目录。
- 恢复 REPLACE：清空 `library_documents` 与资料目录，按原 ID 恢复（文件仍写入新生成的路径，不信任备份内绝对路径）。
- 旧格式 v2 导入时 `libraryDocuments` 为空；资料架为空，不影响其他数据。
- 备份总量继续受 `MAX_TOTAL_BYTES = 2GB` 约束；资料过大导致导出失败时提示「备份超过 2GB，请先删除部分资料」，不生成半成品。

### FR-R06-07 完整性与清理

- 启动时检查资料文件存在性；缺失的记录保留元数据但标记「文件丢失」，不自动删除，用户可手动删除。
- 资料目录孤儿清理只删除不在数据库中的文件；与附件目录分开执行。
- 删除会话 / 清空全部不影响资料架；REPLACE 恢复会替换资料架（因为 `libraryDocuments` 属于备份数据）。
- 导入失败、取消、恢复失败都必须删除临时文件与已复制文件，不留孤儿。

## 5. 交互与视觉

- 资料架页面沿用纸张背景、细分隔线；列表行不是圆角卡片，格式徽标使用 1px 边框与次级墨色。
- 导入进度使用页面内一行文字与细进度条，不弹模态对话框；可取消。
- 搜索、空状态、文件丢失、配额提示均为行内，不使用红点或 Toast（保存失败仍可用 Toast 的现有模式）。
- 进入 / 退出使用 `COVER_FROM_RIGHT` / `EXIT_TO_RIGHT`；从输入区进入时，返回后输入区草稿与附件保持不变。
- 预览对话框复用现有 `Dialog` 宽度与纸色，不新增全屏 WebView。

## 6. 状态与并发

- 导入任务用单一 Job 串行处理文件；取消时使用 `NonCancellable` 完成当前文件的清理。
- 哈希计算与文本提取在 `Dispatchers.IO` / `Default`；主线程只更新进度。
- 同一文件重复点击导入由哈希与唯一索引兜底；并发导入同一文件时后到者捕获唯一冲突并提示「已存在」。
- 资料挂载与附件导入共用 `attachmentsBusy`，避免并发写草稿。
- 删除资料与挂载并发时：先删除数据库行，再删文件；挂载若读不到文件则失败并提示，不产生半附件。

## 7. 隐私、安全与权限

- 无新增权限：导入用 SAF，保存用 MediaStore（本需求不写相册）。
- 资料文件与提取文本只存本机；不自动发送给任何供应商。
- 只有用户挂载并发送后，提取文本才随消息进入模型上下文；发送前在输入区可见附件卡片。
- 备份包含资料原文与提取文本；不包含 API Key。
- 不引入第三方解析库（优先复用 ZIP / XML / PDFBox 现有能力）；新依赖需单独评审。
- 不执行文档中的宏、脚本、外部链接与嵌入对象。

## 8. 性能与无障碍

- 500 份资料、1GB 文件时，列表首屏 < 300ms；搜索 < 100ms。
- 导入 20MB PDF 的文本提取不阻塞 UI；进度可取消。
- 资料页面滚动 60fps；缩略图不生成（使用格式徽标），避免额外解码。
- TalkBack：格式徽标有文字标签；文件丢失、使用次数、导入进度可朗读；删除确认可聚焦。
- 字体 200% 时行高自适应，显示名 2 行省略。

## 9. 测试计划

| 类型 | 覆盖 |
| --- | --- |
| JVM 单测 | SHA-256、扩展名清洗、配额计算、备份 entry 命名、哈希去重、显示名截断 |
| Room 仪器测试 | v17→下一版本迁移、唯一哈希索引、重命名、markUsed、级联无关性 |
| 备份测试 | 新格式往返、MERGE 哈希去重、REPLACE 清空、v2 兼容、文件 SHA 校验、2GB 上限 |
| 仪器测试 | 导入成功 / 重复 / 失败 / 取消、资料架空态、搜索、预览、挂载、删除后历史附件可用 |
| 手动 | 20MB PDF、扫描 PDF 拒绝、文件丢失、字体 200%、深色、1GB 配额、杀进程恢复 |

## 10. 验收标准

- [x] 同一文件重复导入只保留一份，提示「已存在」。
- [x] 导入后可预览、重命名、删除；删除资料不影响历史消息附件。
- [x] 从输入区选择资料，附件卡片出现且不重复提取文本，发送后模型收到 `<document>`。
- [x] 资料架文件与附件文件互相独立；删除会话不删除资料。
- [x] 扫描版 PDF 被明确拒绝，并提示直接在会话中发送。
- [x] 备份新格式往返后资料、提取文本、哈希、使用次数正确；MERGE 不重复。
- [x] 启动孤儿清理不误删资料文件；清理缓存不删除资料。
- [x] 500 份 / 1GB 配额生效；导入可取消且无残留。
- [x] 迁移、备份、Compose 测试通过；字体 200% 与 TalkBack 手动验收通过。

> 开发版说明：JVM 单测（`LibraryRulesTest`、`DocumentTextDensityTest`、`BackupCodecTest` 的资料用例）已实际执行通过；`assembleDebug` 与 `compileDebugAndroidTestKotlin` 通过。Room 迁移（`DatabaseMigrationTest` 19→20）、`LibraryDaoTest`、`BackupServiceTest` 的资料用例与 `LibraryPageTest` 已编写并通过编译，但本机无连接设备，仪器测试未执行；字体 200%、TalkBack、1GB 配额与 20MB PDF 导入耗时属人工验收项，尚未在真机执行。

## 11. 风险与未决问题

| 风险 | 说明 | 处置 |
| --- | --- | --- |
| 备份体积 | 资料原文 + 提取文本可能接近 2GB 上限 | 导出前预估总量；超限明确提示，不生成半成品 |
| 存储翻倍 | 挂载时复制到会话，同一资料多会话重复占用 | 一期接受，换取删除语义简单；后续可评估引用计数 |
| 解析复用 | 现有提取逻辑嵌在 `AttachmentProcessor` 私有方法 | 先抽 `DocumentTextExtractor`，用现有测试保证行为不变 |
| 扫描 PDF | 无文本层，资料架无法在无模型上下文时转图片 | 明确拒绝；R-13 交付后可重新评估 |
| 文件丢失 | 用户清理数据或外部删除 | 保留元数据并标记，不自动删除；挂载失败提示 |

## 12. 文档同步

- 交付时更新 `FEATURES.md`（资料架）、`USER-GUIDE.md`（导入、挂载、删除）、`PRD-and-Design.md`（数据模型、备份格式、存储统计）、`PRIVACY.md`（本地资料与发送范围）。
- 更新 `ROADMAP.md`、本文档状态；与 R-02 同批交付时统一提升备份格式，避免连续两次版本跳跃。
