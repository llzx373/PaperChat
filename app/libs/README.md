# app/libs — 本地二进制依赖

本目录存放随仓库提交的本地二进制依赖（AAR）。它们不来自公共 Maven 仓库，Gradle 通过
`implementation(files(...))` 直接打包，因此来源与完整性必须在这里人工记录，并由
`scripts/verify-local-libs.ps1` 校验。

## 依赖清单

| 文件 | 版本 | 用途 | 引入方式 | SHA-256 |
| --- | --- | --- | --- | --- |
| `merman-android-v0.10.0.aar` | 0.10.0 | Mermaid 渲染 JNI（`io.merman.Merman.renderSvg`，Rust + JNI 原生库） | `implementation(files("libs/merman-android-v0.10.0.aar"))` | `34DD4D3D7F9935CD49501C2FAB9B380A241F3A74FFD55E088B1FDF373344F5E4` |

- **文件名**：`merman-android-v0.10.0.aar`
- **版本**：`0.10.0`，取自文件名。`app/build.gradle.kts` 只按文件引入，没有声明 Maven 坐标。
- **引入方式**：`app/build.gradle.kts` 的 `dependencies` 块中 `implementation(files("libs/merman-android-v0.10.0.aar"))`。
- **体积**：24,685,642 字节（约 23.5 MiB）。
- **内容**：`classes.jar`（`io.merman` 包下的 Kotlin/Java 绑定）、`jni/arm64-v8a/libmerman_android_jni.so`、`jni/x86_64/libmerman_android_jni.so`、`R.txt`、`proguard.txt`、`AndroidManifest.xml`（`package="io.merman"`，`minSdkVersion=23`）。

依赖清单里的 `SHA-256` 由 `Get-FileHash -Algorithm SHA256` 对当前文件实测得出；
`scripts/verify-local-libs.ps1` 逐字比对该列，这一列就是唯一校验来源。

## 校验

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\verify-local-libs.ps1
```

脚本读取本文件的依赖清单，对每个 `.aar` 重新计算 SHA-256：全部一致时退出码 0；文件缺失或
哈希不匹配时打印期望值与实际值并以退出码 1 结束；清单缺失、没有有效条目或条目缺少 64 位
十六进制校验和时以退出码 2 结束。替换或新增本地 AAR 后必须同步更新本文件，否则校验会失败。

## 更新 / 替换流程

1. **取得新 AAR**。记录它的来源（发布页 URL、发布者、获取时间、构建号）；若能同时取得发布者
   公布的官方 SHA-256，一并写进本文件，与实测值并列。
2. **替换文件**。用新文件覆盖 `app/libs/` 下的同名文件，或新增文件，并同步修改
   `app/build.gradle.kts` 中的 `implementation(files("libs/..."))` 路径与文件名；若 AAR 内的
   ABI 目录有变化，同步调整 `ndk.abiFilters`（当前为 `arm64-v8a`、`x86_64`）。
3. **重新计算校验和并更新本文件**：

   ```powershell
   Get-FileHash -Algorithm SHA256 -Path .\app\libs\merman-android-v0.10.0.aar
   ```

   把新值写入上面的依赖清单（大写、不加分隔符），同时更新版本、体积与内容描述。
4. **运行校验脚本**，必须输出「通过」并返回退出码 0：

   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\verify-local-libs.ps1
   ```

5. **跑 Mermaid 相关测试**（需要连接设备或模拟器）：

   ```powershell
   .\gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.paperchat.ui.markdown.MermaidRenderTest
   .\gradlew.bat :app:testDebugUnitTest
   ```

   `MermaidRenderTest` 覆盖 flowchart、sequence、class、state、ER、pie、gantt、mindmap 等图族的
   SVG 渲染与栅格化。原生库缺失或 JNI 不兼容时应用会静默回退为源码块，只看界面很容易漏掉，
   所以必须让这批测试跑过。
6. **同步文档**。视需要更新 `docs/third-party/Merman.md` 与
   `app/src/main/assets/licenses/Merman.txt` 中的版本号、许可证与第三方组件清单。
7. **提交**。把 AAR 与本文件的改动放在同一个提交里，并在提交信息中写明版本变化与来源（若有）。

## 来源与可核验性

- **下载 / 发布 URL：未随仓库记录。** 这个 AAR 以二进制形式直接提交进仓库，仓库里没有记录
  它取自哪个发布页或哪个构建产物，也没有发布者公布的官方 SHA-256 可供比对。本文件记录的
  校验和是**本机对当前文件的实测值**：它能证明「文件与记录一致、未被意外改动或替换」，
  不能证明它由上游发布者产出。
- 若能从发布者处取得来源 URL 与官方 SHA-256，应补充到本节（连同获取时间），并把官方值与
  清单中的实测值并列记录；两者不一致时以官方值为准重新核对文件。
- 仓库内的既有背景资料：`docs/third-party/Merman.md` 与
  `app/src/main/assets/licenses/Merman.txt` 记录了上游项目主页
  `https://github.com/Latias94/merman`。该地址来自既有文档，本次未做核实；它是项目地址而
  不是这个二进制的下载地址，也不能作为完整性依据。
- 上游 Maven 坐标（`io.merman:merman-android:0.10.0`）只出现在上述两份文档里，
  `app/build.gradle.kts` 并未使用它：构建时只认 `app/libs/` 中的这个文件。

## 许可证

- **AAR 根目录没有 LICENSE / NOTICE 文件。** 根条目只有 `R.txt`、`AndroidManifest.xml`、
  `classes.jar`、`proguard.txt`、`META-INF/com/android/build/gradle/aar-metadata.properties`
  与 `jni/`。因此单独分发这个 AAR 文件时，许可证原文不会出现在文件根目录。根目录级的
  LICENSE **未随 AAR 提供，需向提供者确认**。
- 许可证实际嵌在内层 `classes.jar` 中：`META-INF/LICENSE`（MIT OR Apache-2.0 双许可，版权行
  `Copyright (c) 2026 merman contributors`）、`META-INF/THIRD_PARTY_NOTICES.md`，以及
  `META-INF/THIRD_PARTY_LICENSES/` 下的 40 余项第三方许可证（含 `eclipse-elk/LICENSE.md`、
  `katex-fonts/OFL.txt`、`rust-cargo-dependencies.json` 等）。查看方式：先从 AAR 解出
  `classes.jar`，再执行 `jar tf classes.jar | Select-String 'META-INF'`。
- 本文件不推断作者、授权范围或再分发条件；需要根级许可证文件或书面授权说明时，向 AAR 的
  提供者确认。已在仓库中归档的许可证文本见 `app/src/main/assets/licenses/Merman.txt`。
