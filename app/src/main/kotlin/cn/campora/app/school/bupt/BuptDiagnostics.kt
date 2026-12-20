package cn.campora.app.school.bupt

import cn.campora.app.school.SchoolErrorSection
import cn.campora.app.school.SchoolDiagnostics

internal object BuptDiagnostics : SchoolDiagnostics {
    override val messages = linkedMapOf(
        "LOGIN-01" to "北邮登录页面返回 HTTP 错误。检查网络和学校服务状态。",
        "LOGIN-02" to "北邮登录表单未识别，学校页面可能已更新。",
        "LOGIN-03" to "学校未签发登录票据。检查学工号、密码或学校是否要求额外验证。",
        "LOGIN-04" to "学校要求进一步认证或返回非预期地址。",
        "LOGIN-05" to "学校没有返回有效认证票据。",
        "CAS-02" to "学校票据校验接口返回 HTTP 错误。",
        "CAS-03" to "学校身份校验响应无法安全解析。",
        "CAS-04" to "学校拒绝票据校验，请重新认证。",
        "CAS-05" to "学校未返回完整姓名和学工号。",
    )
    override val stages = listOf("AUTH-NET", "CAS-NET")
    override fun canonical(code: String) = when {
        code.startsWith("LOGIN-") || code.startsWith("CAS-") -> "BUPT-$code"
        code.startsWith("AUTH-NET-") -> "BUPT-NET-" + code.removePrefix("AUTH-NET-")
        else -> null
    }
    override fun sections(networkCodes: (String) -> List<String>) = listOf(
        SchoolErrorSection("bupt-login","BUPT · 北京邮电大学 · 登录","账号、密码、登录页面及学校签发票据。",(1..5).map { "BUPT-LOGIN-0"+it }),
        SchoolErrorSection("bupt-cas","BUPT · 票据与身份校验","CAS 回调、学校身份响应和授权属性。",(2..5).map { "BUPT-CAS-0"+it }),
        SchoolErrorSection("bupt-network","BUPT · 网络与连接","登录及票据校验阶段的网络异常。",networkCodes("BUPT")),
    )

    override fun advice(code: String) = when (code) {
        "LOGIN-01", "CAS-02" -> "在浏览器检查学校官方服务是否可用；服务异常时稍后再试。"
        "LOGIN-02" -> "改用学校官方登录页，并反馈页面变更问题。"
        "LOGIN-03", "LOGIN-05" -> "核对学工号、密码及官方登录结果；若需要额外验证，请使用学校官方页面。"
        "LOGIN-04" -> "在官方页面完成认证；不要绕过地址或安全校验。"
        "CAS-03" -> "确认学校服务正常；若仍出现，请反馈错误码，不要提交完整响应。"
        "CAS-04" -> "退出当前认证流程，重新从账号登录开始。"
        "CAS-05" -> "确认学校账号信息完整；若官方页面正常而应用仍失败，请反馈。"
        else -> null
    }
}
