# R-07 来源阅读页 需求文档

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.0 |
| 日期 | 2026-11-19 |
| 状态 | `[x]` 已交付（开发版） |
| 路线图 | [R-07](../ROADMAP.md) |
| 阶段 | 中期 |
| 依赖 | R-01（选段动作，可选）；无数据迁移 |
| 影响面 | `MessageItem.SourceRow`、`PaperPage`、`SearchService` / `DeepSeekSearchClient`、新增本地 HTML 提取器、缓存 |

## 1. 背景与问题

回答里的 `[n]` 来源点击后直接交给 `LocalUriHandler` 打开系统浏览器。用户离开应用、失去阅读位置，也无法对来源选段提问或摘抄。搜索阶段只对 DeepSeek 前 3 条抓取正文（4,000 字），其余来源只有摘要；Bocha 完全不抓正文。

来源阅读页把「搜索 → 阅读 → 追问」收进同一张纸：点来源先在应用内读纯文本，需要时再打开浏览器。

## 2. 目标与非目标

### 2.1 目标

- 点击网页来源行，在应用内打开纸面阅读页，显示标题、域名、正文纯文本与抓取时间。
- 优先复用 DeepSeek 正文抓取；不可用时回退到设备直连 + 本地 HTML 提取。
- 按 URL 缓存正文，支持离线回看、手动刷新与清理。
- 阅读页文本可选中，复用 R-01 的引用 / 摘抄 / 解释动作（未交付时仅系统复制）。
- 不改变地点卡、路线卡与 `[n]` 上标的现有行为。

### 2.2 非目标

- 不引入 WebView，不执行 JavaScript、不加载图片、CSS、字体或嵌入对象。
- 不做登录、付费墙绕过、Cookie、User-Agent 伪装或反爬对抗。
- 不做阅读进度、书签、批注、全文搜索、字号独立设置。
- 不把来源正文写入 Room、`.paperchat`、使用统计或摘抄本（除非用户主动摘抄）。
- 不自动抓取所有来源；只在用户点击时抓取。
- 不改变地点 / 路线查看器。

## 3. 用户场景

1. 回答引用了 5 个网页，点第 3 条，直接在应用内读正文，选中一段问「这和上面的结论矛盾吗」。
2. 地铁里断网，打开上次读过的来源，看到缓存正文与「离线缓存」标记。
3. 页面提取失败，点「在浏览器打开」继续。
4. 读完返回对话，滚动位置与来源展开状态保持不变。

## 4. 功能需求

### FR-R07-01 入口与页面

- 新增 `PaperPage.Reader(url, title, domain, messageId, citationIdx)`。
- 入口：`SourceRow` 点击（`CitationKind.WEB`）。地点卡、路线卡、正文内联地点卡保持现状。
- 从 `[n]` 上标点击仍只展开来源并高亮，不直接打开阅读页，避免误触。
- 页面结构：
  - `PaperTopBar`：返回、标题（来源标题，单行省略）、右侧「在浏览器打开」与「更多」（刷新、复制链接）。
  - 副标题：域名 + `缓存于 YYYY-MM-DD HH:mm` 或 `刚刚读取`。
  - 正文：`SelectionContainer` + 纵向滚动，段落间距 12dp，行高沿用正文 1.7；不渲染 Markdown、不渲染图片。
  - 页面放在 `PaperAdaptivePage` 内（760dp），不横向出血。
- 进入 / 退出使用 `COVER_FROM_RIGHT` / `EXIT_TO_RIGHT`；返回后恢复对话滚动位置与来源展开状态（由 `ChatScreen` 现有状态保持）。
- 无 URL、非 HTTP / HTTPS、URL 非法时不进入阅读页，只给行内提示并保留浏览器入口。

### FR-R07-02 抓取顺序

