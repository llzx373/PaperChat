# R-11 平板与横屏双栏 需求文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.0 |
| 日期 | 2026-11-19 |
| 状态 | `[x]` 已交付（开发版，0.4.0-25） |
| 路线图 | [R-11](../ROADMAP.md) |
| 阶段 | 中期 |
| 依赖 | 无 |
| 影响面 | `ChatScreen`、`ConversationsPage`、`PaperAdaptivePage`、`InkPageTransition` 调用点 |
| 实施位置 | `feature/chat/ChatPaneLayout.kt`（断点与尺寸，纯 JVM 可测）、`feature/chat/AdaptiveChatScaffold.kt`（双栏容器）、`feature/chat/ConversationPane.kt`（左栏）、`feature/chat/ConversationListContent.kt`（手机页与左栏共用的列表内容）、`ChatScreen.kt`、`ChatViewModel.kt`（`selectConversationInPane` / 删除后选中下一个）、`ui/motion/InkPageTransition.kt`（`PaneSwapDurationMillis`） |

## 1. 背景与问题

平板与横屏下，正文仍是一条窄列，左侧空间被浪费；阅读长回答时缺少上下文导航。手机竖屏的「一页纸」已经成立，大屏应当让纸更宽，而不是把手机界面居中放大。

## 2. 目标与非目标

### 2.1 目标

- 宽屏聊天页左侧常驻会话列表，右侧保持最多 760dp 的阅读列。
- 切换会话不跳页、不横滑；草稿、滚动位置与输入状态正确恢复。
- 非聊天页面仍保持单列居中；地图页保持全幅。
- 不新增导航层级、底部 Tab 或卡片流。

### 2.2 非目标

- 不做三栏（列表 + 大纲 + 正文）；长回答大纲仍由 R-03 在消息内提供。
- 不做平板专属设置页、双栏设置或拖拽分栏宽度。
- 不改变手机竖屏布局与交互。
- 不做多窗口 / 分屏的独立实例管理（按窗口宽度自适应即可）。
- 不引入 Material3 Adaptive 导航套件或新的导航库。

## 3. 用户场景

1. 平板横屏打开应用，左侧看到会话列表，右侧直接继续上次对话。
2. 在左侧搜索「论文」，点结果，右侧跳到命中消息，列表保留搜索词。
3. 一边读长回答，一边在左侧切到另一个会话查资料，再切回，草稿与滚动位置都在。
4. 折叠屏展开，布局从单栏变为双栏，不重启、不丢输入。

## 4. 功能需求

### FR-R11-01 断点与尺寸

- 使用 `BoxWithConstraints` 读取可用宽度（扣除系统栏与页面内边距），断点 **840dp**：
  - `< 840dp`：保持现有单栏布局，行为零变化。
  - `≥ 840dp`：聊天页进入双栏。
- 双栏尺寸：
  - 左栏固定 280dp，右侧 1px 淡墨分隔线。
  - 间距 24dp；右栏宽度 = 可用宽度 − 左栏 − 间距 − 内边距，夹在 **480dp..760dp**。
  - 整个双栏内容最大宽度 1,120dp，水平居中；840dp 时右栏约 500dp，仍可读。
  - 左右内边距沿用 `paperPageInset`，但不套 `PaperAdaptivePage` 的 760dp 限制（需要自定义容器）。
- 断点切换不重建 ViewModel；输入、草稿、滚动位置、当前会话保持不变。
- 横竖屏、分屏、折叠屏展开均按同一宽度规则处理；不读取物理折叠状态。

### FR-R11-02 左栏内容

- 顶部：标题「纸页」+ 新建对话图标 + 设置图标（与手机顶栏一致）。
- 搜索框：复用会话搜索（标题 / 预览 / 消息正文 / 澄清答案），防抖 250ms；空查询显示最近搜索与全部会话。
- 会话列表：复用现有排序（置顶 → 最近更新）、置顶标记、时间、预览、归档折叠区。
- 底部固定入口：`摘抄本 · N`（R-02 交付后显示；未交付不显示）。
- 选中态：当前会话使用 `washSubtle` 背景 + 左侧 2dp `accent` 竖线；不使用圆角卡片。
- 长按 / 更多菜单：重命名、置顶、归档、删除，沿用现有会话管理动作。
- 列表项触控 ≥ 48dp；搜索框不随列表滚动。

