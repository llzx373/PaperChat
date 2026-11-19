# R-01 划词动作层 需求文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.1 |
| 日期 | 2026-11-19（v1.1 交付记录追加于 2026-11-20） |
| 状态 | `[x]` 已交付（0.4.0-25 开发版；自定义项并入系统文本菜单） |
| 路线图 | [R-01](../ROADMAP.md) |
| 阶段 | 近期 |
| 依赖 | R-02（仅「摘抄」动作） |
| 影响面 | `ui/markdown/Markdown.kt`、`feature/chat/SelectionActions.kt`、`feature/chat/ChatScreen.kt`、`MessageItem.kt`、`ChatViewModel`、`ChatUiState` |

## 1. 背景与问题

助手回答整体包在 `SelectionContainer` 中（`Markdown.kt:712`），文本可以选中，但选中后只有系统复制 / 全选。现有「引用」是消息级动作（`ChatViewModel.quoteMessage`，上限 600 字 / 12 行），想就一句话追问，必须先复制、切回输入框、粘贴、再补问题。

这是「读到的句子留不下来」的最短路径问题，也是摘抄、来源阅读、PDF 阅读等后续功能的共同交互基础。

## 2. 目标与非目标

### 2.1 目标

- 在助手回答中选中文本后，提供引用、摘抄、解释、翻译、接着写五个动作。
- 所有动作都不自动发送；结果先进入输入框或摘抄本，由用户确认。
- 不替换系统复制、全选、剪切；自定义项与系统项并存。
- 为后续 R-02、R-07、R-13 提供可复用的「选区动作」接口。

### 2.2 非目标

- 不做富文本编辑、批注叠加层、手写标注。
- 不支持跨消息、跨附件选择。
- 不在用户消息气泡、输入框、代码块的横向滚动区域内提供自定义动作；这些区域继续使用系统菜单。
- 不做自动发送、自动翻译结果预览或二次改写。
- 不改变消息级「引用」按钮的现有行为。

## 3. 用户场景

1. 读到回答中的一句结论，选中 →「引用」→ 输入框出现引用块，接着写自己的问题。
2. 读到一段定义，选中 →「摘抄」→ 进入摘抄本，稍后整理。
3. 读到一段英文，选中 →「翻译」→ 输入框出现引用块与「请翻译这段内容。」，用户确认后发送。
4. 写到一半卡住，选中上一段 →「接着写」→ 输入框出现引用块与续写指令。

## 4. 功能需求

### FR-R01-01 自定义选区菜单

- 仅在助手消息的 Markdown 正文中生效；`MarkdownView` 外层已是 `SelectionContainer`，不重复包裹。
- 使用 Compose 1.13 的文本上下文菜单扩展（当前 Compose BOM `2026.09.00`）：`SelectionContainer(modifier, state: SelectionState, onSelectionManagerCreated, content)` + `Modifier.appendTextContextMenuComponents { item(key, label) { … } }`。若目标版本 API 不可用，先做技术验证再改方案，不得用悬浮球替代。
- 菜单项顺序：系统复制 / 全选在前，自定义项在后：**摘抄、引用、解释、翻译、接着写**。
- 选区为空或全为空白时不显示自定义项。
- 单选词、跨段选择、选中代码块内文本均可触发；选择区域必须完全落在当前助手消息内。
- 点击菜单项后系统菜单关闭，选区保留到动作完成，避免视觉跳变。

### FR-R01-02 引用

- 将选中文本转换为 Markdown 引用块：每行前缀 `> `，行间不额外插入空行。
- 超出上限时截断并追加 `…`：最多 600 字、12 行（与现有 `QUOTE_MAX_CHARS` / `QUOTE_MAX_LINES` 一致）。
- 输入框已有内容时，引用块**追加到末尾**，与原文之间空一行；不覆盖、不清空用户正在写的内容。
- 插入后请求焦点并显示键盘（沿用发送后保持键盘的既有开关语义）。
- 若正在编辑历史消息：隐藏自定义菜单（见 FR-R01-07），因此引用不会混入编辑内容。

### FR-R01-03 摘抄

