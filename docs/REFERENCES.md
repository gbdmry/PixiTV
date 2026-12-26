# 参考与调研记录

调研时间：2026-12-26（Asia/Shanghai）。本机通过 v2rayN 提供的 `127.0.0.1:10808` 入口访问 GitHub 与 Pixiv；直连 Pixiv 超时，未用 FanVPN 扩展。

## 1. B 站第三方 TV 端交互参考

- **BBLL / BBLLTV**：<https://github.com/leowang-evo/BBLLTV>、<https://github.com/xiaye13579/BBLL>。
  - 阅读了公开 README、功能表与 `docs/screenshots/category.png`（调研时下载到 `refs/bblltv-shots/category.png`）。
  - 借鉴的交互：左侧纵向导航（发现 / 排行 / 搜索 / 收藏 / 历史 / 设置）、深色内容网格、大号焦点环、选中态、内容区返回先回导航。
  - 未复制其代码、图标、字体或图片；PixiTV 的配色、PixiTV 品牌、布局与文案为本项目原创。
- **BT**：<https://github.com/chinasoul/BT>。
  - 公开仓库以 README / Release 分发为主，未发现完整 Android 客户端源码；只作为客厅化、内容优先的布局气质参考，未复用其二进制或素材。
- **newBV / BiliTV / myDV / MYKS**：上一轮 TV 项目调研留下的本地 `refs/` 与 `MYKS/` 工程；PixiTV 没有复用其中的业务代码。`PhoneSearch.kt` 的局域网二维码思路与 MYKS 的自有实现一致，本轮按其结构改写为 PixiTV 的手机搜索页。

## 2. Pixiv 接口

使用匿名网页公开接口（不登录、不带 Cookie、不使用 App API 凭据）：

- `GET https://www.pixiv.net/ranking.php?mode=daily|weekly|monthly|rookie&content=illust&format=json&p=1&lang=zh`
- `GET https://www.pixiv.net/ajax/search/artworks/{encoded}?word=...&order=date_d&mode=all&p=1&s_mode=s_tag_full&type=all&lang=zh`
- `GET https://www.pixiv.net/ajax/illust/{id}?lang=zh`
- `GET https://www.pixiv.net/ajax/illust/{id}/pages?lang=zh`
- 图片：`https://i.pximg.net/...`，必须携带 `Referer: https://www.pixiv.net/`。

调研结论：

- `mode=day` / `week` / `month` 是旧参数或无效；页面实际链接是 `daily / weekly / monthly / rookie`。`day_male`、`week_original` 等旧模式当前返回 404。
- 搜索 `order=popular_d` 与 `date_d` 返回同一顺序（匿名用户被回退为最新），故产品不提供“热门搜索排序”。
- `ajax/top/illust`、`ajax/discovery/artworks`、`ajax/illust/{id}/related`、`ajax/trending_tags` 在当前匿名请求中未返回可用数据（400/404 或不存在）；因此首页以四个官方榜单为骨架，热门标签为本地静态精选。
- 详情响应 `userIllusts` 只内嵌 13 个非 null 摘要（348 个键）；足够同作者片单，不额外请求 `profile/all`。
- 公开数据快照以测试夹具保存：`app/src/test/resources/fixtures/`（ranking_daily、search_miku、illust_detail、illust_pages），用于离线解析单测。夹具版权归原作者所有，仅用于接口字段回归测试，不随业务界面直接展示。

## 3. 工具链与开发环境

- 构建：JDK 21、Gradle Wrapper 8.13、AGP 8.13.2、Kotlin 2.3.10、Android SDK Platform 36、Build-Tools 35.0.0。
- 网络验证：本机 `v2rayN.exe` + `xray.exe`，127.0.0.1:10808。实测线路 TLS 握手间歇失败，需重试；`curl --retry-all-errors` 可稳定拉取。
- Robolectric 4.18.1（native graphics）用于无实体 TV / 模拟器条件下的真实 Activity 流程与 1920×1080 截图。API 34 的 `android-all-instrumented` 从 Maven Central 下载到 `%USERPROFILE%\.m2\repository`。

## 4. 不做的参考 / 不用的内容

- 没有下载、反编译或使用 BT / BBLL 的 APK、闭源 DEX 或美术素材。
- 没有内置任何 VPN 节点、订阅、Pixiv 账号 Token 或反风控脚本。
- 没有从 Pixiv 其他第三方客户端复制代码；仅参考了 Pixiv 公开接口字段与网页自身行为。

## 5. v1.1.0 增补调研（2026-12-26 晚）

### 镜像线索

- **Pixiv-Shaft issue #865**（<https://github.com/CeuiLiSA/Pixiv-Shaft/issues/865>）记录了 2026-07 作者加回图片加速代理的说明：pixiv.cat、pixiv.re（中国大陆推荐，pixiv.cat 主域名被墙）、pixiv.nl；切换后所有浏览 / 下载图片走所选域名。
- **PixTab 反向代理指南**（<https://github.com/cloud-oc/PixTab/blob/main/REVERSE_PROXY_GUIDE.md>）说明 `i.pixiv.re` 是路径直通镜像：把 `i.pximg.net` 主机替换为 `i.pixiv.re`，路径与查询参数保持不变。
- **pixiv_re 项目 / 其他公开资料**提到 `PIXIV_PXIMG_MIRROR` 默认 `i.pixiv.re`，以及 ID 式 `pixiv.re/{id}.png` / `{id}-{n}.png`。
- **pixview**（<https://github.com/yangyuehan058/pixview>）提及 “Pixiviz 镜像 API / HibiAPI 公共实例” 等镜像站方案；本项目没有复制其代码。

### 本项目实测（curl，2026-12-26 晚）

