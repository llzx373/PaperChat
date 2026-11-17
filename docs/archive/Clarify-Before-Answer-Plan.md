# 先澄清后回答（Clarify-Before-Answer）需求与设计说明书

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.3（实施中） |
| 日期 | 2026-11-16 |
| 状态 | 实施完成：4/4 提交完成；真机验收待执行，详见第 20 节 |
| 功能代号 | `CLARIFY` |
| 影响数据库 | Room v11 → v12 |
| 影响备份格式 | `FORMAT_VERSION` 1 → 2 |
| 起始版本 | `0.4.0-19` 起 |

状态标记沿用 PRD：`[x]` 已完成、`[~]` 需收尾、`[ ]` 待做。本文件为设计稿，除特别标注外均为 `[ ]`。

---

## 1. 背景与问题

当前 `ChatViewModel.send()` 收到输入后立即写入用户消息并调用模型。模型只能二选一：直接回答，或把疑问写进正文里反问。于是常见三类失败：

1. **自相矛盾**：「用 300 字详细展开，但要非常精简」——模型任选一边，用户拿到一半满意的答案。
2. **多解歧义**：「帮我看看这段代码」——是查 bug、看风格还是加注释？三个方向的回答完全不同。
3. **关键约束缺失**：「做个训练计划」——目标、频率、器械、伤病限制全都不知道，回答只能写成泛泛模板。

这三类问题的共同点是：**在错误前提上生成的完整回答，比先问一句更浪费时间**。用户需要的是先被问清楚，再拿到能用的答案。

## 2. 目标与非目标

### 2.1 目标

1. 在生成正式回答前，自动识别「矛盾 / 歧义 / 关键约束缺失」，并向用户提问。
2. 提问以**选项 + 自定义输入**呈现，用户点选即可作答，不必重新组织语言。
3. 单轮问题数量有硬上限，避免变成问卷。
4. 用户作答后，答案与原始问题一起发送，模型基于完整前提回答。
5. 整条链路可关闭、可跳过、可降级——任何一步失败都不阻断正常对话。

### 2.2 非目标

- 不做多轮澄清（用户答完再问一轮）。第一版一轮封顶。
- 不做「AI 先复述理解、用户确认后再回答」的中间确认页。
- 不做澄清问题的历史复用、模板管理或跨会话学习。
- 不改变现有搜索、附件、Compact、分支语义；澄清只是发送前的一个可选环节。
- 不对「简单闲聊 / 明确事实查询」做任何拦截。

## 3. 名词定义

| 名词 | 含义 |
| --- | --- |
| 澄清判定（Analyze） | 一次独立、轻量的模型请求，只输出「是否需要提问 + 问题清单」的结构化 JSON |
| 澄清轮（Clarify Round） | 一次判定 + 一次作答；第一版每个提问最多 1 轮 |
| 澄清卡片 | 消息流末尾内联呈现的问题表单，不是弹窗、不是整页 |
| 原始问题 | 用户在输入框敲下的文本，必须原样保留 |
| 合成问题 | 原始问题 + 结构化澄清答案，仅用于请求组装，不写入消息正文 |
| 跳过澄清 | 用户主动放弃作答，按原始问题直接回答 |
| 专家澄清规则 | `ExpertRule.CLARIFY`，专家级能力开关。关闭时该专家永不发起澄清，与全局模式无关 |

## 4. 触发策略

### 4.1 两层门控：专家能力 + 全局强度

澄清是否发生由两层共同决定，优先级从高到低：

| 层 | 作用 | 取值 |
| --- | --- | --- |
| 专家能力 | 是否**允许**这个专家发起澄清 | `ExpertRule.CLARIFY` 开 / 关 |
| 全局模式 | 允许时**问得多严** | 关闭 / 智能判断 / 每轮必问 |

判定表：

| 专家规则 | 全局模式 | 结果 |
| --- | --- | --- |
| 关 | 任意 | **不澄清**，不发判定请求 |
| 开 | 关闭 | **不澄清**，不发判定请求 |
| 开 | 智能判断（默认） | 先判定，由模型决定是否提问 |
| 开 | 每轮必问 | 跳过判定，直接要求模型给出 1–N 个问题 |

规则要点：

- **专家关 = 硬关闭**，全局模式不能把它打开；这是“专家能力”的本义，也避免用户切了专家却发现开关失效。
- 没有选择专家时（`expert == null`），视为「允许」，只看全局模式。这保持默认链路不变。
- `CLARIFY` 只控制「是否发起澄清」，不参与系统提示词合成，也**不影响**排版 / 事实 / 附件 / 搜索四条规则。
- 专家详情页的规则区新增第五行，与现有四条同构：

  | 标题 | 副标题 |
  | --- | --- |
  | 澄清规则 | 回答前先确认矛盾与歧义；关闭后该专家不会追问 |

- 内置专家只读，`CLARIFY` 的初始值由种子决定（见 §4.1.1），用户可复制为自定义专家后再改。
- 会话进行中切换专家：立即按新专家的规则生效；已出现的 AWAITING 卡片不受影响（见 §13）。

### 4.1.1 内置专家的初始值

| 专家 | `CLARIFY` | 理由 |
| --- | --- | --- |
| 写作润色 | 开 | 受众、语气、篇幅常需要确认 |
| 翻译 | 开 | 目标语言缺失时最该问；提示词里已有“先询问” |
| 编程助手 | 开 | 语言、框架、报错场景是高频缺口 |
| 学习导师 | 开 | 用户水平决定讲解深度 |
| 总结提炼 | **关** | 输入通常已在手，追问多半是噪音 |

`ExpertSeeds` 里五条种子的 `rules` 字符串都要显式写出结果，不能依赖默认值。

### 4.2 硬性跳过条件（不发判定请求）

满足任一条即直接走原链路，节省一次请求：

- **当前专家关闭了 `CLARIFY` 规则**（新增，优先级最高）。
- 全局模式为「关闭」。
- 输入为空或只有附件（现有逻辑已拦截）。
- 本次是**编辑重发**（`editingMessageId != null`）。
- 本次是**重新生成 / 继续生成 / 重试**。
- 草稿带附件（图片或文档）——第一版把附件视为已提供足够信息，同时规避草稿在判定期间丢失的风险。
- 用户输入包含显式跳过语：「直接回答」「不用问我」「你来定」「按你的理解」。

### 4.2.1 旧数据必须回填 `CLARIFY`

这是本次改动最容易踩的坑：`ExpertRule.parse()` 会把不在 `ExpertRule.all` 里的值过滤掉，而 `seedBuiltIns()` 用的是 `insertIfAbsent`，**升级用户已有的专家规则串里没有 `CLARIFY`，会被判为关闭**，功能看起来“没生效”。

处理方式：

1. `ExpertRule.all` 追加 `CLARIFY`，`DEFAULT_SET` 同步追加（新建自定义专家默认开启）。
2. `MIGRATION_11_12` 对所有 `experts` 行做一次性回填：

   ```sql
   UPDATE experts
   SET rules = CASE
       WHEN rules IS NULL OR rules = '' THEN 'CLARIFY'
       ELSE rules || ',CLARIFY'
   END
   WHERE rules NOT LIKE '%CLARIFY%';
   ```

