# PaperChat

把 AI 对话放回纸上的 Android 助手。

当前是 **v0.4.0-19 先澄清后回答版（Debug）**：打开应用是一页纸，内容从纸面浮现；DeepSeek 默认使用 Responses API，支持流式对话、网页搜索与引用来源。供应商、模型与专家动态管理；新增本地使用统计，按真实请求汇总 Token，提供 GitHub 风格年度热力图、选日明细和模型分布，并随本地备份恢复。会话支持搜索、置顶、重命名、导出与清空；输入栏支持图片与 PDF、Word、文本文件。补全单元 / 网络 / Room / Compose 测试，并加入 R8、Baseline Profile、Macrobenchmark 与 GitHub Release 工作流。

版本与发布：当前只发布 Debug 构建，版本号采用 `n.n.n-x`（如 `0.4.0-19`）。除非明确要求，否则只递增 `x`；功能完整并确认后再评估 Release。

## 已实现

- 纸面视觉：暖白纸色、纸纹、桌面阴影、启动纸面展开
- DeepSeek 流式对话（Responses API，默认 `deepseek-flash`），支持停止、重试、重写、复制
- 供应商管理：卡片列表 → 供应商详情 → 模型列表三级页面
- 新增/删除供应商：名称、API Key、协议（OpenAI / OpenAI Responses / Anthropic）、接入端点
- 本地模型：Ollama / LM Studio 预设（OpenAI 兼容，模拟器用 `10.0.2.2`，真机填电脑局域网 IP），无需 API Key
- 网络选项：按供应商允许 HTTP 明文、跳过 HTTPS 证书校验，均需二次确认；跳过校验的客户端使用独立连接池
- 非安全标记：供应商列表与对话顶栏持续显示「非安全连接」；连接测试区分 DNS、连接拒绝、超时、证书与 401
- DeepSeek 为锁定供应商（不可删除，固定 Responses API）；SiliconFlow 从 `.env` 预置，其余供应商可删除
- 模型自动获取：OpenAI/Responses 走 `GET /models`，Anthropic 走 `GET /v1/models`，自动过滤非对话模型
- 2026 模型默认值表：DeepSeek V4、Qwen3.5/3.6/3.8、GLM-5.x、Kimi K2.6/K2.7、LongCat 2.0、Step-3.5、Hy4、Xing4.0、GPT-6、Claude 5 等自动填入上下文、输出与视觉/工具/推理能力
- 模型管理：启用/禁用、设为默认、编辑能力值、添加自定义模型、隐藏/恢复 API 模型
- 聊天模型选择：输入栏模型 chip 按供应商分组列出已启用模型，选择后按会话记忆
- 专家：每个专家是一段独立的系统提示词，可选启用排版 / 事实 / 附件 / 搜索 / 澄清规则；规则全关时只发送专家原文
- 专家作用范围：会话级记忆 + 全局默认专家；对话顶栏专家 chip 快速切换，设置页管理内置只读预设与自定义专家
- 专家规则门控：关闭搜索规则时隐藏搜索入口且不声明 `web_search`；关闭附件规则时隐藏附件入口并拦截草稿附件
- 服务商连接测试：显示延迟与可读错误
- 自研块级 Markdown 渲染：标题、段落、列表与任务列表、引用、代码块（多语言高亮）、表格（对齐与自适应列宽）、块级与行内图片、裸链接、常见内联 HTML、引用上标与文本选择
- Markdown / LaTeX 阅读：`$...$`、`$$...$$`、`\(...\)`、`\[...\]`，RaTeX 原生 Canvas 离线渲染；行内公式基线对齐，块公式支持横向滚动、复制源码、失败源码回退与 TalkBack 描述；代码、链接地址和货币不误解析
- Mermaid 图表：`mermaid` 代码块由 Merman 原生 Rust 引擎离线渲染为 SVG，再由 AndroidSVG 栅格化；支持 flowchart、sequence、class、state、ER、gantt、mindmap、timeline、pie 等家族，横向滚动、复制源码、失败回退，流式未闭合时保持源码显示
- 网页搜索：DeepSeek Search（默认）与 Bocha，可在输入栏长按 chip 切换
- 搜索开关：开 / 关两态，按会话记忆；开启后由模型决定是否检索，不强制搜索
- 搜索提供商面板：DeepSeek / Bocha 独立配置端点、Key、条目数、超时、正文抓取与 freshness，并支持启用 / 禁用与测试搜索
- 搜索时间注入：开启搜索时向系统提示注入当前时间与时区，便于解析相对时间
- 搜索参数：返回条目数 3–10、DeepSeek 正文抓取（前 3 条，默认开启）
- 引用与来源：回答中的 `[n]` 上标可点击，自动滚动并高亮对应来源，来源随消息持久化
- 先澄清后回答：发送前用轻量判定识别矛盾、歧义与缺失前提，以多 tab「一题一屏」卡片收集选项或自定义答案；展示原始问题与判定原因，支持跳过、取消、返回键撤回、待澄清恢复、8s 超时静默降级、专家规则硬关闭；自定义答案上限 1000 字并计数，作答后以 `<clarification>` 块并入请求并让模型回显采用的关键补充
- 上下文预算：按模型窗口计算 128k 上限，自动省略较早消息并提示省略条数；超限时自动缩小预算重试一次
- Context Compact：超预算或手动触发时生成持久化摘要胶囊，保留最近原文且不删除历史；支持自动 / 手动压缩、重压缩、删除、0–20 条原文保留、专用压缩模型与提示词，分支间摘要隔离，并随备份恢复
- 生成参数：全局默认与会话级覆盖 Temperature、Top P、Top K、最大输出、Frequency / Presence Penalty、推理等级与 Anthropic 思考预算；仅发送当前协议支持字段，空值跟随上层或模型默认，并随备份恢复
- 继续生成：停止或中断后从已有内容续写；引用到输入框；用户消息长按可编辑并重发
- 非破坏性消息分支：编辑旧问题或重写回答会创建同级分支，保留原消息与后续路径；分支序号与前后切换、全分支搜索、活动分支 Markdown 导出
- 会话管理：列表搜索（标题 / 预览 / 消息内容 / 澄清答案，命中澄清时定位到对应分支消息）、置顶、重命名、删除、清空全部、导出 Markdown
- 设置页：外观（10 种纸张背景：晨纸 / 米纸 / 冷纸 / 横线 / 方格 / 点阵 / 牛皮纸 / 羊皮纸 / 双色便签，自定义对话背景图片与 0–30 模糊度、对话按钮 0–100% 不透明度（100% 为完全不透明），深色跟随 / 浅色 / 深色、字号）、对话偏好（上下文预算 / 自动压缩 / 澄清模式、上限、判定模型与提示词 / 自动标题 / 保持键盘 / 流式渲染）、本地备份与恢复、使用统计、存储占用与缓存清理、隐私说明与开源许可
- 使用统计：本地记录真实模型请求与服务商返回的输入 / 输出 Token；按用途（含澄清判定）与时间汇总，提供 GitHub 风格年度用量热力图、选日明细和模型分布，并显示澄清作答 / 跳过计数与跳过率；支持独立清除并随备份恢复，不上传统计数据
- 澄清记录：作答后的用户消息底部显示可折叠「澄清记录 · N 问」，展开可回看问题与答案；Markdown 导出在该消息下附带引用块
- 备份恢复：通过系统文件选择器导出版本化 `.paperchat` ZIP（格式 v2），包含会话、消息、引用、附件、自定义对话背景、供应商、模型、专家、上下文摘要、澄清记录、使用统计与非敏感设置；兼容 v1 备份，支持预览、合并与替换恢复、附件校验和失败回滚；不包含任何 API Key，替换恢复后需重新填写
- 首次启动说明页：AI 可能出错、数据仅存本机、搜索会发往第三方；无可用模型时输入栏提示去配置
- 首次开启搜索展示隐私提示；助手回答底部标注「内容由 AI 生成，请自行核实」
- 图片输入：Photo Picker 多选、相机拍摄，单条最多 4 张；长边 1568 / JPEG 85 / ≤ 3MB 压缩，保留原图
- 按模型 `supportsVision` 显示图片入口；非视觉模型下历史图片降级为占位文本
- 文档输入：PDF 文本层（PdfBox）、扫描页渲染（PdfRenderer，最多 10 页）、DOCX、TXT / MD 编码回退
- 附件限制：单文件 20MB、提取文本 40k 字符、单条图片总数上限 10
- 附件卡片与消息内展示；图片全屏双指缩放、双击放大、保存到相册；文档提取文本可预览
- OpenAI 兼容 / Responses / Anthropic 三种协议的多模态映射，图片 Base64 随请求发送
- 图片按 900 token/张、文档按提取文本计入上下文预算
- 附件随消息持久化；删除会话 / 清空全部时级联删除文件，启动时清理孤儿文件
- 搜索提供商启用 / 禁用：默认提供商自动回退，禁用后不出现在快捷菜单与搜索结果路径
- 无障碍：系统字号 200% 布局、TalkBack 语义、48dp 触控区域、系统「移除动画」与固定精简动效
- 测试：SSE / 非流式响应 / 三协议 Token 用量 / 搜索客户端 / 网络选项 / 引用 / Markdown 解析 / 代码高亮 / 表格列宽 / 附件预算 / 备份格式 / ContextComposer / 生成参数与三协议参数映射单元测试，ChatViewModel 状态机与活动分支请求隔离、自动与手动 Compact、Room DAO、使用统计聚合与热力图、消息树与摘要胶囊、备份合并与替换恢复、恢复对话框、迁移 1→12、澄清协议 / 判定门控 / 作答与跳过 / 卡片 tab 与一题一屏 / 记录回看、专家澄清规则、备份 v1/v2 与澄清 ID 映射、澄清统计计数与 Markdown / LaTeX 渲染等 Compose UI 仪器测试
- 发布工程：签名配置模板、R8 + resource shrink、Baseline Profile、Macrobenchmark（启动、滚动、流式 Markdown）、GitHub Releases 工作流
- 本地会话持久化（Room），会话列表、新建、删除、自动标题与最后消息预览
- 密钥使用 Android Keystore 加密存储
- 页面翻页转场：设置与详情从右侧覆盖并向右退出；会话列表从左侧覆盖并向左退出；选择其他会话或新建会话从右侧进入。目标页在退出转场中保持不动，接缝带轻微阴影（`InkPageTransition` / `PageTransitionStyle.PAGE_COVER`）
- 当前阶段仅开放「精简 + 翻页」转场（`MotionScale.REDUCED` + `PageTransitionStyle.PAGE_COVER`）；墨点模糊代码暂时屏蔽，不开放选择
- 消息流顶栏渐隐：列表延伸到标题栏背后，滚动时在标题栏区域内溶解进纸面（`Modifier.edgeDissolve`）
- 深色「夜纸」模式
- Debug 构建从仓库根目录 `.env` 注入 `DEEPSEEK_API_KEY`、`BOCHA_API_KEY` 与 `SILICONFLOW_API_KEY`

