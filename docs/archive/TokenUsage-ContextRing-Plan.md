# Token 用量与上下文圆环 · 设计文档

> 状态：待评审  
> 目标版本：下一个小版本（数据库 13 → 14）  
> 涉及模块：`data/usage`、`data/context`、`feature/chat`、`ui/component`

---

## 1. 目标

1. 每条助手回答的末尾显示本次回答消耗的 Token 总量与生成速度（Token/秒）。
2. 在输入栏搜索按钮右侧增加一个圆形进度按钮，圆心显示当前上下文占用百分比（360° = 100%）。
3. 点击圆环打开「上下文与用量」弹窗，查看：
   - 当前上下文的估算占用、预算与模型窗口；
   - 当前会话累计消耗（输入 / 输出 / 总计 / 按用途拆分）；
   - 手动「压缩上下文」入口与压缩状态。
4. 移除消息流顶部的「压缩上下文」条，压缩入口完全迁入圆环弹窗。

### 非目标

- 不做跨会话、跨设备的实时同步；沿用现有本地 `usage_records`。
- 不回填旧消息的 Token 用量（与 `FR-USAGE-01` 的「不对旧消息估算回填」保持一致）。
- 不引入第三方分词器；上下文占用继续使用现有 `TokenEstimator` 估算。
- 不改动全局「使用统计」页的统计口径与热力图。

---

## 2. 现状与缺口

### 2.1 已经具备

| 能力 | 位置 | 说明 |
| --- | --- | --- |
| 请求级用量记账 | `data/usage/UsageRecorder.kt`、`UsageDao.kt`、`UsageRecordEntity.kt` | 每次真实模型请求写一行，含 `conversationId`、`messageId`、`inputTokens`、`outputTokens`、`totalTokens`、`createdAt`、`completedAt`、`requestKind`、`status` |
| 用量展示 | `feature/usage/UsageStatsPage.kt` | 已有 `formatTokens` 的「万 / 亿」格式化 |
| 上下文估算 | `data/context/TokenEstimator.kt`、`ContextBudget.kt`、`ContextComposer.kt` | 中英文加权估算、预算裁剪、压缩候选 |
| 实际请求上下文 | `ChatViewModel.buildApiMessages(...)` | 决定最终发送的 system / 摘要 / 历史消息 |
| 压缩 | `ChatViewModel.startCompactJob()`、`ContextCapsuleView.kt` | 手动 / 自动压缩、胶囊展示 |
| 搜索按钮 | `PaperComposer.kt:184-219` → `ChatHeader.kt` 的 `SearchAction` | 位于输入区 `secondaryActions` 行 |

### 2.2 缺口

1. `MessageEntity` 不含用量字段；用量只存在 `usage_records`，且没有按 `messageId` 聚合的查询。
2. `usage_records` 没有首 Token 时间，无法区分「请求总耗时」与「生成阶段耗时」。
3. `ChatViewModel` 没有把上下文占用估算暴露到 `ChatUiState`。
4. 压缩入口在消息流顶部（`ChatScreen.kt:856-867` 的 `ContextCompactBar`），需要迁移。
5. `formatTokens` 是 `UsageStatsPage.kt` 的私有函数，圆环与弹窗需要复用。

---

## 3. 交互设计

### 3.1 每条回答末尾的用量行

位置：`MessageItem.kt` 的 `AssistantMessage` 内，在 `AssistantFooter`（复制 / 引用 / 重写）下方、AI 免责声明上方，新增一行：

```
复制    引用    重写
1,284 Token · 23.5 Token/秒
内容由 AI 生成，请自行核实
```

规则：

- 仅在 `!isStreaming` 且该消息存在用量记录时显示；流式过程中不显示。
- 显示总 Token（输入 + 输出）与聚合生成速度；输入 / 输出的拆分放在 `contentDescription` 与弹窗里。
- 若该回答的所有请求都没有回报用量：显示 `用量未回报`，不显示速度。
- 若只有部分工具轮次未回报：显示已回报的合计，不加冗余提示（弹窗里统一显示未回报次数）。
- 旧消息（功能上线前、没有任何 `usage_records`）不显示该行，不做估算回填。
- 样式：`labelMedium.copy(fontSize = 10.5.sp)`，`colors.inkTertiary`，`padding(top = 4.dp)`。
- 多轮工具调用与「继续生成」都归属同一条助手消息：Token 求和，速度按所有已回报轮次的输出 Token / 生成时长加权。

示例文案：

| 场景 | 文案 |
| --- | --- |
| 正常 | `1,284 Token · 23.5 Token/秒` |
| 无速度（无时间戳 / 非流式且耗时无效） | `1,284 Token` |
| 未回报 | `用量未回报` |
| 旧消息 | 不渲染 |

### 3.2 上下文圆环按钮