3. 回填后再经过 `ExpertRule.normalize()` 归一化，顺序与去重由现有逻辑保证。
4. **备份恢复也要回填**：v1 备份里的专家规则串没有 `CLARIFY`，`BackupService` 恢复专家时必须过一遍同一套补齐逻辑，否则“恢复后澄清失效”。把这步抽成 `ExpertRule.withClarifyDefaults(raw)`，迁移与恢复共用，避免两处各写一遍。
5. 迁移测试要覆盖：空规则串、仅有一个规则、已含 `CLARIFY`（不重复添加）、`rules` 为 `NULL`。

### 4.3 模型侧判定规则（写入提示词）

**需要提问：**

- 同一问题存在两种以上合理解读，且不同解读导致明显不同的回答方向。
- 内部约束互相冲突（长度 vs 详细度、时间范围 vs 数据可得性、格式 vs 内容量）。
- 关键前提缺失且无法从上下文或附件推断：目标、受众、平台、范围、时间、输出格式、评价标准。
- 用户使用模糊指代（「这个」「那个」「之前那个方案」）且上文没有唯一对应项。

**不应提问：**

- 问候、闲聊、情绪表达、纯创作灵感。
- 简单事实查询、翻译、改写、计算、格式转换。
- 用户已给出足够约束，或明确表示由 AI 自行决定。
- 追问轮中的简短追问（「继续」「为什么」「展开说说」）。
- 上下文或附件已明确给出所需信息。
- 即使缺信息，任何合理解读都能给出有用回答（宁可直接答）。

## 5. 交互与视觉设计

### 5.1 流程

```
用户点发送
   │
   ├─ 命中硬性跳过 ──────────────────────────────► 现有发送链路
   │
   └─ 澄清判定请求（8s 超时，可取消）
         │
         ├─ 失败 / 超时 / JSON 非法 / 0 个有效问题 ─► 现有发送链路（静默降级）
         │
         ├─ needClarification = false ─────────────► 现有发送链路
         │
         └─ needClarification = true
               │
               ▼
         澄清卡片出现在消息流末尾（AWAITING）
               │
               ├─ 用户作答 →「继续」──► 合成问题 → 现有发送链路
               ├─「跳过澄清，直接回答」──► 原始问题 → 现有发送链路
               └─ 取消 ──► 卡片收起，输入框恢复原文与草稿
```

### 5.2 消息流中的卡片（多 tab，一题一屏）

卡片内联在消息流最后一项，位置与 `ContextCompactBar` 同级，使用 `washSubtle` 底 + 10dp 圆角，与 `ContextCapsuleView` 视觉同族。出现使用 `Modifier.inkDissolve`，**不使用** `AnimatedVisibility`、`AnimatedContent`、BottomSheet 或 Dialog。

**一题一个 tab**：无论判定给出几题，卡片高度恒定，永远只渲染当前 tab 的那一道题。

```
┌────────────────────────────────────────────┐
│  先确认几件事                    已回答 1/3  │
│  训练目标与膝盖限制可能冲突，且缺少频率与器械 │
│                                            │
│   ┌────┐  ┌────┐  ┌────┐                   │
│   │ 1 ✓│  │ 2  │  │ 3  │                   │
│   └────┘  └────┘  └────┘                   │
│   ─────────────────────────────────────    │
│                                            │
│  2  膝盖目前是什么状态？                    │
│  ( 已康复 ) ( 仍有疼痛 ) ( 医生有限制 ) ✎   │
│     ↑ 当前选中                              │
│                                            │
│  跳过澄清，直接回答           ‹ 上一步  继续 │
└────────────────────────────────────────────┘
```

### 5.2.1 tab 形态的规则

| 项 | 规则 |
| --- | --- |
| tab 内容 | tab 标签是题号 `1..N`；已作答的 tab 在数字后加 `✓` |
| 数量 | N = 归一化后的有效问题数，1–10 个 tab。N ≤ 5 时等宽平铺；N > 5 时 tab 行可横向滚动，并保持「当前 tab 居中」 |
| 切换 | 点 tab 直接跳转；底部「上一步 / 继续」按题序推进，最后一题的「提交」才是提交 |
| 手势 | tab 区域支持左右滑动切题，使用 `HorizontalPager`，与 tab 点击双向同步（§5.2.2） |
| 一次一题 | 视觉上只显示当前题；实现上 Pager 预组合全部题目，按最高页面固定卡片高度，离屏页从语义树移除 |
| 已答题回看 | 随时可回到任意 tab 修改答案，`✓` 与「已回答 x/N」同步更新 |
| 未答题 | 允许留空；在最后一题点「提交」即提交，空答案视为「你来决定」 |
| 跳题 | 点未答 tab 直接跳过去即可，不强制填完前一题 |
| 提交按钮文案 | 最后一题已答显示「提交」；一题未答显示「直接回答」；非最后一题显示「继续」 |

**这套形态取代了 v1.1 的折叠 / 分页方案**：高度不再随题数增长，10 题与 1 题占位相同，因此不需要“首屏 3 题 + 还有 N 个问题”。默认上限可以放心保持 6，用户也可以把上限调到 10 而不影响布局。

### 5.2.2 实现选型（已定）

采用 Compose Foundation 自带的 `HorizontalPager` + tab 双向同步：

- 不引入新依赖。
- 横纵向滚动方向正交，不会与消息流抢手势。
- 滑动惯性、边界回弹、分页无障碍语义由框架提供，不需要自己实现。
- 系统开启「移除动画」时退化为瞬时切换。

备选方案（仅 tab + 按钮、`userScrollEnabled = false`）不采用：翻页直觉更弱，且 pager 的语义收益白拿不拿。

无论选哪种，**卡片内部都不做纵向滚动**。单题内容按最坏情况估算：题干 2 行（约 48dp）、5 个选项折行最多 3 行（约 132dp）、自定义输入展开 3 行（约 96dp），加 tab 行与底部按钮，单题卡片上限约 380dp，远低于一屏。

### 5.3 交互规则

| 项 | 规则 |
| --- | --- |
| 选项 | 单选为互斥 chip，再点取消；多选为可叠加 chip；选项为空（纯自由文本题）时直接显示输入框，不显示 chip 行 |
| 自定义 | 每题一个「其他」入口，点击后展开单行/多行输入，与选项互斥（选了其他则清空该题选项，反之亦然）；`allowCustom=false` 时不显示该入口；输入上限 1000 字并显示计数 |
| 原始问题 | 卡片头部展示用户问题，最多两行，避免多题等待后忘记提问上下文 |
| 未答 | 允许留空，视为「你来决定」，不阻塞提交 |
| 提交 | 「继续」始终可用（至少 0 答也能继续），最后一题答 0 题时按钮文案为「直接回答」，已答时为「提交」 |
| 跳过 | 恒定入口，位于「提交」左侧，次要色 |
| 取消 | 顶部不设关闭按钮；点输入栏「取消」可撤回本次提问，原文回到输入框；卡片不绑定纵向滑动，避免与消息流滚动冲突 |
| 返回键 | ANALYZING / AWAITING 时取消并恢复原文；SUBMITTING 期间拦截返回，避免打断发送 |
| 恢复 | 进程回收或重新打开会话时恢复最近的 AWAITING 卡片；更早的 AWAITING 记录标记为 DISMISSED |
| 输入栏 | AWAITING 期间输入框替换为一条状态条「等待你确认 · 取消」，避免重复发送 |
| 滚动 | 卡片出现时若用户在底部则自动滚入视野；发送失败重试时滚到底部，让错误条可见 |
| 操作锁 | 澄清期间禁用消息引用 / 编辑 / 重写 / 分支 / 压缩 / 胶囊操作与顶栏选择器；复制仍可用 |

