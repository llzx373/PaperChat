# 高德地图能力清单与接入计划

| 项目 | 内容 |
| --- | --- |
| 日期 | 2026-11-17 |
| 基线版本 | `0.4.0-22`（Debug） |
| 状态 | Key 与 SDK 能力已验证；业务功能尚未实施 |
| 验证设备 | 25053RP5CC（Android 17，arm64-v8a，HyperOS V816） |
| 已知探针 | `app/src/debug/java/com/paperchat/MapProbe3dActivity.kt`、`app/src/debug/AndroidManifest.xml` |

> **2026-12 更新**：公开 Release 已改为默认关闭地图、不注入任何高德 Key；本文保留为能力验证与接入记录。自编译启用方式见 README「地图能力」。

本文只记录**已经验证的事实**与**基于这些事实可实施的功能**。未验证的能力会显式标注，不把推测写成结论。

---

## 1. 结论摘要

1. `.env` 中的两把 Key 都有效：
   - `AMAP_WEB_KEY`：文本搜索、周边搜索、地理编码、逆地理编码、驾车路径规划、静态地图全部返回 `status=1 / OK`。
   - `AMAP_ANDROID_SDK_KEY`：`3dmap:10.0.600` 在真机上成功渲染地图，日志 `MapProbe3d: map loaded`，无 `INVALID_USER` 或平台不匹配错误，说明包名 `com.paperchat` 与 debug 签名 SHA1 绑定正确。R8 Release 变体同样渲染通过。
2. **纸感地图是主要约束**：
   - `map2d:6.0.0` 没有自定义地图样式 API，只能使用高德默认高饱和配色；`3dmap:10.0.600` 才有 `setCustomMapStyleID` / `setCustomMapStyle`。
   - 静态地图 API 的 `style` 参数被忽略（带与不带参数返回的 PNG SHA256 完全一致）。
   - 只有 `3dmap:10.0.600` 提供 `setCustomMapStyleID` / `setCustomMapStyle`，可以做出“晨纸 / 夜纸”配色。
3. **推荐顺序**：先做纯 Web 能力（地点卡、`map_search`、路线卡），零原生库、零权限、Release 体积不变；验证有价值后再引入 `3dmap` 做交互地图与纸色样式。
4. **给新开发环境的最大风险**：`debug.keystore` 因机器而异，新环境生成的 debug SHA1 与当前不同，Android SDK Key 会鉴权失败。必须在新环境注册新的“调试版安全码”，或复制当前 `debug.keystore`。

---

## 2. Key、包名与签名

### 2.1 当前配置

| 项目 | 值 |
| --- | --- |
| applicationId / 包名 | `com.paperchat` |
| minSdk / targetSdk / compileSdk | 35 / 36 / 37 |
| Debug SHA1（当前开发机） | `70:A7:24:6A:4C:A0:F2:0A:AF:33:36:0A:22:B3:F4:29:8C:BD:5F:BC` |
| Debug SHA256（当前开发机） | `0A:AE:B1:12:DD:E1:EA:56:C7:50:47:6A:AF:7D:4D:F4:73:28:25:FC:46:87:57:85:93:1E:E9:87:E1:99:13:AB` |
| Debug keystore | 当前机器自动生成，创建于 2026-09-03，标准口令 `android` |
| Release 签名 | 当前 RC 通过 `-PuseDebugReleaseSigning` 使用 debug 签名；正式签名尚未启用 |

### 2.2 Key 类型与绑定

| 环境变量 | Key 类型 | 绑定方式 | 验证结果 |
| --- | --- | --- | --- |
| `AMAP_WEB_KEY` | Web 服务 | 不绑定包名 / SHA1；可选数字签名 `sig` | 6 个 HTTP 接口全部通过 |
| `AMAP_ANDROID_SDK_KEY` | Android 平台 SDK | 包名 + 发布 / 调试版安全码（SHA1） | `3dmap` 真机与 R8 Release 渲染通过 |

注意：

- 两种 Key **不能混用**。用 Android Key 调 Web 接口会返回 `USERKEY_PLAT_NOMATCH`。
- Key 只写入 `.env`，`.env` 已被 `.gitignore` 忽略；禁止提交到仓库、写进文档或日志。
- 当前 `app/build.gradle.kts` 已为 Debug 注入 manifest 占位 `amapApiKey`；Release 占位为空，正式发布时需要单独接入 Release Key。
- 当前 Release RC 使用 debug 签名，所以同一个 Android Key 可以验证 RC；切换到正式签名后必须重新登记 SHA1 并申请或更新 Key。

