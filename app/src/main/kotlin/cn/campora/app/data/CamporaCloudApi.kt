package cn.campora.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import cn.campora.app.BuildConfig

internal interface CamporaCloudGateway {
    suspend fun registerWithEmail(
        email: String,
        password: String,
        nickname: String = ""
    ): Result<CamporaCloudAuthResult>

    suspend fun loginWithEmail(
        identifier: String,
        password: String
    ): Result<CamporaCloudAuthResult>

    suspend fun startEmailAuth(
        email: String,
        preferCode: Boolean = false
    ): Result<EmailAuthStartResult> = Result.failure(UnsupportedOperationException("email_start_unsupported"))

    suspend fun verifyEmailCode(
        email: String,
        code: String
    ): Result<EmailCodeVerifyResult> = Result.failure(UnsupportedOperationException("email_verify_unsupported"))

    suspend fun completeEmailSignup(
        email: String,
        signupToken: String,
        password: String = ""
    ): Result<CamporaCloudAuthResult> = Result.failure(UnsupportedOperationException("email_complete_unsupported"))

    suspend fun syncQqLogin(accessToken: String): Result<CamporaCloudAuthResult>
    suspend fun bindEmail(token: String, email: String, password: String): Result<CamporaCloudUser>
    suspend fun bindQq(token: String, accessToken: String): Result<CamporaCloudUser>
    suspend fun unbindEmail(token: String): Result<CamporaCloudUser>
    suspend fun unbindQq(token: String): Result<CamporaCloudUser>
    suspend fun updateNickname(token: String, nickname: String): Result<CamporaCloudUser>
    suspend fun uploadAvatar(token: String, imageBase64: String): Result<CamporaCloudUser>
    suspend fun deleteAvatar(token: String): Result<CamporaCloudUser>
    suspend fun restoreQqAvatar(token: String): Result<CamporaCloudUser>
    suspend fun changePassword(
        token: String,
        currentPassword: String,
        newPassword: String
    ): Result<Int>

    suspend fun fetchSessions(token: String): Result<Pair<Int, Int>>
    suspend fun revokeOtherSessions(token: String): Result<Int>
    suspend fun fetchMe(token: String): Result<CamporaCloudUser>
    suspend fun fetchCosmetics(token: String): Result<UserCosmeticsState> =
        Result.failure(UnsupportedOperationException("cosmetics_unsupported"))
    suspend fun updateCosmetics(token: String, ringId: String?, nameplateId: String?): Result<UserCosmeticsState> =
        Result.failure(UnsupportedOperationException("cosmetics_unsupported"))
    suspend fun fetchInbox(token: String): Result<UserInboxState> =
        Result.failure(UnsupportedOperationException("inbox_unsupported"))
    suspend fun markAllInboxRead(token: String): Result<UserInboxState> =
        Result.failure(UnsupportedOperationException("inbox_unsupported"))
    suspend fun markInboxRead(token: String, messageId: Long): Result<UserInboxState> =
        Result.failure(UnsupportedOperationException("inbox_unsupported"))
    suspend fun claimInboxMessage(token: String, messageId: Long): Result<InboxClaimResult> =
        Result.failure(UnsupportedOperationException("inbox_unsupported"))
    suspend fun deleteInboxMessage(token: String, messageId: Long): Result<UserInboxState> =
        Result.failure(UnsupportedOperationException("inbox_unsupported"))
    suspend fun logoutCloud(token: String): Boolean
    suspend fun deleteCloudAccount(token: String): Result<Unit>
    suspend fun fetchAppVersion(): Result<CamporaAppVersionInfo>
    suspend fun fetchNotices(): Result<List<CamporaCloudNotice>>
}

private inline fun <T> runCloudCatching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }

