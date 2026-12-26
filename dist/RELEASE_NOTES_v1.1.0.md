# PixiTV v1.1.0

面向 Android TV / 电视盒子的第三方 Pixiv 大屏客户端。本版重点解决“代理配置怎么导入”和“Pixiv / 图片访问不稳定”的问题。

## 新增功能

### 1. 导入代理配置文件

打开 **设置 → 导入代理配置文件**，从电视文件选择器选择文件即可：

- **纯文本**：每行一个 `socks5://host:port` / `http://host:port` / `host:port`，可带 `名称 | 地址` 或 `地址 # 名称`
- **PixiTV / 通用 JSON**：`{"proxies":[{"name":"...","type":"socks5","host":"...","port":10808}]}`，也识别 `servers` / `endpoints` / `outbounds`
- **Clash / Mihomo YAML**：解析 `proxies:` 下 type 为 `socks5` / `socks` / `http` 的节点

导入预览会列出识别到的线路与跳过原因；确认后保存为「导入配置」，最多 8 条，按文件顺序自动回退。VMess、VLESS、Trojan、Shadowsocks、WireGuard 等隧道协议不会被运行，应用会提示先在 v2rayNG / Clash 等客户端启动 VPN，或导入这些客户端的本地 HTTP / SOCKS 端口。示例见仓库 `examples/`。

### 2. Pixiv 数据源镜像

**设置 → Pixiv 数据源** 可选：

- **智能**：官方网页接口优先；网络类失败后自动切到 **HibiAPI 公共镜像**，接下来 3 分钟内优先镜像，镜像失败仍回退官方
- **官方网页**：只使用 pixiv.net 公开网页接口
- **HibiAPI 镜像**：优先 `hibiapi.getloli.com`，失败再回退官方

HibiAPI 排行、搜索、详情（含分页 URL）直接解析为现有 TV 界面模型。无代理网络下可用镜像读取内容；镜像搜索不返回总数，同作者片单为空，列表每页 30 条。

### 3. Pixiv 图片镜像源

**设置 → Pixiv 图片镜像源** 可选自动 / 官方 / pixiv.re / pixiv.nl / pixiv.cat：

- 官方图片 `i.pximg.net` 加载失败时自动按 `i.pixiv.re → i.pixiv.nl → i.pixiv.cat` 回退
- 也可把任一镜像设为优先，失败仍会回退其它源
- 路径直通镜像保留裁剪参数与 `img-master` / `img-original` 路径；列表缩略图、详情大图、全屏分页与原图都生效
- 2026-12-26 实测：`i.pixiv.re`、`i.pixiv.nl` 无代理可直连；`i.pixiv.cat` 需代理

## 升级与安装

- **v1.0.0 正式签名版 → v1.1.0**：同包名、同发布密钥、`versionCode 2`，可直接覆盖安装，收藏 / 历史保留。
- **早期 MYKS 演示签名版 → v1.1.0**：签名不同，需先卸载旧包（本机收藏与历史会清除）。
- 系统要求：Android 8.0+（API 26+）、横屏，1920×1080 为主的电视。
- v1.1.0 已完成电脑侧自动测试与打包；**尚未在实体电视上安装验证**，真机安装待用户指令。

## 验证

- 单元测试新增 HibiAPI 排行 / 搜索 / 详情解析、代理配置 TXT / JSON / Clash YAML 解析、导入线路路由等
- Live 联调：本机 v2rayN SOCKS5 访问真实官方 Pixiv；同时新增无代理直连 HibiAPI（排行 / 搜索 / 详情 / 分页）和 `i.pixiv.re` 图片镜像验证
- `assembleRelease`、`apksigner` v2/v3、`zipalign`、源码归档与 SHA-256 校验
- 具体数字与剩余限制见 `docs/VERIFICATION.md`

## 附件

- `PixiTV-v1.1.0.apk`：已签名 Release APK（versionCode 2，RSA 4096，`CN=PixiTV Release`）
- `PixiTV-1.1.0-source.zip`：完整源码归档（不含私钥、密码配置、构建缓存与 APK）
- `SHA256SUMS.txt`：SHA-256 校验值
