# PaperChat 需求与设计文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v0.5（供应商 / 模型动态管理版） |
| 日期 | 2026-11-07 |
| 状态 | 执行中 |
| 平台 | Android |
| 应用名 | PaperChat |
| 包名 | `com.paperchat`（暂定） |
| 当前版本 | `0.4.0-18`（仅 Debug） |
| 目标版本 | `1.0.0` |
| 最低版本 | Android 15（API 35） |

状态标记约定：

- `[x]` 已完成
- `[~]` 已有实现，但需要收尾、修正或补测试
- `[ ]` 待做

---

## 0. 版本策略与本轮决策

### 0.1 版本策略

- 当前阶段**只发布 Debug 构建**：Release 签名、R8 / resource shrink、Baseline Profile 与 Macrobenchmark 已提供工程配置；未配置 `keystore.properties` 时 Release 产出未签名 APK。
- 版本名格式为 `n.n.n-x`，例如 `0.4.0-5`。
- 除非明确提出，否则**只递增 `x`**；`n.n.n` 只有在功能阶段确认完成后才递增。
- `versionCode` 每次构建递增，保持单调，避免覆盖安装失败。
- APK 命名：`PaperChat-<versionName>-<variant>.apk`。
- Release 构建继续保留空 Key 占位，但在功能完整并明确要求之前不产出正式包。

### 0.2 已确认决策

| 编号 | 决策 |
| --- | --- |
| D-15 | **放弃 Gemini**。对话协议只保留 OpenAI 兼容、OpenAI Responses、Anthropic 三种。 |
| D-16 | 搜索使用**独立的搜索提供商配置面板**；只内置 DeepSeek Search 与 Bocha，不提供自定义搜索提供商。面板内可修改端点、API Key、返回条目数、超时等。 |
| D-17 | 对话中的搜索改为**开 / 关两态**。开启后是否检索由模型自行决定，不强制搜索；移除「强制搜索」。 |
| D-18 | 开启搜索时，在系统提示中**明确注入当前时间与时区**，用于解析「今天 / 本周 / 最新」等相对时间。 |
| D-19 | 当前只发布 Debug 版本；版本号 `n.n.n-x`，默认只递增 `x`；功能完整后再评估 Release。 |
| D-20 | PRD 按「供应商 / 模型动态管理」架构重写，不再使用旧的固定档案 / Gemini 预设描述。 |
| D-21 | 先完成功能补全与测试补全，在稳定基础上再继续后续里程碑。 |
| D-22 | **专家 = 独立系统提示词 + 可选规则**。专家按会话选择并支持全局默认；规则既影响提示词追加，也决定对话页搜索 / 附件入口是否可见；未选择专家时保持旧提示词不变。内置专家只读，可复制为自定义。 |
| D-23 | 本地备份使用版本化 `.paperchat` ZIP，包含用户内容与非敏感设置，不包含任何 API Key；通过 SAF 导出 / 导入，支持预览、合并和替换恢复，不做定时备份、外部平台导入或跨设备同步。 |
| D-24 | 会话使用消息树保存分支。编辑用户消息和重写助手回答创建同级节点，不删除原消息；通过 `parentId` 与活动叶确定当前路径，请求、预览和 Markdown 导出只使用活动分支，备份保存全部节点。 |
| D-25 | 长对话使用非破坏性 Context Compact。摘要保存为锚定当前活动路径的胶囊，保留原始消息与最近原文；压缩请求不启用工具、不写普通消息，分支间不得混用摘要，失败回退普通裁剪。 |
| D-26 | 生成参数采用全局默认 + 会话覆盖。Temperature 默认 0.7，模型最大输出作为回退；只发送当前协议支持字段，不支持的参数必须省略，参数随本地备份恢复。 |

---

## 1. 产品定义

### 1.1 一句话

**把 AI 对话放回纸上。**

### 1.2 体验愿景

打开应用只有一页纸：纸面、墨迹、光。没有传统首页、卡片流和底部 Tab。

1. **纸**：暖白纸色、纸纹、桌面阴影，纸张是唯一容器。
2. **墨**：文字与回答以墨迹方式浮现，流式到达即渲染。
3. **浮现**：设置、会话列表、供应商页面都在同一张纸上以墨散方式切换。

### 1.3 目标用户

| 用户 | 需求 |
| --- | --- |
| 学生 / 研究者 | 快速查资料、读论文 PDF、整理带来源的回答 |
| 写作者 / 内容工作者 | 随手记录灵感、润色文本、生成大纲 |
| 开发者 | 代码问答、报错分析、技术资料检索 |
| 泛知识用户 | 把截图、文档丢进来直接问 |

### 1.4 核心场景

1. 打开即问：从点击图标到开始输入不超过 3 秒。
2. 带搜索的研究型问答：需要最新信息时自动检索，回答标注来源。
3. 文档问答：上传 PDF / 截图 / Word，让 AI 阅读并回答。
4. 长回答阅读：代码、表格、图片混排，滚动不卡顿。
5. 回看与整理：按会话查找历史，复制、导出 Markdown。

### 1.5 非目标

v1.0 明确不做：

- Gemini 协议与 Gemini 预设。
- 自定义搜索提供商（Tavily、Brave、Serper、Exa、SearXNG 等不进 v1.0，也不开放自定义入口）。
- 语音输入、语音朗读。
- 数学公式渲染。
- 跨设备同步、定时自动备份与 ChatGPT / Claude 等外部平台导入。
- 任何对外分享能力。
- 云端账号、团队协作、插件市场、自定义 Agent 编排。
- iOS / 桌面端。
- 应用商店上架与商业化。

保留但不作为默认：OpenAI、Anthropic 等海外服务商作为可选配置；Ollama / LM Studio 本地模型已支持（0.4.0-6）。

**关于 Key**：产品采用 BYOK。唯一例外是 Debug 构建可从仓库根目录 `.env` 注入 `DEEPSEEK_API_KEY`、`BOCHA_API_KEY`、`SILICONFLOW_API_KEY`，便于本地联调。Release 构建不内置任何 Key。

---

## 2. 设计原则

1. **纸是唯一的容器。** 不用卡片堆叠、底部导航、悬浮按钮。
2. **浮现，而非弹出。** 新内容必须有出现方向和生长过程。
3. **墨有层次。** 用字重、字色、留白、细分隔线表达层级，少用边框和投影。
4. **魔法解释状态。** 每个动效都要回答「现在发生了什么」。
5. **阅读优先。** 中文行高、段落间距、对比度、字号缩放优先于视觉炫技。
6. **安静。** 没有红点、营销弹窗、打断式引导。

---

## 3. 功能需求与状态

### 3.1 功能全景

| 模块 | 功能 | 优先级 | 状态 |
| --- | --- | --- | --- |
| 对话 | 流式对话、停止、重新生成、复制 | P0 | `[x]` |
| 对话 | 多轮上下文 | P0 | `[x]` 基础实现 |
| 对话 | 非破坏性消息分支、同级切换与活动路径 | P0 | `[x]` |
| 对话 | 上下文预算与裁剪提示 | P0 | `[x]` |
| 对话 | 自动 / 手动 Context Compact 与摘要胶囊 | P0 | `[x]` |
| 对话 | 全局 / 会话级生成参数与推理控制 | P0 | `[x]` |
| 对话 | 先澄清后回答（判定 / 多 tab 作答卡片 / 跳过 / 降级） | P1 | `[x]` |
| 对话 | 消息错误态与重试 / 继续生成 | P0 | `[x]` |
| 对话 | 引用到输入框、编辑重发 | P1 | `[x]` |
| 渲染 | 基础 Markdown（标题/列表/引用/代码/链接/图片） | P0 | `[x]` |
| 渲染 | 表格、代码块复制 | P0 | `[x]` |
| 渲染 | 任务列表、脚注样式 | P1 | `[ ]` |
| 渲染 | 代码语法高亮 | P1 | `[ ]` |
| 渲染 | 数学公式 | P2 | 后续 |
| 输入 | 多行文字、粘贴 | P0 | `[x]` |
| 输入 | 图片（相册 / 相机） | P0 | `[x]` |
| 输入 | PDF / Word / 文本文件 | P0 | `[x]` |
| 输入 | 语音输入 | P2 | 后续 |
| 搜索 | DeepSeek Search（默认） | P0 | `[x]` |
| 搜索 | Bocha 博查 | P0 | `[x]` |
| 搜索 | 返回条目数设置（3–10） | P0 | `[x]` |
| 搜索 | 搜索开 / 关两态 | P0 | `[x]` |
| 搜索 | 搜索提供商独立配置面板 | P0 | `[x]` |
| 搜索 | 当前时间与时区注入 | P0 | `[x]` |
| 搜索 | 引用上标与来源列表 | P0 | `[x]` |
| 搜索 | DeepSeek Fetch 正文抓取 | P0 | `[x]` |
| 搜索 | 测试搜索 | P1 | `[x]` |
| 服务商 | 动态供应商列表、新增、删除、设默认 | P0 | `[x]` |
| 服务商 | 启用 / 禁用供应商 | P0 | `[x]` |
| 服务商 | OpenAI 兼容 / OpenAI Responses / Anthropic | P0 | `[x]` |
| 服务商 | DeepSeek 锁定预设（Responses API） | P0 | `[x]` |
| 服务商 | SiliconFlow 预置 | P0 | `[x]` |
| 服务商 | 模型自动拉取与能力预设 | P0 | `[x]` |
| 服务商 | 模型启用 / 默认 / 编辑 / 隐藏 / 自定义 | P0 | `[x]` |
| 服务商 | 连接测试 | P0 | `[x]` |
| 服务商 | Ollama / LM Studio 预设 | P0 | `[x]` |
| 服务商 | 允许 HTTP、跳过 HTTPS 校验 | P0 | `[x]` |
| 会话 | 会话列表、新建、选择、删除 | P0 | `[x]` |
| 会话 | 重命名、预览摘要、置顶 | P0 | `[x]` |
| 会话 | 全文搜索 | P1 | `[x]`（LIKE；覆盖消息与澄清答案，FTS 索引后续优化） |
| 会话 | 导出 Markdown | P1 | `[x]` |
| 会话 | 清空全部会话 | P0 | `[x]` |
| 设置 | 搜索设置 | P0 | `[x]` |
| 设置 | 外观（纸张背景 / 深色 / 字号） | P0 | `[x]` |
| 设置 | 对话（上下文预算 / 自动标题 / 保持键盘 / 流式开关） | P0 | `[x]` |
| 设置 | 数据清理、隐私说明、关于 | P0 | `[x]` |
| 数据 | Room 本地持久化 | P0 | `[x]` |
| 数据 | `.paperchat` 备份、预览、合并 / 替换恢复 | P0 | `[x]` |
| 数据 | Keystore 加密存储 | P0 | `[x]` |
| 系统 | 首次启动引导、无 Key 引导 | P0 | `[x]` |
| 系统 | AI 生成内容标识、首次搜索提示 | P0 | `[x]` |
| 系统 | 分享 | 不做 | — |
| 分发 | Debug APK 构建 | P0 | `[x]` |
| 分发 | Release 签名 / GitHub Releases | P1 | `[~]` 工程配置已加，需 secrets 与 remote |

### 3.2 对话

#### FR-CHAT-01 发送与流式接收 `[x]`

- 输入框支持多行自适应，发送后清空并保持键盘。
- 助手回复以 SSE 流式接收，文字到达即渲染。
- 生成过程中发送按钮变为「停止」；停止后保留已生成内容，状态标记为已停止。
- 支持重新生成最后一条 / 指定助手消息。

**验收：**

- 首字显示延迟 ≤ 网络首包 + 300ms。
- 停止操作 200ms 内生效，已接收内容不丢失。
- 断网时 5 秒内进入错误态，已接收内容保留。

#### FR-CHAT-02 多轮上下文 `[~]`

- `[x]` 已引入 `TokenEstimator`，默认预算 128k tokens；其他模型预算 = min(模型窗口 × 80%, 128k)。
- `[x]` 从最新消息向前保留；system prompt 与工具定义始终保留；最少保留最近 2 轮（4 条）。
- `[x]` 被裁剪时在消息流顶部显示「已省略较早的 N 条消息」。
- `[x]` 上下文超限时自动裁剪并重试一次；仍失败时提示新建会话或缩短问题。

#### FR-CHAT-09 Context Compact `[x]`

- 发送前估算超预算且自动压缩开启时，先调用当前或专用模型生成摘要；也可在消息流顶部手动压缩。
- 摘要胶囊记录会话、起止消息、摘要、源消息数、模型、提示词版本与时间；原始消息及后续分支不删除。
- 压缩候选不以用户消息结尾；小历史无法按最近条数截取时回退完整问答前缀，最近保留条数可在 0–20 间配置，默认 8。
- 请求仅采用当前活动路径锚点最深的有效胶囊；摘要与最近原文逐字发送，摘要自身 token 纳入预算。
- 压缩请求不声明搜索工具，不写普通 user / assistant 消息；失败或停止时不写胶囊，并回退普通裁剪与超限重试。
- 消息流在锚点显示胶囊，可展开、重压缩和删除；重压缩先保存新摘要再删除旧摘要，删除摘要不影响原文。
- 备份保存全部胶囊及 ID 映射；无胶囊的旧备份按未压缩历史恢复。

#### FR-CHAT-10 先澄清后回答 `[x]`

- 发送前执行独立、轻量的澄清判定；专家关闭「澄清规则」或全局模式关闭时不发判定请求。
- 判定失败、超时 8s、JSON 非法、0 个有效问题或 `needClarification=false` 时静默降级为直接回答。
- 需要澄清时在消息流末尾显示内联卡片：多 tab、一题一屏、题号与已答 `✓`、`已回答 x/N`、判定原因与原始问题、选项 / 多选 / 自定义输入；支持上一步、继续、提交、跳过与取消。
- 卡片高度按最高题页固定；自定义答案上限 1000 字并显示计数；非当前题页从语义树移除。
- AWAITING 期间按返回键取消并恢复原文；进程回收或重新打开会话时恢复最近的 AWAITING 卡片，更早记录标记为 `DISMISSED`。
- AWAITING 期间禁用会改变消息状态的操作（引用 / 编辑 / 重写 / 分支 / 压缩 / 胶囊 / 顶栏选择器），复制仍可用。
- 作答后以 `<clarification>` 块并入该条用户消息的请求文本，不写入消息正文；用户消息、编辑重发与分支语义保持不变。
- 有澄清块时在系统提示末尾追加一句回显要求，专家提示词本身不被改写。
- 卡片高度与题数无关；10 题与 1 题占用一致，tab 行在超过 5 题时横向滚动。
- 作答后的用户消息底部显示可折叠「澄清记录 · N 问」，记录随会话持久化并随备份恢复；Markdown 导出附带引用块。
- 判定请求计入使用统计的「澄清」用途；统计页显示作答 / 跳过计数与跳过率。
- 全文搜索同时匹配 `clarifications.answersText`（仅 `ANSWERED`）；从搜索结果进入时激活澄清所属用户消息所在分支，`SKIPPED` / `DISMISSED` 不产生命中。
- 设置页控制强度（关闭 / 智能判断 / 每轮必问、5–10 题上限、判定模型、提示词）；专家规则控制许可。

