# Changelog

## 1.4.0 — 2027-01-01

- **渐进式原图加载**：开启「全屏查看时加载原图」时，预览页先加载并立即显示标准高清（large / master1200 级别），同时在后台下载当前页原图；原图下载并解码完成后直接替换画面，右上角标记由「标准」变为「原图」。原图失败则继续保留标准高清，不再白屏 / 转圈。
- `ArtworkImageLoader.load` 新增 `keepExisting` 参数：渐进升级时不清空 ImageView，先保留已显示的标准图；`ArtworkImageLoader.prefetch(urls, maxDimension)` 新增相邻页标准高清预取（写入内存 LRU 与磁盘缓存）。
- `ViewerActivity`：标准图加载成功 → `onPageLoaded` → 预取上一页 / 下一页标准图 → 后台 `upgradeToOriginal`；标准图源失败时会尝试一次原图；原图按图片镜像源优先级选择（`pixiv.re` 优先时走 `i.pixiv.re/img-original/...`）。未取消相邻页原图预取。
- 质量不降：最终显示的是原图文件；标准高清只是等待期间的预览。已知限制：原图完成升级时若正在放大，画面会重新适合屏幕。
- 版本号 `versionCode 6` / `versionName 1.4.0`。实现 / 测试 / 打包期间没有操作电视；2027-01-01 08:37:47 按用户“后台更新”指令通过 `adb install -r` 安装到电视（`versionCode=6`，`firstInstallTime` 保持、设置保留），未启动界面 / 未操作电视。渐进式原图尚未在电视上启用实测（「加载原图」仍为关闭）。

## 1.3.0 — 2026-12-27

- **Pixiv 账号登录**：侧栏新增「账号」页，使用 OAuth2 Authorization Code + PKCE；点击「用电视浏览器登录」交给电视浏览器打开 Pixiv 官方登录页，成功授权后由 `pixiv://account/login?code=…` / `pixiv-inner://...` 回调回到应用并换取 access / refresh token。支持浏览器未自动返回时粘贴回调链接。应用不接触 Pixiv 密码，令牌只保存在私有 SharedPreferences，支持自动刷新与退出清除。
- **查看自己账号的收藏与关注**：登录后显示头像、昵称、Pixiv ID；三个标签 **公开收藏 / 私密收藏 / 关注新作**（已关注画师的新作品，不是关注画师名单），5 列网格、自动翻页、MENU 刷新、全年龄过滤、空状态 / 错误重试。收藏 / 历史仍为本机片单，与账号数据独立。
- 新增 `NetworkRouter.appRequest`：App API / OAuth 的请求头（`Authorization: Bearer`、`App-OS`、`App-Version`、`X-Client-Time`、`X-Client-Hash` 等）、GET / 表单 POST、线路重试与代理回退；`AccountParser` 解析 token 与 App API 插画列表；`HibiParser.parseAppIllustPage` 复用 App API 插画对象映射。
- 新增 `AccountController` + `page_account.xml`、侧栏 `navAccount` 与 `ic_account`；Manifest 注册 `pixiv` / `pixiv-inner` 的 `account/login` 回调 intent-filter。新增 `AccountClientTest`（6 项 Robolectric/单元）与 `NetworkRouterAppRequestTest`（1 项本地 HTTP 验证 App API 请求头 / 表单）。
- 版本号提升为 `versionCode 5` / `versionName 1.3.0`，保持 PixiTV 发布密钥。2026-12-27 14:56 按用户指令安装到电视（`firstInstallTime` 保持、已导入线路保留）；真机确认「账号」页显示与点击登录后启动 Via 浏览器打开 Pixiv OAuth 登录地址，真实账号授权由用户完成。

## 1.2.0 — 2026-12-27

- **首页搜索支持电视系统键盘**：点击搜索框（或「电视键盘」按钮）打开应用内的系统输入法对话框；电视自带键盘或用户安装的输入法均可输入中文 / 日文 / 英文，按输入法搜索键、确定键或硬件回车直接开始搜索。原有应用内遥控器键盘保留并改名「应用键盘」，手机扫码输入保留。
- **节点订阅链接解析**：设置 → 节点订阅链接，输入 `https://` 订阅 URL，经当前网络线路拉取并解析 Base64 节点列表、VMess / VLESS / Trojan / Shadowsocks / SSR / Hysteria2 / TUIC / WireGuard 分享链接、Clash / Mihomo YAML 与节点 JSON。结果对话框显示格式、节点总数、协议统计和前 12 个节点；设置页保存订阅 URL 与节点 / 可用线路数量。
- **订阅中可直接使用的线路**：HTTP / HTTPS / SOCKS5 节点会被提取，可一键「导入可用线路」保存并启用「导入配置」（最多 8 条）。VMess / VLESS / Trojan / Shadowsocks 等隧道协议本轮只解析与展示，PixiTV 仍不会直接拨号它们（需继续使用 v2rayNG / Clash 等 VPN 应用）；后续可考虑接入 sing-box / Xray 内核。
- 代理配置纯文本解析额外支持 `https://host:port#名称` 形式。
- UI / 持久化：设置网络卡片新增「节点订阅链接」行；`TvImeInputDialog` 为搜索和订阅 URL 输入共用；`AppSettings` 新增订阅链接、节点数、可用线路数、最近解析时间字段。
- 新增 `SubscriptionParserTest`（5 项）与 `TvImeInputDialogTest`（2 项 Robolectric）；版本号提升为 `versionCode 4` / `versionName 1.2.0`，保持同一 PixiTV 发布密钥。2026-12-27 09:45 按用户指令“更新”通过 ADB 覆盖安装到电视，`firstInstallTime` 保持、设置保留；真机截图确认「节点订阅链接」新行与电视系统搜狗输入法键盘弹出（详见 `docs/VERIFICATION.md` §9）。

