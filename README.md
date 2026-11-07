# PaperChat

把 AI 对话放回纸上的 Android 助手。

当前是 **v0.4.0-4 多模态附件版（Debug）**：打开应用是一页纸，内容从纸面浮现；DeepSeek 默认使用 Responses API，支持流式对话、网页搜索与引用来源。供应商和模型动态管理；会话支持搜索、置顶、重命名、导出与清空；输入栏支持图片（相册 / 相机）与 PDF、Word、文本文件，图片可全屏缩放并保存到相册。设置页补齐外观、对话偏好、数据与关于；首次启动有说明页，搜索首次开启会提示隐私，助手回答带 AI 内容标识。

版本与发布：当前只发布 Debug 构建，版本号采用 `n.n.n-x`（如 `0.4.0-4`）。除非明确要求，否则只递增 `x`；功能完整并确认后再评估 Release。

## 已实现

- 纸面视觉：暖白纸色、纸纹、桌面阴影、启动纸面展开
- DeepSeek 流式对话（Responses API，默认 `deepseek-flash`），支持停止、重试、重写、复制
- 供应商管理：卡片列表 → 供应商详情 → 模型列表三级页面
- 新增/删除供应商：名称、API Key、协议（OpenAI / OpenAI Responses / Anthropic）、接入端点
- DeepSeek 为锁定供应商（不可删除，固定 Responses API）；SiliconFlow 从 `.env` 预置，其余供应商可删除
- 模型自动获取：OpenAI/Responses 走 `GET /models`，Anthropic 走 `GET /v1/models`，自动过滤非对话模型
- 2026 模型默认值表：DeepSeek V4、Qwen3.5/3.6/3.8、GLM-5.x、Kimi K2.6/K2.7、LongCat 2.0、Step-3.5、Hy4、Xing4.0、GPT-6、Claude 5 等自动填入上下文、输出与视觉/工具/推理能力
- 模型管理：启用/禁用、设为默认、编辑能力值、添加自定义模型、隐藏/恢复 API 模型
- 聊天模型选择：输入栏模型 chip 按供应商分组列出已启用模型，选择后按会话记忆
- 服务商连接测试：显示延迟与可读错误
- 自研块级 Markdown 渲染：标题、段落、列表、引用、代码块、表格、图片
- 网页搜索：DeepSeek Search（默认）与 Bocha，可在输入栏长按 chip 切换
- 搜索开关：开 / 关两态，按会话记忆；开启后由模型决定是否检索，不强制搜索
- 搜索提供商面板：DeepSeek / Bocha 独立配置端点、Key、条目数、超时、正文抓取与 freshness，并支持测试搜索
- 搜索时间注入：开启搜索时向系统提示注入当前时间与时区，便于解析相对时间
- 搜索参数：返回条目数 3–10、DeepSeek 正文抓取（前 3 条，默认开启）
- 引用与来源：回答中的 `[n]` 上标可点击，自动滚动并高亮对应来源，来源随消息持久化
- 上下文预算：按模型窗口计算 128k 上限，自动省略较早消息并提示省略条数；超限时自动缩小预算重试一次
- 继续生成：停止或中断后从已有内容续写；引用到输入框；用户消息长按可编辑并重发
- 会话管理：列表搜索（标题 / 预览 / 消息内容）、置顶、重命名、删除、清空全部、导出 Markdown
- 设置页：外观（晨纸 / 米纸 / 冷纸、深色跟随 / 浅色 / 深色、字号、动效强度）、对话偏好（上下文预算 / 自动标题 / 保持键盘 / 流式渲染）、存储占用与缓存清理、隐私说明与开源许可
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
- 本地会话持久化（Room），会话列表、新建、删除、自动标题与最后消息预览
- 密钥使用 Android Keystore 加密存储
- 页面墨散转场：同一张纸上墨滴扩散侵蚀、从墨点聚现（`InkPageTransition`）
- 深色「夜纸」模式
- Debug 构建从仓库根目录 `.env` 注入 `DEEPSEEK_API_KEY`、`BOCHA_API_KEY` 与 `SILICONFLOW_API_KEY`

## 本版暂未包含

暂未包含：Ollama / LM Studio 本地模型与 HTTP/自签名证书选项、语音、公式、备份、分享。Gemini 不再支持；Anthropic 协议仍可作为自定义供应商协议使用。本地模型网络选项、系统「移除动画」与 TalkBack / 200% 字号回归仍在 PRD 执行看板中。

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
adb install -r app\build\outputs\apk\debug\PaperChat-0.4.0-4-debug.apk
```

APK 路径：`app/build/outputs/apk/debug/PaperChat-0.4.0-4-debug.apk`

## 说明

- Debug APK 内含 `.env` 中的开发用 Key，仅用于本地体验，不要公开分发。
- Release 构建不会内置任何 Key，首次启动由用户填写。
- 本版模拟器冷启动约 2.5s；真机通常更快，后续可加 Baseline Profile 与启动优化。
- 详细需求、视觉规范与技术设计见 `docs/PRD-and-Design.md`。
