# 搜索 FTS 可行性验证（0.4.0-21）

## 结论

**不实施 FTS 索引，保留当前 SQL LIKE 搜索。**

- Android 平台 SQLite（Android 17 / API 37，SQLite 3.50.6）没有编译 FTS5，`trigram` 分词器不可用。
- FTS4 的 `unicode61` / `simple` 分词器把连续中文当作单个 token，2～3 字子串查询全部 0 命中，只有整句匹配才命中。
- 唯一可行路径是应用层把中文切成 bigram 后写入 FTS4。实测 2 字召回与 LIKE 完全一致，但需要新增 FTS 表、应用层双写与迁移回填，单字查询仍需 LIKE 兜底。
- 当前数据量下收益不足：2 万条消息的真实搜索 SQL 命中时 25ms、无命中 44ms，搜索入口本身有 250ms 防抖；bigram FTS 只能把查询降到 1ms 级。

## 验证环境

| 项 | 值 |
| --- | --- |
| 设备 | Xiaomi 25053RP5CC，Android 17（API 37） |
| SQLite | 3.50.6（`sqlite_version()`） |
| Room | 2.8.5，数据库 v12 |
| 方法 | 临时 instrumentation 测试，直接使用 `SQLiteDatabase.create(null)` 内存库 |

测试代码为一次性 spike，验证后已删除；本文保留可复现的 SQL 语义与结果。

## 能力探测

| 能力 | 结果 |
| --- | --- |
| FTS3 | 可用 |
| FTS4 + unicode61 | 可用 |
| FTS4 + simple | 可用 |
| FTS5 | 不可用：`no such module: fts5` |
| FTS5 trigram | 不可用：同上 |
| FTS5 porter | 不可用：同上 |

## 中文分词

样本：「医生建议避免深蹲」「上下文预算与裁剪提示」「PaperChat 搜索测试」。

| 表 | `医生` | `深蹲` | `避免深蹲` | `上下文` | `PaperChat` | 整句 |
| --- | --- | --- | --- | --- | --- | --- |
| FTS4 unicode61 | 0 | 0 | 0 | 0 | 1 | 1 |
| FTS4 simple | 0 | 0 | 0 | 0 | 1 | 1 |
| FTS4 + 应用层 bigram | 1 | 1 | 见下 | 见下 | 见下 | - |

连续中文在 unicode61 / simple 下是单个 token，子串查询无法命中；英文按空格与大小写归一后正常。

## bigram 组合语法

文档 bigram 化后为 `医生 生建 建议 议避 避免 免深 深蹲`，查询 `避免 免深 深蹲`。

| 语法 | 结果 |
| --- | --- |
| `"避免"` | 1 |
| `避免 免深 深蹲`（空格，implicit AND） | 1 |
| `避免 AND 免深 AND 深蹲` | 0 |
| `"避免" AND "免深" AND "深蹲"` | 0 |
| `"避免" OR "深蹲"` | 1 |
| `+避免 +免深 +深蹲` | 1 |

显式 `AND` 不生效，推断 Android 的 FTS4 未启用 enhanced query syntax（`SQLITE_ENABLE_FTS3_PARENTHESIS`）；空格分隔的 implicit AND 可用，bigram 组合查询有可行语法。

bigram 的边界：

- 单字查询 `医` 0 命中，需要 LIKE 兜底或额外 unigram 索引。
- 标点会被过滤，可能产生跨词 bigram（如 `生建`），召回比 LIKE 略宽。
- 英文会被切成字符 bigram，丢失词边界；与 LIKE 子串语义接近，但索引量增大。

## 性能

数据：20,000 条消息，500 个会话，50 条澄清答案，每条消息约 5 个短语。

| 场景 | 耗时 |
| --- | --- |
| 单表 `LIKE '%深蹲%'` | 7ms |
| FTS4 bigram 2 字 MATCH | <1ms |
| 真实会话搜索 SQL（命中） | 25ms |
| 真实会话搜索 SQL（无命中） | 44ms |
| 分支目标查询 | 8–9ms |
| 写入 2 万条 + bigram 双写 | 667ms（单事务） |
| 数据库大小（消息 + bigram 索引） | 3440 页 × 4096 ≈ 14MB |

搜索入口有 250ms 防抖（`CONVERSATION_SEARCH_DEBOUNCE_MS`），当前耗时不会造成输入卡顿。数据量到 10 万条时 LIKE 才可能进入 100ms 级。

## 后续建议

1. 保留 LIKE；把「搜索 FTS 索引」从后续候选移除，避免重复评估。
2. 感知收益更大的低风险项是「搜索结果摘要」：在结果项显示命中消息片段，不需要改索引。
3. 若未来数据量显著增长，先做低成本 SQL 优化（把 `DISTINCT + LEFT JOIN` 改为 `EXISTS` 子查询），再考虑 bigram FTS。
4. 若恢复 FTS 评估，需要覆盖 API 35 / 36 的 SQLite 版本差异；FTS5 缺失预计是全平台一致，但未实测。