#### FR-CHAT-03 消息操作 `[x]`

- 复制（纯文本 Markdown）`[x]`
- 重新生成（仅助手消息）`[x]`
- 引用（把消息作为引用片段加入输入框）`[x]`
- 编辑并重新发送（仅用户消息）`[x]`
- 长按消息触发浮动工具条与触感反馈 `[x]`（用户消息长按；助手消息使用底部操作条）

#### FR-CHAT-08 非破坏性消息分支 `[x]`

- `messages.parentId` 表示父消息，`conversations.activeLeafMessageId` 表示当前活动叶；活动路径由叶向父回溯，空会话的活动叶为空。
- 普通发送追加到当前活动叶；重写以原助手父节点创建同级助手；编辑以原用户父节点创建同级用户并复制附件引用，不修改或删除旧分支。
- 同级分支显示「当前 / 总数」与前后按钮；切换时选择目标分支最近后代，流式期间禁止切换。
- 请求历史、上下文预算、会话预览、引用和附件展示只使用活动路径；继续生成不创建新节点。
- 全文搜索覆盖全部节点，打开搜索结果时激活命中消息所在分支；Markdown 默认导出活动路径。
- `.paperchat` 备份保存全部节点及活动叶；旧版线性备份恢复时按原顺序补齐父子链。

#### FR-CHAT-04 自动滚动 `[~]`

- 用户停留在底部时，新内容自动跟随 `[x]`
- 用户上滑超过一屏后停止跟随 `[x]`
- `[x]` 右下角「回到最新」按钮 + 新内容计数；点击后平滑回到底部并恢复跟随。

#### FR-CHAT-05 搜索开关 `[x]`

输入栏附件按钮旁的搜索图标只有两种状态：

| 状态 | 行为 |
| --- | --- |
| 搜索开 | 向模型声明 `web_search` 工具，由模型自行决定是否检索；不设置 `tool_choice: required` |
| 搜索关 | 不提供搜索工具，模型直接回答 |

- 新会话的默认状态由设置决定。
- 会话级记忆最后选择。
- `[x]` 已移除 `FORCE`（强制搜索）模式；历史 `FORCE` 值按「搜索开」处理。
- 长按图标打开搜索提供商与返回条目数快捷菜单。

#### FR-CHAT-06 搜索时间注入 `[x]`

搜索开启时，系统提示必须注入：

```text
当前时间：2026-11-07 15:30
时区：Asia/Shanghai（UTC+08:00）
```

并在提示中说明：

- 涉及「今天 / 昨天 / 本周 / 最近 / 最新」等相对时间时，以注入时间为准。
- 生成搜索查询时，把相对时间转换为明确日期。

搜索关闭时不强制注入，但模型仍可基于自身知识回答。

#### FR-CHAT-07 错误处理 `[~]`

| 场景 | 行为 | 状态 |
| --- | --- | --- |
| 无网络 | 「网络不可用 · 重试」 | `[~]` 有重试动作，无网络状态检测 |
| 401 / 403 | 「密钥无效，去检查设置」+ 跳转按钮 | `[x]` 错误条提供「去设置」 |
| 402 | 「账户余额不足，请前往服务商充值」 | `[x]` 文案 + 重试 |
| 429 | 「请求过于频繁，稍后再试」 | `[x]` 文案 + 重试 |
| 5xx | 「服务暂时不可用 · 重试」 | `[x]` 错误条提供「重试」 |
| 流式中断 | 保留已接收内容，底部显示「继续生成」 | `[x]` |
| 上下文超限 | 自动裁剪后重试一次；仍失败则提示新建会话 | `[x]` |
| 内容安全拦截 | 显示服务商给出的原因，提供修改后重试 | `[~]` 透传错误 |
| 本地模型连接失败 | 提示检查地址、Ollama 监听、HTTP/证书选项 | `[x]` |

#### FR-EXPERT-01 定义与作用范围 `[x]`

- 每个专家由名称、简介、系统提示词与规则集合组成；系统提示词是该专家的身份主体。
- 专家按会话记忆；新建会话使用设置中的默认专家。对话顶栏专家 chip 可随时切换，设置页提供管理入口。
- 内置专家只读，可「复制为自定义」；自定义专家可新建、编辑、删除，删除后相关会话回退为无专家。

#### FR-EXPERT-02 提示词合成 `[x]`

- 未选择专家：系统提示词与旧版一致（身份 + 格式 + 事实 + 附件 + 续写 + 搜索 / 时间）。
- 选择专家：系统提示词以专家原文开头，不再拼接基础身份句；按固定顺序追加已启用规则（排版、事实、附件），续写指令在续写时始终追加，搜索规则仅在会话搜索开启且模型支持工具时追加。
- 规则全部关闭且非续写时，系统消息严格等于专家原文。

#### FR-EXPERT-03 规则与功能门控 `[x]`

| 规则 | 提示词效果 | 界面 / 请求门控 |
| --- | --- | --- |
| FORMAT | 追加 Markdown 排版要求 | 无 |
| ACCURACY | 追加不编造事实与语言要求 | 无 |
| ATTACHMENTS | 追加图片 / 文档处理要求 | 关闭后隐藏附件入口，拦截草稿附件与图片校验 |
| SEARCH | 追加 `web_search` 与引用要求，并注入时间 / 时区 | 关闭后隐藏搜索入口，不声明工具，不触发搜索隐私确认 |

- 会话原有搜索开关状态不被强制改写；切回允许搜索的专家后恢复原状态。

### 3.3 输入与附件

#### FR-INPUT-01 文字 `[x]`

- 支持粘贴长文本；超过 10k 字符时提示将作为附件处理（P1）。
- 外接键盘 `Enter` 发送、`Shift+Enter` 换行；触屏使用发送按钮。
- 发送失败时保留输入内容。

#### FR-INPUT-02 图片 `[x]`

- 来源：系统相册（Photo Picker）、相机。
- 单条消息最多 4 张。
- 发送前本地压缩：长边 ≤ 1568px，JPEG 质量 85，单张 ≤ 3MB；保留原图用于本地查看。
- 发送前可预览、删除。
- 按模型 `supportsVision` 能力决定是否显示图片入口。
- 图片只允许出现在 user 消息中（按服务商限制处理）。

#### FR-INPUT-03 文档 `[x]`

| 类型 | 处理方式 |
| --- | --- |
| `.txt` / `.md` | 直接读取 UTF-8 文本 |
| `.pdf` | 优先提取文本层（PdfBox）；扫描件渲染页面为图片交给视觉模型；单次最多 10 页 |
| `.docx` | 解压读取 `word/document.xml` 提取段落文本 |
| 图片文件 | 走图片流程 |

限制：

- 单文件 ≤ 20MB。
- 提取文本 ≤ 40,000 字符，超出截断并明确提示。
- 文档内容以 `<document name="...">` 包裹后作为文本 part 发送。
- v1.0 统一使用本地文本提取，不依赖服务商原生 PDF 能力。

#### FR-INPUT-04 附件展示 `[x]`

- 输入区附件显示为小卡片（缩略图 / 文件图标 + 文件名 + 大小），可删除。
- 消息中的附件可点击预览；图片支持双指缩放与保存到相册。
- 不提供附件分享。

#### FR-INPUT-05 语音 `[ ]`

v1.0 不实现。后续版本使用系统语音输入与 TTS，不申请后台录音权限。

### 3.4 输出渲染

#### FR-RENDER-01 Markdown 支持矩阵

| 语法 | 状态 | 说明 |
| --- | --- | --- |
| 段落 / 换行 | `[x]` | 中文行高 1.7 |
| 标题 H1–H6 | `[x]` | 按层级缩放，H1/H2 使用衬线标题 |
| 粗体 / 斜体 / 删除线 | `[x]` | |
| 行内代码 | `[x]` | 纸色底 + 等宽字体 |
| 有序 / 无序列表 | `[x]` | 嵌套支持 |
| 引用块 | `[x]` | 墨线 + 淡墨底 |
| 分割线 | `[x]` | |
| 链接 | `[x]` | 仅允许 http/https |
| 图片 | `[x]` | 块级与行内图片，Coil 加载 |
| 代码块 | `[x]` | 语言标签、复制、横向滚动 |
| 代码语法高亮 | `[x]` | 自研多语言词法高亮，流式未闭合文本安全回退 |
| 表格 | `[x]` | 按内容自适应列宽、支持 GFM 对齐，超宽横向滚动，首行加粗 |
| 任务列表 | `[x]` | 只读勾选样式 |
| 脚注 `[1]` | `[x]` | 引用上标可点击定位来源 |
| 数学公式 | `[x]` | 四种常用定界符；RaTeX 原生离线渲染，行内基线对齐、块公式滚动与源码复制 |
| Mermaid 图表 | `[x]` | `mermaid` 代码块；Merman 原生 Rust 渲染 SVG，AndroidSVG 栅格化；支持 flowchart / sequence / class / state / ER / gantt / mindmap 等家族，横向滚动、复制源码、失败回退 |
| HTML 内联 | `[x]` | 常见标签映射为样式，其余按纯文本展示 |

#### FR-RENDER-02 代码块 `[x]`

- 顶部显示语言与「复制」。
- 等宽字体，横向滚动，不自动换行。
- 语法高亮待做，优先覆盖 Kotlin、Java、Python、JavaScript/TypeScript、JSON、Bash、SQL、XML/HTML、C/C++。

#### FR-RENDER-03 图片输出 `[x]`

- Markdown 图片 URL 通过 Coil 加载，支持 data URI。
- 加载中显示纸色占位块，失败显示「图片加载失败 · 打开链接」。
- 点击全屏查看：双指缩放、双击放大、保存到相册 `[x]`。

#### FR-RENDER-04 引用 `[x]`

- 回答中的 `[n]` 渲染为上标样式，点击滚动并高亮对应来源。
- 来源统一展示在回答底部。

#### FR-RENDER-05 Mermaid 图表 `[x]`

- 回答中的 `mermaid` 围栏块通过 Merman Android AAR（Rust + JNI）离线渲染为 SVG，不引入 WebView 或 JavaScript 运行时。
- SVG 使用 `resvg-safe` 管线（移除 `foreignObject`），再由 AndroidSVG 栅格化为位图，按屏幕密度缩放并支持横向滚动。
- 渲染结果按源码、主题与缩放比例缓存；失败时回退为带语言标签的源码块，并在上方提示。
- 流式输出中围栏未闭合时保持源码块显示，闭合后再切换为图表，避免反复重排。
- 深色模式向 Merman 传入 `dark` 主题；图表卡片沿用纸面内容底色。
- 已验证 flowchart、sequence、class、state、ER、pie、gantt、mindmap、timeline、journey、gitGraph、quadrantChart、xychart、sankey、requirement；其余族由 Merman 支持，失败时回退源码。
- 仅打包 `arm64-v8a` 与 `x86_64` 两个 ABI。

### 3.5 搜索与搜索提供商

#### FR-SEARCH-01 搜索提供商 `[x]`

v1.0 只内置两家，不允许新增或删除：

| 提供商 | 默认端点 | 鉴权 | 说明 |
| --- | --- | --- | --- |
| DeepSeek Search（默认） | `https://api.deepseek.com` + `/v1/tools/search` | Bearer | 默认复用锁定的 DeepSeek 对话供应商 Key；允许在搜索面板覆盖端点与 Key |
| Bocha 博查 | `https://api.bocha.cn` + `/v1/web-search` | Bearer | 独立 Key；国内访问稳定 |

**独立配置面板** `[x]`：

- 入口：设置 → 搜索服务。
- 固定列出 DeepSeek、Bocha 两项，不可新增 / 删除。
- 每项可编辑：
  - 启用 / 禁用
  - 接入端点
  - API Key
  - 返回条目数（3–10，默认 5）
  - 超时（默认 8s）
  - DeepSeek：读取网页正文开关（默认开启）、Fetch 条数（前 3）、单篇截断（4,000 字符）
  - Bocha：`freshness`（`noLimit` / `oneDay` / `oneWeek` / `oneMonth` / `oneYear`）
  - 测试搜索：固定查询，展示前 3 条结果
  - 设为默认搜索提供商
- DeepSeek 的端点 / Key 为空时，自动回退到锁定 DeepSeek 供应商的配置。
- 存储实现：`SettingsStore`（端点、条目数、超时、freshness）+ `SecretStore`（DeepSeek / Bocha Key）。当前不新增 `search_providers` 表，避免为固定两项引入额外迁移。

#### FR-SEARCH-02 搜索开 / 关 `[x]`

| 状态 | 行为 |
| --- | --- |
| 搜索开 | 声明 `web_search` 工具，模型自行决定是否调用；最多 3 轮工具调用，每轮最多 2 条查询 |
| 搜索关 | 不提供工具，模型直接回答 |

- `[x]` 已移除「强制搜索」和 `tool_choice: required`。
- 默认状态在设置中配置，会话内可临时切换并记忆。
- 搜索失败时：告知模型「搜索不可用」，让其基于已有知识回答；UI 显示轻量提示。

#### FR-SEARCH-03 时间注入 `[x]`

见 FR-CHAT-06。要求：

- 搜索开启时，系统提示包含当前本地时间、时区、UTC 偏移。
- 搜索查询中的相对时间由模型转换为绝对日期；应用侧不解析自然语言日期。
- 注入内容不写入会话正文，仅作为 system prompt 的一部分。

#### FR-SEARCH-04 引用与来源 `[x]`

- 回答底部显示「来源 · N」，默认展开前 2 条，其余折叠。
- 每条：favicon（失败则域名首字母）、标题、域名、摘要、打开按钮。
- 引用点击：滚动到对应来源并短暂高亮。
- 来源数据随消息持久化，离线可查看标题与 URL。

#### FR-SEARCH-05 隐私与费用提示 `[x]`

- 首次启用搜索时提示：「你的问题会发送给所选的搜索服务商」`[x]`
- 设置中显示当前搜索提供商、返回条目数、正文抓取状态与计费说明 `[x]`
- 不展示账户余额；402 / 403 时给出充值入口说明 `[x]`

### 3.6 供应商与模型动态管理

#### FR-LLM-01 协议与预置

对话协议只保留三种：

| 协议 | 端点 | 说明 |
| --- | --- | --- |
| OpenAI 兼容 | `POST {baseUrl}/chat/completions` | 覆盖 OpenAI、SiliconFlow、Moonshot、OpenRouter、Ollama、LM Studio 等 |
| OpenAI Responses | `POST {baseUrl}/responses` | DeepSeek 默认；锁定供应商 |
| Anthropic | `POST {baseUrl}/v1/messages` | Claude 系列或兼容网关 |

