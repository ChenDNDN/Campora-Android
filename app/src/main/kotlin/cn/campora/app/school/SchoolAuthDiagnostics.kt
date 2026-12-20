package cn.campora.app.school

/** Error codes deliberately contain no server payload, URL, credentials, tokens or cookies. */
internal fun schoolNetworkMessage(stage:String,error:Exception):String {
    val kind=when(error) {
        is java.net.UnknownHostException -> "DNS：无法解析学校域名"
        is java.net.SocketTimeoutException -> "TIMEOUT：连接学校超时"
        is javax.net.ssl.SSLException -> "TLS：学校 HTTPS 连接验证失败"
        is java.net.ConnectException -> "CONNECT：无法连接学校"
        is java.io.IOException -> "IO：学校网络请求失败"
        else -> "INTERNAL：认证客户端处理失败"
    }
    return canonicalSchoolMessage("$stage-$kind。请检查网络或提供此错误代码。")
}


internal interface SchoolDiagnostics {
    val messages: Map<String, String>
    val stages: List<String>
    fun canonical(code: String): String? = null
    fun sections(networkCodes: (String) -> List<String>): List<SchoolErrorSection>
    fun advice(code: String): String?
}

private val diagnostics = cn.campora.app.school.registry.SchoolRegistry.providers.mapNotNull { it.diagnostics }
private val legacySchoolErrorCatalog:Map<String,String> = diagnostics.flatMap { it.messages.toList() }.toMap() + linkedMapOf(
    "STORE-01" to "身份已返回，但本机加密保存失败。",
    "AUTH-OTHER" to "其他认证错误，例如学校未返回有效响应、教学云配置或认证请求状态异常。"
) + diagnostics.flatMap { it.stages }.flatMap { stage ->
    listOf("DNS" to "无法解析学校域名","TIMEOUT" to "连接学校超时",
        "TLS" to "HTTPS 证书或连接校验失败","CONNECT" to "无法连接学校",
        "IO" to "学校网络请求失败","INTERNAL" to "认证客户端内部处理失败")
        .map { (kind,detail) -> "$stage-$kind" to detail }
}.toMap()

/** Canonical public codes; old codes are accepted for historical reports. */
private fun canonicalSchoolCode(code:String):String=when {
    code=="STORE-01" -> "APP-STORE-01"
    code=="AUTH-OTHER" -> "APP-AUTH-OTHER"
    else -> diagnostics.firstNotNullOfOrNull { it.canonical(code) } ?: code
}
internal val schoolErrorCatalog:Map<String,String> = legacySchoolErrorCatalog.entries
    .associate { canonicalSchoolCode(it.key) to it.value }
private val legacyCodeByCanonical=legacySchoolErrorCatalog.keys.associateBy(::canonicalSchoolCode)
internal fun schoolErrorCode(status:String):String? {
    if(status.isBlank() || status.startsWith("验证码已发送") || status.startsWith("请获取并输入") ||
        status.startsWith("学校身份校验成功") || status.startsWith("学校会话刷新成功") ||
        status.startsWith("请在学校官方页面")) return null
    val prefix=status.substringBefore('：').substringBefore(':').trim()
    return canonicalSchoolCode(prefix).takeIf { it in schoolErrorCatalog } ?: "APP-AUTH-OTHER"
}
/** Convert only a known code at the beginning of a diagnostic, never touch its payload. */
internal fun canonicalSchoolMessage(status:String):String {
    val prefix=status.substringBefore('：').substringBefore(':').trim()
    val code=canonicalSchoolCode(prefix)
    return if(prefix!=code && code in schoolErrorCatalog) code+status.substring(prefix.length) else status
}
internal val schoolErrorGroups:Map<String,List<Map.Entry<String,String>>> =
    schoolErrorCatalog.entries.groupBy { it.key.substringBefore('-') }

internal data class SchoolErrorSection(val id:String,val title:String,val summary:String,val codes:List<String>)
private val networkKinds=setOf("DNS","TIMEOUT","TLS","CONNECT","IO","INTERNAL")
private fun networkCodes(prefix:String)=schoolErrorCatalog.keys.filter { it.startsWith(prefix+"-") && it.substringAfterLast('-') in networkKinds }
internal val schoolErrorSections:List<SchoolErrorSection> = listOf(
    SchoolErrorSection("app","APP · 通用与本机","本机存储及其他认证异常。",listOf("APP-STORE-01","APP-AUTH-OTHER")),
) + diagnostics.flatMap { it.sections(::networkCodes) }
/** A-Z indexes point to the first matching group; item zero is the intro. */
internal val schoolErrorIndex:Map<Char,Int> = schoolErrorSections.withIndex()
    .groupBy { it.value.codes.first().first() }.mapValues { (_,groups)->groups.first().index+1 }
internal fun schoolErrorAdvice(code:String):String = when(code.substringAfterLast('-')) {
    "DNS" -> "检查网络、校园网接入与域名解析；确认官方认证网页能否打开。"
    "TIMEOUT","CONNECT","IO" -> "切换可用网络，确认学校服务正常后稍候重试。"
    "TLS" -> "核对系统日期、时间和网络；不要关闭证书验证或安装不可信证书。"
    "INTERNAL" -> "重试一次；若持续出现，反馈错误码和操作步骤。"
    else -> {
        val legacy = legacyCodeByCanonical[code] ?: code
        if (legacy == "STORE-01") "检查本机存储空间及系统状态，重启应用后重试；不要清除数据作为首选。"
        else diagnostics.firstNotNullOfOrNull { it.advice(legacy) } ?: "重新认证一次，若仍失败请反馈错误码、学校和操作步骤。"
    }
}
