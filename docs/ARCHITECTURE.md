# PixiTV 架构说明

## 1. 产品目标与设计取舍

PixiTV 的目标不是复刻手机端 Pixiv，而是把“挑选作品 → 放大欣赏”压缩成遥控器可以完成的几件事：

- 打开电视就有一张今日热榜 Hero 和四行可横向滑动的片单；
- 遥控器 `返回` 永远先回到侧栏，而不是直接退出应用；
- 作品详情负责“决定是否要看”，全屏 Viewer 负责“专心看”；
- 没有账号也能使用；收藏、历史只留在本机，不伪装成 Pixiv 账号收藏；
- 网络不稳定时明确显示是“离线缓存”还是“加载失败”，不把旧数据当在线成功。

交互借鉴了 B 站第三方 TV 应用（BBLL / BBLLTV / BT）的左侧导航、大号高亮焦点、内容区返回先回导航等约定；没有复制这些项目的代码或素材。

## 2. 模块图

```
MainActivity（侧栏 + 页面托管 + Back/MENU）
 ├─ HomeController       ──> PixivApi.ranking(DAILY/WEEKLY/MONTHLY/ROOKIE)
 ├─ RankingController    ──> PixivApi.ranking(mode, page)
 ├─ SearchController     ──> PixivApi.search(keyword, LATEST, page)
 │    ├─ TvKeyboardDialog
 │    └─ PhoneSearch（本地一次性 HTTP 表单，二维码）
 ├─ LibraryController     ──> LibraryStore（收藏 / 历史）
 └─ SettingsController    ──> SettingsStore、NetworkRouter、PixivApi.diagnose()

DetailActivity（真实详情）──> PixivApi.illust(id)、PixivApi.pages(id)
 └─ ArtworkAdapter（同作者横向片单）

ViewerActivity（全屏重交互）──> ArtworkImageLoader、ZoomImageView、LibraryStore

ArtworkImageLoader ──> NetworkRouter.getImage(url)（Referer + 代理 + 重试）
所有 PixivApi 请求      ──> NetworkRouter.getText(url, maxBytes)
                           └─> ResponseCache（JSON，TTL + 旧缓存降级）
```

## 3. 网络层

### 线路

`RouteSpec` 只有三类：`DIRECT`、`SOCKS`、`HTTP`。`NetworkRouter` 根据 `ProxyMode` 生成候选线路：

- `AUTO`：探测 `127.0.0.1:10808` TCP 端口，可用时 `[本机 SOCKS5, 直连]`；不可用时 `[直连, 本机 SOCKS5]`。
- `DIRECT`：只走直连（系统 VPN 仍生效，因为 `Proxy.NO_PROXY` 只表示应用不再加代理）。
- `LOCAL`：只走本机 SOCKS5 `127.0.0.1:10808`。
- `CUSTOM`：解析并保存 `socks5://host:port`、`socks5h://...`、`http://host:port` 或裸 `host:port`（默认按 SOCKS5）。拒绝带用户名密码 / 路径 / query 的地址。

### 重试与错误

- 代理线路每轮最多 10 次尝试，针对 TLS 握手失败、连接被重置 / 提前关闭等非确定性错误；直连只尝试 1 次。
- 403 / 429 会切换到下一条候选线路；404 / 400 等确定性错误立即失败。
- 网络错误统一映射成 `PixivException(kind, httpCode)`：`userMessage` 给出中文提示；超时 / 网络错误提示中会指明可以检查「设置 → 网络代理」。
- 每个 `RouteSpec` 对应一个 `OkHttpClient`（各自连接池、6s 连接、16s 读、16s 写、26s 总超时；`retryOnConnectionFailure=false`，重试由上层的线路 / 尝试策略统一控制）。
- 请求头固定带桌面 Chrome UA 与 `Accept-Language`；图片请求与页面请求均带 `Referer: https://www.pixiv.net/`，这是 i.pximg.net 正常返回封面所需。

> 开发环境实测 v2rayN 的本地入口约一半 TLS 握手会立即失败，curl 加 `--retry-all-errors` 才能稳定访问；因此重试并不是装饰，而是当前网络环境下可用性的关键。

### 缓存

- `ResponseCache`：文件缓存，文件 mtime 作为抓取时间；SHA-256(key) 做文件名；超过 220 个文件按最旧淘汰。
- TTL：排行 10 分钟、搜索 8 分钟、详情 60 分钟、分页 24 小时。
- 新鲜缓存的成功路径返回 `Loaded(fromCache=false)`；若网络请求失败但存在任意旧缓存，返回 `Loaded(fromCache=true)`，界面显示“离线缓存”或相应提示。若解析失败也会尝试旧缓存，不会把损坏数据当成新数据。
- 图片：内存 `LruCache`（上限 = maxMemory 的 1/5，18–72 MB） + 磁盘（SHA-256(url).img，超过 240 个或 140 MB 时按最旧淘汰）。ImageLoader 在 ImageView 上用 `tag_image_job` / `tag_image_key` 防串图；卡片、列表与背景加载均复用。
- “清除图片缓存”只删除图片磁盘缓存；JSON 缓存保留。缓存可能存在 `cacheDir`，不包含账号凭据。

## 4. 数据解析

`PixivParser` 使用 `JsonElement` 手动取值，对可选字段缺失容忍，主要映射：

| 来源 | 关键字段 |
| --- | --- |
| 排行 `ranking.php?format=json` | `illust_id` / `illust_title` / `user_id` / `user_name` / `illust_page_count` / `illust_content_type.sexual` / `rating_count` / `view_count` / `url` |
| 搜索 `ajax/search/artworks/...` | `body.illustManga.data[]`（或 `manga.data[]`）：`id` / `title` / `userName` / `profileImageUrl` / `xRestrict` / `pageCount` / `tags` 等 |
| 详情 `ajax/illust/{id}` | `illustId`、`illustTitle`、`description`、`tags.tags[].tag`、`urls.small`、统计字段；`userIllusts` 中非 null 的若干同作者摘要 |
| 分页 `ajax/illust/{id}/pages` | `body[].urls.{small,regular,original}` 与宽高；`ArtworkPage.bestUrl(original)` 选择地址 |

