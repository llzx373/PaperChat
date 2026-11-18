# 高德 3dmap 直接接入需求目标

| 项目 | 内容 |
| --- | --- |
| 日期 | 2026-11-18 |
| 基线版本 | `0.4.0-22`（Debug） |
| 状态 | 需求草案，待评审；`3dmap:10.0.600` 尚未真机验证 |
| 前置文档 | `docs/AMap-Integration-Plan.md`（能力清单与实测记录） |
| 目标 | 跳过 Web-only 试点，直接引入 `3dmap`，一次做到"可交互地图 + 地点来源 + 路线" |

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

这四条不是"尽量"，而是**不改需求就必须改工程基线**。

| 编号 | 约束 | 事实依据 | 可选处置 |
| --- | --- | --- | --- |
| C-1 | `3dmap:10.0.600` 只有 `arm64-v8a` / `armeabi-v7a`，无 `x86_64` | `AMap-Integration-Plan.md` §3.2 | ① Debug 去掉 `x86_64`（模拟器不能开发）；② 保留 `x86_64`，运行期按 `Build.SUPPORTED_ABIS` 禁用地图入口（**推荐**）；③ 按 ABI 拆包 |
| C-2 | Release 体积显著上升 | `useLegacyPackaging = true`，`.so` 不压缩 | 实测 arm64-only 增量后重写门限；`docs/RELEASE.md` 现为 `arm64 APK ≤ 30MB`，当前 28.8MB |
| C-3 | SDK 清单会合并新权限 | 3dmap 通常带入 WIFI / 存储 / 电话状态，可能含定位 | 用 `tools:node="remove"` 逐项剔除，合并后清单 diff 必须为空 |
| C-4 | R8 全开下反射密集 SDK 易白屏 | `isMinifyEnabled = true`，`proguard-rules.pro` 无 amap 规则 | 显式 `-keep`，且验收必须跑 **release 变体**，不能只看 debug |

> C-2 的补充：18.9MB 是 JAR 体积（含两个 ABI）。Release 只打包 `arm64-v8a`，实际 APK 增量应小于该值，**必须实测后写进文档**，不要把 18.9MB 当成结论。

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

| 项 | 说明 |
| --- | --- |
| `3dmap` 真机渲染 | 目前只做过 JAR 结构检查，Phase 0 必须验证渲染、鉴权、Release 变体 |
| 自定义样式 ID | 需在高德控制台创建"晨纸 / 夜纸"，属于外部依赖；未创建前 FR-MAP-10 不可验收 |
| SDK 合并权限清单 | 加依赖后跑一次 merged manifest，逐项确认 |
| Release 体积增量 | 实测 arm64-only 的数字，用于重写 `docs/RELEASE.md` 门限 |
| 静态图信息密度 | 高德默认 POI 图标与纸墨视觉冲突，需先做出 3 个配色方案再定 |
| `map_search` 与网页搜索的轮次配额 | 是否共享 `MAX_TOOL_ROUNDS = 3` / 每轮 2 条，需实测定 |

---

## 11. 建议分期

| 阶段 | 内容 | 出口条件 |
| --- | --- | --- |
| Phase 0 探针 | 引入 `3dmap`，`MapProbe3D` 在真机 + Release 变体渲染，验证样式 ID 与权限清单 | 渲染成功、无鉴权错误、无新增权限、体积实测 |
| Phase 1 数据层 | `AmapWebClient`、`map_search`、`MAP_RULE`、地理参照、来源扩展与迁移 | 纯文本回答能带真实地点来源 |
| Phase 2 呈现 | 地点卡、来源行、地点全屏地图、纸色样式 | 视觉验收通过 |
| Phase 3 地图页 | `PaperPage.Map`、标记跳转、路线绘制 | 转场与返回栈验收通过 |
| Phase 4 扩展 | 选点、快照附件、旅行专家 | 按需启动 |

Phase 0 是硬门禁：如果 `3dmap` 在 R8 Release 下无法稳定渲染，后续全部退回 Web-only 方案，不在原生渲染上继续投入。
