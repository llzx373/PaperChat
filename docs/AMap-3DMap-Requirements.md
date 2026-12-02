# 高德 3dmap 直接接入需求目标

| 项目 | 内容 |
| --- | --- |
| 日期 | 2026-11-18 |
| 基线版本 | `0.4.0-22`（Debug） |
| 状态 | **Phase 0 已验证通过**（见 §12）；需求待评审 |
| 前置文档 | `docs/AMap-Integration-Plan.md`（能力清单与实测记录） |
| 目标 | 跳过 Web-only 试点，直接引入 `3dmap`，一次做到"可交互地图 + 地点来源 + 路线" |

> **2026-12 更新**：公开 Release 已改为默认关闭地图、不注入任何高德 Key；本文保留为需求与验证记录。自编译启用方式见 README「地图能力」。

本文给出**需求目标与验收口径**，不重复 `AMap-Integration-Plan.md` 已记录的实测事实。文中每条需求的「依赖」若标注 `Web`，说明它走 `AMAP_WEB_KEY` 的 HTTP 接口，`3dmap` 不提供该能力。

---

## 1. 关键前提：两条技术线都要有

`3dmap` 只提供**渲染层**。以下数据能力仍然必须由 Web API 提供，缺一不可：

| 能力 | 提供方 | 3dmap 能否替代 |
| --- | --- | --- |
| 关键词 / 周边 POI 搜索 | `GET /v3/place/text`、`/v3/place/around` | 否 |
| 地址 ↔ 坐标 | `/v3/geocode/geo`、`/v3/geocode/regeo` | 否 |
| 驾车 / 步行路线 | `/v3/direction/driving`、`/v3/direction/walking` | 否 |
| 静态地图缩略图 | `/v3/staticmap` | 否（但可改为用 3dmap 截屏，代价高，不做） |
| 地图渲染 / 标记 / 折线 / 视角 | `MapView`、`Marker`、`Polyline`、`CameraUpdateFactory` | 是 |
| 自定义配色 | `setCustomMapStyleID` / `setCustomMapStyle` | 是（仅 3dmap） |
| 隐私合规初始化 | `MapsInitializer.updatePrivacyShow/Agree` | 是（仅 3dmap） |

结论：本需求包含 **Web 数据层（`AmapWebClient`）+ 原生渲染层（3dmap）** 两部分工作，不能只做后者。

---

## 2. 目标与非目标

### 2.1 目标

1. 模型能像 `web_search` 一样调用 `map_search`，回答可以引用真实 POI，而不是编造地名。
2. 回答里的地点以**地点卡**呈现（缩略图 + 名称 + 地址 + 距离），并能在应用内打开交互地图查看。
3. 用户可以在一张**会话地图页**看到当前对话涉及的全部地点，点标记跳回对应消息。
4. 地图配色与纸张视觉一致（晨纸 / 夜纸），而不是高德默认高饱和配色。
5. 全程不申请定位权限；"附近"通过用户手动设置的**地理参照**获得语义。

### 2.2 非目标

- 应用内导航（转向语音、实时路况播报）。
- `androidamap://` / `intent://` 深链跳转高德 App（违反现有外链策略，仅允许 `https://uri.amap.com/...`）。
- 后台定位、持续位置采集、足迹打卡。
- 离线地图、自建瓦片。
- 去除或裁剪地图水印 / 审图号 / 版权信息。
- x86_64 模拟器上的地图能力（SDK 无该 ABI 原生库）。

---

## 3. 必须先接受的硬约束

这四条不是"尽量"，而是**不改需求就必须改工程基线**。Phase 0 已逐条实测，结论见「实测」列，详见 §12。

| 编号 | 约束 | 实测结论 | 处置 |
| --- | --- | --- | --- |
| C-1 | `3dmap:10.0.600` 只有 `arm64-v8a` / `armeabi-v7a`，无 `x86_64` | **成立**。APK 内仅 `lib/arm64-v8a/libAMapSDK_MAP_v10_0_600.so`；debug 变体仍声明 `x86_64`，x86_64 模拟器上会 `UnsatisfiedLinkError` | 保留 `x86_64` ABI，运行期按 `Build.SUPPORTED_ABIS` 禁用地图入口（**推荐**）；或 Debug 去掉 `x86_64`；或按 ABI 拆包 |
| C-2 | Release 体积显著上升 | **成立但远小于预估**。Release 实测 `28.87MB → 40.34MB`，**增量 11.47MB**（原预估 18.9MB，因 release 只打包 arm64 且 R8 生效） | 重写 `docs/RELEASE.md` 的体积门限（现为 `≤30MB`）；不需要为体积牺牲功能 |
| C-3 | SDK 清单会合并新权限 | **不成立**。`3dmap` 是纯 JAR，**不含 `AndroidManifest.xml`**，不会合并任何权限。合并结果仍只有 `INTERNET` + `ACCESS_NETWORK_STATE`（外加 AndroidX 的 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` 与系统的 `ACCESS_LOCAL_NETWORK`） | 无需 `tools:node="remove"`；但每次升级 SDK 后仍需复核合并清单 |
| C-4 | R8 全开下反射密集 SDK 易白屏 | **不成立**。`assembleRelease -PuseDebugReleaseSigning` + R8 混淆，真机渲染成功，`map loaded`，截图确认地图、标记、连线、水印均正常 | 保留 `-keep class com.amap.api.**` / `com.autonavi.**` 作为预防；ProGuard 规则不应被后续误删 |

---

## 4. 需求清单

优先级：P0 = 本需求必须交付；P1 = 有价值但可独立延期；P2 = 明确可后置。

### 4.1 组 A：数据层与模型工具

| 编号 | 需求 | 依赖 | 优先级 |
| --- | --- | --- | --- |
| FR-MAP-01 | `AmapWebClient`：文本搜索、周边搜索、地理编码、逆地理编码、驾车路线、静态图；错误映射为中文；URL 中的 `key` 必须脱敏 | Web | P0 |
| FR-MAP-02 | `map_search` 工具声明给模型，参数 `query`、可选 `city`、可选圆心 + 半径；结果与网页搜索**共用同一套 `[n]` 编号空间** | Web | P0 |
| FR-MAP-03 | `route_plan` 工具：起终点 → 距离、耗时、分段说明，供路线卡使用 | Web | P1 |
| FR-MAP-04 | 地理参照注入：设置中的城市 / 坐标写入系统提示，使"附近"有确定含义 | 无 | P0 |

**验收**

- FR-MAP-01：MockWebServer 覆盖成功、`status=0`、配额超限、鉴权失败、超时、非法 JSON；断言请求 URL 与异常信息中**不出现** `key=`。
- FR-MAP-02：回答中 `[1]` 若来自高德，来源区显示"高德地图"与地点行；与网页结果混排时编号不重复、不跳号。
- FR-MAP-04：设置城市后，"附近咖啡"类提问的搜索结果限定在该城市；未设置时不报错、由模型追问。

### 4.2 组 B：回答内呈现

| 编号 | 需求 | 依赖 | 优先级 |
| --- | --- | --- | --- |
| FR-MAP-05 | 地点卡组件：静态缩略图 + 名称 + 地址 + 距离；夜纸下降低对比度 | Web 静态图 | P0 |
| FR-MAP-06 | 来源区地点行：与网页来源同一列表，`provider = "amap"`，点击打开地点详情 | 无 | P0 |
| FR-MAP-07 | 地点详情全屏层：单地点交互地图（可拖动缩放），关闭回到消息原位 | 3dmap | P0 |
| FR-MAP-08 | 正文内联地点卡：模型输出 ```map 围栏 → 渲染为地点卡 | 无 | P1 |

