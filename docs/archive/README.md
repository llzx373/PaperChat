# 历史实施文档归档

这里保存已经完成、不再随版本维护的实施计划与验证记录。归档文档只作为历史依据，**不作为当前功能说明**；当前能力以 `README.md`、`docs/FEATURES.md`、`docs/USER-GUIDE.md` 和 `docs/PRD-and-Design.md` 为准。

| 文档 | 内容 | 状态 |
| --- | --- | --- |
| [Clarify-Before-Answer-Plan.md](./Clarify-Before-Answer-Plan.md) | 先澄清后回答（`CLARIFY`）的完整设计、协议、状态机、迁移、测试与实施记录 | 已实施；真机与真实模型验收未执行，交互细节已并入当前版本 |
| [Feature-Implementation-Todo.md](./Feature-Implementation-Todo.md) | 本地备份、消息分支、Context Compact、生成参数、LaTeX 五章的实施 Todo 与验收记录 | 五章实现已完成；端到端串联验收未执行 |
| [PageTransition-InkBlur-Plan.md](./PageTransition-InkBlur-Plan.md) | 墨点模糊页面转场的实现、性能验证与后续限制 | `INK_BLUR` 保留代码但关闭入口；当前只开放「精简 + 翻页」 |
| [Fts-Spike.md](./Fts-Spike.md) | 搜索 FTS 的 SQLite 能力、中文分词、bigram 语法与 2 万条性能验证 | 已评估；结论为不实施，保留 LIKE |
| [TokenUsage-ContextRing-Plan.md](./TokenUsage-ContextRing-Plan.md) | 回答 Token / 速度、上下文圆环、会话用量弹窗与压缩入口迁移的设计与实施记录 | 已实施；Room v14，旧消息不回填 |

## 当前对应实现

- 澄清：`app/src/main/java/com/paperchat/data/clarify/`、`feature/chat/ClarificationCard.kt`、Room v12、备份格式 v2。
- 备份、分支、Compact、生成参数、LaTeX：Room v8–v10、`data/backup/`、`data/context/`、`ui/markdown/MathFormula.kt`。
- 页面转场：`ui/motion/InkPageTransition.kt` 与 `PageCoverPageTransition.kt`；运行层固定 `MotionScale.REDUCED` + `PageTransitionStyle.PAGE_COVER`。
- Token 用量与上下文圆环：`data/usage/ConversationUsage.kt`、`data/context/ContextUsage.kt`、`feature/chat/ContextUsageView.kt`、Room v14。

## 归档约定

- 新功能完成后，实施计划与一次性验收记录移入本目录，不继续修改其中内容。
- 当前功能、参数、版本与限制只更新到活跃文档，避免同一事实出现多个版本。
- 归档文档中的版本号、数据库版本和测试数量反映当时状态，可能与当前版本不同。