internal class CamporaCloudClient(
    private val baseUrl: String = BuildConfig.CAMPORA_API_BASE_URL,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : CamporaCloudGateway {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private fun url(path: String): String {
        val cleanBase = CamporaCloudCodec.safeHttpsUrl(baseUrl.trimEnd('/'))
            ?: error("invalid_api_base_url")
        return cleanBase + path
    }

    private suspend fun executeJson(req: Request): String = suspendCancellableCoroutine { cont ->
        val call = http.newCall(req)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) cont.resumeWith(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            if (!cont.isCancelled) {
                                cont.resumeWith(
                                    Result.failure(
                                        CamporaCloudApiException(resp.code, CamporaCloudCodec.parseErrorDetail(body))
                                    )
                                )
                            }
                        } else if (!cont.isCancelled) {
                            cont.resumeWith(Result.success(body))
                        }
                    }
                } catch (t: Throwable) {
                    if (!cont.isCancelled) cont.resumeWith(Result.failure(t))
                }
            }
        })
    }

    override suspend fun registerWithEmail(
        email: String,
        password: String,
        nickname: String
    ): Result<CamporaCloudAuthResult> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject()
                .put("email", email.trim())
                .put("password", password)
                .put("nickname", nickname.trim())
                .toString()
            val req = Request.Builder()
                .url(url("/v1/auth/register"))
                .post(payload.toRequestBody(jsonMedia))
                .build()
            CamporaCloudCodec.parseAuthResult(executeJson(req))
        }
    }

    override suspend fun loginWithEmail(
        identifier: String,
        password: String
    ): Result<CamporaCloudAuthResult> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject()
                .put("identifier", identifier.trim())
                .put("password", password)
                .toString()
            val req = Request.Builder()
                .url(url("/v1/auth/login"))
                .post(payload.toRequestBody(jsonMedia))
                .build()
            CamporaCloudCodec.parseAuthResult(executeJson(req))
        }
    }

    override suspend fun startEmailAuth(
        email: String,
        preferCode: Boolean
    ): Result<EmailAuthStartResult> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject()
                .put("email", email.trim())
                .put("prefer_code", preferCode)
                .toString()
            val req = Request.Builder()
                .url(url("/v1/auth/email/start"))
                .post(payload.toRequestBody(jsonMedia))
                .build()
            val json = JSONObject(executeJson(req))
            val mode = when (json.optString("mode")) {
                "password" -> EmailAuthStartMode.PASSWORD
                "verify_login" -> EmailAuthStartMode.VERIFY_LOGIN
                else -> EmailAuthStartMode.VERIFY_REGISTER
            }
            EmailAuthStartResult(
                mode = mode,
                email = json.optString("email", email.trim().lowercase()).trim(),
                cooldownSeconds = json.optInt("cooldown", 60).coerceAtLeast(1)
            )
        }
    }

    override suspend fun verifyEmailCode(
        email: String,
        code: String
    ): Result<EmailCodeVerifyResult> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject()
                .put("email", email.trim())
                .put("code", code.trim())
                .toString()
            val req = Request.Builder()
                .url(url("/v1/auth/email/verify"))
                .post(payload.toRequestBody(jsonMedia))
                .build()
            val raw = executeJson(req)
            val json = JSONObject(raw)
            if (json.optString("action") == "authenticated") {
                EmailCodeVerifyResult.Authenticated(CamporaCloudCodec.parseAuthResult(raw))
            } else {
                EmailCodeVerifyResult.SetPassword(
                    email = json.optString("email", email.trim().lowercase()).trim(),
                    signupToken = json.getString("signup_token")
                )
            }
        }
    }

    override suspend fun completeEmailSignup(
        email: String,
        signupToken: String,
        password: String
    ): Result<CamporaCloudAuthResult> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject()
                .put("email", email.trim())
                .put("signup_token", signupToken)
                .put("password", password)
                .toString()
            val req = Request.Builder()
                .url(url("/v1/auth/email/complete"))
                .post(payload.toRequestBody(jsonMedia))
                .build()
            CamporaCloudCodec.parseAuthResult(executeJson(req))
        }
    }

    override suspend fun syncQqLogin(accessToken: String): Result<CamporaCloudAuthResult> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject().put("access_token", accessToken).toString()
            val req = Request.Builder()
                .url(url("/v1/auth/qq"))
                .post(payload.toRequestBody(jsonMedia))
                .build()
            CamporaCloudCodec.parseAuthResult(executeJson(req))
        }
    }

    override suspend fun bindEmail(
        token: String,
        email: String,
        password: String
    ): Result<CamporaCloudUser> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject()
                .put("email", email.trim())
                .put("password", password)
                .toString()
            val req = Request.Builder()
                .url(url("/v1/account/bind/email"))
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            CamporaCloudCodec.parseUserEnvelope(executeJson(req))
        }
    }

    override suspend fun bindQq(
        token: String,
        accessToken: String
    ): Result<CamporaCloudUser> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject().put("access_token", accessToken).toString()
            val req = Request.Builder()
                .url(url("/v1/account/bind/qq"))
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            CamporaCloudCodec.parseUserEnvelope(executeJson(req))
        }
    }

    override suspend fun unbindEmail(token: String): Result<CamporaCloudUser> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/account/bind/email"))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            CamporaCloudCodec.parseUserEnvelope(executeJson(req))
        }
    }

    override suspend fun unbindQq(token: String): Result<CamporaCloudUser> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/account/bind/qq"))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            CamporaCloudCodec.parseUserEnvelope(executeJson(req))
        }
    }

    override suspend fun updateNickname(token: String, nickname: String): Result<CamporaCloudUser> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject().put("nickname", nickname.trim()).toString()
            val req = Request.Builder()
                .url(url("/v1/account/profile"))
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            CamporaCloudCodec.parseUserEnvelope(executeJson(req))
        }
    }

    override suspend fun uploadAvatar(token: String, imageBase64: String): Result<CamporaCloudUser> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject().put("image_base64", imageBase64).toString()
            val req = Request.Builder()
                .url(url("/v1/me/avatar"))
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            CamporaCloudCodec.parseUserEnvelope(executeJson(req))
        }
    }

    override suspend fun deleteAvatar(token: String): Result<CamporaCloudUser> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/avatar"))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            CamporaCloudCodec.parseUserEnvelope(executeJson(req))
        }
    }

    override suspend fun restoreQqAvatar(token: String): Result<CamporaCloudUser> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/avatar/qq"))
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            CamporaCloudCodec.parseUserEnvelope(executeJson(req))
        }
    }

    override suspend fun changePassword(
        token: String,
        currentPassword: String,
        newPassword: String
    ): Result<Int> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = JSONObject()
                .put("current_password", currentPassword)
                .put("new_password", newPassword)
                .toString()
            val req = Request.Builder()
                .url(url("/v1/me/password"))
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            JSONObject(executeJson(req)).optInt("revoked_other_sessions", 0)
        }
    }

    override suspend fun fetchSessions(token: String): Result<Pair<Int, Int>> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/sessions"))
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            val json = JSONObject(executeJson(req))
            json.optInt("active_sessions", 1) to json.optInt("other_sessions", 0)
        }
    }

    override suspend fun revokeOtherSessions(token: String): Result<Int> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/sessions/revoke-others"))
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            JSONObject(executeJson(req)).optInt("revoked_sessions", 0)
        }
    }

    override suspend fun fetchMe(token: String): Result<CamporaCloudUser> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me"))
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            CamporaCloudCodec.parseUserEnvelope(executeJson(req))
        }
    }

    override suspend fun fetchCosmetics(token: String): Result<UserCosmeticsState> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/cosmetics"))
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            CosmeticsCodec.parse(executeJson(req))
        }
    }

    override suspend fun updateCosmetics(
        token: String,
        ringId: String?,
        nameplateId: String?
    ): Result<UserCosmeticsState> = withContext(ioDispatcher) {
        runCloudCatching {
            val payload = CosmeticsCodec.encodeEquip(ringId, nameplateId)
            val req = Request.Builder()
                .url(url("/v1/me/cosmetics"))
                .header("Authorization", "Bearer $token")
                .put(payload.toRequestBody(jsonMedia))
                .build()
            CosmeticsCodec.parse(executeJson(req))
        }
    }

    override suspend fun fetchInbox(token: String): Result<UserInboxState> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/inbox"))
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            InboxCodec.parse(executeJson(req))
        }
    }

    override suspend fun markAllInboxRead(token: String): Result<UserInboxState> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/inbox/read-all"))
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            InboxCodec.parse(executeJson(req))
        }
    }

    override suspend fun markInboxRead(token: String, messageId: Long): Result<UserInboxState> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/inbox/$messageId/read"))
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            InboxCodec.parse(executeJson(req))
        }
    }

    override suspend fun claimInboxMessage(token: String, messageId: Long): Result<InboxClaimResult> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/inbox/$messageId/claim"))
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            InboxCodec.parseClaimResult(executeJson(req))
        }
    }

    override suspend fun deleteInboxMessage(token: String, messageId: Long): Result<UserInboxState> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me/inbox/$messageId"))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            InboxCodec.parse(executeJson(req))
        }
    }

    override suspend fun logoutCloud(token: String): Boolean = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/auth/logout"))
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { it.isSuccessful || it.code == 401 }
        }.getOrDefault(false)
    }

    override suspend fun deleteCloudAccount(token: String): Result<Unit> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder()
                .url(url("/v1/me"))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 404) {
                    val body = resp.body?.string().orEmpty()
                    throw CamporaCloudApiException(resp.code, CamporaCloudCodec.parseErrorDetail(body))
                }
            }
        }
    }

    override suspend fun fetchAppVersion(): Result<CamporaAppVersionInfo> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder().url(url("/v1/app/version")).get().build()
            CamporaCloudCodec.parseAppVersion(executeJson(req))
        }
    }

    override suspend fun fetchNotices(): Result<List<CamporaCloudNotice>> = withContext(ioDispatcher) {
        runCloudCatching {
            val req = Request.Builder().url(url("/v1/notices")).get().build()
            CamporaCloudCodec.parseNotices(executeJson(req))
        }
    }
}