位置：`PaperComposer.kt` 的 `secondaryActions` 行，`SearchAction` 右侧（`Spacer(Modifier.width(2.dp))` 后）。搜索按钮被专家规则或模型能力隐藏时，圆环仍然显示。

- 尺寸：36dp 圆形，与 `SearchAction` / `PaperIcon(glass = true)` 一致；外层使用 `minimumInteractiveComponentSize()` 保证 48dp 触控区。
- **圆环的边就是进度条**，不做填充扇区、不做独立线性进度条：
  - 轨道弧：完整 360°，`colors.rule.copy(alpha = 0.6f)`，线宽 2.5dp。
  - 进度弧：与轨道同一条边、同一线宽，从顶部（-90°）起顺时针绘制，`sweepAngle = 360 * fraction`，`StrokeCap.Round`。
  - 圆心：百分比文字，进度弧不覆盖文字区域。
- 视觉结构：

```
        ╭──────────╮
      ╱   ○ ───▶   ╲     ○ = -90° 起点
     │      37%      │    进度沿边缘顺时针推进
      ╲              ╱
        ╰──────────╯
```

- 百分比为 0 时只显示完整轨道与 `0%`；为 100% 时进度弧闭合为完整圆。
- 进度弧线宽固定，不随百分比变粗，避免视觉跳动。
- 进度色阈值：
  - `< 60%` → `colors.accent`
  - `60% – 85%` → `colors.gold`
  - `> 85%` → `colors.danger`
- 圆心文字：整数百分比（`0%` – `100%`），`labelMedium.copy(fontSize = 9.5.sp)`，使用 `colors.ink` 保证小字号对比度；进度色只作用于圆弧，不用颜色编码文字。
- 动效：`animateFloatAsState`，`tween(420, easing = PaperEase)`；`LocalMotionScale == 0f` 时直接跳变。
- 按压：沿用输入区按钮的 `alpha` 反馈（`0.45f`），不使用 ripple。
- 无障碍：
  - `role = Role.Button`
  - `contentDescription = "上下文预算已用 37%，点击查看用量详情"`
  - 压缩中追加状态：`"正在整理上下文，上下文预算已用 37%"`（P1 视觉上的旋转弧可选）。
- 空会话显示 `0%`，点击仍可打开弹窗（展示模型窗口与 0 用量）。
- `testTag("context-usage-ring")`。

### 3.3 「上下文与用量」弹窗

沿用项目唯一的模态范式：`AlertDialog` + `colors.paperElevated` + `PaperTextButton`，无底部弹层。

结构：

```
上下文与用量

[ 37% 圆环 ]  已用 48,120 / 128,000 Token
               自动裁剪阈值 102,400（80%）
               输出预留 8,192 · 工具预留 800
               系统 6,400 · 历史 41,720 · 摘要 0
               消息 12 条 · 已省略 0 条 · 摘要覆盖 0 条

本会话用量
请求 18 次 · 输入 120,300 · 输出 42,800 · 合计 163,100
对话 150,200 · 压缩 8,900 · 澄清 4,000
（有未回报时）3 次请求未回报用量

────────────────────────

压缩上下文
已压缩 8 条较早消息，原文仍保留
（压缩中）正在整理上下文…
（通知）已压缩 8 条消息            知道了

[关闭]
```

规则：

- 标题：`上下文与用量`；确认按钮：`关闭`（`colors.inkTertiary`）。
- 内容列使用 `verticalScroll(rememberScrollState())`，适配 1.3 倍字号。
- 大圆环 52dp，线与圆心文字规则同 3.2，百分比保留整数。
- `上下文` 分区：
  - `已用 / 预算 Token`：`ContextUsage.usedTokens / ContextUsage.limitTokens`。
  - 模型窗口：`ContextUsage.contextWindow`；当应用上限 128k 生效时明确写出「模型窗口 200,000，应用上限 128,000」。
  - 关闭「自动裁剪上下文」时显示：`自动裁剪已关闭，按模型窗口计算`。
  - 压缩开启时显示「达到阈值后自动压缩 / 裁剪」一句。
- `本会话用量` 分区：
  - 总计来自 `ConversationUsage.total`（`UsageSummary`）。
  - 按用途（`CHAT` / `CONTINUE` / `COMPACT` / `CLARIFY`）只在非零时展示，`CONTINUE` 合并进「对话」。
  - 未回报次数 > 0 时，用 `colors.accentWarm` 提示。