**Gemini 不再支持**，不保留协议、预设或测试用例。

预置：

| 供应商 | 说明 |
| --- | --- |
| DeepSeek | 锁定供应商，固定 OpenAI Responses；不可删除；可编辑端点与 Key；默认模型 `deepseek-flash` |
| SiliconFlow | Debug 构建检测到 `SILICONFLOW_API_KEY` 时自动创建；可删除；默认 OpenAI 兼容 |
| 自定义 | 任意名称、协议、端点、Key；保存后自动尝试拉取模型 |

#### FR-LLM-02 供应商管理 `[~]`

- 卡片列表 → 供应商详情 → 模型列表三级页面 `[x]`
- 新增供应商：名称、协议、端点、API Key `[x]`
- 删除供应商：非锁定供应商可删除；删除后清理模型与密钥，会话回退默认模型 `[x]`
- 设为默认供应商 `[x]`
- 启用 / 禁用供应商开关；禁用后不出现在模型选择与会话默认解析中 `[x]`
- 刷新失败提供重试入口 `[x]`
- 刷新模型使用详情页当前表单的协议 / 端点 / Key，包含未保存改动 `[x]`
- 新增页「自定义」chip 状态修复 `[x]`
- 保存供应商后自动刷新模型列表 `[ ]`（当前需手动点「刷新」）

#### FR-LLM-03 模型管理 `[x]`

- 自动拉取模型列表：
  - OpenAI / Responses：`GET {baseUrl}/models`
  - Anthropic：`GET {baseUrl}/v1/models`，支持 `after_id` 分页
- 过滤非对话模型（embedding、rerank、image、tts、asr、ocr 等）。
- 2026 模型默认值表自动填充上下文窗口、最大输出、视觉 / 工具 / 推理能力。
- 模型启用 / 禁用、设为默认、编辑能力值、添加自定义模型、隐藏 / 恢复 API 模型。
- 每个供应商至少保留一个可用默认模型；禁用或删除默认模型时自动回退。
- 会话级模型选择：顶部标题旁的模型名称可点击，按供应商分组列出已启用模型，选择后按会话记忆。

#### FR-LLM-04 连接测试 `[x]`

- 发送一条极短请求，成功显示延迟与模型返回，失败显示可读原因。
- 测试请求不计入会话。
- 测试结果写入供应商卡片（最近一次成功 / 失败）。

#### FR-LLM-05 本地模型与不安全连接 `[x]`

- 预设 Ollama `http://<host>:11434/v1`、LM Studio `http://<host>:1234/v1`。
- 每个供应商增加两个显式开关：

| 开关 | 默认 | 行为 |
| --- | --- | --- |
| 允许 HTTP 明文连接 | 关 | 开启后该配置可使用 `http://` |
| 跳过 HTTPS 证书校验 | 关 | 接受自签名 / 过期证书，并跳过主机名校验 |

- 两个开关都必须二次确认，且只作用于该供应商的 OkHttpClient。
- 跳过证书校验的客户端独立连接池，不与安全客户端共享。
- 列表与对话顶栏持续显示「非安全连接」淡色标记。
- 连接测试区分 DNS、连接拒绝、超时、证书错误、401。

#### FR-LLM-06 生成参数 `[x]`

- `GenerationOverrides` 允许字段为空，表示跟随全局或模型默认；`GenerationParams.resolve` 依次解析会话覆盖、全局默认和模型最大输出。
- 全局设置在 `SettingsStore` 持久化；会话覆盖以 `generationOverridesJson` 保存在 Room v10，恢复默认时删除该字段。
- OpenAI 兼容发送 Temperature、Top P、Top K、最大输出、惩罚及推理等级；Responses 不发送 Top K 和惩罚；Anthropic 使用原生 `thinking.budget_tokens`，不发送惩罚或推理等级。
- 参数范围：Temperature 0–2、Top P 0–1、Top K 正整数、惩罚 -2–2、最大输出和思考预算为正整数；非法持久化值按范围归一化。
- 推理控件只在模型 `supportsReasoning` 且协议支持时显示；普通发送、重写、继续生成和 Compact 使用同一解析结果，连接测试保留默认行为。
- 对话顶栏提供会话参数对话框，可覆盖或恢复跟随全局；备份保存全局参数及会话 JSON。

### 3.7 会话管理

- 首页即新会话；左上角入口打开会话列表 `[x]`
- 列表按「置顶 → 最近更新」排序 `[x]`
- 显示标题、最后一条消息摘要、时间 `[x]`
- 标题规则：首条用户消息前 20–40 字；用户可重命名 `[x]`
- 置顶、重命名、删除（二次确认）、清空全部 `[x]`
- 全文搜索 `[x]`（当前使用 SQL LIKE 检索标题 / 预览 / 消息内容；FTS 索引列为后续优化）
- 导出单会话为 Markdown `[x]`；附件 zip `[ ]`（附件功能待做）

### 3.8 设置

| 分组 | 项目 | 状态 |
| --- | --- | --- |
| AI 服务 | 服务商与模型入口、当前供应商 / 模型显示 | `[x]` |
| 搜索服务 | 独立面板、提供商标记、启用 / 禁用、端点 / Key、条目数、超时、默认开关、正文抓取、freshness、测试搜索 | `[x]` |
| 外观 | 纸张背景（晨纸 / 米纸 / 冷纸 / 横线纸 / 方格纸 / 点阵纸 / 牛皮纸 / 羊皮纸 / 柠檬便签 / 薄荷便签）、深色模式（跟随系统 / 浅色 / 深色）、字号 | `[x]` |
| 生成参数 | Temperature、Top P、Top K、最大输出、惩罚、推理等级 / 思考预算、会话覆盖与恢复默认 | `[x]` |
| 对话 | 上下文预算、自动 Compact、最近原文条数、压缩模型与提示词、自动生成标题、发送后保持键盘、流式渲染开关 | `[x]` |
| 数据 | 本地备份与恢复、使用统计与年度热力图、存储占用、清理缓存、删除全部会话 | `[x]` |
| 关于 | 版本、隐私政策、开源许可、反馈 | `[x]` |

设置页的修改经 350ms 防抖后自动保存，顶栏显示「自动保存」；服务商与搜索提供商编辑页仍使用各自的显式保存按钮。

服务商编辑页额外包含「网络」分组：允许 HTTP、跳过 HTTPS 证书校验、超时（见 FR-LLM-05）。

#### FR-USAGE-01 本地使用统计 `[x]`

- 按真实模型 API 调用记录请求时间、用途、状态、供应商与模型快照及服务商返回的输入 / 输出 / 总 Token；多轮工具调用与超限重试分别记录，继续生成归入对话。
- 普通对话、上下文压缩和连接测试分类汇总；缺失用量保持为空并显示「未回报」，不按 0 处理，不使用字符估算回填旧消息。
- 设置 → 数据 → 使用统计提供今天、近 7 天、近 30 天与近一年汇总，以及供应商 / 模型分布；用途筛选包含对话、上下文压缩、澄清判定与连接测试，并显示澄清作答 / 跳过计数与跳过率。
- 近一年热力图按周与星期排列，每格代表一天，按总 Token 或请求次数显示墨阶；支持横滑、选日明细、今天描边和未回报标记。
- 统计仅保存在本机，不额外保存对话正文；删除会话保留历史，独立清除需二次确认，并随 `.paperchat` 备份恢复。

#### FR-BACKUP-01 本地备份与恢复 `[x]`

- 通过 SAF 导出版本化 `.paperchat` ZIP，包含 `manifest.json`、`data.json` 与附件条目；清单记录应用 / 数据库 / 格式版本、数量、附件大小和 SHA-256。
- 数据包含会话、消息、引用、附件、供应商、模型、专家、上下文摘要胶囊、澄清记录、使用统计、全局及会话级生成参数和其他非敏感设置；备份格式 v2 兼容 v1，澄清记录随消息 ID 重映射；不保存原设备绝对路径，不包含 API Key、搜索 Key 或 Keystore 密文。
- 导入先校验格式版本、JSON 结构、实体引用、ZIP 路径、重复条目、附件数量与校验值，异常文件不得修改现有数据。
- 合并恢复为会话、消息和附件生成新 ID，并复用已有供应商、模型与专家；统计记录按原请求 ID 去重，重复合并不重复累计用量。
- 替换恢复需二次确认，使用暂存附件与 Room 事务；数据库成功后才清理旧附件与旧密钥，失败时清理新文件并保留原数据。
- 恢复后校正默认供应商 / 模型、刷新设置和存储占用；密钥为空时沿用现有配置引导。

### 3.9 数据、隐私与安全

- 所有会话、附件、配置仅存储在设备本地 `[x]`
- API Key 使用 Android Keystore 中的 AES-GCM 密钥加密后存储，不进入日志、不进入备份 `[x]`
- Debug 构建可从 `.env` 注入 `DEEPSEEK_API_KEY`、`BOCHA_API_KEY`、`SILICONFLOW_API_KEY`；`.env` 已被 `.gitignore` 忽略 `[x]`
- Release 构建不内置任何 Key `[x]`
- 网络请求默认仅允许 HTTPS；用户显式开启「允许 HTTP」后，仅该供应商允许明文 `[ ]`
- 跳过证书校验仅对该供应商生效，并在界面持续标记 `[ ]`
- 日志仅 Debug 构建输出，对 `Authorization`、`x-api-key` 做脱敏 `[~]` 需审计
- 不集成第三方统计、广告、崩溃上报 SDK `[x]`
- 权限最小化：相册用 Photo Picker、相机按需、文件用 SAF、网络 INTERNET `[x]`
- 首次启动展示简短说明：AI 可能出错、数据仅存本地、搜索会将问题发送给第三方 `[x]`
- 应用内提供 AI 生成内容标识 `[x]`

### 3.10 边界与降级

| 场景 | 行为 | 状态 |
| --- | --- | --- |
| 无 API Key | 首次进入引导配置；Debug 若有 `.env`，自动创建 DeepSeek / SiliconFlow / Bocha | `[x]` 首次说明页 + 输入栏「去设置」提示 |
| Bocha 未配置 Key | 搜索提供商列表中显示「未配置」，不可选；DeepSeek 有 Key 时仍可用 | `[x]` |
| 无网络 | 允许阅读历史，发送按钮禁用并提示 | `[x]` |
| 模型不支持流式 | 退化为一次性返回，显示加载态 | `[x]` |
| 模型不支持工具 | 隐藏搜索开关，按普通对话处理 | `[x]` |
| 图片过大 | 压缩后仍超限则提示更换图片 | `[x]` |
| PDF 无文本层 | 渲染页面为图片（最多 10 页），提示「已转为图片发送」 | `[x]` |
| 附件解析失败 | 保留原文件，提示失败原因 | `[x]` |
| DeepSeek 402 | 提示余额不足，提供充值说明 | `[x]` |
| 正文抓取失败 / 超时 | 回退该条摘要，不阻塞回答 | `[x]` |
| 本地模型连不上 | 依次提示地址、`OLLAMA_HOST`、防火墙、HTTP/证书开关 | `[x]` |
| 数据库损坏 | 启动时检测，停止损坏库的观察者，确认后清除会话与附件并重开 | `[x]` |
| 低端机 | 转场样式与动效强度跟随用户设置；性能数据仅用于优化，不自动降级 | `[x]` |

### 3.11 分发与版本

- 当前只产出 Debug APK；版本名 `n.n.n-x`，默认只递增 `x` `[x]`（构建配置已应用）
- Release 签名模板、R8、Baseline Profile、Macrobenchmark、GitHub Releases 工作流与 SHA-256 已加入 `[x]`；正式签名 APK 需配置 secrets 后执行
- 不内置自动更新；后续评估「检查 GitHub Release」轻量提示 `[ ]`

---

## 4. 视觉与动效设计

### 4.1 概念：纸、墨、光

- **纸**：暖白、微噪点、柔和高光、边缘阴影。
- **墨**：近黑棕、淡墨次级信息、靛蓝与朱砂强调。
- **光**：极弱顶部柔光和底部暗角，制造纸的弧度。

禁止：霓虹渐变、大面积紫色、彩色气泡、圆角卡片流。玻璃质感仅用于主对话顶栏的小型控件，不扩展为页面卡片或实色标题栏。

### 4.2 设计 Token

#### 颜色（浅色 · 晨纸）

| Token | 值 | 用途 |
| --- | --- | --- |
| `desk` | `#171512` | 桌面背景 |
| `paper` | `#F6F1E7` | 纸面主色 |
| `paperTop` | `#FAF6EE` | 顶部渐变 |
| `paperBottom` | `#F0E9DB` | 底部渐变 |
| `ink` | `#201D18` | 主文字 |
| `inkSecondary` | `#625C52` | 次级文字 |
| `inkTertiary` | `#645E55` | 占位、时间、元信息 |
| `rule` | `#E2D9C9` | 分隔线、边框 |
| `wash` | `#EDE5D6` | 用户消息底色、引用块底色 |
| `accent` | `#3E5C76` | 链接、选中、搜索态 |
| `accentWarm` | `#A65A3A` | 强调操作 |
| `danger` | `#B3402E` | 错误 |
| `gold` | `#C2A15A` | 极高光 |
| `success` | `#4F6B4A` | 成功 |

#### 颜色（深色 · 夜纸）

| Token | 值 |
| --- | --- |
| `desk` | `#0B0A09` |
| `paper` | `#1B1916` |
| `paperTop` | `#211E1A` |
| `paperBottom` | `#171512` |
| `ink` | `#E9E2D5` |
| `inkSecondary` | `#A79E90` |
| `inkTertiary` | `#9D9589` |
| `rule` | `#332F29` |
| `wash` | `#262219` |
| `accent` | `#8FA9C4` |
| `danger` | `#D97A66` |

#### 透明层级

页面不在调用点单独填写透明度，统一使用 `PaperLayerAlpha` 与 `PaperColors` 的语义属性。纸体、对话框、下拉菜单和主要操作按钮保持不透明，通透感只作用于纸面内容层与主对话顶栏的小型控件。

| 属性 | 数值 | 用途 |
| --- | --- | --- |
| `graphRule` | 浅色 10% / 深色 14% `accent` | 方格纸网格线 |
| `washSubtle` | 32% `wash` | 普通导航卡片、附件、图片占位、行内代码 |
| `washContent` | 46% `wash` | 用户消息、代码块、小型内容标记 |
| `washSelected` | 60% `wash` | 当前会话、默认模型、选中的纸张预览 |
| `washHighlight` | 72% `wash` | 来源定位等临时高亮 |
| `glassHighlight` | 浅色 18% / 深色 8% 白色 | 主对话顶栏玻璃控件顶部高光 |
| `glassFill` | 100% `paperElevated` | 主对话顶栏玻璃控件不透明底色 |
| `glassBorder` | 浅色 72% / 深色 82% `rule` | 主对话顶栏玻璃控件描边 |

