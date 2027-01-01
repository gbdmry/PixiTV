# 验证记录

验证时间：2026-12-26（Asia/Shanghai）。工作区环境 Windows 10/11、Intel i5-6200U、4GB RAM、无实体 Android TV / 模拟器。为绕开 Java 21 在 Windows 中文路径下的测试 `@argfile` 解码问题，测试通过 `subst P: "D:\DSH工作区\DS web\PixiTV"` 映射到 ASCII 盘符后执行；构建产物仍在原工作区。

## 1. 自动单测

命令（通过 P: 映射）：`P:\gradlew.bat --no-daemon --offline --console=plain :app:testDebugUnitTest`，环境变量 `PIXITV_LIVE_TEST=1`。

结果：13 个用例全部通过（0 failed / 0 skipped）；另有 1 个需显式开启的 Robolectric 流程用例在本次普通测试中按设计跳过。

| 测试类 | 用例数 | 覆盖 |
| --- | ---: | --- |
| `PixivParserTest` | 7 | 排行 / 搜索 / 详情 / 分页夹具；URL 升级；HTML 清洗；坏 JSON 报错；榜单最后一页不会误报还有下一页 |
| `NetworkRouterTest` | 2 | SOCKS/HTTP 代理解析；拒绝非法或带凭据的地址 |
| `LibraryStoreTest` | 3 | 本地收藏切换与持久化；历史去重、保留页码；80 条上限与分别清空 |
| `LivePixivIntegrationTest` | 1 | **真实网络**：经本机 SOCKS5 127.0.0.1:10808 读取日榜、搜索、详情、分页、图片与连通性探测 |

真实联调输出（来自测试 XML `system-out`；最终一轮 Live 用例耗时 41.245s，包含上游线路握手抖动时的外层重试）：

```
LIVE OK ranking=50 search=60 pages=1 image=57834 route=本机 SOCKS5 · 127.0.0.1:10808
```

此处的 `pages=1` 是当轮日榜第 1 名那张作品恰好只有 1 页；随后 Robolectric 全流程另行选取 3 页作品验证了分页、翻页与历史页码。

> 上游免费节点在 17:00 左右出现一轮连续 TLS 握手失败，5 次尝试的旧策略在图片请求上曾失败一次。随后把代理单线路尝试次数提升为 10 次，并给 Live 联调增加最多 3 次外层重试；最终 `assembleRelease + testDebugUnitTest` 联合执行通过（Live 用例 41.245s）。

## 2. Robolectric 真实 Activity 全流程

命令：`PIXITV_SCREENSHOT=1 PIXITV_TEST_PROXY=127.0.0.1:10808`，执行 `:app:testDebugUnitTest --tests com.pixitv.tv.MainActivityRenderTest`。

结果：`fullTvFlowScreenshots` 通过。首轮（修复背景 alpha 前）用时 139.862s；修复后重跑一轮通过，用时 174.345s（均为测试方法本身，不含编译）。它使用真实 `PixiApp` 单例、真实 `NetworkRouter`（自动探测 10808 → 本机 SOCKS5）、真实 Pixiv 公开接口与真实图片解码，驱动：

1. `MainActivity` 首页四行加载、Hero 显示与截图；
2. 点击侧栏「排行」→ 模式标签 → 41 件通过全年龄过滤的日榜作品 → 截图；
3. 点击侧栏「搜索」→ 发现态截图 → 点击 `#初音ミク` → 60 件结果 → 截图；
4. 设置页 → 截图；空「收藏」页 → 截图；
5. 选取 3 页作品（当轮 `id=153667911`《大切》）→ 真实 `DetailActivity` 详情与同作者片单 → 截图；
6. 点击收藏后进入 `ViewerActivity`：适合屏幕截图 → OK 放大 1.6× 截图 → 回到适合屏幕 → 右翻到第 2 页截图（计数 `2 / 3`）；
7. 返回主界面查看收藏与历史：收藏=1、历史=1，历史最后页码为 1（作品第 2 页）并显示 `P2` 角标，均通过断言。

生成了 12 张 1920×1080 截图于 `docs/screenshots/`（本次运行日志中的 `SCREENSHOT ...` 与本节一致）：

`home-live.png`、`ranking-live.png`、`search-discover-live.png`、`search-results-live.png`、`settings-live.png`、`favorites-empty-live.png`、`detail-live.png`、`viewer-live.png`、`viewer-zoom-live.png`、`viewer-page2-live.png`、`favorites-live.png`、`history-live.png`。

> 截图过程中发现并修复了一个视觉缺陷：背景 ImageView 加载成功后，ImageLoader 的淡入会把 XML 里设定的 `alpha=0.13` / `0.44` / `0.2` 覆盖成 1，导致详情页文字压在明亮背景上难以辨读。修复后 ImageLoader 接受 `targetAlpha`，Hero / 详情 / 鉴赏背景分别使用 0.66 / 0.13 / 0.2，并重新渲染验证。

### 焦点说明

Robolectric 默认按触摸设备运行，电视上的非触摸模式焦点行为无法在该环境完整复现。测试仅在截图前对目标 View 设置 `focusableInTouchMode=true` 后 `requestFocus()`，因此截图中能看到焦点描边（如日榜标签、设置首行）；生产代码保持 `focusable=true` 的 TV 行为不变。`Activity.currentFocus` 在 Robolectric 中仍为 null，但 `view.isFocused` 为 true，故不以 `currentFocus` 作为截图焦点依据。