### 2.3 新环境必须做的事

在 ARM 模拟器或新机器上开发前：

1. 生成或定位该环境的 `~/.android/debug.keystore`。
2. 读取它的 SHA1：

```powershell
& "$env:JAVA_HOME\bin\keytool.exe" -list -v `
  -keystore "$env:USERPROFILE\.android\debug.keystore" `
  -alias androiddebugkey -storepass android |
  Select-String "SHA1"
```

3. 在高德控制台的 Android Key 中把该 SHA1 填入“调试版安全码”；如果新老环境需要同时使用，可在同一应用下新增一把 Android Key 专用于新环境；或把当前开发机的 `debug.keystore` 拷贝到新环境，保证 SHA1 一致。
4. 没有登记 SHA1 时，地图会空白 / 网格并输出鉴权错误；Web 服务不受影响。

---

## 3. 已验证能力

### 3.1 Web 服务 API

以下接口均使用 `AMAP_WEB_KEY` 实测，返回 `status=1`、`info=OK`：

| 接口 | 端点 | 用途 | 实测结果 |
| --- | --- | --- | --- |
| 文本搜索 | `GET /v3/place/text` | 按关键词 + 城市搜 POI | 杭州“咖啡馆”返回 463 条，含名称、地址、坐标、电话、类型 |
| 周边搜索 | `GET /v3/place/around` | 按坐标 + 半径搜 POI | 半径 1km 返回 600 条，首条距离 103m |
| 地理编码 | `GET /v3/geocode/geo` | 地址 → 坐标 | “杭州市西湖区孤山路21号”解析到 `120.144675,30.250959`，级别“门址” |
| 逆地理编码 | `GET /v3/geocode/regeo` | 坐标 → 地址 | 返回“浙江省杭州市拱墅区米市巷街道…”及行政区字段 |
| 驾车路径规划 | `GET /v3/direction/driving` | 起终点驾车路线 | 8,561m / 1,019s，含逐段 instruction 与 polyline |
| 静态地图 | `GET /v3/staticmap` | 服务端渲染 PNG | 600×400、`scale=2` 出图 244KB；默认样式信息密度高 |

未验证、但属于同一类 Web Key 的接口：步行 / 公交路径规划、距离测量、行政区查询、天气查询、IP 定位。接入前需单独实测。

已知限制与注意：

- 静态地图的 `style` 参数无效：传入不存在的 style ID 与不传参数，PNG 的 SHA256 完全一致（`F7E0CAAA…7540`，19,038 bytes）。**静态图不能使用控制台个性化样式**。
- 静态地图默认包含“高德地图”水印与审图号，不得裁剪或去除。
- Key 出现在 URL 查询串中，网络日志、错误上报与调试输出不得记录完整 URL；统一做脱敏。
- 配额、QPS、商用授权以高德控制台为准，分发 APK 前需要确认；本文不写死具体额度。

### 3.2 Android SDK

| SDK | 版本 | 体积 | 原生库 | 自定义样式 | 隐私合规接口 | 实测 |
| --- | --- | --- | --- | --- | --- | --- |
| `map2d` | 6.0.0（2019-11） | 650KB JAR | 无，纯 Java | **不支持** | **无** | 已验证后移除 |
| `3dmap` | 10.0.600（2024-03） | 18.9MB JAR | `arm64-v8a`、`armeabi-v7a` | 支持 `setCustomMapStyleID` / `setCustomMapStyle` | 有 `updatePrivacyShow` / `updatePrivacyAgree` | **真机 + R8 Release 渲染通过** |

`map2d` 已验证的 API 面：

- `MapView` 生命周期、`AMap`、相机移动、Marker、Polyline、点击 / 长按 / 地图加载回调。
- 没有 `setCustomMapStyle*`，只有 `setMyLocationStyle`。
- 没有隐私合规初始化方法，初始化即创建 `MapView`；生产使用存在合规风险。
- **已从依赖中移除**：`map2d` 与 `3dmap` 的 assets（`assets/location_map_gps_locked.png` 等）路径冲突，`mergeDebugJavaResource` 会失败，二者不能共存。

`3dmap` 的已知工程约束：

