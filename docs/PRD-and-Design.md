# PaperChat 需求与设计文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v0.4（已纳入 Bocha 预置决策） |
| 日期 | 2026-11-07 |
| 状态 | 待评审 |
| 平台 | Android |
| 应用名 | PaperChat |
| 包名 | `com.paperchat`（暂定） |
| 目标版本 | v1.0 |
| 最低版本 | Android 15（API 35），2025 年起发售的设备 |

---

## 0. 摘要

PaperChat 是一款 Android 端的 AI 对话助手。它没有传统的首页、卡片流和底部 Tab：打开应用，屏幕上只有**一页纸**；提问、回答、图片、来源，全部以「墨迹浮现」的方式从纸面生长出来。

v1.0 的核心能力：

- **默认 DeepSeek**：对话、视觉理解、网页搜索共用同一个 API Key，开箱即用
- **双搜索源**：DeepSeek Search（默认）与 Bocha 博查，可切换、可设置返回条目数
- 回答支持 Markdown、代码、表格、图片，并带可点击的来源引用
- 输入支持文字、图片、PDF / Word / 文本文件
- 支持 OpenAI 兼容、Anthropic、Gemini，以及 Ollama / LM Studio 本地模型
- 本地模型的连接地址可显式允许 HTTP、跳过自签名 HTTPS 校验
- 所有数据本地存储，API Key 本地加密，无自建账号体系

v1.0 **不包含**：语音输入与朗读、数学公式、备份恢复、任何对外分享能力。

本文档定义产品范围、交互与视觉规范、技术架构、数据模型、里程碑与验收标准，作为后续实现的唯一基线。

---

## 1. 产品定义

### 1.1 一句话

**把 AI 对话放回纸上。**

### 1.2 体验愿景

打开应用的三幕：

1. **纸**：一张暖白色的纸铺在深色桌面上，边缘有柔和的阴影与纸纹。没有导航栏、没有卡片。
2. **墨**：当你写下问题，文字像墨落在纸上；AI 开始回答时，墨迹一笔一笔地铺开。
3. **浮现**：搜索结果、图片、来源、设置页，都从纸面或纸的边缘浮现，而不是生硬地弹窗切换。

「现代与魔法」不靠发光粒子和 3D 转场，而靠三件事：

- 内容出现的**方向感**（从纸面升起、从边缘滑出、从墨点扩散）
- 纸与墨的**材质感**（噪声、柔和阴影、暖色、衬线标题）
- 状态变化的**物理感**（弹簧、惯性、可打断）

### 1.3 目标用户

| 用户 | 需求 |
| --- | --- |
| 学生 / 研究者 | 快速查资料、读论文 PDF、整理带来源的回答 |
| 写作者 / 内容工作者 | 随手记录灵感、润色文本、生成大纲 |
| 开发者 | 代码问答、报错分析、技术资料检索 |
| 泛知识用户 | 把截图、文档丢进来直接问 |

共同点：**希望在手机上用最少的操作，得到一个可信、可读、可追溯的回答。**

### 1.4 核心场景

1. **打开即问**：从点击图标到开始输入不超过 3 秒。
2. **带搜索的研究型问答**：问题需要最新信息时，自动搜索网页，回答中标注来源。
3. **文档问答**：上传 PDF / 截图 / Word，让 AI 阅读并回答。
4. **长回答阅读**：代码、表格、图片混排，滚动阅读不卡顿。
5. **回看与整理**：按会话查找历史，复制、导出 Markdown。

### 1.5 非目标

**v1.0 明确不做：**

- 语音输入、语音朗读（列入后续版本）
- 数学公式渲染（列入后续版本）
- 数据备份 / 恢复 / 跨设备同步（列入后续版本）
- 任何对外分享能力：不生成分享链接、不生成分享长图、不接收系统分享、不提供消息分享按钮
- 云端账号、团队协作
- 文生图、语音通话、视频理解
- 插件市场、自定义 Agent 编排
- iOS / 桌面端
- 应用商店上架与商业化（v1.0 通过 GitHub Releases 公开发布）

**保留但不作为默认：** OpenAI、Anthropic、Gemini 等海外服务商作为可选配置；Tavily / Brave / Serper / Exa / SearXNG 等搜索源后续通过接口扩展，v1.0 只内置 DeepSeek 与 Bocha。

**关于 Key：** 产品采用 BYOK。唯一的例外是 Debug 构建可从仓库根目录 `.env` 注入开发用的 `DEEPSEEK_API_KEY` 与 `BOCHA_API_KEY`，便于本地联调；Release 构建确认不内置任何 Key，首次启动由用户填写。`.env` 已被 `.gitignore` 忽略。

---

## 2. 设计原则

1. **纸是唯一的容器。** 不用卡片堆叠、不用底部导航、不用悬浮按钮。页面层级通过纸页的滑入滑出表达。
2. **浮现，而非弹出。** 任何新内容都要有出现的方向和生长过程；禁止无过渡的硬切。
3. **墨有层次。** 用字重、字色、留白、细分隔线表达层级，少用边框和投影。
4. **魔法解释状态。** 每个动效都要回答「现在发生了什么」；不做纯装饰的粒子效果。
5. **阅读优先。** 中文行高、段落间距、对比度、字号缩放优先于视觉炫技。
6. **安静。** 没有红点、没有营销弹窗、没有打断式引导。设置项克制。

---

## 3. 功能需求

优先级定义：**P0** = v1.0 必须；**P1** = v1.0 尽量；**P2** = 后续版本；**不做** = v1.0 明确排除。

### 3.1 功能全景

| 模块 | 功能 | 优先级 | 里程碑 |
| --- | --- | --- | --- |
| 对话 | 流式对话、停止、重新生成、复制 | P0 | M1 |
| 对话 | 多轮上下文、上下文裁剪 | P0 | M1 |
| 对话 | 消息错误态与重试 | P0 | M1 |
| 渲染 | 基础 Markdown（标题/列表/引用/代码/链接/图片） | P0 | M1 |
| 渲染 | 表格、任务列表、脚注引用 | P0 | M2 |
| 渲染 | 数学公式 | P2 | 后续 |
| 输入 | 多行文字、粘贴 | P0 | M1 |
| 输入 | 图片（相册/相机） | P0 | M3 |
| 输入 | PDF / Word / 文本文件 | P0 | M3 |
| 输入 | 语音输入 | P2 | 后续 |
| 搜索 | DeepSeek Search（默认） | P0 | M2 |
| 搜索 | Bocha 博查搜索 | P0 | M2 |
| 搜索 | 返回条目数设置（3–10） | P0 | M2 |
| 搜索 | 自动 / 强制 / 关闭三种模式 | P0 | M2 |
| 搜索 | 引用上标与来源列表 | P0 | M2 |
| 搜索 | DeepSeek Fetch 读取网页正文（默认开启，可关闭） | P0 | M2 |
| 服务商 | DeepSeek 预制（对话 + 视觉 + 搜索共用 Key） | P0 | M1–M2 |
| 服务商 | OpenAI 兼容 / Anthropic / Gemini | P0 | M2 |
| 服务商 | Ollama / LM Studio 预设 | P0 | M3 |
| 服务商 | 允许 HTTP、跳过 HTTPS 校验（按配置） | P0 | M3 |
| 服务商 | 自定义 Base URL、模型名、连接测试 | P0 | M2 |
| 服务商 | 多配置档案切换 | P0 | M2 |
| 会话 | 会话列表、重命名、置顶、删除 | P0 | M2 |
| 会话 | 全文搜索、导出 Markdown | P1 | M4 |
| 设置 | 纸色主题、深色模式、字号、动效强度 | P0 | M2 |
| 设置 | 数据清理、隐私说明 | P0 | M2 |
| 数据 | 本地数据库、附件文件管理 | P0 | M1 |
| 数据 | 备份 / 恢复 | P2 | 后续 |
| 系统 | 分享（链接/长图/系统分享） | 不做 | — |
| 系统 | 语音朗读回答 | P2 | 后续 |
| 分发 | GitHub Releases 签名 APK | P0 | M5 |

### 3.2 对话

#### FR-CHAT-01 发送与流式接收

- 输入框支持多行（1–6 行自适应），发送后清空并保持键盘。
- 助手回复以 SSE 流式接收，文字到达即渲染，不等待完整回答。
- 生成过程中发送按钮变为「停止」；停止后保留已生成内容，并标记为「已停止」。
- 支持重新生成最后一条回答。

**验收：**
- 首字显示延迟 ≤ 网络首包 + 300ms。
- 停止操作 200ms 内生效，已接收内容不丢失。
- 断网时 5 秒内进入错误态，已接收内容保留。

#### FR-CHAT-02 多轮上下文

- 默认携带当前会话历史，直到上下文预算。
- DeepSeek `deepseek-flash` 上下文窗口 1M tokens；应用默认预算 **128k tokens**，避免长历史带来过高费用，可在高级设置中调高至模型窗口。
- 其他模型的预算 = min(模型窗口 × 80%, 128k)。
- 从最新消息向前保留；system prompt 与工具定义始终保留。
- 被裁剪时在消息流顶部显示「已省略较早的 N 条消息」。
- 附件文本按字符数计入预算；图片按 DeepSeek 上限 1024 tokens/张保守估算（其他模型按 1600 tokens/张）。

**验收：**
- 超长会话不会导致请求失败。
- 裁剪后仍保留最近至少 2 轮完整对话。
- 1M 上下文模型不会因默认预算导致首轮就裁剪。

#### FR-CHAT-03 消息操作

长按消息触发触感反馈并打开浮动工具条：

- 复制（纯文本 Markdown）
- 重新生成（仅助手消息）
- 引用（把该消息作为引用片段加入输入框，P1）
- 编辑并重新发送（仅用户消息，P1）

v1.0 不提供「分享」入口。

#### FR-CHAT-04 自动滚动

- 用户停留在底部时，新内容自动跟随滚动。
- 用户上滑超过一屏后停止跟随，右下角出现「回到最新」小按钮，带新内容计数。
- 点击后平滑回到底部，并恢复跟随。

#### FR-CHAT-05 错误处理