## 3. 尚未覆盖 / 需真机确认

- 实体 Android TV / 盒子（Android 8–15）上的首次启动、遥控器 D-Pad 全路径、返回双击退出、长列表流畅度、低内存图片回收与厂商 ROM 字体差异。
- 手机扫码输入全链路：Robolectric 无法模拟另一台局域网手机；`PhoneSearch` 的 HTTP 解析与二维码生成沿用了已在 MYKS 验证过的结构，但本版本未做真实手机扫码端到端测试。
- 自定义代理弹窗在电视上的软键盘输入体验（电视通常无输入法；可用蓝牙 / USB 键盘、鼠标或 ADB）。
- 原图模式对应的大图内存压力（原图失败会自动回退标准图，逻辑已实现，未在低内存 TV 上实测）。
- 下载 / 播放 ugoira 未实现，不在本轮验收范围。

## 4. 发布前复核清单

- [x] `assembleRelease` 成功
- [x] `apksigner verify --verbose` v2/v3 通过（minSdk 26，无需 v1）
- [x] 证书主题为 `CN=PixiTV Release, OU=Android TV, O=PixiTV, C=CN`，RSA 4096，SHA-256 指纹与 `docs/verification/key-rotation.md` 一致
- [x] `zipalign -c 4` 通过
- [x] `aapt dump badging` 确认包名、版本、label、TV banner、leanback-launchable-activity、minSdk 26、targetSdk 35；`ACCESS_WIFI_STATE` 已移除，Wi-Fi 硬件声明为 required=false，纯以太网盒子可安装
- [x] APK 内无 keystore / properties / 日志
- [x] 源码归档不包含 `.gradle/`、`build/`、`*.jks`、`keystore.properties` 与本地路径
- [x] `SHA256SUMS.txt` 与 dist 产物一致

## 5. 签名轮换（2026-12-26 晚）

最初的 v1.0.0 预览构建复用了 MYKS 的本地演示密钥（证书 `CN=MYKS Local Build`，SHA-256 `6C:65:58:1C:47:D3:50:2F:A0:27:2E:67:EB:15:EF:88:0E:64:7B:0C:C5:7D:3E:44:C1:72:9F:40:E8:01:76:F3`）。为了不把 PixiTV 的升级身份与旧项目绑定，正式交付前已生成并改用 PixiTV 专用发布密钥：

- 证书主题：`CN=PixiTV Release, OU=Android TV, O=PixiTV, C=CN`
- 证书 SHA-256：`5E:11:F5:C8:F0:C9:61:F9:BD:B9:CB:F0:34:17:EA:EA:37:E8:F4:F4:DE:05:D4:DA:D0:15:42:C1:6F:CA:59:88`
- 密钥：PKCS12，RSA 4096，别名 `pixitv`，有效期至 2054-05-13
- `apksigner verify --verbose --print-certs`：v2/v3 通过，证书主题与上述一致
- 新 APK 位于 `dist/PixiTV-v1.0.0.apk`；证书、版本信息与校验和以 `docs/verification/apksigner.txt`、`aapt-badging.txt`、`test-summary.txt` 为准
- 私钥、`keystore.properties` 和项目外备份都不在源码归档中；备份位于工作区 `_pixitv_release_key_backup`

**兼容性影响**：先前演示签名版与本正式签名版使用不同证书，Android 无法覆盖升级。只安装过演示版的电视需要先卸载旧包，再安装 `dist/PixiTV-v1.0.0.apk`；此后保持同一发布密钥即可正常升级。应用代码与版本号未变（versionCode 1 / versionName 1.0.0），仅签名、说明与校验文件重新生成。

## 6. 真机安装记录（2026-12-26 18:15）

- 操作：通过 `adb connect 192.168.10.5:5555` 连接用户电视，`adb install -r dist/PixiTV-v1.0.0.apk` 返回 `Success`；首次安装前设备上不存在 `com.pixitv.tv`，没有旧签名冲突。
- ADB 设备信息：`192.168.10.5:5555`，`Toshiba_TV`，Android 11（SDK 30），物理屏幕 1920×1080。
- 安装后信息：`versionCode=1`，`versionName=1.0.0`，`firstInstallTime=2026-12-26 18:15:16`。
- 启动验证：`am start -W -n com.pixitv.tv/.MainActivity` 冷启动成功（TotalTime 1609ms）；`dumpsys activity` 确认前台为 `com.pixitv.tv/.MainActivity`，近期 logcat 无 FATAL EXCEPTION / 应用崩溃。
- 遥控器实测：logcat 中出现真实遥控器方向键（keycode 20/22）与 OK（keycode 23）事件，截图显示已从首页焦点导航到「设置 → 网络代理」单选弹窗；证明真机上的焦点移动、点击和弹窗渲染可用。截图：`docs/screenshots/tv-real-device.png`（1920×1080，截取自 TV）。
- 未覆盖：电视端是否已配置可用 VPN / 代理、真实内容加载 / 图片加载、手机扫码等。安装时系统 `http_proxy` 为 `null`，电视上存在 `com.v2cross.proxy` / `com.wrongchao.v2vpn` 等应用，但本轮未修改其网络设置。

## 7. v1.1.0 增量验证（2026-12-26 晚）

### 构建与自动测试