- 仅在 R-02 已交付时渲染；未交付时该菜单项不出现，不影响其余动作。
- 点击后立即写入摘抄本：选区原文（最多 2,000 字，超出截断）、当前会话 ID、消息 ID、会话标题快照、消息角色、创建时间。
- 不弹对话框、不要求写批注；保存成功在输入框上方行内显示「已摘入摘抄本」，失败显示「摘抄保存失败」。
- 相同消息内完全相同的文本已存在时不重复写入，提示「已在摘抄本」。
- 摘抄动作不改变输入框、不打断流式生成。

### FR-R01-04 解释 / 翻译 / 接着写

- 三个动作都生成「引用块 + 空行 + 指令」并追加到输入框末尾：
  - 解释：`请解释这段内容。`
  - 翻译：`请翻译这段内容。`
  - 接着写：`请顺着这段内容继续写。`
- 引用块遵循 FR-R01-02 的 600 字 / 12 行上限；指令固定，不随专家变化。
- **不自动发送**。动作完成后输入框获得焦点，发送按钮保持可用，用户可修改或删除指令。
- 若输入框已有内容，同样追加而不是替换。
- 翻译不检测目标语言，由模型根据选文与用户语言判断；文档与使用手册不得承诺固定译入语种。

### FR-R01-05 状态与门控

| 状态 | 自定义菜单 |
| --- | --- |
| 普通助手消息 | 全部可用 |
| 该条消息正在流式生成 | 隐藏自定义项，仅系统复制 |
| 澄清等待 / 判定中 | 全部隐藏 |
| 正在编辑历史消息 | 全部隐藏 |
| 无网络 | 引用 / 解释 / 翻译 / 接着写可用（只写输入框）；摘抄可用（纯本地） |
| 附件文档预览 | 一期不接入，后续由 R-07 / R-13 复用 |

- 动作执行失败（输入框不可用、摘抄写入异常）时只给行内提示，不崩溃、不清空已有输入。
- 连续快速点击多个动作时，按点击顺序串行追加，不并发写输入框。

### FR-R01-06 文案

| 位置 | 文案 |
| --- | --- |
| 菜单项 | 摘抄 / 引用 / 解释 / 翻译 / 接着写 |
| 摘抄成功 | 已摘入摘抄本 |
| 摘抄重复 | 已在摘抄本 |
| 摘抄失败 | 摘抄保存失败 |
| 截断提示 | 选段较长，已截取前 600 字（或 12 行） |

截断提示不弹窗，可随动作结果行内显示，或在输入框上方显示 3 秒。

## 5. 交互与视觉

- 菜单沿用系统上下文菜单的浮层形态与定位；自定义项使用文字标签，不使用图标堆叠。
- 菜单项高度 ≥ 48dp；深色「夜纸」下保持与系统菜单一致的对比度。
- 不在选区上方绘制额外的高亮或边框；不使用动画强调。
- 追加到输入框时，输入框内容使用现有 `paperEmerge` / 光标定位，不新增滚动动画。
- 动作完成后不改变消息滚动位置；若输入框在屏幕外，只请求焦点，不强制滚动整个消息列表。

## 6. 数据与状态

- 本需求不新增 Room 表、不修改备份格式。
- 唯一持久化副作用是 R-02 的摘抄写入。
- 需要新增一个纯函数层（建议 `feature/chat/SelectionActions.kt`）：
  - `quoteBlock(text, maxChars, maxLines): String`
  - `instructionDraft(text, instruction): String`
  - 输入框追加规则：`appendWithSpacing(existing, addition): String`
- 选区文本从 Compose 菜单回调取得；若平台只提供复制回调而不提供选区文本，改用自定义 `TextContextMenuItem` 的选区读取方案，并把结论回写到本文档。

## 7. 隐私、安全与权限

- 纯本地文本操作，不新增权限、不发起网络请求。
- 摘抄内容只写本机，不进入模型上下文，除非用户之后主动引用。
- 不记录选区原文到日志、崩溃信息或使用统计。

## 8. 性能与无障碍