### FR-R11-03 右栏内容

- 右栏就是现有 `ChatPage`：顶栏标题、专家 / 模型选择、消息列表、输入区、来源、澄清卡片。
- 宽屏下隐藏左上角「纸页」菜单图标（列表常驻），其余顶栏动作保持：地图（有条件）、新对话、设置。
- 会话切换：
  - 点击左栏会话 → 右侧更新，不调用 `navigateTo`、不触发页面转场。
  - 右侧整体使用 `Modifier.inkDissolve` 局部过渡（≤ 180ms），不做横滑或缩放。
  - 若当前有未发送草稿，先按 R-04 保存，再加载目标草稿。
  - 流式生成中切换会话：沿用现有停止 / 保留逻辑（现有实现取消当前流并清理状态），在切换前给一次行内提示「已停止当前回答」。
- 新建对话：与手机顶栏「新对话」行为一致；新会话出现在左栏顶部并选中。
- 右栏消息滚动位置按会话保留；切回时恢复到上次位置（若现有实现未持久化滚动位置，本次只要求会话内保持，不跨进程）。

### FR-R11-04 其他页面

- 设置、供应商、专家、搜索服务、使用统计、资料架等页面：宽屏下仍为单列 760dp 居中，不显示左栏。
- 地图页、PDF 阅读页、来源阅读页：按各自文档规定，地图全幅，阅读页 760dp。
- 从聊天进入设置页：使用现有 `COVER_FROM_RIGHT`；返回后回到双栏聊天，左栏选中态保持。
- 断点切换时若 `PaperPage.Conversations` 打开（手机布局下的全页列表）：
  - 变宽后自动关闭该页回到聊天，使用 `EXIT_TO_LEFT`；避免与左栏重复。
  - 变窄后聊天页恢复菜单入口，不自动打开列表页。

### FR-R11-05 状态与恢复

- 左栏搜索词、滚动位置、归档展开状态使用 `rememberSaveable`，旋转后保留；进程回收后允许丢失（非草稿数据）。
- 当前会话、草稿、滚动位置按现有状态管理；断点切换不得触发 `selectConversation` 重载。
- 左栏列表使用独立 `LazyListState`，与右侧消息列表互不影响。
- 输入框焦点在断点切换时保持；键盘不因布局变化自动收起。

### FR-R11-06 并发与失败

- 会话切换与左栏搜索并发时，按会话 ID 丢弃过期加载结果（沿用现有 `currentConversationId` 校验）。
- 删除当前会话后：左栏选中下一会话；若无会话，右侧进入空状态并可新建。
- 加载会话失败：右栏显示行内错误与重试，左栏选中态回退到上一个有效会话。
- 左栏搜索无结果：显示「没有匹配的会话」，不自动清空搜索词。

## 5. 交互与视觉

- 左栏与右栏共用同一纸张背景；分隔线使用 `inkQuaternary` 1px，不使用卡片阴影。
- 左栏不是「抽屉」：没有遮罩、没有滑入滑出动画；宽度变化时直接重排。
- 选中态与现有会话列表一致，不新增颜色。
- 右栏切会话的 `inkDissolve` 只作用于内容层，顶栏标题与左栏选中态立即更新，避免「慢半拍」。
- 双栏下不显示「纸页」菜单按钮；返回键行为与手机一致（有子页面时返回子页面，否则退出应用）。
- 深色「夜纸」下分隔线、选中态对比度符合现有标准。

## 6. 数据、隐私与权限

- 不新增 Room 表、不修改备份格式。
- 不新增权限、无网络请求。
- 左栏搜索沿用本地 LIKE，不上传查询词。
- 草稿持久化遵循 R-04；本需求不额外保存布局状态到数据库。

## 7. 性能与无障碍