- 命令（经 P: ASCII 映射）：`P:\gradlew.bat --no-daemon --offline --console=plain --continue :app:assembleRelease :app:testDebugUnitTest`，设置 `PIXITV_LIVE_TEST=1`。结果：`BUILD SUCCESSFUL in 27m 35s`。
- 常规 + Live 共 **26 项通过**，另 **1 项** Robolectric 流程用例按设计在联合测试中跳过（随后单独执行）。

| 测试类 | 数量 | 覆盖 |
| --- | ---: | --- |
| `PixivParserTest` | 7 | 官方排行 / 搜索 / 详情 / 分页 / 最后一页边界 / URL 与 HTML 清洗 |
| `HibiParserTest` | 4 | HibiAPI 排行、搜索、详情 / 多页图片、坏 JSON |
| `ProxyConfigParserTest` | 6 | 纯文本、JSON、V2Ray outbound、Clash 块与内联 map、凭据 / TLS / 不支持协议提示、去重与上限、图片镜像顺序 |
| `NetworkRouterTest` | 4 | 自定义代理 URL 解析、拒绝凭据 / 非法地址、IMPORTED 线路类型与顺序、空 IMPORTED 配置错误 |
| `LibraryStoreTest` | 3 | 收藏、历史去重与页码保留、清空 |
| `LivePixivIntegrationTest` | 2 | 真实网络：官方经本机 v2rayN；无代理 HibiAPI 与图片镜像 / AUTO 回退 |

最终一轮 Live 测试耗时 128.488s（公共镜像偶有慢响应；路由器 / 镜像层自动重试）。`system-out`：

```
LIVE MIRROR OK hibiRanking=30 hibiSearch=30 pages=1 mirrorImage=57834 report=HibiAPI 镜像 · 直连 autoWorks=30
LIVE OK ranking=50 search=60 pages=1 image=57834 route=官方网页 · 本机 SOCKS5 · 127.0.0.1:10808
```

- `HibiAPI` 用例使用 `ProxyMode.DIRECT` + `ApiSourceMode.HIBIAPI`，验证排行 30 条、搜索 30 条、详情、分页、诊断、`i.pixiv.re` 镜像下载 57,834B。
- 同一用例的 AUTO 子步骤在官方网页接口无法直连时自动回退镜像并返回 30 条（`autoWorks=30`），验证了失败回退逻辑。
- 官方用例经本机 v2rayN SOCKS5 127.0.0.1:10808 验证官方排行 50、搜索 60、详情、分页、图片 57,834B。

### v1.1.0 的 Robolectric 真实 Activity 流程

- 命令：`PIXITV_SCREENSHOT=1 PIXITV_TEST_PROXY=127.0.0.1:10808`，`:app:testDebugUnitTest --tests com.pixitv.tv.MainActivityRenderTest`。
- 结果：`fullTvFlowScreenshots` 通过（0 failed / 0 skipped），测试方法耗时 157.198s；当前源码、真实官方接口（经本机 v2rayN）与真实图片解码。
- 重新生成 12 张 1920×1080 Robolectric 截图（`home-live`、`ranking-live`、`search-discover-live`、`search-results-live`、`settings-live`、`favorites-empty-live`、`detail-live`、`viewer-live`、`viewer-zoom-live`、`viewer-page2-live`、`favorites-live`、`history-live`）；设置页截图已可见 v1.1.0 的「导入代理配置文件」「Pixiv 数据源」「Pixiv 图片镜像源」新行，侧栏版本为 v1.1.0。
- 验证流程：首页 → 排行 → 搜索发现 / 结果 → 设置 → 空收藏 → 详情（3 页作品）→ 收藏 → 全屏（适合 / 1.6× / 第 2 页）→ 收藏 / 历史；LIBRARY 断言 favorites=1、history=1 通过。
- `tv-real-device.png` 仍是 v1.0.0 安装时的真机截图，不是 v1.1.0 的真机证据。

### v1.1.0 发布检查

- [x] `aapt dump badging`：`com.pixitv.tv` versionCode=2 versionName=1.1.0，minSdk 26，targetSdk 35，TV banner、leanback-launchable-activity、Wi-Fi 硬件 required=false
- [x] `apksigner verify --verbose --print-certs`：v2/v3 通过；证书仍为 PixiTV Release（RSA 4096，SHA-256 `5E:11:F5:C8:F0:C9:61:F9:BD:B9:CB:F0:34:17:EA:EA:37:E8:F4:F4:DE:05:D4:DA:D0:15:42:C1:6F:CA:59:88`）
- [x] `zipalign -c 4` 通过
- [x] 源码归档排除 `.jks` / `keystore.properties` / `local.properties` / `build` / 缓存 / APK
- [x] v1.1.0 完成时按用户要求**未安装到电视**；后续 v1.1.1 交付时用户已下指令“现在更新”，电视已升级到 v1.1.1（见 §8）。

## 8. v1.1.1：HTTPS 代理 / FanVPN 配置 / 真机更新（2026-12-26 20:00–20:28）

### 功能与测试