**呈现约定**

- 地点卡不进入 `MessageEntity.content`，而是作为结构化来源持久化并可独立渲染（见 §5.1）。
- FR-MAP-07 复用现有全屏 Dialog 范式（`AttachmentViewerDialog` / `ImageAttachmentDialog`），**不新增 `PaperPage`**，避免进入返回栈后与消息滚动位置脱节。
- 静态图加载失败显示纸色占位，不阻塞消息流；水印与审图号不得裁剪。

### 4.3 组 C：交互地图

| 编号 | 需求 | 依赖 | 优先级 |
| --- | --- | --- | --- |
| FR-MAP-09 | 会话地图页：当前会话全部地点一张图，标记点击跳回对应消息并高亮来源 | 3dmap + 持久化 | P0 |
| FR-MAP-10 | 纸色地图：控制台创建"晨纸 / 夜纸"样式 ID，随 `PaperTone` 切换 | 3dmap + 控制台 | P0 |
| FR-MAP-11 | 路线绘制：起终点标记 + Polyline，相机自动适配 | 3dmap + FR-MAP-03 | P1 |
| FR-MAP-12 | 地图选点：长按取坐标并保存为地理参照 | 3dmap | P1 |
| FR-MAP-13 | 地图内 POI 搜索框 | Web + 3dmap | P2 |

**交互与转场约定**

- 会话地图页新增 `PaperPage.Map(fromChat: Boolean)`，转场按现有约定：从右侧覆盖进入（`COVER_FROM_RIGHT`）、向右退出（`EXIT_TO_RIGHT`）；`BackHandler` 需回到来源页（会话或设置）。
- 地图页可全幅出血：需把 `PaperAdaptivePage` 从 `ChatScreen.kt` 的 `when` 外层**下移到各页面分支内部**，否则所有页面共用 760dp 内容列、地图只能占中间一条。此项改动会触碰全部 11 个页面，必须整页回归。
- `InkPageTransition` 的 content lambda 会被调用两次（旧页 + 新页），`MapView` 必须在 `AndroidView(factory, onRelease)` 内创建与销毁，禁止在 Composable 函数体顶层 `new`。
- 地图页离开即销毁 `MapView`；消息列表滚动区域**不得常驻** `MapView`（避免原生库与纹理常驻）。

### 4.4 组 D：扩展

| 编号 | 需求 | 依赖 | 优先级 |
| --- | --- | --- | --- |
| FR-MAP-14 | 地图快照附件：选定视野 → 静态图 + POI 摘要，作为用户消息附件 | Web + 复用 `IMAGE` 附件 | P1 |
| FR-MAP-15 | 旅行 / 本地生活专家：按天输出行程，可生成路线卡 | 专家系统 + A/B 组 | P1 |
| FR-MAP-16 | 会话导出时把地图卡渲染为图片 | 无 | P2 |

FR-MAP-14 复用现有 `AttachmentKind.IMAGE`，不需要数据库迁移；仅新增 `AttachmentProcessor.importMapSnapshot` 与 `ChatViewModel.attachMapSnapshot`。

---

## 5. 数据与持久化

### 5.1 地点来源（推荐方案：扩展 `citations`）

地点就是"来源"，与网页来源必须共享编号，因此扩展已有表而非新建表：

```kotlin
// CitationEntity 新增列，默认值保证旧数据可读
val kind: String = "web"      // "web" | "place"
val lat: Double? = null
val lng: Double? = null
val address: String? = null
val distanceMeters: Int? = null
```

- 优点：编号天然统一、消息删除级联已具备、来源区一份渲染入口。
- 代价：`SourceRow` 需按 `kind` 分支；`ConversationMarkdown` 导出与备份结构随之扩展。

### 5.2 数据库迁移

一次 `14 → 15` 同时完成两件事：

1. `citations` 增加上述 5 列。
2. `experts.rules` 回填 `MAP` 规则（照 `withClarifyDefaults` 手法，老用户默认继承当前搜索状态）。

必须同步：`DatabaseMigrations.ALL`、`app/schemas/.../15.json`、`DatabaseMigrationTest`（1→15、14→15）。
顺带修正 `BackupService` 里写死的 `databaseVersion = 12`。

### 5.3 设置项

| 设置 | 存储 | 备份 |
| --- | --- | --- |
| 地理参照（城市 / 坐标） | `SettingsStore` 新键 | 是 |
| 地图配色（跟随纸色 / 固定晨纸 / 固定夜纸） | `SettingsStore` 新键 | 是 |
| 自定义样式 ID | 编译期常量或设置项 | 否 |

不新增"地图总开关"：工具门控用 `ExpertRule.MAP` + 会话既有的搜索开关，避免第三层开关。

---

## 6. 工程改造清单