聊天顶栏不铺实色，滚动内容由 `edgeDissolve` 在顶栏区域内模糊并渐隐；透明层叠加纸面与方格线后的文字对比度不得低于 4.5:1。

主对话的按钮底色与「对话按钮不透明度」联动：100% 时顶栏玻璃控件、「回到最新」与输入区按钮均完全不透明；低于 100% 时按该比例透出背景，顶栏玻璃控件同时显示模糊。

#### 字体

| 用途 | 方案 |
| --- | --- |
| 中文标题 / 引用 | 系统衬线 |
| 英文标题 | Fraunces（打包子集），回退系统衬线 |
| 正文 | 系统无衬线 |
| 代码 | JetBrains Mono（打包） |

字号与行高：

| 级别 | 字号 | 行高 | 字重 |
| --- | --- | --- | --- |
| H1 | 24sp | 1.4 | Serif Medium |
| H2 | 20sp | 1.45 | Serif Medium |
| H3 | 17sp | 1.5 | Sans Semibold |
| 正文 | 16sp | 1.7 | Regular |
| 辅助 | 13sp | 1.5 | Regular |
| 代码 | 13.5sp | 1.6 | Mono |
| 来源标题 | 14sp | 1.45 | Medium |

#### 间距与形状

- 基础网格 4dp；页面左右边距 20dp；段落间距 12dp；消息间距 28dp。
- 纸张圆角 24dp；输入栏 28dp 胶囊；图片 12dp；按钮全圆。
- 阴影：纸张 elevation 10dp；浮层 elevation 4dp；不使用彩色阴影。

### 4.3 纸张构成

1. **桌面**：深色渐变，叠加 1% 噪点。
2. **纸体**：圆角矩形，垂直渐变，1dp 内描边。
3. **纸纹**：256×256 程序化噪点平铺，透明度 2.5%，不随滚动移动。
4. **光**：顶部径向柔光、四角轻微暗角。
5. **内容**：所有文本与图片。

实现要点：

- 噪点只在首次生成并缓存，禁止逐帧生成。
- 纸纹与光用 `Modifier.drawWithCache` 绘制。
- 纸张内缩 6dp；深色模式仍是「夜色纸」，不是纯黑卡片。

### 4.4 动效规范

#### 时间与曲线 Token

| Token | 值 | 用途 |
| --- | --- | --- |
| `instant` | 100ms | 按压反馈 |
| `fast` | 180ms | 小元素状态 |
| `base` | 280ms | 常规过渡 |
| `slow` | 420ms | 大块内容出现 |
| `paper` | 700ms | 启动纸面展开 |
| `standard` | `CubicBezier(0.2, 0, 0, 1)` | 通用 |
| `emerge` | `CubicBezier(0.16, 1, 0.3, 1)` | 浮现、生长 |
| `exit` | `CubicBezier(0.4, 0, 1, 1)` | 消失 |
| `springMedium` | damping 0.85, stiffness 420 | 交互反馈 |
| `springGentle` | damping 0.9, stiffness 260 | 面板展开 |

#### 场景规范

| 场景 | 时长 | 曲线 | 属性 |
| --- | --- | --- | --- |
| 启动：纸面展开 | 700ms | emerge | 裁剪区域扩展，scale 0.98→1，alpha 0→1 |
| 启动：首屏内容 | 480ms，40ms 步进 | emerge | y 10dp→0，alpha 0→1，blur 4dp→0 |
| 新消息块浮现 | 320ms，30ms 步进 | emerge | y 8dp→0，alpha 0→1，blur 3dp→0 |
| 流式新文本 | 120ms | emerge | 新到字符 alpha 0→1；已有内容不重复动画，不显示文字光标 |
| 发送按钮 | 260ms | springMedium | scale 0.9→1 |
| 发送墨晕 | 380ms | easeOut | 圆环 scale 0.6→1.4，alpha 0.5→0 |
| 输入栏聚焦 | 260ms | springGentle | 高度、阴影、附件区展开 |
| 搜索中 | 1600ms 循环 | easeInOut | 三个墨点依次扩散，步进 260ms |
| 来源展开 | 240ms | standard | 高度 + alpha |
| 图片出现 | 360ms | springMedium | scale 0.94→1，alpha 0→1 |
| 页面转场（`FADE`） | 500ms | `InkEase` | 旧页原位淡出并轻微下沉，短暂留白后新页反向浮现；纸面不动 |
| 页面转场（`PAGE_COVER`） | 480ms（精简模式实际约 264ms） | `InkEase` | 导航事件显式选择左/右覆盖或退出显露；静止页不动，接缝带 20dp 轻阴影 |
| 页面转场（`INK_BLUR`） | 500ms | `InkEase` | 缓存噪声墨点溶解 + 原生模糊；保留 65% 交接帧，样式跟随用户设置 |
| 错误条 | 200ms | standard | alpha + 高度 |
| 引用定位高亮 | 600ms | standard | 背景 wash 30%→0 |

#### 页面转场实现约定

所有页面级切换必须通过 `com.paperchat.ui.motion.InkPageTransition` 完成，不允许在页面里直接使用 `Crossfade`、`AnimatedVisibility`、`AnimatedContent` 或横滑/缩放切换整页。

```kotlin
var page by remember { mutableStateOf<PaperPage>(PaperPage.Chat) }

InkPageTransition(
    target = page,
    modifier = Modifier.fillMaxSize(),
) { current ->
    when (current) {
        PaperPage.Chat -> ChatPage(...)
        PaperPage.Conversations -> ConversationsPage(...)
        PaperPage.Settings -> SettingsPage(...)
    }
}
```

约定：

- 新增页面只增加页面枚举值和对应 `when` 分支。
- 当前阶段仅开放 `MotionScale.REDUCED` + `PageTransitionStyle.PAGE_COVER`，运行层强制使用；`INK_BLUR` 代码暂时屏蔽，实施与验证记录见 `docs/PageTransition-InkBlur-Plan.md`。
- 导航事件必须显式指定 `PageTransitionMotion`：左/右覆盖进入、左/右退出显露或淡化；不得按页面层级自动推断方向。
- 会话列表从左侧覆盖并向左退出；选择其他会话或新建会话从右侧进入；选择当前会话只关闭列表。设置与详情页从右侧覆盖并向右退出。
- 时长、淡出比例、延迟、空间错相、模糊、位移、覆盖接缝阴影与种子集中在 `InkTransitionDefaults`。
- `PaperSurface` 只画一次；页面内容不再自带纸张背景、阴影或圆角。覆盖转场通过同步裁掉被盖住的旧页区域避免内容重叠，不增加纸张背景层。
- 单个元素进出使用 `Modifier.inkDissolve`，不要套整页转场。
- 转场期间两层页面均拦截指针事件；覆盖进入时新页在上层，退出显露时旧页在上层。
- 精简与关闭动画时在 `InkPageTransition` 内部统一简化，页面调用点不改；`INK_BLUR` 不因慢帧或低内存自动退回 `FADE`。

#### 性能与动效设置

- minSdk 35，`Modifier.blur` 全量可用。
- 系统关闭动画或应用内「关闭」时直接切换；「精简」时 `FADE` / `INK_BLUR` 只保留透明度，`PAGE_COVER` 保留缩短时长的整页覆盖。
- 页面转场样式与动效强度跟随用户设置，不因慢帧或低内存自动改变；性能数据只用于后续优化。
- 纸纹、柔光、暗角静态缓存，不参与动画。
- 流式文本不人为放慢，只做到达淡入。

### 4.5 页面与交互

#### 4.5.1 空会话（首屏）

```text
┌──────────────────────────────┐
│  ‹ 纸页   标题 · 模型      ⋯ │
│                              │
│        今天想读点什么？        │
│                              │
│   ┌────────────────────┐     │
│   │ 解释一下这篇论文…    │     │
│   └────────────────────┘     │
│   ┌──────────────────────┐   │
│   │ 帮我查查最近的…       │   │
│   └──────────────────────┘   │
│                              │
│  ┌────────────────────────┐  │
│  │ 写下你的问题…   ＋ ⌕  ◉ │  │
│  └────────────────────────┘  │
└──────────────────────────────┘
```

- 背景即纸，无标题栏分割线；主对话顶栏控件使用淡墨与轻量玻璃底色，滚动内容在标题栏区域内模糊渐隐，避免大字体下与消息叠字。
- 建议问题来自内置文案 + 最近会话主题（P1）。
- 空会话输入区通过弹性留白靠近屏幕底部；键盘弹出或空间不足时收起留白，恢复为可滚动内容流。

#### 4.5.2 对话页

- 顶部标题栏显示会话标题，标题旁为当前模型名称。
- 用户消息右对齐，wash 底，最大宽度 78%。
- 助手消息无气泡、全宽，左侧 4dp 墨点表示「墨的来源」。
- 助手消息按 Markdown 块逐个浮现；已出现内容不重排。
- 输入栏跟在消息流末尾，随回复增长向下移动；生成中发送按钮替换为停止按钮，输入框高度保持不变。
- 流式输出期间不做逐 token 滚动锚定，避免内容增高时输入栏上下跳动；需要跟随最新内容时使用「回到最新」。
- 搜索状态行使用固定高度占位，切换「正在思考 / 正在翻阅资料」不改变消息块高度。
- 消息流延伸到标题栏背后，滚动时由 `Modifier.edgeDissolve` 使用 18dp 原生高斯模糊；顶栏主要区域只显示模糊层，清晰层在最底部 20% 逐渐恢复，不使用硬切边。列表停在顶部时不启用，避免首屏内容被淡化。
- 搜索开启时，搜索中显示「正在翻阅资料…」+ 三个墨点扩散。

#### 4.5.3 输入栏

- 未聚焦：单行胶囊，占位文字「写下你的问题…」，右侧墨点按钮。
- 聚焦：展开附件按钮、搜索按钮与发送按钮；输入栏位于消息流末尾，不在页面底部悬浮；空会话按可用空间将输入区靠近底部。
- 搜索按钮紧邻附件按钮，两态：
  - `搜索 开`：accent 图标 + 淡墨圆底。
  - `搜索 关`：淡墨图标。
- 点击打开搜索菜单，首项切换搜索开关，其余项目选择搜索提供商与返回条目数；长按也可直接打开菜单。
- 顶部模型名称可点击，按供应商分组列出已启用模型。
- 生成中发送按钮替换为停止按钮，输入框尺寸保持不变，随回复增长单向向下移动。
- 附件与搜索按钮垂直居中对齐输入框第一行光标，不随输入行数变化。
- 附件选择后，输入框上方出现附件缩略条，横向排列。
- 键盘弹出使列表可视区变矮时，按收缩量同步滚动，保持输入框与光标完整可见。

#### 4.5.4 会话列表

- 与对话页在同一张纸上墨散切换，不叠第二张纸、不横滑。
- 顶部：页面标题、搜索框 + 「新对话」。
- 条目：标题（衬线）、摘要（淡墨，单行省略）、时间；置顶项显示小点与置顶图标。
- 点击条目打开会话；长按或「更多操作」打开重命名、置顶、导出与删除菜单，删除需二次确认。
- 支持置顶、摘要、全文搜索与 Markdown 导出。

#### 4.5.5 设置与搜索提供商面板

- 与对话页在同一张纸上墨散切换，分组表单，细线分隔。
- 开关使用墨色轨道 + 纸色圆点。
- 设置修改经 350ms 防抖后自动保存，返回或进入二级页面不需要额外点击保存。
- 服务商编辑页：表单式，保存按钮在顶栏；Key 默认掩码，可切换显示。
- 搜索提供商面板：
  - 固定两项：DeepSeek、Bocha。
  - 每项卡片显示启用状态、端点、Key 是否已配置、条目数。
  - 进入详情可编辑端点、Key、条目数、超时、正文抓取 / freshness，并提供「测试搜索」。
  - 不提供「新增搜索提供商」入口。
- 「网络」分组中的「允许 HTTP」「跳过证书校验」使用危险样式 + 说明文字，开启时二次确认。
- 非安全连接在列表与对话顶栏持续显示淡色标记。

#### 4.5.6 深色模式

- 命名「夜纸」，不是简单反色。
- 纸纹透明度降到 1.5%。
- 图片容器加 1dp 内描边。
- 跟随系统，可手动覆盖；切换时 300ms 交叉淡入，不闪白。

#### 4.5.7 折叠屏与宽屏

- 普通手机宽度保持全宽页面；超过 760dp 后，聊天、会话、设置与详情页在同一张宽纸中居中，页面最大内容宽度为 760dp。
- 不强行拆分「会话列表 + 聊天」双栏，避免铰链切断阅读路径，也避免宽屏下同时维护两套导航状态；页面切换仍统一使用 `InkPageTransition`。
- 顶栏保持纸面左右顶格；消息、输入栏和表单共享居中内容边界，长文不横向拉满；空会话的弹性留白在横屏或键盘压缩高度时自动归零。
- 宽屏只改变内容居中与留白，不缩小字体、不减少功能入口，所有操作仍保持至少 48dp 触控区域。

### 4.6 无障碍

- 所有交互元素 ≥ 48dp 触控区域。
- 正文对比度 ≥ 7:1；次级文字 ≥ 4.5:1。
- 支持系统字体缩放至 200%。
- 遵循系统「移除动画」设置；应用内可单独关闭。
- TalkBack：消息朗读顺序正确，代码块读作「代码块，Python，N 行」；发送按钮描述随状态变化。
- 不依赖颜色单独传达状态。

---

## 5. 技术设计

### 5.1 技术栈（当前实际）

| 层 | 选型 |
| --- | --- |
| 语言 | Kotlin 2.4.x |
| UI | Jetpack Compose + Material 3 |
| 架构 | 单 Activity + ViewModel + 单向数据流；手动 `AppContainer` 依赖注入 |
| 导航 | 自定义 `PaperPage` sealed interface + `InkPageTransition`，不使用 Navigation Compose |
| 本地库 | Room 2.8（当前 version 11） |
| 偏好 | SharedPreferences（`SettingsStore`） |
| 密钥 | Android Keystore + AES-GCM（`SecretStore`） |
| 网络 | OkHttp 5 + kotlinx.serialization；手写 SSE 解析 |
| 图片 | Coil 3 |
| 文档 | PdfBox-Android（PDF 文本层）+ 系统 PdfRenderer（扫描页）+ 自研 DOCX / 文本提取 |
| Markdown | commonmark-java + GFM Tables 扩展 + 自研 Compose 渲染 |
| 数学公式 | RaTeX 0.1.15（Rust + Android Canvas，KaTeX 字体本地打包，无 WebView / CDN） |
| 构建 | Gradle KTS + Version Catalog |
| SDK | minSdk 35 / target 36 / compileSdk 37 |
| Java | 编译目标 17，构建 JDK 21 |
| 测试 | JUnit4 + Truth + Turbine + MockWebServer + Room Testing + Compose UI Test |
| 性能 | Baseline Profile + Macrobenchmark（`:baselineprofile` 模块） |