1. **缓存**：按规范化 URL 查询本地缓存；未过期（7 天）直接显示，并标记「缓存」。
2. **DeepSeek 抓取**：存在 DeepSeek 搜索或对话凭据时，调用 `POST {base}/v1/tools/fetch`，请求体 `{ "url": "..." }`，读取返回 `content`；超时沿用搜索客户端（连接 / 写 8s、读 20s）。
3. **设备直连**：DeepSeek 不可用、失败或返回空正文时，使用 `NetworkSecurity` 的共享 OkHttp 客户端直接 GET：
   - 直连仅 `https`，仅端口 443；`http` 来源只走 DeepSeek 抓取或浏览器。
   - 连接 / 写 15s、读 30s；最大响应体 2MB；超过即中止。
   - 只接受 `text/html`、`text/plain`、`application/xhtml+xml`；其他类型失败。
   - 最多跟随 3 次重定向，每一跳重新校验协议、主机与端口。
   - 不发送 Cookie、Authorization、Referer；固定 `User-Agent: PaperChat/<version>`。
4. **失败**：显示失败原因（超时、HTTP 状态、正文为空、类型不支持、网络不可用），提供「重试」与「在浏览器打开」。

- 抓取在 `Dispatchers.IO`；页面先显示纸色加载态「正在读取…」，可取消（返回即取消）。
- 同一 URL 同时只允许一个抓取任务；重复点击复用进行中的任务。
- 阅读页的按需抓取不受设置「读取网页正文」开关影响；该开关只控制搜索阶段对前 3 条的预抓取。

### FR-R07-03 本地 HTML 提取

新增纯 JVM 提取器（建议 `data/reader/HtmlReader.kt`），输入 HTML 字符串与 Content-Type charset，输出 `ReaderDocument(title?, text, truncated, charCount)`：

- 字符集：优先 HTTP `charset`，其次 `<meta charset>` / `http-equiv`，缺省 UTF-8；严格解码失败回退 GB18030。
- 移除：`script`、`style`、`noscript`、`svg`、`iframe`、`object`、`embed`、`form`、`template`、HTML 注释。
- 标题：优先 `<title>`，去空白与实体；为空时用传入的来源标题。
- 正文：
  - `<br>`、`</p>`、`</div>`、`</li>`、标题结束标签转为换行；`<li>` 前缀 `· `。
  - 连续空白折叠；最多保留两个连续空行。
  - 解码常见 HTML 实体（`&nbsp;`、`&amp;`、`&lt;`、`&gt;`、`&quot;`、`&#39;`、数字实体）。
- 上限：正文 100,000 字；超出截断并标记 `truncated`，页面底部显示「内容过长，已截断」。
- 不执行任何脚本；不使用正则解析整个 DOM 的嵌套结构，按标签边界扫描并维护忽略深度。
- 提取失败（无正文）→ 抓取失败，不写入缓存。

### FR-R07-04 URL 安全

- 只允许 `http` / `https`；拒绝 `file`、`content`、`intent`、`javascript`、`data`。
- 拒绝带用户名 / 密码的 URL。
- 直连时拒绝本地与私有地址：
  - `localhost`、`*.local`、`127.0.0.0/8`、`0.0.0.0`、`10.0.0.0/8`、`172.16.0.0/12`、`192.168.0.0/16`、`169.254.0.0/16`、`::1`、`fc00::/7`、`fe80::/10`。
  - 解析后的 IP 也要校验，防止 DNS 重绑定；每个重定向重新校验。
- 直连回退只接受 `https` 与端口 443；`http` 来源只能走 DeepSeek 抓取或交给浏览器。
- DeepSeek 抓取路径同样先做协议与主机校验，不把明显非法的 URL 发给供应商。
- 外链按钮继续使用 `isSafeWebUrl`，只允许 HTTP / HTTPS。

### FR-R07-05 缓存

