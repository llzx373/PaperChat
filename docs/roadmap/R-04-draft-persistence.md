# R-04 草稿持久化 需求文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.1 |
| 日期 | 2026-11-19 |
| 状态 | `[x]` 已交付（开发版；Room v19，设备侧仪器测试未运行） |
| 路线图 | [R-04](../ROADMAP.md) |
| 阶段 | 近期 |
| 依赖 | 无 |
| 影响面 | Room v19、`ChatViewModel`、`ChatUiState`、`ChatScreen`、`DraftDao`、`AttachmentProcessor` / `AttachmentStore` |

## 1. 背景与问题

输入文本与 `draftAttachments` 只存在于 `ChatUiState`，没有数据库记录。进程被系统回收、崩溃或冷启动后：

- 输入文字全部丢失。
- 草稿附件文件虽然已写入 `filesDir/attachments/<conversationId>/`，但启动时 `cleanupOrphans` 会因为没有 `attachments` 行而把它们当孤儿删除。

此外，切换会话时 `discardDraftFiles()` 会主动删除草稿；用户切回来也无法恢复。这直接伤害「随手记录」的场景。

## 2. 目标与非目标

### 2.1 目标

- 每个会话保存一份草稿（文本 + 草稿附件引用），进程回收、冷启动、切换会话后可恢复。
- 草稿附件的文件生命周期与草稿记录一致：不被孤儿清理误删，删除草稿时一起删除。
- 发送成功、清空草稿、删除会话、清空全部时正确清理，不留孤儿文件。
- 草稿不进入 `.paperchat` 备份，不进入模型上下文，直到用户发送。

### 2.2 非目标

- 不做跨设备同步、云草稿。
- 不做多份草稿版本、历史撤销、草稿箱页面。
- 不保存「编辑历史消息」时的临时文本为草稿；编辑是独立模式。
- 不改变附件大小、数量、格式限制。
- 不把草稿计入使用统计、搜索、全文检索。

## 3. 用户场景

1. 写了一半长问题，切去另一个会话查资料，再切回来，文字与附件还在。
2. 写完未发送，按 Home 键；系统几小时后杀掉进程，重新打开仍在原会话看到草稿。
3. 草稿里放了 2 张图，删除其中一张，进程被杀后重开，剩下的 1 张仍在。
4. 发送成功后，草稿清空；发送失败，草稿完整保留。

## 4. 功能需求

### FR-R04-01 数据模型

新增两张表（Room 下一版本，基线 v17）：

`drafts`：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `conversationId` | TEXT PK, FK → conversations CASCADE | 每个会话最多一份草稿 |
| `text` | TEXT NOT NULL DEFAULT '' | 输入框文本 |
| `updatedAt` | INTEGER NOT NULL | 毫秒时间戳 |

`draft_attachments`：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | TEXT PK | 与 `DraftAttachment.id` 一致 |
| `conversationId` | TEXT NOT NULL, FK → conversations CASCADE | 索引 |
| `kind` / `fileName` / `mimeType` / `sizeBytes` | 同 `AttachmentEntity` | |
| `localPath` / `sendPath` / `width` / `height` | 同 `AttachmentEntity` | 本地文件已存在 |
| `extractedText` / `textTruncated` | 同 `AttachmentEntity` | |
| `sortOrder` | INTEGER NOT NULL | 保持顺序 |
| `createdAt` | INTEGER NOT NULL | |

- 不设 `messageId`；草稿附件不属于任何消息。
- `dedupe` 不适用；同一文件可以重复添加，沿用现有附件行为。
- 迁移只建表与索引，不回填旧数据（旧草稿在内存中，无法恢复）。

DAO `DraftDao`：

- `getDraft(conversationId)`、`observeDraft(conversationId)`。
- `upsertText(conversationId, text, updatedAt)`。
- `getAttachments(conversationId)` 按 `sortOrder`。
- `insertAttachment`、`deleteAttachment(id)`、`deleteAllAttachments(conversationId)`。
- `deleteDraft(conversationId)`（文本 + 附件记录）。
- `getAllAttachmentPaths()`：返回全部 `localPath` 与 `sendPath`，用于孤儿清理。
- `clearAll()`（REPLACE 恢复后使用）。

### FR-R04-02 文本保存

- `ChatViewModel.updateInput` 更新内存状态后，启动 500ms 防抖写入；同一会话的连续输入合并为一次写。
- 以下时机立即写入，不等待防抖：
  - 切换会话前。
  - 新建会话前。
  - 发送前（发送成功后清除）。
  - 应用进入后台 / `ON_STOP`。
  - 页面退出（返回键离开对话页）。
