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
    private val prefs=context.getSharedPreferences("mobile_academic_private_v1",Context.MODE_PRIVATE)
    private val alias="campus_mobile_academic_v1"
    private fun key():SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }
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
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString(nonce, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(record, Base64.encodeToString(bytes, Base64.NO_WRAP)).commit())
    }
    private fun readJson(record: String, nonce: String): JSONObject? {
        val bytes=prefs.getString(record,null)?:return null
        val iv=prefs.getString(nonce,null)?:return null
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)))
        return JSONObject(String(c.doFinal(Base64.decode(bytes,Base64.NO_WRAP)),Charsets.UTF_8))
    }

    fun read(account: String): MobileStoredSession? {
        val j = readJson("session", "iv") ?: return null
        if(j.text("account")!=account) { clear();return null }
        return MobileStoredSession(j.text("token").takeIf(::validMobileToken),j.text("password").takeIf { it.isNotEmpty() && it.length<=1024 },j.optBoolean("autoRefresh",true))
    }
    fun clear() { check(prefs.edit().clear().commit()) }
}