| 场景 | 行为 |
| --- | --- |
| 无网络 | 消息下方显示错误条：「网络不可用 · 重试」 |
| 401 / 403 | 「密钥无效，去检查设置」+ 跳转按钮 |
| 402 | 「账户余额不足，请前往服务商充值」（DeepSeek 搜索 / 对话均可能返回） |
| 429 | 「请求过于频繁，稍后再试」，显示服务商返回的 retry 信息（如有） |
| 5xx | 「服务暂时不可用 · 重试」 |
| 流式中断 | 保留已接收内容，底部显示「连接中断 · 继续生成」 |
| 上下文超限 | 自动裁剪后重试一次；仍失败则提示「对话过长，请新建会话」 |
| 内容安全拦截 | 显示服务商给出的原因，提供修改后重试 |
| 本地模型连接失败 | 提示检查局域网地址、Ollama 是否监听 `0.0.0.0`、HTTP/证书选项 |

### 3.3 输入与附件

#### FR-INPUT-01 文字

- 支持粘贴长文本（> 10k 字符时提示将作为附件处理，P1）。
- 输入框内 `Shift+Enter` 换行（外接键盘），`Enter` 发送；触屏为发送按钮。
- 发送失败时保留输入内容。

#### FR-INPUT-02 图片

- 来源：系统相册（Photo Picker）、相机。
- 单条消息最多 4 张。
- 发送前本地压缩：长边 ≤ 1568px，JPEG 质量 85，单张 ≤ 3MB；保留原图用于本地查看。
- 支持在发送前预览、删除。
- 默认 DeepSeek `deepseek-flash` 支持图片输入；其他模型按配置的能力标记决定是否显示图片入口。
- 图片只允许出现在 user 消息中（DeepSeek 限制）。

#### FR-INPUT-03 文档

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
- v1.0 统一使用本地文本提取，不依赖服务商原生 PDF 能力；后续可为 Gemini / Anthropic 增加原生 PDF 直传。

#### FR-INPUT-04 附件展示

- 输入区附件显示为小卡片（缩略图 / 文件图标 + 文件名 + 大小），可删除。
- 消息中的附件可点击预览；图片支持双指缩放与保存到相册。
- 不提供附件分享。

#### FR-INPUT-05 语音（后续）

v1.0 不实现。后续版本使用系统语音输入与 TTS，不申请后台录音权限。

### 3.4 输出渲染

#### FR-RENDER-01 Markdown 支持矩阵

| 语法 | v1.0 | 说明 |
| --- | --- | --- |
| 段落 / 换行 | ✓ | 中文行高 1.7 |
| 标题 H1–H6 | ✓ | 按层级缩放，H1/H2 使用衬线标题 |
| 粗体 / 斜体 / 删除线 | ✓ | |
| 行内代码 | ✓ | 纸色底 + 等宽字体 |
| 有序 / 无序列表 | ✓ | 支持嵌套 3 层 |
| 引用块 | ✓ | 左侧 2dp 墨线 + 淡墨底 |
| 分割线 | ✓ | 细线，低对比 |
| 链接 | ✓ | Custom Tabs 打开，仅允许 http/https |
| 图片 | ✓ | Coil 加载，点击全屏 |
| 代码块 | ✓ | 语言标签、复制、横向滚动、轻量高亮 |
| 表格 | ✓ | 横向滚动，首行加粗 |
| 任务列表 | ✓ | 只读勾选样式 |
| 脚注 `[1]` | ✓ | 上标，可点击定位来源 |
| 数学公式 `$...$` / `$$...$$` | ✗ | 后续版本；v1.0 按源码文本展示 |
| HTML 内联 | ✗ | 不渲染，按纯文本展示 |

#### FR-RENDER-02 代码块

- 顶部显示语言与「复制」。
- 等宽字体，字号 13.5sp，横向滚动，不自动换行。
- 高亮语言：Kotlin、Java、Python、JavaScript/TypeScript、JSON、Bash、SQL、XML/HTML、C/C++。
- 未识别语言不高亮。

#### FR-RENDER-03 图片输出

- Markdown 图片 URL 通过 Coil 加载，支持 data URI。
- 加载中显示纸色占位块，失败显示「图片加载失败 · 打开链接」。
- 点击进入全屏查看：双指缩放、双击放大、保存到相册。

#### FR-RENDER-04 引用

- 回答中的 `[n]` 渲染为上标样式，点击滚动并高亮对应来源。
- 来源统一展示在回答底部（见 3.5）。

### 3.5 搜索与引用

#### FR-SEARCH-01 搜索模式

输入栏上方提供搜索模式 chip，点击循环切换：

| 模式 | 行为 |
| --- | --- |
| 自动（默认） | 把 `web_search` 声明为工具，由模型决定是否搜索 |
| 强制 | 第一轮强制调用搜索工具，拿到结果后生成回答 |
| 关闭 | 不提供搜索工具，模型直接回答 |

会话级记忆上次选择，设置中可修改默认值。默认搜索服务商为 **DeepSeek**。

#### FR-SEARCH-02 搜索服务商

v1.0 内置两家：

| 服务商 | 端点 | 鉴权 | 说明 |
| --- | --- | --- | --- |
| DeepSeek Search（默认） | `POST https://api.deepseek.com/v1/tools/search` | `Authorization: Bearer` | 与对话共用同一 API Key；自研搜索引擎；结果带权威性与相关性评分 |
| Bocha 博查 | `POST https://api.bocha.cn/v1/web-search` | `Authorization: Bearer` | 独立 Key；返回长摘要；国内访问稳定 |

配置项：

- 启用 / 禁用
- API Key（DeepSeek 搜索与 DeepSeek 对话共享同一个密钥条目；Bocha 使用 `BOCHA_API_KEY`）
- **返回条目数**：UI 范围 3–10，默认 5；底层 API 允许 1–50，代码统一夹取到合法范围
- 超时（默认 8s）
- Bocha 额外：时间范围 `freshness`（`noLimit` / `oneDay` / `oneWeek` / `oneMonth` / `oneYear`）
- DeepSeek 额外：读取网页正文（默认开启）；搜索请求的 `need_content` 保持 false，正文由 Fetch 接口对前 3 条结果单独抓取
- 正文抓取开关：默认开启，可随时关闭以降低费用与延迟
- 测试搜索：发送固定查询并展示前 3 条结果
- 当前服务商标记与切换入口

其他搜索源（Tavily、Brave、Serper、Exa、SearXNG）不进入 v1.0，但保留 `SearchProvider` 接口，后续按同一契约扩展。

#### FR-SEARCH-03 DeepSeek Search 适配

请求：

```json
POST https://api.deepseek.com/v1/tools/search
Authorization: Bearer <DEEPSEEK_API_KEY>
Content-Type: application/json

{
  "query": "用户问题或改写后的检索词",
  "count": 5,
  "ori_question": "用户原始问题",
  "need_content": false
}
```

- `count`：1–50，应用 UI 限制 3–10。
- `ori_question`：原始问题，帮助理解意图；可选。
- `need_content`：是否返回网页正文；默认 false，使用 `summary`（600–800 字）作为模型上下文。
- 支持搜索语法：`site:`、`-site:`、`-关键词`、`"精确短语"`、`lang:`、`after:`、`before:`。应用把「包含域名 / 排除域名 / 语言」选项转换为这些语法。

响应解析：

- `results[]`：`title`、`url`、`snippet`、`summary`、`content`、`site_name`、`site_icon`、`date`、`rerank_score`（0–3）、`authority`（0–4）。
- 上下文优先使用 `summary`，为空时回退 `snippet`，`need_content=true` 时使用 `content`。
- 按 `rerank_score` 降序，同分时参考 `authority` 与发布日期。
- 计费：每 1,000 次成功请求 5 元；无结果不计费。
- 限速：Search 100 QPS；429 时退避重试一次。

#### FR-SEARCH-04 Bocha 适配

请求：

```json
POST https://api.bocha.cn/v1/web-search
Authorization: Bearer <BOCHA_API_KEY>
Content-Type: application/json

{
  "query": "检索词",
  "count": 5,
  "summary": true,
  "freshness": "noLimit"
}
```

响应解析：

- `data.webPages.value[]`：`name`、`url`、`snippet`、`summary`、`siteName`、`siteIcon`、`datePublished`。
- 上下文优先 `summary`（需 `summary=true`），为空回退 `snippet`。
- `dateLastCrawled` 的 `Z` 实际表示 UTC+8，解析时优先使用 `datePublished`。
- 错误：400 参数错误、401 Key 无效、403 余额不足、429 限流、500 服务错误。
- `count` 1–50，应用 UI 限制 3–10。

#### FR-SEARCH-05 编排流程

```
用户发送
  → 判定搜索模式
  → 若自动：模型决定是否调用 web_search
  → 若强制：第一轮 tool_choice = required
  → 生成 1–3 条查询（默认最多 2 条，控制费用）
  → 并发请求当前搜索服务商
  → 去重（按 URL）→ 按相关度排序 → 正文抓取（默认开启，前 3 条）
  → 截断（未抓取 6,000 字符 / 抓取后 12,000 字符）
  → 作为 tool result 回传模型
  → 模型输出带 [n] 引用的回答
  → 解析引用，写入 citations，渲染来源区
```

- 最多 3 轮工具调用，防止死循环。
- 多条查询会分别计费；默认限制 2 条查询。
- 搜索失败时：告知模型「搜索不可用」，让其基于已有知识回答并声明；UI 显示轻量提示。
- 强制模式失败时降级为普通回答，不阻塞对话。
- DeepSeek 搜索与对话共用 Key：若对话 Key 已配置，搜索无需二次输入。

#### FR-SEARCH-06 DeepSeek Fetch（默认开启）

- 设置项「读取网页正文」默认开启，可关闭。
- 开启时：对排名前 3 的结果并发调用 `POST https://api.deepseek.com/v1/tools/fetch`，请求 `{ "url": "..." }`，响应 `{ title, content }`。
- 每篇正文截断到 4,000 字符，计入总上下文预算。
- 抓取超时 8s；单篇失败时回退该条搜索摘要，不阻塞回答。
- 关闭时：仅使用 Search 返回的 `summary` / `snippet`，不产生 Fetch 费用与额外延迟。
- 计费：每 1,000 次成功请求 5 元；默认开启意味着每次搜索最多触发 3 次 Fetch。
- 仅对 DeepSeek 搜索结果生效；Bocha 结果不抓取正文。