- `压缩上下文` 分区：
  - 文案与行为沿用现有 `ContextCompactBar`：`压缩上下文` / `正在整理上下文…`。
  - `enabled = messages.size >= 2 && !isCompacting && !isStreaming && clarifyPhase == IDLE`。
  - `messages.size < 2` 时显示 `消息不足，暂无可压缩的上下文`。
  - `compactedMessages > 0` 时显示 `已压缩 N 条较早消息，原文仍保留`。
  - `compactNotice` 非空时显示通知与「知道了」，调用 `clearCompactNotice()`。
  - 自动压缩发生在发送过程中，弹窗关闭时通知会保留在 `ChatUiState.compactNotice`，下次打开可见；同时消息流内的 `ContextCapsuleView` 胶囊卡仍会出现在锚点消息后。
- 弹窗只在 `ChatPage` 内打开，使用 `rememberSaveable { mutableStateOf(false) }`。

### 3.4 移除旧压缩条

- 删除 `ContextCapsuleView.kt` 中的 `ContextCompactBar`。
- 删除 `ChatScreen.kt` 中 `hasCompactControls` 的 `item(key = "context-compact")`。
- 同步修正 `headerCount` / `latestIndex` / `composerIndex` 的滚动下标计算，避免「回到最新」和聚焦滚动偏移一项。
- `ContextCapsuleView`（摘要卡）仍保留在锚点消息后，不受影响。

---

## 4. 指标口径

### 4.1 Token

| 指标 | 口径 |
| --- | --- |
| 单条回答输入 Token | 该 `messageId` 下所有 `CHAT` / `CONTINUE` 记录的 `inputTokens` 之和 |
| 单条回答输出 Token | 同上，`outputTokens` 之和 |
| 单条回答总 Token | 优先 `totalTokens`，缺失时 `input + output`，再缺失按 0 计入「未回报」 |
| 会话累计 | 该 `conversationId` 下全部 `usage_records`（含 `COMPACT`、`CLARIFY`） |
| 未回报 | 三个 Token 字段都为 NULL 的记录，不按 0 混入正常统计 |

多轮工具调用每轮都是一次真实请求，因此输入 Token 会重复计算历史；这是账单口径，不是上下文占用口径，弹窗中明确标注「请求累计」。

### 4.2 生成速度

新增 `usage_records.firstTokenAt`：

- 在流式收集到第一个 `Delta` 或 `Reasoning` 事件时记录 `System.currentTimeMillis()`。
- 每轮工具调用独立记录，完成时随 `UsageRecorder.complete(...)` 一起写入。
- 非流式请求或没有增量事件时为 NULL。

计算：

```
单轮生成时长 = completedAt - (firstTokenAt ?: createdAt)
单条回答速度 = Σ outputTokens / (Σ 已回报轮次的生成时长 / 1000)
```

- 只累计 `outputTokens IS NOT NULL` 的轮次，避免未回报轮次拉长分母。
- 生成时长 `< 100ms`、输出为 0 或为 NULL 时不显示速度。
- 速度是「首 Token 到结束」的解码速度；没有 `firstTokenAt` 的旧数据退化为端到端速度。
- 展示保留 1 位小数，例如 `23.5 Token/秒`。
- 推理模型的推理 Token 包含在服务商 `outputTokens` 中，速度按同一分母展示，不单独拆分。

### 4.3 上下文占用

```
usedTokens = systemTokens
           + capsuleTokens
           + Σ(保留消息正文/澄清块估算 + 每消息开销 + 附件 token)
           + continuationNudge
           + toolReserveTokens

limitTokens = contextBudgetEnabled
    ? min(contextWindow × 80%, 128k)   // 与 ContextBudget.budgetFor 完全一致
    : contextWindow

fraction = usedTokens / limitTokens
```

要点：

- **分母采用应用的有效预算，而不是模型原始窗口**。这样圆环到达 100% 时，正好对应「即将自动压缩 / 裁剪」；用户看到的「用满」是可行动的。弹窗同时展示模型窗口与应用上限，避免误解。
- 「自动裁剪上下文」关闭时，分母切回模型窗口，圆环可以真正填满，提示风险。
- `contextWindow <= 0` 时按现有 `ContextBudget.budgetFor` 回退 128k。
- `maxOutputTokens` 是输出预留，不进入 `usedTokens`，但在弹窗中单列，解释为什么预算小于窗口。
- 工具预留沿用 `TOOL_PROMPT_RESERVE_TOKENS = 800`，仅在当前搜索模式开启且模型支持工具时计入。
- 百分比上限显示 100%；超过时弹窗用 `colors.danger` 显示「已超出预算」。

数据来源：

- 估算使用完整历史（`repository.getMessages(conversationId)`），而不是 `LazyColumn` 当前加载的 30 条窗口，避免长会话低估。
- 在 `Dispatchers.Default` / IO 上计算；消息、摘要、模型、搜索模式变化时防抖 120ms 重算，取消上一次任务。
- 发送时 `buildApiMessages(...)` 已经算出同一结果，直接写回 `ChatUiState.contextUsage`，避免重复计算。

---

