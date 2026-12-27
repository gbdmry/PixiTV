# PixiTV v1.3.0

本版新增 **Pixiv 账号登录**，登录后可在电视上查看自己账号的收藏与关注。

## 新功能

- 侧栏新增 **账号** 页：未登录时显示登录说明；登录后显示头像、昵称、Pixiv ID。
- 三个内容标签：
  - **公开收藏**：自己账号公开的 Pixiv 收藏
  - **私密收藏**：仅账号本人可见的私密收藏
  - **关注新作**：已关注画师发布的新作品（不是关注画师名单）
- 5 列作品网格、自动翻页、按 MENU 刷新、全年龄过滤、空状态与错误重试。
- **电视浏览器 OAuth2 PKCE 登录**：点击「用电视浏览器登录」后，打开电视浏览器访问 Pixiv 官方登录页；授权成功后通过 `pixiv://account/login?code=…` 链接自动回到 PixiTV 完成登录。浏览器没有自动返回时，可点「粘贴回调链接」，粘贴地址栏里的完整回调链接。
- 登录后 access token 过期会自动用 refresh token 刷新；点「退出登录」会清除本机令牌。应用不会看到或保存你的 Pixiv 密码。

## 数据与安全说明

- 登录使用 Pixiv Android 客户端公开的 OAuth 参数（社区第三方客户端常用方式），**不是 Pixiv 官方授权的客户端**；App API 可能限流、调整或停止可用，请自行评估账号风险，仅用于个人设备测试。
- 账号数据走官方 `app-api.pixiv.net` / `oauth.secure.pixiv.net`，**不能使用 HibiAPI 网页镜像**；需要当前代理 / VPN 能访问这些域名，并在电视上已安装可用浏览器。
- access / refresh token 仅保存在应用私有 SharedPreferences（`allowBackup=false`），不写日志、不进 GitHub、不包含在源码归档中。源码只包含公开的 OAuth 客户端参数与哈希盐，不包含任何用户凭据。
- 本版本**只读**：不会在 Pixiv 上添加 / 删除收藏，不会关注 / 取消关注、评论、点赞或发布。
- 侧栏「收藏 / 历史」仍是本机片单，与账号页的公开 / 私密收藏相互独立。
- 节点订阅解析的边界不变：VMess / VLESS / Trojan / Shadowsocks 等仍只解析展示，不能直接用于 PixiTV 联网。

## 版本与升级

- `versionCode 5` / `versionName 1.3.0`；仍使用 PixiTV 专用发布密钥。
- v1.0.0 / v1.1.0 / v1.1.1 / v1.2.0 正式签名版可直接覆盖安装，本机收藏 / 历史与已导入网络设置保留。
- 2026-12-27 14:56 已按用户指令安装到电视（Toshiba TV / Android 11）：versionCode 5、versionName 1.3.0，本机设置与已导入线路保留；真机确认「账号」页显示，点击「用电视浏览器登录」后电视用 Via 浏览器打开了 Pixiv OAuth 登录地址。真实账号授权与回调由用户完成；自动化未代替真实登录。

## 验证

- v1.3.0 最终回归：常规单测 / Robolectric 测试通过（详见 `docs/VERIFICATION.md` §10 与 `docs/verification/test-summary.txt`）。
- 登录流程需要用户本人在 Pixiv 官方页面授权，自动化无法代替真实账号授权；电视上已验证「账号」页与浏览器唤起（ActivityTaskManager 日志见 `docs/verification/tv-login-browser-launch.txt`），回调传递 / 真实授权仍需用户实际登录后确认。
- 构建、签名（v2/v3）、zipalign、源码归档与 SHA-256 校验见 `SHA256SUMS.txt`。

## 附件

- `PixiTV-v1.3.0.apk`
- `PixiTV-1.3.0-source.zip`
- `SHA256SUMS.txt`