#### FR-SEARCH-07 来源展示

- 回答底部显示「来源 · N」，默认展开前 2 条，其余折叠。
- 每条：favicon（失败则域名首字母）、标题、域名、摘要、打开按钮。
- 引用点击：滚动到对应来源并短暂高亮（背景闪一下）。
- 来源数据随消息持久化，离线可查看标题与 URL。

#### FR-SEARCH-08 隐私与费用提示

- 首次启用搜索时提示：「你的问题会发送给所选的搜索服务商」。
- 设置中显示当前搜索服务商、返回条目数、正文抓取状态与计费说明。
- 不展示账户余额；402 / 403 时给出充值入口说明。

### 3.6 AI 服务商与模型

#### FR-LLM-01 预制 DeepSeek 与 Bocha

Debug 构建从仓库根目录 `.env` 读取 `DEEPSEEK_API_KEY` 与 `BOCHA_API_KEY`，首次启动自动创建以下配置：

| 配置 | 值 |
| --- | --- |
| DeepSeek 对话档案 | 名称「DeepSeek」；类型 OpenAI 兼容；Base URL `https://api.deepseek.com`；模型 `deepseek-flash`；上下文 1,048,576；视觉 开；工具 开；设为默认对话 |
| DeepSeek 搜索档案 | 名称「DeepSeek Search」；类型 DeepSeek；Base URL `https://api.deepseek.com`；共享对话档案的密钥；条目数 5；设为默认搜索 |
| Bocha 搜索档案 | 名称「Bocha」；类型 Bocha；Base URL `https://api.bocha.cn`；Key 来自 `BOCHA_API_KEY`；条目数 5；作为可选搜索源，可在设置中切换 |

若某个 Key 为空，则跳过对应档案，不创建空 Key 配置。

Release 构建不注入 Key：首次启动进入引导页，由用户填写后创建同样的配置。该策略已确认，发布包中不内置任何共享 Key。

DeepSeek 其他可选模型：`deepseek-v4-pro`（不支持图片）、旧名 `deepseek-v4-flash` 等。模型名可在设置中修改。

#### FR-LLM-02 预设与自定义

| 类型 | 说明 |
| --- | --- |
| OpenAI 兼容 | `POST {baseUrl}/chat/completions`；覆盖 OpenAI、DeepSeek、Moonshot、OpenRouter、Ollama、LM Studio 等 |
| Anthropic | Messages API，支持 Claude 系列 |
| Google Gemini | `generateContent` / `streamGenerateContent` |

预设：

| 预设 | Base URL | 备注 |
| --- | --- | --- |
| DeepSeek | `https://api.deepseek.com` | 默认；模型 `deepseek-flash` |
| OpenAI | `https://api.openai.com/v1` | 需自填 Key |
| Anthropic | `https://api.anthropic.com` | 需自填 Key |
| Gemini | `https://generativelanguage.googleapis.com` | 需自填 Key |
| Ollama | `http://<局域网 IP>:11434/v1` | Key 可空；允许 HTTP |
| LM Studio | `http://<局域网 IP>:1234/v1` | Key 可空或任意占位；允许 HTTP |
| 自定义 | 任意 | 可配置完整端点与模型名 |

配置项：名称、类型、Base URL、API Key（可空）、模型名、上下文窗口、能力标记（视觉 / 工具 / 流式）、是否默认。

#### FR-LLM-03 本地模型与不安全连接

针对 Ollama / LM Studio 及自部署服务，每个服务商配置提供两个显式开关：

| 开关 | 默认 | 行为 |
| --- | --- | --- |
| 允许 HTTP 明文连接 | 关 | 开启后，该配置可使用 `http://` 地址；未开启时仅允许 HTTPS |
| 跳过 HTTPS 证书校验 | 关 | 开启后，该配置接受自签名 / 过期证书，并跳过主机名校验 |

安全要求：

- 两个开关都必须由用户主动开启，开启时弹出风险说明，需二次确认。
- 开关只作用于该配置对应的 `OkHttpClient`，不影响 DeepSeek 等其他请求。
- 跳过证书校验的连接不复用连接池，不与安全客户端共享。
- 界面持续显示淡色标记「非安全连接」，让用户随时可见。
- 设置页提供「测试连接」，失败时区分 DNS、连接拒绝、超时、证书错误。

Ollama 使用提示：

- 手机访问电脑上的 Ollama 时，需设置 `OLLAMA_HOST=0.0.0.0` 并放行防火墙端口。
- Android 模拟器访问宿主机使用 `10.0.2.2`；真机使用电脑局域网 IP。
- LM Studio 需在开发者设置中开启本地网络访问。

#### FR-LLM-04 能力适配

- 模型能力以配置为准，不硬编码模型名。
- 不支持视觉时隐藏/禁用图片入口，并提示切换模型。
- 不支持工具调用时，隐藏强制搜索，退化为普通对话。

#### FR-LLM-05 连接测试

- 设置页提供「测试连接」，发送一条极短请求。
- 成功显示延迟与模型返回；失败显示 HTTP 状态与可读原因。
- 测试请求不计入会话。

### 3.7 会话管理

- 首页即新会话；左上角入口打开会话列表。
- 列表按「置顶 → 最近更新」排序，显示标题、最后一条消息摘要、时间。
- 标题规则：首条用户消息前 20 字；用户可重命名；P1 支持模型生成标题。
- 支持：置顶、重命名、删除（二次确认）、清空全部。
- 全文搜索（Room FTS），输入即过滤。
- 导出单会话为 Markdown + 附件 zip（P1，本地文件，不生成分享链接）。

### 3.8 设置

| 分组 | 项目 |
| --- | --- |
| AI 服务 | 配置列表、新增、默认模型、连接测试、温度（高级） |
| 搜索服务 | 服务商切换（DeepSeek / Bocha）、Key、返回条目数、默认模式、读取网页正文（默认开）、测试搜索 |
| 外观 | 纸色（晨纸 / 米纸 / 冷纸）、深色模式（跟随系统/强制）、字号（小/标准/大）、动效强度（完整/精简/关闭） |
| 对话 | 上下文预算、自动生成标题、发送后保持键盘、流式渲染开关（排障用） |
| 数据 | 存储占用、清理附件缓存、删除全部会话 |
| 关于 | 版本、隐私政策、开源许可、反馈 |

服务商编辑页额外包含「网络」分组：允许 HTTP、跳过 HTTPS 证书校验、超时。

### 3.9 数据、隐私与安全

- 所有会话、附件、配置仅存储在设备本地，无自建后端。
- API Key 使用 Android Keystore 中的 AES-GCM 密钥加密后存储，不进入日志、不进入备份。
- Debug 构建可从 `.env` 注入 `DEEPSEEK_API_KEY` 与 `BOCHA_API_KEY`；`.env` 必须被 `.gitignore` 忽略。Release 构建确认不内置任何 Key。
- 网络请求默认仅允许 HTTPS；用户显式开启「允许 HTTP」后，仅该配置允许明文。
- 跳过证书校验仅对该配置生效，并在界面持续标记。
- 日志仅 Debug 构建输出，且对 `Authorization`、`x-api-key`、`x-goog-api-key` 做脱敏。
- 不集成第三方统计、广告、崩溃上报 SDK。
- 权限最小化：
  - 相册：Photo Picker，无需存储权限。
  - 相机：仅在使用时申请。
  - 文件：SAF，无需广泛存储权限。
  - 网络：INTERNET。
- 首次启动展示简短说明：AI 可能出错、数据仅存本地、搜索会将问题发送给第三方。
- 应用内提供 AI 生成内容标识（回答区底部轻量提示，首次会话展示）。

### 3.10 边界与降级

| 场景 | 行为 |
| --- | --- |
| 无 API Key | 首次进入引导配置；Debug 构建若有 `.env`，自动创建 DeepSeek 与 Bocha 配置 |
| Bocha 未配置 Key（Release 常见） | 搜索服务商列表中显示「未配置」，不可选；DeepSeek 搜索仍可用 |
| 无网络 | 允许阅读历史，发送按钮禁用并提示 |
| 模型不支持流式 | 退化为一次性返回，显示加载态 |
| 模型不支持工具 | 隐藏强制搜索，按普通对话处理 |
| 图片过大 | 压缩后仍超限则提示更换图片 |
| PDF 无文本层 | 渲染页面为图片（最多 10 页），提示「已转为图片发送」 |
| 附件解析失败 | 保留原文件，提示失败原因，可选择仅发送文字说明 |
| DeepSeek 402 | 提示余额不足，提供充值说明 |
| 正文抓取失败 / 超时 | 回退该条摘要，不阻塞回答 |
| 本地模型连不上 | 依次提示地址、`OLLAMA_HOST`、防火墙、HTTP/证书开关 |
| 数据库损坏 | 启动时检测，隔离损坏数据并提供「导出可读会话 / 清空」 |
| 低端机 | 自动降低动效（关闭模糊与纸纹动画） |

### 3.11 分发与更新

v1.0 通过 GitHub Releases 公开提供 APK 下载，暂不上架 Google Play 或国内应用商店。

- 发布物：签名 APK（arm64-v8a，按需附带 universal 包）、SHA-256 校验文件、Release Notes。
- 签名密钥离线保管，不进入仓库与 CI。
- 仓库 README 说明安装方式、最低 Android 版本、隐私政策与 Key 配置。
- 不内置自动更新；后续版本可评估「检查 GitHub Release」的轻量提示（P2）。
- 商业化、应用商店上架与合规备案暂不纳入当前范围。

---

## 4. 视觉与动效设计

### 4.1 概念：纸、墨、光

- **纸**：暖白、微噪点、柔和高光、边缘阴影。纸不是纯色块，而是有物理厚度的表面。
- **墨**：近黑棕（比纯黑柔和），次级信息用淡墨，强调用靛蓝与朱砂。
- **光**：极弱的顶部柔光和底部暗角，制造纸的弧度；魔法感通过光的变化体现，而非发光元素。