说明：

- 封面 URL 统一升级为 `i.pximg.net/c/540x540_70/...`，避免列表使用 250px 方图造成大屏发糊；头像 `_50` 升级为 `_170`。
- 详情内嵌的 `userIllusts` 在 2026-12-26 的真实响应里 348 个键中只有 13 个非 null（包含当前作品）；这已足够填满“同作者作品”一行 12 张，不会为了 1 个作者页额外发几百个请求。
- `description` 里的 HTML 由 `cleanHtml` 转成纯文本（`<br>` → 换行，去标签，解码常见实体），不渲染链接或脚本。
- “全年龄过滤”在界面层按 `xRestrict == 0` 过滤；排行中的值来自 `illust_content_type.sexual`。API 原始数据保留以便即时切换过滤，不需要重新请求。

## 5. 页面与状态机

`MainActivity` 只负责一个 `FrameLayout` 里的六个页面（发现、排行、搜索、收藏、历史、设置），每个页面由一个 `PageController` 实现。共享的 `ArtworkAdapter` 支持：

- 横向固定宽 `158dp` 卡片（首页片单、同作者）；
- 5 列 `GridLayoutManager` 网格（排行、搜索、收藏、历史）；
- 不同封面高度（首页 166dp、网格 182dp、同作者 150dp）；
- 排名角标 `#N`、可选额外角标（历史的 `P2` 表示最后看到第 2 页）、多图角标 `N 张`；
- 焦点缩放 1.05×、上浮 `translationZ`、焦点描边；`onViewRecycled` 时重置缩放并取消图片任务。

各页面的加载 / 刷新代次由 `generation` 令牌守卫：切换榜单、重新搜索后，旧协程即使稍后返回也不会覆盖新状态或误清 `loading`。

### 返回与退出

- 页面控制器先处理自己的返回（例如手机输入浮层）；
- 若焦点不在侧栏：回到当前选中的侧栏项；
- 若焦点已在侧栏：第一次 Toast，2 秒内再次返回 `finish()`；按任何其他键清零计时；
- MENU / 设置键：当前页实现 `onMenu()` 时优先处理（首页、排行、搜索支持强制刷新；搜索无关键词时打开屏幕键盘）。

## 6. 全屏 Viewer

- `ZoomImageView` 继承 `ImageView`，`ScaleType.MATRIX`。`fitToView` 计算基础缩放并居中；缩放 / 平移通过基础矩阵 `baseScale`、`baseTx/baseTy`、`zoom`、`panX/panY` 计算；放大后的平移被约束在 `(scaledSize - viewSize) / 2` 内，不会把画面拖丢。
- 三档：1× → 1.6× → 2.4× → 1×；`OK` 循环。放大时方向键平移，`Back` 先还原适合屏幕，再按退出。
- 翻页（左右 / 媒体下一首 / PAGE_DOWN / CHANNEL_DOWN 等）会重置上一张缩放状态；`loadGeneration` 令牌防止快速翻页时旧的图片回调覆盖新页。
- “原图”设置在页面 `originalUrl` 与 `regularUrl` 不同时生效；原图下载 / 解码失败时静默回退标准高清。页面加载失败时显示重试提示（OK 重试）。
- 顶部标题 / 作者 / 页码 / 画质（原图 / 标准 / 封面 / 加载失败），底部页码点（2–12 页时）与随状态变化的操作提示；3.2 秒自动隐藏。放大时保持信息显示。
- Viewer 使用 `FLAG_KEEP_SCREEN_ON`，并在 `onPause/onDestroy` 移除隐藏任务。

## 7. 本地数据

- `SettingsStore`：SharedPreferences `pixitv_settings`，字段 `proxy_mode / custom_proxy / only_safe / load_original`；默认智能代理、仅全年龄、不加载原图。
- `LibraryStore`：SharedPreferences `pixitv_library` 中保存一个 JSON `library_v1`，含 `favorites` 与 `history`。接口抽象为 `KeyValueStore`，所以纯 JVM 单测可以直接用内存实现。
- 历史最多 80 条、按最近浏览排序；`recordViewed(artwork, page=0)` 在详情刷新时保留旧页码，在 Viewer 实际翻页 / 加载成功时记录新页码；收藏详情刷新后替换为最新摘要 `refreshFavorite`。
- 没有云同步、外部分享、统计埋点或导出。

## 8. 手机二维码输入

`PhoneSearch.kt` 在电视的 Wi-Fi / 以太网 IPv4 上绑定随机端口的隐藏路径 `/search/{UUID}`，生成二维码。手机与电视同局域网扫码后，只需提交一个 `keyword` 表单字段，电视收到后立即关闭浮层并发起搜索。约束：

- 只接受绑定地址上的本地连接；路由路径含一次性 UUID；
- 限制请求头、正文大小（2048B）、请求行长度与 3 秒超时；
- 输出 HTML 使用 nonce CSP、`Referrer-Policy: no-referrer`、`X-Content-Type-Options: nosniff`；
- 输入限制 80 个字符，拒绝控制字符；失败 / 关闭时服务 socket 随协程取消；
- 不需要公网服务；但某些路由器开启“AP 隔离”时手机无法访问电视，此时只能使用屏幕键盘、热门标签或电视蓝牙键盘。

## 9. 已知限制

