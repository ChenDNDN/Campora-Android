## 1.3.34 / 128 · 自动缓存与学校服务隔离

基于 `eb1721a`，分支 `refactor/automatic-campus-cache`，关联 [#108](https://github.com/ChenDNDN/Campora-Android/issues/108)、[PR #109](https://github.com/ChenDNDN/Campora-Android/pull/109) 和 [构建及测试](https://github.com/ChenDNDN/Campora-Android/pull/109/checks)。

- 删除手动导入导出、归档浏览、历史天气、失物与二手、任务、资料、预约、收藏字段和课程隐藏规则。旧文件不会并入新缓存，用户自行导出的文件保留。
- 北邮移动教务恢复同校同学号的加密查询结果，保留教学云同步和独立缓存。退出学校身份、切校或断开教务时清除相应数据。升级后停止旧归档提醒。
- 修复冷启动资料、重新下载文件关联、日常空状态及跨会话回调。校区按学校查找，学校服务按注册信息分发。
- 新增缓存归属、离线读取、冷启动资料、跨校校区和下载重试测试。实际 CI 结果见上方检查记录。真机覆盖安装、断网冷启动、校内账号联调与通知待验证。

# 1.3.33 / 127 · 多高校隔离

基于 `66a95fa`，分支 `refactor/school-boundaries-and-session-scope`，关联 [#106](https://github.com/ChenDNDN/Campora-Android/issues/106)、[PR #107](https://github.com/ChenDNDN/Campora-Android/pull/107) 和 [持续集成记录](https://github.com/ChenDNDN/Campora-Android/pull/107/checks)。

- 学校配置、教务模型、认证会话和页面分发分别经 `SchoolRegistry`、`school/api`、`SchoolSessionManager`、`AcademicDestination` 管理。新增学校需显式注册，未接入的服务默认不可用。
- 旧北邮频道与两校校区偏好沿用原键。实时导出仅使用当前账号数据。需再次导出已导入的文件时，先主动进入离线备份。备份格式仍为 v1，仅支持原有北邮数据源。
- 下载索引保留文件记录，不保存校内下载地址、来源网址和 Cookie。切校、退出认证或重启后，需从原页面重新下载。已完成文件仍可打开和分享。
- 验证以 PR 最新提交的 CI 结果为准。仍需真机验证两校登录、二次认证、切校后的网页与下载、日常频道排序和覆盖安装。未改变签名方案、应用标识或视觉主题。

# Campora 1.3.27 / 121

基于 `main`（`abfc755` / `1.3.26`），分支 `refactor/global-ui-architecture-polish`，提交 `07acd4f`，合并提交 `9a1b914`（[PR #99](https://github.com/ChenDNDN/Campora-Android/pull/99)）。

- **发布与构建**：
  - `main` 正式构建：[Build Campora APK（50442055629）](https://github.com/ChenDNDN/Campora-Android/actions/runs/50442055629)（成功）
  - `main` 卫生检查：[Repository Hygiene（50442055674）](https://github.com/ChenDNDN/Campora-Android/actions/runs/50442055674)（成功）
  - GitHub Release：[v1.3.27](https://github.com/ChenDNDN/Campora-Android/releases/tag/v1.3.27)（含 `Campora-1.3.27.apk`、`Campora-1.3.27.apk.sha256`、`build-info.txt`）
- **核心变更**：统一设计系统 Token 与公共组件（`CampusPalette` 扩展、`CampusDesignTokens.kt`、`CampusComponents.kt`、`CampusClock.kt`、`SettingsCapsule.kt` 清理）；欢迎页与登录层触摸穿透修复、非欢迎页登录层进退场转场对齐、移除 QQ 授权打开提示行、QQ 按钮独立满饱和转圈、欢迎页无震动与动画开关/后台暂停、表单 IME Next/显隐隔离/返回路径/异步守卫；首页公告去阴影渐变与内联折叠、课程卡去脉冲圆点与冗余同步标签；日常统一工具栏并修复作业截止排序、考试跨天/待考口径/明确结束时间、空教室去重与历史快照门控；重建功能页、统一我的页、迁出权限管理至 `PermissionSettingsPage.kt`、精简扫一扫结果卡、头像按显示像素解码并完成 8 个内聚文件拆分。
- **验证状态**：本地与 CI 均通过 `python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（46 files / 180 tests，0 失败 / 0 错误 / 0 跳过）与 `:app:lintDebug`。
- **剩余未验证项**：iQOO 13（Android 16 / OriginOS）真机覆盖安装、深浅色对比度、Classic / Liquid Glass 标签栏、大字体/窄屏、IME 联动、扫码帘幕过渡与后台恢复时钟校准均**未验证**。`NativeSettings.kt` 与 `CampusScanner.kt` 仍可按需进一步细分。

---

# Campora 1.3.26 / 120

基于 `main`（`5c94397` / `1.3.25`），分支 `feat/brand-welcome-and-scanner-curtain-1.3.26`。

- **客户端修改**：`CampusAccountOnboarding.kt` 舍弃其余三种配色仅保留 Campora 品牌纯色协调方案、表单页叠加 `CampusPageHeaderBackdrop(78.dp)` 对齐设置页顶部模糊；`CampusFixedHeader.kt` 与 `MainActivity.kt` 为 `authOverlayOpen` 接管固定顶部 `48.dp` 按钮（固定原处不随页面滑动、`HeaderMorphIcon` 无缝形变）；`CampusScanner.kt` 重构 `27.dp` 结果卡片与 `54.dp` 胶囊按钮并实现基于 `VerticalCurtainShape` 的上下帘幕展开/收起过渡（保留底层相机可见），同时通过 `PreviewStability.kt` 新增 `PreviewReveal.fastScanner()`（`3 帧 / 55ms`）及 `80ms` 渐隐缩短启动过渡；`PreviewStabilityTest.kt` 补充对应单测；版本递增至 `1.3.26 / 120`。
- **本地验证（已通过）**：`python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（46 files / 178 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug`（exit 0）与 `:app:assembleDebug`；iQOO 13 真机交互与相机启动表现**未验证**。

---

# Campora 1.3.25 / 119

基线 `ce5c5b9`，分支 `feat/scanner-1.3.25`，任务 [#96](https://github.com/ChenDNDN/Campora-Android/issues/96)。保留 JourneyApps 取景与原有转场，由每个解码线程独立持有原生读码器。原生库无法加载时回退 ZXing Java。相册保持长边上限 2560 px。

验证记录见 [PR 与检查](https://github.com/ChenDNDN/Campora-Android/pulls?q=is%3Apr+head%3Afeat%2Fscanner-1.3.25) 及 [Actions](https://github.com/ChenDNDN/Campora-Android/actions/workflows/build-apk.yml)。未在本地执行 Android 构建。iQOO 13 真机、原生解码结果和覆盖安装待测，见 [测试说明](TESTING.md)。

---

# Campora 1.3.24 / 118

基于 `main`（`7620ce7` / `1.3.23`），分支 `feat/onboarding-consistency-1.3.24`。

- **客户端修改**：新增 `res/brand/drawable-nodpi/brand_qq_symbol.png`（来自官方 `03_qq_symbol.psd`）；`CampusFixedHeader.kt` 抽出 `CampusHeaderBackDisc` 统一登录流左返回箭头；`CampusAccountOnboarding.kt` 对齐全站 `54.dp` / `17.sp` 按钮与胶囊输入框、移除手绘企鹅、开启 `spatialBlur` 顶部模糊并取消固定顶/底白边、欢迎页按返回手势直接退出应用，并新增 `AuthStepMotionLayers` 统一 `PageMotion` 5% 侧滑淡入淡出（欢迎页原地仅淡入淡出）；`MainActivity.kt` 为 `authOverlayOpen` / `showOnboarding` 补齐对应转场；`CampusAppAccountPage.kt` 清理无用导入；版本递增至 `1.3.24 / 118`。
- **本地验证（已通过）**：`python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（45 files / 172 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug`（exit 0）与 `:app:assembleDebug`；iQOO 13 真机交互与视觉**未验证**。

---

# Campora 1.3.23 / 117

基于 `main`（`a3e7c6a` / `1.3.22`），分支 `feat/onboarding-polish-1.3.23`。

- **客户端修改**：`CampusAccountOnboarding.kt` 更换莫兰迪 3 组轮播色、第 4 句改「作业日程不错过」并修复圆点防挤压、背景加 `24.dp` 手账方格、QQ 蓝胶囊栏 + 红围巾企鹅图标、欢迎页禁系统返回、无透底 `220ms` 淡入淡出转场、表单居中 + 条款置底、输入框下方带圈小 `i` 错误提示；`CampusAppAccountPage.kt`、`NativeSettings.kt`、`MainActivity.kt` 统一未登录直入全屏认证流及退出自动返回「我的」页面；版本递增至 `1.3.23 / 117`。
- **本地验证（已通过）**：`python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（45 files / 172 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug`（exit 0）与 `:app:assembleDebug`；iQOO 13 真机交互与视觉**未验证**。

---

# Campora 1.3.22 / 116

基于 `cf33b5a`（`main` / `1.3.21`），所有改动按要求保存在本地工作区（`Campora-Android` 与 `Campora-Cloud` 均未提交/未推送）：

- **客户端修改**：新增 `CampusAccountOnboarding.kt`（通用校园轮播打字机欢迎页 + `CampusHaptics.kt` 逐字 `CLOCK_TICK` 轻震动 + 多步骤邮箱/验证码/设密/登录与 QQ 授权弹窗），清理 `CampusAppAccountPage.kt` 旧认证面板并支持无密码账户「设置登录密码」，更新 `CampusAccountDialogs.kt`、`CamporaCloudApi.kt`、`QqAccountRepository.kt` 与单测；`CampusScanner.kt` 对齐「扫一扫」顶栏中线、重构未授权相机 `24.dp` 圆角卡片与底部居中操作栏；`third_party/glasmio` 升级至 `v0.1.7`（`43e47b5`）并重做 `gradle/glasmio-tab-icons.patch`；`LegalWebPage.kt`、`assets/legal/*.html` 与 `LegalWebSyncTest.kt` 完成内容与排版升级；版本递增至 `1.3.22 / 116`。
- **服务端与官网修改（`Campora-Cloud`）**：`server/main.py` 与 `tests/test_api.py` 新增 `/v1/auth/email/start`、`/verify`、`/complete` 邮箱验证码与免密注册接口（需在 ECS 配置 `CAMPORA_SMTP_*` 环境变量）；`website/privacy.html`、`terms.html`、`licenses.html` 修复 CSP `connect-src https://api.campora.cn` 并重设计 Apple 风格卡片。
- **本地验证（已通过）**：`python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（45 files / 172 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug`（exit 0）与 `:app:assembleDebug`；`Campora-Cloud` 通过 `python -m py_compile`（本地无 `pytest`）；真机交互、线上部署及 SMTP 实际发信**未验证**。

---

# Campora 1.3.21 / 115

`fix/rooms-ucloud-and-campus-name` 基于 `478976a`（`main` / `1.3.20`）。修复空教室稳定性、教学云会话捕获与「西土城路校区」命名，并同步官网法律页版本号与首页手机预览：

- **客户端修改**：`MobileAcademic.kt` 增加域内 `CookieJar`、`/sjd/` `Referer` 与瞬态重试；`MobileAcademicModels.kt` 兼容无 `NODENAME` 的 `{"CLASSROOMS":{"array":false}}`；`AcademicRoomsPage.kt` 修复 `mobile.busy` 时切校区未补查并将「西土城」改为「西土城路校区」；`BuptWebSessionBridge.kt` / `BuptWebViewerPage.kt` 加固 `Cookie` + `localStorage` 捕获与 `bearer ` 前缀处理。
- **官网更新（`Campora-Cloud`）**：`privacy.html`、`terms.html`、`licenses.html` 顶部与底部同时随 `/v1/app/version` 更新；`index.html` 重绘 `1.3.21` 手机预览画面。ECS 需执行 `ssh root@你的服务器IP "bash /srv/campora/repo/server/deploy.sh"` 上线。
- **本地验证（已通过）**：`python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（45 suites / 170 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug`（exit 0，0 error / 0 warning）与 `:app:assembleDebug`；iQOO 13 真机实测（空教室、教学云作业、`1.3.21` 覆盖安装）**未验证**。