禁止：玻璃拟态、霓虹渐变、大面积紫色、彩色气泡、圆角卡片流。

### 4.2 设计 Token

#### 颜色（浅色 · 晨纸）

| Token | 值 | 用途 |
| --- | --- | --- |
| `desk` | `#171512` | 桌面背景（纸外区域） |
| `paper` | `#F6F1E7` | 纸面主色 |
| `paperTop` | `#FAF6EE` | 顶部渐变 |
| `paperBottom` | `#F0E9DB` | 底部渐变 |
| `ink` | `#201D18` | 主文字 |
| `inkSecondary` | `#6B6459` | 次级文字 |
| `inkTertiary` | `#9A9184` | 占位、时间、元信息 |
| `rule` | `#E2D9C9` | 分隔线、边框 |
| `wash` | `#EDE5D6` | 用户消息底色、引用块底色 |
| `accent` | `#3E5C76` | 链接、选中、搜索态 |
| `accentWarm` | `#A65A3A` | 强调操作（少量） |
| `danger` | `#B3402E` | 错误 |
| `gold` | `#C2A15A` | 极高光、魔法细节（≤ 1% 面积） |
| `success` | `#4F6B4A` | 成功状态 |

#### 颜色（深色 · 夜纸）

| Token | 值 |
| --- | --- |
| `desk` | `#0B0A09` |
| `paper` | `#1B1916` |
| `paperTop` | `#211E1A` |
| `paperBottom` | `#171512` |
| `ink` | `#E9E2D5` |
| `inkSecondary` | `#A79E90` |
| `inkTertiary` | `#7A7267` |
| `rule` | `#332F29` |
| `wash` | `#262219` |
| `accent` | `#8FA9C4` |
| `danger` | `#D97A66` |

#### 字体

| 用途 | 方案 |
| --- | --- |
| 中文标题 / 引用 | 系统衬线（`FontFamily.Serif`，多数设备映射 Noto Serif CJK），不打包中文字体 |
| 英文标题 | Fraunces（打包子集，约 80KB），回退系统衬线 |
| 正文 | 系统无衬线（Roboto / MiSans / HarmonyOS Sans） |
| 代码 | JetBrains Mono（打包，约 180KB） |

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

- 基础网格：4dp；页面左右边距 20dp；段落间距 12dp；消息间距 28dp。
- 纸张圆角 24dp（内缩纸模式）；输入栏 28dp 胶囊；图片 12dp；按钮全圆。
- 阴影：纸张 `elevation 10dp` + 环境光；浮层 `elevation 4dp`；不使用彩色阴影。

### 4.3 纸张的构成

从底到顶五层：

1. **桌面**：深色渐变 `#171512 → #0E0D0B`，叠加 1% 噪点。
2. **纸体**：圆角矩形，垂直渐变 `paperTop → paperBottom`，1dp 内描边（`rule` 20%）。
3. **纸纹**：256×256 程序化噪点位图平铺，透明度 2.5%，不随滚动移动。
4. **光**：顶部径向柔光（白 4%），四角轻微暗角（黑 3%），制造弧度。
5. **内容**：所有文本与图片。

实现要点：

- 噪点位图只在首次生成并缓存，禁止逐帧生成。
- 纸纹与光用 `Modifier.drawWithCache` 绘制，滚动时不重绘。
- 纸张内缩 6dp 形成「放在桌上」的边界；设置中可切换「无边纸」（全屏纸色，状态栏同色）。
- 深色模式下纸仍是「纸」，只是夜色纸，不要变成纯黑卡片。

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
| 启动：纸面展开 | 700ms | emerge | 裁剪区域从中心扩展，scale 0.98→1，透明度 0→1 |
| 启动：首屏内容 | 480ms，40ms 步进 | emerge | y 10dp→0，alpha 0→1，blur 4dp→0 |
| 新消息块浮现 | 320ms，30ms 步进（最多 6 块） | emerge | y 8dp→0，alpha 0→1，blur 3dp→0 |
| 流式新文本 | 120ms | linear | alpha 0.7→1 |
| 流式光标 | 1200ms 循环 | easeInOut | 2dp 墨点 alpha 1→0.2 |
| 发送按钮 | 260ms | springMedium | scale 0.9→1 |
| 发送墨晕 | 380ms | easeOut | 圆环 scale 0.6→1.4，alpha 0.5→0 |
| 输入栏聚焦 | 260ms | springGentle | 高度、阴影、附件区展开 |
| 搜索中 | 1600ms 循环 | easeInOut | 三个墨点依次扩散，步进 260ms |
| 来源展开 | 240ms | standard | 高度 + alpha |
| 图片出现 | 360ms | springMedium | scale 0.94→1，alpha 0→1 |
| 页面转场 | 500ms | `InkEase` `CubicBezier(0.4, 0, 0.2, 1)` | 旧页轻微抖动后被墨滴扩散侵蚀，新页从零散墨块中聚现；纸面不动 |
| 错误条 | 200ms | standard | alpha + 高度 |
| 引用定位高亮 | 600ms | standard | 背景 wash 30%→0 |

#### 页面转场实现约定

所有页面级切换必须通过 `com.paperchat.ui.motion.InkPageTransition` 完成，不允许在页面里直接使用 `Crossfade`、`AnimatedVisibility`、`AnimatedContent` 或横滑/缩放来切换整页。

```kotlin
var page by rememberSaveable { mutableStateOf(PaperPage.Chat) }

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

- **新增页面**：只增加页面枚举值（或 sealed class 分支）和对应的 `when` 分支；转场动画由模块统一处理，不要在页面内部再写进出场动画。
- **参数统一**：时长、旧页散开比例、新页延迟、抖动区间、进出种子都在 `InkTransitionDefaults` 里调整，不要在调用点硬编码。
- **纸面不动**：`PaperSurface` 只画一次，`InkPageTransition` 放在纸张容器内部；页面内容本身不应再包一层 `PaperSurface`、背景色或阴影。
- **单个元素进出**：列表项、提示条、按钮等非整页元素使用 `Modifier.inkDissolve(progress, seed, jitter)`，不要用页面级转场。
- **转场期间**：旧页面会拦截指针事件，新页面在上层；不要同时触发第二次页面切换，也不要依赖旧页面的点击。
- **降级**：后续接入「精简动效」时，在 `InkPageTransition` 内部统一退回 `paperFade`，页面调用点不需要改动。

#### 性能与降级

- 最低版本 API 35，`Modifier.blur` 全量可用；无需按 Android 版本降级。
- `reduce motion`（系统关闭动画或应用内「精简/关闭」）时：位移归零、模糊归零、时长 120ms，仅保留透明度。
- 低端机自动关闭模糊与纸纹动态效果。
- 纸纹、柔光、暗角为静态缓存，不参与动画。
- 流式文本不做逐字打字机延迟（不人为放慢），只做到达淡入。

### 4.5 页面与交互

#### 4.5.1 空会话（首屏）

```
┌──────────────────────────────┐
│  ‹ 纸页           ⋯          │  ← 极简顶栏，无标题时隐藏
│                              │
│                              │
│        今天想读点什么？        │  ← 衬线，24sp，墨水 80%
│                              │
│   ┌────────────────────┐     │
│   │ 解释一下这篇论文…    │     │  ← 建议问题，淡墨底，点击填充
│   └────────────────────┘     │
│   ┌──────────────────────┐   │
│   │ 帮我查查最近的…       │   │
│   └──────────────────────┘   │
│                              │
│                              │
│  ┌────────────────────────┐  │
│  │ 写下你的问题…       ◉  │  │  ← 输入栏，胶囊，发送为墨点
│  ├────────────────────────┤  │
│  │ ＋   DeepSeek 搜索  ⌘  │  │  ← 聚焦后展开
│  └────────────────────────┘  │
└──────────────────────────────┘
```

- 背景即纸，无标题栏分割线；顶栏元素用淡墨。
- 建议问题来自内置文案 + 最近会话主题（P1）。

#### 4.5.2 对话页

```
┌──────────────────────────────┐
│  ‹  论文精读            ⋯    │
│                              │
│               ┌────────────┐ │
│               │ 这篇论文讲… │ │  ← 用户消息：右对齐，wash 底
│               └────────────┘ │
│                              │
│  ● 这篇论文提出了……           │  ← 助手消息：无气泡，全宽
│                              │
│    1. 首先……                  │
│    2. 其次……                  │
│                              │
│    ```python                 │
│    def f(x): ...             │  ← 代码块：等宽、可横滑、复制
│    ```                       │
│                              │
│    ── 来源 · 3 ──────────     │
│    [1] arXiv · 论文标题       │
│    [2] GitHub · 项目地址      │
│                              │
│  ┌────────────────────────┐  │
│  │ 继续追问…           ◉  │  │
│  └────────────────────────┘  │
└──────────────────────────────┘
```

- 助手消息左侧 6dp 处有一个 4dp 墨点，表示「墨的来源」；用户消息无。
- 用户消息最大宽度 78%，助手消息全宽（左右 20dp 边距）。
- 助手消息按 Markdown 块逐个浮现；已出现的内容不重排。
- 生成中底部显示「停止」小按钮（淡墨），不遮挡内容。

#### 4.5.3 输入栏

- 未聚焦：单行胶囊，占位文字「写下你的问题…」，右侧墨点按钮。
- 聚焦：上浮 4dp，展开附件按钮与搜索 chip；键盘弹出时纸面上移，内容自动滚到底部。
- 附件选择后：输入框上方出现附件缩略条，横向排列。
- 搜索 chip 三态：`DeepSeek 搜索`（accent 描边，自动）/ `强制搜索`（accent 实底）/ `不搜索`（淡墨）。
- 长按搜索 chip 打开服务商菜单（DeepSeek / Bocha）与「返回条目数」快捷设置。

#### 4.5.4 会话列表

- 与对话页在同一张纸上墨散切换，不叠第二张纸、不横滑；列表内容直接落在纸面上。
- 顶部：搜索框 + 「新对话」。
- 条目：标题（衬线）、摘要（淡墨，单行省略）、时间；置顶项右上角小点。
- 左滑删除（带撤销 Snackbar）；长按弹出重命名/导出。
- 转场由 `InkPageTransition` 统一处理（见 4.4「页面转场实现约定」）。

#### 4.5.5 设置

- 与对话页在同一张纸上墨散切换，分组表单，细线分隔。
- 不使用传统 Switch 的绿色；开关使用墨色轨道 + 纸色圆点。
- 服务商编辑页：表单式，保存按钮在页脚；Key 输入框默认掩码，可切换显示。
- 「网络」分组中的「允许 HTTP」「跳过证书校验」使用危险样式（朱砂）+ 说明文字，开启时弹确认框。
- 非安全连接的服务商在列表与对话顶栏持续显示淡色标记。

#### 4.5.6 搜索中的状态

- 助手消息位置出现「正在翻阅资料…」+ 三个墨点扩散。
- 结果返回后，墨点收拢，文字开始浮现。
- 不显示进度条、不显示百分比。

### 4.6 深色模式

- 命名「夜纸」，不是简单反色：纸为深暖灰，墨为暖白，accent 降饱和。
- 纸纹透明度降低到 1.5%，避免噪点明显。
- 图片容器加 1dp 内描边，避免深色背景下边界消失。
- 跟随系统，可手动覆盖；切换时纸色做 300ms 交叉淡入，不闪白。

### 4.7 无障碍

- 所有交互元素 ≥ 48dp 触控区域。
- 正文对比度 ≥ 7:1（浅色）；次级文字 ≥ 4.5:1。
- 支持系统字体缩放至 200%：标题折行、代码块横向滚动、输入栏最大 6 行后内部滚动。
- 遵循系统「移除动画」设置；应用内可单独关闭。
- TalkBack：
  - 消息朗读顺序正确，代码块读作「代码块，Python，N 行」。
  - 发送按钮描述随状态变化（发送 / 停止）。
  - 纸张纹理与装饰不进入语义树。
- 不依赖颜色单独传达状态（错误同时有图标与文字）。

---

## 5. 技术设计

### 5.1 技术栈

| 层 | 选型 | 理由 |
| --- | --- | --- |
| 语言 | Kotlin 2.x | 官方推荐，协程友好 |
| UI | Jetpack Compose + Material 3 | 动效与自绘能力强，纸面效果易实现 |
| 架构 | MVVM + 单向数据流 + Clean 分层 | 可测试、可替换数据源 |
| DI | Hilt | 标准方案 |
| 本地库 | Room | 会话、消息、引用、全文搜索 |
| 偏好 | DataStore Preferences | 设置项 |
| 网络 | OkHttp + kotlinx.serialization | SSE 可控、体积小 |
| 图片 | Coil 3 | Compose 原生、支持 data URI |
| 导航 | Navigation Compose（单 Activity） | 转场自定义 |
| 异步 | Coroutines + Flow | 流式天然契合 |
| 构建 | Gradle KTS + Version Catalog | 依赖集中管理 |
| 最低版本 | **minSdk 35 / target 36 / compileSdk 36** | Android 15+，充分利用新 API |

minSdk 35 带来的直接收益：

- `Modifier.blur` 全量可用，纸面浮现的模糊过渡无需降级
- Photo Picker、Predictive Back、Edge-to-edge 默认行为一致
- 16KB page size 对齐要求明确，native 依赖需在构建时校验

不引入：Retrofit（SSE 支持弱）、Gson（用 kotlinx.serialization）、EventBus、Koin、任何统计 SDK。

### 5.2 架构

```
┌──────────────────────────────────────────────┐
│ UI (Compose)                                  │
│  ChatScreen / ConversationList / Settings     │
└───────────────┬──────────────────────────────┘
                │ StateFlow<UiState> / events