- 未在实体 Android TV / 盒子上验收；Robolectric 模拟真实 Activity 与窗口渲染，但不能完全代表各厂商 ROM 的焦点、字体与内存行为。
- 真实电视的低内存环境可能触发图片内存回收；ImageLoader 限制解码长边并捕获失败回退占位，不保证 4K 原图在 1GB 设备上一定成功。
- `popular_d` 搜索排序在匿名接口上实测无效，所以没有提供“热门搜索排序”按钮。
- 公共网页接口可能随 Pixiv 调整而失效；`PixivParser` 的容错会尽量给出中文错误与重试入口，不代表能够长期稳定。
- Ugoira 动图、登录、账号收藏/关注、评论等未实现，详见 README 的“当前版本明确未做”。

## 10. v1.1.0 增补：代理配置导入、镜像源与多源回退

### 代理配置导入

- `ProxyEndpoint(kind=SOCKS5|HTTP, host, port, name)` 是可序列化模型；`SettingsStore.importedProxies` 保存到 `pixitv_settings` 的 `imported_proxies` JSON 字段；`ProxyMode.IMPORTED` 使用它们，`NetworkRouter.routesFor(IMPORTED)` 按文件顺序映射为 `RouteSpec(SOCKS/HTTP)`。空列表抛出 `PixivException(CONFIG)` 并提示去导入。
- `ProxyConfigParser`（纯 Kotlin，无 Android 依赖）做格式识别与容错解析：
  - 文本：逐行 URI，`名称 | URI`、`URI # 名称`、注释；可识别的 `socks5/socks5h/socks/http` 进入线路列表。
  - JSON：`proxies/servers/endpoints/nodes/outbounds` 数组；支持 `type/protocol` + `host/server/address` + `port`，也支持 V2Ray 风格的 `protocol=socks|http + settings.servers[0]` outbound；跳过 `freedom/blackhole` 等非代理 outbound。
  - Clash / Mihomo YAML：仅扫描顶层 `proxies:` 的列表项（块格式或 `- {…}` 行内 map），把 `type: socks5/socks/http` 转成 ProxyEndpoint。
  - 凭据（username/password 等）或 `tls: true` 的 HTTP 代理会被跳过并加入 warnings；不支持的协议名收集后统一提示，全部不支持时抛出带 v2rayNG / v2vpn 操作建议的 `ProxyImportException`。
  - 去重键 `kind|host|port`，最多保留 8 条，超出会提示；输入上限 256K 字符（UI 读文件上限 1 MB）。
- `MainActivity` 注册 `ActivityResultContracts.OpenDocument()`；`SettingsController.importProxyFile(uri)` 在 IO 读取，UI 线程显示预览 / 错误 AlertDialog，确认后写入设置并切到 IMPORTED。文件选择与解析完全本机完成，不发出网络请求。
- `NetworkRouter.fetch` 的代理线路 10 次重试 / 线路回退对导入线路同样适用（每条线路按顺序）。

### 数据源镜像

- `ApiSourceMode`: `AUTO / OFFICIAL / HIBIAPI`，`PixivApi.sourceOrder()` 决定顺序：
  - `OFFICIAL` → `[WEB]`；
  - `HIBIAPI` → `[HIBI, WEB]`；
  - `AUTO` → 默认 `[WEB, HIBI]`，若 `officialBlockedUntil > now` 则 `[HIBI, WEB]`。
- 官方网络类错误（NETWORK / TIMEOUT / TLS / BLOCKED）发生后把 `officialBlockedUntil` 设为 3 分钟后；任意官方请求成功则清零。HibiAPI 失败仍可回退官方（顺序里包含 WEB）。
- `loadFromSources` 使用带来源前缀的缓存键 `web:{key}` / `hibi:{key}`；按当前顺序读新鲜缓存，再按顺序请求，全部失败时按顺序回退到旧缓存并标记 `Loaded.fromCache=true`。请求通过同一个 `Semaphore(3)` 并发闸门。
- `HibiParser` 解析：排行 `illusts + next_url` → `RankingPage(rankTotal=0, hasMore=next_url.isNotBlank())`；搜索 `illusts + next_url` → `SearchPage(total=0)`；详情 `illust.meta_pages` / `meta_single_page` → `ArtworkSummary + ArtworkPage`。`HibiParser.rankingModeApiValue`: daily/weekly/monthly→day/week/month，rookie→week_rookie；页大小 30。`authorWorks` 为空（镜像不内嵌同作者）；UI 的排行榜状态在 `rankTotal==0` 时只显示已加载条数，搜索在 `total==0` 时同理。
- `PixivApi.illust` / `pages` 在 HIBI 来源分别调用 `/api/pixiv/illust`（当前两者会各自请求一次，分页由同一响应解析）；`diagnose()` 按当前模式逐源探测当天日榜，报告数据源标签与实际网络线路。

### 图片镜像

- `ImageSourceResolver.urlsFor(officialUrl, mode)` 只把 `https://i.pximg.net/...` 前缀改写为 `https://i.pixiv.re/...`、`i.pixiv.nl`、`i.pixiv.cat`，保留完整路径（crop / img-master / img-original / user-profile）。
  - `AUTO`: official → re → nl → cat
  - `OFFICIAL`: official only
  - `PIXIV_RE`: re → official → nl → cat；`PIXIV_NL`、`PIXIV_CAT` 同理把对应镜像放首位
