# PaperChat 构建、测试与发布

适用于 `0.4.0-31`。源码已发布到 GitHub；当前发布 Debug 构建与 Debug 签名 RC，正式签名包尚未对外发布。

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
.\scripts\install-apk.ps1 app\build\outputs\apk\debug\PaperChat-0.4.0-31-debug.apk
```

小米 / HyperOS 通过 USB 安装时会弹出安全中心的「USB安装提示」，必须在倒计时内点击「继续安装」，否则会按用户取消处理。`scripts/install-apk.ps1` 会在安装期间轮询设备 UI 层级并自动点击该按钮；非小米设备或无需确认时行为与 `adb install -r` 一致。若本机执行策略禁止运行脚本，可改用 `powershell -ExecutionPolicy Bypass -File .\scripts\install-apk.ps1 <apk>`。

Debug 构建会从仓库根目录 `.env`（或 `-P` 属性）读取开发用 Key；公开 Release 不读取 `.env`，也不注入任何 Key，地图能力默认关闭。

```env
DEEPSEEK_API_KEY=...
BOCHA_API_KEY=...
SILICONFLOW_API_KEY=...
AMAP_WEB_KEY=...
AMAP_ANDROID_SDK_KEY=...
```

- Debug APK 内含这些 Key，只用于本地体验，不要公开分发。
- 公开 Release 的 5 个 Key 全部为空（`DEEPSEEK_API_KEY` / `BOCHA_API_KEY` / `SILICONFLOW_API_KEY` / `AMAP_WEB_KEY` / `AMAP_ANDROID_SDK_KEY`），`BuildConfig.AMAP_ENABLED` 为 `false`，地图入口与地图工具关闭。
- 自编译 Release 需要地图时，必须显式传 `-PenableMap=true`，并同时提供 `-PamapWebKey` 与 `-PamapAndroidSdkKey`；缺一会在配置阶段失败。Release 不会回退读取 `.env`。高德 Web Key 随 APK 分发、可被反编译提取，需自行管控配额与轮换。

## 3. 测试

```powershell
# 单元测试（JVM）
.\gradlew.bat :app:testDebugUnitTest

# 仪器测试（Room、迁移、Compose UI）
.\gradlew.bat :app:connectedDebugAndroidTest

# Lint
.\gradlew.bat :app:lintDebug
```

当前测试规模：38 个单元测试文件、29 个仪器测试文件。

当前结果：单元测试 199/199；历史全量仪器测试 170/170（API 36 模拟器，含 Compose UI）。本次变更相关迁移测试 11/11 在 Android 17 真机通过；Compose 测试类在 HyperOS 上仍可能卡在测试 Activity 启动，需以模拟器结果 + 真机手动验收为准。

Android 17 需要 Espresso 3.7.0：Compose BOM 2026.09 仍传递 3.5.0，`InputManager.getInstance` 反射在 API 37 上会失败；版本目录已显式固定 3.7.0。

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

- 更多异常迁移路径
- TalkBack 完整朗读顺序：`0.4.0-21` 明确不验证；HyperOS 上 Compose 测试类启动卡住
- Macrobenchmark 定期复跑（Android 17 真机基线已建立）

搜索 FTS 已完成可行性验证，结论为不实施（Android SQLite 无 FTS5、FTS4 不支持中文子串），详见 `docs/archive/Fts-Spike.md`。

Room 已升至 v14（usage_records 增加 `firstTokenAt`）；旧备份恢复该字段为空，迁移测试覆盖 13→14。

## 4. Baseline Profile

Baseline Profile 由 `:baselineprofile` 模块生成：

```powershell
.\gradlew.bat :app:generateReleaseBaselineProfile
```

生成结果写入：

```text
app/src/release/generated/baselineProfiles/baseline-prof.txt
app/src/release/generated/baselineProfiles/startup-prof.txt
```

这两个文件需要随源码提交；生成器已启用 `includeInStartupProfile = true`。`0.4.0-21` 已在 Android 17 真机重新生成（22k 级规则，含启动规则）。生成过程会启动应用、打开会话列表与设置页；`benchmarkRelease` 跟随 Release 仅打包 `arm64-v8a`，因此需要在 arm64 真机上生成，x86_64 模拟器无法安装。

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

### 5.1 真机参考基线（0.4.0-21）

设备：`25053RP5CC`，Android 17（API 37），arm64；每项 5 次迭代，日常机非实验室环境，仅用于回归对比。

| 场景 | 指标 | 中位 | P90 | P95 | P99 |
| --- | --- | --- | --- | --- | --- |
| 冷启动 | `timeToInitialDisplayMs` | 124.7ms | — | — | — |
| 冷启动 | `timeToFullDisplayMs` | 177.1ms | — | — | — |
| 设置页滚动 | `frameDurationCpuMs` | 2.5ms | 3.3ms | 3.6ms | 4.2ms |
| 设置页滚动 | `frameOverrunMs` | -8.7ms | -7.5ms | -6.5ms | -5.4ms |
| 流式 Markdown | `frameDurationCpuMs` | 8.4ms | 26.3ms | 28.4ms | 32.1ms |
| 流式 Markdown | `frameOverrunMs` | 6.4ms | 14.8ms | 16.7ms | 20.3ms |
| 流式 Markdown + 公式 + 滚动 | `frameDurationCpuMs` | 4.4ms | 21.4ms | 24.6ms | 28.1ms |
| 流式 Markdown + 公式 + 滚动 | `frameOverrunMs` | -2.3ms | 10.3ms | 13.2ms | 17.2ms |

冷启动为 5 次的中位值；其余为 5 次迭代合并后的百分位。流式场景 P90 以上仍有少量超帧，作为后续优化参考。

解析层微基准不需要设备：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests com.paperchat.ui.markdown.MarkdownParserPerformanceTest
```