- 位置：`cacheDir/reader/<sha256(normalizedUrl)>.json`。
- 字段：`url`、`title`、`domain`、`text`、`fetchedAt`、`method`（`deepseek` / `direct`）、`truncated`。
- 规范化：去掉 `#fragment`；保留查询参数（可能影响内容）；大小写不改变路径。
- TTL：7 天。命中缓存时显示「缓存」；超过 TTL 仍可离线显示，但标记「缓存已过期」，联网时优先尝试刷新。
- 上限：200 条 / 20MB，按 `fetchedAt` LRU 淘汰；单条正文 100,000 字上限。
- 「清理缓存」删除阅读页缓存；不删除附件、图片缓存与资料架。
- 缓存不进入 `.paperchat`，不跨设备同步。
- 刷新：忽略缓存重新抓取；成功后覆盖；失败保留旧缓存并提示「刷新失败，仍显示上次内容」。

### FR-R07-06 阅读页动作

- 「在浏览器打开」：`LocalUriHandler.openUri`，仅 HTTP / HTTPS。
- 「复制链接」：复制原始 URL，提示「已复制链接」。
- 「刷新」：见 FR-R07-05。
- 文本选择：若 R-01 已交付，复用其动作层（引用 / 摘抄 / 解释 / 翻译 / 接着写）；未交付时仅系统复制。选择范围限制在当前阅读页。
- 引用动作把文本写入当前会话输入框；阅读页不关闭，用户可返回后继续编辑。
- 摘抄来源标记：`sourceTitle` 使用来源标题，`conversationId` / `messageId` 使用打开阅读页时的来源消息；来源消息删除后按 R-02 规则显示失效。
- 不做「问整篇」按钮；用户通过选段进入输入框，避免一次发送超长正文。

## 5. 交互与视觉

- 加载态：纸色占位 + 居中「正在读取…」+ 细进度线；不使用旋转菊花。
- 失败态：纸色卡片，标题「无法读取这个页面」，正文为具体原因，两个文字按钮「重试」「在浏览器打开」。
- 正文使用 `ink`，元信息使用 `inkTertiary`；不使用卡片包裹每一段。
- 顶部「缓存」标记使用淡墨底 + 小字，不抢标题。
- 页面滚动位置在旋转 / 字体缩放后尽量保持；刷新后回到顶部。
- 深色「夜纸」下正文对比度沿用正文标准。

## 6. 状态与并发

- 页面状态：`Loading`、`Content(document, fromCache, stale)`、`Error(reason, canRetry)`。
- 返回、切换页面、进程回收时取消抓取；已写入缓存的内容保留。
- 重试使用新的请求序号，旧响应丢弃。
- 同一 URL 的并发请求合并；缓存写入使用临时文件 + 原子重命名，避免半截 JSON。
- 网络切换（离线 → 在线）不自动重试，只更新「重试」可用性。

## 7. 隐私、安全与权限

- 无新增权限；只使用 `INTERNET` / `ACCESS_NETWORK_STATE`。
- 点击阅读页会把 URL 发送给 DeepSeek（若使用其抓取）以及目标站点；首次打开阅读页时行内提示一次「将联网读取该页面」，可在 `PRIVACY.md` 查看完整说明。
- 不发送 Cookie、登录态、设备标识；不执行脚本；不加载图片与第三方资源。
- 缓存只存本机；不进入备份、不进入统计、不进入模型上下文。
- 抓取内容可能包含提示注入；阅读页只展示文本，不把正文自动发送给模型。
- 不新增 WebView 依赖；不引入第三方 HTML 解析大库（优先自研有界扫描器）。

## 8. 性能与无障碍

- 2MB HTML 的提取在 300ms 内完成；100,000 字正文首屏渲染 < 500ms。
- 阅读页使用单个 `Column` + `verticalScroll` 或 `LazyColumn`（按段落分项），避免一次性测量全部文本导致卡顿；超过 2,000 段按 `LazyColumn` 渲染。
- 缓存读写不阻塞主线程；启动不扫描阅读缓存。
- TalkBack：页面标题、域名、缓存状态、失败原因可朗读；正文可逐段聚焦；按钮有标签。
- 字体 200% 时正文与顶栏不截断；顶栏标题单行省略但可朗读完整标题。

