# PaperChat

把 AI 对话放回纸上的 Android 助手。

当前是 **v0.3.0 多服务商版**：打开应用是一页纸，内容从纸面浮现；DeepSeek 默认使用 Responses API，支持流式对话、网页搜索与引用来源，也可以切换到 OpenAI 兼容、Anthropic 与 Gemini。

## 已实现

- 纸面视觉：暖白纸色、纸纹、桌面阴影、启动纸面展开
- DeepSeek 流式对话（Responses API，默认 `deepseek-flash`），支持停止、重试、重写、复制
- 多服务商：DeepSeek / OpenAI 兼容 / Anthropic / Gemini，各服务商独立保存密钥、模型与 Base URL
- 服务商连接测试：显示延迟与可读错误
- 自研块级 Markdown 渲染：标题、段落、列表、引用、代码块、表格、图片
- 网页搜索：DeepSeek Search（默认）与 Bocha，可在输入栏长按 chip 切换
- 搜索模式：自动 / 强制 / 关闭，按会话记忆；新会话默认模式可在设置中修改
- 搜索参数：返回条目数 3–10、DeepSeek 正文抓取（前 3 条，默认开启）
- 引用与来源：回答中的 `[n]` 上标可点击，自动滚动并高亮对应来源，来源随消息持久化
- 本地会话持久化（Room），会话列表、重命名、新建、删除
- 设置页：服务商切换与连接测试、搜索服务商、Bocha Key、条目数、正文抓取、默认搜索模式
- 密钥使用 Android Keystore 加密存储
- 页面墨散转场：同一张纸上墨滴扩散侵蚀、从墨点聚现（`InkPageTransition`）
- 深色「夜纸」模式
- Debug 构建从仓库根目录 `.env` 注入 `DEEPSEEK_API_KEY` 与 `BOCHA_API_KEY`

## 本版暂未包含

图片/PDF 输入、Ollama / LM Studio 本地模型与 HTTP/自签名证书选项、语音、公式、备份、分享。它们对应设计文档里的后续里程碑。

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

# 2. 构建
$env:JAVA_HOME='F:\SDK\jdk-21'
.\gradlew.bat :app:assembleDebug

# 3. 安装
adb install -r app\build\outputs\apk\debug\PaperChat-0.3.0-debug.apk
```

APK 路径：`app/build/outputs/apk/debug/PaperChat-0.3.0-debug.apk`

## 说明

- Debug APK 内含 `.env` 中的开发用 Key，仅用于本地体验，不要公开分发。
- Release 构建不会内置任何 Key，首次启动由用户填写。
- 本版模拟器冷启动约 2.5s；真机通常更快，后续可加 Baseline Profile 与启动优化。
- 详细需求、视觉规范与技术设计见 `docs/PRD-and-Design.md`。
