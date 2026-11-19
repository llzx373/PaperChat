# R-08 使用成本估算 需求文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.1 |
| 日期 | 2026-11-19 |
| 状态 | `[x]` 已交付（开发版） |
| 路线图 | [R-08](../ROADMAP.md) |
| 阶段 | 中期 |
| 依赖 | 备份格式升级 |
| 影响面 | `SettingsStore` / `BackupSettings`、`UsageStatsPage`、`ContextUsageView`、`MessageItem.AssistantUsageLine` |

## 1. 背景与问题

使用统计已经记录每次请求的供应商、模型、输入 / 输出 Token 与用途，但没有价格，用户只知道「用了多少」，不知道「花了多少」。产品采用 BYOK，费用是用户最实际的反馈之一。

成本估算是本地派生值：不改写用量记录，只按用户维护的单价计算并展示。

## 2. 目标与非目标

### 2.1 目标

- 为模型维护本地单价（输入 / 输出，每百万 Token，币种）。
- 在统计页、模型分布、上下文用量弹窗与单条回答上显示估算成本。
- 明确标注「估算」，缺失 Token 或单价时不按 0 处理。
- 单价随备份导出与恢复。

### 2.2 非目标

- 不做联网价格、汇率换算、账单对账、预算告警、订阅管理。
- 不修改 `UsageRecordEntity`，不记录每次请求的实际计费。
- 不处理缓存命中价、批处理折扣、阶梯价、按图片 / 音频计费等复杂计费。
- 不把成本写入 Markdown 导出或会话内容。
- 不自动从供应商拉取价格。

## 3. 用户场景

1. 设置 DeepSeek 输入 ¥2 / 百万、输出 ¥8 / 百万，统计页看到本月约 ¥3.42。
2. 某条长回答底部显示「1.2k tokens · ≈¥0.004」。
3. 切换到未设置单价的模型，统计显示「未设置单价」，而不是 ¥0。
4. 换机恢复备份，单价表还在。

## 4. 功能需求

### FR-R08-01 单价模型

新增 `@Serializable data class ModelPrice`：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `providerName` | String | 使用记录中的供应商名称快照 |
| `modelApiName` | String | 使用记录中的模型 API 名 |
| `inputPerMillion` | Double | 每百万输入 Token 单价，≥ 0 |
| `outputPerMillion` | Double | 每百万输出 Token 单价，≥ 0 |
| `currency` | String | `CNY` / `USD` |
| `updatedAt` | Long | 毫秒时间戳 |

- 匹配键：`(providerName, modelApiName)`，与 `UsageRecordEntity` 的冗余快照一致；供应商改名后历史记录仍用旧快照匹配，新记录需要新增价格。文档与设置页需说明这一点。
- 不按 `providerId` / `modelId` 匹配，避免删除模型、恢复备份换 ID 后价格失效。
- 存储在 `SettingsStore`：key `model_prices`，JSON 数组，`ignoreUnknownKeys = true`；读取时字段归一化（负数归 0，币种非法回退 `CNY`，空白键丢弃）。
- 不新增 Room 表。

### FR-R08-02 价格编辑页

- 新增 `PaperPage.ModelPrices`，从使用统计页右上角「单价」文字按钮进入。
- 页面结构：`PaperTopBar`（返回、标题「单价」、副标题「本地估算，不作为账单依据」）。
- 列表数据来源：
  - 当前所有供应商下的全部模型（含禁用、隐藏、不可用），显示供应商名 + 模型名。
  - 使用记录中出现过但已删除的 `(providerName, modelApiName)`，标注「历史模型」。
- 每行：
  - 模型名、供应商名；当前单价摘要「输入 ¥2 / 输出 ¥8 / 百万 Token」或「未设置」。
  - 点击展开编辑：输入单价、输出单价（支持小数，最多 6 位）、币种切换（CNY / USD）、保存 / 清除。
  - 输入为空视为未设置；0 是合法价格（显示「免费」）。
- 保存后立即重算页面与统计；不做联网校验。
- 页面顶部提示：「单价只保存在本机；修改后会重新计算全部历史估算，不改变真实账单。」
- 搜索：按供应商 / 模型名过滤（可选，模型多时显示）。

### FR-R08-03 成本计算

纯函数（建议 `data/usage/CostCalculator.kt`）：

```text
cost = inputTokens / 1_000_000 * inputPerMillion
     + outputTokens / 1_000_000 * outputPerMillion
```

