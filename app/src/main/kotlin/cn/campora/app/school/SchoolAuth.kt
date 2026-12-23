package cn.campora.app.school

import cn.campora.app.school.registry.SchoolRegistry

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class TeachingSession(
    val identity: SchoolIdentity,
    val access: String,
    val refresh: String,
    val expiresAt: Long,
    val userId: String = ""
)

internal data class SchoolIdentity(val studentId: String, val name: String, val verifiedAt: Long, val schoolId: String)

internal data class PersistedSsoCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/",
    val expiresAt: Long,
    val secure: Boolean = true,
    val httpOnly: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject()
        .put("n", name).put("v", value).put("d", domain).put("p", path)
        .put("e", expiresAt).put("s", secure).put("h", httpOnly)

    fun isValid(now: Long): Boolean =
        name.isNotBlank() && value.isNotBlank() && domain.isNotBlank() && expiresAt > now

    companion object {
        fun fromJson(obj: JSONObject): PersistedSsoCookie? {
            val n = obj.optString("n").trim()
            val v = obj.optString("v")
            val d = obj.optString("d").trim()
            if (n.isBlank() || v.isBlank() || d.isBlank()) return null
            return PersistedSsoCookie(
                name = n,
                value = v,
                domain = d,
                path = obj.optString("p", "/").ifBlank { "/" },
                expiresAt = obj.optLong("e", 0L),
                secure = obj.optBoolean("s", true),
                httpOnly = obj.optBoolean("h", true)
            )
        }
    }
}

internal class SchoolLoginException(val friendly: String) : Exception(friendly)
internal class SchoolSessionExpired : Exception()

/** Device-local AndroidKeyStore AES-256-GCM encrypted school identity, SSO cookies, and optional auth password.
 *  CAS one-time tickets are never stored. */