说明：

- `benchmarkRelease` 跟随 Release 仅打包 `arm64-v8a`，Macrobenchmark 需要 arm64 真机，x86_64 模拟器无法安装。
- `:baselineprofile` 仍设置 `androidx.benchmark.suppressErrors=EMULATOR`，仅用于 arm64 模拟器环境；正式性能数据应使用真机。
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
app/build/outputs/apk/release/PaperChat-0.4.0-31-release.apk
```

Release 变体只打包 `arm64-v8a`，并压缩原生库；`0.4.0-22` 的 APK 约 40.4MB（含高德 `3dmap` 原生库约 11.5MB）。Debug 变体仍包含 `arm64-v8a` 与 `x86_64`，但高德 `3dmap` 只有 ARM 原生库，x86_64 上交互地图不可用。

如果没有 `keystore.properties`，Release 仍会执行 R8 与资源压缩，但产出未签名 APK。

本地体验包可使用 `-PuseDebugReleaseSigning` 强制采用 Debug 签名；该参数优先于正式签名配置，仅用于测试，不用于公开发布：

```powershell
.\gradlew.bat -PuseDebugReleaseSigning :app:assembleRelease
```

### 6.1 本地全功能包（Debug 签名 + 地图）

本地自用或真机验收时，可以构建一个带地图、用 Debug key 签名的 Release 包。Release 变体不会回退读取 `.env`，高德 Key 必须显式传入：

```powershell
$env_map = @{}
Get-Content .env | ForEach-Object {
    if ($_ -match '^\s*([A-Za-z0-9_]+)\s*=\s*(.*)$') {
        $env_map[$matches[1]] = $matches[2].Trim().Trim('"').Trim("'")
    }
}

.\gradlew.bat `
  -PuseDebugReleaseSigning `
  "-PenableMap=true" `
  "-PamapWebKey=$($env_map['AMAP_WEB_KEY'])" `
  "-PamapAndroidSdkKey=$($env_map['AMAP_ANDROID_SDK_KEY'])" `
  :app:assembleRelease
```

产物与常规 Release 一致：`app/build/outputs/apk/release/PaperChat-<version>-release.apk`，只含 `arm64-v8a`，可选择 `scripts/install-apk.ps1` 安装。

这类包与公开 Release 的区别：