- Maven Central 最新版就是 10.0.600，2024-03 之后没有更新。
- JAR 内只有 `arm64-v8a` 与 `armeabi-v7a` 原生库，**没有 x86_64**；x86_64 模拟器无法使用。
- **纯 JAR，不含 `AndroidManifest.xml`**，不会合并任何权限。
- Release 实测体积 `28.87MB → 40.34MB`（+11.47MB），远低于按完整 JAR 估算的 18.9MB。
- 必须先调用 `MapsInitializer.updatePrivacyShow/updatePrivacyAgree`，再创建地图。
- `InkPageTransition` 重入会销毁并重建 `MapView`，需先定方案。

Phase 0 的完整验证记录见 `docs/AMap-3DMap-Requirements.md` §12。

---

## 4. 能力清单

### 4.1 A 层：纯 Web 能力（推荐先做）

不引入原生库、不申请定位权限、Release 体积不变。

| 编号 | 功能 | 说明 | 依赖 | 建议 |
| --- | --- | --- | --- | --- |
| A1 | 地点卡 | 回答中的地点显示为静态地图缩略图 + 名称 / 地址 / 距离；点击进入全屏 | 文本 / 周边搜索、静态地图 | Phase 1 |
| A2 | `map_search` 工具 | 像 `web_search` 一样声明给模型，返回 POI 结构化结果，回答可带地图来源 | 文本 / 周边搜索 | Phase 1 |
| A3 | 路线卡 | 起终点 → 驾车 / 步行路线，展示耗时、距离、静态路线图 | 路径规划、静态地图 | Phase 1 |
| A4 | 地理编码 / 逆地理编码 | 地名 ↔ 坐标；地址标准化；“在地图中查看”网页链接 | geo / regeo | Phase 1 |
| A5 | 地图快照附件 | 选定视野 → 静态图 + 视野内 POI 列表，作为 user 消息附件 | 静态地图、周边搜索、附件管道 | Phase 2 |
| A6 | 地理事实注入 | 手动设置城市 / 坐标，像时间时区一样注入系统提示，让“附近”有参照 | SettingsStore、系统提示 | Phase 1 可选 |
| A7 | 旅行 / 本地生活专家 | 新增专家或提示词模板，按天输出行程 + 路线卡 | 专家系统、A2 / A3 | Phase 3 |

实现要点：

- 以 `MapProvider` 接口隔离：`searchPlaces`、`searchAround`、`geocode`、`reverseGeocode`、`route`、`staticMapUrl`。
- `AmapWebClient` 用现有 OkHttp + kotlinx.serialization；错误映射为可读中文；不要把 Key 写进日志。
- 静态图可直接走 Coil，配合现有图片加载与缓存；纸感靠客户端 ColorMatrix 去饱和 / 暖色偏移 + 纸纹叠加，**无法去除 POI 图标噪音**。
- 地点卡与来源可以复用 `citations` 的交互语言：回答中的 `[n]` 展开来源，来源项显示“高德地图”与地点卡。若需要持久化经纬度，建议新增 `map_places` 表或给 citations 增加结构化字段，单独设计迁移。
- 外部跳转只允许 `https://uri.amap.com/...` 这类网页链接；现有策略禁止 `intent://` / `androidamap://`，不要引入应用内跳转。
- 工具是否可用需要门控：可先复用搜索开关，或新增专家规则 `MAP`（需要数据库补齐与备份兼容）。

### 4.2 B 层：交互地图 SDK

| 编号 | 功能 | 说明 | 依赖 | 约束 |
| --- | --- | --- | --- | --- |
| B1 | 会话地图页 | 当前会话所有地点一张图，点标记跳回对应消息 | `3dmap` + 地点持久化 | ARM only；需要新 `PaperPage` 分支 |
| B2 | 内嵌交互小地图 | 长按拖动、双指缩放；懒加载、离开销毁 | `3dmap` | 列表滚动中不要常驻 |
| B3 | 纸色地图 | 控制台创建“晨纸 / 夜纸”样式 ID，`setCustomMapStyleID` 应用 | `3dmap` + 控制台样式 | 只有 3D SDK 支持 |
| B4 | 路线绘制 | Polyline + 起终点 Marker，相机自动适配 | `3dmap` | 已确认可用 |

不建议在这层使用 `map2d` 做正式功能：风格无法定制，且 SDK 自 2019 年未更新、缺少隐私合规接口。它可以继续作为 Key / 环境探针。

### 4.3 C 层：依赖定位权限