## 5. 技术方案

### 5.1 数据模型与迁移

`UsageRecordEntity` 增加一个可空字段：

```kotlin
data class UsageRecordEntity(
    // ...existing fields
    val firstTokenAt: Long? = null,
)
```

- `PaperChatDatabase.version`：13 → 14。
- `DatabaseMigrations.MIGRATION_13_14`：

```kotlin
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE usage_records ADD COLUMN firstTokenAt INTEGER")
    }
}
```

- 加入 `ALL` 数组；更新 `DatabaseMigrationTest`。
- `@Serializable` + 默认值保证旧备份 JSON 可恢复；`firstTokenAt` 会自动进入新备份。
- 同步更新 `docs/PRD-and-Design.md` 的 `usage_records` 定义与迁移清单。

### 5.2 DAO 与 Repository

新增两个聚合查询，避免把全部记录读进内存。

`UsageDao`：

```kotlin
@Query("""
    SELECT messageId AS messageId,
        SUM(COALESCE(inputTokens, 0)) AS inputTokens,
        SUM(COALESCE(outputTokens, 0)) AS outputTokens,
        SUM(COALESCE(totalTokens,
            COALESCE(inputTokens, 0) + COALESCE(outputTokens, 0))) AS totalTokens,
        COUNT(*) AS requestCount,
        SUM(CASE WHEN inputTokens IS NULL AND outputTokens IS NULL AND totalTokens IS NULL
            THEN 1 ELSE 0 END) AS unreportedCount,
        SUM(CASE WHEN outputTokens IS NOT NULL AND completedAt IS NOT NULL
            THEN CASE WHEN completedAt > COALESCE(firstTokenAt, createdAt)
                THEN completedAt - COALESCE(firstTokenAt, createdAt) ELSE 0 END
            ELSE 0 END) AS reportedDurationMs
    FROM usage_records
    WHERE conversationId = :conversationId
        AND messageId IS NOT NULL
        AND requestKind IN ('CHAT', 'CONTINUE')
    GROUP BY messageId
""")
fun observeMessageUsage(conversationId: String): Flow<List<MessageUsageRow>>

@Query("""
    SELECT requestKind AS requestKind,
        COUNT(*) AS requestCount,
        SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END) AS completedCount,
        SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END) AS failedCount,
        SUM(CASE WHEN status IN ('STOPPED', 'INTERRUPTED') THEN 1 ELSE 0 END) AS stoppedCount,
        SUM(COALESCE(inputTokens, 0)) AS inputTokens,
        SUM(COALESCE(outputTokens, 0)) AS outputTokens,
        SUM(COALESCE(totalTokens,
            COALESCE(inputTokens, 0) + COALESCE(outputTokens, 0))) AS totalTokens,
        SUM(CASE WHEN inputTokens IS NULL AND outputTokens IS NULL AND totalTokens IS NULL
            THEN 1 ELSE 0 END) AS unreportedCount
    FROM usage_records
    WHERE conversationId = :conversationId
    GROUP BY requestKind
""")
fun observeKindUsage(conversationId: String): Flow<List<UsageKindRow>>
```

`UsageRepository` 新增：

```kotlin
data class ConversationUsageSnapshot(
    val messages: Map<String, MessageUsage>,
    val usage: ConversationUsage,
)

fun observeConversationUsage(conversationId: String): Flow<ConversationUsageSnapshot> =
    combine(
        dao.observeMessageUsage(conversationId),
        dao.observeKindUsage(conversationId),
    ) { messages, kinds ->
        ConversationUsageSnapshot(
            messages = messages.associate { it.messageId to it.toMessageUsage() },
            usage = ConversationUsage.from(kinds),
        )
    }
```

新增领域模型（建议放在 `data/usage/ConversationUsage.kt`）：

```kotlin
data class MessageUsage(
    val inputTokens: Long,
    val outputTokens: Long,
    val totalTokens: Long,
    val requestCount: Int,
    val unreportedCount: Int,
    val tokensPerSecond: Double?,
) {
    val fullyUnreported: Boolean get() = unreportedCount == requestCount
    val hasSpeed: Boolean get() = tokensPerSecond != null && tokensPerSecond > 0
}

data class ConversationUsage(
    val total: UsageSummary = UsageSummary(),
    val byKind: Map<String, UsageSummary> = emptyMap(),
) {
    companion object {
        fun from(rows: List<UsageKindRow>): ConversationUsage { /* sum + group */ }
    }
}
```

速度换算放在 `MessageUsageRow.toMessageUsage()`：

```kotlin
val speed = if (outputTokens > 0 && reportedDurationMs >= 100) {
    outputTokens * 1000.0 / reportedDurationMs
} else {
    null
}
```

`UsageRecorder`：