- 模型与搜索 Key（`DEEPSEEK_API_KEY` / `BOCHA_API_KEY` / `SILICONFLOW_API_KEY`）仍为空，需要在应用内自行填写；只有高德 Key 被打进包。
- `scripts/verify-release-apk.ps1` 会因检出 `AMAP_ANDROID_SDK_KEY` 与 `AMAP_WEB_KEY` 而失败，这是预期结果。**不要用该脚本的失败结论去“修复”构建**，也不要把这个包当作公开 Release 上传。
- 高德 Web Key 随 APK 分发、可被反编译提取，只适合自用或小范围真机验证。

## 7. 分发

### 7.1 当前渠道：GitHub Releases

公开仓库为 `https://github.com/llzx373/PaperChat`，Gitea 仅保留为私有镜像。包由本机构建或 GitHub Actions 构建后发布到 GitHub Releases：

1. 按第 6 节构建 RC 或正式包。
2. 校验签名、ABI 与 SHA-256：

```powershell
# SDK 路径见 local.properties；按实际 build-tools 版本调整
& "F:\SDK\android\build-tools\36.0.0\apksigner.bat" verify --print-certs <apk>
Get-FileHash <apk> -Algorithm SHA256
```

3. 确认 APK 只包含 `arm64-v8a`，并运行发布校验（无任何 Key、非 Debug 签名）：

```powershell
.\scripts\verify-release-apk.ps1 -ApkPath <apk>
```

4. 在 GitHub 创建 `v<version>` Release，上传 APK 与 SHA-256 文本：

```powershell
gh release create "v<version>" <apk> sha256.txt `
  --title "PaperChat <version>" `
  --notes "Release notes"
```

`0.4.0-31` 使用 Debug 签名，仅用于真机验收。正式发布前必须生成并妥善保管 `release.jks`；签名切换无法覆盖安装，需先导出 `.paperchat` 备份，卸载旧包后重装并恢复。公开 Release 必须使用正式签名，不能上传 Debug / Debug 签名包。

### 7.2 GitHub Actions 自动发布

`.github/workflows/release.yml` 是公开 Release 的主流程：手动触发并填写版本号，构建无 Key 的签名 APK、运行发布校验、生成 SHA-256，并创建 GitHub Release。需要配置以下 secrets：

| Secret | 内容 |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | `release.jks` 的 Base64 编码 |
| `RELEASE_STORE_PASSWORD` | keystore 密码 |
| `RELEASE_KEY_ALIAS` | key alias |
| `RELEASE_KEY_PASSWORD` | key 密码 |

公开 Release 不再需要高德 secrets：工作流直接执行 `:app:assembleRelease`，构建出的 APK 不带任何 Key、地图能力关闭，并在上传前运行 `scripts/verify-release-apk.ps1` 校验。需要地图的自编译版本不走这条公开工作流，按 README 传 `-PenableMap=true -PamapWebKey=... -PamapAndroidSdkKey=...`。

Base64 编码示例：

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Clipboard
```

工作流会构建签名 APK、校验 APK 不含 Key 且不是 Debug 签名、生成 SHA-256，并创建 `v<version>` GitHub Release。

## 8. 发布前回归

- [ ] `:app:testDebugUnitTest` 全部通过
- [ ] `:app:connectedDebugAndroidTest` 全部通过
- [ ] `:app:lintDebug` 无 error
- [ ] `:app:assembleRelease` 成功，arm64 APK ≤ 45MB（`0.4.0-22` 实测约 40.4MB）
- [ ] Release APK 只含 `arm64-v8a`，且 `scripts/verify-release-apk.ps1` 通过（不含任何 Key、不是 Debug 签名）
- [ ] Android 15（API 35）与 Android 16（API 36）上冷启动、发送、附件、搜索、设置页
- [ ] 系统字号 200% 下主要页面无截断
- [ ] 系统「移除动画」下无必须依赖动画的功能
- [ ] TalkBack 完整朗读顺序（`0.4.0-21` 明确不验证，仅保留语义覆盖）
- [ ] 首次安装引导、空 Key 引导、权限拒绝路径
- [ ] 先澄清后回答的三类典型输入（矛盾 / 歧义 / 缺约束）
- [ ] 合并恢复与替换恢复各跑一遍，确认附件可打开、密钥提示正确
- [ ] 签名、SHA-256 与 GitHub Release 上传内容正确