与旧文档的差异：

- 不使用 Hilt，使用 `AppContainer` 手动装配。
- 不使用 DataStore，当前使用 SharedPreferences；后续如需可迁移，但不阻塞功能。
- 不使用 Navigation Compose，页面切换由 `InkPageTransition` 统一处理。

### 5.2 架构

```text
┌──────────────────────────────────────────────┐
│ UI (Compose)                                  │
│  ChatScreen / ConversationsPage / SettingsPage│
│  ProvidersPage / ProviderDetailPage / Add...  │
└───────────────┬──────────────────────────────┘
                │ StateFlow<UiState> / callbacks
┌───────────────▼──────────────────────────────┐
│ ViewModel                                     │
│  ChatViewModel / ProvidersViewModel           │
└───────────────┬──────────────────────────────┘
                │ suspend / Flow
┌───────────────▼──────────────────────────────┐
│ Data / Network                                │
│  ConversationRepository / ProviderRepository  │
│  LlmClientFactory / SearchService             │
│  ConnectionTester / ModelListClient           │
│  SettingsStore / SecretStore                  │
└───────────────┬──────────────────────────────┘
                │
┌───────────────▼──────────────────────────────┐
│ Sources                                       │
│  Room / SharedPreferences / OkHttp / Keystore │
│  LlmClient: ChatCompletions | Responses |     │
│             Anthropic                         │
│  SearchClient: DeepSeek | Bocha               │
└──────────────────────────────────────────────┘
```

职责约束：

- UI 不直接接触网络与数据库。
- ViewModel 负责编排与状态，不持有 Compose 类型。
- Provider 适配器只负责协议转换，不做重试与裁剪。
- Repository 是唯一持久化入口。

### 5.3 数据模型

#### 当前 Room 表（version 12）

```sql
conversations(
  id TEXT PRIMARY KEY,
  title TEXT NOT NULL,
  createdAt INTEGER NOT NULL,
  updatedAt INTEGER NOT NULL,
  searchMode TEXT NOT NULL DEFAULT 'AUTO',
  providerId TEXT,
  modelId TEXT,
  expertId TEXT,
  pinned INTEGER NOT NULL DEFAULT 0,
  preview TEXT,
  activeLeafMessageId TEXT,
  generationOverridesJson TEXT
)

experts(
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  description TEXT NOT NULL,
  prompt TEXT NOT NULL,
  rules TEXT NOT NULL,               -- FORMAT,ACCURACY,ATTACHMENTS,SEARCH,CLARIFY
  builtIn INTEGER NOT NULL,
  sortOrder INTEGER NOT NULL,
  createdAt INTEGER NOT NULL,
  updatedAt INTEGER NOT NULL
)

messages(
  id TEXT PRIMARY KEY,
  conversationId TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  role TEXT NOT NULL,
  content TEXT NOT NULL,
  reasoning TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL,
  createdAt INTEGER NOT NULL,
  error TEXT,
  parentId TEXT
)

clarifications(
  id TEXT PRIMARY KEY,
  conversationId TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  messageId TEXT,
  sourceText TEXT NOT NULL,
  reason TEXT,
  questionsJson TEXT NOT NULL,
  answersJson TEXT,
  answersText TEXT,
  status TEXT NOT NULL,              -- AWAITING,ANSWERED,SKIPPED,DISMISSED
  providerId TEXT,
  modelId TEXT,
  createdAt INTEGER NOT NULL,
  updatedAt INTEGER NOT NULL
)

context_capsules(
  id TEXT PRIMARY KEY,
  conversationId TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  startMessageId TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
  anchorMessageId TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
  summary TEXT NOT NULL,
  sourceMessageCount INTEGER NOT NULL,
  providerId TEXT,
  modelId TEXT,
  promptVersion INTEGER NOT NULL DEFAULT 1,
  createdAt INTEGER NOT NULL
)

citations(
  id TEXT PRIMARY KEY,
  messageId TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
  idx INTEGER NOT NULL,
  title TEXT NOT NULL,
  url TEXT NOT NULL,
  domain TEXT,
  snippet TEXT,
  provider TEXT NOT NULL
)

providers(
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  protocol TEXT NOT NULL,
  baseUrl TEXT NOT NULL,
  enabled INTEGER NOT NULL,
  isDefault INTEGER NOT NULL,
  isLocked INTEGER NOT NULL,
  sortOrder INTEGER NOT NULL,
  createdAt INTEGER NOT NULL,
  updatedAt INTEGER NOT NULL,
  lastTestAt INTEGER,
  lastTestOk INTEGER,
  lastTestMessage TEXT
)

models(
  id TEXT PRIMARY KEY,
  providerId TEXT NOT NULL REFERENCES providers(id) ON DELETE CASCADE,
  apiName TEXT NOT NULL,
  displayName TEXT NOT NULL,
  enabled INTEGER NOT NULL,
  available INTEGER NOT NULL,
  hidden INTEGER NOT NULL,
  isDefault INTEGER NOT NULL,
  source TEXT NOT NULL,              -- fetched / custom
  curated INTEGER NOT NULL,
  contextWindow INTEGER NOT NULL,
  maxOutputTokens INTEGER NOT NULL,
  supportsVision INTEGER NOT NULL,
  supportsTools INTEGER NOT NULL,
  supportsStreaming INTEGER NOT NULL,
  supportsReasoning INTEGER NOT NULL,
  capabilitiesOverridden INTEGER NOT NULL,
  sortOrder INTEGER NOT NULL,
  lastSeenAt INTEGER,
  createdAt INTEGER NOT NULL,
  updatedAt INTEGER NOT NULL,
  UNIQUE(providerId, apiName)
)

attachments(
  id TEXT PRIMARY KEY,
  messageId TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
  kind TEXT NOT NULL,                -- image / document
  fileName TEXT NOT NULL,            -- 原始文件名，用于展示
  mimeType TEXT NOT NULL,            -- 发送用 MIME（图片为 image/jpeg）
  sizeBytes INTEGER NOT NULL,
  localPath TEXT NOT NULL,           -- 原图 / 文档绝对路径
  sendPath TEXT,                     -- 压缩后图片路径；文档为空
  width INTEGER,
  height INTEGER,
  extractedText TEXT,                -- 文档提取文本（≤ 40,000 字）
  textTruncated INTEGER NOT NULL,
  sortOrder INTEGER NOT NULL,
  createdAt INTEGER NOT NULL
)

usage_records(
  id TEXT PRIMARY KEY,
  createdAt INTEGER NOT NULL,
  completedAt INTEGER,
  conversationId TEXT,
  messageId TEXT,
  providerId TEXT,
  providerName TEXT NOT NULL,
  modelId TEXT,
  modelApiName TEXT NOT NULL,
  modelDisplayName TEXT NOT NULL,
  protocol TEXT NOT NULL,
  requestKind TEXT NOT NULL,         -- CHAT / CONTINUE / COMPACT / CLARIFY / CONNECTION_TEST
  status TEXT NOT NULL,              -- RUNNING / COMPLETED / FAILED / STOPPED / INTERRUPTED
  inputTokens INTEGER,
  outputTokens INTEGER,
  totalTokens INTEGER,
  finishReason TEXT,
  errorKind TEXT
)
```

`usage_records` 不设置会话、消息、供应商或模型的级联外键；名称使用请求时快照，删除业务数据后仍保留统计，独立清除或替换恢复时才删除。

已实现的迁移：

- `MIGRATION_1_2`：conversations 增加 `searchMode`，新建 citations。
- `MIGRATION_2_3`：conversations 增加 `providerId` / `modelId`，新建 providers / models。
- `MIGRATION_3_4`：conversations 增加 `pinned` / `preview`，并从最后一条消息回填预览。
- `MIGRATION_4_5`：新建 attachments，messageId 外键级联删除。
- `MIGRATION_5_6`：providers 增加 `allowCleartext` / `allowInsecureTls`，默认 `0`。
- `MIGRATION_6_7`：新建 experts，conversations 增加 `expertId`。
- `MIGRATION_7_8`：messages 增加 `parentId`，conversations 增加 `activeLeafMessageId`；按原消息顺序建立线性父子链并设置活动叶。
- `MIGRATION_8_9`：新建 `context_capsules`，保存摘要、起止消息、源消息数、模型和提示词版本。
- `MIGRATION_9_10`：conversations 增加 `generationOverridesJson`，保存会话级生成参数覆盖。
- `MIGRATION_10_11`：新建 `usage_records` 及时间、模型和消息索引。

#### 规划中的表与字段

- 搜索提供商配置不新建表：固定两项，端点 / 条目数 / 超时 / freshness 存在 `SettingsStore`，Key 存在 `SecretStore`。若后续需要启用状态与测试历史，再评估 `search_providers` 表。
- `messages` 可选增加 `toolCallsJson`（调试，非阻塞）；真实用量统一存入 `usage_records`。
- `messages_fts`：Room FTS4/FTS5，作为全文搜索的后续索引优化；当前使用 SQL LIKE。

迁移原则：

- 每次数据库结构变化都写显式 `Migration`，不使用 `fallbackToDestructiveMigration`。
- 新增字段必须有默认值，保证旧会话可读。
- 迁移测试使用 Room `MigrationTestHelper`。

#### 附件存储（当前）

```text
filesDir/
  attachments/{conversationId}/{uuid}.{ext}   -- 原图 / PDF / DOCX / TXT
  attachments/{conversationId}/{uuid}.jpg     -- 压缩后的发送图
cacheDir/
  camera/{uuid}.jpg                           -- 相机临时输出（FileProvider）
```

- 数据库存绝对路径：`localPath` 用于本地查看，`sendPath` 用于发送。
- 图片压缩：长边 ≤ 1568px、JPEG 85、单张 ≤ 3MB；原图保留。
- 删除消息 / 会话 / 清空全部时删除对应文件；启动时按数据库引用清理孤儿文件与空目录。
- 压缩与文档解析在 IO 线程执行；导入失败保留原文件并提示。
- 不生成独立缩略图，列表直接用 Coil 加载压缩图。

### 5.4 LLM 接入层

#### 统一接口（当前）

```kotlin
interface LlmClient {
    fun streamChat(
        apiKey: String,
        baseUrl: String,
        model: String,
        messages: List<ChatApiMessage>,
        tools: List<ToolDefinition> = emptyList(),
        maxOutputTokens: Int = 4096,
        streaming: Boolean = true,
    ): Flow<ChatStreamEvent>
}

sealed interface ChatStreamEvent {
    data class Delta(val text: String)
    data class Reasoning(val text: String)
    data class ReasoningItem(val item: JsonObject)
    data class ToolCallsReady(val calls: List<ToolCall>)
    data class Failed(val message: String)
    data class Completed(val finishReason: String?, val usage: TokenUsage?)
}

sealed interface ChatApiMessage {
    data class Text(val role: String, val content: String)
    data class User(
        val text: String,
        val images: List<ApiImage> = emptyList(),
    )
    data class Assistant(
        val content: String?,
        val toolCalls: List<ToolCall>,
        val reasoningItems: List<JsonObject>,
    )
    data class Tool(val toolCallId: String, val name: String, val content: String)
}

data class ApiImage(val mimeType: String, val base64: String)
```

附件在 `buildApiMessages` 中转换：

- 文档提取文本以 `<document name="文件名">…</document>` 追加到用户文本。
- 图片读取 `sendPath` 压缩图并 Base64 编码，作为图片 part。
- 模型 `supportsVision = false` 时，历史图片降级为 `[图片：文件名]` 占位，不发送图片数据。
- 图片 token 按 900/张计入上下文预算，文档按提取文本估算。

#### 协议映射

| 能力 | OpenAI 兼容 | OpenAI Responses | Anthropic |
| --- | --- | --- | --- |
| 端点 | `POST {base}/chat/completions` | `POST {base}/responses` | `POST {base}/v1/messages` |
| 鉴权 | `Authorization: Bearer` | `Authorization: Bearer` | `x-api-key` + `anthropic-version` |
| system | `role=system` 消息 | `instructions` / system 项 | 顶层 `system` 字段 |
| 文本增量 | `choices[].delta.content` | Responses 流事件 | `content_block_delta.text_delta` |
| 工具调用 | `delta.tool_calls[].function`（增量拼接） | Responses 工具事件 | `content_block_start(tool_use)` + `input_json_delta` |
| 图片 | `content[]`：`text` + `image_url` data URL | `content[]`：`input_text` + `input_image` data URL | `text` + `image`（`source: {type: base64}`） |
| 结束标志 | `finish_reason` + `[DONE]` | 完成事件 | `message_stop` |
| 强制工具 | `tool_choice: "required"` | 不使用 | `tool_choice: {type: "any"}` |

实现注意：

- 手写 SSE 逐行读取，便于处理三种事件格式与取消。
- 工具参数增量按 `index` 累积，结束时统一 JSON 解析；解析失败降级为纯文本提示。
- 所有错误映射为可读中文；UI 不解析原始 JSON。
- Base URL 规范化：去掉尾部 `/`；OpenAI 兼容允许填 `https://host/v1` 或完整端点。
- 请求超时：连接 15s，写 30s，读 180s（流式由空闲超时控制）。
- 网络客户端按供应商创建：普通配置使用全局安全客户端；开启「允许 HTTP」或「跳过证书校验」的配置使用独立客户端，连接池隔离。

#### 错误映射（已实现）

- 401 / 403：密钥无效或没有权限。
- 402：余额不足。
- 429：请求过于频繁。
- 5xx：服务暂时不可用。
- 其他：透传服务商 `error.message`，截断到 200 字符。

### 5.5 对话编排

#### 发送时序（当前）