| 编号 | 功能 | 结论 |
| --- | --- | --- |
| C1 | 附近问答 | 需要一次性定位权限；与 PRD“权限最小化（仅 INTERNET / ACCESS_NETWORK_STATE）”冲突。优先用 A6 手动城市 / 地图选点替代 |
| C2 | 足迹 / 打卡 | 不做：信息密度高、隐私敏感，与“安静、阅读优先”冲突 |
| C3 | 离线地图 | 暂不做：体积与更新成本高，当前 Release 体积已受限 |

### 4.4 明确不做

- 应用内导航（转向语音、实时导航）。
- 高德 App 深链跳转（违反现有外链策略）。
- 后台定位、持续位置采集。
- 地图截图去除水印 / 审图号。
- 自建瓦片或 OSM 作为产品后端（仅可作开发期替代，公共实例不允许承载应用流量）。

---

## 5. 视觉方案对比

| 方案 | 纸感 | 交互 | 体积 | ABI | 权限 | 结论 |
| --- | --- | --- | --- | --- | --- | --- |
| 静态地图 + ColorMatrix | 中：可调色、可叠纸纹，但压不掉 POI 图标 | 无（点击进全屏静态图） | 0 | 全 | 无 | Phase 1 推荐 |
| `map2d` 默认样式 | 低：高饱和、信息密集 | 有 | +0.65MB | 全 | 无 | 已移除，与 3dmap assets 冲突 |
| `3dmap` + 自定义样式 | 高：可做晨纸 / 夜纸 | 有 | **+11.47MB（实测）** | 仅 ARM | 无（地图本身） | **推荐，Phase 0 已通过** |

控制台自定义样式需要单独设计并真机校验；静态地图无法使用该样式。若 Phase 1 的地点卡纸感不足，再评估 `3dmap`。

---

## 6. 推荐实施路线

### Phase 0（已完成）

- 验证两把 Key。
- `3dmap` Debug 探针：`MapProbe3dActivity`（`TextureMapView` + `AndroidView`，覆盖真实的 Compose 集成路径）。
- 工程改动：`debugImplementation(libs.amap.map3d)`、`manifestPlaceholders["amapApiKey"]`、Debug manifest、AMap ProGuard 规则。
- `map2d` 因 assets 冲突已移除；`map2d` 探针 `MapProbeActivity` 同步删除。
- R8 Release 真机渲染、权限合并、体积增量均已验证，见 `docs/AMap-3DMap-Requirements.md` §12。

### Phase 1：纯 Web 地点卡与搜索工具

目标：验证“地图是否让回答更好读”，不引入 SDK、不增加权限、不改变 Release 体积。

1. `MapProvider` 接口与 `AmapWebClient`（OkHttp、超时、错误映射、Key 脱敏）。
2. `AMAP_WEB_KEY` 通过构建脚本注入 `BuildConfig`：Debug 优先 `-PamapWebKey`，否则读 `.env`；公开 Release 不读取 `.env`、默认不注入任何高德 Key，只有显式 `-PenableMap=true` 时才使用传入的 Key。Key 随 APK 分发、可被提取。
3. 请求模型与解析测试：MockWebServer 覆盖成功、空结果、配额超限、鉴权失败、超时。
4. `map_search` 工具声明、编排与来源渲染；地点数据持久化方案二选一（新增表或扩展 citations）。
5. 地点卡 Compose 组件：静态图 + 名称 / 地址 / 距离 + 全屏查看；ColorMatrix 纸色处理。
6. 门控：先复用搜索开关；`MAP` 专家规则留到有明确需求时再加迁移。
7. 文档同步：`README.md`、`docs/FEATURES.md`、`docs/USER-GUIDE.md`、`docs/PRD-and-Design.md`、`docs/PRIVACY.md`。

验收：无定位权限；Release 体积不变；Key 不出现在日志、备份、导出中；断网 / 配额超限时静默降级为纯文本回答。

### Phase 2：`3dmap` 交互地图页

仅在 Phase 1 验证有价值后启动。

1. 将 `3dmap:10.0.600` 从 `debugImplementation` 提升为 `implementation`（依赖已就位），初始化前调用隐私合规接口。
2. 控制台创建“晨纸 / 夜纸”样式，真机校验道路、水系、地名、夜间对比度。
3. 新增 `PaperPage.Map` 与 `InkPageTransition` 分支；标记点击跳转消息并复用来源高亮。
4. ABI 策略：保留 `arm64-v8a`；x86_64 模拟器下不初始化地图或直接移除该 ABI，需要单独评审。
5. 体积与性能验收：Release 增量、首帧、滚动、内存；必要时 R8 / 资源裁剪。

