# 1.3.34 / 128 · 自动缓存与学校服务隔离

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

# 1.3.32 / 126（右上角连续矢量形变、日常频道点击修复、课表底部胶囊抽屉与作业/考试默认筛选优化）

- **首页 → 下载页右上角无缝连续矢量形变（`CampusFixedHeader.kt`）**：
  - 在 `CampusHeaderGeometry` 中新增 `HeaderGlyph.MoreVert`（三条匹配拓扑的圆形轮廓，与 `Plus`/`Info` 光学等高）；
  - 为 `HeaderMorphIcon` 增加 `overlay` / `overlayProgress`，在单个固定 `48dp` 圆盘内将 `+`（含菜单展开态 `−` 及设置页 `i`）连续形变为竖向三点 `⋮`，返回主页时反向展开，不再使用交叉淡入双图标；
  - 空记录时颜色随进度平滑插值至禁用灰；修复 `rightOpacity()` 计算，确保首页切到下载页时透明度恒为 `1f`，从无右上按钮的详情页进入时平滑淡入。
- **日常频道切换修复与箭头平滑度恢复（`MainActivity.kt` / `DailyPager.kt`）**：
  - 将 `dailyPager` 保持为单一稳定实例（仅随 `dailyVisit` 重建）并在 `dailyChannelKey` 变化时取消旧跳转任务、复位指示条覆盖状态及夹取页码，修复调整频道数量或顺序后点击无法切换的问题；
  - 左侧返回箭头恢复 `1.3.30` 平滑淡入公式（`revealDistance = (firstWidth - arrowSlotPx).coerceAtLeast(arrowSlotPx * .75f)`），保留点击切回首频道并滚回最左的行为。
- **课表底部截止作业胶囊与 50% 抽屉（`AcademicTimetable.kt` / `AcademicPages.kt`）**：
  - 课表卡片底部新增 `32.dp` 净空区域、细分隔线与居中胶囊（`X 项作业截止` / `今日无截止作业` / `当日无截止作业` / `未获取作业`，按状态使用琥珀 warning / 成功绿 / 中性灰）；
  - 点击胶囊弹出 50% 高度 `ModalBottomSheet`（行间 `CampusDivider`，无嵌套卡片），展示截止作业明细并提供「查看全部作业」入口；修正抽屉标题字体令牌为 `CampusTypography.sectionTitle`。
- **作业与考试默认筛选与胶囊顺序（`AcademicAssignmentsPage.kt` / `AcademicExamsPage.kt`）**：
  - 作业页默认选中「待完成」，顺序调整为 **待完成 → 已完成 → 全部**；
  - 考试页默认选中「待考」，顺序调整为 **待考 → 已结束 → 全部**。
- **验证**：
  - 本地通过 `:app:testDebugUnitTest`（47 suites / 183 tests / 0 failures / 0 errors / 0 skipped）、`:app:lintDebug` 与 `:app:assembleDebug`；
  - iQOO 13 真机验证 — **未验证**。

---

# 1.3.31 / 125（日常频道切换与滑动优化、课表当天截止作业、全局悬浮提示条、网页上传与功能页栈修复）

- **全站统一悬浮圆角提示条（`CampusFloatingToast.kt` / `MainActivity.kt` / `CampusDownloadsPage.kt` / `CampusAccountOnboarding.kt` / `CampusDownloadsRepository.kt`）**：
  - 新增统一 `CampusFloatingToastBar` 与 `CampusToastController`：错误提示 **4 秒**自动收起，非错误提示 **2 秒**自动收起，键盘弹出时距键盘 **`8.dp`**（之前的一半且不叠加 `safeBottom`），支持点击收起与「查看」操作；替换主页、下载页与登录页原有提示条；
  - `CampusDownloadsRepository` 改为结构化发出 `CampusDownloadNotice`，稳定触发「正在下载 / 下载完成 / 下载失败」悬浮提示。
- **下载页右上角单圆钮衔接与清空确认弹窗（`CampusFixedHeader.kt` / `MainActivity.kt` / `CampusDownloadsPage.kt`）**：
  - 在 `CampusFixedHeader` 内复用单一固定 `48dp` 右上角圆钮，主页 `+` 与下载页纯 `⋮`（空列表置灰不可点）原地切换，不做交叉渐变、无双圆钮阴影重叠；
  - 将「清空记录」`SchoolConfirmationCard` 确认弹窗提升至 `MainActivity` 根层，确保稳定弹出且不被遮挡。
- **教学云网页会话刷新与文件上传支持（`BuptWebSessionBridge.kt` / `BuptWebViewerPage.kt` / `Data.kt` / `BuptUcloudAndSessionTest.kt`）**：
  - `ucloudLocalStorageSeedJs` 改为覆盖过期/不一致的 `iClass-token` / `saber-access-token` / `iClass-uuid`；`seedUcloudSession` 检测到会话过期时清除旧 Cookie；`casWrappedUrl` 剥离 `#/` 哈希片段经 `ucloud` 根域完成 CAS 后再跳回目标路由；进入教学云前先静默刷新会话；
  - 实现 `WebChromeClient.onShowFileChooser` 系统文件选择器上传（单选/多选、按 `accept` 过滤 MIME、启用 `allowContentAccess = true`、取消/失败/销毁安全释放回调）；补充 `webFileChooserResolvesExtensionsAndWildcards` 回归测试。