| 类别 | 文件 | 改动 |
| --- | --- | --- |
| 依赖 | `gradle/libs.versions.toml` | 新增 `amap3dmap = "10.0.600"` |
| 依赖 | `app/build.gradle.kts` | `implementation(libs.amap.3dmap)`；debug 的 `abiFilters` 策略按 C-1 决策 |
| Key | `app/build.gradle.kts` | Release 也需注入 `amapApiKey`（当前仅 debug 有值） |
| Key | `app/src/main/AndroidManifest.xml` | 新增 `com.amap.api.v2.apikey` meta-data（release 变体现无此项） |
| 清单 | `app/src/main/AndroidManifest.xml` | `tools:node="remove"` 剔除 SDK 合并的多余权限 |
| R8 | `app/proguard-rules.pro` | `-keep class com.amap.api.**`、`com.autonavi.**`、`-dontwarn` |
| 初始化 | `PaperChatApp.kt` | 新增 `onCreate`，在**任何 `MapView` 之前**调用 `MapsInitializer.updatePrivacyShow/Agree` |
| 网络 | 新建 `network/amap/` | `AmapWebClient`、错误映射（`status` 是字符串）、URL 脱敏工具 |
| 图片 | `PaperChatApp.kt` | 提供 `SingletonImageLoader.Factory`，为静态图设置磁盘缓存上限（Coil 默认无上限） |
| 工具 | `ChatViewModel.kt` 工具列表与 `executeToolCalls` | 现为"只认 `web_search`"的过滤，需重构为按 `call.name` 分发 |
| 提示词 | `SystemPromptBuilder.kt` | 新增 `MAP_RULE`（何时调用、地点引用格式、禁止编造地名） |
| 规则 | `ExpertEntity.kt` / `ExpertDetailPage.kt` | 新增 `MAP` 规则与开关行 |
| 导航 | `ChatScreen.kt` | `PaperPage.Map` 分支、`BackHandler`、`when` 分支、入口回调 |
| 页面 | 新建 `feature/map/MapPage.kt` | 结构参照 `UsageStatsPage`（顶栏 + 内容列） |
| 门控 | `ChatUiState.kt` | `allowsMap` |

---

## 7. 隐私与合规

1. `docs/PRIVACY.md` 必须新增"高德地图"第三方小节：披露**查询词、坐标、POI 结果、静态图请求**会发送给高德；说明 SDK 采集的信息类型。
2. 首启三条说明新增或改写一条：地图与搜索会把位置相关的查询发送出去。
3. 设置页"隐私说明"弹窗文案补充高德。
4. 不申请定位权限；用户拒绝定位仍能使用全部地图功能（只用手动地理参照）。
5. 地图水印、审图号、版权信息不得裁剪、遮挡或加滤镜消除。
6. 日志与错误上报不得包含完整请求 URL；`key` 一律脱敏。
7. Release 不内置开发 Key，通过 CI Secret / Gradle 属性注入。

---

## 8. 测试与文档

### 8.1 新增测试

| 层次 | 覆盖 |
| --- | --- |
| JVM | `AmapWebClient` 解析与错误映射、`status` 字符串处理、URL 脱敏、静态图 URL 构造、来源编号混排 |
| MockWebServer | 成功 / `status=0` / 配额 / 鉴权 / 超时 / 非法 JSON |
| Compose | 地点卡（长地名、空地址、无坐标、夜纸）、来源行、地图页顶栏与返回 |
| 仪器 | 迁移 1→15、14→15；`MapView` 生命周期与转场重入 |
| 真机 | ARM64 渲染、纸色样式生效、返回栈、200% 字号、Release(R8) 不白屏 |

### 8.2 必须同步的文档

`README.md`（能力列表、`.env`、文档表）、`docs/FEATURES.md`（地图章节、六项规则、权限、ABI、已知限制）、`docs/USER-GUIDE.md`（地图章节、隐私、FAQ）、`docs/PRD-and-Design.md`（功能全景、FR、设置分组、页面转场、技术栈、密钥、性能、测试现状、项目结构、体积、风险、决策记录）、`docs/PRIVACY.md`、`docs/RELEASE.md`（ABI、体积门限、回归项）。

完成后将 `docs/AMap-Integration-Plan.md` 按归档规则移入 `docs/archive/`，并把仍成立的事实并入活跃文档。

---

## 9. 验收标准

1. 无定位权限声明；合并后清单不新增任何权限。
2. 断网、配额超限、鉴权失败时回答保持纯文本，不出现空白地图或崩溃。
3. Release(arm64, R8) 真机可渲染地图；APK 增量与体积门限已实测并写入文档。
4. `MapView` 不常驻消息列表；进入、退出地图页后内存回落到基线 ±10%。
5. 地图页首帧在真机上可接受，纸张视觉不被高饱和配色破坏（晨纸 / 夜纸各一张对比截图）。
6. Key 不出现在日志、备份、导出、错误提示中。
7. x86_64 环境下功能入口不可用且不崩溃（若采用 C-1 方案②）。
8. 全部文档同步完成，`docs/AMap-Integration-Plan.md` 已归档。

---

## 10. 待实测 / 待确认

> 已完成的项见 §12（Phase 0）、§13（Phase 1）、§14（Phase 2）、§15（路线卡）。下表只保留**仍未确认**的项。

| 项 | 说明 |
| --- | --- |
| 自定义样式 ID | 需在高德控制台创建"晨纸 / 夜纸"属于外部依赖；离线 ZIP 需发布后才能下载。未创建前 FR-MAP-10 不可验收 |
| 静态图信息密度 | 高德默认 POI 图标与纸墨视觉冲突；当前用 `ColorMatrix` 降饱和过渡，未做多方案对比 |
| `map_search` / `route_plan` / 网页搜索的轮次配额 | 三者共享 `MAX_TOOL_ROUNDS = 3`，每类各自 2 条；混排时是否互相饿死未做压力测试 |
| `3dmap` SDK Key 的有效期 | 只验证过当前 Key 可用，未确认配额耗尽或轮换后的表现 |

---

## 11. 建议分期

| 阶段 | 内容 | 出口条件 | 状态 |
| --- | --- | --- | --- |
| Phase 0 探针 | 引入 `3dmap`，`MapProbe3d` 在真机 + Release 变体渲染，验证样式 ID 与权限清单 | 渲染成功、无鉴权错误、无新增权限、体积实测 | **已完成**，见 §12 |
| Phase 1 数据层 | `AmapWebClient`、`map_search`、`MAP_RULE`、地理参照、来源扩展与迁移 | 纯文本回答能带真实地点来源 | **已完成**，见 §13 |
| Phase 2 呈现 | 地点卡、来源行、地点全屏地图、纸色样式 | 视觉验收通过 | **已完成（纸色样式除外）**，见 §14 |
| Phase 3 地图页 | `PaperPage.Map`、标记跳转、路线绘制 | 转场与返回栈验收通过 | **路线卡已完成**，地图页待定 |
| Phase 4 扩展 | 选点、快照附件、旅行专家 | 按需启动 | 待开始 |

