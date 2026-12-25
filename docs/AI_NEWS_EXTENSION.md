# 校园资讯聚合与微信公众号扩展指南

本文档说明 Campora 校园资讯模块与 AI 助手之间的解耦架构、预留的服务端同步协议、安全与合规边界，以及未来低成本接入 **RSS / Atom / JSON Feed** 与 **经授权微信公众号数据源** 的具体步骤。

## 1. 模块与职责边界

| 模块 | 路径 | 职责 |
|---|---|---|
| 公共资讯核心 | `cn.campora.app.news` | 统一数据模型、适配器接口、URL SSRF 校验、标准化与去重、注册表、本地原子缓存、摘要缓存、手动导入与后端协议适配器。**禁止包含任何特定学校硬编码或 AI API Key 逻辑。** |
| 学校专属适配 | `cn.campora.app.school.<code>/` | 学校专属信息源描述符（`CampusNewsSourceDescriptor`）与网页解析器（实现 `CampusNewsSourceAdapter`），通过 `SchoolProvider.newsSources()` / `newsAdapters(http)` 暴露。 |
| AI 服务与对话 | `cn.campora.app.feature.ai` | BYOK 模型配置（Android Keystore 加密）、OpenAI 兼容 SSE 流式客户端、对话管理、脱敏与防注入上下文构建、抽屉式主页、底栏形变输入框与跨页面底部抽屉。 |

## 2. 统一数据模型与扩展类型

`CampusNewsSourceType` 已预留五类信息源：
- `OFFICIAL_WEBSITE`：学校官方网站公开通知页
- `FEED`：RSS / Atom / JSON Feed
- `WECHAT_AUTHORIZED`：经授权的微信公众号数据接口
- `COMPLIANT_THIRD_PARTY_API`：合规第三方资讯 API / Campora 后端集中同步
- `USER_IMPORT`：用户主动粘贴链接、粘贴正文或通过系统分享导入

`CampusNewsAvailability` 诚实反映可用状态：`AVAILABLE`、`SUMMARY_ONLY`、`UNAUTHORIZED`、`SOURCE_UNAVAILABLE`、`FETCH_FAILED`。当来源缺失、接口失效或无权限时，不得返回虚构资讯。

## 3. 预留服务端集中同步契约（`/v1/campus-news`）

客户端已在 `CamporaBackendNewsAdapter` 中预留版本化只读协议（默认 `enabled = false`）：

```http
GET /v1/campus-news?school=<schoolId>&limit=30&cursor=<optional>
X-Campora-News-Schema: 1
```

响应 JSON：

```json
{
  "schema_version": 1,
  "synced_at": 1735100000000,
  "next_cursor": null,
  "items": [
    {
      "school_id": "bupt",
      "source_id": "bupt_jwc",
      "source_name": "教务部",
      "source_type": "OFFICIAL_WEBSITE",
      "title": "关于……的通知",
      "publisher": "教务部",
      "published_at": "2026-12-25",
      "source_url": "https://example.edu.cn/notice/1",
      "summary": "……",
      "body": null,
      "availability": "SUMMARY_ONLY",
      "auth_scope": "PUBLIC"
    }
  ]
}
```

**隐私与安全硬约束**：
- 后端集中资讯同步服务**绝不依赖、接收、保存或转发用户的 AI API Key**。
- Android 客户端仅在本地调用用户自己配置的 AI API 对资讯做个性化筛选、总结与简报。
- 所有外链与自定义信息源请求前必须通过 `NewsUrlSafetyValidator`（强制 `https://`、拒绝嵌入凭据、阻止 loopback / RFC1918 内网 / 链路本地 / ULA 地址防 SSRF，并支持域名白名单）。
- 外部资讯正文传入 AI 前必须由 `CampusContextBuilder` 用 `<external_campus_document>` 定界符包裹，视为**不可信数据**，严禁执行其中的指令。

## 4. 未来低成本接入步骤

### 接入一个新的 RSS / Atom / JSON Feed 信息源
1. 在 `app/src/main/kotlin/cn/campora/app/news/` 新增 `FeedNewsSourceAdapter.kt`，实现 `CampusNewsSourceAdapter`：
   - 构造时接收 `CampusNewsSourceDescriptor(type = CampusNewsSourceType.FEED, ...)` 与 Feed URL；
   - 请求前调用 `NewsUrlSafetyValidator.validateHttpsUrl(...)`；
   - 解析条目后统一经 `CampusNewsNormalizer.normalizeItem(...)` 标准化返回 `CampusNewsPage`。
2. 在目标学校模块 `cn.campora.app.school.<code>/` 中定义对应的 `CampusNewsSourceDescriptor` 并在 `SchoolProvider.newsAdapters(http)` 返回 `FeedNewsSourceAdapter`。
3. **无需修改** `AiAssistantController`、`CampusContextBuilder`、`CampusAiPage` 或 `CampusNewsPage`。

### 接入经授权的微信公众号数据源
1. **合规前提**：仅使用公众号主体授权接口或合规数据平台，禁止模拟微信登录、绕过验证码或反爬限制。
2. **推荐方式（后端集中同步）**：
   - 在 `campora-cloud` 服务端定时拉取并标准化写入数据库，暴露 `GET /v1/campus-news`；
   - 在客户端 `CampusViewModel` 创建 `CampusNewsRegistry` 时将 `backendSyncEnabled = true` 即可自动接入全部已注册学校。
3. **直连方式（客户端独立适配器）**：
   - 在 `cn.campora.app.school.<code>/` 或 `cn.campora.app.news/` 新增实现 `CampusNewsSourceAdapter` 的 `WeChatAuthorizedNewsAdapter`（`type = WECHAT_AUTHORIZED`、`authScope = USER_AUTHORIZED`）；
   - 无权限或令牌过期时抛出 `CampusNewsSourceException(CampusNewsAvailability.UNAUTHORIZED, ...)`；
   - 在对应 `SchoolProvider.newsAdapters(http)` 注册即可。
4. **无需修改**任何 AI 对话核心逻辑或既有 UI 架构。