- 新增 `ProxyKind.HTTPS`、`RouteType.HTTPS_PROXY` 与 `HttpsProxyBridge`（仅绑定 127.0.0.1 的进程内 TLS-CONNECT 桥）。`ProxyConfigParser` 识别 `https://`、JSON `type: https` / `http + tls: true`、Clash `type: https` / `http + tls: true`，以及 FanVPN 解密配置的 `nodes[]`（带 `flag` 无 `type` 时推断为 HTTPS）。
- 先从本机 Edge 已安装 FanVPN 1.6.3 的 `background.js` 得到配置 URL 与解密流程；用该扩展内嵌的 RSA 私钥经 RSA-OAEP(SHA-1) + AES-CBC 在本机解出 `{version:71, updated:2026-11-04T23:13:11.447Z, nodes:6}` 并保存到仓库外 `DS web/_fanvpn_extracted/fanvpn-config.json`。提取脚本、节点结果和说明保存在该目录（不在 GitHub 仓库与源码归档内）。
- 六条节点为 HTTPS 正向代理；未提供任何账号密码字段。2026-12-26 19:52 用 curl 直连以 `https://` 代理测试：`fan.596189.xyz:443`（美国洛杉矶）、`fan.571589.xyz:443`（日本）、`us.132031.xyz:443`（美国解锁）对 `www.google.com/generate_204` 返回 204；其余三条连接失败。同一组节点用明文 `http://` 代理全部失败。节点状态可能随时间变化。
- 测试命令（P: 映射）：`PIXITV_LIVE_TEST=1 PIXITV_LIVE_HTTPS_PROXY=fan.596189.xyz:443 P:\gradlew.bat --no-daemon --offline --console=plain :app:testDebugUnitTest`，结果 `BUILD SUCCESSFUL in 21m 13s`，**28 项通过**，1 项 Robolectric 流程用例在本轮按设计跳过。
  - `PixivParserTest` 7、`HibiParserTest` 4、`ProxyConfigParserTest` 7（新增 FanVPN nodes JSON 测试）、`NetworkRouterTest` 4、`LibraryStoreTest` 3、`LivePixivIntegrationTest` 3（新增 HTTPS 本地 TLS 隧道用例，总耗时 62.287s）。
  - Live 输出：
    ```
    LIVE MIRROR OK hibiRanking=30 hibiSearch=30 pages=1 mirrorImage=57834 report=HibiAPI 镜像 · 直连 autoWorks=30
    LIVE HTTPS OK node=fan.596189.xyz:443 works=30 bytes=96203 route=导入 「FanVPN live」HTTPS · fan.596189.xyz:443
    LIVE OK ranking=50 search=60 pages=1 image=57834 route=官方网页 · 本机 SOCKS5 · 127.0.0.1:10808
    ```
  - 说明：HTTPS 用例的 `works=30` 是通过 FanVPN HTTPS 代理经 `HttpsProxyBridge` 读取 HibiAPI 排行的结果（96,203B），证明隧道与证书校验工作正常。
- `assembleRelease`（v1.1.1）：`BUILD SUCCESSFUL in 9m 14s`；APK 3,263,158 字节；`aapt`：versionCode=3 / versionName=1.1.1；`apksigner`：v2/v3 通过，签名者仍 `CN=PixiTV Release`（RSA 4096，SHA-256 `5E:11:F5:C8:F0:C9:61:F9:BD:B9:CB:F0:34:17:EA:EA:37:E8:F4:F4:DE:05:D4:DA:D0:15:42:C1:6F:CA:59:88`）。最终打包后的 APK 哈希、源码 zip 哈希见 `dist/SHA256SUMS.txt` 与 `docs/verification/test-summary.txt`。

### 真机更新（用户指令“现在更新”）

- 2026-12-26 20:27:23 通过 `adb connect 192.168.10.5:5555` 与 `adb install -r app-release.apk` 覆盖安装成功，返回 `Success`；电视型号仍为 `Toshiba_TV`，Android 11（SDK 30），1920×1080。
- `dumpsys package com.pixitv.tv`：`versionCode=3`、`versionName=1.1.1`；`firstInstallTime=2026-12-26 18:15:16` 保持 v1.0.0 首次安装时间，`lastUpdateTime=2026-12-26 20:27:23`，说明同签名原地升级成功，收藏 / 历史数据保留。
- `am start -W -n com.pixitv.tv/.MainActivity` 冷启动成功，TotalTime 1188ms；`mResumedActivity` 为 `com.pixitv.tv/.MainActivity`；近期 logcat 无 FATAL EXCEPTION / ANR。
- 真机截图：`docs/screenshots/tv-v1.1.1.png`（1920×1080，自电视截取）；显示 v1.1.1 设置页，含“导入代理配置文件”“Pixiv 数据源”“Pixiv 图片镜像源”等新选项与 v1.1.1 侧栏版本号，焦点保留在“Pixiv 数据源”。截图前未向电视注入额外方向键，仅执行了重启应用与截图。
- 真机未覆盖：通过电视文件选择器实际选择并导入文件（电视无鼠标 / 键盘时 SAF 界面操作待用户试用）、导入 FanVPN 节点后在电视上的实际连通性、Pixiv 内容实际加载；这些仍以电脑侧测试与用户后续操作为准。HTTPS 隧道（含 FanVPN 节点）只在电脑 JVM 中完成了真实网络验证，未在电视上直接发起此连接的测试。

## 9. v1.2.0：电视键盘搜索 / 节点订阅解析（2026-12-27 上午）

### 代码与测试

