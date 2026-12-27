# PixiTV v1.2.0

本版新增 **电视系统键盘搜索** 与 **节点订阅链接解析**。

## 1. 搜索支持电视键盘（系统输入法）

- 在搜索页点击搜索框，或点「电视键盘」按钮：弹出应用内的输入对话框，调用 **电视当前启用的输入法（IME）**，可使用电视自带键盘或用户安装的输入法输入中文、日文、英文。
- 输入法上的「搜索 / 完成 / 前往」键或硬件回车键直接提交搜索；对话框也提供「搜索」按钮。
- 原先的应用内遥控器键盘保留，按钮改名为「应用键盘」；「手机输入」二维码继续可用。
- 搜索框、空状态与提示文案已更新，说明三种输入方式。

## 2. 节点订阅链接解析

打开 **设置 → 节点订阅链接**：

1. 用电视键盘输入或粘贴 `https://` 订阅链接，点「获取并解析」。
2. PixiTV 通过当前网络线路拉取内容，并自动识别：
   - Base64 编码的节点链接列表（含 URL-safe / 无填充）
   - 明文分享链接：`vmess://`、`vless://`、`trojan://`、`ss://`、`ssr://`、`hysteria2://` / `hy2://`、`hysteria://`、`tuic://`、`wireguard://` / `wg://`、HTTP / HTTPS / SOCKS5
   - Clash / Mihomo YAML（`proxies:` 列表，包括 `http` + `tls: true`）
   - 节点 JSON（`proxies` / `servers` / `nodes` / `outbounds` / `endpoints`，以及 FanVPN 风格带 `flag` 的 `nodes`）
3. 解析结果对话框显示：格式、解析到的节点总数、协议统计、最多前 12 个节点名 / 协议 / 服务器端口，以及跳过提示。
4. 设置页保存订阅链接、节点数、可用线路数与最近解析时间（显示为「N 节点 · M 可用」）。

### 重要边界：解析 ≠ 可直接联网

- **能直接用于 PixiTV 的只有 HTTP / HTTPS / SOCKS5 节点**：解析结果出现可用线路时，可点「导入可用线路」保存并启用「导入配置」（最多 8 条）。
- **VMess / VLESS / Trojan / Shadowsocks / SSR / Hysteria2 / TUIC / WireGuard 等隧道协议目前只解析、显示，PixiTV 不会直接拨号**。要使用这些节点，请继续用 v2rayNG / Clash 等运行 VPN 后再导入其本地 HTTP / SOCKS5 端口，或等后续版本接入代理内核。
- 订阅链接必须以 `https://` 开头（不接受明文 HTTP）；当前网络代理不可用时，拉取订阅也会失败，可先切「直连」或使用系统 VPN 再试。
- 链接只保存在电视本地设置，不会上传到 GitHub；节点内容最多 512K 字符 / 展示 300 个，重复节点会去重。

## 3. 其他

- 纯文本代理配置支持 `https://host:port#名称`。
- 版本号：`versionCode 4` / `versionName 1.2.0`，仍使用 PixiTV 专用发布密钥（RSA 4096）。v1.0.0 / v1.1.0 / v1.1.1 正式签名版可直接覆盖升级，收藏与历史保留。
- 2026-12-27 09:45 已按用户指令通过 ADB 覆盖更新到电视（Toshiba TV / Android 11）：versionCode 4、versionName 1.2.0，原有设置和已导入线路保留；冷启动成功，真机截图确认「用电视键盘搜索」对话框弹出默认的搜狗 TV 输入法键盘。详见 `docs/VERIFICATION.md` §9。
- 构建：`assembleRelease`、v2/v3 签名校验、zipalign、源码归档与 SHA-256 校验（见 `SHA256SUMS.txt` 与 `docs/VERIFICATION.md`）。

## 附件

- `PixiTV-v1.2.0.apk`
- `PixiTV-1.2.0-source.zip`
- `SHA256SUMS.txt`