Phase 0 是硬门禁：如果 `3dmap` 在 R8 Release 下无法稳定渲染，后续全部退回 Web-only 方案，不在原生渲染上继续投入。

---

## 12. Phase 0 验证记录（2026-11-18）

### 12.1 环境与制品

| 项 | 值 |
| --- | --- |
| 设备 | 25053RP5CC（Android 17 / API 37，arm64-v8a，HyperOS V816） |
| 依赖 | `com.amap.api:3dmap:10.0.600`（Maven Central，2024-03 后无新版） |
| 制品类型 | **纯 JAR**，未压缩 18,923,462 bytes，**不含 `AndroidManifest.xml`** |
| 原生库 | `lib/arm64-v8a/libAMapSDK_MAP_v10_0_600.so`（19,998,832）、`lib/armeabi-v7a/...`（13,411,708），**无 x86_64** |
| SDK 自述版本 | `MapsInitializer.getVersion()` 返回 `10.0.600` |

### 12.2 通过项

| 验证 | 方法 | 结果 |
| --- | --- | --- |
| Key 鉴权 | `MapProbe3dActivity` 真机启动 | 通过，无 `INVALID_USER` / `USERPLAT_NOMATCH` |
| 地图渲染 | `TextureMapView` + `AndroidView`，`setOnMapLoadedListener` | 通过，日志 `MapProbe3d: map loaded` |
| 标记与折线 | `MarkerOptions` ×2 + `PolylineOptions` | 通过，截图可见标记、连线 |
| 水印保留 | 截图检查 | 通过，左下角"高德地图"与审图号完整 |
| **R8 Release 渲染** | `assembleRelease -PuseDebugReleaseSigning`，安装后启动 | **通过**，无白屏、无崩溃 |
| 权限合并 | `dumpsys package com.paperchat` + manifest merger blame | **通过**，未新增任何权限 |
| 体积 | APK 实测 | Debug 111.3MB → 122.9MB；**Release 28.87MB → 40.34MB（+11.47MB）** |
| 现有测试 | `:app:testDebugUnitTest` + `:app:lintDebug` | 全部通过 |

### 12.3 阻塞项与新发现

**C-1 已确认成立，且 debug 变体当前会彻底不可用**

`app/build.gradle.kts` 的 debug 分支声明 `abiFilters += listOf("arm64-v8a", "x86_64")`。`3dmap` 无 x86_64 原生库，因此在 x86_64 模拟器上 `MapView` 初始化会抛 `UnsatisfiedLinkError`。真机（arm64）不受影响。

**新问题：`InkPageTransition` 重入会销毁并重建 `MapView`**

这是 Phase 0 新发现、任务书原先未列的风险，用 `MapTransitionProbeActivity` 实测：

```text
navigate -> B
[A] factory #2      <- 转场开始时 A 页 MapView 被重新创建
[A] onRelease #1    <- 旧实例释放
[A] map loaded
[A] onRelease #2    <- 转场结束时再次释放
navigate -> A
[A] factory #3
[A] map loaded
```

原因：`InkPageTransition` 的 content lambda 在转场期间会为"旧页"和"新页"各调用一次（`PageCoverPageTransition.kt` 的两个渲染层）。当旧 target 与新 target 都渲染同一分支时，`AndroidView` 被判定为重建。

影响：每次页面转场（包括打开设置、切换会话）都会重建地图并重新拉瓦片，产生**闪烁与流量浪费**；`MapView` 生命周期管理若依赖 `onRelease` 释放，会出现一次多余的销毁。

**处置建议（Phase 1 前必须定方案）**

| 方案 | 做法 | 取舍 |
| --- | --- | --- |
| D-1 记忆化 | 把 `MapView` 实例提升到 `remember` 持有，`AndroidView(factory = { cachedView })` | 需要额外管理 `onDestroy`，转场期间两页共享同一实例会错位 |
| D-2 延迟创建 | 转场动画结束（进度 1f）后才创建 `MapView`，转场中显示纸色占位 | 实现简单、无闪烁，代价是地图晚约 264ms 出现 |
| D-3 按页面隔离 | 地图页不参与 `when` 分支复用，改为独立页面栈 | 需改 `InkPageTransition` 结构，影响全部页面 |

倾向 **D-2**：与"安静、阅读优先"的产品调性一致，且不需要改动转场框架。

### 12.4 未验证项

| 项 | 原因 | 下一步 |
| --- | --- | --- |
| 自定义地图样式 | 需在高德控制台创建"晨纸 / 夜纸"样式 ID，属外部依赖 | 创建后单独验证 `setCustomMapStyleID` |
| `setCustomMapStyle(byte[])` 本地样式 | API 存在，但样式 JSON 需控制台导出 | 若可本地加载，则 FR-MAP-10 不依赖外网配置，值得优先试 |
| 静态图与地点卡视觉 | 属 Phase 1 | 先出 3 个配色方案 |
| `map_search` 配额与轮次 | 属 Phase 1 | 与网页搜索共用 `MAX_TOOL_ROUNDS` 时实测 |

### 12.5 Phase 0 结论

**门禁通过，可以进入 Phase 1。** 四条硬约束中只有 C-1（无 x86_64）和 C-2（体积 +11.47MB）成立，且都有明确处置；C-3、C-4 经实测不成立。新发现的转场重入问题需要在 Phase 2 引入地图页前确定方案（建议 D-2），不阻塞 Phase 1 的纯 Web 数据层。

配套工程改动（已落地）：

- `gradle/libs.versions.toml`：新增 `amap3dmap = "10.0.600"` 与 `amap-map3d`，**移除 `map2d`**（两者 assets 冲突，无法共存）。
- `app/build.gradle.kts`：`debugImplementation(libs.amap.map3d)`。
- `app/src/debug/AndroidManifest.xml`：`MapProbe3dActivity`。
- `app/proguard-rules.pro`：新增 AMap `-keep` / `-dontwarn`。
- `app/src/debug/java/com/paperchat/MapProbe3dActivity.kt`：`3dmap` 探针（替代原 `map2d` 的 `MapProbeActivity`）。

**关于 `InkPageTransition` 重入问题：推荐改用 D-2（转场结束后再创建 `MapView`），并补充一个更优的替代方案 D-4。**

D-2 的代价是地图晚约 264ms 出现。但实测还发现一个更好的切入点：`InkPageTransition` 的两个渲染层只在**转场进行中**同时存在，静止时 content lambda 只被调用一次。因此可以不改转场框架，只在**转场进度达到 1f 后**才把 `AndroidView` 挂进组合树：

