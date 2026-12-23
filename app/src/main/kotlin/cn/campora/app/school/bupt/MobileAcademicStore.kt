package cn.campora.app.school.bupt

import cn.campora.app.school.api.*
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import cn.campora.app.data.*

internal data class MobileStoredSession(val token:String?,val password:String?,val autoRefresh:Boolean)
internal class MobileAcademicStore(context:Context) {
    private val vault = KeyStoreAesGcmVault(context, "mobile_academic_private_v1", "campus_mobile_academic_v1")
    private val prefs by lazy { context.getSharedPreferences("mobile_academic_private_v1", Context.MODE_PRIVATE) }

    fun save(account:String,token:String?,password:String?,autoRefresh:Boolean) {
        require(token==null || validMobileToken(token))
        require(password==null || password.length in 1..1024)

        val json=JSONObject().put("account",account).put("autoRefresh",autoRefresh)
        token?.let { json.put("token",it) }
        password?.let { json.put("password",it) }
        write("session", "iv", json)
    }

    fun saveResults(state: MobileAcademicState) {
        write("results", "resultsIv", MobileAcademicCache.encode(state))
    }

    fun readResults(account: String): MobileAcademicState? {
        val data = readJson("results", "resultsIv") ?: return null
        return MobileAcademicCache.restore(data, account)
    }

    private fun write(record: String, nonce: String, json: JSONObject) {
        vault.writeString("${record}_v2", json.toString())
        prefs.edit().remove(nonce).remove(record).apply()
    }
    private fun readJson(record: String, nonce: String): JSONObject? {
        val v2 = vault.readString("${record}_v2")
        if (v2 != null) return runCatching { JSONObject(v2) }.getOrNull()
        val bytes = prefs.getString(record, null) ?: return null
        val iv = prefs.getString(nonce, null) ?: return null
        val decrypted = vault.decryptOrClear("$iv:$bytes") ?: run {
            prefs.edit().remove(nonce).remove(record).apply()
            return null
        }
        return runCatching { JSONObject(decrypted) }.getOrNull()
    }

    fun read(account: String): MobileStoredSession? {
        val j = readJson("session", "iv") ?: return null
        if(j.text("account")!=account) { clear();return null }
        return MobileStoredSession(j.text("token").takeIf(::validMobileToken),j.text("password").takeIf { it.isNotEmpty() && it.length<=1024 },j.optBoolean("autoRefresh",true))
    }
    fun clear() { vault.clearAll() }
}