internal class SchoolIdentityStore(context: Context) {
    private val prefs = context.getSharedPreferences("school_identity_private", Context.MODE_PRIVATE)
    private val alias = "campus_school_identity_v1"
    private val lock = Any()

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }

    private fun deleteKeyEntry() {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) } }
    }

    private fun isKeyInvalidation(error: Throwable): Boolean =
        error is android.security.keystore.KeyPermanentlyInvalidatedException ||
            error is java.security.UnrecoverableKeyException ||
            error is javax.crypto.AEADBadTagException ||
            error is java.security.GeneralSecurityException

    private fun encryptAndStore(valueKey: String, ivKey: String, payload: JSONObject) {
        val rawBytes = payload.toString().toByteArray(Charsets.UTF_8)
        val (iv, encrypted) = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.iv to cipher.doFinal(rawBytes)
        } catch (e: Throwable) {
            if (!isKeyInvalidation(e)) throw e
            deleteKeyEntry()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.iv to cipher.doFinal(rawBytes)
        }
        check(
            prefs.edit()
                .putString(ivKey, Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString(valueKey, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .commit()
        )
    }

    private fun decryptJson(valueKey: String, ivKey: String): JSONObject? {
        val value = prefs.getString(valueKey, null) ?: return null
        val iv = prefs.getString(ivKey, null) ?: return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            JSONObject(String(cipher.doFinal(Base64.decode(value, Base64.NO_WRAP)), Charsets.UTF_8))
        } catch (e: Throwable) {
            if (isKeyInvalidation(e)) {
                deleteKeyEntry()
                cn.campora.app.data.KeyStoreAesGcmVault.recordVaultClearedNotice()
            }
            prefs.edit().remove(valueKey).remove(ivKey).apply()
            null
        }
    }

    /** A late refresh must never recreate a cleared identity or replace a different account. */
    fun updateSessionIfCurrent(
        identity: SchoolIdentity,
        session: TeachingSession?,
        cookies: List<PersistedSsoCookie>?,
        isCurrent: () -> Boolean
    ): Boolean = synchronized(lock) {
        val stored = read() ?: return@synchronized false
        if (!isCurrent() || stored.schoolId != identity.schoolId || stored.studentId != identity.studentId) {
            return@synchronized false
        }
        save(identity, session, cookies)
        true
    }

    fun save(
        identity: SchoolIdentity,
        session: TeachingSession? = null,
        ssoCookies: List<PersistedSsoCookie>? = null
    ) = synchronized(lock) {
        val existing = runCatching { readJson() }.getOrNull()
        val json = JSONObject()
            .put("id", identity.studentId)
            .put("name", identity.name)
            .put("at", identity.verifiedAt)
            .put("school", identity.schoolId)
        session?.let {
            json.put("access", it.access)
                .put("refresh", it.refresh)
                .put("expires", it.expiresAt)
                .put("ucloudUserId", it.userId)
        }
        val cookiesToKeep = ssoCookies ?: run {
            if (existing?.optString("school", SchoolRegistry.legacyIdentitySchoolId) == identity.schoolId &&
                existing.optString("id") == identity.studentId
            ) {
                parseCookies(existing.optJSONArray("ssoCookies"))
            } else emptyList()
        }
        if (cookiesToKeep.isNotEmpty()) {
            val arr = JSONArray()
            cookiesToKeep.forEach { arr.put(it.toJson()) }
            json.put("ssoCookies", arr)
        }
        encryptAndStore("identity", "iv", json)
    }

    private fun parseCookies(arr: JSONArray?): List<PersistedSsoCookie> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let(PersistedSsoCookie::fromJson)
        }
    }

    private fun readJson(): JSONObject? = decryptJson("identity", "iv")

    fun read(): SchoolIdentity? = synchronized(lock) {
        readJson()?.let {
            SchoolIdentity(it.getString("id"), it.getString("name"), it.getLong("at"), it.optString("school", SchoolRegistry.legacyIdentitySchoolId))
        }
    }

    fun readSession(expectedSchoolId: String): TeachingSession? = synchronized(lock) {
        readJson()?.let { json ->
            val access = json.optString("access")
            val refresh = json.optString("refresh")
            val expiry = json.optLong("expires")
            if (access.isBlank() || expiry <= 0) null
            else if (json.optString("school", SchoolRegistry.legacyIdentitySchoolId) != expectedSchoolId) null
            else TeachingSession(
                identity = SchoolIdentity(json.getString("id"), json.getString("name"), json.getLong("at"), expectedSchoolId),
                access = access,
                refresh = refresh,
                expiresAt = expiry,
                userId = json.optString("ucloudUserId").trim()
            )
        }
    }

    fun readSsoCookies(schoolId: String, now: Long = System.currentTimeMillis()): List<PersistedSsoCookie> = synchronized(lock) {
        val json = readJson() ?: return@synchronized emptyList()
        if (json.optString("school", SchoolRegistry.legacyIdentitySchoolId) != schoolId) return@synchronized emptyList()
        parseCookies(json.optJSONArray("ssoCookies")).filter { it.isValid(now) }
    }

    fun saveAuthPassword(schoolId: String, studentId: String, password: String) = synchronized(lock) {
        require(schoolId.isNotBlank() && studentId.isNotBlank() && password.length in 1..1024)
        val payload = JSONObject()
            .put("school", schoolId)
            .put("id", studentId)
            .put("pwd", password)
        encryptAndStore("auth_pwd", "auth_pwd_iv", payload)
    }

    fun readAuthPassword(schoolId: String, studentId: String): String? = synchronized(lock) {
        val json = runCatching { decryptJson("auth_pwd", "auth_pwd_iv") }.getOrNull() ?: return@synchronized null
        if (json.optString("school") != schoolId || json.optString("id") != studentId) return@synchronized null
        json.optString("pwd").takeIf { it.isNotEmpty() }
    }

    fun hasSavedAuthPassword(schoolId: String, studentId: String): Boolean =
        readAuthPassword(schoolId, studentId) != null

    fun clearAuthPassword() {
        synchronized(lock) {
            check(prefs.edit().remove("auth_pwd").remove("auth_pwd_iv").commit())
        }
    }

    fun begin(): String = synchronized(lock) {
        val state = UUID.randomUUID().toString()
        check(prefs.edit().putString("pending", state).putLong("started", System.currentTimeMillis()).commit())
        state
    }

    fun consume(state: String): Boolean = synchronized(lock) {
        val expected = prefs.getString("pending", null)
        val age = System.currentTimeMillis() - prefs.getLong("started", 0)
        if (expected == null || state != expected || age !in 0L..600000L) return@synchronized false
        prefs.edit().remove("pending").remove("started").commit()
    }

    fun clear() {
        synchronized(lock) {
            check(prefs.edit().clear().commit())
            deleteKeyEntry()
        }
    }
}