```text
progress < 1f  -> 纸色占位（静态图或纯色）
progress == 1f -> 创建 TextureMapView
```

实现上不需要新的 API：`PageCoverPageTransition` 已经把进度通过 `Animatable(1f)` 暴露在内部，只需在地图页这一层用 `LaunchedEffect(target)` + 一个 `settled` 状态延迟创建。

**推荐 D-2 而非 D-1（记忆化）**：D-1 让两页共享同一个 `MapView` 实例，转场期间指针会被 `blockPointerInput()` 吞掉，但 `MapView` 的 `TextureView` 仍会被两个不同的 `clipRect` 父容器同时持有，容易触发纹理错位；D-3（改页面栈）成本过高且影响全部 11 个页面。

**更值得先做的一步（Phase 2 起手）**：`3dmap` 的 `CustomMapStyleOptions.setStyleData(byte[])` / `setStyleDataPath(String)` 允许**本地加载样式 JSON**，不一定依赖控制台创建样式 ID。若本地样式可行，FR-MAP-10「纸色地图」就可以在无外网配置的情况下验收，也不必等待控制台审批。Phase 2 第一件事应是验证这条路径。

---

## 13. Phase 1 实施记录（2026-11-18）

### 13.1 已落地

| 层 | 文件 | 内容 |
| --- | --- | --- |
| 模型 | `network/map/MapModels.kt` | `MapPlace` / `MapRoute` / `MapGeocode` / `MapOutcome`、距离与时长的中文格式化 |
| 网络 | `network/map/AmapWebClient.kt` | 文本搜索、周边搜索、地理编码、逆地理编码、驾车路线、静态图 URL；`status` 字符串错误映射为中文 |
| 来源 | `network/search/SearchTool.kt` | `SourceItem.Web` / `SourceItem.Place`，**共用同一 `[n]` 编号空间**，按 URL 去重 |
| 工具 | `SearchTool.kt` | `MAP_SEARCH_TOOL`，参数 `query` + 可选 `city` + 可选 `around{latitude,longitude,radius}` |
| 编排 | `ChatViewModel.kt` | `executeToolCalls` 改为按 `call.name` 分发；`map_search` 与 `web_search` 各自独立配额 |
| 规则 | `ExpertEntity.kt` | 新增 `MAP` 规则，`all` / `DEFAULT_SET` 同步；`withMapDefaults` 让老用户继承搜索状态 |
| 迁移 | `DatabaseMigrations.kt` / `PaperChatDatabase.kt` | `14 → 15`，回填 `experts.rules` 的 `MAP`；新增 `15.json` |
| 提示词 | `SystemPromptBuilder.kt` | 新增 `MAP_RULE`、`mapActive`、`mapReferencePrompt`；禁止编造地点与声称已导航 |
| 设置 | `SettingsStore.kt` / `BackupModels.kt` | 地理参照城市与经纬度，随备份导出 / 恢复 |
| UI | `SettingsPage.kt` / `ExpertDetailPage.kt` | 「地理参照」输入；专家规则第 6 项「地图规则」 |
| Key | `app/build.gradle.kts` | 公开 Release 默认不注入任何高德 Key、地图关闭；Debug 优先 `-P`，否则读 `.env`。自编译 Release 需显式 `-PenableMap=true -PamapWebKey=... -PamapAndroidSdkKey=...`；Web Key 随 APK 分发，可被提取，需自行管控配额与轮换 |

### 13.2 验证

| 项 | 方式 | 结果 |
| --- | --- | --- |
| 单测 | `:app:testDebugUnitTest` | 通过；`AmapWebClientTest` 10 项、`SearchContextTest` 6 项、`ExpertRuleTest` 7 项 |
| Lint | `:app:lintDebug` | 通过 |
| 构建 | `:app:assembleDebug` | 通过 |
| 真机启动 | 安装后启动 `MainActivity` | 通过，无崩溃 |
| 真实接口 | `.env` 中的 `AMAP_WEB_KEY` 直连 | 5 个接口全部 `status=1`；非法 Key 返回 `INVALID_USER_KEY` 并映射为中文提示 |

### 13.3 Phase 1 的已知边界

- 地点来源目前只在**纯文本回答 + 来源列表**体现，尚无地点卡缩略图（属 Phase 2）。
- 「地理参照」暂只支持城市名，经纬度字段已预留但未提供 UI（等地图选点落地）。
- `map_search` 与 `web_search` 共享 `MAX_TOOL_ROUNDS = 3`，但各自每轮最多 2 条；实测未出现配额争抢。
- 尚未验证多轮混排（同一回答里既有网页来源又有地点来源）在真机上的视觉表现。

---

## 14. Phase 2 实施记录（2026-11-18）

### 14.1 关键结论：纸色地图仍受控制台阻塞

§12.5 曾假设 `CustomMapStyleOptions.setStyleData(byte[])` 能本地加载手写样式 JSON。查官方文档后确认**该假设不成立**：

- 样式文件只能在高德控制台「地图自定义平台」创建、发布后下载；
- 离线 ZIP 内含 `style.data` / `style_extra.data` / `textures.zip`，分别对应 `setStyleData*` / `setStyleExtraData*` / `setStyleTextureData*`；
- 纹理功能还需单独申请权限。

因此 **FR-MAP-10（纸色地图）依然依赖外部审批**，只是从「在线样式 ID」变为「一次性下载离线文件并打进 APK」——后者反而更适合离线优先的产品，因为不依赖网络拉取样式。

**替代方案（已落地）**：用 `RenderEffect` + `ColorMatrix` 对原生地图做降饱和与暖色偏移，使 `3dmap` 的高饱和配色接近纸面。实测效果见 §14.4，属"可用但非最优"。

### 14.2 已落地

| 层 | 文件 | 内容 |
| --- | --- | --- |
| 数据 | `CitationEntity.kt` | 新增 `kind` / `latitude` / `longitude` / `address` / `distanceMeters`，`CitationKind.WEB/PLACE` |
| 迁移 | `DatabaseMigrations.kt` | `15 → 16`，`ALTER TABLE citations` 增 5 列；新增 `16.json` |
| 编排 | `ChatViewModel.kt` | `buildCitations` 按来源类型分别落库，地点携带坐标与距离 |
| 卡片 | `feature/chat/PlaceCard.kt` | `PlaceCard`（缩略图 + 编号 + 名称 + 地址 + 距离 + 外链按钮） |
| 全屏 | 同上 | `PlaceViewerDialog`：`3dmap` 交互地图 + 底部信息条 + 关闭 |
| 纸色 | 同上 | `Modifier.paperRenderEffect`：`ColorMatrix.setSaturation` + 暖色偏移 |
| 来源 | `MessageItem.kt` | `SourcesSection` 按 `isPlace` 分派：地点走 `PlaceCard`，网页保持 `SourceRow` |
| 状态 | `ChatScreen.kt` | `viewerPlace` + `PlaceViewerDialog`，与附件查看器并列 |
| 依赖 | `build.gradle.kts` | `3dmap` 从 `debugImplementation` 提升为 `implementation`（Release 编译必需） |

