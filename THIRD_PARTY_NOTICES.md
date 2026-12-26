# Third-party notices

PixiTV 使用以下开源组件（仅列运行时直接依赖与测试依赖；具体传递依赖以其各自许可证为准）：

| 组件 | 版本 | 许可证 | 用途 |
| --- | --- | --- | --- |
| AndroidX Core / Activity / Lifecycle / RecyclerView | 1.13.1 / 1.9.3 / 2.8.7 / 1.4.0 | Apache-2.0 | 生命周期、ViewBinding、RecyclerView 列表 |
| OkHttp / Okio | 4.12.0 / 3.6.0 | Apache-2.0 | HTTP、SOCKS / HTTP 代理、连接池 |
| Kotlin / kotlinx.coroutines / kotlinx.serialization | 2.3.10 / 1.9.0 / 1.7.3 | Apache-2.0 | 语言、协程、JSON 与本地存储序列化 |
| ZXing core | 3.5.4 | Apache-2.0 | 手机输入二维码生成 |
| Robolectric | 4.18.1 | MIT | 单元测试与原生图形流程验证（仅测试） |
| JUnit / Hamcrest | 4.13.2 / 1.3 | EPL-1.0 / BSD-3-Clause | JUnit 4 测试（仅测试） |

详细许可证文本可在对应 Maven 制品或项目仓库中查阅：

- <https://developer.android.com/jetpack/androidx/repository>
- <https://square.github.io/okhttp/>
- <https://github.com/Kotlin/kotlinx.coroutines>
- <https://github.com/Kotlin/kotlinx.serialization>
- <https://github.com/zxing/zxing>
- <https://github.com/robolectric/robolectric>

PixiTV 的代码、原创品牌图标与 TV Banner 均为本项目原创素材，采用 MIT 许可。Pixiv 的作品、名称与商标不属于本项目，其权利归各自权利人所有。

## 可选第三方镜像服务

PixiTV v1.1.0 可选使用以下由第三方运营的公开镜像（非本项目内置代码，也不属于 PixiTV 的服务器）：

- **HibiAPI** 公共实例：`https://hibiapi.getloli.com`（项目：<https://github.com/mixmoe/HibiAPI>），仅在数据源选择「HibiAPI 镜像」或「智能」回退时使用
- 图片路径镜像：`i.pixiv.re`、`i.pixiv.nl`、`i.pixiv.cat`，仅在图片源选择对应镜像或自动回退时使用

这些服务的可用性、限流、日志与隐私政策不受本项目控制；HibiAPI 与图片镜像的运营者也不代表 Pixiv 官方。应用不会向这些镜像发送 Pixiv 账号 Cookie、Token 或代理配置。