## 9. 测试计划

| 类型 | 覆盖 |
| --- | --- |
| JVM 单测 | HTML 提取（脚本/样式移除、实体、li、空行折叠、标题、charset、100k 截断）、URL 校验（协议、用户信息、私有 IP、端口、重定向）、缓存键规范化、TTL / LRU |
| MockWebServer | DeepSeek fetch 成功 / 超时 / 非 2xx / 空正文；直连 200 / 404 / 重定向 / 超大响应 / 错误 Content-Type / GB18030 |
| Compose 仪器测试 | 加载态、成功态、失败重试、缓存标记、在浏览器打开、复制链接、返回恢复对话 |
| 手动 | 断网缓存、过期缓存、刷新失败保留旧内容、深色、字体 200%、TalkBack、小米网络环境 |
| 隐私 | 抓包确认无 Cookie / Authorization / Referer；确认不加载图片 |

## 10. 验收标准

- [x] 点击网页来源进入阅读页，不再直接跳浏览器；地点 / 路线行为不变。
- [x] DeepSeek 抓取失败时能回退直连并提取正文；两者都失败时给出明确原因与浏览器入口。
- [x] 正文纯文本可读、可选中；不执行脚本、不加载图片。
- [x] 缓存 7 天、200 条 / 20MB 上限、LRU 淘汰、清理缓存生效。
- [x] 断网时可显示缓存并标记；刷新失败保留旧内容。
- [x] 私有地址、非 HTTP(S)、带用户信息的 URL 被拒绝。
- [x] R-01 交付后，选段可引用 / 摘抄；摘抄来源正确。
- [x] 无 Room / 备份变更；无新增权限；`PRIVACY.md` 已披露抓取范围。
- [ ] 单测、MockWebServer、Compose 测试通过；字体 200% 与 TalkBack 手动验收通过。
  - JVM 单测与 MockWebServer 测试已实际运行通过；`ReaderPageTest` 已编译，本机无设备未运行。
  - 字体 200%、TalkBack、深色夜纸、小米网络环境与「断网 / 过期缓存 / 刷新失败」的真机手动验收**尚未执行**。

## 11. 风险与未决问题

| 风险 | 说明 | 处置 |
| --- | --- | --- |
| 回退提取质量 | 自研 HTML 扫描器对复杂页面可能提取到导航 / 页脚 | 先用真实来源样本验证；必要时增加基于标签密度的简单正文筛选，不引入重型库 |
| DeepSeek 抓取成本 | 每次点击都调用供应商接口 | 优先缓存 7 天；只在未命中或刷新时请求 |
| DNS 重绑定 | 私有地址校验与 DNS 解析存在时间差 | 解析后校验 IP；直连使用自定义 DNS 解析器或请求后再次校验对端地址（实现时确认 OkHttp 能力） |
| 字符集误判 | 部分中文站点 charset 声明错误 | UTF-8 严格解码失败回退 GB18030；仍乱码时提供浏览器入口 |
| 内容安全 | 页面可能含恶意文本 / 提示注入 | 只展示、不自动进模型；明确数据边界 |

## 12. 文档同步

- 交付时更新 `FEATURES.md`（来源阅读）、`USER-GUIDE.md`（如何阅读 / 刷新 / 打开浏览器）、`PRD-and-Design.md`（FR-SEARCH 新条目）、`PRIVACY.md`（URL 发送范围与缓存）。
- 更新 `ROADMAP.md` 与本文档状态；无数据库与备份变更。

## 13. 交付记录（开发版）

