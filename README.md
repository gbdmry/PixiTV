<div align="center">
  <img src="docs/tv-banner.png" alt="PixiTV — 把喜欢的画，放大到客厅" width="640" />
  <h1>PixiTV</h1>
  <p><strong>为 Android TV 与电视盒子打造的第三方 Pixiv 大屏客户端</strong></p>
  <p>遥控器优先 · 电视键盘搜索 · Pixiv 账号登录 · 排行榜发现 · 大图鉴赏 1.6× / 2.4× 缩放 · 本地收藏与历史 · 可导入代理配置 / 节点订阅链接 · API / 图片镜像</p>
  <p>
    <img alt="Android TV 8.0+" src="https://img.shields.io/badge/Android%20TV-8.0%2B-0096FA" />
    <img alt="version 1.4.0" src="https://img.shields.io/badge/version-1.4.0-0096FA" />
    <img alt="MIT" src="https://img.shields.io/badge/license-MIT-0096FA" />
  </p>
  <p><a href="https://github.com/gbdmry/PixiTV/releases/latest"><strong>下载最新 Release</strong></a> · <a href="https://github.com/gbdmry/PixiTV">GitHub 源码</a></p>
</div>

> **非官方项目声明**：PixiTV 是独立开发的第三方客户端，与 pixiv 官方没有任何关联，也不代表其立场。项目仅供学习、技术交流与个人电视设备测试，不提供破解、去广告、付费内容绕过、R-18 绕过或账号写入能力。作品、作者名称与相关商标归原作者及权利人所有。

## PixiTV 是什么

PixiTV 把 Pixiv 的插画 / 漫画浏览做成了一张“客厅大屏片单”：左侧是遥控器导航，顶部是当日排行榜冠军的沉浸式 Hero，下面是像 B 站 TV 端一样可以直接左右滑动的作品队列；进入作品后先看大图与作者信息，再全屏鉴赏。

交互参考了 **BBLL / BBLLTV** 的左侧导航、大号焦点与“返回先回导航”的大屏约定，以及 **BT** 的客厅化内容优先布局。没有复用它们的闭源 / 公开二进制或美术素材；界面与品牌为 PixiTV 原创。

> AI 测试声明：代码、文案、品牌素材与测试均由 AI 生成，仅用于 AI 编程与产品能力的测试。它不是供长期使用的软件；请在下载或安装后 24 小时内删除本项目及相关文件。

## 功能

| 模块 | 已实现 |
| --- | --- |
| **发现** | 今日热榜第 1 名大图 Hero；今日热门 / 本周人气 / 本月精选 / 新人推荐四行横向 TV 卡片；支持 MENU 刷新与离线缓存标记 |
| **排行** | 日榜 / 周榜 / 月榜 / 新人榜；5 列竖屏画廊；自动翻页加载更多（`←` 返回筛选标签） |
| **搜索** | 热门标签一键搜索；点击搜索框唤起 **电视系统键盘（输入法）**，支持中文 / 日文；保留应用内遥控键盘（英文、数字、常见符号）；手机扫码输入；5 列结果网格与自动翻页 |
| **作品详情** | 大图预览、标题、作者、发布时间、统计、标签、简介；本地收藏；同作者作品横向片单（官方数据源来自详情响应内嵌摘要） |
| **全屏鉴赏** | 适合屏幕 / 1.6× / 2.4× 三档缩放；放大后方向键平移；多页作品左右翻页；信息自动隐藏；**渐进式原图**：先立即显示标准高清，后台下载当前页原图完成后无感替换（标记「标准」→「原图」）；预取相邻页标准高清；原图失败保留标准图 |
| **我的片单** | 收藏、历史全部保存在电视本地；历史记录最后看到的页码；可单独清空 |
| **Pixiv 账号** | 通过电视浏览器完成 OAuth2 PKCE 登录；查看自己账号的**公开收藏 / 私密收藏 / 关注画师的新作**（5 列网格 + 自动翻页）；显示头像与昵称；退出登录；令牌自动刷新并只保存在本机 |
| **代理配置导入** | 从电视文件选择器导入 `.json` / Clash YAML / `.txt` 中的 HTTP、HTTPS、SOCKS5 线路；识别 FanVPN 解密后的 `nodes` JSON；预览后应用为「导入配置」，最多 8 条按文件顺序回退 |
| **节点订阅链接** | 在设置中输入 `https://` 订阅链接并拉取解析：Base64 节点列表、分享链接（VMess / VLESS / Trojan / Shadowsocks / Hysteria2 等）、Clash YAML、节点 JSON；展示节点与协议统计；其中 HTTP / HTTPS / SOCKS5 可直接导入使用 |
| **Pixiv 镜像源** | **数据源**：官方网页接口 + HibiAPI 公共镜像（智能 / 官方 / HibiAPI 镜像）；**图片源**：i.pximg.net 官方 + i.pixiv.re / i.pixiv.nl / i.pixiv.cat 路径镜像，可自动回退或手动优先 |
| **设置** | 智能 / 直连 / 本机 SOCKS5 10808 / 自定义 / 导入配置；节点订阅链接；数据源与图片源选择；连通性测试；仅显示全年龄内容；优先加载原图；清除图片缓存；关于 |
| **网络韧性** | 代理握手抖动时自动重试；线路候选与镜像源回退；官方数据源失败后 3 分钟自动优先 HibiAPI 镜像；JSON 缓存与旧缓存降级；图片内存 LRU + 磁盘缓存 |