- `ArtworkImageLoader.load` 新增 `fallbackUrls`（不改动已有调用语义）：按候选顺序查内存 LRU，未命中则后台依次 `loadBitmap`（磁盘缓存 + 网络），任一成功即显示并写内存，所有候选失败才回调 false。请求标签 `requestKey` 使用完整候选序列，列表复用时不会串图；每条候选的磁盘缓存以该候选 URL 为键。
- 所有图片调用（首页 Hero 背景 / 海报、列表卡片、详情预览 / 背景 / 头像、同作者卡片、Viewer 背景、分页图）都使用 resolver 生成主 URL 与 fallbacks；Viewer 原图所有镜像失败后仍保留原有的 regular 回退逻辑。
- 2026-12-26 实测三条路径镜像：`i.pixiv.re` 与 `i.pixiv.nl` 直连 200（缩略图裁剪路径 / master / original 均可用）；`i.pixiv.cat` 代理下 200、直连超时；ID 式 `pixiv.re/{id}.png` 也可用，但路径镜像保留裁剪尺寸，更适合 TV 缩略图，因此采用路径镜像。

### 测试

- 新纯 JVM 测试：`HibiParserTest`（排行 / 搜索 / 详情与分页 / 坏 JSON）、`ProxyConfigParserTest`（文本 / JSON+V2Ray outbound / Clash 块与内联 / 凭据与 TLS 跳过 / 仅不支持协议 / 去重上限 / 图片镜像顺序）、`NetworkRouterTest`（IMPORTED 顺序、类型、空配置错误）。
- Live 联调新增第二用例：无代理直连 HibiAPI 排行 / 搜索 / 详情 / 分页 / 诊断与 `i.pixiv.re` 图片镜像，并验证 AUTO 在官方直连失败时能回退到 HibiAPI。旧用例继续通过本机 v2rayN 代理验证官方接口。

## 11. v1.1.1 增补：HTTPS 正向代理与 FanVPN 配置

### 为什么需要单独的隧道桥

OkHttp 的 `Proxy.Type.HTTP` 只向代理发送明文 HTTP CONNECT；而 FanVPN 这类浏览器扩展使用 `chrome.proxy` 的 `fixed_servers`，其 `singleProxy.scheme = "https"`，即客户端先与代理服务器做 TLS 握手，再在该 TLS 连接内发送 `CONNECT host:port`。普通 `https://` 目标 URL 并不会让 OkHttp 给代理连接加 TLS，因此需要额外处理。

### HttpsProxyBridge

- `ProxyKind` 增加 `HTTPS`；`RouteType` 增加 `HTTPS_PROXY`。`NetworkRouter.parseProxySpec` 将 `https://host[:port]` 解析为 `HTTPS_PROXY`（默认端口 443）；`ProxyEndpoint.toRouteSpec` 映射 SOCKS5→SOCKS、HTTP→HTTP、HTTPS→HTTPS_PROXY。
- `HttpsProxyBridge` 是 JVM 进程内单例：对每个 `(upstreamHost, upstreamPort)` 在 `127.0.0.1:0` 上启动一个 `ServerSocket`，只接受本机连接；`NetworkRouter.buildClient(HTTPS_PROXY)` 让 OkHttp 连到这个本地明文 HTTP 代理。
- 每个本地连接由独立 daemon 线程处理：
  1. 读取 OkHttp 发来的 `CONNECT target:443 HTTP/1.1` 及请求头（当前应用均为 HTTPS 目标）；
  2. `SSLSocketFactory.getDefault()` 建立到上游代理的 SSLSocket（connect timeout 4s，SO timeout 5s），设置 `endpointIdentificationAlgorithm = "HTTPS"` 与 `SNIHostName(upstreamHost)`，执行 TLS 握手并验证证书；
  3. 把原始 CONNECT 请求发到 TLS 流，读取上游响应头并原样转发给 OkHttp；非 2xx 则关闭，只有 200 才进入数据转发；
  4. 两条 daemon 线程在客户端 socket 与上游 TLS socket 间双向复制字节；任一侧关闭即关闭两侧。
- 失败映射：连接 / 握手超时在 CONNECT 响应前尽量返回 `504 Gateway Timeout`，其它握手 / 上游异常返回 `502 Bad Gateway`。`NetworkRouter.fetch` 对 `HTTPS_PROXY` 的 502/503 按瞬时失败重试（10 次，120ms×attempt 退避），504 立即换到下一条候选；OkHttp 对此类线路的 readTimeout 提高到 20s，以容纳上游连接 + 握手 + CONNECT 响应的总耗时。
- 仅监听 127.0.0.1，不开放局域网、不修改系统代理、不需要 VpnService 或 Root；不读取或存储代理账号密码。
- `HttpsProxyBridge` 随应用进程存活；当前不主动回收已启动的桥（数量等于本次会话用到的 HTTPS 端点数量，最多来自导入配置的 8 个）。每个桥的线程均为 daemon，不阻止进程退出。

### FanVPN 配置与解析

- 本机 Edge 扩展 FanVPN 1.6.3 的 `background.js` 从 GitLab / githubip / CloudFront 三个地址下载 `config.json` 封装（`{key,iv,data}`），用扩展内置 RSA 私钥（RSA-OAEP SHA-1）解出 AES 密钥，再 AES-CBC 解密出 `{version, updated, nodes:[{name, flag, server, port}]}`。本机实际提取结果为 version 71、updated 2026-11-04、6 条节点。
- 扩展的 `singleProxy` 是 `{scheme:'https', host, port}`，无认证字段。由此确认 FanVPN 节点为 HTTPS 正向代理，不是 SOCKS5/普通 HTTP。
- `ProxyConfigParser.parseJsonObjectEndpoint`：当条目没有 `type`/`protocol` 但含 `flag` 且 host、port 有效时，识别为 `ProxyKind.HTTPS`。这使解密后的 FanVPN 配置 JSON 可以直接由「导入代理配置文件」读取。
- Clash YAML：`type: http` 且 `tls: true` 转为 `HTTPS`，`type: https` 亦为 `HTTPS`；JSON `type: https` / `protocol: https` 同样。纯文本 `https://` 经 `NetworkRouter.parseProxySpec` 变为 `HTTPS_PROXY`，`RouteSpec.toEndpoint` 映射为 `HTTPS`。
- 需要代理认证的线路仍被跳过；VMess 等隧道协议仍不支持，提示用户用外部 VPN 应用。