- 写入在 `Dispatchers.IO`；失败只记录错误，不影响输入与发送，下一次保存重试。
- 文本上限 200,000 字；超过时**内存保留全文**，持久化只保留前 200,000 字，并在输入区提示「草稿过长，超出部分不会保存」。不阻塞发送。
- 空文本且无附件时删除 `drafts` 行，避免空记录。
- 当前会话 ID 尚未创建（`currentConversationId == null`）时跳过持久化；会话创建后立即补写一次。

### FR-R04-03 草稿附件保存

- 添加附件成功后立即写入 `draft_attachments`（不防抖）；失败则回滚文件并提示。
- 删除附件时先删记录，再删文件；两步顺序保证不会出现「记录指向已删文件」。
- 附件数量、图片数量、单文件大小、提取文本上限全部沿用 `AttachmentProcessor` 现有常量，不新增规则。
- 恢复时逐条校验 `localPath` 存在且可读：
  - 存在：恢复为 `DraftAttachment`，保持顺序。
  - 缺失：删除该记录，跳过并汇总提示「N 个草稿附件已丢失」。
- 恢复附件不重新提取文本；直接使用数据库中的 `extractedText`。
- 草稿附件文件仍存放在 `filesDir/attachments/<conversationId>/`；不新建目录、不改变备份附件路径。

### FR-R04-04 会话切换与恢复

- `selectConversation(target)`：
  1. 立即保存当前会话草稿。
  2. 清空输入框、草稿附件、错误与编辑状态。
  3. 异步读取目标会话草稿与附件。
  4. 仅当 `currentConversationId` 仍等于目标、且 `input` 仍为空时写入 UI，避免覆盖用户在加载期间输入的内容。
- 冷启动 / 进程恢复后，进入初始会话时同样执行恢复。
- 恢复过程中输入框可用；若用户在加载完成前开始输入，保留用户输入，不写入旧草稿（旧草稿仍留在数据库，下次进入可恢复）。
- `newConversation`：
  - 当前会话无消息：清空当前草稿（与现有「复用空会话」行为一致）。
  - 当前会话有消息：创建新会话，新会话草稿为空。
- 删除当前会话 / 清空全部：删除对应草稿记录与文件；若删除的是当前会话，进入新的空会话，不恢复旧草稿。
- 编辑历史消息（`startEdit`）：
  - 不修改已保存的普通草稿；编辑文本只存在内存。
  - 进入编辑前保存普通草稿；取消编辑后恢复普通草稿。
  - 编辑发送成功创建分支后，普通草稿保持进入编辑前的内容（不自动清空），除非用户随后发送普通消息。
- 引用动作（R-01 / 消息级引用）写入普通草稿；若正在编辑，按现有行为先退出编辑，再写入。

### FR-R04-05 发送与清理

- 发送成功：
  - 删除 `drafts` 行与 `draft_attachments` 行。
  - **不删除文件**：文件已由消息附件接管（发送时 `addAttachments` 复用同一路径），删除会导致历史消息附件丢失。
  - 清空内存中的输入与草稿附件。
- 发送失败（`restoreFailedSend`）：
  - 保留文件与记录；把输入与草稿附件恢复到 UI。
  - 若记录已被清除，重新写入。
- 手动清空输入（文本与附件都为空）时删除草稿行。
- 删除单条消息不影响草稿。
- 应用启动的 `cleanupOrphans` 必须把 `draft_attachments` 的 `localPath` / `sendPath` 计入已知路径；否则草稿文件会被误删。
- REPLACE 恢复备份后调用 `draftDao.clearAll()`，并让 `cleanupOrphans` 清理旧草稿文件；MERGE 恢复不动本地草稿。

### FR-R04-06 备份语义

- `drafts` / `draft_attachments` **不进入** `.paperchat`，不修改 `BackupData` 与 `FORMAT_VERSION`。
- 恢复备份（MERGE 或 REPLACE）不得把备份里的内容写成草稿。
- 备份导出不等待草稿写入，不阻塞。

## 5. 交互与视觉

- 恢复草稿是静默行为，不弹提示、不显示「已恢复草稿」。
- 附件丢失提示使用输入区现有 `attachmentNotice` 通道，3 秒后自动消失。
- 草稿过长提示同理，不阻塞输入。
- 不新增草稿箱入口、不显示「草稿」标签。

## 6. 状态与并发

- 同一会话的保存任务串行化：后一次写入覆盖前一次，使用 `Mutex` 或单线程 actor，避免乱序。
- 会话切换时取消目标会话之外的所有保存任务；切换前同步保存当前会话。
- 恢复任务与输入任务竞争时，以「用户当前输入优先」为准（见 FR-R04-04）。
- 数据库写入失败不改变内存状态；下一次防抖或关键时刻重试。
- 进程被杀时最多丢失最后 500ms 的输入；附件记录是即时写入，不丢。