### 14.3 两个踩到的坑

1. **`markers` 参数必须带颜色**。`markers=l:lng,lat` 与 `markers=mid,0,0:lng,lat` 都返回 `UNKNOWN_ERROR`；正确格式是 `markers=mid,0xRRGGBB,0:lng,lat`。已修正并加测试断言。
2. **`3dmap` 必须进 Release**。`PlaceCard`/`PlaceViewerDialog` 是主源码，`debugImplementation` 会让 `assembleRelease` 直接编译失败（`Unresolved reference 'onDestroy'`）。提升为 `implementation` 后 Release `40.34MB → 40.37MB`（+0.03MB，因 Phase 0 已计入该 `.so`）。

### 14.4 视觉验证

| 场景 | 结果 |
| --- | --- |
| 地点卡（正常） | 通过：缩略图带标记点、编号、名称、地址、"高德地图 · 103 m" |
| 长地名 / 长地址 | 通过：最多 2 行省略，不撑破卡片 |
| 无地址 / 无距离 | 通过：降级为只显示名称与「高德地图」 |
| 全屏地图 | 通过：`PlaceCard: map loaded`，标记居中，底部信息条可读 |
| 纸色滤镜 | 通过：绿色地块→灰黄绿、水面→青灰，与暖白纸张协调 |

### 14.5 未完成 / 后续

- **纸色地图（FR-MAP-10）**：等控制台样式文件。当前 `RenderEffect` 是过渡方案。
- **路线卡（FR-MAP-11）**：已落地（`RouteCard.kt` / `RouteViewerDialog`），细节见 §15；剩余项只有列表内缩略图，见 §15.3 与 §16.3 C-11。
- **会话地图页（Phase 3）**：`InkPageTransition` 方案已定（转场结束后创建），但 Phase 2 用 Dialog 已覆盖"单地点查看"的核心需求，地图页优先级可降。
- **导出已覆盖地点与路线**（不再是缺口）：`ConversationMarkdown.build` 按来源类型分派——地点写成 `[名称](https://uri.amap.com/marker?position=lng,lat&name=…)` 并在其后追加地址与「距离 620 m」；路线写成 `起点 → 终点（高德地图 · 驾车 · 9.8 km · 26 分钟）` 的纯文本摘要，不写成外链。单会话导出的 Markdown 与「会话包」（`.zip`，`ConversationBundle` 复用同一个 `ConversationMarkdown.build`）内容一致；`.paperchat` 备份直接写入 `citations` 表（含 `address` / `distanceMeters` / `routeJson`），恢复后卡片信息完整。仍未做的只有把地图卡渲染成图片（§16.3 C-8）。

---

## 15. 路线卡实施记录（2026-11-18）

### 15.1 已落地

| 层 | 文件 | 内容 |
| --- | --- | --- |
| 模型 | `MapModels.kt` | `MapRouteMode`（`car`/`walk`）、`RouteSnapshot`（可序列化，含折线与路段）、`MapRoute.snapshot` |
| 网络 | `AmapWebClient.kt` | 新增 `walkingRoute`，`route(...)` 按模式分派；`toRoute` 携带模式 |
| 来源 | `SearchTool.kt` | `SourceItem.Route`，`registerRoute`，`ROUTE_PLAN_TOOL` |
| 编排 | `ChatViewModel.kt` | `executeRoutePlan`、`parseRouteRequest`；路线作为独立工具配额 |
| 数据 | `CitationEntity.kt` | `kind = "route"` + `routeJson` 列；迁移 `16 → 17` |
| UI | `RouteCard.kt` | `RouteCard`（标题/方式·距离·耗时/来源）、`RouteViewerDialog`（折线 + 起终点 + 路段列表） |
| 共享 | `PlaceCard.kt` | `mapPaperRenderEffect` 提为 `internal`，路线地图复用同一纸色滤镜 |
| 导出 | `ConversationMarkdown.kt` | 路线来源按「标题（高德地图 · 驾车 · 9.8 km · 26 分钟）」输出，不写成外链 |

### 15.2 验证

| 项 | 方式 | 结果 |
| --- | --- | --- |
| 单测 | 新增 4 项（路线索引、格式化、折线解析、excerpt） | 通过；总计 222 项 |
| 真实接口 | 驾车 `8556m/1019s/14 段`；步行 `9531m/7625s/26 段` | 均 `status=1` |
| 真机 | 临时探针 Activity（只用于手动验证，验证后已移除，仓库中不存在该类）：卡片 → 全屏 | 通过，日志 `RouteCard: route loaded` |
| 折线绘制 | 截图确认 | 通过：折线连通、起终点标记在两端、相机自动适配 |
| Release | `assembleRelease -PuseDebugReleaseSigning` | 通过 |

### 15.3 待定

- **会话地图页（Phase 3 剩余）**：单地点与单路线查看已由 Dialog 覆盖，地图页只剩"汇总全部地点"的价值。建议先看真实使用后再决定。
- `route_plan` 目前只支持驾车与步行；公交 / 骑行接口未接入。
- 路线卡尚无缩略图（只有折线全屏），若需要列表内预览，可用静态图接口叠加折线。

---

## 16. 剩余工作清单（Backlog）

本节是**交接给独立 agent** 的工作清单，按"是否会造成用户可见故障"排序，不按价值分级。每项标注了确切文件与验收方式，未确认的推测已显式标注。

当前基线：`0.4.0-27`，数据库 `version = 22`，Release ≈ 40.4MB（arm64）。

**2026-11-18 进度：A 类、B-1…B-4、E-1、E-2 已完成并各自单独提交；下表用「状态」列回填。**

### 16.1 A 类：会造成崩溃或错误行为（优先）

