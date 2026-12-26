# PixiTV 发布签名记录

- 记录时间：2026-12-26（Asia/Shanghai）
- 决策：正式交付的 PixiTV v1.0.0 不再复用 MYKS 的本地演示签名，改用项目专用发布密钥。

## 旧证书（仅早期演示构建，已废弃）

- 主题：`CN=MYKS Local Build, OU=Development, O=MYKS, L=Local, ST=Local, C=CN`
- SHA-256：`6C:65:58:1C:47:D3:50:2F:A0:27:2E:67:EB:15:EF:88:0E:64:7B:0C:C5:7D:3E:44:C1:72:9F:40:E8:01:76:F3`
- 处理：不再用于 PixiTV 构建；从 PixiTV 项目目录移除。原 MYKS 项目中的密钥保持不动。

## 新证书（PixiTV 正式发布密钥）

- 证书主题：`CN=PixiTV Release, OU=Android TV, O=PixiTV, C=CN`
- 签发 / 自签：同一证书（自签名）
- 公钥算法：RSA 4096
- 签名算法：SHA256withRSA
- 别名：`pixitv`
- 密钥库类型：PKCS12（`pixitv-release.jks`）
- 有效期：2026-12-26 至 2054-05-13（10,000 天）
- 证书 SHA-256：`5E:11:F5:C8:F0:C9:61:F9:BD:B9:CB:F0:34:17:EA:EA:37:E8:F4:F4:DE:05:D4:DA:D0:15:42:C1:6F:CA:59:88`
- 证书 SHA-1：`09:B4:64:B9:D6:DB:D3:62:88:DE:01:A4:02:A6:88:F0:EC:20:E6:A2`
- 签名方案（`apksigner verify --verbose`）：v2、v3 通过；minSdk 26 不需要 v1

## 保存位置

- 项目内（被 `.gitignore` 与源码归档排除）：`PixiTV/pixitv-release.jks`、`PixiTV/keystore.properties`
- 项目外本机备份：`DS web/_pixitv_release_key_backup/`（密钥、签名配置、说明）
- 公开交付物（`dist/` 和 GitHub）不包含私钥、密码或备份目录

## 升级兼容性

- 早期演示签名包：不可被本正式签名包覆盖；需先卸载旧包，再安装新包。
- 从本次正式包起：后续每个版本保持同一密钥与别名签名，Android 即可直接覆盖升级；版本号只需按正常递增。
- 若丢失私钥，将无法再为已安装用户签发可直接覆盖的升级包。