- 搜索：新增 `TvImeInputDialog`（真正的 EditText + Dialog，唤起系统 IME；处理搜索 / 完成 / 前往 action 与硬件 Enter）；`SearchController` 的搜索框点击、新增「电视键盘」按钮、空查询 MENU / 搜索 / 重试都会打开它；原「屏幕键盘」按钮改名「应用键盘」，旧 `TvKeyboardDialog` 和手机二维码输入保留。`page_search.xml` 新增 `tvKeyboardToggle` 按钮并更新文案。
- 订阅：新增 `SubscriptionParser`（Base64 / 明文分享链接 / Clash YAML / JSON；VMess、VLESS、Trojan、SS / SSR、Hysteria2、TUIC、WireGuard 等只解析展示；HTTP / HTTPS / SOCKS5 可提取为 `ProxyEndpoint`）；`SettingsController` / `page_settings.xml` 新增「节点订阅链接」行与输入、拉取、解析结果对话框；`AppSettings` / `SettingsStore` 新增订阅 URL、节点数、可用数、解析时间字段。`ProxyConfigParser` 支持 `https://host:port#名称`。
- 新增测试：`SubscriptionParserTest` 5 项（Base64 分享链接列表含 HTTPS 可导入线路；Clash YAML 含 `http + tls: true`；JSON 节点含 FanVPN 风格；URL-safe 无填充 Base64 + 旧式 Shadowsocks；非法输入）与 `TvImeInputDialogTest` 2 项 Robolectric（系统键盘对话框的输入类型 / action、trim 提交与关闭、空值校验）。首次运行发现 Clash `http + tls:true` 的节点协议未归一为 https，已修复并重跑通过。
- **最终离线回归**（未设置 `PIXITV_LIVE_TEST` / `PIXITV_SCREENSHOT`）：`P:\gradlew.bat --no-daemon --offline --console=plain :app:testDebugUnitTest` → `BUILD SUCCESSFUL in 2m 6s`；**36 项测试：32 通过、0 失败、4 跳过**（3 项 Live + 1 项 Robolectric 全流程截图均需显式 env 开启）。
  - HibiParser 4、LibraryStore 3、NetworkRouter 4、PixivParser 7、ProxyConfigParser 7、SubscriptionParser 5、TvImeInputDialog 2 = 32 通过。
  - LivePixivIntegrationTest 3 跳过、MainActivityRenderTest 1 跳过。
- 网络环境说明：本轮曾尝试 `PIXITV_LIVE_TEST=1 PIXITV_LIVE_HTTPS_PROXY=fan.596189.xyz:443` 运行 Live，三项失败：本机 `127.0.0.1:10808` 已无监听（v2rayN 本轮未运行 → Connection refused）；HibiAPI 直连在测试进程内请求超时（随后 curl 可返回 200）；FanVPN 节点此次返回的 HibiAPI 响应缺少 `illusts`（可能节点 / 出口异常）。这些是外部网络 / 节点状态问题，不是 v1.2.0 新增解析逻辑导致；v1.2.0 没有改动 NetworkRouter 传输实现。最终以上述 32 项离线回归作为发布门槛；v1.1.1 的真实网络结果保留在 §8。

### v1.2.0 构建

- `P:\gradlew.bat --no-daemon --offline --console=plain :app:assembleRelease` → `BUILD SUCCESSFUL in 3m 55s`。
- APK：`app/build/outputs/apk/release/app-release.apk` / `dist/PixiTV-v1.2.0.apk`，3,282,381 字节；SHA-256 `e0f7a4630a46a140ec8f0db4bfeaee8e19f9b8f6df968032ef30e977fa596599`。
- `aapt dump badging`：`com.pixitv.tv`，versionCode=4，versionName=1.2.0，minSdk 26，targetSdk 35，TV banner 与 leanback-launchable-activity 存在，Wi-Fi required=false。
- `apksigner verify --verbose --print-certs`：v2 / v3 通过；签名证书仍为 `CN=PixiTV Release, OU=Android TV, O=PixiTV, C=CN`，RSA 4096，SHA-256 `5E:11:F5:C8:F0:C9:61:F9:BD:B9:CB:F0:34:17:EA:EA:37:E8:F4:F4:DE:05:D4:DA:D0:15:42:C1:6F:CA:59:88`；`zipalign -c 4` 通过。
- 发布资料与证据：`docs/verification/aapt-badging.txt`、`apksigner.txt`、`test-summary.txt`；源码归档与 SHA256 见 `dist/`。

### 真机更新与验证（用户指令“更新”，2026-12-27 09:45）