┌───────────────▼──────────────────────────────┐
│ ViewModel                                     │
│  ChatViewModel / SettingsViewModel            │
└───────────────┬──────────────────────────────┘
                │ suspend / Flow
┌───────────────▼──────────────────────────────┐
│ Domain                                        │
│  ChatOrchestrator                             │
│  SendMessageUseCase / BuildContextUseCase     │
│  SearchTool / TokenEstimator                  │
└───────┬───────────────────────┬──────────────┘
        │                       │
┌───────▼─────────┐   ┌─────────▼──────────────┐
│ Data            │   │ Platform               │
│ ConversationRepo│   │ SecretStore (Keystore) │
│ SettingsRepo    │   │ AttachmentProcessor    │
│ ProviderRepo    │   │ FileStore              │
└───────┬─────────┘   └────────────────────────┘
        │
┌───────▼──────────────────────────────────────┐
│ Sources                                       │
│  Room / DataStore / OkHttp / Files            │
│  LlmProvider: DeepSeek | OpenAI | Anthropic   │
│               Gemini | Ollama | LM Studio     │
│  SearchProvider: DeepSeek Search | Bocha      │
└──────────────────────────────────────────────┘
```

职责约束：

- UI 不直接接触网络与数据库。
- Orchestrator 只依赖接口，不依赖具体服务商。
- Provider 适配器只负责协议转换，不做重试与裁剪。
- Repository 是唯一持久化入口。

### 5.3 数据模型

#### Room 表

```sql
conversations(
  id TEXT PRIMARY KEY,
  title TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  pinned INTEGER NOT NULL DEFAULT 0,
  search_mode TEXT NOT NULL DEFAULT 'AUTO',
  profile_id TEXT,
  preview TEXT
)

messages(
  id TEXT PRIMARY KEY,
  conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  role TEXT NOT NULL,              -- user / assistant / system
  content TEXT NOT NULL,           -- Markdown 正文
  reasoning TEXT,                  -- 推理内容（可选展示）
  status TEXT NOT NULL,            -- streaming / completed / stopped / failed
  created_at INTEGER NOT NULL,
  model TEXT,
  usage_json TEXT,
  error_json TEXT,
  tool_calls_json TEXT
)

attachments(
  id TEXT PRIMARY KEY,
  message_id TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
  kind TEXT NOT NULL,              -- image / pdf / docx / text
  mime TEXT NOT NULL,
  local_path TEXT NOT NULL,        -- filesDir 相对路径
  original_name TEXT,
  size INTEGER NOT NULL,
  width INTEGER,
  height INTEGER,
  extracted_text TEXT,
  page_count INTEGER
)

citations(
  id TEXT PRIMARY KEY,
  message_id TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
  idx INTEGER NOT NULL,            -- 1-based，对应 [n]
  title TEXT NOT NULL,
  url TEXT NOT NULL,
  domain TEXT,
  snippet TEXT,
  provider TEXT
)

provider_profiles(
  id TEXT PRIMARY KEY,
  kind TEXT NOT NULL,              -- openai_compatible / anthropic / gemini
  name TEXT NOT NULL,
  base_url TEXT,
  model TEXT NOT NULL,
  secret_id TEXT,                  -- SecretStore 中的键，不存明文
  context_window INTEGER,
  supports_vision INTEGER,
  supports_tools INTEGER,
  allow_cleartext INTEGER NOT NULL DEFAULT 0,
  allow_insecure_tls INTEGER NOT NULL DEFAULT 0,
  is_default INTEGER,
  options_json TEXT
)

search_profiles(
  id TEXT PRIMARY KEY,
  kind TEXT NOT NULL,              -- deepseek / bocha
  name TEXT NOT NULL,
  base_url TEXT,
  secret_id TEXT,
  enabled INTEGER,
  is_default INTEGER,
  default_count INTEGER NOT NULL DEFAULT 5,
  options_json TEXT,               -- freshness / need_content / timeout 等
  last_tested_at INTEGER
)
```

全文搜索：

```sql
CREATE VIRTUAL TABLE messages_fts USING fts4(content, conversation_id);
-- 通过触发器或写入时同步 messages.content
```

#### 附件存储

```
filesDir/
  attachments/{conversationId}/{attachmentId}.jpg
  attachments/{conversationId}/{attachmentId}.pdf
  thumbnails/{attachmentId}.jpg
  exports/
```

- 数据库只存相对路径；删除会话时递归删除目录。
- 启动时做一次孤儿文件清理（保留最近 7 天未被引用的文件）。
- 缩略图长边 320px，列表使用。

#### 消息内容示例

```json
{
  "content": "这篇论文的核心贡献是……[1]\n\n```python\nprint('hi')\n```",
  "tool_calls_json": [
    {
      "name": "web_search",
      "arguments": "{\"query\":\"paper title\"}",
      "result_count": 5
    }
  ],
  "usage_json": { "input_tokens": 2100, "output_tokens": 640 }
}
```

### 5.4 LLM 接入层

#### 统一接口

```kotlin
interface LlmProvider {
    val kind: ProviderKind
    fun streamChat(request: LlmRequest): Flow<LlmEvent>
}

data class LlmRequest(
    val model: String,
    val systemPrompt: String?,
    val messages: List<LlmMessage>,
    val tools: List<ToolDefinition>,
    val temperature: Double?,
    val maxTokens: Int?,
    val forceToolCall: Boolean
)

sealed interface LlmMessage {
    data class User(val parts: List<ContentPart>) : LlmMessage
    data class Assistant(val parts: List<ContentPart>, val toolCalls: List<ToolCall>) : LlmMessage
    data class Tool(val toolCallId: String, val name: String, val content: String) : LlmMessage
}

sealed interface ContentPart {
    data class Text(val text: String) : ContentPart
    data class Image(val bytes: ByteArray, val mime: String) : ContentPart
    data class Document(val fileName: String, val mime: String, val bytes: ByteArray?) : ContentPart
    data class TextFile(val fileName: String, val text: String) : ContentPart
}