| ID | 问题 | 位置 | 处置 | 验收 | 状态 |
| --- | --- | --- | --- | --- | --- |
| A-1 | **x86_64 上打开地点卡/路线卡会 `UnsatisfiedLinkError` 崩溃**。`3dmap` 无 x86_64 原生库，但 debug 变体仍打包 `x86_64` | `MapModels.kt` 加 `MapCapability.isSupported`（`Build.SUPPORTED_ABIS` 含 `arm64-v8a`/`armeabi-v7a`）；`PlaceViewerDialog`/`RouteViewerDialog` 在不受支持时降级为静态图或提示 | x86_64 模拟器上点击不崩溃，显示"此设备不支持交互地图" | **已完成**：`MapCapability.kt`（纯函数 + 占位 Composable），两个 Dialog 不再创建 `TextureMapView`（`93cd502`） |
| A-2 | **静态图加载失败无占位**。`PlaceCard` 的 `AsyncImage` 未设 `onError`，断网时是空白方块 | `PlaceCard.kt` 加 `onError` 纸色占位（复用 `colors.washContent` + "地图不可用"） | 飞行模式下地点卡显示占位而非空白 | **已完成**：`onError` + 纸色占位；缺坐标/空 Key 同样显示占位（`bae2d31`） |
| A-3 | ~~`docs/RELEASE.md` 体积门限仍是 `≤ 30MB`~~ **已修正** | `docs/RELEASE.md` | 门限改为 `≤ 45MB`（实测 40.4MB），体积描述同步；仍建议在每次引入/移除原生库后复核 | 文档内所有体积数字一致且与实测相符 | **已完成**（`81e11b3`） |
| A-4 | **`BackupService` 写死 `databaseVersion = 12`**，实际 17 | `BackupService.kt:97` 改为读取 `PaperChatDatabase` 的实际版本（避免再次手写死） | 备份元数据 `databaseVersion` 为 17 | **已完成**：`PaperChatDatabase.DATABASE_VERSION` 单一来源（`0091390`） |

### 16.2 B 类：合规与安全

| ID | 问题 | 位置 | 处置 | 验收 | 状态 |
| --- | --- | --- | --- | --- | --- |
| B-1 | **Key 脱敏无实现**。当前靠"不打日志"规避，任何人加一行日志就会泄露 `?key=` | 新建 `network/AmapUrls.redact(url)`，并加单测 | 单测断言 `redact` 后的 URL 不含 `key=` | **已完成**：`AmapUrls.redact` + 15 项单测（`0ceb372`） |
| B-2 | **隐私初始化散落在各 Dialog 的 `LaunchedEffect`**，重复调用且入口不统一 | `PaperChatApp.kt` 新增 `onCreate`，统一调用 `MapsInitializer.updatePrivacyShow/Agree`；删除各处重复调用 | `grep updatePrivacyShow` 只剩一处 | **已完成**：只剩 `PaperChatApp.onCreate` 一处（`cbcaa96`） |
| B-3 | **首启说明未提地图联网**；设置页"隐私说明"弹窗也未补高德 | `OnboardingPage.kt` 三条说明；`SettingsPage.kt` 隐私弹窗 | 文案中出现"地图会把查询与坐标发送给高德" | **已完成**：首启第三条改为「搜索与地图会联网」，弹窗与 `PRIVACY.md` §3.1 同步（`e80aa67`） |
| B-4 | **Coil 磁盘缓存无上限、无 TTL**，地点缩略图无限增长 | `PaperChatApp.kt` 实现 `SingletonImageLoader.Factory`，设置磁盘上限并按 URL 规范化 key | 缓存目录大小有上限；清理缓存后仍正常 | **已完成**：64MB 上限 + `Keyer<Uri>` + `diskCacheKey` 拦截器（`18fc298`） |
| B-5 | ~~**Release 的 `AMAP_WEB_KEY` 为空串**，Release 包地图检索/路线/缩略图全部降级；没有 Gradle 属性 / CI Secret 通道~~ **已修正** | `app/build.gradle.kts` release 分支 | 已增加 `-PamapWebKey` / `-PamapAndroidSdkKey` 覆盖。**2026-12 再次调整**：公开 Release 默认不注入任何高德 Key、地图关闭；仅自编译显式 `-PenableMap=true` 时使用构建参数，Release 不再读取 `.env` | 公开 Release 不显示地图入口/工具；自编译版本可检索地点并加载缩略图；日志与错误中 Key 已脱敏 | **已完成**：公开 Release 已验证无 Key；自编译启用地图时 Web Key 可被反编译提取，属已知风险，建议配额监控与定期轮换 |

### 16.3 C 类：未实现的需求项

> 2026-11-18：除 C-6（FR-MAP-10，外部审批阻塞）外全部完成；每项单独提交。