- `inputTokens` / `outputTokens` 为空时不计算该条，计入「未回报」；缺失一个时该条整体不估算，不用 0 补齐。
- 未设置单价 → 该条计入「未设置单价」，不计算。
- `totalTokens` 不参与计算，避免缓存 / 推理 Token 口径混淆。
- 浮点使用 `Double`；展示前按币种格式化，不写回数据库。
- 同一聚合中可能出现 CNY 与 USD：分别汇总，不混加；UI 显示两行（如「≈ ¥3.42」「≈ $0.48」）。
- 价格按当前设置重算全部历史；不缓存计算结果。

### FR-R08-04 展示位置

1. **使用统计页汇总区**：在现有 2×2 网格下方增加一行「估算成本」：
   - 有价格：按币种显示金额。
   - 部分未设置：金额后追加「· N 次未设置单价」。
   - 全部未设置：显示「未设置单价」+「去设置」入口。
   - 全部未回报：显示「用量未回报」。
2. **模型分布列表**：每个模型行在 Token 数后追加估算金额；未设置单价时显示「未设置单价」。
3. **上下文与用量弹窗**：本会话累计用量下方增加「本会话估算成本」一行；规则同上。
4. **单条回答用量行**：已有「N tokens · 速度」后追加 ` · ≈¥0.004`，仅当价格与 Token 都存在；未设置时不显示，避免噪声。
5. **金额格式**：
   - 绝对值 < 0.01：4 位小数（`¥0.0012`）。
   - 0.01 ≤ 值 < 100：2 位小数（`¥3.42`）。
   - ≥ 100：2 位小数 + 千分位（`¥1,234.56`）。
   - 0：显示 `¥0`。
   - USD 符号 `$`，CNY 符号 `¥`。
- 所有金额前加「≈」，不得显示为精确账单。

### FR-R08-05 备份与恢复

- `BackupSettings` 增加 `modelPricesJson: String = "[]"`；备份格式提升到下一版本（基线 v2；与同批需求共用一次提升）。
- 导出：读取 `SettingsStore` 当前价格列表，序列化为 JSON 字符串。
- 恢复：
  - REPLACE：用备份值替换本地价格。
  - MERGE：以本地现有价格优先，只补充备份中本地不存在的键；不覆盖用户已设置的单价。
- JSON 非法时：单条丢弃并保留其余；整体非法则视为空列表，不阻断恢复。
- 不包含任何 Key；价格是用户输入，不是密钥。

### FR-R08-06 边界

- 模型改名 / 供应商改名：历史价格不自动迁移；页面出现旧键与新键两行，用户可手动清除旧行。
- 删除模型：价格行保留为「历史模型」，可手动清除。
- 恢复备份后模型 ID 变化不影响价格匹配（按名称）。
- 同一模型在不同供应商下同名：按 `providerName + modelApiName` 区分，不合并。
- 免费模型：单价 0 / 0 显示「免费」，不是「未设置」。

## 5. 交互与视觉

- 价格编辑页沿用设置页的 `LabeledRow` / 输入框 / 自动保存指示；金额输入使用数字键盘，允许小数点。
- 「未设置」使用 `inkTertiary`；估算金额使用 `inkSecondary`，不使用绿色 / 红色强调。
- 不使用图表、环形进度或预算条。
- 统计页汇总成本行与现有网格同一视觉层级，不新增卡片。
- 上下文弹窗中的成本行放在用量明细之后、压缩入口之前。

## 6. 状态与并发

- 单价保存防抖 350ms（与设置页一致），失败提示「单价保存失败」并保留编辑值。
- 统计重算在 `Dispatchers.Default`；大量记录（>100,000 条）时异步计算并显示「重新计算中…」，不阻塞滚动。
- 修改价格不触发新的网络请求，不修改用量记录。
- 恢复备份后刷新统计与上下文弹窗的派生值。

## 7. 数据、隐私与权限

- 不新增权限、无网络请求、无第三方 SDK。
- 价格只存本机与备份；不发送给供应商。
- 日志不记录价格数值与金额。
- 金额是估算，不是账单；UI 与文档都必须明确。

## 8. 性能与无障碍

- 100,000 条用量记录的成本重算在 200ms 内；超过时使用后台协程。
- 金额文本支持 `liveRegion` 更新，避免统计页每次刷新都朗读全部数字。
- TalkBack：单价输入有标签与单位说明；「未设置单价」可朗读；金额符号可朗读为「约人民币」/「约美元」。
- 字体 200% 时金额与单价不截断，表格行可换行。