sealed interface LlmEvent {
    data class TextDelta(val text: String) : LlmEvent
    data class ReasoningDelta(val text: String) : LlmEvent
    data class ToolCallRequested(val calls: List<ToolCall>) : LlmEvent
    data class Usage(val input: Int, val output: Int) : LlmEvent
    data object Completed : LlmEvent
    data class Failed(val error: LlmError) : LlmEvent
}
```

#### 协议映射

DeepSeek 使用 OpenAI 兼容协议，因此并入第一列。

| 能力 | OpenAI 兼容（含 DeepSeek / Ollama / LM Studio） | Anthropic | Gemini |
| --- | --- | --- | --- |
| 端点 | `POST {base}/chat/completions` | `POST {base}/v1/messages` | `POST {base}/v1beta/models/{model}:streamGenerateContent?alt=sse` |
| 鉴权 | `Authorization: Bearer` | `x-api-key` + `anthropic-version` | `x-goog-api-key` |
| system | `role=system` 消息 | 顶层 `system` 字段 | `systemInstruction` |
| 文本增量 | `choices[].delta.content` | `content_block_delta.text_delta` | `candidates[].content.parts[].text` |
| 工具调用 | `delta.tool_calls[].function`（参数增量拼接） | `content_block_start(tool_use)` + `input_json_delta` | `parts[].functionCall`（完整 JSON） |
| 图片 | `image_url` data URL | `source: {type: base64}` | `inline_data: {mime_type, data}` |
| 结束标志 | `finish_reason` + `[DONE]` | `message_stop` | `finishReason` |
| 强制工具 | `tool_choice: "required"` | `tool_choice: {type: "any"}` | `toolConfig.functionCallingConfig.mode = "ANY"` |

实现注意：

- 流式解析使用 Okio 逐行读取，不依赖 `EventSource`，便于处理三种事件格式与取消。
- 工具参数增量按 `index` 累积，结束时统一 JSON 解析；解析失败降级为纯文本提示。
- 所有错误映射为 `LlmError`（鉴权、余额、限流、超时、内容拦截、证书、未知），UI 不解析原始 JSON。
- Base URL 规范化：去掉尾部 `/`；OpenAI 兼容配置允许填写 `https://host/v1` 或完整端点。
- 请求超时：连接 15s，写 30s，读 180s（流式场景由空闲超时控制）。
- 网络客户端按配置创建：普通配置使用全局安全客户端；开启「允许 HTTP」或「跳过证书校验」的配置使用独立客户端，并设置连接池隔离。

#### DeepSeek 图片输入

- 模型：`deepseek-flash`；支持 JPEG、PNG、GIF、WebP。
- 单张 ≤ 32MB，请求体 ≤ 48MB，每条请求最多 600 张；应用侧限制为单条消息 4 张、压缩后 ≤ 3MB。
- 图片仅允许出现在 user 消息中。
- 图片 token 上限 1024/张，按此估算成本。
- 其他 OpenAI 兼容服务按各自规则转换；Anthropic 使用 base64 source，Gemini 使用 inline_data。

#### 本地模型（Ollama / LM Studio）

- 预设 Base URL：Ollama `http://<host>:11434/v1`，LM Studio `http://<host>:1234/v1`。
- API Key 可空；部分实现要求任意非空字符串，UI 允许填写占位值。
- 「允许 HTTP」开启后，OkHttp 才允许明文请求；否则请求在发起前被拦截并提示。
- 「跳过证书校验」使用独立 `X509TrustManager` 与 `HostnameVerifier`，仅绑定该配置的客户端。
- 测试连接分别提示：DNS 解析失败、连接被拒绝、超时、SSL 证书错误、401。

#### 系统提示词（模板要点）

```
你是 PaperChat 中的 AI 助手，运行在用户的手机上。
- 使用简洁、结构化的 Markdown 回答。
- 如果提供了搜索结果，必须基于结果回答，并用 [1] [2] 标注引用。
- 不要编造来源；没有依据时明确说明。
- 代码块必须标注语言。
- 回答语言与用户一致。
```

### 5.5 流式与编排

#### 发送时序

```
ChatViewModel.send()
  → 写入 user message（status=completed）
  → 创建 assistant message（status=streaming）
  → ChatOrchestrator.run()
      → BuildContext：历史 + 附件 + 系统提示 + 工具
      → Provider.streamChat()
      → collect events：
           TextDelta → 节流更新 UI（每 50ms 合并）
           ToolCallRequested → SearchTool.execute()
              → 写入 citations（临时）
              → 追加 tool result → 再次调用 Provider（≤ 3 轮）
           Usage / Completed / Failed
      → 落库（完成时）
  → UI 渲染完成态
```

#### 持久化策略

- 流式过程中每 1s 将当前草稿写入内存状态，并在 `onStop` 或每 5s 落库一次（避免频繁 IO）。
- 完成、停止、失败时立即落库。
- 进程被杀后恢复：状态为 `streaming` 的消息标记为 `stopped`，保留已接收内容。

#### 生成取消

- ViewModel 持有 `Job`，停止时 `cancel()`。
- Provider 在协程取消时关闭 OkHttp Call。
- 取消后不产生错误提示，状态记为 `stopped`。

### 5.6 搜索编排

```kotlin
interface SearchProvider {
    val kind: SearchKind   // DEEPSEEK / BOCHA
    suspend fun search(query: String, options: SearchOptions): List<SearchResult>
}

data class SearchOptions(
    val count: Int = 5,
    val language: String? = null,
    val freshness: String? = null,
    val includeDomains: List<String> = emptyList(),
    val excludeDomains: List<String> = emptyList(),
    val needContent: Boolean = false,
    val timeoutMs: Long = 8_000
)

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val summary: String?,
    val siteName: String?,
    val siteIcon: String?,
    val publishedAt: String?,
    val score: Double?,
    val authority: Int?,
    val provider: SearchKind
)
```

流程细节：

1. **查询生成**：强制模式下由模型第一轮工具调用给出；自动模式下由模型自行决定。若模型未给出查询（兼容性兜底），取用户消息前 120 字作为单条查询。
2. **数量控制**：每次最多 2 条查询；每条查询使用当前配置的 `count`（3–10）。
3. **并发执行**：多条查询 `async` 并发，单条超时 8s。
4. **去重与排序**：按 URL 规范化去重；DeepSeek 按 `rerank_score` 降序，Bocha 按返回顺序 + 发布日期；最多保留 8 条。
5. **正文抓取（默认开启）**：对前 3 条 DeepSeek 结果并发调用 Fetch，单篇超时 8s；失败回退摘要。
6. **截断**：未抓取正文时每条 ≤ 800 字符、总计 ≤ 6,000；开启抓取时每篇 ≤ 4,000、总计 ≤ 12,000；超出按排名截断。
7. **注入格式**：

```
<search_results>
[1] 标题
URL: https://...
摘要: ...
正文: ...（开启抓取时）
[2] ...
</search_results>
```

8. **引用解析**：从最终 Markdown 中提取 `[n]`，与 results 索引对应；忽略越界索引；同一来源多次引用只保留一条。
9. **失败**：单条查询失败不阻塞其他查询；全部失败时回传 `search_unavailable`，模型据此声明。

#### DeepSeek Search 适配要点

- 端点：`POST https://api.deepseek.com/v1/tools/search`。
- 鉴权：与对话相同的 Bearer Key。
- 请求：`query`（1–128 字符）、`count`、`ori_question`、`need_content`。
- 域名过滤转换为搜索语法：包含 → `site:a.com OR site:b.com`；排除 → `-site:c.com`；语言 → `lang:zh,en`。
- 响应：`results[]`，字段见 3.5.3；`summary` 为空回退 `snippet`；`rerank_score ≥ 1.5` 视为优质。
- 错误：400、401、402（余额不足）、403、429、5xx。
- 计费：每次成功请求 5 元 / 1000 次；失败与无结果不计费。

#### DeepSeek Fetch 适配要点

- 端点：`POST https://api.deepseek.com/v1/tools/fetch`。
- 鉴权：与对话相同的 Bearer Key。
- 请求：`{ "url": "..." }`；URL 必须为含 host 的 HTTP/HTTPS 地址，长度 ≤ 8192。
- 响应：`{ "title": "...", "content": "# ..." }`，`content` 为 Markdown 正文。
- 默认对前 3 条结果抓取；单篇截断 4,000 字符；超时 8s；失败回退摘要。
- 计费：每 1,000 次成功请求 5 元；404、403 等失败不阻塞回答。
- 仅对 DeepSeek 搜索结果生效。

#### Bocha 适配要点

- 端点：`POST https://api.bocha.cn/v1/web-search`。
- 鉴权：独立 Bearer Key。
- 请求：`query`、`count`、`summary=true`、`freshness`；可选 `include` / `exclude`。
- 响应：`data.webPages.value[]`；优先 `summary`，回退 `snippet`。
- 错误：400、401、403（余额不足）、429、500。
- 时间字段：优先 `datePublished`；`dateLastCrawled` 末尾 `Z` 实际为 UTC+8，避免误解析。

#### 后续搜索源

Tavily、Brave、Serper、Exa、SearXNG 不进入 v1.0，但 `SearchProvider` 接口按上述 `SearchOptions` / `SearchResult` 契约保留，新增适配器即可接入。

### 5.7 附件管道

```
选择文件
  → 复制到 filesDir/attachments/{conversationId}/
  → 识别类型
      ├─ 图片：读取尺寸 → 压缩（长边 1568，JPEG 85）→ 生成缩略图
      ├─ PDF：PdfBox 提取文本
      │        └─ 无文本层 → PdfRenderer 渲染前 10 页为 JPEG
      ├─ DOCX：ZipInputStream 读取 word/document.xml → XmlPullParser 提取 <w:t>
      └─ 文本：UTF-8 读取（非法编码回退 GBK）
  → 生成 extracted_text（截断至 40k 字符）
  → 构建 ContentPart
```

- 解析在 `Dispatchers.IO` 执行，UI 显示「正在读取文档…」。
- 大文件先复制再解析，避免 SAF URI 权限失效。
- 图片压缩使用 `BitmapFactory` + `inSampleSize` 两级采样，避免 OOM。
- 单条消息总附件大小上限 30MB，超出阻止发送。
- 默认 DeepSeek 模型支持视觉，扫描件直接作为图片发送；若当前模型不支持视觉，提示切换或仅发送提取文本。

### 5.8 Markdown 渲染

#### 决策

**自研块级渲染器**，而不是直接嵌入 Markwon 或第三方 Compose Markdown 库。

理由：

- 纸感排版需要精确控制块间距、首行缩进、标题字体、引用线、脚注上标。
- 核心体验要求**按 Markdown 块逐个浮现**，第三方库无法暴露块级边界。
- 流式场景需要只重绘最后一个未完成块，自研可控制重组范围。