## 本版暂未包含

暂未包含：语音、定时备份、跨设备同步、分享。Gemini 不再支持；Anthropic 协议仍可作为自定义供应商协议使用。TalkBack 完整朗读回归与 Android 15 真机回归仍在执行看板中。

## 开发约定

- **页面切换统一走 `ui/motion/InkPageTransition`**，不要在页面里直接写 `Crossfade`、`AnimatedVisibility`、`AnimatedContent` 或横滑转场。
- 新增页面只需要加页面枚举值和对应的 `when` 分支；转场时长与墨散节奏在 `InkTransitionDefaults` 里统一调整，不要在调用点硬编码。
- 单个元素（列表项、提示条、按钮）的进出使用 `Modifier.inkDissolve`，不要用整页转场。
- `PaperSurface` 只画一次，页面内容不要再自带纸张背景、阴影或圆角。
- 完整视觉与动效规范见 `docs/PRD-and-Design.md` 4.4 节「页面转场实现约定」。

## 构建与安装

环境：JDK 21、Android SDK（本机为 `F:\SDK\android`）、Android 15+ 设备或模拟器。

```powershell
# 1. 准备根目录 .env
DEEPSEEK_API_KEY=...
BOCHA_API_KEY=...
SILICONFLOW_API_KEY=...

# 2. 构建
$env:JAVA_HOME='F:\SDK\jdk-21'
.\gradlew.bat :app:assembleDebug

# 3. 安装
adb install -r app\build\outputs\apk\debug\PaperChat-0.4.0-18-debug.apk
```

APK 路径：`app/build/outputs/apk/debug/PaperChat-0.4.0-18-debug.apk`

测试与发布：单元测试、仪器测试、Baseline Profile、Macrobenchmark、Release 签名与 GitHub Releases 见 `docs/RELEASE.md`。

## 说明

- Debug APK 内含 `.env` 中的开发用 Key，仅用于本地体验，不要公开分发。
- Release 构建不会内置任何 Key，首次启动由用户填写。
- 本版模拟器冷启动约 2.5s；真机通常更快，后续可加 Baseline Profile 与启动优化。
- 详细需求、视觉规范与技术设计见 `docs/PRD-and-Design.md`。