### 5.4 已作答后的展示

提交后卡片消失，该条用户消息底部出现可折叠的一行：

```
澄清记录 · 3 问 ▾
```

展开后只读展示问题与用户答案，便于回看。此区块由 `clarifications` 表驱动，不写进消息正文。

### 5.5 状态条（ANALYZING）

判定期间输入栏显示：`正在确认问题…`，右侧为「取消」。耗时超过 2s 才出现文字，避免闪烁；不使用全屏 loading。

## 6. 问题协议

### 6.1 判定请求输出

严格 JSON，不包裹代码块：

```json
{
  "needClarification": true,
  "reason": "训练目标与膝盖限制可能冲突，且缺少频率与器械条件",
  "questions": [
    {
      "id": "q1",
      "question": "训练目标更偏向哪一个？",
      "multiSelect": false,
      "allowCustom": true,
      "options": [
        { "id": "o1", "label": "增肌" },
        { "id": "o2", "label": "减脂" },
        { "id": "o3", "label": "体能恢复" }
      ]
    }
  ]
}
```

### 6.2 字段约束与客户端归一化

| 字段 | 约束 | 违规处理 |
| --- | --- | --- |
| `needClarification` | 布尔 | 缺失按 `false` |
| `reason` | ≤ 60 字，可空 | 超长截断；空则不显示副标题 |
| `questions` | 1..N，N = 设置上限（5–10，默认 6） | 超出截断，按数组顺序 |
| `questions[].id` | 非空、轮内唯一 | 缺失或重复时客户端重排为 `q1..qN` |
| `question` | ≤ 60 字 | 超长截断；空则丢弃该题 |
| `options` | 0..5 个 | `0–1` 个且 `allowCustom=true` 时保留为**纯自由文本题**；`allowCustom=false` 且不足 2 个才整题丢弃；多于 5 个截断 |
| `options[].label` | ≤ 20 字、非空 | 空则丢弃该选项 |
| `multiSelect` | 布尔，默认 `false` | — |
| `allowCustom` | 布尔，默认 `true` | `false` 且选项数为 0 时整题丢弃 |

归一化后若有效问题为 0，视为「无需澄清」，直接回答。

选项少于 2 个不等于题目无效：像「你希望我按什么标准判断？」这类开放问题本就没有可枚举选项，保留自由文本输入即可，不要丢弃。

### 6.3 答案结构

```json
{
  "q1": { "selected": ["o1"], "custom": "" },
  "q2": { "selected": [], "custom": "医生说避免深蹲和跳跃" }
}
```

- 只保存非空答案，空答案不落库。
- `selected` 中的 id 必须存在于该题选项，否则丢弃。

### 6.4 合成问题格式

紧跟在原始用户消息之后，作为同一条 `ChatApiMessage.User` 的文本续写，使用与现有 `<document>`、`<search_results>` 一致的 XML 风格：

```text
<clarification>
用户在回答前补充了以下信息：
1. 训练目标更偏向哪一个？
   答：增肌
2. 膝盖目前是什么状态？
   答：医生有明确限制，避免深蹲与跳跃
3. 可用的器械？
   答：哑铃、弹力带
</clarification>
```

未作答的题不出现。用户选择「跳过」或全部留空时不注入该块。

### 6.5 回答回显（B13）

只要本次请求包含 `<clarification>` 块，就在系统提示末尾追加一句：

```text
本次问题附有〈clarification〉补充信息。请在回答开头用不超过一句话说明你采用了其中哪些关键补充（例如「按增肌目标与哑铃器械来安排」），然后再给出正式回答。不要复述整个补充块。
```

- 该句只在有澄清块时拼接，不影响无澄清的普通对话。
- 不复用 `SystemPromptBuilder.build()` 的既有分支，而是在 `buildApiMessages()` 组好系统提示后按需追加，避免污染专家提示词。
- 若模型没有回显，不做纠正，也不重试。

## 7. 判定提示词

默认值（`SettingsStore.DEFAULT_CLARIFY_PROMPT`，可在设置页编辑）：

```text
你是提问澄清助手。请判断用户最新一条问题是否必须在回答前澄清。

需要澄清：
1. 问题内部存在矛盾要求；
2. 同一问题有两种以上合理解读，且不同解读会得到明显不同的答案；
3. 缺少关键前提（目标、受众、平台、范围、时间、格式、评价标准），补上才能给出可用回答；
4. 模糊指代在上文中没有唯一对应项。

不要澄清：
1. 问候、闲聊、情绪表达；
2. 简单事实、翻译、改写、计算、格式转换；
3. 用户已给出足够约束，或表示由你自行决定；
4. 简短追问（如「继续」「为什么」）；
5. 上下文或附件已提供所需信息；
6. 任何合理解读都能给出有用答案。

最多提出 __MAX__ 个问题，按重要性排序。每题给 2–5 个互斥选项，选项要短、具体、可点选。
问题与选项使用与用户相同的语言。
只输出 JSON：{"needClarification":bool,"reason":string,"questions":[{"id":string,"question":string,"multiSelect":bool,"allowCustom":bool,"options":[{"id":string,"label":string}]}]}
不要输出 JSON 以外的任何内容。
```

- `__MAX__` 在发送前替换为设置的实际上限。
- 判定请求 temperature 固定 0.2，`maxOutputTokens` 取 `min(model.maxOutputTokens, 1200)`。
- **不声明任何工具**；判定请求不发搜索、不带图片。
- 判定请求的历史上下文：最近 2 轮（最多 4 条）纯文本，单条截断 800 字；附件只给文件名与前 1200 字提取文本。

## 8. 状态机与请求时序

### 8.1 新增 UI 状态

```kotlin
enum class ClarifyPhase { IDLE, ANALYZING, AWAITING, SUBMITTING }
```

`ChatUiState` 新增：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `clarifyPhase` | `ClarifyPhase` | 当前阶段 |
| `pendingClarification` | `PendingClarification?` | 待作答的卡片数据 |
| `clarifyAnswers` | `Map<String, ClarifyAnswer>` | 作答中的临时状态（不落库） |
| `clarifyNotice` | `String?` | 降级提示，如「已跳过澄清」 |
| `clarifyIndex` | `Int` | 当前 tab 索引（0-based），与 `HorizontalPager` 双向同步 |

