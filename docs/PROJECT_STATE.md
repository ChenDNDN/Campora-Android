## 1.3.34 / 128 · 自动缓存与学校服务隔离

基于 `eb1721a`，分支 `refactor/automatic-campus-cache`，关联 [#108](https://github.com/ChenDNDN/Campora-Android/issues/108)、[PR #109](https://github.com/ChenDNDN/Campora-Android/pull/109) 和 [构建及测试](https://github.com/ChenDNDN/Campora-Android/pull/109/checks)。

- 删除手动导入导出、归档浏览、历史天气、失物与二手、任务、资料、预约、收藏字段和课程隐藏规则。旧文件不会并入新缓存，用户自行导出的文件保留。
- 北邮移动教务恢复同校同学号的加密查询结果，保留教学云同步和独立缓存。退出学校身份、切校或断开教务时清除相应数据。升级后停止旧归档提醒。
- 修复冷启动资料、重新下载文件关联、日常空状态及跨会话回调。校区按学校查找，学校服务按注册信息分发。
- 新增缓存归属、离线读取、冷启动资料、跨校校区和下载重试测试。实际 CI 结果见上方检查记录。真机覆盖安装、断网冷启动、校内账号联调与通知待验证。

## 1.3.33 / 127 · 多高校隔离

基于 `66a95fa`，分支 `refactor/school-boundaries-and-session-scope`，关联 [#106](https://github.com/ChenDNDN/Campora-Android/issues/106)、[PR #107](https://github.com/ChenDNDN/Campora-Android/pull/107) 和 [持续集成记录](https://github.com/ChenDNDN/Campora-Android/pull/107/checks)。

- 学校配置、教务模型、认证会话和页面分发分别经 `SchoolRegistry`、`school/api`、`SchoolSessionManager`、`AcademicDestination` 管理。新增学校需显式注册，未接入的服务默认不可用。
- 旧北邮频道与两校校区偏好沿用原键。实时导出仅使用当前账号数据。需再次导出已导入的文件时，先主动进入离线备份。备份格式仍为 v1，仅支持原有北邮数据源。
- 下载索引保留文件记录，不保存校内下载地址、来源网址和 Cookie。切校、退出认证或重启后，需从原页面重新下载。已完成文件仍可打开和分享。
- 验证以 PR 最新提交的 CI 结果为准。仍需真机验证两校登录、二次认证、切校后的网页与下载、日常频道排序和覆盖安装。未改变签名方案、应用标识或视觉主题。

## 1.3.27 / 121

基于 `main`（`1.3.26` / `abfc755`），经 [PR #99](https://github.com/ChenDNDN/Campora-Android/pull/99)（合并提交 `9a1b914`）发布 [v1.3.27](https://github.com/ChenDNDN/Campora-Android/releases/tag/v1.3.27)。完成全局设计系统统一、核心逻辑与交互修复及大文件拆分：

- **统一设计系统与公共组件**：扩展 `CampusPalette` 语义色（`success` / `warning` / `danger` / `link` / `disabled` / `pressed` / `selectedState`）与品牌专用色（浅色欢迎页副标题提深为 `#20765E`），清理全仓分散的 `#187449` / `#7DD7A0` 硬编码；新增 `CampusDesignTokens.kt`、`CampusComponents.kt`（含 `CampusVectorIcons`）与生命周期感知时钟 `CampusClock.kt`；移除 `settingsCapsule` 无效 `outline` 参数，重命名 `schoolAuthButtonSize()` → `campusPrimaryButtonSize()`。
- **欢迎页、认证流程与转场修复**：修复欢迎页与登录层触摸穿透（底层兄弟 `blockChromeTouches()`）；对齐非欢迎页 `authOverlay` 转场（底层原地淡出/淡入、登录层 5% 侧滑，保留欢迎页原地仅淡入淡出例外）；移除「正在打开 QQ 授权（绑定）」提示行，拆分 `qqBusy`/`emailBusy` 仅在满饱和 QQ 蓝按钮播转圈；欢迎页移除逐字震动、遵循系统动画开关、后台暂停动画、修正非实时文案；修复密码框 IME Next、密码显隐按步骤重置、密码切验证码返回路径、异步回调 `authAttemptGen` 守卫与密码规则文案。
- **首页、日常、功能、我的、设置与扫一扫**：首页公告去除阴影/渐变/彩边并支持普通公告内联折叠（「还有 X 条公告」），取消课程闪烁圆点与正常态「最近同步」；日常各频道统一 `CampusSegmentedControl` 与 `CampusRefreshButton`，修复作业 `nearestPending` 日期排序与重复计数、考试跨天更新与待考口径/明确结束时间判断、空教室 `countUniqueRooms` 去重与历史快照日期门控；重建功能页为 27dp 原生分组列表，统一展示名与内外箭头；我的页接入统一列表组件；权限管理从 `CampusScanner.kt` 迁出至 `PermissionSettingsPage.kt`；扫一扫结果卡去除多余阴影与重复复制按钮；头像按展示像素解码并禁用持久磁盘缓存。
- **大文件拆分**：拆分出 `AuthFormComponents.kt`、`AuthStepMotion.kt`、`WelcomeAnimatedScreen.kt`、`HomeNotices.kt`、`HomeCards.kt`、`BusAndMapPages.kt`、`MyPage.kt`、`PermissionSettingsPage.kt`。
- **自动化验证与发布**：本地及 CI 通过 `:app:testDebugUnitTest`（46 files / 180 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug` 与构建（[Actions Run 50442055629](https://github.com/ChenDNDN/Campora-Android/actions/runs/50442055629)）；iQOO 13 真机交互与视觉验收尚未实测（**未验证**）。

---

## 1.3.26 / 120

基于 `main`（`1.3.25` / `5c94397`），分支 `feat/brand-welcome-and-scanner-curtain-1.3.26`。完成欢迎页品牌纯色化、登录流固定顶栏与模糊对齐、扫一扫结果页重设计与上下帘幕展开/收起及相机快启优化：

- **欢迎页与登录流（`CampusAccountOnboarding.kt` / `CampusFixedHeader.kt` / `MainActivity.kt`）**：欢迎页只保留 Campora 官方品牌配色（`#F6F4EF` / `#0E4F43` 与 `#101917` / `#2EC492`）实现全屏协调色调；表单页叠加 `CampusPageHeaderBackdrop(78.dp)` + `.spatialBlur` 对齐设置页顶部模糊；`authOverlayOpen` 由根层 `CampusFixedHeader` 统一接管顶部 `48.dp` 按钮（固定原地不动、`≡` ↔ `←` 矢量形变、切页不消失）。
- **扫一扫（`CampusScanner.kt` / `PreviewStability.kt` / `PreviewStabilityTest.kt`）**：扫码成功保留底层暂停相机并用 `VerticalCurtainShape` 实现从上到下展开（`300ms`）与重新扫描从下到上收起（`260ms`）；结果页重构为 `27.dp` `settingsCapsule` 结果卡 + `54.dp` 操作胶囊 + 顶部模糊栏；新增 `PreviewReveal.fastScanner()`（`3 帧 / 55ms`）+ `80ms` 黑幕揭开加速启动。
- **自动化验证**：本地通过 `python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（46 files / 178 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug`（exit 0）与 `:app:assembleDebug`；真机交互与耗时尚未实测（未验证）。

---

## 1.3.25 / 119

扫一扫接入 ZXing-C++ Android 3.1.1，保留 ZXing Java 回退。相机连续对焦、同帧多码按距中心排序，普通帧与增强帧轮换。相册直接读取不透明 ARGB_8888 图片，透明图片合成白底灰度图。新增 Micro QR、rMQR、MicroPDF417 等格式，MaxiCode 仅适合端正单码图。未接入平台专有码。真机性能与识别率未量化。

---

## 1.3.24 / 118

基于 `main`（`1.3.23` / `7620ce7`），分支 `feat/onboarding-consistency-1.3.24`。完成欢迎页与登录/注册流 UI 组件、模糊滚动容器、返回按钮及全站 `PageMotion` 转场的彻底统一与无用代码清理：

- **组件与视觉统一（`brand_qq_symbol.png` / `CampusAccountOnboarding.kt` / `CampusFixedHeader.kt` / `CampusAppAccountPage.kt`）**：导出 `03_qq_symbol.psd` 至 `res/brand/drawable-nodpi/brand_qq_symbol.png` 并在 QQ 蓝栏直接展示（移除旧手绘 QQ 企鹅与无用导入）；全欢迎页与认证流按钮统一至 `54.dp` / `17.sp` 大胶囊（含「跳过」），表单输入框统一至 `54.dp` 胶囊框（`AuthCapsuleField`），密码规则卡片统一至 `27.dp` `settingsCapsule`；左上角返回按钮复用 `CampusHeaderBackDisc` 自绘 `26.dp` 矢量返回箭头；表单页启用与设置页一致的 `spatialBlur` 顶部模糊且 `AuthLegalFooter` 随内容滚动（无固定白边）；欢迎页按返回手势直接退出应用。
- **转场统一（`CampusAccountOnboarding.kt` / `MainActivity.kt`）**：`AuthStepMotionLayers` 为认证步骤间接入 `PageMotion` 5% 侧滑 + 50/50 淡入淡出弹簧动画，欢迎页相关切换保持原地不动仅淡入淡出，并为 `authOverlayOpen` 补齐侧滑 + 淡入淡出。
- **自动化验证**：本地通过 `python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（45 files / 172 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug`（exit 0）与 `:app:assembleDebug`；真机交互与视觉尚未实测（未验证）。

---

## 1.3.23 / 117

基于 `main`（`1.3.22` / `a3e7c6a`），分支 `feat/onboarding-polish-1.3.23`。完成首屏欢迎页与登录/注册流打磨及账户与安全统一跳转：

- **欢迎页与表单打磨（`CampusAccountOnboarding.kt` / `MainActivity.kt`）**：更换莫兰迪 3 组轮播色、第 4 句改「作业日程不错过」、修复长句挤压跳动圆点、背景加 `24.dp` 手账方格、按钮对齐 `48.dp` 规范、「使用 QQ 账户继续」改 QQ 蓝胶囊栏 + 红围巾企鹅图标、欢迎页禁用系统返回手势、改用不透明覆盖淡入淡出彻底防漏主页、表单居中 + 条款置底、输入框下方新增带圈小 `i` 错误提示。
- **账户与安全统一（`CampusAppAccountPage.kt` / `NativeSettings.kt` / `MainActivity.kt`）**：移除旧版未登录内嵌面板，未登录点击「账户与安全」直入全屏认证流，已登录退出/注销后自动返回「我的」页面。
- **自动化验证**：本地通过 `python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（45 files / 172 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug`（exit 0）与 `:app:assembleDebug`；真机视觉与手势交互尚未实测（未验证）。

---

## 1.3.22 / 116

基于 main `cf33b5a`（本地工作区，按要求暂未提交/推送）。完成全新首屏欢迎与多步骤邮箱 / QQ 认证流程、三份法务页面内容对齐与 Apple 风格重设计及 `Glasmio v0.1.7` 升级：

- **首屏欢迎与多步骤邮箱 / QQ 认证（`CampusAccountOnboarding.kt` / `CampusAppAccountPage.kt` / `CampusAccountDialogs.kt` / `CamporaCloudApi.kt` / `QqAccountRepository.kt` / `CampusHaptics.kt`）**：重构首屏欢迎页（通用校园轮播打字机动态头部 + 逐字 `CLOCK_TICK` 轻震动 + QQ / 邮箱 / 跳过 3 按钮面板）及「邮箱 → 验证码 → 设置密码 / 密码登录」多步骤流程，统一顶部左上角 `48dp` 返回槽位、QQ 隐私授权弹窗、「此时退出不会保存进度」与「稍后设置密码」确认，并在「账户与安全」复用同一套认证面板及支持无密码账户补设密码。
- **扫一扫界面（`CampusScanner.kt`）**：标题与左侧 `48dp` 返回按钮中线对齐（`17.sp` SemiBold），未授权相机与解码中状态改为 `24.dp` 圆角卡片 + 胶囊按钮，底部选图与手电筒抬高至 `28.dp` 并居中排列。
- **后端邮箱验证码（`Campora-Cloud/server/main.py`，本地未推送）**：新增 `/v1/auth/email/start`、`/verify`、`/complete` 与 `CAMPORA_SMTP_*` 发信支持（ECS 实发邮件**未验证**）。
- **客户端（`LegalWebPage.kt` / `assets/legal/*.html` / `LegalWebSyncTest.kt`）**：扩展 `LegalHtmlParser` 支持 `LegalBlock.Highlights` 2×2 摘要卡片、`normalizeVersion()` 同步替换页脚版本号；三份离线法务页内容同步最新 `1.3.22` 真实实现与 R8 说明。
- **官网（`Campora-Cloud/website/*.html`，本地未推送）**：修复 CSP 放行 `connect-src https://api.campora.cn`，顶部与底部版本同步刷新，正文采用 Apple 隐私中心极简卡片布局与目录 Scroll-Spy。
- **Liquid Glass 子模块升级（`Glasmio v0.1.7`）**：`third_party/glasmio` 切换至 `v0.1.7`（`43e47b5`），基于新版 `GlassBottomBar.kt` 重做 `gradle/glasmio-tab-icons.patch` 保留 `LocalNavigationLensIcon` 双态图标与回退裁剪，本地编译与单测通过，真机视觉与帧率表现待验收（未验证）。
- **自动化验证**：本地通过 `python scripts/prepare_sfcompose_sources.py`、`:app:testDebugUnitTest`（45 files / 172 tests 全通过，0 failures / 0 errors / 0 skipped）、`:app:lintDebug`（exit 0）与 `:app:assembleDebug`；真机、线上页面与 SMTP 实发邮件尚未实测（未验证）。

---

## 1.3.21 / 115

基于 main `478976a`（`fix/rooms-ucloud-and-campus-name`）。修复北邮沙河/西土城路空教室获取异常与校区命名、加固教学云 Cookie/localStorage 会话捕获，并同步更新官网法务页双端版本号与首页 1:1 手机预览框：
