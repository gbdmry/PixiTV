# 发布说明

## 当前签名（2026-12-26 起）

PixiTV v1.0.0 的正式构建已改用 **PixiTV 专用发布密钥**，不再使用此前与 MYKS 共用的本地演示密钥：

- 密钥文件：项目根目录 `pixitv-release.jks`（PKCS12，RSA 4096）
- 别名：`pixitv`
- 证书主题：`CN=PixiTV Release, OU=Android TV, O=PixiTV, C=CN`
- 证书 SHA-256：`5E:11:F5:C8:F0:C9:61:F9:BD:B9:CB:F0:34:17:EA:EA:37:E8:F4:F4:DE:05:D4:DA:D0:15:42:C1:6F:CA:59:88`
- 有效期：2026-12-26 至 2054-05-13
- 签名算法：SHA256withRSA（APK Signature Scheme v2 / v3）

`keystore.properties` 里的 `storeFile / storePassword / keyAlias / keyPassword` 指向该密钥。`*.jks` 与 `keystore.properties` 都已被 `.gitignore` 排除，源码归档脚本也会排除它们，因此**不要**把它们提交到公开仓库或放进源码 zip。

## 备份与升级规则

1. 当前工作区的项目外备份：`D:\DSH工作区\DS web\_pixitv_release_key_backup`（含密钥文件、密码配置和中文说明）。建议再复制到离线 U 盘或加密存储。
2. 以后发布每个新版本都必须继续使用同一把私钥；只需要在 `app/build.gradle.kts` 递增 `versionCode`、更新 `versionName`，并保持 `keystore.properties` 指向它。
3. 若私钥或密码丢失，已安装用户无法直接覆盖升级；只能换新包名 / 新签名并让用户卸载重装。
4. 早期演示签名包与本正式签名包不能互相覆盖安装。曾装过演示版的设备请先卸载旧版，再安装正式版（本机收藏与历史会清空）。

## 发布步骤

1. 更新 `app/build.gradle.kts` 的 `versionCode` 与 `versionName`，同步 README / CHANGELOG。
2. 在项目根目录执行：

   ```powershell
   $env:JAVA_HOME = 'C:\path\to\jdk-21'
   .\gradlew.bat --no-daemon --offline :app:assembleRelease :app:testDebugUnitTest
   ```

   Windows 中文路径下的测试运行提示见 README。

3. 用 Android SDK 的 `apksigner verify --verbose --print-certs` 验证签名，确认证书 SHA-256 指纹与上表一致；用 `aapt dump badging` 检查版本、label、banner、minSdk 与依赖的可选硬件声明。
4. 将 APK 复制为 `dist/PixiTV-v<version>.apk`，运行 `python scripts/package_release.py` 生成源码 zip 与 `SHA256SUMS.txt`（排除 `.gradle`、`.kotlin`、`build`、`*.jks`、`keystore.properties`、`local.properties`、`dist/*.apk`、本地日志与缓存）。
5. 检查源码 zip 中没有 `.jks` / `keystore.properties`，更新 `CHANGELOG.md` 与 `dist/RELEASE_NOTES_v<version>.md`，并把本次 `apksigner` 输出保存到 `docs/verification/`。