`ChatUiState` 增加派生属性，与现有 `allowsSearch` / `allowsAttachments` 同构：

```kotlin
val allowsClarify: Boolean
    get() = activeExpert?.let {
        ExpertRule.isEnabled(it.rules, ExpertRule.CLARIFY)
    } ?: true
```

### 8.2 时序

沿用 `performCompact()` 的「独立子请求」范式，新增 `performClarifyAnalyze()`：

```
send()
 ├─ 前置校验（网络 / 模型 / Key / 搜索隐私）—— 现有逻辑前置，不重复
 ├─ shouldClarify() == false → performSend(text, drafts)
 └─ clarifyPhase = ANALYZING
      ├─ 成功且需要澄清 → 写 clarifications(PENDING) → clarifyPhase = AWAITING
      ├─ 成功但不需要 → clarifyPhase = IDLE → performSend(...)
      └─ 失败/超时/取消 → clarifyPhase = IDLE → performSend(...)
```

聚合提交：

```
submitClarification(answers)
 ├─ 校验并归一化答案
 ├─ 更新 clarifications(status=ANSWERED, answersJson)
 ├─ clarifyPhase = SUBMITTING
 └─ performSend(sourceText, drafts, clarificationId)
      └─ addUserMessage(..., clarificationId) 在同一事务内回写 messageId
```

`performSend` 是现有 `send()` 后半段抽出的内部函数，参数增加 `clarificationId: String?`。**不改变**现有校验顺序与错误恢复路径。

### 8.3 并发与取消

- `ANALYZING` 期间输入栏为状态条，没有发送入口；点「取消」恢复原文，返回键等价于取消。
- `AWAITING` 期间禁止新建会话、切换会话、清空会话；顶栏与纸页按钮置灰（沿用 `isStreaming` 的禁用规则）；消息区会改变状态的操作同步禁用。
- 判定请求与 `streamJob` 互斥：进入 `ANALYZING` 前若有流式任务，直接返回。
- 判定请求使用独立 `clarifyJob`，离开会话或 `onCleared` 时取消；取消后清理竞态写入的 AWAITING 记录。

## 9. 数据模型

### 9.1 新表 `clarifications`（Room v12）

```sql
CREATE TABLE IF NOT EXISTS `clarifications` (
    `id` TEXT NOT NULL,
    `conversationId` TEXT NOT NULL,
    `messageId` TEXT,
    `sourceText` TEXT NOT NULL,
    `reason` TEXT,
    `questionsJson` TEXT NOT NULL,
    `answersJson` TEXT,
    `answersText` TEXT,
    `status` TEXT NOT NULL,
    `providerId` TEXT,
    `modelId` TEXT,
    `createdAt` INTEGER NOT NULL,
    `updatedAt` INTEGER NOT NULL,
    PRIMARY KEY(`id`),
    FOREIGN KEY(`conversationId`) REFERENCES `conversations`(`id`)
        ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS `index_clarifications_conversationId`
    ON `clarifications` (`conversationId`);
CREATE INDEX IF NOT EXISTS `index_clarifications_messageId`
    ON `clarifications` (`messageId`);
```

`status` 取值：

| 值 | 含义 |
| --- | --- |
| `AWAITING` | 卡片待作答 |
| `ANSWERED` | 已作答并已发送 |
| `SKIPPED` | 用户选择跳过，按原文发送 |
| `DISMISSED` | 取消或所在会话被改道，不再使用 |

### 9.2 为什么不改 `messages`

- 用户消息正文保持原文，聊天记录、搜索、导出、分支都无需改语义。
- 澄清与消息通过 `clarifications.messageId` 反向关联，`MessageEntity` 不加字段，迁移面最小。
- 编辑重发创建新 user 分支时，新消息不自动继承旧澄清记录。

### 9.3 `ConversationRepository` 新增

```kotlin
suspend fun insertClarification(item: ClarificationEntity): Boolean
suspend fun updateClarificationAnswers(id, answersJson, answersText, status)
suspend fun getPendingClarification(conversationId): ClarificationEntity?
suspend fun dismissOtherPendingClarifications(conversationId, keepId)
suspend fun getClarificationsForMessages(messageIds: List<String>): Map<String, List<ClarificationEntity>>
suspend fun deleteClarification(id)
```

`addUserMessage()` 增加可选的 `clarificationId`，在同一事务内写消息并回写 `messageId`，避免绑定失败留下半写入状态。

`observeMessagesWindow()` 同步观察当前活动路径消息对应的澄清记录，写入 `ChatUiState.clarificationRecords`。

### 9.4 全文搜索覆盖澄清答案（D-C11）

现有搜索由两条查询组成，改动必须同时覆盖，否则会出现「会话列表搜到了、点进去定位不到」的错位：

1. `ChatDao.searchConversations(query)` —— 决定哪些会话出现在结果里。
2. `ChatDao.findBranchTargets(query)` —— 决定点进会话后激活哪个分支，`ConversationRepository.getBranchTargets()` 再按会话去重取第一条命中。

**改动方式**：两条查询各加一个匹配 `clarifications.answersText` 的条件。`answersText` 是作答时写入的冗余列，格式为「问题 —— 答案」逐行拼接，专供搜索使用；不直接匹配 `answersJson`，避免命中 `q1`、`o2` 这类协议键名。

```sql
-- searchConversations 追加
OR EXISTS (
    SELECT 1 FROM clarifications cl
    WHERE cl.conversationId = c.id
      AND cl.status = 'ANSWERED'
      AND cl.answersText LIKE '%' || :query || '%' ESCAPE '\'
)
```

```sql
-- findBranchTargets 追加 UNION
SELECT cl.conversationId, cl.messageId AS messageId FROM clarifications cl
WHERE cl.messageId IS NOT NULL
  AND cl.status = 'ANSWERED'
  AND cl.answersText LIKE '%' || :query || '%' ESCAPE '\'
```

要点：

| 项 | 处理 |
| --- | --- |
| 转义 | 与现有一致，调用方传入前仍由 `replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")` 处理 |
| 状态过滤 | 搜索只匹配 `ANSWERED`；`SKIPPED` / `DISMISSED` 记录本就没有答案文本，且不应让已放弃的提问影响结果 |
| `messageId` 为空 | `findBranchTargets` 必须过滤 `messageId IS NOT NULL`，否则无法定位分支 |
| 写入点 | 唯一：`submitClarification()` 归一化答案后与 `answersJson` 同时写入。不在 UI 层拼接，避免格式漂移 |
| 为空 | 未作答时 `answersText` 为 `NULL`，`LIKE` 自然不匹配，不需要额外分支 |
| 排序 | `findBranchTargets` 的 UNION 结果按 `createdAt` 参与现有排序，保证「最早命中」语义不变 |
| 大小写 | SQLite `LIKE` 对 ASCII 不区分大小写、对中文无影响，与现有消息搜索行为一致，不额外加 `NOCASE` |

### 9.5 搜索结果里的澄清摘要