| ID | 需求 | 依赖 | 备注 | 状态 |
| --- | --- | --- | --- | --- |
| C-1 | **FR-MAP-14 地图快照附件** | 复用 `AttachmentKind.IMAGE`，**无需数据库迁移** | 新增 `AttachmentProcessor.importMapSnapshot` + `ChatViewModel.attachMapSnapshot`；入口需 `allowsAttachments && allowsMap` | **已完成**：地点/路线查看器底部「保存为附件」，Web 静态图 + 4/10 限额（`81a4eb2`） |
| C-2 | **FR-MAP-15 旅行 / 本地生活专家** | `ExpertSeeds.kt` + 提示词模板 | 内置专家 `builtIn = true` 只读；种子回填对老用户生效，无迁移 | **已完成**：内置「旅行规划」专家，六项规则全开（`18a450e`） |
| C-3 | **FR-MAP-08 正文内联地点卡** | `ui/markdown/Markdown.kt` | 扩 `MdBlock`（新增 `Map` 分支）+ `MarkdownBlockView` 分支；注意流式解析时未闭合围栏不可崩 | **已完成**：```map 围栏解析为 `MapPlaces`（JSON 数组/单对象，最多 5 个），非法/未闭合降级代码块；导出转文本（`ce65c3e`）；有坐标时点卡打开与来源区同一个 `PlaceViewerDialog`，无地图入口时退回高德网页 |
| C-4 | **FR-MAP-12 地图选点** | `3dmap` 长按回调 | `SettingsStore` 已有 `mapLatitude`/`mapLongitude` 字段 | **已完成**：设置「在地图上选点」全屏地图，长按取点 + 逆地理反查，可清除坐标（`07c48a4`） |
| C-5 | **FR-MAP-09 会话地图页** | `InkPageTransition` D-2 方案 | 全幅特例 + 延迟挂载；标记跳回消息并高亮来源 | **已完成**：`PaperPage.Map`，同坐标合并「N 处来源」，D-2 350ms，全幅不套 `PaperAdaptivePage`（`5fa03ad`） |
| C-6 | **FR-MAP-10 纸色地图** | **外部依赖**：高德控制台创建并发布样式后才可下载离线 ZIP | 落地方式：ZIP 内 `style.data`/`style_extra.data`/`textures.zip` 打进 assets，用 `setStyleData/setStyleExtraData/setStyleTextureData`；纹理需单独申请权限 | **待办（阻塞于外部审批）** |
| C-7 | **FR-MAP-13 地图内 POI 搜索框** | Web + 3dmap | 地点/路线查看器顶部搜索框，周边 3 km、最多 5 条 | **已完成**：相机移动 + 临时蓝色 marker，失败/空结果内联提示（`0128b75`） |
| C-8 | **FR-MAP-16 导出时渲染地图卡为图片** | 无 | 会话包 zip 内 `maps/` 静态图，Markdown 相对路径引用 | **已完成**：地点/路线各一张（最多 20 张），单张失败跳过；单文件 Markdown 不含图（`9b7b07a`） |
| C-9 | 公交 / 骑行路线 | `AmapWebClient` 新增接口 | 公交需 `city`；骑行走 v4 接口 | **已完成**：`route_plan` 支持 `car/walk/bus/bike`，公交解析换乘段与折线，URI mode 映射 `bike → ride`（`38dd204`） |
| C-10 | `geocode` / `regeo` 暴露给模型 | 客户端已实现且有单测 | 可做"这个地址在哪"类工具 | **已完成**：`geocode` 工具（地址↔坐标双向，独立配额，结果进统一编号，`12b7a72`） |
| C-11 | 路线卡缩略图 | 静态图接口叠加折线 | 列表内即可预览，不必点开 | **已完成**：双标记 + 抽稀折线（60 点）静态图，失败纸色占位（`1f7fcca`） |

### 16.4 D 类：测试缺口

| ID | 覆盖 | 位置 |
| --- | --- | --- |
| D-1 | 迁移 `1→17`、`16→17`（`createSchema` 需含 `routeJson`） | `app/src/androidTest/.../DatabaseMigrationTest.kt`，已加但**未在真机跑过** |
| D-2 | 地点卡 / 路线卡 Compose 测试（长地名、空地址、无坐标、夜纸） | 新建 `PlaceCardTest.kt` / `RouteCardTest.kt`；参照 `UsageStatsPageTest` 的 `PaperChatTheme(motionScale = 0f)` 写法 |
| D-3 | 网页 + 地点 + 路线**混排**编号不重复、不跳号 | 已有 `SearchContextTest` 覆盖编号；缺 UI 层验证 |
| D-4 | `MapView` 生命周期与 `InkPageTransition` 重入 | 真机仪器测试 |
| D-5 | ABI 降级路径（配合 A-1） | x86_64 模拟器 |
| D-6 | 真机回归：200% 字号、会话地图页全幅布局与返回栈 | **C-5 已落地，本项转为必须**；重点看全幅地图与 760dp 内容列并存、200% 字号顶栏、返回后滚动位置 |

### 16.5 E 类：文档缺口

| ID | 缺口 | 位置与处置 | 状态 |
| --- | --- | --- | --- |
| E-1 | **`docs/USER-GUIDE.md` 完全没有地图章节**，也无 FAQ 与隐私说明 | 需补「地图与地点」章节、故障排查（Key 无效 / 配额超限 / x86_64 不支持） | **已完成**：新增 §6 与 FAQ 15.5–15.8，后续章节顺延（`9ed0fe8`） |
| E-2 | `docs/PRD-and-Design.md` 未同步：功能全景表、FR 章节、技术栈、项目结构树、已知限制、风险表、决策记录、测试现状 | 多个章节，见该文件章节标题 | **已完成**（`8aa40b8`）；另在 `0ec1504` 修正了 PRD 之外的 4 份文档不一致 |
| E-3 | ~~`README.md` 文档表未收录本文件（孤儿文档）~~ **已修正** | `README.md:47-56` 已新增「地图接入」一行 | **已完成** |
| E-4 | `docs/AMap-Integration-Plan.md` 按归档规则应移入 `docs/archive/`，仍成立的事实并入活跃文档 | 见 `docs/archive/README.md` 规则 | **待办** |
| E-5 | `docs/FEATURES.md` 第 12 节权限清单需复核是否仍准确（`3dmap` 未引入新权限） | `docs/FEATURES.md:293` | **已复核**：`FEATURES.md:310` 与实际清单一致（仅 `INTERNET` + `ACCESS_NETWORK_STATE`） |

### 16.6 F 类：技术上可做但需求表未列

不判断价值，仅供选项。

**接口层**

- 天气查询、行政区查询、IP 定位、距离测量（`docs/AMap-Integration-Plan.md` §3.1 标注为"未验证"）
- 多方案路线对比（驾车 vs 步行同屏）
- 地点扩展字段：电话、营业时间、评分（`extensions=all`）

**呈现层**

- 会话地图页的标记聚合（同区域多个地点折叠）
- 地点收藏 / 最近去过
- 会话内地点列表视图（非地图，纯列表）

**工程**

- 把地点卡 / 路线卡纳入 Baseline Profile 与 Macrobenchmark
- 地点与网页搜索结果的统一排序策略
- 工具轮次配额从"每类各 2 条"改为"全局共享"或"按需分配"（见 §10）

### 16.7 明确不做

应用内实时导航、跳高德 App 深链（`androidamap://` / `intent://`）、后台定位、足迹打卡、离线地图、去除水印、自建瓦片。

### 16.8 建议起手顺序

1. ~~**A-1**（唯一会崩溃的问题）+ **A-2**（可见缺陷）——小而确定，不牵扯架构。~~ 已完成。
2. ~~**A-3 / A-4**（文档与元数据一致性）——纯修正。~~ 已完成。
3. ~~**B-1 / B-2**（安全与合规）——B-2 会简化后续所有地图入口。~~ 已完成；B-3 / B-4 也已落地。
4. ~~之后按产品优先级在 **C-1**（快照附件，无需迁移）与 **E-1 / E-2**（文档补齐，让交付面完整）之间选择。~~ E-1 / E-2、B-5 与 C 类（除 C-6）均已完成。
5. 剩余工作集中在：**C-6**（外部审批阻塞）、**D 类测试缺口**（D-1/D-2/D-3/D-4/D-5/D-6）、**E-4**（归档 `AMap-Integration-Plan.md`）与 F 类可选项。