```kotlin
suspend fun complete(
    session: UsageSession?,
    usage: TokenUsage?,
    finishReason: String?,
    firstTokenAt: Long? = null,
)
```

`UsageDao.complete(...)` 同步增加 `firstTokenAt` 字段更新。其余调用点（压缩、澄清、连接测试）保持默认 `null`。

`ChatViewModel.startStream(...)`：

- 每轮循环内声明 `var roundFirstTokenAt: Long? = null`。
- 在 `ChatStreamEvent.Delta` 与 `ChatStreamEvent.Reasoning` 分支首次到达时赋值。
- 调用 `usageRecorder?.complete(runningUsage, completion?.usage, completion?.finishReason, roundFirstTokenAt)`。

### 5.3 上下文估算器

新增 `data/context/ContextUsage.kt`，把现在散落在 `buildApiMessages` 里的预算与成本计算收敛到一处。

```kotlin
data class ContextUsage(
    val usedTokens: Int = 0,
    val limitTokens: Int = 0,
    val contextWindow: Int = 0,
    val outputReserve: Int = 0,
    val systemTokens: Int = 0,
    val historyTokens: Int = 0,
    val capsuleTokens: Int = 0,
    val toolReserveTokens: Int = 0,
    val budgetEnabled: Boolean = true,
) {
    val fraction: Float
        get() = if (limitTokens <= 0) 0f
        else (usedTokens.toFloat() / limitTokens).coerceIn(0f, 1f)
    val percent: Int get() = (fraction * 100f).roundToInt()
    val overBudget: Boolean get() = limitTokens > 0 && usedTokens > limitTokens
}

data class ContextEstimate(
    val plan: ContextPlan,
    val usage: ContextUsage,
    val systemPrompt: String,
)

object ContextUsageEstimator {
    fun estimate(
        history: List<MessageEntity>,
        capsules: List<ContextCapsuleEntity>,
        attachments: Map<String, List<AttachmentEntity>>,
        clarificationBlocks: Map<String, String>,
        systemPrompt: String,
        contextWindow: Int,
        maxOutputTokens: Int,
        budgetEnabled: Boolean,
        budgetScale: Float = 1f,
        searchActive: Boolean,
        minKeep: Int,
        recentToKeep: Int,
        forceCompact: Boolean = false,
        continuation: Boolean = false,
    ): ContextEstimate
}
```

实现细节：

- 复用 `ContextComposer.plan(...)`；`estimate` lambda 与现有的完全一致：
  `TokenEstimator.estimate(content + clarificationBlock) + MESSAGE_OVERHEAD_TOKENS + AttachmentBudget.tokens(...)`。
- `ContextBudget` 新增 `inputBudget(contextWindow, systemTokens, maxOutputTokens, toolReserve, scale)`，`buildApiMessages` 与估算器共用。
- 摘要包装文案提取为常量 / helper，`buildApiMessages` 与估算器必须使用同一段文本：

```kotlin
const val CAPSULE_PREFIX = "以下是此前对话的压缩摘要，仅作为背景；最近原文会在其后逐字保留："
```

- `usedTokens` 不包含 `outputReserve`，但在 `ContextUsage` 中保留该字段供弹窗展示。
- `limitTokens` 取 `ContextBudget.budgetFor(contextWindow)` 或 `contextWindow`（关闭自动裁剪时）。
- `historyTokens` 包含附件 token，保持与 `estimate` lambda 同口径。

`ChatViewModel.buildApiMessages(...)` 改为：

1. 构建 `system` 与 `searchActive`。
2. 调用 `ContextUsageEstimator.estimate(...)` 得到 `plan` 与 `usage`。
3. 用 `plan` 组装 `ChatApiMessage` 列表。
4. `BuiltContext` 增加 `usage: ContextUsage` 字段。

这样发送时的真实上下文与圆环的估算永远同源。

### 5.4 ViewModel 与状态

`ChatUiState` 新增：

```kotlin
val contextUsage: ContextUsage = ContextUsage(),
val conversationUsage: ConversationUsage = ConversationUsage(),
val messageUsage: Map<String, MessageUsage> = emptyMap(),
```

`ChatViewModel`：

- 构造函数新增 `usageRepository: UsageRepository? = null`；`factory` 传入 `container.usageRepository`。
- 新增 `usageJob`、`contextUsageJob`，在切换会话 / 清空会话时取消。
- `selectConversation(...)` 的观察块中新增：

```kotlin
usageJob?.cancel()
usageJob = viewModelScope.launch {
    usageRepository?.observeConversationUsage(conversationId)?.collect { snapshot ->
        if (currentConversationId != conversationId) return@collect
        _state.update {
            it.copy(
                messageUsage = snapshot.messages,
                conversationUsage = snapshot.usage,
            )
        }
    }
}
```