### 当前版本明确未做

- **账号写操作**：只读取自己账号的收藏与关注新作；不支持在 PixiTV 里关注 / 取消关注、添加 / 删除 Pixiv 收藏、评论、点赞或发布内容。侧栏的「收藏 / 历史」仍是**本机片单**，与账号里的「公开收藏 / 私密收藏」是两套独立数据。
- **R-18 内容**：默认只显示全年龄标记作品；即使关闭“仅显示全年龄”，也只展示 Pixiv 匿名网页接口愿意返回的结果，不做任何绕过。
- **Ugoira 动图播放**：动图与普通作品一样以封面静帧展示（详情里会标注“动图”）。
- **下载 / 导出 / 幻灯片自动轮播**：当前版本专注浏览与鉴赏。
- **内置 VPN 或翻墙节点**：PixiTV 只使用系统 VPN 或本机 / 局域网已有 HTTP / HTTPS / SOCKS5 代理，不携带任何节点、订阅或私钥配置；代理配置文件只在本机解析。
- **直接使用 VMess / VLESS / Trojan / Shadowsocks 等隧道协议联网**：节点订阅解析器可以**读取并展示**这些节点及其协议类型，但它们无法被 PixiTV 当前网络层直接拨号；只有订阅里的 HTTP / HTTPS / SOCKS5 线路可以导入并生效。要使用其它协议，请继续使用 v2rayNG、v2vpn 或 Clash 等 VPN 应用，再导入其本地 HTTP / SOCKS5 端口。

## 代理配置文件导入

在电视上打开 **设置 → 导入代理配置文件**，用系统文件选择器选择一个文件。支持三种格式，示例文件见 [examples](examples/)：

| 格式 | 示例 | 说明 |
| --- | --- | --- |
| 纯文本 | [proxies.txt](examples/proxies.txt) | 每行 `socks5://host:port`、`socks5h://...`、`http://host:port`、`https://host:port` 或 `host:port`；支持 `名称 \| 地址` 与 `地址 # 名称`，`#` 开头为注释 |
| PixiTV / 通用 JSON | [pixitv-proxy.json](examples/pixitv-proxy.json) | `{"proxies":[{"name":"...","type":"socks5","host":"...","port":10808}]}`；也识别常见 `servers` / `endpoints` / `outbounds` 列表 |
| Clash / Mihomo YAML | [clash-socks5.yaml](examples/clash-socks5.yaml) | 解析 `proxies:` 中 `type: socks5` / `socks` / `http` / `https`（以及 `type: http` + `tls: true`）的节点；其他协议会被跳过并提示 |
| FanVPN 配置（解密后） | [fanvpn-style.json](examples/fanvpn-style.json) | 含 `version / updated / nodes[]`，每条有 `name / flag / server / port`、没有 `type`；自动按 **HTTPS 正向代理**识别。示例为占位地址 |

导入后的行为：

- 预览对话框会列出识别到的线路、跳过原因与条数；确认后保存到本机并自动切为 **智能 / 直连 / 本机 10808 / 自定义 / 导入配置** 中的「导入配置」。
- 最多保留 **8 条** 并去重；按文件顺序尝试，前一条不可用时自动试下一条，每条代理的内部握手重试规则与其他代理模式相同。
- 支持明文 HTTP 正向代理、HTTPS 正向代理（TLS 到代理本身，例如 FanVPN 节点）与 SOCKS5。**VMess、VLESS、Trojan、Shadowsocks、WireGuard 等不会运行**；若文件里只有这类节点，会提示先在 v2rayNG / Clash 等应用里启动 VPN，或导入这些应用提供的本地 HTTP/SOCKS 端口。
- HTTPS 代理的实现在应用内起一个仅绑定 `127.0.0.1` 的临时 TLS 隧道桥（不开放局域网端口、不修改系统代理），用系统 TLS 校验上游证书后再转发 `CONNECT`；不保存代理账号凭据，也不需要 Root。
- 需要用户名 / 密码的线路会被跳过（当前协议实现不带代理认证）。
- 文件最大 256K 字符（原始文件 1 MB 上限）；读取和解析完全在电视本地完成，不上传文件内容。
- 示例文件里的地址是占位示例，请换成你自己的代理。