## 7. 隐私、安全与权限

- 草稿只存本机 Room 与内部存储，不进入备份、不进入模型上下文、不进入搜索。
- 无新增权限、无网络请求、无第三方 SDK。
- 删除草稿时同时删除文本与附件文件；卸载应用随应用数据清除。
- 日志不记录草稿正文，只记录会话 ID 与错误类型。

## 8. 性能与无障碍

- 500ms 防抖 + IO 写入，输入不掉帧；单次写入不超过 1MB 文本（正常输入远低于）。
- 恢复 4 张图片 + 文本在 200ms 内完成（不重新解码图片）。
- 输入框的无障碍行为不变；附件丢失提示可被 TalkBack 播报。
- 草稿恢复不改变光标位置策略：恢复后光标置于文本末尾，不自动弹出键盘。

## 9. 测试计划

| 类型 | 覆盖 |
| --- | --- |
| Room 仪器测试 | v18→19 迁移、upsert、附件顺序、级联删除、`getAllAttachmentPaths` |
| JVM 单测 | 文本截断、空草稿判定、保存合并、恢复竞争条件（输入优先） |
| 仪器测试 | 输入 → 切会话 → 切回恢复；添加/删除附件；发送成功清空；发送失败保留 |
| 手动 | `adb shell am kill` 后恢复；ON_STOP 保存；删除会话；清空全部；REPLACE 恢复后旧草稿清理 |
| 回归 | 编辑消息、引用、重写、分支切换、附件限制、启动孤儿清理 |

实施记录（开发版）：

- JVM 单测 `DraftRulesTest`（13 例）、`DraftSaverTest`（8 例）已在本机通过（`:app:testDebugUnitTest`）。
- Room / 聊天层仪器测试 `DraftDaoTest`、`DraftPersistenceTest` 与扩展后的 `DatabaseMigrationTest`（含 18→19）已编译通过（`:app:compileDebugAndroidTestKotlin`）；本机无设备，未执行。
- 手动项（进程回收、ON_STOP、REPLACE 恢复）尚未在真机执行。

## 10. 验收标准

- [x] 输入文本后强杀进程，重进同一会话，文本仍在（实现路径：500ms 防抖 + `ON_STOP` / 离开页面立即写；仪器测试与手动验收待真机）。
- [x] 草稿附件在强杀后仍在，且未被启动清理删除（`cleanupOrphans` 计入草稿路径）。
- [x] 切换会话再切回，文本与附件恢复，顺序不变。
- [x] 发送成功后草稿清空，历史消息附件仍可打开（只删记录不删文件）。
- [x] 发送失败后草稿完整保留。
- [x] 删除会话 / 清空全部后，草稿记录与文件都被清理，无孤儿。
- [x] 草稿不进入备份、搜索、统计与模型上下文。
- [ ] Room 迁移测试与手动进程回收验收通过（仪器测试已编译，未在设备上运行）。

## 11. 风险与未决问题

| 风险 | 说明 | 处置 |
| --- | --- | --- |
| 发送成功删文件 | 草稿文件与消息附件共用路径 | 明确「只删记录不删文件」；加回归测试 |
| 恢复覆盖输入 | 异步恢复可能覆盖用户新输入 | 仅当输入为空且会话未变时写入 |
| 编辑模式冲突 | 编辑文本可能被误存为草稿 | 编辑期间跳过草稿保存；进入/退出时保存/恢复普通草稿 |
| 数据库体积 | 超长文本与 4 万字提取文本重复存储 | 文本上限 200,000 字；附件提取文本只存一份 |
| 迁移风险 | 新表外键级联依赖 conversations | 迁移只建表；用 `DatabaseMigrationTest` 覆盖 18→19 |

## 12. 文档同步

- 交付时更新 `FEATURES.md`（草稿恢复）、`USER-GUIDE.md`（切会话/杀进程说明）、`PRD-and-Design.md`（数据模型、Room 版本、输入章节）。
- `PRIVACY.md` 增加「草稿仅本机、不进入备份」的说明。
- 更新 `ROADMAP.md` 与本文档状态；无需提升备份格式。

实施后状态：`README.md`、`docs/FEATURES.md` §2.7、`docs/USER-GUIDE.md` §3.7 / §13 / §14、`docs/PRD-and-Design.md`（Room v19、数据模型、迁移清单、§3.17、§4.5.3 输入栏、测试现状）与 `docs/PRIVACY.md` 均已同步；`BackupData` / `FORMAT_VERSION` 未改动。
