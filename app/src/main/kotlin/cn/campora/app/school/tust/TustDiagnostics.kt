package cn.campora.app.school.tust

import cn.campora.app.school.SchoolErrorSection
import cn.campora.app.school.SchoolDiagnostics

internal object TustDiagnostics : SchoolDiagnostics {
    override val messages = linkedMapOf(
        "TUST-01" to "天津科技大学返回非预期地址，安全检查已终止请求。同域 HTTP 回跳仅升级到 HTTPS；不会向其他域名发送会话。若仍出现，请反馈发生步骤，不要发送含票据的完整链接。",
        "TUST-02" to "学校重定向异常或要求进一步认证。",
        "TUST-03" to "学校响应为空、过大或格式未识别。",
        "TUST-04" to "学校登录表单或密码加密参数发生变化。",
        "TUST-05" to "学校要求图片验证码，此类验证码暂未接入。",
        "TUST-06" to "无法明确识别当前二次认证类型，或学校要求尚未支持的验证方式。",
        "TUST-07" to "未进入已认证的个人中心。",
        "TUST-08" to "未能核实学校返回的真实姓名与匹配的学工号。",
        "TUST-09" to "二次认证会话失效，请返回账号登录重新认证。",
        "TUST-10" to "验证码发送过于频繁，请稍后重试。",
        "TUST-11" to "验证码格式不正确或学校未通过验证。",
        "TUST-SMS" to "学校未确认动态验证码发送，请检查绑定渠道后重试。",
        "TUST-HTTP" to "天津科技大学服务器返回 HTTP 错误。",
    )
    override val stages = listOf("TUST-NET", "TUST-SMS")
    override fun sections(networkCodes: (String) -> List<String>) = listOf(
        SchoolErrorSection("tust-login","TUST · 天津科技大学 · 登录","登录表单、跳转安全与个人中心。",listOf("TUST-01","TUST-02","TUST-03","TUST-04","TUST-07","TUST-08","TUST-HTTP")),
        SchoolErrorSection("tust-second","TUST · 二次认证","图片验证码、短信、动态口令和会话有效期。",listOf("TUST-05","TUST-06","TUST-09","TUST-10","TUST-11","TUST-SMS")),
        SchoolErrorSection("tust-network","TUST · 网络与连接","登录及二次认证网络异常。",networkCodes("TUST"))
    )

    override fun advice(code: String) = when (code) {
        "TUST-HTTP" -> "在浏览器检查学校官方服务是否可用；服务异常时稍后再试。"
        "TUST-04" -> "改用学校官方登录页，并反馈页面变更问题。"
        "TUST-01", "TUST-02" -> "在官方页面完成认证；不要绕过地址或安全校验。"
        "TUST-03" -> "确认学校服务正常；若仍出现，请反馈错误码，不要提交完整响应。"
        "TUST-07" -> "退出当前认证流程，重新从账号登录开始。"
        "TUST-08" -> "确认学校账号信息完整；若官方页面正常而应用仍失败，请反馈。"
        "TUST-05", "TUST-06" -> "使用学校官方页面完成当前不支持的验证方式。"
        "TUST-09" -> "返回账号登录，重新发起二次认证。"
        "TUST-10" -> "至少等待一分钟，并遵守学校的发送频率限制。"
        "TUST-11" -> "核对当前验证方式、验证码内容和有效期，再重试。"
        "TUST-SMS" -> "检查学校绑定的验证渠道，稍后重新获取验证码。"
        else -> null
    }
}