### Phase 3：可选扩展

- A5 地图快照附件。
- A7 旅行 / 本地生活专家。
- 会话导出时把地图卡渲染为图片。

---

## 7. 工程接入约定

### 7.1 Key 注入

```kotlin
// app/build.gradle.kts（示意，按实际实现调整）
defaultConfig {
    manifestPlaceholders["amapApiKey"] = ""
}
buildTypes {
    debug {
        manifestPlaceholders["amapApiKey"] = envMap["AMAP_ANDROID_SDK_KEY"].orEmpty()
        buildConfigField("String", "AMAP_WEB_KEY", "\"${envSecret("AMAP_WEB_KEY")}\"")
    }
    release {
        buildConfigField("String", "AMAP_WEB_KEY", "\"\"")
    }
}
```

- `.env` 只用于 Debug 本地联调。
- Release Key 通过 CI Secret / 本地 Gradle 属性注入；不要把 Key 写进仓库。
- Web Key 出现在 URL 中，日志统一脱敏；`sig` 数字签名需要服务端密钥，纯客户端只能做混淆，不能当作真正的秘密保护。

### 7.2 隐私与合规

- Web-only 阶段仍需在 `PRIVACY.md` 与首启说明中披露：搜索 / 路线 / 静态图会把查询与坐标发送给高德。
- 引入 `3dmap` 后必须列出第三方 SDK、采集的信息类型，并在用户同意后再调用 `updatePrivacyShow/Agree`。
- 不申请定位权限；需要位置时用手动城市 / 坐标或地图选点。
- 地图水印、审图号、版权信息不得移除。

### 7.3 错误与降级

- 鉴权失败、配额超限、网络错误、空结果都要有可读提示；地图不可用时回答保持纯文本。
- 静态图加载失败显示纸色占位，不阻塞消息流。
- 缓存静态图按 URL + 尺寸 + 样式做 key，设置 TTL；不要无限增长。

### 7.4 测试

- JVM：`AmapWebClient` 解析、错误映射、Key 脱敏、静态图 URL 构造。
- MockWebServer：成功、`status=0`、配额、超时、非法 JSON。
- Compose：地点卡布局、长地名 / 空地址 / 无坐标、夜纸配色、点击全屏。
- 真机：ARM64 地图渲染、生命周期、返回栈、字号 200%。

---

## 8. 交接给新 Agent

### 8.1 环境要求

- 支持 ARM 的模拟器或真机：`arm64-v8a`、Android 15（API 35）及以上。
- 如果要做 `3dmap`：必须是 ARM64；x86_64 模拟器不可用。
- JDK 21、Android SDK；构建命令：

```powershell
$env:JAVA_HOME='F:\SDK\jdk-21'
.\gradlew.bat :app:assembleDebug
```

### 8.2 准备 Key

1. 在仓库根目录创建 `.env`（不要提交）：

```text
AMAP_ANDROID_SDK_KEY=...
AMAP_WEB_KEY=...
```

2. 读取新环境 debug SHA1，并在高德控制台登记为“调试版安全码”；需要与老环境并存时新增一把 Android Key；或复制 `debug.keystore`。
3. 确认 `com.paperchat` 与 SHA1 对应。

### 8.3 验证探针

```powershell
adb install -r app\build\outputs\apk\debug\PaperChat-0.4.0-22-debug.apk
adb shell am start -n com.paperchat/.MapProbe3dActivity
adb logcat -s MapProbe3d:*
```

期望：地图渲染，日志出现 `MapProbe3d: map loaded`，无 `INVALID_USER` / `USERKEY_PLAT_NOMATCH`。

注意：

- HyperOS / MIUI 可能拦截 adb 安装；需要开启“USB 安装”，保持屏幕唤醒并在设备上确认。仓库内提供 `scripts/install-apk.ps1` 自动确认。
- `MapProbe3dActivity` 当前为 Debug-only 且 `exported=true`，仅用于验证；进入正式开发后应改成 `exported=false` 或移除。

### 8.4 建议起手

从 Phase 1 的 `MapProvider` 接口和 MockWebServer 测试开始；先不引入 `3dmap`。地点卡视觉验证通过后再决定是否进入 Phase 2。