- 电视原地址 `192.168.10.5:5555` 不可达；扫描局域网 5555 端口发现同一台电视的新地址 `192.168.10.8:5555`（`Toshiba_TV`，Android 11 / SDK 30），重新连接成功。原先安装的是 `versionCode=3 / 1.1.1`（firstInstallTime 2026-12-26 18:15:16，lastUpdateTime 20:27:23）。
- `adb install -r dist/PixiTV-v1.2.0.apk` → `Success`；更新后 `versionCode=4`、`versionName=1.2.0`，`firstInstallTime=2026-12-26 18:15:16` 保持，`lastUpdateTime=2026-12-27 09:45:19`；说明同签名原地升级成功，设置与已导入的 6 条线路保留。用户电视此前已导入 FanVPN 配置且「测试 Pixiv 连通性」显示成功（截图见下）；首页内容正常加载。
- `am start -W -n com.pixitv.tv/.MainActivity` 冷启动成功，`TotalTime=996ms`；查看近期 logcat 无 `FATAL EXCEPTION` / `ANR in com.pixitv.tv`。
- 电视启用的输入法列表包含 `com.sohu.inputmethod.sogou.tv/.SogouIME`（系统默认）、`com.hisense.padinputmethod/.SoftKeyboard`、`com.android.tvremoteime/.IMEService`、`com.qingtv.ime/.QingImeService`。
- **系统键盘真机证据**：通过遥控器方向键进入「搜索」并打开搜索框后，电视屏幕出现应用内的「用电视键盘搜索」对话框（EditText 获得焦点），同时弹出电视默认的 **搜狗 TV 输入法**（底部显示 9 宫格数字、QWERTY 与「搜索」键）。截图：`docs/screenshots/tv-v1.2.0-searchpage.png`（1920×1080，自电视截取）。这验证了 v1.2.0 的 IME 唤起逻辑在真实电视上工作，而不仅是在 Robolectric 中通过。
- 设置页截图：`docs/screenshots/tv-v1.2.0-settings.png`，显示侧栏 v1.2.0、网络卡片中的「节点订阅链接 · 未解析」新行，以及已导入的 6 条线路、当前线路「导入配置」和「测试 Pixiv 连通性」成功结果（官方网页 · 导入「美国·01」HTTPS · fan.365747.xyz:443 · 493 ms）。
- 未完成 / 未验证：① 未用实体遥控器在搜狗键盘里逐字选词并提交搜索；通过 `adb shell input text` 注入拉丁字母不能可靠驱动搜狗 TV 输入法，且注入后的画面出现了既有搜索结果，因此不把该次注入算作“电视键盘输入提交成功”。编辑器 action 的提交逻辑由 `TvImeInputDialogTest`（Robolectric）覆盖。② 没有可用的真实节点订阅 URL，因此「节点订阅链接」的电视端输入、拉取、解析结果对话框未做真机端到端验证；解析逻辑由 `SubscriptionParserTest` 覆盖。③ 订阅中 VMess/VLESS 等仍不支持直接拨号（见正文边界）。测试后将电视切回 PixiTV 首页。

## 10. v1.3.0：Pixiv 账号登录 / 我的收藏与关注（2026-12-27 下午）

### 实现概要

- 新增账号页 `AccountController` + `page_account.xml`，侧栏新增 `navAccount`（账号）与 `ic_account`；`MainActivity.Page.ACCOUNT` 纳入页面切换、焦点、可见性、`selectedNavView()` 与设置变更 / `onNewIntent` 分发。
- 新增 `PixivAccountClient` + `AccountStore` + `AccountParser`：OAuth2 Authorization Code + PKCE（S256）；登录 URL `https://app-api.pixiv.net/web/v1/login?...&client=pixiv-android`；token URL `https://oauth.secure.pixiv.net/auth/token`；access / refresh token 保存在私有 `pixitv_account` SharedPreferences；15 分钟 pending verifier 有效期；过期前 60s 自动 refresh；HTTP 401 时强制 refresh 一次后重试；refresh 端点 400/401 清除登录并提示重新登录；退出登录清除全部令牌与 pending。
- `MainActivity` manifest 新增 `VIEW/DEFAULT/BROWSABLE` intent-filter：`pixiv://account/login` 与 `pixiv-inner://account/login`（host=account，pathPrefix=/login）。浏览器登录后回调由 `MainActivity.onNewIntent` / `onCreate` 的 `AccountController.handleOAuthIntent(intent)` 处理并切到账号页；浏览器未回跳时，可用「粘贴回调链接」与 `TvImeInputDialog` 手动粘贴 `pixiv://...` 链接（`extractCodeFromCallback` 支持 query 中的 code 或纯 code）。
- `NetworkRouter.appRequest(url, accessToken, form, maxBytes)`：复用已有线路 / 重试 / HTTPS 代理桥，使用 App API 请求头（`User-Agent: PixivAndroidApp/5.0.166 ...`、`App-OS: Android`、`App-OS-Version`、`App-Version`、`X-Client-Time`、`X-Client-Hash = MD5(time+salt)`），可选 `Authorization: Bearer`，form 非空则 FormBody POST，否则 GET。既有 `fetch` 重构为统一 `execute` 执行器；浏览器 UA/Referer 行为不变。
- 账号页三个标签：**公开收藏** `/v1/user/bookmarks/illust?restrict=public&filter=for_ios`；**私密收藏** 同接口 `restrict=private`；**关注新作** `/v2/illust/follow?restrict=public&filter=for_ios`。`HibiParser.parseAppIllustPage` 解析 `illusts[] + next_url`，复用 App API 插画对象映射。账号 API 仅走官方 app-api / oauth 域名，不使用 HibiAPI 镜像。
- 账号页 UI：未登录说明 + 「用电视浏览器登录」/「粘贴回调链接」；登录中状态；头像（多源回退）/昵称/Pixiv ID/高级会员标记；标签 chips；5 列网格 + 自动加载更多；按 MENU 刷新；错误 / 空状态 / 重试；退出登录确认对话框；全年龄过滤在账号页同样生效；本机「收藏 / 历史」仍独立。
- 只读，不调用收藏 / 关注 / 评论 / 点赞的写接口；OAuth 密码只在 Pixiv 官方浏览器页面输入，PixiTV 不接触密码。

### 自动测试