- 左栏搜索输入不应导致右栏消息列表重组；状态隔离，列表稳定 key。
- 1,000 个会话时左栏滚动 60fps；搜索防抖 250ms。
- 断点切换不重新加载消息、不重新解析 Markdown；只重排布局。
- TalkBack：左栏有「会话列表」标题语义；选中项朗读「已选中」；搜索、新建、设置可聚焦；焦点顺序为先左栏后右栏。
- 字体 200% 时左栏 280dp 可适当增宽（按内容最小宽度 320dp）或允许标题 2 行；不得截断到不可读。
- 折叠屏铰链区域不放置交互控件；无法判断时以宽度为准，内容不跨铰链。

## 8. 测试计划

| 类型 | 覆盖 |
| --- | --- |
| Compose 仪器测试 | 839dp 单栏 / 840dp 双栏、左栏选中态、搜索、新建、切换会话、断点切换保持输入 |
| 手动 | 平板横竖屏、折叠屏展开 / 折叠、分屏 50/50、字体 200%、深色、TalkBack |
| 回归 | 手机竖屏全流程、页面转场、草稿恢复、流式中切换会话、删除当前会话、地图全幅 |
| 性能 | 1,000 会话滚动、断点切换耗时、搜索输入时右栏重组次数 |

## 9. 验收标准

- [x] < 840dp 时布局与交互与当前版本完全一致。（`chatPaneFrame` 单栏分支与 `PaperAdaptivePage` 的 `paperPageInset` + 760dp 阅读列一致，`ChatPaneLayoutTest` 覆盖 320 / 411 / 600 / 760 / 800 / 839dp）
- [x] ≥ 840dp 聊天页显示左栏 + 760dp 右栏；左栏可搜索、切换、新建、管理会话。（840dp 时右栏为 535dp，≥ 1,200dp 夹到 760dp）
- [x] 切换会话不跳页、不横滑；右栏局部 `inkDissolve`；草稿与滚动位置正确。
- [x] 断点切换不丢输入、不重载会话、不自动收起键盘。（聊天页在容器中保持同一 `key` 分组，输入与草稿由 ViewModel 持有，`LazyListState` 由 `ChatScreen` 持有）
- [x] 其他页面保持单列；地图保持全幅。
- [x] 手机布局下的「纸页」页在变宽后自动关闭，不出现双列表。
- [x] 无 Room / 备份 / 权限变更。
- [ ] 平板、折叠屏、分屏与字体 200% 手动验收通过；手机零回归。（本机无连接设备：构建与编译通过，仪器测试已编写并编译，设备侧运行与真机手动验收待执行）

## 10. 风险与未决问题

| 风险 | 说明 | 处置 |
| --- | --- | --- |
| 会话列表代码复用 | 现有 `ConversationsPage` 把顶栏、搜索、列表耦合在一起 | 先抽 `ConversationListContent` 纯内容组件，手机页与左栏共用；不改搜索逻辑 |
| 断点切换重载 | 直接条件渲染两个不同 `ChatPage` 实例可能重建状态 | 使用同一状态与 key；仅切换外层容器，不改变 ViewModel 作用域 |
| 顶栏空间 | 宽屏仍有地图/新建/设置三个图标，右侧标题可能拥挤 | 宽屏隐藏菜单图标释放空间；标题单行省略 |
| 折叠屏铰链 | 不同厂商铰链 API 不一致 | 不依赖铰链 API；以宽度与内边距保证可读，真机验收 |
| 字体 200% | 280dp 左栏可能过窄 | 允许左栏随字体增宽到 320dp；标题 2 行 |

## 11. 文档同步

- 交付时更新 `FEATURES.md`（大屏布局）、`USER-GUIDE.md`（平板使用说明）、`PRD-and-Design.md`（视觉规范与页面结构）、`README.md`（如布局约定有变化）。
- 更新 `ROADMAP.md` 与本文档状态；无数据与隐私变更。

## 12. 实施记录（0.4.0-25 开发版）

### 12.1 结构