## 1.1.1 — 2026-12-26

- **HTTPS 正向代理支持**：新增 `ProxyKind.HTTPS` 与进程内 `HttpsProxyBridge`（仅绑定 127.0.0.1 的临时 TLS 隧道，使用系统 TLS 校验上游证书并转发 HTTP CONNECT）。`https://host:port`、JSON `type: https` / `http + tls: true`、Clash `type: https` 或 `type: http + tls: true` 均可使用。
- **FanVPN 配置兼容**：从本机 Edge FanVPN 1.6.3 扩展中提取其加密配置（6 条 HTTPS 代理节点，配置版本 71）；`ProxyConfigParser` 自动识别带 `flag` 的 `nodes[]` JSON 为 HTTPS 线路，提取出的 `fanvpn-config.json` 可直接通过 PixiTV「导入代理配置文件」导入（v1.1.1 起）。提取结果保留在仓库外的工作区 `_fanvpn_extracted` 目录，不进入 GitHub。
- 自定义代理输入现在也接受 `https://host:port`；导入预览会标出 HTTPS 线路；设置页提示文案同步更新。
- 新增 HTTPS 隧道真实联调用例：经 FanVPN 节点（`fan.596189.xyz:443`）读取 HibiAPI 排行 30 条成功，`LIVE HTTPS OK ... works=30 route=导入 「FanVPN live」HTTPS`。
- 版本号提升为 `versionCode 3` / `versionName 1.1.1`，保持同一 PixiTV 发布密钥；v1.0.0 / v1.1.0 正式签名版可直接覆盖升级。
- 测试：25 项常规单测 + 3 项 Live 联调 = 28 项通过；Robolectric 流程用例需显式开启（见验证记录）。

## 1.1.0 — 2026-12-26

- **导入代理配置文件**：设置 → 导入代理配置文件；支持纯文本 URI 列表、PixiTV/通用代理 JSON、Clash / Mihomo YAML 的 HTTP / SOCKS5 节点；预览后应用为「导入配置」，最多 8 条按文件顺序回退；对 VMess / VLESS / Trojan / Shadowsocks 等不支持的协议给出明确中文指引。
- **Pixiv 数据源镜像**：新增数据源选择（智能 / 官方网页 / HibiAPI 镜像）。「智能」在官方网络失败后自动回退 HibiAPI 公共镜像，并在 3 分钟内优先镜像；HibiAPI 排行 / 搜索 / 详情 / 分页解析与官方共用同一界面模型。
- **Pixiv 图片镜像源**：新增图片源选择（自动 / 官方 / pixiv.re / pixiv.nl / pixiv.cat）。列表缩略图、详情预览、全屏分页与原图均可按路径直通镜像回退；实测 i.pixiv.re / i.pixiv.nl 可直连。
- 新增 `examples/` 代理配置示例；设置页显示已导入线路数、数据源与图片源当前值；搜索总数未知时使用更准确的状态文案；镜像数据源的列表每页 30 条。
- 版本号提升为 `versionCode 2` / `versionName 1.1.0`，保持 PixiTV 专用发布密钥；v1.0.0 正式签名版可直接覆盖升级，早期演示签名版仍需先卸载。
- 新增 `HibiParserTest`、`ProxyConfigParserTest`、导入线路路由单测，以及经本地代理的真实官方接口和**无代理直连 HibiAPI / 图片镜像**联调。

## 1.0.0 — 2026-12-26

- 首个可运行版本：发现首页（Hero + 今日 / 本周 / 本月 / 新人四行片单）、四模式排行榜、热门标签与翻页搜索。
- 遥控器屏幕键盘、局域网手机扫码输入（中文 / 日文）、5 列作品画廊。
- 作品详情、本地收藏、本地历史（记录最后页码）、同作者作品行。
- 全屏鉴赏：适合屏幕 / 1.6× / 2.4× 缩放与方向键平移、多页翻页、原图优先与自动回退、3.2 秒自动隐藏信息。
- 网络层：智能 / 直连 / 本机 SOCKS5 10808 / 自定义 HTTP·SOCKS5；代理握手重试、线路回退、JSON 与图片双层缓存、离线旧缓存降级、连通性测试。
- 全年龄过滤默认开启、图片缓存清理、关于与免责声明、可选应用内网络诊断。
- 通过 13 项单测（含真实 Pixiv 联调）与 Robolectric 真实 Activity 全流程截图测试（12 张 1920×1080）。
- 正式交付构建改用 PixiTV 专用发布密钥（RSA 4096，`CN=PixiTV Release`），不再复用 MYKS 的本地演示密钥；曾装过演示签名包需卸载后重装。

### 已知限制

- 未实现 Pixiv 账号登录 / 账号写入 / 关注动态 / 评论 / Ugoira 动图 / 下载；收藏和历史是本机片单。
- 未在实体 Android TV 上验收；详见 `docs/VERIFICATION.md`。