## 9. 测试计划

| 类型 | 覆盖 |
| --- | --- |
| JVM 单测 | 计算公式、空 Token、缺失单价、零价、混合币种、四档格式、历史模型匹配、改名不迁移 |
| 备份测试 | 新格式往返、MERGE 本地优先、REPLACE 替换、非法 JSON 容错、空列表 |
| Compose 仪器测试 | 价格编辑保存 / 清除、统计页金额与未设置状态、上下文弹窗成本、单条回答金额 |
| 手动 | 深色、字体 200%、100k 记录重算、币种切换、恢复备份后价格匹配 |
| 回归 | 使用统计原有 Token / 请求数 / 热力图 / 清除统计不受影响 |

## 10. 验收标准

- [x] 可为任意当前或历史模型设置输入 / 输出单价与币种。
- [x] 统计页、模型列表、上下文弹窗、单条回答显示估算金额；无单价 / 无 Token 时不显示 0。
- [x] 混合币种分别汇总，不混加。
- [x] 修改单价后历史估算立即重算，并明确标注「估算」。
- [x] 备份新格式往返后价格保留；MERGE 不覆盖本地价格。
- [x] 无 Room 变更、无网络请求、无新增权限。
- [x] 单测覆盖所有公式与格式分支（字体 200% 与 TalkBack 手动验收留待设备侧执行）。

## 10.1 实施记录（开发版）

| 项 | 落地位置 |
| --- | --- |
| 单价模型与存储 | `data/settings/ModelPrice.kt`（`ModelPrice` / `PriceCurrency` / `PriceInput` / `ModelPrices`）；`SettingsStore.modelPricesFlow` / `saveModelPrice` / `clearModelPrice`，key `model_prices` |
| 纯函数计算 | `data/usage/CostCalculator.kt`（`CostLine` / `CostSummary` / 公式 / 格式 / 汇总文案） |
| 成本聚合 SQL | `UsageDao.observeCostRows` / `observeConversationCost` / `observeUsageModelKeys`（只累加 Token 完整的记录，Kotlin 侧只做线性计算） |
| 价格编辑页 | `feature/usage/ModelPricesViewModel.kt` + `ModelPricesPage.kt`；`PaperPage.ModelPrices`，统计页右上角「单价」进入，350ms 防抖 |
| 展示 | `UsageStatsPage`（汇总行 + 模型行）、`ContextUsageView`（本会话估算成本）、`MessageItem.AssistantUsageLine`（单条金额） |
| 备份 | `BackupSettings.modelPricesJson`、`BackupCodec.FORMAT_VERSION = 5`、`SettingsStore.exportBackup` / `restoreBackup`（REPLACE 替换、MERGE 本地优先） |
| 测试 | JVM：`CostCalculatorTest`、`ModelPricesTest`、`ModelPricesBackupTest`；仪器（已编译、未运行）：`ModelPricesPageTest`、`UsageStatsCostTest`、`ContextUsageCostTest`、`MessageCostLineTest` |

已知未覆盖：缓存命中价 / 推理 Token 单独计费按要求不在范围内；字体 200% 与 TalkBack 的手动验收需要在设备上执行。

## 11. 风险与未决问题

| 风险 | 说明 | 处置 |
| --- | --- | --- |
| 价格匹配不稳定 | 供应商改名后历史与新增记录使用不同名称 | UI 显示两行并说明；不自动迁移 |
| 币种混合 | 用户为不同模型设置不同币种 | 分别汇总；不提供汇率 |
| 计费复杂度 | 缓存价、推理价、阶梯价无法覆盖 | 明确「仅输入 / 输出线性估算」，不声称准确 |
| 大记录量 | 每次打开统计都重算 | 纯函数 + 后台计算；后续可加内存缓存，但需随价格变更失效 |
| 恢复策略 | MERGE 时本地优先可能让用户误以为备份价格丢失 | 恢复结果提示「N 条价格已保留本地设置」 |

## 12. 文档同步

- 交付时更新 `FEATURES.md`（使用统计）、`USER-GUIDE.md`（单价设置与估算口径）、`PRD-and-Design.md`（FR-USAGE 新条目、备份字段）、`PRIVACY.md`（价格仅本机）。
- 更新 `ROADMAP.md` 与本文档状态；与 R-02 / R-06 同批交付时统一提升备份格式。