## 节点订阅链接解析

打开 **设置 → 节点订阅链接**，点击后用 **电视键盘 / 输入法** 粘贴或输入 `https://` 开头的订阅链接，再点「获取并解析」。PixiTV 会用当前网络线路拉取订阅内容，在本机解析并显示：

- 可识别的订阅格式：**Base64 编码的节点链接列表**、明文分享链接（每行一个）、**Clash / Mihomo YAML**（`proxies:` 列表）、节点 JSON（`proxies` / `servers` / `nodes` / `outbounds` / `endpoints`）
- 可解析的分享链接：`vmess://`、`vless://`、`trojan://`、`ss://`、`ssr://`、`hysteria://`、`hysteria2://` / `hy2://`、`tuic://`、`wireguard://` / `wg://`，以及 HTTP / HTTPS / SOCKS5 节点
- 解析结果对话框显示格式、节点数量、各协议数量与最多前 12 个节点列表；设置页会保存上次链接及“节点数 · 可用数”

**重要边界**：解析 ≠ 可以直接联网。PixiTV 的网络层目前只直接支持 **HTTP / HTTPS / SOCKS5** 代理；订阅里的这些线路会在解析后通过「导入可用线路」按钮保存并启用为「导入配置」（最多 8 条）。VMess / VLESS / Trojan / Shadowsocks / Hysteria2 / TUIC / WireGuard 等隧道协议目前只解析和展示，不能直接用于 PixiTV 浏览；要使用它们，请继续使用 v2rayNG / Clash 等 VPN 应用，或希望后续接入 sing-box / Xray 类代理内核的话再扩展。

订阅 URL 需要是 `https://`；为避免中间人篡改，应用不接受 `http://` 订阅链接。订阅链接只保存在本机设置；拉取时使用当前代理 / 数据源线路，不使用 PixiTV 账号，也不会上传到 GitHub。订阅内容最多 512K 字符、最多展示 300 个节点；重复节点会去重。`Base64` 支持 URL-safe 与无填充格式、UTF-8 中文节点名。

> 失败时先确认链接在浏览器能打开且未过期（部分“机场”订阅需要已启用的 Token）。如果当前网络代理本身不可用，获取订阅也会失败；可在 **设置 → 网络代理** 临时切换为「直连」或用系统 VPN 后再试。

## Pixiv 账号登录（收藏与关注）

侧栏新增 **账号** 页。登录后可查看自己 Pixiv 账号的：

| 标签 | 数据来源 | 说明 |
| --- | --- | --- |
| 公开收藏 | App API `/v1/user/bookmarks/illust?restrict=public` | 自己账号公开的收藏作品 |
| 私密收藏 | 同接口 `restrict=private` | 只有账号本人可见的私密收藏 |
| 关注新作 | `/v2/illust/follow?restrict=public` | 已关注画师发布的新作品（不是关注画师名单） |

### 登录步骤

1. 侧栏进入 **账号**，点 **「用电视浏览器登录」**。
2. 应用用 OAuth2 Authorization Code + PKCE 打开 `app-api.pixiv.net/web/v1/login?...`，交给电视上的浏览器（电视已装有 Via、飞视等浏览器）。
3. 在 **Pixiv 官方登录页面** 输入账号 / 密码或使用其登录方式完成授权。PixiTV 不会看到或保存你的 Pixiv 密码。
4. 授权成功后 Pixiv 会跳转 `pixiv://account/login?code=…`；PixiTV 已注册这个回调链接，浏览器会把授权码交回应用，应用再用 PKCE verifier 换取 access / refresh token。
5. 如果浏览器没有自动返回：登录后浏览器地址栏里通常仍保留以 `pixiv://` 开头的回调链接；回到 **账号** 页点 **「粘贴回调链接」**，用电视键盘粘贴完整链接即可完成登录。

登录成功后，头像、昵称和 Pixiv ID 会显示在账号页；点击 MENU 可强制刷新当前标签，滚到底自动加载下一页；点 **退出登录** 会清除本机令牌并回到未登录状态。

### 说明与限制

- **只读**：PixiTV 只拉取自己的收藏与关注新作，不会在 Pixiv 上添加 / 删除收藏或关注、不评论、不点赞。
- **官方域名依赖**：账号 API 走 `app-api.pixiv.net` 与 `oauth.secure.pixiv.net`，**不能使用 HibiAPI 网页镜像**；电视的网络代理 / VPN 必须能访问这些域名。登录与账号页面都会使用「设置 → 网络代理」当前线路。
- **令牌**：access / refresh token 只保存在应用私有的 `pixitv_account` SharedPreferences（`allowBackup=false`）；不打印到日志、不导出到源码归档、不上传 GitHub。access token 过期时自动用 refresh token 刷新；刷新失败会清除登录并提示重新登录。
- **非官方客户端**：使用 Pixiv Android 客户端的公开 OAuth 参数与 App API（社区广泛使用的第三方登录方式），不代表 Pixiv 官方授权；接口可能变化、限流或收回访问，请自行评估账号风险，仅用于个人设备测试。
- **公开 / 私密收藏与本地收藏**：侧栏「收藏」页仍只显示这台电视上的本机片单；账号页的三个标签来自 Pixiv 账号，互相独立。
- 全年龄过滤同样作用于账号页：默认只显示 `x_restrict == 0` 的作品；过滤掉后会显示空状态提示。