### 实际验证

- 单元测试覆盖：FanVPN 风格 JSON 转为 HTTPS 代理；Clash `tls: true` 映射为 HTTPS；NetworkRouter `https://` 解析与 IMPORTED 顺序。实际提取的 6 条节点结构相同；Live 测试取其中当时可用的 `fan.596189.xyz:443` 节点经环境变量传入验证。
- 本机用 curl 以 `https://server:443` 代理方式直连测试 FanVPN 六个节点：`fan.596189.xyz`（美国洛杉矶）、`fan.571589.xyz`（日本）、`us.132031.xyz`（美国解锁）当时返回 204；其余三个连接失败。以普通明文 `http://` 代理访问六个节点全部失败，验证了 HTTPS 正向代理是必需协议。
- Live 测试设置 `PIXITV_LIVE_HTTPS_PROXY=fan.596189.xyz:443` 后：`NetworkRouter`（IMPORTED，单条 HTTPS 代理）经 `HttpsProxyBridge` 访问 `https://hibiapi.getloli.com/api/pixiv/rank?...`，30 条排行成功读取（96,203 字节）；输出 `LIVE HTTPS OK node=fan.596189.xyz:443 works=30 bytes=96203 route=导入 「FanVPN live」HTTPS · fan.596189.xyz:443`。
- 提取结果位于项目外 `DS web/_fanvpn_extracted/`（`fanvpn-config.json`、`README-提取说明.txt`、`extract.js`）；没有复制进 GitHub 仓库，也未在源码归档中。

## 12. v1.2.0：电视系统键盘搜索与节点订阅解析

### TV 系统输入法（IME）搜索

- 新增 `TvImeInputDialog`：使用真正的 `EditText`（id `android.R.id.edit`），放在应用自有样式的 `Dialog` 顶部（`Gravity.TOP | CENTER_HORIZONTAL`，760dp 宽），设置 `SOFT_INPUT_STATE_ALWAYS_VISIBLE | SOFT_INPUT_ADJUST_RESIZE` 并在 `postDelayed(180ms)` 后调用 `InputMethodManager.showSoftInput(input, SHOW_IMPLICIT)`，使遥控器按 OK 时能弹出电视当前启用的输入法。
- `EditText` 使用 `TYPE_CLASS_TEXT`、`imeOptions=IME_ACTION_SEARCH`（订阅 URL 输入用 `IME_ACTION_GO`）；`setOnEditorActionListener` 监听搜索 / 完成 / 前往 action 与硬件 Enter，提交前 `trim()`，空值时 `setError("请先输入内容")` 不关闭；对话框「搜索」按钮也提交，取消 / 返回关闭。
- `SearchController` 改动：
  - `searchBox` 点击与新增 `tvKeyboardToggle`（「电视键盘」）调用 `openTvKeyboard()`；空查询时按搜索 / MENU / 重试也打开电视键盘。
  - 原 `keyboardToggle` 改名为「应用键盘」，继续调用 `TvKeyboardDialog`；`phoneToggle` 手机二维码输入保持不变。
  - `onHidden()` / `openKeyboard()` / `openPhonePanel()` 会关闭 IME 对话框；`onDismissed` 将焦点还给 `searchBox`。搜索提交仍走原有 `submitSearch(keyword)`，不改变分页 / 缓存 / 过滤逻辑。
- 布局 `page_search.xml` 新增按钮 id `tvKeyboardToggle`；搜索框占位文案与空状态文案说明三种输入方式。新 IME 对话框共用给「设置 → 节点订阅链接」的 URL 输入。
- Robolectric 测试 `TvImeInputDialogTest`：验证初始值、`inputType`、`IME_ACTION_SEARCH`、编辑器 action 提交 trim 后文本并关闭、空输入不提交且对话框保持显示。测试使用普通 Activity + 真实 Dialog/EditText；不依赖外部 IME。

### 节点订阅链接解析

- `SubscriptionParser`（纯 Kotlin，无 Android 依赖）只做解析，不负责网络；`SettingsController.fetchSubscription(url)` 用 `NetworkRouter.getText(url, referer = "", maxBytes = 2 MB)` 在 IO 线程拉取，再用解析器在本地解析，结果回主线程：
  - 仅接受 `https://` 订阅 URL（网络层同时受 Manifest `usesCleartextTraffic=false` 保护）。
  - `SubscriptionParseResult(nodes, proxies, format, warnings)`；`SubscriptionNode(name, protocol, server, port)`（`protocolLabel` 与 `protocolSummary()` 用于界面显示）；`proxies` 只包含 `ProxyEndpoint`（HTTP / HTTPS / SOCKS5）。
  - 输入上限 `MAX_INPUT_CHARS = 512K`、最多 `MAX_NODES = 300`，可用代理最多 8 条（继承 `ProxyConfigParser` 规则）；重复节点按协议 + 主机 + 端口 + 名称去重。