#### 实现

```
原始 Markdown
  → CommonMark 解析（commonmark-java）
  → 转换为 List<MdBlock>（自定义不可变模型）
  → Compose LazyColumn / Column 渲染
  → 行内样式转换为 AnnotatedString
```

块类型：

```kotlin
sealed interface MdBlock {
    data class Paragraph(val inlines: List<InlineNode>)
    data class Heading(val level: Int, val inlines: List<InlineNode>)
    data class BulletList(val items: List<List<MdBlock>>)
    data class OrderedList(val start: Int, val items: List<List<MdBlock>>)
    data class Quote(val children: List<MdBlock>)
    data class CodeBlock(val language: String?, val code: String)
    data class Table(val header: List<List<InlineNode>>, val rows: List<List<List<InlineNode>>>)
    data class Image(val url: String, val alt: String?)
    data class Rule
}
```

流式解析策略：

- 维护完整文本 buffer，解析节流 100ms。
- 以空行和块边界切分：已闭合的块生成稳定 `MdBlock`，末尾未闭合部分作为「流式段落」纯文本渲染。
- 稳定块使用 `key` 缓存，避免重复重组。
- 仅在块数量变化或最后一块内容变化时触发更新。

代码高亮：

- 轻量自研 tokenizer，覆盖常见语言的关键字、字符串、注释、数字。
- 输出 `AnnotatedString`，颜色取自主题（墨色系，低饱和）。
- 不引入 Highlight.js（WebView 性能差）。

表格：

- 横向滚动，列宽按内容自适应（最小 72dp）。
- 表头加粗 + 底部细线。
- 超过 5 列时首列固定（P1）。

#### 公式（后续）

v1.0 不引入 WebView 或公式渲染库，`$...$` / `$$...$$` 按源码文本展示。后续版本再评估离线 KaTeX 或原生 LaTeX 渲染。

### 5.9 密钥与安全

```kotlin
interface SecretStore {
    fun put(id: String, value: String)
    fun get(id: String): String?
    fun remove(id: String)
}
```

- Keystore 生成 AES-256-GCM 密钥（`AndroidKeyStore`，不可导出）。
- 密文格式：`iv(12B) + ciphertext`，Base64 存入 DataStore。
- 密钥别名与数据库分离；卸载应用即失效。
- 禁止将 Key 写入 Room、日志、崩溃信息、备份。
- Debug 网络日志对鉴权头脱敏，仅输出方法、URL、状态码、耗时。
- 外部链接仅允许 `http/https`，使用 Custom Tabs；拒绝 `intent://`、`file://`。
- 导出 Markdown 时不包含 API Key；导出前提示包含对话内容。

#### 开发密钥注入

仓库根目录 `.env`（已加入 `.gitignore`）：

```
DEEPSEEK_API_KEY=...
BOCHA_API_KEY=...
```

Gradle 在 Debug 构建中读取并注入 `BuildConfig.DEEPSEEK_API_KEY` / `BuildConfig.BOCHA_API_KEY`：

- 仅 `debug` 构建类型注入；`release` 构建字段为空字符串。
- 首次启动时若检测到非空 `DEEPSEEK_API_KEY` / `BOCHA_API_KEY`，自动创建 DeepSeek 对话、DeepSeek 搜索与 Bocha 搜索配置，并分别存入 Keystore 加密存储。
- 不把 Key 写入版本库、CI 日志、构建产物元数据。
- Release 构建确认不内置任何 Key；用户首次启动自行填写，发布包中不包含 `.env` 或开发 Key。

#### 明文 HTTP 与跳过证书校验

- Manifest 设置 `android:usesCleartextTraffic="true"` 以允许用户为局域网模型配置 HTTP；应用层默认拒绝所有非 HTTPS 请求，仅当配置 `allow_cleartext=true` 时放行。
- `allow_insecure_tls=true` 时，为该配置创建独立 OkHttpClient：

```kotlin
val trustAll = object : X509TrustManager {
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

OkHttpClient.Builder()
    .sslSocketFactory(SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(trustAll), SecureRandom())
    }.socketFactory, trustAll)
    .hostnameVerifier { _, _ -> true }
    .build()
```

- 该客户端设置独立连接池与缓存，不与安全客户端混用。
- 开启任一开关需二次确认；配置列表和对话页持续显示「非安全连接」标记。
- 不允许全局默认开启；不允许作用于 DeepSeek、OpenAI 等公网服务商预设（预设中隐藏该开关，仅自定义 / Ollama / LM Studio 可开启）。

### 5.10 性能

| 指标 | 目标 |
| --- | --- |
| 冷启动（中端机，到可输入） | ≤ 1.5s |
| 热启动 | ≤ 400ms |
| 首 token 渲染延迟 | ≤ 网络首包 + 300ms |
| 流式滚动帧率 | ≥ 55fps（60Hz） |
| 100 条消息会话内存 | ≤ 250MB |
| APK 体积（arm64 release） | ≤ 15MB |
| 长按/滑动响应 | ≤ 100ms |

策略：

- 启动：SplashScreen API 保持纸色；延迟初始化 Hilt 重组件；数据库首帧后异步打开。
- 列表：LazyColumn + 稳定 key；消息按需组合；历史分页每页 30 条。
- 流式：文本合并节流 50ms；Markdown 解析节流 100ms；未完成块纯文本渲染。
- 图片：按显示尺寸采样；列表使用缩略图；全屏才加载原图。
- 动画：只动 `alpha` / `translation` / `scale`；避免动画中触发测量；纸纹静态缓存。
- 内存：附件文件不整体读入内存（除图片压缩与 PDF 解析）；流结束后释放 buffer。
- 基线测试：Macrobenchmark 覆盖启动与滚动；CI 记录趋势。

### 5.11 测试与调试

| 层 | 工具 | 覆盖 |
| --- | --- | --- |
| 单元 | JUnit4 + Truth + Turbine | SSE 解析、上下文裁剪、token 估算、引用解析、Markdown 块解析 |
| 网络 | MockWebServer | DeepSeek 流式与工具调用、DeepSeek Search / Fetch、Anthropic / Gemini 流式、Bocha、超时、取消、证书错误 |
| 数据库 | Room in-memory | DAO、级联删除、FTS |
| UI | Compose UI Test | 发送、流式渲染、停止、搜索来源、设置保存、危险开关确认 |
| 性能 | Macrobenchmark + Baseline Profile | 启动、滚动、流式 |
| 手动 | 测试矩阵 | Android 15 / 16、深色、字体 200%、TalkBack |

调试入口（Debug 构建长按版本号开启）：

- 显示 token 估算与裁剪结果
- 显示原始 SSE 事件（脱敏）
- 显示当前搜索请求与耗时
- 切换「无动效」强制模式
- 导出当前会话 JSON

---

## 6. 项目结构

单模块起步，包内分层；当功能膨胀时再拆 `:core:*` / `:feature:*`。

```
app/src/main/java/com/paperchat/
├── PaperChatApp.kt
├── MainActivity.kt
├── core/
│   ├── designsystem/
│   │   ├── theme/            Color.kt Type.kt Shape.kt PaperTheme.kt
│   │   ├── component/        PaperSurface.kt InkButton.kt EmergeModifier.kt
│   │   ├── motion/           MotionTokens.kt
│   │   └── paper/            PaperBackground.kt PaperTexture.kt
│   ├── common/               Result.kt Dispatchers.kt TokenEstimator.kt
│   ├── network/              HttpClient.kt InsecureClientFactory.kt SseReader.kt
│   ├── security/             SecretStore.kt
│   └── database/             PaperChatDatabase.kt dao/ entity/
├── data/
│   ├── llm/
│   │   ├── LlmProvider.kt
│   │   ├── openai/           OpenAiCompatibleProvider.kt
│   │   ├── anthropic/        AnthropicProvider.kt
│   │   └── gemini/           GeminiProvider.kt
│   ├── search/
│   │   ├── SearchProvider.kt
│   │   ├── deepseek/         DeepSeekSearchProvider.kt DeepSeekFetchClient.kt
│   │   ├── bocha/            BochaSearchProvider.kt
│   │   └── SearchProviderFactory.kt
│   ├── repository/           ConversationRepository.kt SettingsRepository.kt ProviderRepository.kt
│   └── attachment/           AttachmentProcessor.kt PdfExtractor.kt DocxExtractor.kt ImageCompressor.kt FileStore.kt
├── domain/
│   ├── model/                Conversation.kt Message.kt ContentPart.kt Citation.kt
│   ├── usecase/              SendMessageUseCase.kt BuildContextUseCase.kt
│   └── orchestrator/         ChatOrchestrator.kt SearchTool.kt
├── feature/
│   ├── chat/                 ChatScreen.kt ChatViewModel.kt components/
│   ├── conversations/        ConversationListScreen.kt ConversationListViewModel.kt
│   ├── settings/             SettingsScreen.kt ProviderEditScreen.kt
│   ├── onboarding/           OnboardingScreen.kt
│   └── navigation/           PaperNavHost.kt
├── markdown/                 MdBlock.kt MarkdownParser.kt MarkdownRenderer.kt CodeHighlighter.kt
└── di/                       AppModule.kt NetworkModule.kt DatabaseModule.kt
```

约定：

- 每个 feature 一个 `UiState` + `UiEvent`，ViewModel 不持有 Compose 类型。
- 设计系统组件不依赖业务模型。
- Provider 适配器不抛异常，统一返回 `LlmEvent.Failed` / `Result`。
- 所有时间戳为 UTC epoch millis，展示时本地化。

---

## 7. 里程碑

### M0 · 纸与墨（脚手架 + 设计系统）

- 工程初始化：Compose、Hilt、Room、DataStore、版本目录，minSdk 35 / target 36
- 主题与 Token、纸张背景、噪点纹理、深色主题
- 动效基础：Emerge 修饰符、时长曲线常量、Reduced Motion 适配
- 启动动画、空会话页、输入栏静态版
- `.env` 读取与 Debug 构建 Key 注入、`.gitignore` 校验
- 交付：可运行的视觉原型（DeepSeek 配置已就绪，可发一条测试请求）