```text
ChatViewModel.send()
  → 读取会话的 providerId / modelId，解析 ActiveProvider
  → 读取会话 expertId，解析专家与规则 `[x]`
  → 校验模型、Key（OpenAI 兼容允许空 Key）、图片 / 附件规则、专家搜索规则
  → 澄清门控（专家 CLARIFY 规则 + 全局模式 + 编辑 / 附件 / 跳过语）：
      命中硬性跳过 → 现有发送链路
      ANALYZING → 8s 超时判定请求（无 tools、temperature 0.2、≤1200 输出）
        失败 / 无需澄清 / 0 个有效问题 → 静默降级为直接回答
        需要澄清 → 写入 AWAITING 记录 + 多 tab 作答卡片
          → 作答 / 跳过 / 取消后才能继续发送
          → 作答后 answersJson 与 answersText 落库，再进入 performSend
  → performSend：写入原文 user message，回写 clarification.messageId
  → 读取草稿附件：压缩图片 / 提取文档文本（IO 线程）
  → 写入 user message + attachments
  → 创建 assistant placeholder（status=streaming）
  → buildApiMessages：按 token 预算保留最近消息（最少 4 条），system prompt + 工具预留
     无专家：旧版基础提示词
     有专家：专家原文 + 已启用规则；规则全关时只有专家原文 `[x]`
     文档以 <document> 包裹；图片转 Base64；附件 token 计入预算
  → 搜索开启（专家搜索规则允许）：
      system prompt 注入当前时间与时区 `[x]`
      声明 web_search 工具
  → streamChat 收集事件：
      Delta → 更新 streamingContent
      Reasoning → 累积 reasoning
      ToolCallsReady → 执行搜索，最多 3 轮、每轮 2 条查询
      Failed / Completed
  → 解析 [n] 引用，写入 citations
  → 更新 assistant 消息（completed / failed / stopped）
  → UI 渲染完成态
```

#### 待做与已完成

- `[x]` **上下文预算**：`TokenEstimator` + 128k 默认预算 + 裁剪提示。
- `[x]` **超限重试**：上下文超限时自动缩小预算重试一次。
- `[x]` **搜索时间注入**：见 FR-CHAT-06。
- `[x]` **继续生成**：流式中断后保留已接收内容，支持从断点继续。
- `[x]` **持久化节流**：流式过程中每 5s 落库一次，并在完成 / 停止 / 失败时保存最终状态。
- `[x]` **重试动作**：错误条提供「去设置」「重试」；「继续生成」已做。

#### 生成取消

- ViewModel 持有 `Job`，停止时 `cancel()`。
- 取消时在 `NonCancellable` 上下文保存已接收内容，状态记为 `stopped`。
- 取消后不产生错误提示。

### 5.6 搜索编排

#### 接口（当前）

```kotlin
data class SearchConfig(
    val kind: SearchKind,
    val deepSeekApiKey: String,
    val deepSeekBaseUrl: String,
    val bochaApiKey: String,
    val bochaBaseUrl: String = "https://api.bocha.cn",
    val count: Int = 5,
    val fetchContent: Boolean = true,
    val timeoutMs: Long = 8_000,
    val freshness: String = "noLimit",
)

class SearchService {
    suspend fun search(config: SearchConfig, query: String, originalQuestion: String): SearchOutcome
    suspend fun fetchTop(config: SearchConfig, results: List<SearchResult>): Map<String, String>
}
```

#### 流程（当前）

1. 搜索开启时，模型按需调用 `web_search`。
2. 每轮最多执行 2 条查询，并发请求当前搜索提供商。
3. 去重（按 URL）→ 按相关度 / 返回顺序排序 → 最多保留 8 条。
4. DeepSeek 且正文抓取开启时，对前 3 条并发调用 Fetch，单篇截断 4,000 字符；失败回退摘要。
5. 注入格式：

```text
<search_results>
[1] 标题
URL: https://...
摘要: ...
正文: ...（开启抓取时）
[2] ...
</search_results>
```

6. 从最终 Markdown 提取 `[n]`，写入 citations；忽略越界索引；同一来源只保留一条。
7. 全部失败时回传 `search_unavailable`，模型据此声明。

#### 搜索提供商配置 `[x]`

- 固定 DeepSeek / Bocha 两项。
- DeepSeek 默认复用锁定供应商的 Key 与 Base URL；搜索面板可覆盖。
- Bocha 使用独立 Key。
- 配置写入 `SettingsStore`；Key 存 `SecretStore`。
- 测试搜索：固定查询，展示返回条数与错误信息。
- `[ ]` 首次启用搜索时展示隐私提示。

#### 时间注入 `[x]`

- 搜索开启时，system prompt 追加当前时间、时区、UTC 偏移。
- 生成查询时把「今天 / 本周 / 最新」等相对时间转换为绝对日期。
- 搜索关闭时不强制注入。

### 5.7 附件管道（规划）

```text
选择文件
  → 复制到 filesDir/attachments/{conversationId}/
  → 识别类型
      ├─ 图片：读取尺寸 → 压缩（长边 1568，JPEG 85）→ 生成缩略图
      ├─ PDF：PdfBox 提取文本
      │        └─ 无文本层 → PdfRenderer 渲染前 10 页为 JPEG
      ├─ DOCX：ZipInputStream 读取 word/document.xml → XmlPullParser 提取 <w:t>
      └─ 文本：UTF-8 读取（非法编码回退 GBK）
  → 生成 extractedText（截断至 40k 字符）
  → 构建 ContentPart
```

- 解析在 `Dispatchers.IO` 执行，UI 显示「正在读取文档…」。
- 大文件先复制再解析，避免 SAF URI 权限失效。
- 图片压缩使用 `BitmapFactory` + `inSampleSize` 两级采样，避免 OOM。
- 单条消息总附件大小上限 30MB，超出阻止发送。
- 附件 token / 字符计入上下文预算。

协议映射：

- OpenAI 兼容：`image_url` + data URL；文本作为普通 content。
- OpenAI Responses：Responses 图片 / 文本 part。
- Anthropic：`source: {type: base64, media_type, data}`。
- 文档统一走本地文本提取，不依赖服务商原生 PDF 能力。

### 5.8 Markdown 渲染

- 使用 commonmark-java 解析，转换为自定义 `MdBlock`，Compose 按块渲染。
- 支持标题、段落、列表与任务列表、引用、代码块、表格（对齐与自适应列宽）、图片（块级与段落内行内缩略图）、链接（含裸 URL 自动识别）、删除线、常见内联 HTML（`br`、`b`、`i`、`del`、`u`、`sup`、`sub`）与引用上标；链接仅允许 HTTP/HTTPS。
- Markdown 文本支持长按选择，代码块保留独立复制按钮。
- 代码高亮由 `CodeHighlighter` 完成：覆盖 Kotlin、Java、Python、JS/TS、C/C++、C#、Go、Rust、Swift、Shell、SQL、JSON、YAML、TOML、Ruby、PHP、Dart、Lua、R、PowerShell、HTML/XML、CSS 等常见语言；未闭合字符串在换行处截断，避免流式期间污染后续文本。
- 流式渲染策略：维护完整文本 buffer，UI 更新按 50ms 合并；解析在后台线程执行并复用已完成块，只重解析尾部窗口，新结果完成前保留上一次渲染结果；结束时始终渲染完整内容；CommonMark 支持未闭合代码块。
- 块级动效参数化，未变化的块跳过重组；流式表格冻结列宽，结束后统一校准。
- 数学公式支持 `$...$`、`$$...$$`、`\(...\)` 与 `\[...\]`；CommonMark 解析前以保护状态机排除代码、链接 URL 和图片地址，处理转义美元、货币及未闭合流式尾部。
- 公式使用 RaTeX 原生 Rust + Canvas 在 Default 线程解析与栅格化，Bitmap 结果缓存上限 16MB；不使用 WebView、CDN 或远程脚本。行内公式使用带缓存的 `ReplacementSpan` 对齐基线；块公式支持居中、横向滚动、复制源码和失败回退；TalkBack 朗读“数学公式 + LaTeX 源码”，颜色跟随纸张深浅色与字号。

### 5.9 密钥与安全

- Keystore 生成 AES-256-GCM 密钥，密文格式 `iv(12B) + ciphertext`，Base64 存入内部存储。
- 密钥别名与数据库分离；卸载应用即失效。
- 禁止将 Key 写入 Room、日志、崩溃信息、备份。
- Debug 网络日志对鉴权头脱敏，仅输出方法、URL、状态码、耗时。
- 外部链接仅允许 `http/https`；拒绝 `intent://`、`file://`。
- 导出 Markdown 时不包含 API Key；导出前提示包含对话内容。
- `.env` 必须在 `.gitignore` 中；构建脚本不得打印 Key。
- Release 构建不内置任何 Key。

#### 明文 HTTP 与跳过证书校验（已实现）

- Manifest 设置 `android:usesCleartextTraffic="true"`，应用层默认拒绝非 HTTPS。
- 仅当供应商 `allowCleartext=true` 时放行 `http://`。
- 仅当 `allowInsecureTls=true` 时，为该供应商创建独立 OkHttpClient：

```kotlin
val trustAll = object : X509TrustManager {
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

OkHttpClient.Builder()
    .sslSocketFactory(
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustAll), SecureRandom())
        }.socketFactory,
        trustAll,
    )
    .hostnameVerifier { _, _ -> true }
    .build()
```

- 独立连接池与缓存，不与安全客户端混用。
- 开启任一开关需二次确认；列表和对话页持续显示「非安全连接」。
- 任意供应商均可开启，二次确认时不区分预设；Ollama / LM Studio 预设填入 `10.0.2.2` 的 HTTP 端点并提示开启。

### 5.10 性能

| 指标 | 目标 |
| --- | --- |
| 冷启动（中端机，到可输入） | ≤ 1.5s |
| 热启动 | ≤ 400ms |
| 首 token 渲染延迟 | ≤ 网络首包 + 300ms |
| 流式滚动帧率 | ≥ 55fps（60Hz） |
| 100 条消息会话内存 | ≤ 250MB |
| APK 体积（arm64 release） | ≤ 15MB |
| 长按 / 滑动响应 | ≤ 100ms |

策略：

- 启动：SplashScreen 保持纸色；数据库首帧后异步打开。
- 列表：LazyColumn + 稳定 key；历史分页每页 30 条。
- 流式：文本合并节流 50ms；Markdown 解析在后台执行并按最新内容合并；未完成块纯文本渲染。
- 图片：消息列表使用压缩发送图（长边 ≤ 1568px），全屏查看才加载原图；Coil 按显示尺寸采样。
- 动画：只动 alpha / translation / scale；纸纹静态缓存。
- 基线测试：Macrobenchmark 覆盖启动、设置页滚动与长回答流式 Markdown（`:baselineprofile` 模块）。

### 5.11 测试

#### 当前覆盖

| 文件 | 覆盖 |
| --- | --- |
| `ModelDefaults2026Test` | 2026 模型默认值、非对话模型过滤、显示名回退 |
| `ModelFallbackTest` | 禁用默认模型后的回退选择 |
| `CitationParserTest` | 引用 `[n]` 解析、越界 / 重复 / 非数字边界 |
| `ContextBudgetTest` | Token 估算、128k 预算、历史裁剪、最少保留、搜索两态与历史 `FORCE` 兼容 |
| `ContextComposerTest` | 摘要预算、最近原文条数、问答边界、小历史回退、分支胶囊选择、附件压缩输入 |
| `GenerationOverridesTest` | 参数范围、全局 / 会话解析、恢复默认、模型输出回退、协议能力 |
| `ConversationMarkdownTest` | 会话 Markdown 导出、来源列表、空占位跳过、文件名清洗 |
| `AttachmentBudgetTest` | 图片固定 token、文档文本 token 估算 |
| `MarkdownParserTest` | CommonMark 回归、四种公式定界符、多公式、转义美元、货币、代码 / 链接排除、未闭合流式公式 |
| `CodeHighlighterTest` | Kotlin / Python / SQL / JSON / HTML 高亮、未闭合字符串、未知语言回退 |
| `TableColumnWidthTest` | 短列保持、长列压缩、等比拉伸、最小宽度与无界宽度 |
| `SearchProviderPolicyTest` | 搜索提供商启用 / 禁用、Key 检查与回退 |
| `MotionPolicyTest` | 系统移除动画与低端机动效上限 |
| `ConnectionTesterTest` | 连接测试遵循模型流式能力 |
| `ChatCompletionsClientTest` | SSE 文本、EOF 中断、非流式响应、输出上限、工具调用、图片 payload、错误映射、取消 |
| `DeepSeekResponsesClientTest` | SSE 文本 / reasoning、EOF 中断、非流式响应、输出上限、工具调用、图片 payload、错误映射 |
| `AnthropicClientTest` | SSE 文本 / thinking、EOF 中断、非流式响应、输出上限、工具调用、图片 payload、错误映射 |
| `TokenUsageParsingTest` | 三协议流式 / 非流式真实用量、空 choices 分片、累计输出与 OpenAI 兼容降级 |
| `UsageHeatmapTest` | 年度网格对齐、未来日期隐藏、日期用量关联与汇总 |
| `UsageBackupCodecTest` | 统计记录备份往返与数据库版本 |
| `DeepSeekSearchClientTest` | 搜索 / Fetch 请求与响应、排序、HTTPS 限制、错误映射 |
| `BochaSearchClientTest` | 搜索请求、`datePublished`、HTTPS 限制、未配置 Key |
| `SearchServiceTest` | 超时、单条失败、全部失败、Fetch 跳过 |
| `ChatViewModelTest` | 清空竞态、会话切换、继续生成不建分支、活动分支请求隔离、编辑与重写保留旧消息、自动 / 手动 Compact、失败回退、分支摘要隔离、全局及会话生成参数、流式持久化、离线输入、模型参数、超限重试（仪器测试） |
| `ConversationBranchTest` | 同级分支、深层后代切换、附件引用、失败 / 停止节点、活动路径导出（仪器测试） |
| `ContextCapsuleViewTest` | 手动 Compact、胶囊展开、重压缩与确认删除（Compose UI） |
| `GenerationParamsEditorTest` | 数值参数与推理等级保存、恢复默认（Compose UI） |
| `ProviderRepositoryTest` | 名称校验、不可用模型、锁定协议、密钥存取（仪器测试） |
| `ChatDaoTest` | DAO、字面量搜索、同时间戳顺序、级联删除、附件排序（仪器测试） |
| `UsageRepositoryTest` | 真实 / 未回报用量聚合、用途筛选、继续生成归类、清除与中断恢复（仪器测试） |
| `UsageStatsPageTest` | 热力图选日、指标切换与清除确认（Compose UI） |
| `DatabaseMigrationTest` | 迁移 1→11、线性消息转消息树、摘要表、会话生成参数与统计表创建（仪器测试） |
| `PaperComposerTest` | 发送、停止、离线禁用、工具能力、附件菜单、搜索开关（Compose UI） |
| `MessageItemTest` | 来源、AI 标识、文档附件、分支序号与禁用状态（Compose UI） |
| `MarkdownViewTest` | 既有 Markdown 回归、行内 / 块级公式、源码复制、失败回退、横向滚动、深色与 200% 字号、TalkBack 语义、50 条公式混合长回答（Compose UI） |
| `SearchProvidersPageTest` | 提供商开关、保存回退（Compose UI） |
| `AddProviderPageTest` | 新增供应商表单（Compose UI） |

#### 待补

| 层 | 工具 | 覆盖 |
| --- | --- | --- |
| 数据库 | Room in-memory + MigrationTestHelper | FTS 索引、更多异常迁移路径 |
| UI | Compose UI Test | 危险开关（随 7.4 暂缓）、完整 TalkBack 朗读顺序 |
| 性能 | Macrobenchmark + Baseline Profile | 真机启动、滚动、流式回归与 profile 重新生成 |

