# PixiTV v1.1.1

本版在 v1.1.0（代理配置导入、HibiAPI 数据镜像、pixiv.re / pixiv.nl / pixiv.cat 图片镜像）的基础上，加入 **HTTPS 正向代理** 与 **FanVPN 配置兼容**。

## 新增 / 修复

- **支持 HTTPS 正向代理**：部分免费代理（如 Edge 上的 FanVPN 扩展）是“先与代理服务器建立 TLS，再发送 HTTP CONNECT”的 HTTPS 代理，而不是普通 HTTP 或 SOCKS5。v1.1.1 在应用内增加仅绑定 `127.0.0.1` 的临时 TLS 隧道桥，用系统 TLS 验证上游证书并转发 CONNECT；不修改系统代理、不开放局域网端口、不需要 Root。
- **FanVPN 配置直接导入**：FanVPN 1.6.3 的加密配置解密后为 `{version, updated, nodes:[{name, flag, server, port}]}`。v1.1.1 会自动将带 `flag` 的 `nodes` 识别为 HTTPS 代理。实测导入后的节点可作为 PixiTV 网络代理使用。
- **支持的导入写法扩展**：
  - 纯文本：`https://host:port`（默认端口 443）
  - JSON：`"type":"https"`，或 `"type":"http"` + `"tls":true`
  - Clash / Mihomo YAML：`type: https`，或 `type: http` + `tls: true`
  - FanVPN 解密 JSON：`nodes` 中带 `flag` 的条目
- 自定义代理输入也接受 `https://host:port`；导入预览会显示 `HTTP / HTTPS / SOCKS5` 类型。
- 普通 HTTP / HTTPS / SOCKS5 线路在「导入配置」中仍按文件顺序最多尝试 8 条。需要用户名 / 密码认证的线路仍会跳过（未实现代理认证）；VMess / VLESS / Trojan / Shadowsocks 等隧道协议仍不会运行，需先在 v2rayNG / Clash 等应用中启动 VPN。

## 怎么用 FanVPN 节点

1. 在 PixiTV 打开 **设置 → 导入代理配置文件**，选择解密后的 `fanvpn-config.json`（示例格式见仓库 `examples/fanvpn-style.json`）。
2. 预览中会显示识别到的 HTTPS 节点；点击「导入并启用」。
3. 回到 **设置 → 网络代理**，当前应为「导入配置」；可点 **测试 Pixiv 连通性**。
4. 文件里的节点会依次尝试，前几条失败会自动试下一条。节点状态由第三方服务决定，可能随时间和网络变化。

> 本仓库不内置 FanVPN 节点，也不分发其私钥。`fanvpn-config.json` 是你本机上从已安装扩展提取出来的文件，保存在仓库外的 `_fanvpn_extracted` 目录。

## 升级

- 版本：`versionCode 3` / `versionName 1.1.1`
- v1.0.0 / v1.1.0 正式签名版 → v1.1.1：同一发布密钥、同一包名，可直接覆盖安装，收藏 / 历史保留。
- 早期 MYKS 演示签名版仍需先卸载。2026-12-26 20:27 已按用户指令通过无线 ADB 覆盖更新到用户电视（Toshiba TV / Android 11）；`firstInstallTime` 保持 18:15:16，数据保留，冷启动后界面显示 v1.1.1。

## 验证摘要

- 常规单测 25 项：包含 FanVPN 节点 JSON 识别、HTTPS 代理解析/映射等
- Live 联调 3 项：官方 + v2rayN、无代理 HibiAPI / 图片镜像、FanVPN HTTPS 节点代理解析 HibiAPI 排行（30 条成功）
- `assembleRelease`、`apksigner` v2/v3、`zipalign`、源码 zip 与 SHA-256 校验见仓库 `docs/VERIFICATION.md` 与 `SHA256SUMS.txt`

## 附件

- `PixiTV-v1.1.1.apk`
- `PixiTV-1.1.1-source.zip`
- `SHA256SUMS.txt`