- 切换会话时先重置三项状态，避免短暂显示上一个会话的数字：

```kotlin
_state.update {
    it.copy(
        contextUsage = ContextUsage(),
        conversationUsage = ConversationUsage(),
        messageUsage = emptyMap(),
    )
}
```

- 新增 `refreshContextUsage(debounceMs: Long = 120)`：
  - 取消上一个 `contextUsageJob`；
  - 读取完整历史、摘要、附件、澄清块；
  - 在 `Dispatchers.Default` 上调用 `ContextUsageEstimator.estimate(...)`；
  - 校验 `currentConversationId` 未变化后写回状态。
- 触发点：
  - 消息窗口 flow 更新后；
  - `capsulesJob` 更新后；
  - `resolveActiveForCurrentConversation()` 后；
  - 切换搜索模式、专家、自动裁剪设置、压缩保留条数后；
  - `performSend` 与 `startCompactJob` 内 `buildApiMessages(...)` 返回后直接用 `built.usage` 覆盖一次，保证发送瞬间准确。
- `startStream` 的重试分支同样使用 `retry.usage` 更新 `omittedMessages` 与 `contextUsage`。

### 5.5 UI 改动

#### 新增 `feature/chat/ContextUsageView.kt`

- `ContextUsageRing(usage, compacting, onClick, modifier)`：
  - `Canvas` 在圆环边上绘制进度：先画完整轨道弧，再画同线宽的进度弧；
  - 进度弧从 -90° 起顺时针，`sweepAngle = 360 * fraction`，端点 `StrokeCap.Round`；
  - 中心 `Text` 叠在 `Canvas` 上层，不绘制填充圆或扇区；
  - 外层 48dp 触控区；
  - `animateFloatAsState` 驱动 `fraction`，只重绘 Canvas。
- `ContextUsageDialog(usage, conversationUsage, messageCount, compactedMessages, compacting, compactEnabled, notice, onCompact, onClearNotice, onDismiss)`：
  - `AlertDialog` + `paperElevated`；
  - 大圆环 + 上下文数字；
  - 会话用量；
  - 压缩入口与通知；
  - 关闭按钮。

#### `feature/chat/PaperComposer.kt`

- 新增参数：

```kotlin
contextUsage: ContextUsage,
isCompacting: Boolean,
onOpenContextUsage: () -> Unit,
```

- 在 `secondaryActions` 中，`SearchAction` 之后增加：

```kotlin
Spacer(Modifier.width(2.dp))
ContextUsageRing(
    usage = contextUsage,
    compacting = isCompacting,
    onClick = onOpenContextUsage,
    modifier = Modifier.graphicsLayer { alpha = buttonOpacity.coerceIn(0f, 1f) },
)
```

- 圆环放在 `if (!editing)` 块内，与搜索按钮一致；编辑消息时隐藏。

#### `feature/chat/MessageItem.kt`

- `MessageItem(...)` 新增 `usage: MessageUsage? = null`，转发给 `AssistantMessage`。
- `AssistantMessage` 在 `AssistantFooter(...)` 之后渲染：

```kotlin
usage?.let { AssistantUsageLine(it) }
```

- 新增 `AssistantUsageLine(usage)`：
  - `fullyUnreported` → `"用量未回报"`；
  - 否则 `formatExact(usage.totalTokens) + " Token"`，有速度时追加 `" · %.1f Token/秒"`；
  - `semantics { contentDescription = "输入 X Token，输出 Y Token，总计 Z Token，生成速度 V Token 每秒" }`。
- 样式：`labelMedium.copy(fontSize = 10.5.sp)`、`colors.inkTertiary`、`padding(top = 4.dp)`。
- 流式时 `AssistantMessage` 不会走到 `!isStreaming` 分支，因此无需额外判断。

#### `feature/chat/ChatScreen.kt`

- 新增 `var contextUsageOpen by rememberSaveable { mutableStateOf(false) }`。
- `PaperComposer(...)` 传入 `state.contextUsage`、`state.isCompacting`、`onOpenContextUsage = { contextUsageOpen = true }`。
- `MessageItem(...)` 传入 `usage = state.messageUsage[message.id]`。
- `ChatPage` 根层新增：

```kotlin
if (contextUsageOpen) {
    ContextUsageDialog(
        usage = state.contextUsage,
        conversationUsage = state.conversationUsage,
        messageCount = messages.size,
        compactedMessages = state.compactedMessages,
        compacting = state.isCompacting,
        compactEnabled = messages.size >= 2 &&
            !state.isCompacting && !state.isStreaming && !clarifyBusy,
        notice = state.compactNotice,
        onCompact = viewModel::compactNow,
        onClearNotice = viewModel::clearCompactNotice,
        onDismiss = { contextUsageOpen = false },
    )
}
```