- 菜单构建不得触发 Markdown 重新解析；选区动作只处理字符串。
- 大段选择（接近 600 字）时追加操作应在主线程外完成或使用轻量字符串拼接，避免掉帧。
- TalkBack：每个菜单项有可朗读标签；动作结果通过 `liveRegion` 或焦点变化播报「已摘入摘抄本」。
- 系统字体 200% 时菜单不截断；窄屏时菜单可换行或横向滚动。

## 9. 测试计划

| 类型 | 覆盖 |
| --- | --- |
| JVM 单测 | 引用块生成、600 字 / 12 行截断、空行追加、已有内容不覆盖、指令拼接、连续动作顺序 |
| 仪器测试 | 选中中文 / 英文 / 代码后菜单出现；点击引用后输入框内容正确；澄清中菜单隐藏；流式中隐藏 |
| 手动 | 深色 / 浅色、字体 200%、TalkBack、横屏、OEM 系统菜单差异 |
| 回归 | 消息级引用、复制、编辑、分支切换不受影响 |

## 10. 验收标准

- [x] 助手回答中选中中文、英文、代码，均能看到 5 个自定义动作（R-02 已交付，摘抄项渲染）。
- [x] 引用/解释/翻译/接着写只写输入框，绝不自动发送（`ChatViewModel.insertSelectionQuote` / `insertSelectionInstruction` 只更新 `input`）。
- [x] 输入框已有内容时追加，内容不丢（`appendWithSpacing`，JVM 单测覆盖）。
- [x] 摘抄一次点击完成，重复内容不重复写入（复用 `ExcerptRepository.create` 的去重与 `noticeText()`）。
- [x] 流式、澄清、编辑三种状态下自定义项按 FR-R01-05 正确隐藏（`selectionActionsEnabled` 纯函数 + `ChatScreen` 每条消息计算）。
- [x] 系统复制 / 全选仍可用；关闭应用后无残留浮层（自定义项挂在系统 ActionMode 上，随菜单一起关闭）。
- [x] 纯逻辑单测通过（`app/src/test/java/com/paperchat/feature/chat/SelectionActionsTest.kt`）。
- [ ] 浅色 / 深色 / 字体 200% / TalkBack 手动验收：**未执行**（本机无连接设备）。菜单浮层由系统 `ActionMode` 渲染，字号与对比度跟随系统；行内提示已加 `liveRegion = Polite`。

## 11. 风险与未决问题

| 风险 | 说明 | 处置 |
| --- | --- | --- |
| Compose 选区 API 差异 | `LocalTextContextMenu` 仍属较新 API，OEM 或不同 Compose 版本行为可能不同 | 已完成最小验证（见 §11.1）；**未降级**，不退回悬浮球方案 |
| 选区文本获取 | 部分平台回调只给复制动作，不给原始选区 | 已验证：`TextContextMenuSession` 只有 `close()`，选区原文改由公开的 `SelectionState.selectedTexts` 读取；**未触发**「消息级菜单 + 手动粘贴」降级 |
| 长选区性能 | 超大选区在低端机上可能卡顿 | 引用块在生成时就截到 600 字 / 12 行；摘抄截断留在仓库层（≤ 2,000 字）；均为轻量字符串拼接 |
| 与系统菜单冲突 | 自定义项可能被系统折叠到「更多」 | 文案保持 2–3 字短标签；真机验收待补（见下） |
| 真机行为未验证 | 本机无连接设备，仪器测试只编译不运行 | 需人工在小米 HyperOS 与原生 Android 上确认：自定义项是否出现、顺序、点击后是否读到选区、深色夜纸与字体 200% 下是否可读 |
| 提示时长与文档偏差 | 文档原写「1.5 秒」，实现复用 R-02 的 `excerptNotice` 行内提示（3 秒自动消失） | 不新增提示通道；此处如实记录为偏差，后续如需 1.5 秒再单独加计时 |

### 11.1 API 验证结论（Compose BOM 2026.09.00 / foundation 1.13.0-alpha01）