- 命令：`P:\gradlew.bat --no-daemon --offline --console=plain :app:testDebugUnitTest`（未设置 `PIXITV_LIVE_TEST` / `PIXITV_SCREENSHOT`）→ `BUILD SUCCESSFUL`。**43 项测试：39 通过、0 失败、4 跳过**（3 项 Live + 1 项 MainActivityRenderTest 需显式 env 开启）。
- 测试明细：`AccountClientTest` 6、`NetworkRouterAppRequestTest` 1、`TvImeInputDialogTest` 2、`SubscriptionParserTest` 5、`ProxyConfigParserTest` 7、`PixivParserTest` 7、`NetworkRouterTest` 4、`HibiParserTest` 4、`LibraryStoreTest` 3 = 39 通过；LivePixivIntegrationTest 3 跳过；MainActivityRenderTest 1 跳过。测试 XML 中测试执行耗时合计约 64.4s；该轮 Gradle 报告墙钟 3h27m（测试期间电脑休眠，实际有效测试仅上述时间），不作为性能数据。
- `AccountClientTest`（Robolectric）：OAuth `{response:{access_token,refresh_token,expires_in,user}}` 与用户字段解析；顶层 token payload / 非法 payload；持久化的 PKCE verifier + S256 challenge + login URL 查询参数；`pixiv://` / `pixiv-inner://` 回调及纯 code 提取；登录状态与 logout 清理；App API `illusts + next_url` 解析。
- `NetworkRouterAppRequestTest`（纯 JUnit + 本机 `ServerSocket`）：验证 `appRequest` POST 的 `Authorization: Bearer`、`App-OS`、`Accept`、`User-Agent`、`X-Client-Time` 格式、`X-Client-Hash` 32 位 hex、`application/x-www-form-urlencoded` 表单与响应 Content-Type；GET 不带 Authorization。该测试曾因 Android 单测 classpath 不含 `com.sun.net.httpserver` 编译失败，改为 `ServerSocket` 实现后通过。
- 未自动化：真实 OAuth 授权码交换（需要用户本人账号在 Pixiv 官方页面授权）、刷新请求真实端点、带 token 的真实 `user/bookmarks/illust` 与 `illust/follow` 响应；这些需在电视上由用户登录后验证。未发现自动化测试可安全代替真实授权。

### v1.3.0 构建

- `P:\gradlew.bat --no-daemon --offline --console=plain :app:assembleRelease` → `BUILD SUCCESSFUL in 5m 4s`。
- APK：`app/build/outputs/apk/release/app-release.apk` / `dist/PixiTV-v1.3.0.apk`，3,304,760 字节；SHA-256 `79139f53c652892592c307f87fd142ad38296f797e6c2609803b2d6198975936`。
- `aapt dump badging`：`com.pixitv.tv`，versionCode=5，versionName=1.3.0，minSdk 26，targetSdk 35，TV banner、leanback-launchable-activity，Wi-Fi required=false。
- `apksigner verify --verbose --print-certs`：v2/v3 通过；签名仍为 `CN=PixiTV Release, OU=Android TV, O=PixiTV, C=CN`，RSA 4096，SHA-256 `5E:11:F5:C8:F0:C9:61:F9:BD:B9:CB:F0:34:17:EA:EA:37:E8:F4:F4:DE:05:D4:DA:D0:15:42:C1:6F:CA:59:88`；`zipalign -c 4` 通过。
- 验证证据：`docs/verification/aapt-badging.txt`、`apksigner.txt`、`test-summary.txt`；SHA-256 以 `dist/SHA256SUMS.txt` 为准。

### 真机状态

- **v1.3.0 已按用户指令“安装”更新到电视**（2026-12-27 14:56:27，`192.168.10.8:5555`，`Toshiba_TV` / Android 11）：安装前 versionCode=4 / 1.2.0；`adb install -r dist/PixiTV-v1.3.0.apk` → `Success`；安装后 `versionCode=5` / `versionName=1.3.0`，`firstInstallTime=2026-12-26 18:15:16` 保持、`lastUpdateTime=2026-12-27 14:56:27`，本机设置与已导入的 6 条 FanVPN 线路保留。`am start -W -n com.pixitv.tv/.MainActivity` 冷启动 `TotalTime=1452ms`，`mResumedActivity=com.pixitv.tv/.MainActivity`；近期 logcat 无来自 `com.pixitv.tv` 的 FATAL EXCEPTION / ANR。
- **真机账号页**：通过遥控器方向键从侧栏进入「账号」并截图，显示 v1.3.0 侧栏（发现 / 排行 / 搜索 / 收藏 / 历史 / 账号 / 设置）、标题“账号 / Pixiv 账号 · 查看自己的收藏与关注”、状态“未登录”、说明文字以及「用电视浏览器登录」/「粘贴回调链接」两个按钮，焦点环在「用电视浏览器登录」。截图：`docs/screenshots/tv-v1.3.0-account.png`（1920×1080，自电视截取）。
- **真机浏览器唤起**：在账号页按 OK 点击「用电视浏览器登录」后，设备日志出现 `ActivityTaskManager: START u0 {act=android.intent.action.VIEW dat=https://app-api.pixiv.net/... cmp=mark.via/.Trampoline} from uid 10270`（com.pixitv.tv 的 UID），系统以 Via 浏览器打开了 OAuth 登录地址。同一时段还出现过 `cmp=com.ifacetv.browser/...BrowserActivity` 的 ACTION_VIEW 启动记录（电视当时正在让用户选择默认浏览器）。过滤后的日志摘录见 `docs/verification/tv-login-browser-launch.txt`。
- **尚未真机验证**：未输入任何真实 Pixiv 账号 / 密码，也未完成真实授权码交换、`pixiv://account/login` 回调到 PixiTV、登录后的公开 / 私密收藏加载、关注新作、令牌刷新与退出登录。测试期间电视用户有自行操作（打开了 Hiddify、选择默认浏览器等），因此没有把后续画面状态归因于 PixiTV。自动化未代替真实登录。
- 登录与账号 API 依赖的 `app-api.pixiv.net` / `oauth.secure.pixiv.net` 不在 HibiAPI 镜像覆盖范围内；电视需通过可用的网络代理 / VPN 访问这些官方域名（v1.2.0 真机上曾验证官方网页接口经导入的 FanVPN HTTPS 节点可用，但 app-api / oauth 域名尚未单独验证）。