- 删除 `hasCompactControls` 与 `context-compact` item，修正 `headerCount`。
- 移除不再使用的 `ContextCompactBar` import。

#### `feature/chat/ContextCapsuleView.kt`

- 删除 `ContextCompactBar` 及其专属 import；保留 `ContextCapsuleView`。

#### 格式化工具

- 新增 `ui/component/TokenFormat.kt`：

```kotlin
object TokenFormat {
    fun exact(value: Long): String          // 1,284
    fun compact(value: Long): String        // 1.2 万 / 1.3 亿
    fun speed(value: Double?): String?      // 23.5 Token/秒
}
```

- `UsageStatsPage.kt` 的私有 `formatNumber` / `formatTokens` 改为调用 `TokenFormat`，避免两套格式化逻辑。

---

## 6. 边界与异常

| 场景 | 行为 |
| --- | --- |
| 旧消息无用量记录 | 不显示用量行；不做估算回填 |
| 服务商未返回 usage | 显示「用量未回报」，速度为 null |
| 停止 / 失败的回答 | 保留已落库的用量；Provider 未回报时显示「用量未回报」 |
| 多轮工具调用 | 同一 `messageId` 聚合；输入 Token 是各轮之和（账单口径） |
| 继续生成 | `CONTINUE` 与 `CHAT` 合并到同一回答 |
| 切换模型 | 圆环按新模型窗口 / 预算重算；历史消息用量保留原模型记录 |
| 自动裁剪关闭 | 分母切为模型窗口；超过 100% 时显示「已超出预算」 |
| 摘要删除 | 下一次估算自动回退到普通裁剪，圆环上升 |
| 清除使用统计 | 用量行与会话累计归零；圆环不受影响（基于上下文估算） |
| 备份恢复 | `firstTokenAt` 随 `usage_records` 恢复；旧备份字段为 null |
| 空会话 | 圆环 0%，弹窗显示模型窗口与 0 用量 |
| 压缩期间 | 压缩按钮禁用；弹窗状态文案为「正在整理上下文…」 |
| 编辑消息 | 圆环隐藏（与附件 / 搜索按钮一致）；编辑发送后重新计算 |
| 字号放大 | 弹窗可滚动；用量行不换行截断数字，必要时省略速度（宽度不足时不显示速度） |

---

## 7. 性能与无障碍

- 上下文估算只依赖消息 / 摘要 / 模型变化，不随流式增量触发；120ms 防抖 + 取消旧任务。
- 估算在后台线程执行，UI 只接收结果；不在 Compose 重组中做字符遍历。
- 圆环动画只改变单个 `Float`，使用 `graphicsLayer` / `Canvas`，不触发布局。
- 弹窗内容只在打开时组合，关闭即销毁。
- 所有触控区 ≥ 48dp；圆环百分比有文字与 `contentDescription`，不只靠颜色。
- 文案全部为现有项目风格的内联简体中文字符串，不引入 `strings.xml`。

---

## 8. 测试计划

### 单元测试

- `ContextUsageEstimatorTest`
  - 无消息时 `used = system`；
  - 预算裁剪后 `used <= limit`；
  - 摘要锚点、附件 token、澄清块参与计算；
  - 关闭自动裁剪时分母为模型窗口；
  - `contextWindow = 0` 回退 128k；
  - 128k 上限对超大窗口生效；
  - 百分比上限 100% 与 `overBudget`。
- `MessageUsageAggregationTest`
  - 单轮速度换算；
  - 多轮求和与时长加权；
  - `firstTokenAt` 为空时回退 `createdAt`；
  - 0 输出 / 时长 < 100ms 不显示速度；
  - 全部未回报、部分未回报。
- `TokenFormatTest`

### 仪器测试

- `DatabaseMigrationTest`：13 → 14 后 `firstTokenAt` 可空、旧数据可读。
- `UsageDaoTest`：按 `messageId` / `requestKind` 聚合结果正确。
- Compose：
  - 圆环显示百分比、语义文案、点击回调；
  - 弹窗展示上下文、会话用量、压缩按钮回调；
  - 旧消息不显示用量行；
  - `ContextCompactBar` 不再出现在消息流顶部。

### 手工回归

- 长会话触发自动裁剪与自动压缩，观察圆环变化与胶囊卡。
- 流式中停止、失败、继续生成。
- 关闭 / 开启「自动裁剪上下文」。
- 切换模型（不同 `contextWindow`）。
- 深色模式、四档字号、系统字体 200%。
- 备份 → 清除统计 → 恢复，用量行与会话累计恢复正确。

---

## 9. 变更清单