## Pixiv 镜像源

**设置 → 网络连接 → Pixiv 数据源** 和 **设置 → 浏览偏好 → Pixiv 图片镜像源** 可自由切换：

| 类别 | 可用源 | 行为 |
| --- | --- | --- |
| 数据源 | 官方网页接口 / **HibiAPI 公共镜像** (`hibiapi.getloli.com`) | `智能`：先官方，网络类失败后自动切 HibiAPI，并在 3 分钟内优先镜像；`官方网页` 只用官方；`HibiAPI 镜像` 优先镜像、失败回退官方 |
| 图片源 | 官方 `i.pximg.net` + 镜像 `i.pixiv.re` / `i.pixiv.nl` / `i.pixiv.cat` | `自动`：官方优先，失败后按 re → nl → cat 回退；也可固定优先任一镜像，失败仍会回退其它源 |

- HibiAPI 路径为 `/api/pixiv/rank`、`/api/pixiv/search`、`/api/pixiv/illust`，返回 App API 结构；PixiTV 解析为同一套作品 / 详情 / 分页模型，不发送任何登录 Cookie 或 Token。
- 图片镜像为**路径直通**：把 `https://i.pximg.net/...` 的主机替换为 `i.pixiv.re` / `i.pixiv.nl` / `i.pixiv.cat`，保留裁剪参数与 `img-master` / `img-original` 路径，因此列表缩略图仍然轻量，全屏原图仍然可用。
- 2026-12-26 实测：`i.pixiv.re`、`i.pixiv.nl` 可在无代理时直连；`i.pixiv.cat` 直连超时但经代理可用，故排在自动回退末尾。HibiAPI 公共实例可在无代理时直连返回排行、搜索、详情。
- **镜像数据源的限制**：HibiAPI 的搜索不返回总数（界面显示“已加载 N 件”而不是“找到约 N 件”），不内嵌同作者作品列表（详情页在镜像数据源下同作者行为空）；列表每页 30 条（官方为 50 / 60），自动翻页仍然可用。
- 公共镜像是第三方免费服务，可能限流、超时或下线；数据默认仅从本机直接发往所选的 Pixiv / HibiAPI 域名或你的代理，不经过作者的中转服务器。请勿通过公共镜像提交账号凭据。正式、稳定使用仍建议官方接口 + 可信代理。

## 渐进式原图加载（v1.4.0）

在 **设置 → 浏览偏好 → 全屏查看时加载原图** 保持开启时，全屏鉴赏现在不再等原图下载完才显示：

1. 当前页先加载并立即显示**标准高清**（Pixiv 的 large / master1200 级别）；右上角标记为 **「标准」**，加载转圈立即结束，可以马上翻页、放大、平移。
2. 同时在后台下载当前页的**原图**（原图 URL 按图片镜像源的优先级选取，例如 `pixiv.re` 时优先 `i.pixiv.re/img-original/...`）；下载并解码完成后直接把当前画面升级为原图，右上角标记变为 **「原图」**。
3. 原图下载失败 / 太慢时，**继续保留已经显示的标准高清**，标记保持「标准」，不会转圈或白屏；标准高清也失败时会再尝试一次原图。
4. 当前页出现后，后台预取 **相邻上一页 / 下一页的标准高清**（不是原图）到磁盘与内存缓存；翻页时先命中标准图，随后只给当前页按需补原图，不会提前下载相邻页的大原图。
5. 翻页 / 退出会取消上一页未完成的标准图与原图任务；图片内存 LRU 与磁盘缓存（最多 240 个文件 / 约 140 MB）继续有效。

**质量不降**：最终显示的仍是原图文件；标准高清只是等待期间的预览。注意：原图升级完成时如果已经在放大状态，画面会重新适合屏幕（当前实现的限制）。此功能已随 v1.4.0 安装到电视，但电视的「加载原图」仍为关闭，**尚未在电视上实际启用 / 实测**；实际速度也取决于所选图片镜像与 Hiddify 节点到图片源的带宽。

建议搭配：Hiddify 节点可访问时，网络代理 **直连**、数据源 **HibiAPI 镜像**、图片源 **pixiv.re**；如果原图仍然很慢，说明当前节点到 `i.pixiv.re` 的带宽有限（延迟低 ≠ 下载快），可以换节点或临时关闭「加载原图」。