会话列表命中澄清记录时，`conversation.preview` 仍是最后一条消息的预览。第一版**不改变结果项的展示**，理由是结果项空间有限，塞入澄清摘要会让本来清晰的消息预览变模糊。

若后续要做（B5 的完整形态）：在结果项预览位置追加一行次要色文本（`澄清 · 2 膝傷限制：医生建议避免深蹲`），需要 `searchConversations` 额外返回命中的澄清片段，查询要改成 `LEFT JOIN` + 片段截取。**不在第一版范围**。

## 10. 上下文注入与预算

### 10.1 注入位置

在 `buildApiMessages()` 内，构造每条用户消息时：

```kotlin
if (message.role == MessageRole.USER) {
    val extra = clarificationText[message.id]  // 已归一化的 <clarification> 块
    add(ChatApiMessage.User(text = userContentWithDocuments(...) + extra, images = ...))
}
```

- 只注入活动路径上的消息，自然继承现有分支隔离。
- 只注入 `status = ANSWERED` 的记录，`SKIPPED` / `DISMISSED` 不注入。

### 10.2 预算

- 澄清块计入该条消息的 token 估算，参与 `ContextComposer.plan()` 裁剪。
- 单个澄清块上限 1200 字，超出截断并附「（其余澄清已省略）」。
- 判定请求与正式请求使用各自独立的预算，互不影响 `omittedMessages` 计数。

## 11. 设置项

### 11.1 设置页 →「对话」区新增

| 控件 | 默认 | 说明 |
| --- | --- | --- |
| 澄清模式（三选一 chip） | 智能判断 | 关闭 / 智能判断 / 每轮必问；副标题注明「仅对开启澄清规则的专家生效」 |
| 每轮问题上限（步进 5–10） | 6 | 判定提示词中的 `__MAX__` |
| 判定模型（导航行） | 跟随当前会话 | 复用「压缩模型」选择器样式 |
| 澄清提示词（多行文本框） | 见 §7 | 空白回退默认值 |

设置页只控制**强度**，不控制**许可**。许可在专家详情页的「规则」区，见 §4.1。

### 11.2 `SettingsStore` 新增

```kotlin
var clarifyMode: String                 // OFF / SMART / ALWAYS
var clarifyMaxQuestions: Int            // 5..10，默认 6
var clarifyProviderId: String
var clarifyModelId: String
var clarifyPrompt: String
```

`saveClarify(...)` 与 `saveCompact(...)` 同风格。`ChatSettings` 增加同名字段，`readSettings()` 与 `saveSettings()` 同步补齐。

### 11.3 输入栏入口

第一版**不新增常驻入口**。判定完全自动；长按发送按钮触发「本次先问我」列为第二版候选（D-C4）。

## 12. 统计与备份

### 12.1 使用统计

- 新增 `UsageKind.CLARIFY = "CLARIFY"`。
- 判定请求计入真实请求数；用户取消时记 `STOPPED`，失败记 `FAILED`。
- `UsageStatsPage` 用途筛选增加「澄清」。
- 不新增统计维度，不记录「是否被跳过」（后续可加）。

### 12.2 备份

- `BackupData` 增加 `clarifications: List<ClarificationEntity> = emptyList()`。
- `FORMAT_VERSION` 1 → 2；`validate()` 改为接受 `1..2`，v1 包按空澄清列表恢复。
- 恢复时的 ID 映射：`clarifications.messageId` 必须随消息 ID 重映射，`conversationId` 随会话映射；找不到对应消息的记录丢弃。
- `ConversationMarkdown` 导出在该条用户消息下追加：

```markdown
> **澄清记录**
> 1. 训练目标更偏向哪一个？ —— 增肌
> 2. 膝盖目前是什么状态？ —— 医生有明确限制
```

## 13. 边界、错误与降级

| 场景 | 行为 |
| --- | --- |
| 判定请求超时（8s） | 静默降级为直接回答，`clarifyNotice = "已跳过澄清"`，3s 后自动消失 |
| 判定返回非法 JSON | 同上，不显示错误弹窗 |
| 返回 0 个有效问题 | 同上 |
| 模型返回「每轮必问」但 needClarification=false | 视为无需澄清，直接回答 |
| 用户作答后网络断开 | 保留答案与卡片，`error` 提示重试；原文不丢 |
| 作答后发送失败 | `restoreFailedSend` 保持卡片为 AWAITING，答案不丢；自动滚到底部让错误条可见 |
| 澄清答案落库失败 | 恢复 AWAITING 与错误提示，卡片和答案保留，可直接重试 |
| 澄清期间按返回键 | ANALYZING / AWAITING 取消并恢复原文；SUBMITTING 拦截返回 |
| 进程回收 / 重新打开会话 | 加载会话时恢复最近的 AWAITING 卡片；更早的 AWAITING 标记 `DISMISSED`，问题为空的记录直接清理 |
| 会话被删除 | `ON DELETE CASCADE` 清理记录 |
| 重新打开有 AWAITING 的会话 | 卡片随会话恢复，不跨会话串用 |
| 清空全部会话 | 一并清理 `clarifications` |
| 判定期间进程被杀 | 判定结果不落库；若判定已完成并写入 AWAITING，则按上一行恢复 |
| 带附件提问 | 硬性跳过澄清（§4.2） |
| 自定义答案超过 1000 字 | 输入时即截断并显示计数，提交时再归一化兜底 |
| 澄清期间消息区操作 | 引用 / 编辑 / 重写 / 分支 / 压缩 / 胶囊操作禁用，复制保留 |
| 专家关闭 `CLARIFY` | 不发判定请求；若已有 AWAITING 卡片，卡片保留可作答，提交后正常发送 |
| 会话中途切换专家 | 新专家关闭 `CLARIFY` 时，仅影响**之后**的提问；已作答记录不受影响 |
| 升级后旧专家 | 迁移与备份恢复都会补齐 `CLARIFY`，行为与新建专家一致（§4.2.1） |

## 14. 无障碍与视觉

- 卡片标题使用 `labelMedium` + `inkTertiary`，问题使用 `bodyLarge` + `ink`。
- 单选项沿用 `PaperChoiceChip`；该组件支持 `role` 参数，多选走 `toggleable` 语义，TalkBack 正确读出勾选状态。**不要**在调用点复制一份 chip。
- 触控区域 ≥ 48dp（`minimumInteractiveComponentSize` 已具备）。
- 每题提供 TalkBack 语义：「第 2 题，共 3 题，膝盖目前是什么状态，单选，已选：仍有疼痛」。
- 卡片出现时使用 `liveRegion = Polite` 播报，避免读屏用户不知道消息流末尾出现了阻塞卡片。
- 系统字号 200% 时，选项按行内换行、不横向滚动；不使用 `FlowRow`（项目未引入实验布局 API），改为逐行 `Row` + 手动换行分组。
- 深色「夜纸」与 10 种纸张下，chip 选中态用 `accent`，未选中用 `rule` 边框，与现有表单一致。
- 动效：卡片淡入走 `inkDissolve`，时长与 chip 颜色过渡都乘以 `MotionScale`；系统关闭动画时瞬时切换；无整页转场。

