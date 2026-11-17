# PaperChat 构建、测试与发布

适用于 `0.4.0-20`。当前阶段只发布 Debug 构建；Release 工程已配置，但正式包尚未对外发布。

## 1. 环境

- JDK 21
- Android SDK（本机路径见 `local.properties`）
- Android 15（API 35）及以上设备或模拟器
- 当前 APK 只包含 `arm64-v8a` 与 `x86_64`

```powershell
$env:JAVA_HOME='F:\SDK\jdk-21'
```

## 2. Debug 构建

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\PaperChat-0.4.0-20-debug.apk
```

Debug 构建会从仓库根目录 `.env` 注入开发用 Key：

```env
DEEPSEEK_API_KEY=...
BOCHA_API_KEY=...
SILICONFLOW_API_KEY=...
```

- Debug APK 内含这些 Key，只用于本地体验，不要公开分发。
- Release 构建的对应字段为空，不内置任何 Key。

## 3. 测试

```powershell
# 单元测试（JVM）
.\gradlew.bat :app:testDebugUnitTest

# 仪器测试（Room、迁移、Compose UI）
.\gradlew.bat :app:connectedDebugAndroidTest

# Lint
.\gradlew.bat :app:lintDebug
```

当前测试规模：35 个单元测试文件、28 个仪器测试文件。

覆盖范围：

- OpenAI 兼容 / Responses / Anthropic 的 SSE 解析、工具调用、图片 payload、错误映射、取消与 Token 用量
- DeepSeek Search / Fetch、Bocha、超时、部分失败与全部失败降级
- 上下文预算、超限识别、Context Composer、附件预算、引用解析
- Markdown / LaTeX 解析、代码高亮、表格列宽、Mermaid 渲染
- 澄清协议、判定门控、卡片 tab / 一题一屏 / 作答与跳过 / 记录回看
- 专家规则、提示词合成、备份 v1/v2 与澄清 ID 映射
- Room DAO、级联删除、消息分支、迁移 1→12、默认模型回退
- 使用统计聚合、年度热力图、备份恢复、替换失败回滚
- Compose：发送、停止、离线禁用、搜索开关、来源、供应商表单、搜索提供商、设置页、统计页、分支与胶囊

仍需补强：

- 搜索 FTS 索引与更多异常迁移路径
- 完整 TalkBack 朗读顺序与更多 200% 字号组合
- 真机启动、滚动、流式回归与 Baseline Profile 重新生成

## 4. Baseline Profile

Baseline Profile 由 `:baselineprofile` 模块生成：

```powershell
.\gradlew.bat :app:generateReleaseBaselineProfile
```

生成结果写入：

```text
app/src/release/generated/baselineProfiles/baseline-prof.txt
```

该文件需要随源码提交。生成过程会启动应用、打开会话列表与设置页；建议在接近真机的设备上重新生成一次。

## 5. Macrobenchmark

```powershell
# 启动耗时
.\gradlew.bat ":baselineprofile:connectedBenchmarkReleaseAndroidTest" `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.paperchat.baselineprofile.StartupBenchmark"

# 设置页滚动
.\gradlew.bat ":baselineprofile:connectedBenchmarkReleaseAndroidTest" `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.paperchat.baselineprofile.ScrollBenchmark"

# 流式 Markdown（含公式与滚动场景）
.\gradlew.bat ":baselineprofile:connectedBenchmarkReleaseAndroidTest" `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.paperchat.baselineprofile.MarkdownStreamBenchmark"
```

解析层微基准不需要设备：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests com.paperchat.ui.markdown.MarkdownParserPerformanceTest
```

说明：

- `:baselineprofile` 已设置 `androidx.benchmark.suppressErrors=EMULATOR`，模拟器上也能跑通；正式性能数据应使用真机。
- 启动报告同时关注首帧与 `reportFullyDrawn()` 对应的完整可用时间。
- 流式报告包含混合 Markdown、公式与滚动压力场景。
- 报告位于 `baselineprofile/build/outputs/connected_android_test_additional_output/` 与 `baselineprofile/build/reports/androidTests/connected/`。

## 6. Release 签名

1. 生成 keystore（只需一次，妥善保管）：

```powershell
keytool -genkeypair -v -keystore release.jks -alias paperchat `
  -keyalg RSA -keysize 4096 -validity 10000
```

2. 复制 `keystore.properties.example` 为 `keystore.properties`，填写路径与密码。该文件已被 `.gitignore` 忽略。

3. 构建：

```powershell
.\gradlew.bat :app:assembleRelease
```

输出：

```text
app/build/outputs/apk/release/PaperChat-0.4.0-20-release.apk
```

如果没有 `keystore.properties`，Release 仍会执行 R8 与资源压缩，但产出未签名 APK。

本地体验包可使用 `-PuseDebugReleaseSigning` 强制采用 Debug 签名；该参数优先于正式签名配置，仅用于测试，不用于公开发布：

```powershell
.\gradlew.bat -PuseDebugReleaseSigning :app:assembleRelease
```

## 7. GitHub Releases

工作流：`.github/workflows/release.yml`，手动触发并填写版本号。

需要配置的仓库 secrets：

| Secret | 内容 |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | `release.jks` 的 Base64 编码 |
| `RELEASE_STORE_PASSWORD` | keystore 密码 |
| `RELEASE_KEY_ALIAS` | key alias |
| `RELEASE_KEY_PASSWORD` | key 密码 |

Base64 编码示例：

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Clipboard
```

工作流会构建签名 APK、生成 SHA-256，并创建 `v<version>` GitHub Release。

## 8. 发布前回归

- [ ] `:app:testDebugUnitTest` 全部通过
- [ ] `:app:connectedDebugAndroidTest` 全部通过
- [ ] `:app:lintDebug` 无 error
- [ ] `:app:assembleRelease` 成功，APK ≤ 15MB
- [ ] Android 15（API 35）与 Android 16（API 36）上冷启动、发送、附件、搜索、设置页
- [ ] 系统字号 200% 下主要页面无截断
- [ ] 系统「移除动画」下无必须依赖动画的功能
- [ ] TalkBack 完整朗读顺序
- [ ] 首次安装引导、空 Key 引导、权限拒绝路径
- [ ] 先澄清后回答的三类典型输入（矛盾 / 歧义 / 缺约束）
- [ ] 合并恢复与替换恢复各跑一遍，确认附件可打开、密钥提示正确
- [ ] Release APK 不含 `.env` Key，签名与 SHA-256 正确