| 层 | 落点 |
| --- | --- |
| URL 与规范化 | `data/reader/ReaderUrls.kt`：`parse` / `normalize` / `cacheKey`（sha256）/ `rejectionForReader` / `rejectionForDirect` / `isPrivateHost` / `isPrivateAddress` / `resolveRejection` |
| HTML 提取 | `data/reader/HtmlReader.kt`：按标签边界扫描 + 忽略深度，`decode`（HTTP → meta → UTF-8，失败回退 GB18030）/ `extract` / `decodeEntities` / `MAX_TEXT_LENGTH = 100_000` |
| 供应商正文归一 | `data/reader/ReaderText.kt`：`content` 是 HTML 时走 `HtmlReader`，纯文本时只归一换行与空行 |
| 缓存 | `data/reader/ReaderCache.kt` + `ReaderPage`：`cacheDir/reader/<sha256>.json`，临时文件 + 原子重命名，7 天 TTL，200 条 / 20 MB LRU |
| 直连 | `data/reader/DirectPageFetcher.kt`：共享 OkHttp 派生客户端（15s / 15s / 30s、关自动重定向、`ReaderDns` 防 DNS 重绑定）、2 MB、3 跳、内容类型白名单、固定 UA |
| 顺序与并发 | `data/reader/ReaderRepository.kt`：缓存 → DeepSeek → 直连，离线直接给过期缓存，刷新失败保留旧内容，同 URL 并发合并（引用计数，最后一个等待者取消时终止抓取） |
| 状态 | `feature/chat/ReaderViewModel.kt`：`Loading` / `Content(page, fromCache, stale)` / `Error(reason)`，重试与刷新换请求序号 |
| 页面 | `feature/chat/ReaderPage.kt`：`PaperTopBar` + 副标题 + 三态 + 选段（复用 `MarkdownSelectionAction` 与 `SelectionContainer`） |
| 入口 | `ChatScreen` 新增 `PaperPage.Reader`、`ReaderViewModel`、来源区展开状态提升；`MessageItem` 新增 `onOpenWebSource` / `sourcesExpanded` / `onSourcesExpandedChange`，`SourceRow` 点击前先过 `ReaderUrls.rejectionForReader` |
| 摘抄 | `ExcerptRules.draft(sourceTitle = ...)` 与 `ExcerptRepository.create(sourceTitle = ...)`：来源标题优先于会话标题 |
| 偏好 | `SettingsStore.readerNetworkNoticeShown`（首次打开的行内提示，不进备份） |

验证口径：

- `.\gradlew.bat :app:testDebugUnitTest --console=plain`：84 个测试类 / 665 个测试全部通过（含新增 `HtmlReaderTest`、`ReaderUrlsTest`、`ReaderCacheTest`、`DirectPageFetcherTest`、`ReaderRepositoryTest`、`ReaderPageStateTest` 与 `ExcerptRulesTest` 新增用例）。
- `.\gradlew.bat :app:assembleDebug --console=plain`：通过。
- `.\gradlew.bat :app:compileDebugAndroidTestKotlin --console=plain`：通过（`ReaderPageTest` 已编译，本机无设备未运行）。

## 14. 审查修正（复查轮次）

- **刷新被旧加载吞掉**：`ReaderRepository.load` 对同一 URL 的并发请求合并成同一任务，`forceRefresh` 的调用可能并入正在进行的普通加载、拿到缓存结果，表现成「点了刷新但没变化」。现在 `forceRefresh = true` 不并入 `inFlight`，总是新建任务；新增 `refreshDoesNotJoinInFlightPlainLoad` 回归测试。
- **刷新加载态**：`ReaderUiState.refreshing` 原先只有赋值、界面未使用。刷新期间保留正文，在副标题下显示一条细进度线（`reader-refreshing`），符合 FR-R07 的加载态要求。
- **死代码清理**：删除未被引用的 `ReaderRepository.cached`（重进阅读页由 `open()` → `load()` 覆盖）与 `ReaderRepository.clearCache`（设置页「清理缓存」整目录删除已覆盖）。
