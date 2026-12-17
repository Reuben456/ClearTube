package com.cleartube.app.data.auth

import android.content.Context
import com.cleartube.app.data.remote.Http
import com.cleartube.app.data.remote.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.Request

@Serializable
data class GoogleAccount(val email: String, val name: String, val picture: String? = null)

@Serializable
private data class UserInfo(val email: String = "", val name: String = "", val picture: String? = null)

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val intervalSec: Int,
    val expiresAtMs: Long,
)

class AuthException(message: String) : Exception(message)

/**
 * Google login with the OAuth 2.0 *device flow* — the same "enter this code on google.com/device"
 * sign-in SmartTube uses. It needs no Play services and doesn't depend on the APK's signature, and
 * a refresh token keeps you signed in.
 *
 * Google requires each app to have its own OAuth client: create a free "TVs and Limited Input
 * devices" client (see README) and paste its ID and secret into Account → Setup once.
 */
class GoogleAuth(context: Context) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    private val _account = MutableStateFlow(loadAccount())
    val account: StateFlow<GoogleAccount?> = _account.asStateFlow()

    private val _configured = MutableStateFlow(clientId != null)
    val configured: StateFlow<Boolean> = _configured.asStateFlow()

    private val clientId get() = prefs.getString("client_id", null)
    private val clientSecret get() = prefs.getString("client_secret", null)
    val savedClientId: String get() = clientId.orEmpty()

    private var token: String? = null
    private var tokenExpiresAt = 0L

    fun saveClient(id: String, secret: String) {
        prefs.edit().putString("client_id", id.trim()).putString("client_secret", secret.trim()).apply()
        _configured.value = id.isNotBlank()
    }

    /** Step 1: ask Google for a short code the user enters at google.com/device. */
    suspend fun startDeviceLogin(): DeviceCode {
        val id = clientId ?: throw AuthException("Add your OAuth client first (Account → Setup).")
        val res = post("https://oauth2.googleapis.com/device/code", "client_id" to id, "scope" to SCOPES.joinToString(" "))
        res.err()?.let { throw AuthException(explain(it)) }
        return DeviceCode(
            deviceCode = res.str("device_code")!!,
            userCode = res.str("user_code")!!,
            verificationUrl = res.str("verification_url") ?: res.str("verification_uri") ?: "https://www.google.com/device",
            intervalSec = res.str("interval")?.toIntOrNull() ?: 5,
            expiresAtMs = System.currentTimeMillis() + (res.str("expires_in")?.toLongOrNull() ?: 1800) * 1000,
        )
    }

    /** Step 2: wait until the user approves on their browser. Returns when signed in. */
    suspend fun awaitDeviceLogin(code: DeviceCode) {
        var interval = code.intervalSec
        while (System.currentTimeMillis() < code.expiresAtMs) {
            delay(interval * 1000L)
            val res = post(
                "https://oauth2.googleapis.com/token",
                "client_id" to clientId!!, "client_secret" to clientSecret.orEmpty(),
                "device_code" to code.deviceCode, "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
            )
            when (res.err()) {
                null -> { onTokens(res); return }
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                else -> throw AuthException(explain(res.err()!!))
            }
        }
        throw AuthException("The code expired. Try again.")
    }

    private suspend fun onTokens(res: JsonObject) {
        token = res.str("access_token")
        tokenExpiresAt = System.currentTimeMillis() + ((res.str("expires_in")?.toLongOrNull() ?: 3600) - 120) * 1000
        res.str("refresh_token")?.let { prefs.edit().putString("refresh_token", it).apply() }
        val info = withContext(Dispatchers.IO) {
            val req = Request.Builder().url("https://www.googleapis.com/oauth2/v3/userinfo")
                .header("Authorization", "Bearer $token").build()
            Http.client.newCall(req).execute().use { json.decodeFromString<UserInfo>(it.body!!.string()) }
        }
        val acc = GoogleAccount(info.email, info.name.ifBlank { info.email.ifBlank { "Google account" } }, info.picture)
        prefs.edit().putString("account", json.encodeToString(GoogleAccount.serializer(), acc)).apply()
        _account.value = acc
    }

    /** A valid access token, refreshed automatically; null when signed out. */
    suspend fun accessToken(forceRefresh: Boolean = false): String? = mutex.withLock {
        if (_account.value == null) return null
        if (!forceRefresh && token != null && System.currentTimeMillis() < tokenExpiresAt) return token
        val refresh = prefs.getString("refresh_token", null) ?: return null
        val res = post(
            "https://oauth2.googleapis.com/token",
            "client_id" to clientId.orEmpty(), "client_secret" to clientSecret.orEmpty(),
            "refresh_token" to refresh, "grant_type" to "refresh_token",
        )
        if (res.err() == "invalid_grant") { clearSession(); return null } // revoked from Google account
        token = res.str("access_token") ?: return null
        tokenExpiresAt = System.currentTimeMillis() + ((res.str("expires_in")?.toLongOrNull() ?: 3600) - 120) * 1000
        token
    }

    suspend fun signOut() {
        val refresh = prefs.getString("refresh_token", null)
        clearSession()
        if (refresh != null) runCatching { post("https://oauth2.googleapis.com/revoke", "token" to refresh) }
    }

    private fun clearSession() {
        token = null
        _account.value = null
        prefs.edit().remove("account").remove("refresh_token").apply()
    }

    private suspend fun post(url: String, vararg fields: Pair<String, String>): JsonObject = withContext(Dispatchers.IO) {
        val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        Http.client.newCall(Request.Builder().url(url).post(body).build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            runCatching { json.parseToJsonElement(text) as JsonObject }.getOrElse { JsonObject(emptyMap()) }
        }
    }

    private fun JsonObject.str(k: String) = runCatching { get(k)?.jsonPrimitive?.content }.getOrNull()
    private fun JsonObject.err() = str("error")

    private fun explain(error: String) = when (error) {
        "invalid_client" -> "Google rejected the client ID/secret. Make sure you copied them from a \"TVs and Limited Input devices\" OAuth client."
        "unauthorized_client" -> "This OAuth client type can't use code sign-in. Create one of type \"TVs and Limited Input devices\"."
        "invalid_scope", "restricted_client" -> "Enable \"YouTube Data API v3\" in your Google Cloud project and add yourself as a test user."
        "access_denied" -> "Sign-in was cancelled or blocked. If Google said \"access blocked\", add your Gmail as a test user on the OAuth consent screen."
        "expired_token" -> "The code expired. Try again."
        else -> "Google sign-in failed ($error)."
    }

    private fun loadAccount(): GoogleAccount? = prefs.getString("account", null)?.let {
        runCatching { json.decodeFromString(GoogleAccount.serializer(), it) }.getOrNull()
    }

    companion object {
        val SCOPES = listOf("https://www.googleapis.com/auth/youtube", "openid", "email", "profile")
    }
}