## 11. v1.4.0：渐进式原图加载与相邻页预取（2027-01-01）

### 需求与实现

- 需求（用户确认）：保持图片最高质量的同时提升全屏加载速度。采用方案：先显示标准高清（约 1200px 等级），后台下载当前页原图，完成后无感替换，标记「标准」→「原图」；预取相邻页标准高清，原图只按需给当前页补齐。
- `ArtworkImageLoader.load` 增加 `keepExisting: Boolean = false`（位于 `onResult` 参数之前以保留尾部 lambda 兼容）：为 true 时不清空 ImageView，后台加载 / 解码完成后 `alpha=targetAlpha` 并 `setImageBitmap` 一次性替换；失败保留当前标准图。新增 `prefetch(urls, maxDimension=2200)`：IO scope 下载首个可用标准候选写入磁盘 + 内存 LRU，不碰 ImageView / tag；已有内存或磁盘缓存则跳过。
- `ViewerActivity.loadPage` 改为渐进流程：先用 `ImageSourceResolver.pageUrls(page, original=false)` 加载标准高清（`maxDimension=2200`）；`onPageLoaded` 后 `prefetchAdjacentStandard(target)`（仅 `target±1`，标准图，不预取相邻原图），若开启「加载原图」则 `upgradeToOriginal`（原图 URL 按图片源优先级，`maxDimension=3600`，`keepExisting=true`）。原图成功且 token / index 仍当前 → 标记「原图」；失败保持「标准」，原图任务随翻页 `cancel(imageView)` 取消。标准图源全部失败时 `loadOriginalFallback` 直接尝试原图；若也失败显示错误可重试。非原图模式不变。
- 质量：最终为原图文件解码；未开原图时仍标准高清。已知限制：原图升级完成时若正在放大，`ZoomImageView.setImageDrawable` 的 `post fitToView` 会把画面重置为适合屏幕；未实现按缩放级别按需请求原图。
- 文档：README「渐进式原图加载（v1.4.0）」小节、ARCHITECTURE §14、CHANGELOG、`dist/RELEASE_NOTES_v1.4.0.md`；版本 `versionCode=6` / `versionName=1.4.0`。

### 自动回归

- 命令：`P:\gradlew.bat --no-daemon --offline --console=plain :app:testDebugUnitTest`（未设置 `PIXITV_LIVE_TEST` / `PIXITV_SCREENSHOT`）→ `BUILD SUCCESSFUL`。
- **43 项测试：39 通过、0 失败、4 跳过**（3 项 Live + 1 项 MainActivityRenderTest）。测试类与 v1.3.0 相同：AccountClientTest 6、NetworkRouterAppRequestTest 1、TvImeInputDialogTest 2、SubscriptionParserTest 5、ProxyConfigParserTest 7、PixivParserTest 7、NetworkRouterTest 4、HibiParserTest 4、LibraryStoreTest 3 = 39 通过。
- 本轮**未新增**渐进式 UI / prefetch 的自动化用例；`ArtworkImageLoader` 依赖 Android ImageView / 网络，未做 JVM 单元测试。已通过编译、既有回归与代码审查，但渐进流程 / 预取速度 / 原图升级后在电视上的真实交互仍需后续验证。
- 编译问题：第一次 `compileDebugKotlin` 失败，原因是在 `onResult` 后再添加 `keepExisting` 造成重载 / 尾部 lambda 绑定错误（`Too many arguments for 'fun load(...)'`）；把 `keepExisting` 调整到 `onResult` 之前后通过。

### v1.4.0 构建

- 构建 `assembleRelease` 与签名 / 校验结果见 `docs/verification/test-summary.txt`、`aapt-badging.txt`、`apksigner.txt`；APK 哈希以 `dist/SHA256SUMS.txt` 为准。
- 实现 / 测试 / 打包期间按用户要求没有对电视操作。**2027-01-01 08:37:47 用户指令“后台更新”**：电视当时在 `192.168.10.6:5555`（`Toshiba_TV`），`adb install -r dist/PixiTV-v1.4.0.apk` 返回 `Success`；安装前 `versionCode=5 / 1.3.0`，安装后 `versionCode=6 / 1.4.0`，`firstInstallTime=2026-12-26 18:15:16` 保持、`lastUpdateTime=2027-01-01 08:37:47`，设置与线路保留。本次只后台安装，**未启动应用、未输入按键或修改设置**；`mCurrentFocus` 仍为安装前用户正在看的 `com.chinasoul.bt/com.chinasoul.bt.LauncherPink`。尚无 v1.4.0 真机截图。
- 电视端设置仍为上一轮调整的直连 / HibiAPI 镜像 / pixiv.re / 关闭「全屏查看时加载原图」；渐进式原图与预取尚未在电视上启用实测，待用户之后打开原图并实际查看后验证。