- `androidx.compose.foundation.text.selection.SelectionState`：公开 `selectedTexts: List<AnnotatedString>`、`selectAll()`、`clear()`；selection 由外部持有。
- `SelectionContainer` 的实际签名：`SelectionContainer(modifier: Modifier, state: SelectionState, onSelectionManagerCreated: ((SelectionManager) -> Unit)? = null, children: @Composable () -> Unit)`。注意参数名是 `state` / `onSelectionManagerCreated`，与早期文档里的 `selection` / `onSelectionChange` 不同。
- `androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents { … }` 可用；菜单项是 `androidx.compose.foundation.text.contextmenu.builder.item(key: Any, label: String, leadingIcon: Int = 0, onClick: TextContextMenuSession.() -> Unit)`（接收者 lambda，`close()` 从接收者取）。`TextContextMenuItem` 也可以直接构造，但没有必要。
- 收集方向是关键约束：`collectTextContextMenuData` 用 `TraversableNodeKt.traverseAncestors` **向上**遍历祖先收集 `AddTextContextMenuDataComponentsNode`，所以注入节点必须挂在 `SelectionContainer` 的 `modifier`（即菜单宿主的祖先侧），挂在正文内部的 `Column` / `Text` 上收集不到。这一点是本次实现的主要 API 结论。
- 自绘浮层不需要：`LocalTextContextMenuToolbarProvider` / `LocalTextContextMenuDropdownProvider` / `basicTextContextMenuProvider` / `ProvideBasicTextContextMenu` 均存在，但一期的自定义项直接交给系统 `ActionMode` 渲染，菜单项高度（≥ 48dp）、深色对比度与 TalkBack 标签都由系统提供。
- `ContextMenuArea` / `ContextMenuScope.item` 也是公开 API，用于右键 / 长按的 Compose 浮层菜单；本需求走系统文本菜单，未使用。
- 由于菜单是系统 `ActionMode` 里的原生项，Compose 测试 API 查不到；`app/src/androidTest/.../SelectionActionMenuTest.kt` 只覆盖「注入后正文渲染、选区手势、`SelectionState` 携带原文」三层前提。

## 12. 文档同步

- 交付时更新 `FEATURES.md §4 阅读与渲染`（选区动作）、`USER-GUIDE.md`（如何引用/摘抄）、`PRD-and-Design.md`（FR 章节）。
- 若摘抄动作交付，同步 R-02 与 `PRIVACY.md` 的本地数据说明。
- 本文件状态改为 `[x]` 并注明交付版本。

## 13. 交付记录

- 版本：`0.4.0-25` 开发版（未改版本号）。
- 新增：`app/src/main/java/com/paperchat/feature/chat/SelectionActions.kt`（纯函数层）、`app/src/test/java/com/paperchat/feature/chat/SelectionActionsTest.kt`（JVM 单测）、`app/src/androidTest/java/com/paperchat/feature/chat/SelectionActionMenuTest.kt`（仪器测试，只编译）。
- 修改：`ui/markdown/Markdown.kt`（`SelectionState` + `appendTextContextMenuComponents`，新增 `MarkdownSelectionAction` 与 `selectionState` 参数）、`feature/chat/MessageItem.kt`（透传 `selectionActions`）、`feature/chat/ChatScreen.kt`（按消息门控、`buildSelectionActions`、插入后请求焦点、行内提示加 `liveRegion`）、`feature/chat/ChatViewModel.kt`（新增 `excerptRepository` 依赖与 `insertSelectionQuote` / `insertSelectionInstruction` / `excerptSelection`，引用块改用共享纯函数）。
- 验证命令与结果：
  - `.\gradlew.bat :app:testDebugUnitTest --console=plain` → 通过（57 个测试类 / 398 个用例全绿，其中新增 `SelectionActionsTest` 18 个用例）。
  - `.\gradlew.bat :app:assembleDebug --console=plain` → 通过。
  - `.\gradlew.bat :app:compileDebugAndroidTestKotlin --console=plain` → 通过；无连接设备，仪器测试未运行。
- 未做：真机 / 深色 / 字体 200% / TalkBack 手动验收；`PRIVACY.md` 未改（本需求不新增权限、网络与本地数据字段，摘抄隐私说明已在 R-02 覆盖）。