- 格式自动识别（递归深度最多 2 层 Base64）：
  1. JSON：`[]`、或对象中的 `proxies/servers/nodes/outbounds/endpoints` 数组、或单个节点对象；`type/protocol` 从 `type/protocol/scheme` 读取，主机从 `server/host/address/add` 或 V2Ray `settings.servers[0]/vnext[0]` 读取，端口同源；带 `flag` 的 FanVPN 风格无 type 节点推断为 `https`；忽略 `direct/freedom/block/blackhole/dns/selector/urltest/reject` outbound。
  2. Clash / Mihomo YAML：轻量扫描顶层 `proxies:` 列表（块式与 `- {…}` 行内 map），解析 `name/type/server/port` 及 `tls`；`type: http` + `tls: true` 归一为 `https`；其它协议保留为对应协议名。
  3. 明文分享链接：逐行解析 `vmess://`（Base64 JSON → `add/port/ps`）、`vless://`、`trojan://`、`ss://`（SIP002 与旧式整体 Base64）、`ssr://`、`hysteria://`、`hysteria2://`/`hy2://`、`tuic://`、`wireguard://`，以及 `http/https/socks5`。名称来自 URL fragment（UTF-8 URL 解码）或 `ps/remarks`，缺省为“协议 host:port”。IPv6 主机名支持 `[::1]:port`（ss/ssr 的简化解析不保证支持所有 IPv6 写法）。
  4. Base64：先检测明文格式；否则用 `java.util.Base64` 解码（兼容 URL-safe、无填充、换行），再递归识别为 `Base64 → 节点链接列表/Clash YAML/JSON`。失败时抛 `SubscriptionParseException` 中文提示。
- 可用代理提取：每一层调用 `ProxyConfigParser.parse(text)`（捕获异常）；仅取得 `ProxyEndpoint`（含 HTTPS 的 `type: https` / `http + tls: true` / `https://` 行），聚合、去重、最多 8 条。`ProxyConfigParser.parsePlainText` 新增识别 `https://host:port#名称` 的 fragment 名称。
- **能力边界**：`SubscriptionNode` 目前只用于解析 / 展示；没有 VMess/VLESS/Trojan/SS 等出站实现或内核。解析结果仅把 HTTP/HTTPS/SOCKS5 节点放入 `proxies`，用户点击「导入可用线路」后才写入 `AppSettings.importedProxies` 并切「导入配置」；VMess 等协议节点不能直接联网。后续如接入 sing-box / Xray 内核（本次未做），可利用已经解析出的节点字段。
- UI / 持久化：
  - `page_settings.xml` 网络卡片新增 `subscriptionButton` / `subscriptionValue` 行（在导入配置文件与 Pixiv 数据源之间）。
  - `SettingsController.editSubscriptionUrl()` 使用 `TvImeInputDialog`（`TYPE_TEXT_VARIATION_URI`、`IME_ACTION_GO`、2048 字符上限）输入 URL；`fetchSubscription` 显示不可取消进度对话框，失败用中文提示；成功后将 URL、节点数、可用数、更新时间写入 `SettingsStore` 并显示「订阅解析结果」。
  - 结果对话框最多列 12 个节点，显示格式、总节点数、`protocolSummary()` 与 warnings；有 `proxies` 时正按钮「导入可用线路」写入并切换到「导入配置」，无可用线路时仅「知道了」。
  - `AppSettings` 新增 `subscriptionUrl`、`subscriptionNodeCount`、`subscriptionUsableCount`、`subscriptionUpdatedAt`；`SettingsStore` 对应 key 为 `subscription_url`、`subscription_node_count`、`subscription_usable_count`、`subscription_updated_at`。
- 测试：`SubscriptionParserTest` 5 项覆盖 Base64 分享链接（VMess/VLESS/Trojan/SS/Hysteria2/HTTPS）、Clash YAML（包括 `http + tls: true` 与可导入代理提取）、JSON 节点（含 FanVPN 风格 HTTPS）、URL-safe 无填充 Base64 + 旧式 Shadowsocks、非法输入。另有 `TvImeInputDialogTest` 2 项。

## 13. v1.3.0：Pixiv 账号登录、账号收藏与关注

### 登录协议与凭据

- 使用 **OAuth 2.0 Authorization Code + PKCE（S256）**，参数来自 Pixiv Android 客户端的公开值：`client_id=MOBrBDS8blbauoSck0ZfDbtuzpyT`、`client_secret=lsACyCD94FhDUtGTXi3QzcFE2uU1hqtDaKeqrdwj`、`redirect_uri=https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback`。这是社区第三方客户端通用做法，不是 Pixiv 官方授权；源码不包含任何账号密码。
- `PixivAccountClient.createLoginUrl()`：用 `SecureRandom` 生成 64 字节随机数并 Base64URL 无填充为 verifier（86 字符），`S256 = Base64URL(SHA-256(verifier))`；把 verifier 和创建时间写入 `AccountStore`（pending），返回 `https://app-api.pixiv.net/web/v1/login?code_challenge=…&code_challenge_method=S256&client=pixiv-android`。pending 有效期 15 分钟；`completeLogin(code)` 读取并校验 pending。
- 登录页面交给 **电视上的外部浏览器**（`Intent.ACTION_VIEW`），不在应用内嵌 WebView：这样可使用电视已安装的 Via / 飞视浏览器及其密码管理器；应用不接触密码。`MainActivity` 的 manifest 新增 `VIEW + DEFAULT + BROWSABLE` intent-filter：`pixiv://account/login` 与 `pixiv-inner://account/login`（host `account`，pathPrefix `/login`）。Pixiv 授权成功后浏览器跳该链接，`MainActivity.onNewIntent` / 冷启动 `onCreate` 调 `AccountController.handleOAuthIntent(intent)` → `completeLogin(code)`。如果浏览器未把自定义 scheme 交给应用，用户可在账号页「粘贴回调链接」用 `TvImeInputDialog` 粘贴，`extractCodeFromCallback(raw)` 从 query 或纯 code 中提取授权码。
- Token 交换：`POST https://oauth.secure.pixiv.net/auth/token`，表单 `grant_type=authorization_code` + `code` + `code_verifier` + `client_id/client_secret` + `redirect_uri` + `include_policy=true` + `get_secure_url=true`。刷新：`grant_type=refresh_token` + 保存的 `refresh_token`（同 client 与 policy 字段）。
- `NetworkRouter.appRequest(url, accessToken, form, maxBytes)`（v1.3.0 新增，复用现有线路 / 重试 / 代理回退）发送 App API 头：`User-Agent: PixivAndroidApp/5.0.166 (Android 11; Toshiba TV)`、`App-OS: Android`、`App-OS-Version: Android 11`、`App-Version: 5.0.166`、`Accept: application/json`、`Accept-Language`、`X-Client-Time`（UTC `yyyy-MM-dd'T'HH:mm:ss+00:00`）与 `X-Client-Hash`（`MD5(time + 28c1fdd170a5204386cb1313c7077b34f83e4aaf4aa829ce78c231e05b0bae2c)`）；带 token 时加 `Authorization: Bearer …`。`form != null` 时为 `FormBody` POST，否则 GET。
- 既有 `NetworkRouter.fetch` 重构成通用的 `execute(maxBytes) { Request.Builder }`，保留原浏览器 UA / Referer、重试和代理回退语义；新增 `appRequest` 走同一执行器。
- `AccountStore`：SharedPreferences 文件 `pixitv_account`（MODE_PRIVATE，`allowBackup=false`，不写日志）；字段 access_token、refresh_token、expires_at、user_id、user_name、user_avatar、is_premium、pending_verifier、pending_created_at。成功登录保存用户与 token 并清 pending；`updateTokens` 用于刷新；`logout` 清空 auth 与 pending。`isLoggedIn` 需 userId>0 且 refreshToken 非空。
- 自动刷新：`validAccessToken()` 在 access token 缺失或距过期不足 60s 时调用 `refreshLocked()`；`authorizedGet` 若收到 HTTP 401 刷新一次后重试。刷新端点返回 HTTP 400/401 时清除 auth 并抛 `PixivAccountException("Pixiv 登录已过期…")`；网络类错误不清除 token。`tokenRequest` 将 HTTP 400/401 映射为授权失败中文提示，其余为网络提示。