- `ChatPaneLayout.kt`：`ChatPaneTokens`（断点 840dp、左栏 280 / 320dp、分隔线 1dp、间距 24dp、右栏 480–760dp、整体 1,120dp、单列 760dp）与 `chatPaneFrame(availableWidth, fontScale)`、`isTwoPaneWidth()`。纯计算、无 Compose 运行期依赖，`ChatPaneLayoutTest` 在 JVM 覆盖。
- `AdaptiveChatScaffold.kt`：`BoxWithConstraints` 读可用宽度 → `chatPaneFrame` → 单栏时与 `PaperAdaptivePage` 同构（`paperPageInset` + 760dp），双栏时 `Row { 左栏 | 1dp 分隔线 | 24dp 间距 | 右栏 }`，`Arrangement.Center` 且外内边距按 1,120dp 居中；两栏各自提供 `LocalPaperPageWidth`，顶栏在自己的栏内铺满。
- `ConversationListContent.kt`：从 `ConversationsPage` 抽出的纯内容组件（搜索框、最近搜索、列表、归档折叠区、会话管理对话框与导出），新增 `ConversationListStyle.Page / Pane`；手机页保持圆角卡片行与 22dp 内边距，左栏用通栏行、14dp 内边距、选中 `washSubtle` + 2dp `accent` 竖线与 `selected` 语义。
- `ConversationPane.kt`：左栏骨架 —— `PaperTopBar`（「纸页」标题 heading + 新建 + 设置）、共用列表内容、底部固定「摘抄本 · N」、`navigationBarsPadding`、整栏 `contentDescription = "会话列表"`。
- `ChatScreen.kt`：根容器改为 `BoxWithConstraints`，聊天页分支走 `AdaptiveChatScaffold`，其余页面仍走 `PaperAdaptivePage`，地图仍全幅；`BackHandler` 移入容器内以读取断点（摘抄本返回在宽屏直接回聊天）。
- `ChatPage`：新增 `showConversationMenu`（宽屏隐藏「纸页」图标）与 `animatePaneSwap`（内容层 `inkDissolve`，`InkTransitionDefaults.PaneSwapDurationMillis = 180ms`）两个参数；顶栏标题不在消散层内，因此立即更新。
- `ChatViewModel`：新增 `selectConversationInPane`（目标不存在时保留原选中并给行内错误、流式中切换先 `stop()` 再提示「已停止当前回答」）、`retryPaneSelection`、`clearPaneError` / `clearPaneNotice`；`deleteConversation` 增加可选 `nextConversationId`，先删再选，避免把已删会话的草稿写回库。`ChatUiState` 增加 `paneNotice` / `paneError` / `paneErrorConversationId` 三个纯界面字段。

### 12.2 与文档的差异

- 分隔线颜色：主题没有 `inkQuaternary`，使用现有 `PaperColors.rule`（1dp，其他淡墨分隔线同一 token），不新增颜色。
- 「1px」按 1dp 实现（与项目其余分隔线一致）。
- 左栏搜索词沿用 ViewModel 的 `conversationQuery`（旋转与页面切换天然保留），没有另建 `rememberSaveable` 字符串；滚动位置用 `rememberLazyListState`（内部即 `rememberSaveable`），归档展开用 `rememberSaveable`。
- 「加载失败回退上一个有效会话」按同步校验实现：目标会话已不在列表时不算切换成功，选中态不变并给出行内错误与「重试」；没有引入新的异步加载重试通道。
- 右栏滚动位置仍按现有实现（会话内保持，切换会话回到最新），不跨进程保存。

### 12.3 验证

- `.\gradlew.bat :app:testDebugUnitTest --console=plain`：通过（含 `ChatPaneLayoutTest` 7 项）。
- `.\gradlew.bat :app:assembleDebug --console=plain`：通过。
- `.\gradlew.bat :app:compileDebugAndroidTestKotlin --console=plain`：通过（含 `AdaptiveTwoPaneTest` 7 项：839dp 单栏 / 840dp 双栏、左栏选中态、搜索与空状态、新建、切换会话、断点切换保持输入与聊天页状态）。
- 本机无连接设备：仪器测试与平板 / 折叠屏 / 分屏 / 字体 200% / 深色 / TalkBack 手动验收未执行。