### M1 · 第一次对话（核心闭环）

- DeepSeek Preset（OpenAI 兼容）+ SSE 流式解析
- 消息发送、停止、重试、复制
- 自研 Markdown 渲染（基础语法 + 代码块）
- Room 持久化、会话自动创建
- 错误态（含 402）、上下文裁剪
- 交付：能真实对话的 MVP

### M2 · 搜索与多服务商

- DeepSeek Search 适配（默认）+ Bocha 适配
- DeepSeek Fetch 正文抓取（默认开启，可关闭）
- 搜索条目数设置、搜索模式、引用解析、来源 UI
- Anthropic、Gemini Provider
- Provider 配置、连接测试、多档案切换
- 设置页、会话列表、全文搜索
- 交付：功能完整的 Beta

### M3 · 多模态与本地模型

- 图片选择/相机、压缩、DeepSeek Vision 适配
- PDF / DOCX / 文本解析管道
- 附件 UI、全屏查看
- Ollama / LM Studio 预设、HTTP 允许、跳过 HTTPS 校验
- 危险开关确认与「非安全连接」标记
- 交付：多模态 Beta

### M4 · 打磨

- 表格、任务列表、脚注
- 导出 Markdown
- 动效精修、低端机降级
- 无障碍、字体缩放、TalkBack
- Macrobenchmark、Baseline Profile
- 交付：v1.0 候选

### M5 · 发布

- GitHub Releases：签名 APK、SHA-256、Release Notes、README 安装说明
- 隐私政策与 AI 内容标识
- 崩溃与兼容性回归
- 发布（暂不上架应用商店）

---

## 8. v1.0 验收标准

1. 冷启动到可输入 ≤ 1.5s（2025 年后的中端机）。
2. 新建会话 → 发送 → 流式回答 → 完成，全流程无阻塞。
3. 停止、重试、重新生成、复制均可正常工作。
4. Markdown 基础语法、表格、代码块渲染正确，长回答滚动无明显掉帧。
5. Debug 构建使用 `.env` 的 DeepSeek Key 可直接完成对话；`BOCHA_API_KEY` 存在时 Bocha 搜索自动可用，均无需手动配置。
6. DeepSeek Search 为默认搜索源，Bocha 可切换；两者都能返回来源并在回答中正确引用。
7. 搜索条目数可在 3–10 之间调整，实际请求与 UI 一致。
8. 正文抓取默认开启；关闭后不发起 Fetch 请求，搜索仍正常返回来源。
9. 图片与 PDF 可作为输入；DeepSeek `deepseek-flash` 能正确描述图片；PDF 文本能被提问。
10. 会话可新建、切换、重命名、置顶、删除；全文搜索命中正确。
11. 深色模式、字号缩放、减少动效均正常，无布局破裂。
12. API Key 不出现在日志、数据库、导出文件中；Release APK 不包含 `.env` 中的 Key。
13. 断网、错误 Key、402 余额不足、429 限流、流式中断均有明确提示与恢复路径。
14. Ollama / LM Studio 可通过局域网 HTTP 连接；开启跳过证书校验后可连接自签名 HTTPS 服务。
15. 通过 Android 15 / 16 两档设备的基础回归。
16. GitHub Release 提供签名 APK、SHA-256 校验文件、Release Notes 与隐私政策链接。

---

## 9. 风险

| 风险 | 影响 | 缓解 |
| --- | --- | --- |
| DeepSeek Search 为 2026-10 新上线接口 | 字段或限流可能调整 | 适配层隔离、契约测试、错误降级、可切换 Bocha |
| Release 用户未配置 Bocha Key | 搜索源只有 DeepSeek | 设置中标记「未配置」；DeepSeek 搜索可独立工作 |
| DeepSeek 搜索按次计费 | 用户成本 | 默认 5 条、最多 2 条查询、正文抓取可关闭、设置中说明计费 |
| 正文抓取默认开启增加费用与延迟 | 回答变慢、成本上升 | 仅抓前 3 条、每篇 4,000 字符、8s 超时、失败回退摘要、提供关闭开关 |
| 自研 Markdown 渲染工作量大 | 拖延 M1 | 先覆盖 80% 常见语法；表格后置；保留 Markwon 兜底方案 |
| 三家 API 流式与工具协议差异 | 适配复杂、边界多 | 统一中间模型 + MockWebServer 契约测试 |
| 流式渲染卡顿 | 核心体验受损 | 块级解析、节流、稳定 key、纯文本渲染未完成块 |
| PDF 解析库体积与兼容 | APK 膨胀、OOM | PdfBox 提取文本 + PdfRenderer 渲染扫描页；限制页数与大小 |
| 低端机动效掉帧 | 纸感变卡顿 | 自动降级、静态纸纹、减少模糊 |
| 内置开发 Key 泄露 | 费用被盗刷 | 仅 Debug 注入、`.env` 忽略、Release 不内置、Key 可随时轮换 |
| 明文 HTTP / 跳过证书校验被滥用 | 中间人攻击 | 默认关闭、二次确认、按配置隔离、持续标记、公网预设隐藏开关 |
| AI 生成内容合规 | 分发风险 | 生成内容标识、免责声明、隐私政策；README 中说明 |
| GitHub 分发无商店审核与自动更新 | 用户更新滞后、安装门槛高 | README 安装说明、SHA-256、版本号与 Release Notes；后续评估更新提示 |
| 模型上下文估算误差 | 超限失败 | 保守估算、默认 128k 预算、自动裁剪、失败重试一次 |

---

## 10. 决策记录与待确认

### 10.1 已确认

| 编号 | 决策 |
| --- | --- |
| D-01 | 搜索服务商内置 DeepSeek 与 Bocha，支持设置返回条目数 |
| D-02 | 应用名使用 PaperChat（包名暂定 `com.paperchat`） |
| D-03 | 预制 DeepSeek，对话与搜索共用 `.env` 中的 `DEEPSEEK_API_KEY` |
| D-04 | 默认搜索服务商为 DeepSeek |
| D-05 | 语音输入与朗读列入后续，v1.0 不做 |
| D-06 | 备份与恢复列入后续 |
| D-07 | 最低版本提高到 Android 15（API 35），面向 2025 年起发售的设备 |
| D-08 | 数学公式列入后续，v1.0 不做 |
| D-09 | 支持 Ollama / LM Studio；服务地址可显式允许 HTTP、跳过 HTTPS 校验 |
| D-10 | v1.0 不做任何分享能力 |
| D-11 | Release 构建不内置任何 Key，用户首次启动自行填写 |
| D-12 | DeepSeek Fetch 正文抓取默认开启，提供设置开关可关闭 |
| D-13 | v1.0 通过 GitHub Releases 公开提供 APK，暂不上架应用商店；商业化后续考虑 |
| D-14 | Bocha 使用 `.env` 的 `BOCHA_API_KEY` 预置；默认搜索仍为 DeepSeek |

### 10.2 仍需确认

1. **包名**：`com.paperchat` 是否确认；是否需要绑定自有域名。
2. **GitHub 仓库形态**：仅发布 APK，还是同时开源代码？影响 README、许可证与发布流程。
3. **其他搜索源**：Tavily / Brave / Serper 等是否在后续版本排期，还是长期只保留 DeepSeek + Bocha？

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

## 附录 B · 参考与依赖（候选）

- Jetpack Compose / Material 3 / Navigation Compose
- Hilt、Room、DataStore、OkHttp、kotlinx.serialization、Coil
- commonmark-java（Markdown AST）
- PdfBox-Android（PDF 文本提取）
- AndroidX SplashScreen、Photo Picker、Custom Tabs
- Macrobenchmark、Baseline Profile

## 附录 C · 默认配置

### DeepSeek 对话

```text
类型: OpenAI 兼容
Base URL: https://api.deepseek.com
模型: deepseek-flash
上下文窗口: 1048576
视觉: 支持
工具调用: 支持
Key: .env DEEPSEEK_API_KEY（Debug）/ 用户输入（Release）
```

### DeepSeek Search

```text
类型: DeepSeek Search
Base URL: https://api.deepseek.com
端点: /v1/tools/search
Key: 与 DeepSeek 对话共享
默认条目数: 5
need_content: false
读取网页正文: 开
Fetch 条数: 前 3
单篇截断: 4,000 字符
```

### DeepSeek Fetch

```text
端点: /v1/tools/fetch
默认: 开
抓取条数: 前 3
单篇截断: 4,000 字符
超时: 8s
失败: 回退该条摘要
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
```

### Ollama

```text
类型: OpenAI 兼容
Base URL: http://<电脑局域网 IP>:11434/v1
模型: 用户填写（如 qwen3、llama3.3）
Key: 可空
允许 HTTP: 开
跳过证书校验: 关
提示: OLLAMA_HOST=0.0.0.0；模拟器使用 10.0.2.2
```

### LM Studio

```text
类型: OpenAI 兼容
Base URL: http://<电脑局域网 IP>:1234/v1
模型: 用户填写
Key: 可空或任意占位
允许 HTTP: 开
跳过证书校验: 关
```

## 附录 D · Debug 构建密钥注入示意

```kotlin
// app/build.gradle.kts（示意）
val env = rootProject.file(".env")
    .takeIf { it.exists() }
    ?.readLines()
    ?.filter { it.isNotBlank() && !it.trimStart().startsWith("#") }
    ?.associate { line ->
        val key = line.substringBefore('=').trim()
        val value = line.substringAfter('=', "").trim()
        key to value
    }
    .orEmpty()

android {
    buildTypes {
        debug {
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"${env["DEEPSEEK_API_KEY"].orEmpty()}\"")
            buildConfigField("String", "BOCHA_API_KEY", "\"${env["BOCHA_API_KEY"].orEmpty()}\"")
        }
        release {
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"\"")
            buildConfigField("String", "BOCHA_API_KEY", "\"\"")
        }
    }
}
```

要求：

- `.env` 必须在 `.gitignore` 中，禁止提交。
- 构建脚本不得打印 Key。
- 首次启动读取后立即写入 Keystore 加密存储，不在 SharedPreferences 中保留明文。
- 提供 `.env.example` 作为模板，仅包含变量名。