## 15. 测试计划

### 15.1 单元测试

- `ClarifyProtocol.parse()`：合法 JSON、代码块包裹、缺字段、重复 id、超限截断、空 options、非法 needClarification。
- 归一化：`__MAX__` 替换、问题/选项截断、有效问题为 0 判定。
- 答案合成：`<clarification>` 文本、空答案省略、1200 字截断、`selected` 非法 id 丢弃。
- 回显提示：有澄清块时追加、无澄清块时不追加、专家提示词不被改写。
- tab 状态：题目数 1–10 时 tab 数量正确、当前索引与 `HorizontalPager` 同步、已答标记正确。
- `shouldClarify()`：专家关闭 `CLARIFY`、全局关闭、编辑重发、重新生成、带附件、显式跳过语，逐条覆盖。
- 专家门控优先级：专家关 + 全局「每轮必问」仍不澄清；无专家时只看全局。
- `ExpertRule.withClarifyDefaults(raw)`：空串、单规则、已含 `CLARIFY`、`null` 四种输入都能得到正确结果。
- 备份恢复：v1 包中的专家补齐 `CLARIFY` 后可正常参与门控。
- 预算：澄清块计入 `ContextComposer.plan()`，超预算时该块被截断而不是整条消息被裁。
- 提示词：`SystemPromptBuilder` 不因澄清功能改变现有输出。

### 15.2 网络测试（MockWebServer）

- 判定请求体：无 tools、temperature 0.2、maxOutputTokens 上限、`__MAX__` 已替换。
- 三协议（OpenAI 兼容 / Responses / Anthropic）判定请求均能正确解析。
- 判定失败、超时、HTTP 4xx 的降级路径。

### 15.3 ViewModel 测试

- `ANALYZING` 期间取消 → 按原文发送且不写 `clarifications`。
- `AWAITING` → 作答 → 发送：消息正文为原文，请求体含澄清块。
- 「跳过」：记录 `SKIPPED`，请求体不含澄清块。
- 发送失败：卡片与答案保留。
- 切换会话：AWAITING 不串会话。

### 15.4 Room / 迁移

- v11 → v12 迁移，旧会话与消息不受影响。
- `experts.rules` 回填：`NULL`、空串、仅一条规则、已含 `CLARIFY` 四种情况；回填后 `ExpertRule.normalize()` 结果正确。
- 迁移后新建自定义专家的 `DEFAULT_SET` 含 `CLARIFY`。
- 级联删除、索引存在性。
- 备份 v1 包可恢复（澄清为空、专家规则补齐）；v2 包往返一致；ID 映射正确。

### 15.4.1 搜索回归

