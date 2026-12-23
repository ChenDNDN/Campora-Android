package cn.campora.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Shared AndroidKeyStore AES-256-GCM vault with automatic self-healing on invalidated keys.
 *  When a TEE/KeyMint reset or OS upgrade invalidates an alias, unreadable ciphertext and the
 *  broken key are cleared and regenerated once so login never becomes permanently bricked. */
internal class KeyStoreAesGcmVault(
    private val context: Context,
    private val prefsName: String,
    private val keyAlias: String
) {
    private val prefs by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }

    private fun deleteKeyEntry() {
        runCatching { keyStore().deleteEntry(keyAlias) }
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun getOrCreateKey(): SecretKey {
        val store = keyStore()
        val existing = runCatching { store.getKey(keyAlias, null) as? SecretKey }.getOrNull()
        return existing ?: generateKey()
    }

    private fun isKeyInvalidation(error: Throwable): Boolean =
        error is KeyPermanentlyInvalidatedException ||
            error is UnrecoverableKeyException ||
            error is AEADBadTagException ||
            error is GeneralSecurityException

    fun encrypt(plain: String, aad: ByteArray? = null): String {
        val bytes = plain.toByteArray(Charsets.UTF_8)
        return try {
            encryptWithKey(getOrCreateKey(), bytes, aad)
        } catch (e: Throwable) {
            if (!isKeyInvalidation(e)) throw e
            deleteKeyEntry()
            encryptWithKey(generateKey(), bytes, aad)
        }
    }

    private fun encryptWithKey(key: SecretKey, plain: ByteArray, aad: ByteArray?): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        if (aad != null) cipher.updateAAD(aad)
        val encrypted = cipher.doFinal(plain)
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    /** Returns null if absent or unreadable (self-healing by clearing stale ciphertext/key). */
    fun decryptOrClear(encoded: String?, prefKeyToRemove: String? = null, aad: ByteArray? = null): String? {
        if (encoded.isNullOrBlank()) return null
        val sep = encoded.indexOf(':')
        if (sep <= 0) {
            prefKeyToRemove?.let { prefs.edit().remove(it).apply() }
            return null
        }
        return try {
            val iv = Base64.decode(encoded.substring(0, sep), Base64.NO_WRAP)
            val data = Base64.decode(encoded.substring(sep + 1), Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            if (aad != null) cipher.updateAAD(aad)
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (e: Throwable) {
            if (isKeyInvalidation(e)) {
                deleteKeyEntry()
                recordVaultClearedNotice()
            }
            prefKeyToRemove?.let { prefs.edit().remove(it).apply() }
            null
        }
    }

    fun readString(key: String, aad: ByteArray? = null): String? =
        decryptOrClear(prefs.getString(key, null), prefKeyToRemove = key, aad = aad)

    fun writeString(key: String, value: String, aad: ByteArray? = null) {
        val cipherText = encrypt(value, aad)
        prefs.edit().putString(key, cipherText).apply()
    }

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
        deleteKeyEntry()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private val pendingNotice = AtomicBoolean(false)

        /** Marked once when unreadable encrypted credentials are purged during self-healing. */
        fun recordVaultClearedNotice() {
            pendingNotice.set(true)
        }

        /** Consumes the one-time notice flag so UI can inform the user to sign in again. */
        fun consumeVaultClearedNotice(): Boolean = pendingNotice.getAndSet(false)
    }
}