## 界面预览

以下图片由 Robolectric 原生图形管线驱动**真实 Activity + 真实 Pixiv 公共接口**渲染，尺寸 1920×1080，生成于 2026-12-26。时间、榜单与作品以 Pixiv 当时返回为准。

| 发现（首页） | 排行榜 |
| --- | --- |
| [![发现首页](docs/screenshots/home-live.png)](docs/screenshots/home-live.png) | [![排行榜](docs/screenshots/ranking-live.png)](docs/screenshots/ranking-live.png) |

| 搜索与热门标签 | 作品详情 |
| --- | --- |
| [![搜索结果](docs/screenshots/search-results-live.png)](docs/screenshots/search-results-live.png) | [![作品详情](docs/screenshots/detail-live.png)](docs/screenshots/detail-live.png) |

| 全屏鉴赏 | 1.6× 放大与平移提示 |
| --- | --- |
| [![全屏鉴赏](docs/screenshots/viewer-live.png)](docs/screenshots/viewer-live.png) | [![全屏放大](docs/screenshots/viewer-zoom-live.png)](docs/screenshots/viewer-zoom-live.png) |

| 设置 | 本地收藏 |
| --- | --- |
| [![设置](docs/screenshots/settings-live.png)](docs/screenshots/settings-live.png) | [![本地收藏](docs/screenshots/favorites-live.png)](docs/screenshots/favorites-live.png) |

> Robolectric 截图没有真实电视窗口焦点，因此截图里只有测试主动聚焦的焦点环；在电视上由方向键正常移动焦点。

### 真机安装验证

**v1.0.0** 曾通过无线 ADB 安装到用户电视（ADB 识别为 `Toshiba_TV`，Android 11 / SDK 30，1920×1080），应用冷启动成功，实测遥控器方向键 / OK 能移动焦点并打开「设置 → 网络代理」弹窗；未发现应用崩溃。真机截图见 [tv-real-device.png](docs/screenshots/tv-real-device.png)。

**v1.1.1 已于 2026-12-26 20:27 按用户指令覆盖安装到同一台电视**：`adb install -r` 成功，`versionCode=3` / `versionName=1.1.1`；`firstInstallTime` 保持 18:15:16，说明是原地升级、本地数据保留；冷启动 TotalTime 1188ms，未发现崩溃。真机截图见 [tv-v1.1.1.png](docs/screenshots/tv-v1.1.1.png)，已显示 v1.1.1 设置页与新增选项。真机侧未覆盖：通过电视文件选择器实际导入文件、用 FanVPN 节点连接、Pixiv 内容加载。

**v1.2.0 已于 2026-12-27 09:45 按用户指令更新到电视**（电视 IP 已从 192.168.10.5 变为 192.168.10.8）：`adb install -r` 返回 Success，`versionCode=4` / `versionName=1.2.0`，`firstInstallTime` 保持 18:15:16（本地设置与已导入的 6 条线路保留），冷启动 TotalTime 996ms，无崩溃。真机截图：[tv-v1.2.0-searchpage.png](docs/screenshots/tv-v1.2.0-searchpage.png) 显示「用电视键盘搜索」对话框与电视默认的搜狗 TV 输入法键盘；[tv-v1.2.0-settings.png](docs/screenshots/tv-v1.2.0-settings.png) 显示 v1.2.0 设置页新增的「节点订阅链接」行。真机已验证系统输入法键盘会弹出；完整遥控器选词 / 提交与订阅 URL 实际拉取尚未在电视上逐项验证。

**v1.3.0 已于 2026-12-27 14:56 按用户指令安装到电视**（`192.168.10.8:5555`，`Toshiba_TV`）：`adb install -r` 成功，`versionCode=5` / `versionName=1.3.0`，`firstInstallTime` 保持 2026-12-26 18:15:16（本机设置与已导入线路保留），冷启动 TotalTime 1452ms。真机截图：[tv-v1.3.0-account.png](docs/screenshots/tv-v1.3.0-account.png) 显示 v1.3.0 侧栏「账号」页、登录说明与「用电视浏览器登录 / 粘贴回调链接」按钮。实测点击登录按钮后，系统启动了 `mark.via` 打开 `https://app-api.pixiv.net/...` 登录地址（Android ActivityTaskManager 日志见 `docs/verification/tv-login-browser-launch.txt`）；没有代替用户输入 Pixiv 账号密码，真实授权与登录后收藏 / 关注加载待用户本人完成。