### App API 数据

- 我的公开收藏：`GET https://app-api.pixiv.net/v1/user/bookmarks/illust?user_id=<own>&restrict=public&filter=for_ios`
- 我的私密收藏：同接口 `restrict=private`
- 关注新作：`GET https://app-api.pixiv.net/v2/illust/follow?restrict=public&filter=for_ios`（已关注画师的新作品；不是关注画师列表）
- 每页响应 `{ illusts: [...], next_url: ... }`；`HibiParser.parseAppIllustPage(raw)` 复用 `parseIllustObject`（App API 与 HibiAPI 插画对象字段兼容）返回 `List<ArtworkSummary>` + `next_url`。`PixivAccountClient.fetchPage(tab, nextUrl)` 首次使用相应首地址、之后直接使用服务端 `next_url`（相对路径补成 `https://app-api.pixiv.net/...`），返回 `AccountIllustPage(works, nextUrl)`。
- 账号 API 仅走官方 `app-api.pixiv.net` / `oauth.secure.pixiv.net`，不使用 HibiAPI web 镜像；因此账号页/登录需要当前代理或 VPN 能访问这些域名（HibiAPI 镜像可用并不足够）。
- 只读：目前不调用 bookmark add/delete、follow add/delete、comment、like 等写接口。

### UI 结构

- `MainActivity.Page` 新增 `ACCOUNT`，侧栏新增 `navAccount`（`ic_account`），`pageHost` include `page_account.xml`；`applyPageVisibility` / `updateNavSelection` / `selectedNavView` / `onSettingsChanged` / `onNewIntent` 全部覆盖账号页。`onNewIntent` 先调用 `accountController.handleOAuthIntent(intent)`，返回 true 时切到账号页；`onCreate` 在正常初始化后同样处理冷启动收到的回调 intent。
- `AccountController` 状态：
  - 未登录：显示 `accountLoggedOut` 说明 + 「用电视浏览器登录」/「粘贴回调链接」按钮；`loggingIn` 时隐藏按钮并显示“正在完成 Pixiv 登录…”，失败显示中文原因（授权被拒、授权码过期、无浏览器、网络失败、响应异常等）。
  - 已登录：`accountProfile` 显示头像（`ArtworkImageLoader` 加图片源回退）、昵称、`Pixiv ID · 高级会员(可选) · 当前标签描述`；`accountTabs` 用 `makeChip` 创建 公开收藏 / 私密收藏 / 关注新作；`accountGrid` 5 列 `ArtworkAdapter`，滚动到底自动加载 `next_url`；`accountStatus` 显示「标签 · 已加载 N 件 · 已全部加载」或错误。
  - 错误处理：未登录 / 过期 → 回未登录状态显示错误；已登录请求失败 → `accountError` 文案 + 重试按钮；空结果按标签给出不同中文提示（含全年龄过滤说明）；`onSettingsChanged` 应用 `onlySafe` 过滤并重绘、更新头像图片源。
  - MENU：已登录且页面可见时重新加载当前标签；退出登录：AlertDialog 确认，取消进行中的登录/加载协程，调用 `graph.account.logout()` 清 token 并 reset 页面。`onHidden` 不取消已发出的 OAuth 回调处理。
- `AppGraph` 新增 `accountStore = AccountStore(context)` 与 `account = PixivAccountClient(router, accountStore)`。

### 测试与边界

- `AccountClientTest`（6 项，Robolectric）：token response envelope 与用户字段解析、顶层 token payload / 非法 payload、PKCE URL 与 verifier / S256 校验、`pixiv://` / `pixiv-inner://` / 纯 code 提取、登录后 logout 清除 token、App API `illusts + next_url` 解析。
- `NetworkRouterAppRequestTest`（1 项，纯 JUnit 本地 `ServerSocket` HTTP echo）：验证 `appRequest` 的 POST 表单、Bearer、App-OS、User-Agent、`X-Client-Time`、`X-Client-Hash`、Content-Type、响应 contentType，以及 GET 不带 Authorization。
- 未在自动化中执行真实 OAuth 授权（需要用户本人的 Pixiv 账号授权，自动化不应代替用户）；实际登录回调与账号 API 需要用户电视上验证。v1.3.0 已于 2026-12-27 安装到电视（见 VERIFICATION §10），但真实登录仍未验证。