- 只命中澄清答案的会话出现在 `searchConversations` 结果里。
- 点进该会话后激活到澄清所属用户消息所在分支（`findBranchTargets`）。
- `SKIPPED` / `DISMISSED` 记录不产生命中。
- `answersText` 为 `NULL` 时不报错、不命中。
- `%` / `_` / `\` 作为普通字符搜索时不发生通配符误匹配。
- 澄清答案与消息正文同时命中时，定位仍按最早命中消息，行为与改动前一致。

### 15.5 UI / 仪器测试

- 卡片渲染、单选互斥、多选叠加、自定义输入与选项互斥。
- tab 切换：点 tab 与滑动双向同步、已答 tab 显示 `✓`、`x/N` 随作答递增。
- 10 个 tab 时高度与 1 个 tab 时一致（回归“一题一屏”的核心约束）。
- 未答留空可继续；跳题后仍可提交。
- 专家详情页显示「澄清规则」开关；内置专家该行只读、自定义专家可切换。
- 200% 字号、TalkBack 语义（tab 播报「第 2 题，共 3 题，已答」）、深色模式。
- 已作答后的「澄清记录」折叠块。

### 15.6 真机验收

用三条典型输入各跑一遍：矛盾型、歧义型、缺约束型；确认问题数量不超上限、选项可点选、答案进入请求、关闭模式后完全回到旧行为。

再补一轮专家验收：

- 用「写作润色」提一个模糊请求，确认出现澄清卡片。
- 复制内置专家、关闭「澄清规则」，用同一请求确认不再追问。
- 升级安装（保留旧专家数据）后，确认旧自定义专家的「澄清规则」默认为开、可手动关闭。

## 16. 实施拆分

| 提交 | 范围 |
| --- | --- |
| `feat: 增加澄清判定与问题协议` | `ExpertRule.CLARIFY` 与内置种子、迁移回填、备份恢复补齐、数据表与迁移、`ClarifyProtocol`、`performClarifyAnalyze()`、提示词与设置项、单元测试 |
| `feat: 增加澄清卡片与作答流程` | `ClarificationCard`（多 tab、一题一屏，含 `reason` 与 `x/N`）、状态机、`performSend` 抽取、回显提示、无障碍与 UI 测试 |
| `feat: 澄清记录持久化与统计备份` | 记录回看、`answersText` 写入、`UsageKind.CLARIFY`、跳过率统计、备份 v2、导出 Markdown、迁移与备份测试 |
| `feat: 全文搜索覆盖澄清答案` | `searchConversations` / `findBranchTargets` 扩展、搜索结果定位到分支、DAO 与搜索回归测试 |

每个提交独立可构建、测试通过、同步更新 `README.md` 与 PRD 的 3.1 / 3.2 / 5.3 / 5.5 节。

## 17. 决策记录

原 v1.0 的十个开放问题已按建议收敛，全部作为第一版基线。如后续要改，改动点也一并写在这里，避免重复讨论。

| 编号 | 决策 | 落地位置 |
| --- | --- | --- |
| D-C1 | **问题数量是上限，不是配额**：可配 5–10，默认 6；模型实际通常给 2–4 个，不足上限不补齐 | §6.2、§11.1 |
| D-C2 | **第一版禁止第二轮澄清**：一轮封顶，用户作答后必须进入正式回答 | §2.2、§8.1 |
| D-C3 | **一题不答等价于跳过**：按钮文案变为「直接回答」，不写 `clarifications` 或写 `SKIPPED` | §5.3、§9.1 |
| D-C4 | **不提供手动入口**：判定全自动，输入栏保持现状；长按发送的「本次先问我」列入第二版 | §11.3 |
| D-C5 | **带附件的提问不澄清**：附件已提供前提，且避免草稿在判定期间丢失 | §4.2 |
| D-C6 | **判定模型默认跟随当前会话**，设置页可指定专用模型 | §11.1 |
| D-C7 | **「每轮必问」下模型判定无歧义时直接回答**，不显示空卡片 | §13 |
| D-C8 | **编辑重发不重新触发澄清**：用户已在主动修正前提 | §4.2 |
| D-C9 | **不设「整体补充说明」大文本框**：每题的自定义输入已覆盖 | §5.3 |
| D-C10 | **关闭模式零开销**：不发判定请求、不记录「本可澄清」，完全回到旧链路 | §4.1、§4.2 |
| D-C11 | **全文搜索必须覆盖澄清答案**：`searchConversations` 与 `findBranchTargets` 双向覆盖，只匹配 `ANSWERED`，通过冗余列 `answersText` 匹配自然语言 | §9.4 |
| D-C12 | **卡片采用多 tab、一题一屏**：高度恒定，不再折叠或分页；tab 显示题号与已答标记 | §5.2、§5.2.1 |
| D-C13 | **澄清是专家能力**：新增 `ExpertRule.CLARIFY`，专家关闭时硬关闭、全局模式无法覆盖；无专家时视为允许。内置专家按 §4.1.1 给定初始值 | §4.1、§4.1.1 |
| D-C14 | **旧数据与旧备份都要回填 `CLARIFY`**：`MIGRATION_11_12` 与备份恢复共用 `ExpertRule.withClarifyDefaults()`，否则升级用户的功能会静默失效 | §4.2.1 |

### 17.1 本轮头脑风暴的结果

B1 / B5 / B6 / B8 / B13 已并入第一版；B2 / B3 / B9 / B16 / B17 留作第二版；B10 随第三提交；其余明确不做。所有候选都建立在第一版的数据结构上，不需要返工。

| 编号 | 想法 | 价值 | 成本 | 判断 |
| --- | --- | --- | --- | --- |
| B1 | **在卡片头部显示判定原因**（`reason` 字段），让用户知道 AI 为什么停下来问 | 高：减少「为什么突然问我」的困惑 | 极低：字段已存在 | **已纳入第一版**（§5.2） |
| B2 | **预设答案回填**：模型对每题给出推荐选项（`suggested` id），默认高亮但不自动选中 | 高：多数情况点一下就够 | 低：协议加一个可选字段 | 建议第二版 |
| B3 | **矛盾对标注**：当 AI 发现两条互相冲突的要求时，直接引用原文两段并排展示 | 高：命中你说的「相互矛盾」核心场景 | 中：需要模型输出引用片段 | 建议第二版 |
| B4 | **可编辑的合成分支**：作答后生成一条可见的「补充说明」用户消息，允许再次编辑 | 中：透明但会污染消息流 | 中 | 暂不做，与 §9.2 冲突 |
| B5 | **澄清记录的会话内搜索命中**：全文搜索能找到澄清答案 | 中：回看时有用 | 低：并入现有 LIKE 查询 | **已纳入第一版**（§9.4） |
| B6 | **按专家配置默认澄清强度**：严谨专家每轮必问，闲聊专家关闭 | 中：专家本就承载人格 | 低：`ExpertRule` 加一项 | **已纳入第一版**（D-C13，但只做“开 / 关”能力，不做按专家的强度） |
| B7 | **判定结果本地缓存**：同一问题文本短时间内重复发送不重复判定 | 低：重复发送本身少见 | 低 | 不做 |
| B8 | **作答进度提示**：「已回答 2/3」，帮助用户知道还剩几题 | 中：多于 5 题时有用 | 极低：纯 UI | **已纳入第一版**（§5.2） |
| B9 | **一键「都按你说的」**：把所有未答题标记为「你来决定」并提交 | 中：减少点击 | 低 | 建议第二版 |
| B10 | **澄清被跳过后的统计**：记录 `SKIPPED` 比例，用于评估阈值是否过激 | 中：调优依据 | 低：`status` 已存 | 建议随第三提交 |
| B11 | **多轮澄清的上限控制**：若将来开放第二轮，硬限制总轮数 ≤ 2 且总问题 ≤ 8 | 低（当前不做） | — | 记录备查 |
| B12 | **语音作答**：用系统语音输入填自定义答案 | 低：语音本就是非目标 | 高 | 不做 |
| B13 | **回答里回显采用了哪些答案**：正文开头一句「按你选的增肌 + 哑铃方案来写」，让用户能验证 AI 没有理解偏 | 高：闭环验证，比事后追问省事 | 低：提示词一句话 | **已纳入第一版**（§6.5） |
| B14 | **矛盾检测前置到输入框**：用户打字时实时提示「这两句要求冲突」，不等发送 | 高：更早发现问题 | 高：每次输入都要请求或本地规则 | 不做，违反「安静」原则 |
| B15 | **判定与附件解析并行**：带附件时先异步判定，无歧义就直接用已解析的附件发送 | 中：省一次等待 | 中：两套状态要同步 | 暂缓，见 §4.2 |
| B16 | **「问了但没答」的回收**：AWAITING 超过 10 分钟自动降级为「跳过」，避免卡片长期挂着 | 中：保持纸面干净 | 极低：定时器 | 建议第二版 |
| B17 | **澄清卡片支持整体折叠**：回答完不必等它消失，可手动收起为一行 | 中：长对话里减少占位 | 极低：纯 UI | 建议第二版 |
| B18 | **跨会话共享澄清偏好**：同一项目反复答「中文 Markdown 输出」时记住 | 中：减少重复劳动 | 高：需要偏好推断与存储 | 不做，容易误判 |
| B19 | **模型自评置信度**：判定结果附带 `confidence`，低于阈值不提问 | 中：抑制过度澄清 | 中：小模型置信度不可靠 | 存疑，先不加 |
| B20 | **导出时保留澄清为 HTML 注释**：Markdown 导出默认只留正文，另存一份可交互记录 | 低 | 中 | 不做 |

### 17.2 已按推荐确定的事项

| 事项 | 结论 |
| --- | --- |
| 滑动实现 | 用 `HorizontalPager` + tab 双向同步（§5.2.2） |
| 搜索结果项展示 | 第一版不显示澄清片段，只保证能搜到、能定位（§9.5） |
| 专家门控形态 | 只做「开 / 关」能力，不做按专家的强度配置（D-C13） |
| B10 跳过率统计 | 随第三提交 |

## 18. 风险与取舍

| 风险 | 影响 | 对策 |
| --- | --- | --- |
| 过度澄清 | 用户觉得 AI 在拖延 | 默认保守阈值；六条不该问规则；随时可跳过；全局可关；专家可单独关闭 |
| 额外一次请求 | 首字延迟增加 1–2s | 判定与输入解耦；8s 硬超时；支持专用小模型；命中跳过条件时零开销 |
| 判定质量不稳定 | 该问的不问、不该问的乱问 | 提示词版本化；归一化兜底；后续可用本地统计调阈值 |
| 协议解析失败 | 卡片不出现 | 一律降级为直接回答，不弹错误 |
| 与分支/编辑交互复杂 | 记录错绑到别的消息 | 只绑定 `ANSWERED` 且已回写 `messageId` 的记录；编辑重发不继承 |
| 多选 chip 语义 | 无障碍播报错误 | 扩展 `PaperChoiceChip` 的 `role`，不在调用点复制组件 |
| 回显变成套话 | 每次回答都有「好的，我按你的选择…」 | 提示词限制「不超过一句话」，且只在有澄清块时生效；不为它加任何 UI |
| tab 行溢出 | 10 题时 tab 挤成一团或换行 | N > 5 时 tab 行横向滚动并保持当前 tab 居中；不换行 |
| 横滑与消息流抢手势 | 滑动卡片时整页跟着滚 | 横向与纵向正交，`HorizontalPager` 只消费横向手势；纵向仍交给 `LazyColumn` |
| 用户忘记还有未答题 | 直接提交了不完整的答案 | 底部「继续」在最后一题即提交，但 tab 上未答题没有 `✓`，且提交前一题未答时按钮文案为「直接回答」 |
| 专家开关被误解为「调强度」 | 用户把专家规则关了，以为还能在设置里打开 | 专家详情页副标题明确写「关闭后该专家不会追问」；设置页与 PRD 都注明「仅对开启澄清规则的专家生效」 |
| 升级后功能静默失效 | 旧专家规则串缺 `CLARIFY` | §4.2.1 的迁移回填 + 备份恢复补齐，两者共用同一函数 |

## 19. 与现有代码的对接点

| 位置 | 改动 |
| --- | --- |
| `ChatViewModel.send()` L854 | 前置判定分支，后半段抽为 `performSend()` |
| `ChatViewModel.startStream()` L1330 | 不修改 |
| `ChatViewModel.buildApiMessages()` L2365 | 用户消息拼接澄清块；`estimate` 计入澄清 token；有澄清块时追加回显提示 |
| `performCompact()` L1222 | 作为独立子请求的实现范式参考，不修改 |
| `ClarificationCard`（新增） | `feature/chat/` 下新文件；复用 `PaperChoiceChip`（扩展 `role`）与 `inkDissolve` |
| `ExpertRule` L22 | 新增 `CLARIFY`，加入 `all` 与 `DEFAULT_SET`；新增 `withClarifyDefaults(raw)` |
| `ExpertSeeds` L4 | 五条内置专家的 `rules` 按 §4.1.1 显式写出 |
| `ExpertDetailPage` L186 | 「规则」区新增第五行 `RuleRow`，内置专家只读 |
| `DatabaseMigrations` L305 | `MIGRATION_11_12` 中创建 `clarifications` 并回填 `experts.rules` |
| `BackupService` 专家恢复 | 恢复时对 `rules` 调用 `ExpertRule.withClarifyDefaults()` |
| `ChatUiState` | 新增 `clarifyPhase` / `pendingClarification` / `clarifyAnswers` / `clarifyNotice` / `clarificationRecords` |
| `SettingsStore` | 新增五个字段与 `saveClarify()` |
| `SettingsPage` L525「对话」区 | 四个控件 |
| `SystemPromptBuilder` | 不修改；澄清提示词独立 |
| `PaperChatDatabase` | version 12，注册 `ClarificationEntity` 与 DAO |
| `DatabaseMigrations` | 新增 `MIGRATION_11_12` |
| `BackupCodec` | `FORMAT_VERSION = 2`，校验接受 `1..2` |
| `BackupModels` | `BackupData.clarifications` |
| `UsageKind` / `UsageStatsPage` | `CLARIFY` 与筛选项 |
| `ChatDao.searchConversations()` L15 | 追加 `EXISTS` 匹配 `clarifications.answersText` |
| `ChatDao.findBranchTargets()` L87 | 追加 `UNION` 分支，过滤 `status = 'ANSWERED'` 与 `messageId IS NOT NULL` |
| `ConversationRepository.getBranchTargets()` L54 | 不改逻辑；UNION 结果沿用现有去重与排序 |
| `ConversationMarkdown` | 导出澄清记录 |
| `PaperForm.PaperChoiceChip` | 增加 `role` 参数以支持多选 |

## 20. 实施记录

| 提交 | 状态 | 内容 |
| --- | --- | --- |
| `feat: 增加澄清判定与问题协议` | `[x]` | `ExpertRule.CLARIFY`、内置种子、Room v12 与迁移回填、备份恢复补齐、`ClarificationEntity/Dao`、`ClarifyProtocol`、判定提示词与设置项、`performClarifyAnalyze()` |
| `feat: 增加澄清卡片与作答流程` | `[x]` | 卡片、状态机、`performSend` 抽取、回显提示、无障碍 |
| `feat: 澄清记录持久化与统计备份` | `[x]` | 记录回看、`answersText`、统计、备份 v2、Markdown 导出 |
| `feat: 全文搜索覆盖澄清答案` | `[x]` | 会话搜索与分支定位 |

验证记录：

- 全量单元测试与 `:app:assembleDebug` 通过。
- 模拟器全量 `connectedDebugAndroidTest` 通过：156 项，0 失败；覆盖 `ClarifyProtocol`、卡片 tab / 一题一屏 / 状态栏取消 / 记录回看、判定状态机、专家澄清规则、Room 1→12 迁移、备份 v1/v2 与澄清 ID 映射、使用统计计数、DAO 搜索与分支定位。
- 未执行：§15.6 真机验收与真实模型请求验收（当前环境只有模拟器）。
- 后续修订：移除卡片整卡上滑取消（与消息流纵向滚动冲突，导致误触消失），取消统一由输入栏状态条承担；`ClarificationCardTest` 同步移除上滑用例。卡片出现时改为按插入前的滚动位置判断是否自动跟随。

### 20.1 2026-11-17 交互审查修订

| 提交 | 内容 |
| --- | --- |
| `fix: 澄清卡片自动滚入并移除上滑取消` | 按插入前的位置自动跟随；取消只保留状态条入口 |
| `fix: 澄清期间禁止引用与推荐问题聚焦输入栏` | 避免未挂载 `FocusRequester` 崩溃；屏蔽隐藏输入写入 |
| `fix: 恢复待澄清卡片并清理游离记录` | 打开会话恢复最近 AWAITING；更早记录标记 `DISMISSED` |
| `fix: 澄清期间返回键取消卡片` | ANALYZING / AWAITING 返回即取消；SUBMITTING 拦截 |
| `fix: 澄清卡片高度不再随题目内容跳动` | 预组合全部题页按最高页固定高度；离屏页移出语义树 |
| `fix: 加固澄清提交与取消的异常路径` | 落库失败恢复卡片；绑定并入消息事务；取消竞态清理 |
| `fix: 澄清期间统一禁用会破坏状态的消息区操作` | 引用 / 编辑 / 重写 / 分支 / 压缩 / 胶囊 / 顶栏选择器 |
| `fix: 改善澄清自定义答案的键盘与长度提示` | 键盘弹出滚入操作行；1000 字上限与计数 |
| `fix: 补齐澄清卡片的无障碍与动效细节` | `liveRegion`、checkbox 语义、MotionScale、回收后不重播 |
| `fix: 澄清时隐藏空会话推荐并展示原始问题` | 空态推荐隐藏；卡片显示原文；失败时滚到错误条 |
| `fix: 澄清最后一题有答案时按钮显示提交` | 区分「继续 / 提交 / 直接回答」 |

2026-11-17 验证：

- `:app:testDebugUnitTest` 通过。
- 模拟器全量 `connectedDebugAndroidTest`：167 项，0 失败；其中 `ChatViewModelTest` 29 项、`ClarificationCardTest` 13 项、`ChatHeaderTest` 6 项、`MessageItemTest` 7 项。
- 仍未执行真机验收与真实模型请求验收。