| 文件 | 改动 |
| --- | --- |
| `app/src/main/java/com/paperchat/data/usage/UsageRecordEntity.kt` | 增加 `firstTokenAt` |
| `app/src/main/java/com/paperchat/data/usage/ConversationUsage.kt` | 新增 `MessageUsage` / `ConversationUsage` / DAO 投影模型与聚合 |
| `app/src/main/java/com/paperchat/data/usage/UsageDao.kt` | `complete` 增加 `firstTokenAt`；新增两个聚合 Flow 查询 |
| `app/src/main/java/com/paperchat/data/usage/UsageRecorder.kt` | `complete(...)` 增加 `firstTokenAt` 参数 |
| `app/src/main/java/com/paperchat/data/usage/UsageRepository.kt` | 新增 `observeConversationUsage(...)` |
| `app/src/main/java/com/paperchat/data/PaperChatDatabase.kt` | 版本 14 |
| `app/src/main/java/com/paperchat/data/DatabaseMigrations.kt` | 新增 `MIGRATION_13_14` 并加入 `ALL` |
| `app/src/main/java/com/paperchat/data/context/ContextBudget.kt` | 提取 `inputBudget(...)` |
| `app/src/main/java/com/paperchat/data/context/ContextUsage.kt` | 新增估算器与 `ContextUsage` |
| `app/src/main/java/com/paperchat/feature/chat/ChatUiState.kt` | 新增 3 个状态字段 |
| `app/src/main/java/com/paperchat/feature/chat/ChatViewModel.kt` | 注入 `UsageRepository`；观察会话用量；重算上下文；`buildApiMessages` 返回 usage；记录首 Token 时间 |
| `app/src/main/java/com/paperchat/feature/chat/PaperComposer.kt` | 新增圆环按钮与参数 |
| `app/src/main/java/com/paperchat/feature/chat/ContextUsageView.kt` | 新增圆环与弹窗 |
| `app/src/main/java/com/paperchat/feature/chat/MessageItem.kt` | 新增用量行 |
| `app/src/main/java/com/paperchat/feature/chat/ChatScreen.kt` | 接入圆环 / 弹窗；删除旧压缩条；修正滚动下标 |
| `app/src/main/java/com/paperchat/feature/chat/ContextCapsuleView.kt` | 删除 `ContextCompactBar` |
| `app/src/main/java/com/paperchat/ui/component/TokenFormat.kt` | 新增共享格式化 |
| `app/src/main/java/com/paperchat/feature/usage/UsageStatsPage.kt` | 复用 `TokenFormat` |
| `app/src/main/java/com/paperchat/AppContainer.kt` | `ChatViewModel.factory` 传入 `usageRepository` |
| `docs/PRD-and-Design.md` / `FEATURES.md` / `USER-GUIDE.md` | 更新功能说明、数据模型与迁移清单 |
| 测试文件 | 见第 8 节 |

---

## 10. 实施顺序

1. **数据层**：`firstTokenAt`、迁移 13→14、DAO 聚合、`UsageRepository.observeConversationUsage`。
2. **估算层**：`ContextBudget.inputBudget`、`ContextUsageEstimator`、`buildApiMessages` 改造。
3. **状态层**：`ChatUiState` 新字段、`ChatViewModel` 观察用量与重算上下文、首 Token 时间记录。
4. **UI**：用量行 → 圆环 → 弹窗 → 移除旧压缩条。
5. **格式化与文档**：`TokenFormat`、`UsageStatsPage` 复用、PRD / FEATURES / USER-GUIDE。
6. **测试与回归**：单元测试、迁移测试、Compose 测试、手工回归。

---

## 11. 风险与备选

| 风险 | 处理 |
| --- | --- |
| 本地估算与服务商分词有偏差 | UI 文案标注「估算」；弹窗保留后续接入「上次请求实测输入」的位置 |
| 旧消息没有用量 | 不显示，不伪造；符合现有统计策略 |
| 会话很长时完整历史估算成本 | 后台执行 + 120ms 防抖 + 取消旧任务；必要时后续改为增量缓存 |
| 多轮工具调用输入 Token 看似偏大 | 弹窗标明「请求累计」，解释每轮都会重发历史 |
| 圆环分母理解偏差 | 弹窗同时展示「应用预算」与「模型窗口」；只改 `limitTokens` 即可切换口径 |
| 压缩入口变深 | 自动压缩仍会在发送时发生并生成胶囊卡；弹窗内保留通知，圆环可在压缩中显示状态 |

### 待评审的口径选择

1. **圆环分母**：推荐「应用有效预算（80% / 128k 上限）」，备选「模型原始窗口」。  
2. **速度定义**：推荐「首 Token → 结束」，备选「请求开始 → 结束」（无需迁移，但包含网络与排队时间）。  
3. **旧消息**：推荐不显示，备选「按正文估算并标 `≈`」。  
4. **用量行位置**：推荐独立一行放在操作按钮下方，备选与「复制 / 引用 / 重写」同一行右对齐。