#### 调试入口（后续）

- 显示 token 估算与裁剪结果。
- 显示原始 SSE 事件（脱敏）。
- 显示当前搜索请求与耗时。
- 切换「无动效」强制模式。
- 导出当前会话 JSON。

---

## 6. 项目结构（当前实际）

```text
app/src/main/java/com/paperchat/
├── PaperChatApp.kt
├── MainActivity.kt
├── AppContainer.kt
├── data/
│   ├── AttachmentEntity.kt
│   ├── ChatDao.kt
│   ├── ConversationEntity.kt
│   ├── ConversationMarkdown.kt
│   ├── ConversationRepository.kt
│   ├── CitationEntity.kt
│   ├── DatabaseMigrations.kt
│   ├── PaperChatDatabase.kt
│   ├── ProviderDao.kt
│   ├── ProviderEntity.kt
│   ├── ProviderRepository.kt
│   ├── StorageManager.kt
│   ├── attachments/
│   │   ├── AttachmentBudget.kt
│   │   ├── AttachmentProcessor.kt
│   │   ├── AttachmentStore.kt
│   │   └── DraftAttachment.kt
│   ├── ContextCapsuleEntity.kt
│   ├── ContextCapsuleDao.kt
│   ├── backup/
│   │   ├── BackupModels.kt
│   │   ├── BackupCodec.kt
│   │   ├── BackupDao.kt
│   │   └── BackupService.kt
│   ├── context/
│   │   ├── ContextBudget.kt
│   │   └── ContextComposer.kt
│   ├── model/
│   │   ├── ModelDefaults.kt
│   │   └── ModelFallback.kt
│   ├── settings/
│   │   ├── GenerationOverrides.kt
│   │   ├── MotionPolicy.kt
│   │   ├── SecretStore.kt
│   │   └── SettingsStore.kt
│   └── usage/
│       ├── UsageRecordEntity.kt
│       ├── UsageDao.kt
│       ├── UsageRepository.kt
│       └── UsageRecorder.kt
├── feature/
│   ├── backup/
│   │   ├── BackupViewModel.kt
│   │   └── BackupRestoreDialog.kt
│   ├── chat/
│   │   ├── AttachmentViews.kt
│   │   ├── ChatScreen.kt
│   │   ├── ChatUiState.kt
│   │   ├── ChatViewModel.kt
│   │   ├── ContextCapsuleView.kt
│   │   ├── GenerationParamsEditor.kt
│   │   ├── ConversationsPage.kt
│   │   ├── MessageItem.kt
│   │   ├── PaperComposer.kt
│   │   ├── PaperTopBar.kt
│   │   ├── SearchProvidersPage.kt
│   │   └── SettingsPage.kt
│   ├── providers/
│   │   ├── ProvidersPage.kt
│   │   ├── ProviderDetailPage.kt
│   │   ├── AddProviderPage.kt
│   │   └── ProvidersViewModel.kt
│   └── usage/
│       ├── UsageStatsPage.kt
│       ├── UsageStatsViewModel.kt
│       └── UsageHeatmap.kt
├── network/
│   ├── LlmClient.kt
│   ├── LlmClientFactory.kt
│   ├── ChatCompletionsClient.kt
│   ├── DeepSeekResponsesClient.kt
│   ├── AnthropicClient.kt
│   ├── ConnectionTester.kt
│   ├── ProviderProtocol.kt
│   ├── models/ModelListClient.kt
│   └── search/
│       ├── SearchService.kt
│       ├── SearchModels.kt
│       ├── SearchHttp.kt
│       ├── DeepSeekSearchClient.kt
│       └── BochaSearchClient.kt
├── ui/
│   ├── component/
│   │   ├── PaperForm.kt
│   │   ├── InkDots.kt
│   │   └── ...
│   ├── markdown/Markdown.kt
│   ├── motion/
│   │   ├── InkPageTransition.kt
│   │   ├── InkDissolve.kt
│   │   └── Motion.kt
│   ├── paper/PaperBackground.kt
│   └── theme/
│       ├── Color.kt
│       ├── Type.kt
│       └── Theme.kt
└── test/java/com/paperchat/
    ├── data/attachments/AttachmentBudgetTest.kt
    ├── data/context/ContextBudgetTest.kt
    ├── data/ConversationMarkdownTest.kt
    ├── data/model/ModelDefaults2026Test.kt
    ├── data/model/ModelFallbackTest.kt
    ├── data/settings/MotionPolicyTest.kt
    ├── network/AnthropicClientTest.kt
    ├── network/ChatCompletionsClientTest.kt
    ├── network/DeepSeekResponsesClientTest.kt
    ├── network/search/BochaSearchClientTest.kt
    ├── network/search/CitationParserTest.kt
    ├── network/search/DeepSeekSearchClientTest.kt
    ├── network/search/SearchProviderPolicyTest.kt
    ├── network/search/SearchServiceTest.kt
    └── ui/markdown/
        ├── CodeHighlighterTest.kt
        ├── MarkdownParserTest.kt
        └── TableColumnWidthTest.kt

app/src/androidTest/java/com/paperchat/
├── data/
│   ├── ChatDaoTest.kt
│   └── DatabaseMigrationTest.kt
├── feature/
│   ├── chat/
│   │   ├── MessageItemTest.kt
│   │   ├── PaperComposerTest.kt
│   │   └── SearchProvidersPageTest.kt
│   └── providers/AddProviderPageTest.kt
└── ui/markdown/MarkdownViewTest.kt

baselineprofile/
├── build.gradle.kts
└── src/main/java/com/paperchat/baselineprofile/
    ├── BaselineProfileGenerator.kt
    ├── MarkdownStreamBenchmark.kt
    ├── ScrollBenchmark.kt
    └── StartupBenchmark.kt

app/src/release/generated/baselineProfiles/baseline-prof.txt
.github/workflows/release.yml
docs/PRIVACY.md
docs/RELEASE.md
```

约定：

- 每个 feature 一个 UiState + UiEvent / callback；ViewModel 不持有 Compose 类型。
- 设计系统组件不依赖业务模型。
- Provider 适配器不抛异常，统一返回可读错误事件。
- 所有时间戳为 UTC epoch millis，展示时本地化。

---

## 7. 里程碑与执行看板

### 7.1 已完成

- `[x]` 纸面视觉、纸纹、桌面阴影、启动纸面展开
- `[x]` 墨散页面转场 `InkPageTransition`
- `[x]` 深色「夜纸」模式
- `[x]` DeepSeek Responses 流式对话、停止、重新生成、复制
- `[x]` 自研块级 Markdown 渲染（标题、段落、列表、引用、代码块、表格、图片）
- `[x]` 供应商动态管理：列表、详情、新增、删除、设默认
- `[x]` 三种协议：OpenAI 兼容、OpenAI Responses、Anthropic
- `[x]` DeepSeek 锁定供应商、SiliconFlow 预置
- `[x]` 模型自动拉取、2026 默认能力值、启用 / 默认 / 编辑 / 隐藏 / 自定义
- `[x]` 会话级模型选择
- `[x]` 连接测试
- `[x]` 供应商启用 / 禁用、刷新模型使用当前表单、刷新失败重试、自定义 chip 修复
- `[x]` DeepSeek Search + Fetch、Bocha、条目数设置
- `[x]` 搜索开 / 关两态，移除强制搜索
- `[x]` 搜索提供商独立面板（端点 / Key / 条目数 / 超时 / 正文抓取 / freshness / 测试搜索）
- `[x]` 搜索时间与时区注入
- `[x]` 上下文预算、裁剪提示、最少保留 2 轮
- `[x]` 错误条「去设置 / 重试」、回到最新按钮与新消息计数
- `[x]` 引用上标、来源列表、来源持久化
- `[x]` 会话列表、新建、选择、删除、自动标题
- `[x]` 会话搜索（标题 / 预览 / 消息内容）、置顶、重命名、清空全部
- `[x]` 会话最后消息预览与排序（置顶优先）
- `[x]` 单会话导出 Markdown（系统文件选择器）
- `[x]` Room 持久化、Keystore 加密
- `[x]` Debug `.env` 注入（DeepSeek / Bocha / SiliconFlow）
- `[x]` PRD 重写为 v0.5（供应商 / 模型动态管理版）
- `[x]` 版本策略落地：`0.4.0-2`，仅 Debug
- `[x]` 多供应商 / 模型管理重构已提交（`9d96329`）
- `[x]` Anthropic 思考块工具续轮修复已提交（`176f849`）

### 7.2 P0 · 先收尾当前这轮

- `[x]` 提交当前多供应商 / 模型管理重构
- `[x]` 修复新增供应商页「自定义」chip 永远未选中
- `[x]` 修复供应商详情「刷新模型」使用已保存数据、忽略未保存表单
- `[x]` 增加供应商启用 / 禁用开关
- `[x]` 模型刷新失败增加重试入口
- `[x]` 避免 Flow 观察与手动写 `models` 的状态覆盖
- `[x]` 搜索改为开 / 关两态，移除「强制搜索」
- `[x]` 历史 `FORCE` 会话按「搜索开」处理
- `[x]` 搜索开启时注入当前时间与时区
- `[x]` 搜索提供商独立配置面板（固定 DeepSeek / Bocha）
- `[x]` 搜索提供商支持编辑端点、Key、条目数、超时、正文抓取 / freshness
- `[x]` 添加「测试搜索」
- `[x]` 首次启用搜索隐私提示
- `[x]` 核对引用点击滚动与高亮
- `[x]` TokenEstimator + 128k 上下文预算
- `[x]` 上下文裁剪提示「已省略较早的 N 条消息」
- `[x]` 上下文超限自动裁剪并重试一次
- `[x]` 错误恢复动作：去设置、重试、继续生成
- `[x]` 自动滚动「回到最新」按钮 + 新消息计数
- `[x]` 消息引用到输入框、编辑重发
- `[x]` 会话重命名、摘要预览、置顶
- `[x]` 会话搜索（LIKE）、清空全部、导出 Markdown
- `[x]` 设置页补齐外观 / 对话 / 数据 / 关于
- `[x]` 首次启动引导、无 Key 引导
- `[x]` AI 生成内容标识
- `[x]` 多模态附件：attachments 表、文件存储、级联删除、孤儿清理
- `[x]` 图片相册 / 相机、压缩、单条 4 张、视觉能力开关
- `[x]` PDF 文本层与扫描页、DOCX、TXT / MD 提取
- `[x]` 三协议多模态映射、附件预算、附件卡片与全屏查看
- `[x]` 附件消息渲染、保存到相册、非视觉模型降级
- `[x]` 搜索提供商启用 / 禁用、快捷菜单禁用态与默认回退
- `[x]` 系统字号 200% 布局、TalkBack 语义、48dp 触控、系统移除动画与手动动效选项
- `[x]` 单元 / 网络 / 搜索 / Markdown / 引用测试，Room DAO、迁移 1→5、Compose UI 测试
- `[x]` R8 + resource shrink、Baseline Profile、Macrobenchmark、GitHub Releases 工作流、隐私政策
- `[x]` 版本升至 `0.4.0-5`

### 7.3 P1 · 多模态

- `[x]` 新建 `attachments` 表、`FileStore`、会话目录、级联删除
- `[x]` 启动时孤儿文件清理
- `[x]` Photo Picker / 相机选图
- `[x]` 图片压缩（长边 1568、JPEG 85、≤ 3MB）
- `[x]` 单条最多 4 张、发送前预览 / 删除
- `[x]` 按 `supportsVision` 显示 / 隐藏图片入口
- `[x]` 图片消息渲染、全屏缩放、保存到相册
- `[x]` PDF 文本层提取（PdfBox）
- `[x]` PDF 扫描页渲染（PdfRenderer，最多 10 页）
- `[x]` DOCX 文本提取
- `[x]` TXT / MD 读取与编码回退
- `[x]` 单文件 20MB、提取文本 40k 字符限制
- `[x]` 附件卡片、消息内附件展示
- `[x]` OpenAI / Responses / Anthropic 多模态协议映射
- `[x]` 附件字符 / token 计入上下文预算

### 7.4 P1 · 本地模型与网络选项

- `[x]` `providers` 增加 `allowCleartext` / `allowInsecureTls`（Room v6）
- `[x]` Ollama / LM Studio 预设
- `[x]` 按供应商创建独立 OkHttpClient
- `[x]` Manifest `usesCleartextTraffic` + 应用层默认拒绝明文
- `[x]` 跳过证书校验的独立 TrustManager / HostnameVerifier
- `[x]` 危险开关二次确认
- `[x]` 列表与对话顶栏「非安全连接」标记
- `[x]` 连接测试区分 DNS、拒绝、超时、证书、401

### 7.5 P1 · 搜索增强

- `[x]` DeepSeek 搜索 Key / 端点覆盖逻辑与回退
- `[x]` Bocha `freshness` 设置
- `[x]` 搜索超时设置
- `[x]` 搜索提供商设为默认
- `[x]` 删除旧的全局 Bocha Key 设置入口（迁移到搜索提供商面板）
- `[x]` 搜索失败轻量提示与降级文案核对
- `[x]` 搜索提供商启用 / 禁用状态
- `[x]` 首次启用搜索隐私提示

### 7.6 P1 · 设置、引导与无障碍

- `[x]` 外观：10 种纸张背景 / 深色跟随 / 字号
- `[x]` 对话：上下文预算 / 自动 Compact / 最近原文条数 / 压缩模型与提示词 / 自动标题 / 保持键盘 / 流式开关
- `[x]` 生成参数：全局默认 / 会话覆盖 / 推理等级与思考预算 / 恢复默认
- `[x]` 数据：本地备份与恢复 / 存储占用 / 清理缓存 / 删除全部会话
- `[x]` 关于：版本 / 隐私政策 / 开源许可 / 反馈
- `[x]` 首次启动说明：AI 可能出错、数据仅存本地、搜索发给第三方
- `[x]` 固定精简强度翻页覆盖，设置页不提供重复动效选项
- `[x]` 字体缩放 200% 布局验证
- `[~]` TalkBack 语义与朗读顺序（语义、角色、开关状态已补；完整朗读回归待做）
- `[x]` 48dp 触控区域检查
- `[x]` 系统「移除动画」与手动动效选项

### 7.7 测试补全