---

## 9. 风险与待确认

| 风险 | 影响 | 应对 |
| --- | --- | --- |
| 新环境 debug SHA1 不同 | Android Key 鉴权失败 | 登记新调试版安全码或复制 `debug.keystore` |
| 正式签名切换 | 现有 Android Key 失效 | 切换前登记 Release SHA1，更新 Key |
| Web Key 泄露 / 滥用 | 配额被刷、费用风险 | Key 脱敏、配额监控、必要时轮换；签名只能混淆 |
| 3D SDK 体积 +11.47MB | Release 体积 `28.87MB → 40.34MB` | 已实测；需重写 `docs/RELEASE.md` 的 `≤30MB` 门限 |
| 3D SDK 无 x86_64 | x86_64 模拟器不可用 | 保留 ABI，运行期按 `Build.SUPPORTED_ABIS` 禁用地图入口 |
| `InkPageTransition` 重入重建 `MapView` | 转场闪烁与重复拉瓦片 | Phase 2 前定方案（建议转场结束后再创建） |
| `map2d` 无隐私接口 | 合规风险 | 不用于生产；生产用 `3dmap` 或纯 Web |
| 静态图无法自定义样式 | 纸感不足 | ColorMatrix 调色 + 纸纹；必要时转 3D 样式 |
| POI 图标噪音 | 与纸墨视觉冲突 | 卡片尺寸做小、降低对比度、减少标注；接受为“参考资料图” |
| 配额 / 商用授权未确认 | 分发后限流或合规问题 | 控制台确认额度与授权，必要时申请商用 |
| 模型地名抽取不稳定 | 地点卡误触发 | 以工具结果为主，不依赖纯文本实体抽取；提供关闭开关 |
| 地图数据时效 / 境外覆盖 | 结果质量 | 明确国内场景；境外问题回退普通搜索 |

---

## 10. 附录：验证记录

### 10.1 Web 接口

请求示例（Key 从 `.env` 读取，不写死）：

```powershell
$envMap = @{}
Get-Content .env | ForEach-Object {
  if ($_ -match '^([^#=]+)=(.*)$') { $envMap[$matches[1].Trim()] = $matches[2].Trim() }
}
$key = $envMap['AMAP_WEB_KEY']
Invoke-RestMethod "https://restapi.amap.com/v3/place/text?keywords=咖啡馆&city=杭州&offset=3&page=1&key=$key"
```

实测结果：

| 接口 | 结果 |
| --- | --- |
| `/v3/place/text` | `status=1`，`count=463` |
| `/v3/place/around` | `status=1`，`count=600`，首条 103m |
| `/v3/geocode/geo` | `status=1`，坐标 `120.144675,30.250959`，级别“门址” |
| `/v3/geocode/regeo` | `status=1`，返回完整地址与行政区 |
| `/v3/direction/driving` | `status=1`，8,561m / 1,019s |
| `/v3/staticmap` | HTTP 200，PNG 244,108 bytes（600×400，scale=2） |

### 10.2 静态图 style 参数

同一视野、同一尺寸：

- 带 `style=not_a_real_style_id`：SHA256 `F7E0CAAA782C3A27457E9598778ED4D1D24EB3F3C4268C61772511B4FB0E7540`
- 不带 `style`：SHA256 完全相同

结论：静态地图忽略该参数，不能使用控制台个性化样式。

### 10.3 Android SDK

- 依赖：`com.amap.api:3dmap:10.0.600`（Debug；`map2d` 已移除）。
- 清单：`com.amap.api.v2.apikey` = `${amapApiKey}`（Debug manifest）。
- 设备：25053RP5CC，Android 17，arm64-v8a。
- 结果：地图渲染成功；`adb logcat -s MapProbe3d:*` 输出 `map loaded`；无鉴权错误。
- `3dmap:10.0.600` 已在真机与 R8 Release 变体上验证渲染、权限合并与体积增量。

---

## 11. 与现有 PRD 的关系

- 本文件是**能力梳理与实施计划**，不改变 `docs/PRD-and-Design.md` 的当前基线。
- 正式实施 Phase 1 时，需要同步更新 PRD 的功能全景、搜索 / 工具章节、隐私章节与测试现状。
- 若进入 Phase 2，需要补充 `PaperPage.Map`、转场方向、自定义样式与 ABI 策略的评审记录。