| 源 | 用法 | 直连结果 | 经本机 v2rayN HTTP 10808 |
| --- | --- | --- | --- |
| `i.pixiv.re` / `i.pixiv.nl` | 路径直通裁剪图 / master / original | 200，例如裁剪图 57,834B、master 1,980,086B、original 8,461,793B | 200 |
| `i.pixiv.cat` | 路径直通裁剪图 | 连接超时（12s） | 200，57,834B |
| `pixiv.re` / `pixiv.cat` | ID 式 `/{id}.png`、`/{id}-2.png` | pixiv.re 200（1.79MB、第 2 页 913KB）；pixiv.cat 直连超时 | 200 |
| `hibiapi.getloli.com` | `/api/pixiv/rank`、`/search`、`/illust` | 200，排行 30 条（109,809B）、搜索 30 条（65,535B）、详情 2,688B | 也可用 |
| `pixiviz.xyz` | 主页仅前端壳；未继续逆向 | 200 HTML | 200 |

结论：采用 **路径直通** 的 `i.pixiv.re`、`i.pixiv.nl`、`i.pixiv.cat` 作为图片镜像，保留裁剪路径；`i.pixiv.re`、`i.pixiv.nl` 作为无代理可用首选，`i.pixiv.cat` 排最后。HibiAPI 公共实例作为可选 API 镜像，直连可用，解析 App API 形状的排行 / 搜索 / 详情。

### HibiAPI 接口依据

- 文档：<https://hibiapi.getloli.com/docs>（OpenAPI: `/openapi.json`；项目 <https://github.com/mixmoe/HibiAPI>）。
- 使用路径：`GET /api/pixiv/rank?mode=day|week|month|week_rookie&page=1&size=30`、`GET /api/pixiv/search?word=...&page=1&size=30&mode=partial_match_for_tags&order=date_desc`、`GET /api/pixiv/illust?id=...`。
- 排行 / 搜索顶层字段：`illusts[]`、`next_url`（搜索另有 `search_span_limit`，无 total）；作品含 `image_urls`、`user`、`tags[]`、`page_count`、`x_restrict`、`total_bookmarks`、`total_view`、`meta_pages[]`、`meta_single_page`、`illust_ai_type`。
- 文档参数枚举确认：RankingType 含 day/week/month/week_rookie；SearchSortType 的 `popular_desc` 标注为 Premium 功能，故 UI 仍只提供最新搜索。

### 代理配置格式参考

- Clash / Mihomo 的 `proxies` 列表常见字段：`name`、`type`（`socks5` / `socks` / `http` 等）、`server`、`port`、可选 `username` / `password` / `tls`。
- V2Ray JSON outbound 常见字段：`protocol`、`settings.servers[].address/port`、`tag`。
- PixiTV 自行编写了容错的轻量解析器（未引入 SnakeYAML 等新依赖）；v1.1.0 只处理 HTTP/SOCKS5；v1.1.1 新增 HTTPS 正向代理（见 §6），仍不执行第三方隧道协议，不会启动外部程序。

## 6. v1.1.1：FanVPN 扩展配置提取记录（本机来源）

- 来源：本机 Edge 浏览器已安装的 FanVPN 扩展 1.6.3，扩展 ID `efcglfachpgebjoeilpbmplfmacjajem`，文件位于 `%LOCALAPPDATA%\Microsoft\Edge\User Data\Default\Extensions\efcglfachpgebjoeilpbmplfmacjajem\1.6.3_0\`。
- `manifest.json` 权限为 `proxy` + `storage`，背景 Service Worker `background.js`。
- 配置获取：`background.js` 从 `https://gitlab.com/zhifan999/fq/-/raw/main/config.json`、`https://www.githubip.xyz/config.json`、`https://d23lye95wfkvbk.cloudfront.net/config.json` 三个公开 URL 取回 RSA/AES 加密封装；本机经 v2rayN 代理访问三个地址均返回 200，内容为同一份 1,146 字节 JSON（`key`/`iv`/`data`）。
- 解密算法（仅记录算法，不在仓库保存密钥）：扩展内置 PKCS#8 RSA 私钥做 RSA-OAEP（SHA-1）解出 AES 密钥，再以 AES-CBC 解密 `data`，JSON 字段为 `version / updated / nodes`。
- 本机 2026-12-26 19:51 解出：version 71，updated `2026-11-04T23:13:11.447Z`，6 条节点，每条字段 `name / flag / server / port`；无用户名、密码、Cookie 或 Token。
- 协议：`background.js` 的 `buildProxyConfig` 使用 `chrome.proxy` 的 `fixed_servers`，`singleProxy.scheme = "https"`、host=server、port=port；即节点是 HTTPS 正向代理。不能以 SOCKS5 或明文 HTTP 代理方式使用。
- 实测（2026-12-26 19:52，curl 直连）：`https://fan.596189.xyz:443`、`https://fan.571589.xyz:443`、`https://us.132031.xyz:443` 代理 `www.google.com/generate_204` 返回 204；其余三条当时连接失败；同一组节点使用明文 `http://` 代理全部失败。
- 提取脚本与结果放在 PixiTV 仓库之外的工作区目录 `_fanvpn_extracted`（`extract.js`、`fanvpn-config.json`、`README-提取说明.txt`）；没有把任何私钥、加密封装或节点列表复制进 PixiTV 仓库或 GitHub。该目录由用户个人使用，公开分享前请自行判断是否合规。
- PixiTV 仅从 `nodes` 字段格式推导兼容的 HTTPS 列表导入（带 flag 无 type 的条目），不负责提取或更新 FanVPN 配置；FanVPN 的节点可用性属于第三方。
