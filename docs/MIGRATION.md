# Campora 身份与数据规则

## Android 工程身份

- Application ID：`cn.campora.app`
- Gradle namespace：`cn.campora.app`
- 全部 Kotlin 源码与测试 package：`cn.campora.app`
- Kotlin 源码目录：`app/src/main/kotlin/cn/campora/app/` 与 `app/src/test/kotlin/cn/campora/app/`
- Macrobenchmark 测试包：`cn.campora.app.benchmark.tests`
- 应用工程名：`Campora`

这五项身份必须保持一致。工程中不保留第二套 Android/Kotlin 命名空间。

## 本机缓存

- 1.3.34 起取消 JSON 文件导入导出与旧归档浏览。升级时不读取、迁移或删除用户文件。
- 仅在已恢复的学校身份与缓存的学校、完整学号一致时读取教务结果。断开教务清除该校教务会话与结果，教学云作业独立管理。
- 缓存与凭据分开加密。切换学校或退出学校身份时撤销会话相关下载、清理日程及本机学校数据。

## 校园业务数据

BUPT / 北邮相关域名、校区地图、学校认证协议、教学云接口和官方业务来源字段属于校园业务本身，不是应用身份兼容层。不得因品牌与包名统一而误删真实业务所需的学校标识。

## 应用图标与签名

Android 资源按 `res/{brand,launcher,notification,school,theme,system}` 6 域存放（见 [RESOURCES.md](RESOURCES.md)）。`<application>` 与 `.LauncherDark` 共用 `@mipmap/ic_launcher`（Campora 深色 Adaptive Icon + `monochrome`），`.LauncherLight` 使用 `@mipmap/ic_launcher_light`；原生状态栏与通知中心 `setSmallIcon` 使用独立 `24dp` 的 `ic_stat_campora.xml`（`768×768` 居中视口）；关于页与菜单使用 `brand_mark_mono.xml`；OriginOS SuperX 读取当前启用的深浅色 `brand_artwork_*`。正式 Release APK 固定使用所有者的 JKS、Alias 小写 `campora`，V2 + V3 签名；V1/V4 关闭。证书指纹与六项 CI Secrets 见 [SIGNING.md](SIGNING.md)。

## 发布前验证

- 确认 applicationId、namespace、Kotlin package 和源码目录全部一致。
- 全仓搜索不得出现旧 Android/Kotlin 命名空间。
- 执行完整单元测试、Lint、Debug APK 和 Release 签名校验。
- 在 iQOO 13 / OriginOS 上验证首次安装、QQ 登录、学校认证、通知、图标切换与断网后查看上次同步结果。