**v1.4.0 已于 2027-01-01 08:37:47 按用户“后台更新”指令安装到电视**（电视当时在 `192.168.10.6:5555`，`Toshiba_TV`）：`adb install -r` 成功，`versionCode=6` / `versionName=1.4.0`，`firstInstallTime` 保持 2026-12-26 18:15:16，原有设置与线路保留；本次只做后台安装，**没有启动应用、没有操作电视界面**（前台保持为安装前用户正在看的应用）。由于「全屏查看时加载原图」仍为关闭，渐进式原图 / 预取尚未在电视上实际验证，待之后打开实测。

## 网络：直连、v2rayNG 与自定义代理

Pixiv 在中国大陆通常无法直连。开发与验证时，本机已安装的 **v2rayN** 正在提供 `127.0.0.1:10808` 本地 SOCKS/HTTP 入口，我通过它完成了真实排行榜、搜索、详情、分页与图片下载验证（见 [验证记录](docs/VERIFICATION.md)）；过程中 v2rayN 线路偶尔出现 TLS 握手失败，PixiTV 的网络层对此做了自动重试。用户提到的 **FanVPN 浏览器扩展**无需使用；若以后 v2rayN 不可用，可用它作为电脑浏览器侧的备用入口，但它不是 Android TV 的 `VpnService`，不能替代电视端网络。

电视上有三种常见用法：

1. **v2rayNG / Clash / FanVPN 等以 Android VPN 模式运行**：保持 PixiTV 的「网络代理」为 **智能** 或 **直连**。系统 VPN 在 IP 层接管流量，应用内无需再填 SOCKS 地址。
2. **v2rayNG 提供本机 SOCKS 端口**：默认端口 `10808`。PixiTV 的 **智能** 会探测 `127.0.0.1:10808` 并在可用时优先走它，否则直连；也可以手动选 **本机 10808**。
3. **代理跑在电脑或路由器上**：在电脑端代理软件里开启“允许局域网连接”（v2rayN 的 Allow LAN），在 PixiTV 选择 **自定义**，填 `socks5://电脑局域网IP:10808` 或 `http://电脑局域网IP:7890`。也可以把电脑与电视用 ADB 端口反向映射（`adb reverse tcp:10808 tcp:10808`）后直接使用本机 10808。

一个 10 秒自检：进入 **设置 → 测试 Pixiv 连通性**。结果会显示是否成功、实际线路与耗时，而不是只读缓存。

> **智能模式的小提醒**：如果电视上恰有别的应用占用 10808 但并非可用代理，PixiTV 会先通过它尝试，再回退直连；可在设置里明确选择「直连」或「自定义」。自定义代理不接受带用户名密码的地址，以免凭据明文进入应用偏好；需要认证的代理请使用系统 VPN 模式。

## 安装

系统要求：**Android 8.0+（API 26+）**、横屏；支持 Android TV、电视盒子、带遥控器的智能电视，也可用鼠标 / 手指导航。