- `[x]` 增加 `mockwebserver`、`truth`、`turbine`、`room-testing`、Compose UI Test 依赖
- `[x]` OpenAI 兼容 SSE 解析、工具调用增量、取消
- `[x]` OpenAI Responses SSE 解析、工具调用、reasoning
- `[x]` Anthropic SSE 解析、工具调用
- `[x]` 错误映射 401 / 402 / 429 / 5xx
- `[x]` DeepSeek Search / Fetch 请求与响应
- `[x]` Bocha 请求与响应、`datePublished` 解析
- `[x]` 搜索超时、部分失败、全部失败降级
- `[x]` TokenEstimator 与上下文裁剪（`ContextBudgetTest`）
- `[x]` 上下文超限错误识别（`ContextOverflowTest`）
- `[x]` 搜索开 / 关与历史 `FORCE` 兼容
- `[x]` 会话 Markdown 导出格式与文件名清洗
- `[x]` 附件预算估算（`AttachmentBudgetTest`）
- `[x]` 引用解析边界（越界、重复、非数字）
- `[x]` Markdown 块解析与流式尾块（`MarkdownParserTest`）
- `[x]` Room DAO、级联删除、默认模型回退（`ChatDaoTest` / `ModelFallbackTest`）
- `[x]` 备份 ZIP 往返、恶意路径、重复条目、未知版本、附件校验与无密钥导出（`BackupCodecTest`）
- `[x]` 合并 / 重复 / 替换恢复、附件与密钥处理、全部分支及活动叶、摘要胶囊、全局及会话生成参数、失败回滚及恢复对话框（`BackupServiceTest` / `BackupRestoreDialogTest`）
- `[x]` 数据库迁移 1→12，旧线性消息自动补齐父子链并创建摘要表、会话生成参数字段、使用统计表与澄清表，同时回填旧专家规则（`DatabaseMigrationTest`）
- `[~]` Compose UI：发送、停止、搜索开关、来源、供应商表单、搜索提供商开关已覆盖；危险开关随 7.4 暂缓

### 7.8 Release 工程

- `[x]` Release 签名配置（`keystore.properties` 模板；未配置时产出未签名 APK）
- `[x]` R8 + resource shrink（Release 约 15MB）
- `[x]` Baseline Profile（`:baselineprofile` 生成到 `app/src/release/generated`）
- `[x]` Macrobenchmark（启动、设置页滚动与流式 Markdown）
- `[~]` GitHub Releases：工作流、签名 APK、SHA-256 与 Release Notes 已配置；需仓库 secrets 与 remote 后实际执行
- `[x]` 隐私政策与 AI 内容标识（`docs/PRIVACY.md`）
- `[~]` Android 15 / 16 回归（API 36 模拟器已回归；API 35 真机待做）

### 7.9 已知问题

- `MessageEntity` 缺少 usage / tool_calls 字段，调试与统计能力有限。
- `SettingsStore` 使用 SharedPreferences，与旧文档中的 DataStore 不一致；当前不作为阻塞项。
- 2026 模型默认值表为静态规则，需要随服务商模型更新复核。
- 保存供应商后不会自动刷新模型列表，需要手动点「刷新」。
- 搜索提供商面板与设置页都保留「默认搜索提供商 / 条目数」，属于快速设置与完整配置的双入口。
- 应用内动效强度已跟随系统「移除动画」，低端机会把动效上限降到「精简」；完整 TalkBack 朗读回归仍待做。
- 外观与对话偏好随设置页「保存」一次性生效，暂未做即时预览。
- 导出 Markdown 不包含附件文件；附件 zip 导出仍未实现。
- 扫描版 PDF 按页面生成图片附件，单条消息图片总数上限 10，超出部分会提示并丢弃。
- 相机依赖系统相机应用（FileProvider 临时文件），未声明 CAMERA 权限。
- 设置页「清理缓存」只清理临时缓存与相机临时文件，不删除已发送的附件。
- 图片本地查看使用原图，发送使用压缩图；消息列表的缩略图由 Coil 即时解码，未单独生成缩略图文件。
- Baseline Profile 当前在模拟器上生成，正式发布前建议在代表机型重新生成。
- Release 签名依赖本地 `keystore.properties` 或 CI secrets；未配置时只产出未签名 APK。
- Macrobenchmark 在模拟器上运行时会抑制 `EMULATOR` 错误，数值仅供回归参考；正式性能数据使用真机。
- 200% 字号在模拟器上完成主要页面验证；TalkBack 完整朗读顺序与 48dp 触控仍建议在真机复核。

---

## 8. v1.0 验收标准

1. 冷启动到可输入 ≤ 1.5s（2025 年后的中端机）。
2. 新建会话 → 发送 → 流式回答 → 完成，全流程无阻塞。
3. 停止、重试、重新生成、复制均可正常工作。
4. Markdown 基础语法、表格、代码块渲染正确，长回答滚动无明显掉帧。
5. Debug 构建使用 `.env` 的 DeepSeek Key 可直接完成对话；`BOCHA_API_KEY` / `SILICONFLOW_API_KEY` 存在时对应功能自动可用。
6. DeepSeek Search 为默认搜索提供商，Bocha 可在搜索提供商面板切换；两者都能返回来源并在回答中正确引用。
7. 搜索条目数可在 3–10 之间调整，实际请求与 UI 一致。
8. 搜索为开 / 关两态；开启后不强制检索；搜索关闭时不声明工具。
9. 搜索开启时，系统提示包含当前时间与时区；相对时间查询能转换为明确日期。
10. 正文抓取默认开启；关闭后不发起 Fetch 请求，搜索仍正常返回来源。
11. 图片与 PDF 可作为输入；支持视觉的模型能正确描述图片；PDF 文本能被提问。
12. 会话可新建、切换、重命名、置顶、删除、清空全部；搜索能命中标题、预览与消息内容；单会话可导出 Markdown。
13. 深色模式、字号缩放、减少动效均正常，无布局破裂。
14. API Key 不出现在日志、数据库、导出文件中；Release APK 不包含 `.env` 中的 Key。
15. 断网、错误 Key、402 余额不足、429 限流、流式中断均有明确提示与恢复路径。
16. `[x]` Ollama / LM Studio 可通过局域网 HTTP 连接；开启跳过证书校验后可连接自签名 HTTPS 服务。
17. 通过 Android 15 / 16 两档设备的基础回归。
18. 版本名符合 `n.n.n-x`，Debug APK 可覆盖安装。

---

## 9. 风险

| 风险 | 影响 | 缓解 |
| --- | --- | --- |
| DeepSeek Search / Fetch 接口较新 | 字段或限流可能调整 | 适配层隔离、契约测试、错误降级、可切换 Bocha |
| Release 用户未配置 Bocha Key | 搜索提供商只有 DeepSeek | 搜索面板标记「未配置」；DeepSeek 搜索可独立工作 |
| DeepSeek 搜索按次计费 | 用户成本 | 默认 5 条、最多 2 条查询、正文抓取可关闭、设置中说明 |
| 正文抓取默认开启增加费用与延迟 | 回答变慢、成本上升 | 仅抓前 3 条、每篇 4,000 字符、8s 超时、失败回退摘要、提供关闭开关 |
| 自研 Markdown 渲染工作量大 | 拖延 M1 | 先覆盖常见语法；表格已完成；语法高亮后置 |
| 三家协议流式与工具差异 | 适配复杂、边界多 | 统一中间模型 + MockWebServer 契约测试 |
| 流式渲染卡顿 | 核心体验受损 | 块级解析、节流、稳定 key、纯文本渲染未完成块 |
| PDF 解析库体积与兼容 | APK 膨胀、OOM | PdfBox 提取文本 + PdfRenderer 渲染扫描页；限制页数与大小 |
| 低端机动效掉帧 | 纸感变卡顿 | 静态纸纹、优化渲染成本；用户可显式选择精简，不自动改变选择 |
| 内置开发 Key 泄露 | 费用被盗刷 | 仅 Debug 注入、`.env` 忽略、Release 不内置、Key 可轮换 |
| 明文 HTTP / 跳过证书校验被滥用 | 中间人攻击 | 默认关闭、二次确认、按供应商隔离、持续标记、公网预设隐藏开关 |
| 搜索提供商固定为两家 | 覆盖不足 | v1.0 明确只做 DeepSeek + Bocha；后续重新评估，不开放自定义入口 |
| 上下文估算误差 | 超限失败 | 保守估算、默认 128k 预算、自动裁剪、失败重试一次 |
| 模型默认值表过时 | 能力标记错误 | 规则集中管理、可手动覆盖、随模型更新复核 |

---

## 10. 决策记录与待确认

### 10.1 已确认

| 编号 | 决策 |
| --- | --- |
| D-01 | 搜索提供商内置 DeepSeek 与 Bocha，支持设置返回条目数 |
| D-02 | 应用名使用 PaperChat（包名暂定 `com.paperchat`） |
| D-03 | 预制 DeepSeek，对话与搜索可共用 `.env` 中的 `DEEPSEEK_API_KEY` |
| D-04 | 默认搜索提供商为 DeepSeek |
| D-05 | 语音输入与朗读列入后续，v1.0 不做 |
| D-06 | 本地备份与恢复已按 D-23 实现；定时备份、外部平台导入和跨设备同步列入后续 |
| D-07 | 最低版本提高到 Android 15（API 35） |
| D-08 | 数学公式列入后续，v1.0 不做 |
| D-09 | 支持 Ollama / LM Studio；服务地址可显式允许 HTTP、跳过 HTTPS 校验 |
| D-10 | v1.0 不做任何分享能力 |
| D-11 | Release 构建不内置任何 Key，用户首次启动自行填写 |
| D-12 | DeepSeek Fetch 正文抓取默认开启，提供设置开关可关闭 |
| D-13 | v1.0 通过 GitHub Releases 公开提供 APK，暂不上架应用商店；当前阶段只发 Debug |
| D-14 | Bocha 使用 `.env` 的 `BOCHA_API_KEY` 预置；默认搜索仍为 DeepSeek |
| D-15 | 放弃 Gemini；只保留 OpenAI 兼容、OpenAI Responses、Anthropic 三种协议 |
| D-16 | 搜索提供商独立配置面板；只内置 DeepSeek / Bocha，不提供自定义搜索提供商 |
| D-17 | 对话搜索改为开 / 关两态；开启后由模型决定是否检索，不强制 |
| D-18 | 搜索开启时注入当前时间与时区 |
| D-19 | 当前只发布 Debug；版本号 `n.n.n-x`，默认只递增 `x` |
| D-20 | PRD 按「供应商 / 模型动态管理」架构重写 |
| D-21 | 先完成功能补全与测试补全，再继续后续里程碑 |

### 10.2 仍需确认

1. **包名**：`com.paperchat` 是否确认；是否需要绑定自有域名。
2. **GitHub 仓库形态**：仅发布 APK，还是同时开源代码？影响 README、许可证与发布流程。
3. **Release 时机**：功能完整后的验收标准是否仍以本文第 8 节为准。

---

## 附录 A · 关键文案

| 场景 | 文案 |
| --- | --- |
| 空会话 | 今天想读点什么？ |
| 输入占位 | 写下你的问题… |
| 思考中 | 正在思考… |
| 搜索中 | 正在翻阅资料… |
| 停止生成 | 已停止 |
| 上下文裁剪 | 已省略较早的 N 条消息 |
| 无网络 | 网络不可用 |
| 密钥无效 | 密钥无效，请检查服务商设置 |
| 余额不足 | 账户余额不足，请前往服务商充值 |
| 搜索失败 | 搜索暂时不可用，已基于已有知识回答 |
| 首次搜索提示 | 你的问题会发送给所选的搜索服务商 |
| HTTP 风险 | 明文连接可能被同一网络中的其他人读取 |
| 证书风险 | 跳过证书校验后，连接可能被窃听或篡改 |
| 非安全连接 | 非安全连接 |
| AI 标识 | 内容由 AI 生成，请自行核实 |

## 附录 B · 参考与依赖

- Jetpack Compose / Material 3
- Room、OkHttp、kotlinx.serialization、Coil 3
- commonmark-java + GFM Tables
- PdfBox-Android（规划）
- AndroidX SplashScreen、Photo Picker、Custom Tabs（规划）
- Macrobenchmark、Baseline Profile（后续）

## 附录 C · 默认配置

### DeepSeek 对话

```text
类型: OpenAI Responses
Base URL: https://api.deepseek.com
模型: deepseek-flash（默认启用）
可选: deepseek-v4-pro
上下文窗口: 1,048,576
视觉: 支持
工具调用: 支持
Key: .env DEEPSEEK_API_KEY（Debug）/ 用户输入（Release）
锁定: 是（不可删除，协议不可改）
```

### SiliconFlow

```text
类型: OpenAI 兼容
Base URL: https://api.siliconflow.cn/v1
模型: 自动拉取
Key: .env SILICONFLOW_API_KEY（Debug）/ 用户输入
锁定: 否
```

### DeepSeek Search

```text
类型: DeepSeek Search
Base URL: https://api.deepseek.com
端点: /v1/tools/search
Key: 默认复用锁定 DeepSeek 供应商；搜索面板可覆盖
默认条目数: 5
need_content: false
读取网页正文: 开
Fetch 条数: 前 3
单篇截断: 4,000 字符
超时: 8s
```

### Bocha

```text
类型: Bocha
Base URL: https://api.bocha.cn
端点: /v1/web-search
Key: .env BOCHA_API_KEY（Debug）/ 用户输入（Release）
默认条目数: 5
summary: true
freshness: noLimit
超时: 8s
```

### Ollama（已实现）

```text
类型: OpenAI 兼容
Base URL: http://<电脑局域网 IP>:11434/v1
模型: 用户填写（如 qwen3、llama3.3）
Key: 可空
允许 HTTP: 开
跳过证书校验: 关
提示: OLLAMA_HOST=0.0.0.0；模拟器使用 10.0.2.2
```

### LM Studio（已实现）

```text
类型: OpenAI 兼容
Base URL: http://<电脑局域网 IP>:1234/v1
模型: 用户填写
Key: 可空或任意占位
允许 HTTP: 开
跳过证书校验: 关
```

## 附录 D · Debug 构建与版本号

```kotlin
// app/build.gradle.kts（当前）
android {
    defaultConfig {
        versionCode = 6
        versionName = "0.4.0-2"
    }

    buildTypes {
        debug {
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"${envSecret("DEEPSEEK_API_KEY")}\"")
            buildConfigField("String", "BOCHA_API_KEY", "\"${envSecret("BOCHA_API_KEY")}\"")
            buildConfigField("String", "SILICONFLOW_API_KEY", "\"${envSecret("SILICONFLOW_API_KEY")}\"")
        }
        release {
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"\"")
            buildConfigField("String", "BOCHA_API_KEY", "\"\"")
            buildConfigField("String", "SILICONFLOW_API_KEY", "\"\"")
        }
    }
}
```

要求：

- `.env` 必须在 `.gitignore` 中，禁止提交。
- 构建脚本不得打印 Key。
- 首次启动读取后立即写入 Keystore 加密存储，不在 SharedPreferences 中保留明文。
- 提供 `.env.example` 作为模板，仅包含变量名。
- 版本名遵循 `n.n.n-x`；未明确要求时只递增 `x`。