## 14. v1.4.0：渐进式原图与相邻页标准图预取

### 目标

保持「全屏查看时加载原图」开启时，不再等待大原图下载完才显示：先显示标准高清（large / master1200 级别），后台下载并解码原图后无感替换；原图失败仍保留标准高清。原图文件仍为最高画质，不改写 / 不降采样（解码后按 maxDimension=3600 保留原始比例；显示尺寸由 ImageView 适配）。

### ArtworkImageLoader

- `load(...)` 新增 `keepExisting: Boolean = false`（放在 `onResult` 之前，保持尾部 lambda 绑定到 `onResult` 不变）：
  - `keepExisting=false` 保持原有行为：先 `cancel(imageView)`、清空 `ImageView`、后台逐候选加载、成功 fade-in；失败回调 false。
  - `keepExisting=true`（原图渐进升级）：不清空已显示的标准图，也不改 alpha 为 0；只换 `tag_image_key` / `tag_image_job` 并后台加载。原图成功且内存解码完成后，`memory.put`、`alpha=targetAlpha`、`setImageBitmap(loaded)` 一次性替换；失败时回调 false，原标准图保持不动。
  - 内存 LRU 命中时仍直接设置（`keepExisting` 亦会触发 `ZoomImageView.setImageDrawable` 的 `post { fitToView() }`，因此升级完成时若正在放大，缩放会回到适合屏幕；已知限制）。
- 新增 `prefetch(urls, maxDimension = 2200)`：在 loader 的 IO scope 里下载首个可用候选到磁盘缓存并解码后写入内存 LRU；不绑定 ImageView、不改变当前画面、不影响当前 `tag_image_key`；如果某候选已在内存或磁盘缓存中，跳过下载；失败只记 `PixiImages` 日志。
- 原有 `loadBitmap`（磁盘缓存 → 网络 `router.getImage` → 解码 → 写缓存）、LRU、磁盘清理（240 files / 140MB）不变；`prefetch` 与正常 load 可能并发读盘 / 写不同 URL 文件，已有 `lock` 保护。

### ViewerActivity

- `loadPage(target, allowOriginal)`：
  1. 计算 `wantOriginal = allowOriginal && settings.loadOriginal && page.originalUrl 非空且 != regularUrl`。
  2. 始终先用 `ImageSourceResolver.pageUrls(page, original=false, mode)` 加载 **标准高清**，`maxDimension=2200`，多候选按图片源优先级回退。
  3. `viewerQuality`：需升级时初始显示「标准」；不需要时保持「封面 / 标准」；`viewerLoading` 在标准成功后立即隐藏，`onPageLoaded(token)` 置 `pageLoaded=true`、清缩放状态、记录历史、安排 chrome 自动隐藏。
  4. 标准成功后调用 `prefetchAdjacentStandard(target)`（仅当 pages.size>1；预取 `target-1` / `target+1` 的 `pageUrls(original=false)` 标准高清，maxDimension=2200），然后若 `wantOriginal` 调 `upgradeToOriginal(target, token)`。
  5. `upgradeToOriginal`：用 `ImageSourceResolver.pageUrls(page, original=true, mode)`（原图 URL；`pixiv.re` 优先时即 `i.pixiv.re/img-original/...`）调用 `graph.images.load(..., maxDimension=3600, fallbackUrls=..., keepExisting=true)`。成功且 token / index 仍匹配 → `viewerQuality.text="原图"`；失败保持「标准」，不转圈、不清空画面；旧 token（已翻页）忽略回调。
  6. 标准图源全部失败而 `wantOriginal` 为 true → `loadOriginalFallback` 再尝试一次原图 URL（`maxDimension=3600`）；成功 `onPageLoaded` 并预取相邻标准；失败 `onPageFailed`（显示错误与重试提示）。
  7. 非原图模式保持原有行为；`loadPage` 的 token / `loadGeneration` 仍使旧回调 / 任务失效；新页 load 会 `cancel(imageView)` 取消上一页原图任务。
- `ZoomImageView`、`ArtworkAdapter` 等未改；全屏本地历史记录时机改为标准图已显示（原图升级不重复记历史）。

### 质量与权衡

- 最终画质：原图成功时是 3600 像素解码上限的原图；原图失败 / 未完成时保留标准高清（约 1200px 等级），不会降为低质占位。
- 速度：标准图先显示，用户不用等原图；相邻页标准预取使翻页命中缓存；原图只在当前页按需下载，不预取相邻原图。
- 已知限制：升级到原图完成时若处于放大，会重新 fit；未实现按缩放级别按需请求原图；未做带宽拥塞自适应。

### 测试与状态

- v1.4.0 回归：`P:\gradlew.bat --no-daemon --offline --console=plain :app:testDebugUnitTest` → `BUILD SUCCESSFUL`，43 项测试 / 39 通过 / 0 失败 / 4 跳过（Live 与截图 opt-in 同上）。本轮没有为渐进式 UI 流程新增自动化用例；改动通过编译、既有回归与代码审查验证。首次编译失败因在 `onResult` 后加 `keepExisting` 导致尾部 lambda 绑定错误，调整参数顺序为 `keepExisting` 在 `onResult` 之前后编译通过。
- 按用户要求，本轮未对电视进行任何操作；v1.4.0 未安装（电视仍为 v1.3.0）。渐进式加载、预取、原图升级和翻页速度尚待后续真机验证。