- **日常页频道栏、流畅度、默认顺序与课表底部截止作业（`DailyPager.kt` / `MainActivity.kt` / `AcademicPages.kt` / `BusinessNavigationTest.kt` / `DailyChannelPolicyTest.kt`）**：
  - 返回箭头严格等到左侧首频道文字完全淡出左边缘后再淡入，并在下一频道抵达箭头右边缘前完全显示；点击返回箭头同步滚回最左侧并切回首频道页；
  - 频道下方横线改为 Draw 阶段绘制的单一连续滑动胶囊指示条（移除 `layout`/`measure` 阶段状态写入，消除滑动重排重组）；
  - `HorizontalPager` 启用 `beyondViewportPageCount = 1`、`snapPositionalThreshold = 0.35f` 与手势结束卡滞吸附看门狗；跨多个频道点击改为 `scrollToPage` + 轻快淡入淡出（不经过中间页），仅真实手指拖拽（`DragInteraction.Start`）时打断跳转；
  - 默认频道顺序调整为 **课程表、作业、考试、空教室、班车**，并同步更新对应单元测试；
  - 课表最下方新增当天截止作业分组（周视图看今天、日视图随选中日期变化，展示全部当天截止作业并区分待提交 / 已提交，无数据与无截止明确区分）。
- **「功能」页页面栈与导航一致性（`CampusHubPages.kt` / `MainActivity.kt` / `CampusMotionController.kt`）**：
  - 已认证 BUPT 的「教学云」显示普通向右箭头 `>`（匹配进入内置网页），未认证 / 其他学校仍显示 `↗` 外链箭头；
  - 所有非根级详情页顶栏居中显示页面标题；再次点击底部当前主标签可一键重置回根页；
  - `CampusRouteStack.navigate` 增加栈内去重回退，避免详情页间重复压栈循环。
- **验证**：
  - 本地通过 `:app:testDebugUnitTest`（47 suites / 183 tests / 0 failures / 0 errors / 0 skipped）、`:app:lintDebug` 与 `:app:assembleDebug`；
  - iQOO 13 真机验证 — **未验证**。

---

# 1.3.30 / 124（欢迎页转场统一与对勾停留修复、下载顶栏与文件名解码修复、云平台与校园通知网页修复）

- **欢迎页、登录流程转场与提示条（`MainActivity.kt` / `AuthStepMotion.kt` / `CampusAccountOnboarding.kt`）**：
  - 修复 `MainActivity` 在 `qqState.profile` 到达首帧就提前调用 `markAccountOnboardingSeen()` 打断成功动画的竞态；总停留时间调整为 `700ms`（完整 `360ms` 圆环→对勾绘制 + 约 `340ms` 停留）；
  - 将欢迎页统一视为 A 类主页面：`欢迎页 ↔ 主页` 改为类比扫一扫的 `320ms FastOutSlowInEasing` 原地淡出盖层（底层主页保持不透明无闪烁，顶栏 `≡` / `+` 随 `1 - p` 柔和淡入，消除首帧硬弹）；`欢迎页 ↔ 表单页` 与 `欢迎页内表单页 → 主页` 统一走 `PageMotion.scalar()` + `5%` 横向位移 + `50/50` 淡入淡出交接；
  - `AuthStepMotionLayers` 外层容器始终保持不透明 `.background(bg)`（修复 `p = 0.50` 时漏出主页）；移除取消时误执行的 `finally` 状态清空，确保中途反向切换平滑接续；`showOnboarding` 期间固定 `headerMorphBack = 1f`，左上角圆钮以纯 `←` 淡入，退出表单页至主页时才做 `← → ≡` 形变；
  - 将登录 / 注册表单 4 个步骤内联的 `AuthStatusHint` 改为 `.imePadding()` 底部悬浮圆角提示条（非错误提示 `3.2s` 自动收起，支持点击关闭），弹出与消失时整页完全静止。
- **应用内下载顶栏固定与文件名解码（`CampusDownloadsPage.kt` / `MainActivity.kt` / `CampusDownloadsRepository.kt` / `CampusDownloadsTest.kt`）**：
  - 将根层 `CampusFixedHeader` 抬升至 `downloadsActive` 之上并合并 `downloadsAnim.value`，使左上角单一 `48dp` 圆钮固定原地做 `≡ ↔ ←` 平滑形变；新增非滑动的 `CampusDownloadsTopRightOverflow`，右上角 `⋮` 溢出菜单独立固定原地淡入淡出；
  - 增强 `Content-Disposition` 文件名解码：支持普通 `filename="..."` 里的百分号编码、带语言标签与字符集的 `filename*=`、RFC 2047、`ISO-8859-1`→`UTF-8` 乱码恢复及保留 `+` 号；服务端返回含 `` / `???` 的破损文件名时优先保留正常的 `fallbackName`；补充 4 组回归测试用例。
- **云平台与校园通知内置网页（`Data.kt` / `BuptWebSessionBridge.kt` / `BuptWebViewerPage.kt`）**：
  - 暴露 `currentTeachingSession()` 并在打开 `ucloud.bupt.edu.cn` 时将 `iClass-token` / `iClass-uuid` / `saber-access-token` 注入 Cookie 与 `localStorage`（Cookie 编码空格替换 `+` 为 `%20`，回调使用 `rememberUpdatedState` 防止读到旧会话）；
  - 为无会话的教学云与带 CAS Cookie 的校园通知（`mymob.bupt.edu.cn`）补充 `auth.bupt.edu.cn` SSO 入口封装（`casWrappedUrl`）；
  - 增加主帧 `onReceivedError`、`onReceivedSslError` 与 `onRenderProcessGone` 错误页面及「重新加载」操作。
- **验证**：
  - 本地通过 `:app:testDebugUnitTest`（47 suites / 182 tests / 0 failures / 0 errors / 0 skipped）、`:app:lintDebug` 与 `:app:assembleDebug`；
  - iQOO 13 真机验证（转场手感、对勾时长、悬浮提示、下载顶栏与重下中文文件名、`ucloud` / `mymob` 网页打开）— **未验证**。