1. 从 [GitHub Releases](https://github.com/gbdmry/PixiTV/releases/latest) 下载发布包 `PixiTV-v1.4.0.apk`，复制到 U 盘后在电视文件管理器安装；或
2. `adb connect <电视IP>:5555` 后执行 `adb install -r PixiTV-v1.4.0.apk`。

首次启动请在电视上允许“安装未知来源应用”。当前发布 APK 使用 **PixiTV 专用发布密钥**签名（RSA 4096，证书 `CN=PixiTV Release`），不再与 MYKS 共用演示密钥。已经装有 v1.0.0 至 v1.3.0 正式签名版的设备可以直接覆盖安装 v1.4.0（同一密钥、versionCode 6，数据保留）；如果你此前安装过早期演示签名包，需要先卸载旧包再安装本包（Android 不允许不同签名的同名包覆盖安装，本机收藏与历史会被清除）。详见 [发布说明](docs/RELEASING.md)。

## 遥控器操作

| 位置 | 按键 | 行为 |
| --- | --- | --- |
| 全局 / 侧栏 | 方向键、OK | 在发现 / 排行 / 搜索 / 收藏 / 历史 / 设置间切换 |
| 内容区 | 返回 | 先把焦点收回到当前选中的侧栏项；已在侧栏时第一次提示“再按一次返回键退出”，2 秒内再按退出 |
| 首页 | 方向键、OK | Hero 与四行片单切换；OK 打开作品详情；行尾“查看全部”进入对应榜单 |
| 首页 / 榜单 / 搜索结果 | MENU 或设置键 | 强制刷新当前页（重新请求 Pixiv，不读取新鲜缓存） |
| 应用键盘 | OK | 打开应用内的遥控器屏幕键盘；字母数字直接输入，「搜索」开始检索，「删除 / 清空 / 关闭」按需操作 |
| 搜索框 / 电视键盘 | OK | 点击搜索框或「电视键盘」按钮，弹出电视当前输入法（中文 / 日文 / 英文均可）；按输入法上的搜索键或回车直接搜索 |
| 应用键盘 | OK | 不启用系统输入法时，使用原有的应用内遥控器键盘（英文、数字、常见符号） |
| 搜索页 | 手机输入 | 打开局域网二维码面板；手机扫码后输入中文 / 日文关键词，发送即搜索；返回键关闭面板 |
| 作品详情 | 方向键、OK | 开始鉴赏 / 收藏 / 跳到同作者作品；返回退出详情 |
| 全屏鉴赏 | 左右（未放大时） | 上一页 / 下一页（多页作品）；MEDIA_NEXT / PAGE_DOWN 也可翻页 |
| 全屏鉴赏 | OK | 适合屏幕 → 1.6× → 2.4× → 适合屏幕循环 |
| 全屏鉴赏 | 方向键（放大后） | 平移画面，边界受约束 |
| 全屏鉴赏 | 上下 / MENU | 显示 / 隐藏标题、页码与操作提示；放大时保持显示 |
| 全屏鉴赏 | 返回 | 放大状态先还原适合屏幕；适合屏幕时退出 |
| 账号 | 方向键、OK | 侧栏进入账号页；登录后切换公开收藏 / 私密收藏 / 关注新作，MENU 刷新当前标签，滚到底自动翻页；退出登录清除本机令牌 |

左上角 / 底部提示会随状态变化（加载中、未放大、放大、加载失败）。

## 从源码构建

环境要求：**JDK 21**、Android SDK Platform **36**、Build-Tools **35.0.0**（或 37）、AndroidX 依赖可从 Maven 获取。工程带 Gradle Wrapper 8.13 与 AGP 8.13.2。

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-21'
$env:ANDROID_HOME = 'C:\path\to\Android\Sdk'
.\gradlew.bat --no-daemon :app:assembleRelease
.\gradlew.bat --no-daemon :app:testDebugUnitTest
```

输出：

- `app/build/outputs/apk/release/app-release.apk`
- 如需调试构建：`.\gradlew.bat :app:assembleDebug`

工程依赖大部分已在本机 Gradle 缓存中，可加 `--offline`；全新机器首次构建需联网拉取依赖。

### 测试与 Robolectric 截图

- 普通单测：`.\gradlew.bat :app:testDebugUnitTest`（默认可离线运行；真实网络用例会自动跳过）。v1.4.0 保持 **39 项常规单测**：v1.3.0 的账号 / App API / 代理导入 / 订阅解析 / 图片源 / TV 键盘用例继续通过；本轮渐进式原图与相邻页预取是图片加载流程改动，未新增自动化用例，需之后在电视上实测交互与速度。
- 真实接口联调：设置环境变量 `PIXITV_LIVE_TEST=1` 后运行测试，共 **3 项**：① 通过本机 `127.0.0.1:10808` 的 v2rayN 访问真实官方 Pixiv 排行 / 搜索 / 详情 / 分页 / 图片；② **无代理直连** HibiAPI 排行 / 搜索 / 详情 / 分页 / 诊断 + `i.pixiv.re` 图片镜像，并验证 AUTO 官方失败时回退镜像；③ 通过 HTTPS 本地 TLS 隧道访问 FanVPN 节点代理 HibiAPI（需额外设置 `PIXITV_LIVE_HTTPS_PROXY=host:port`，未设置时该用例跳过）。v1.1.1 曾以真实网络运行通过（3 项 Live，见验证记录 §8）；v1.3.0 最终回归以不依赖真实网络的测试为准：**39 项常规单测全部通过，3 项 Live + 1 项 Robolectric 全流程截图用例按开关跳过**。真实 OAuth 登录需要用户本人在 Pixiv 官方页面授权，自动化未代替执行。
- 全流程截图：设置 `PIXITV_SCREENSHOT=1`、`PIXITV_TEST_PROXY=127.0.0.1:10808`，运行 `:app:testDebugUnitTest --tests com.pixitv.tv.MainActivityRenderTest`。测试会依次打开首页、榜单、搜索、设置、收藏、详情与全屏鉴赏，并把 1920×1080 截图写到 `docs/screenshots/`。v1.4.0 的渐进式原图 / 预取尚未重新跑该流程或真机验证。

**Windows 中文路径提示**：Java 21 在 Windows 下可能按本地编码读取 Gradle 的测试 `@argfile`，导致项目路径包含中文时单测报 `ClassNotFoundException`。可将项目映射到纯 ASCII 盘符后运行测试：

```powershell
subst P: "D:\DSH工作区\DS web\PixiTV"
P:\gradlew.bat --no-daemon --offline :app:testDebugUnitTest
```

编译 APK 本身不受影响。

### 签名与 Release

`app/build.gradle.kts` 从项目根目录的 `keystore.properties` 读取签名（字段：`storeFile`、`storePassword`、`keyAlias`、`keyPassword`）。当前密钥文件为 `pixitv-release.jks`（别名 `pixitv`，证书主题 `CN=PixiTV Release, OU=Android TV, O=PixiTV, C=CN`，SHA-256 指纹 `5E:11:F5:C8:F0:C9:61:F9:BD:B9:CB:F0:34:17:EA:EA:37:E8:F4:F4:DE:05:D4:DA:D0:15:42:C1:6F:CA:59:88`，有效期至 2054-05-13）。

**这个密钥是本机私密文件，不纳入 Git 或源码归档。** 同一目录外的 `..\_pixitv_release_key_backup` 有一份备份；请再离线保存一份，并牢记：后续每个可覆盖升级的 PixiTV 版本都必须使用同一把私钥签名。若丢失密钥，已安装用户将无法直接覆盖升级。详见 [发布说明](docs/RELEASING.md)。

## 工程结构

```
PixiTV/
├── app/src/main/java/com/pixitv/tv/
│   ├── MainActivity.kt          # 侧栏、页面切换、统一返回 / MENU 语义
│   ├── HomeController.kt        # Hero + 四行横向片单
│   ├── RankingController.kt     # 模式标签 + 5 列排行网格 + 翻页
│   ├── SearchController.kt      # 热门标签、电视键盘 / 应用键盘、手机二维码、搜索翻页
│   ├── AccountController.kt     # Pixiv 登录、公开 / 私密收藏、关注新作、账号页
│   ├── DetailActivity.kt        # 作品详情与同作者片单
│   ├── ViewerActivity.kt        # 全屏鉴赏与遥控器键位
│   ├── SettingsController.kt    # 代理、订阅链接解析、过滤、原图、清缓存、连通性测试
│   ├── LibraryController.kt     # 本地收藏 / 历史
│   ├── PhoneSearch.kt           # 局域网一次性二维码输入服务
│   ├── TvKeyboardDialog.kt      # 遥控器屏幕键盘
│   ├── TvImeInputDialog.kt      # 电视系统输入法输入对话框
│   ├── data/                    # 模型、PixivParser、HibiParser、ProxyConfigParser、SubscriptionParser、PixivApi、PixivAccountClient、AccountStore、缓存、设置、LibraryStore
│   ├── network/                 # NetworkRouter（线路、重试、SOCKS/HTTP/HTTPS 代理、App API 请求）、HttpsProxyBridge（本地 TLS 隧道）
│   ├── image/                   # ArtworkImageLoader（多源回退 + LRU/磁盘缓存）、ImageSourceResolver
│   └── ui/                      # 卡片 Adapter、ZoomImageView、通用 UI 工具
├── examples/                    # 代理配置示例：TXT / JSON / Clash YAML
├── app/src/test/                # 解析 / 代理 / 本地库单测 + Live 联调 + Robolectric 流程
├── docs/                        # 截图、架构、参考与验证记录
├── scripts/generate_brand_assets.py
├── dist/                        # 发布 APK、源码归档、校验和与更新内容
└── README.md
```

技术栈：**Kotlin 2.3.10、AGP 8.13.2、AndroidX（Activity / Lifecycle / RecyclerView / Core）、OkHttp 4.12、kotlinx.serialization 1.7、kotlinx.coroutines 1.9、ZXing core 3.5.4**。没有自建业务服务器，也没有统计 / 广告 SDK。

## 数据来源与边界

- 官方数据源来自 Pixiv 公开网页接口：`ranking.php?...&format=json`、`ajax/search/artworks/...`、`ajax/illust/{id}`、`ajax/illust/{id}/pages`；官方图片来自 `i.pximg.net`，请求携带正常 `Referer: https://www.pixiv.net/`。
- 可选镜像数据源为第三方 **HibiAPI 公共实例** (`https://hibiapi.getloli.com/api/pixiv/...`)；图片镜像为 `i.pixiv.re` / `i.pixiv.nl` / `i.pixiv.cat`。它们只在用户选择的镜像模式 / 回退路径中使用，不代表 Pixiv 官方或本项目对所有镜像的可用性承诺。
- 不发送登录 Cookie、不生成私有签名、不使用账号令牌；请求失败时的中文提示与重试入口均不尝试绕过验证码 / 风险控制。
- 公共接口并非稳定 API，字段或可用性可能变化；当前解析器对缺失的可选字段做了容错。
- 搜索仅提供 **最新** 排序：官方匿名访问传入 `order=popular_d` 时返回与最新相同，故不把无效的“热门排序”做成按钮。
- 排行榜当前公开模式为 **daily / weekly / monthly / rookie**；更早的 `day_male` 等旧模式已不可用，因此只展示可用的四个。

更详细的结构、数据流、边界与验证范围见 [架构说明](docs/ARCHITECTURE.md)、[参考记录](docs/REFERENCES.md)、[验证记录](docs/VERIFICATION.md)。

## License

[MIT](LICENSE) © 2026 PixiTV contributors。第三方依赖及许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
