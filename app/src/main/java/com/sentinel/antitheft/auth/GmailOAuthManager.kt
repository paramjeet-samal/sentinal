package com.sentinel.antitheft.auth

import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.sentinel.antitheft.BuildConfig
import com.sentinel.antitheft.security.EncryptedOAuthSession
import com.sentinel.antitheft.security.SecureSettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

sealed class OAuthResult {
    data class Success(val emailAddress: String) : OAuthResult()
    data class Failure(val reason: String) : OAuthResult()
}

class OAuthTokenException(
    message: String,
    val isRetryable: Boolean,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * Implements RFC 8252 OAuth 2.0 Authorization Code Flow with PKCE for Gmail API access.
 * Never requests or stores Gmail passwords; stores encrypted OAuth tokens via Android Keystore.
 */
class GmailOAuthManager(
    private val settingsStore: SecureSettingsStore
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isClientIdConfigured(): Boolean {
        val id = BuildConfig.GMAIL_OAUTH_CLIENT_ID.trim()
        return id.isNotEmpty() && id != PLACEHOLDER_CLIENT_ID
    }

    suspend fun createAuthorizationIntent(): Intent? {
        if (!isClientIdConfigured()) {
            Log.w(TAG, "Cannot start OAuth flow: GMAIL_OAUTH_CLIENT_ID is not configured.")
            return null
        }
        val codeVerifier = generateCodeVerifier()
        val codeChallenge = generateCodeChallenge(codeVerifier)
        val state = generateRandomState()

        settingsStore.savePendingPkce(verifier = codeVerifier, state = state)

        val authUri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", BuildConfig.GMAIL_OAUTH_CLIENT_ID.trim())
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", state)
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()

        Log.i(TAG, "Created Google OAuth 2.0 PKCE authorization intent for redirect=$REDIRECT_URI")
        return Intent(Intent.ACTION_VIEW, authUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun handleRedirectUri(uri: Uri): OAuthResult = withContext(Dispatchers.IO) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            Log.w(TAG, "OAuth redirect returned error=$error")
            return@withContext OAuthResult.Failure("Authorization cancelled or denied: $error")
        }

        val code = uri.getQueryParameter("code")
        val returnedState = uri.getQueryParameter("state")
        if (code.isNullOrBlank() || returnedState.isNullOrBlank()) {
            Log.w(TAG, "OAuth redirect missing code or state parameter")
            return@withContext OAuthResult.Failure("Missing authorization code in OAuth callback.")
        }

        val pending = settingsStore.consumePendingPkce()
            ?: return@withContext OAuthResult.Failure("OAuth session expired. Please retry connection.")

        val (verifier, expectedState) = pending
        if (returnedState != expectedState) {
            Log.e(TAG, "OAuth state mismatch; aborting token exchange.")
            return@withContext OAuthResult.Failure("OAuth state mismatch. Aborting for security.")
        }

        exchangeCodeForTokens(code = code, codeVerifier = verifier)
    }

    private suspend fun exchangeCodeForTokens(code: String, codeVerifier: String): OAuthResult =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder()
                .add("client_id", BuildConfig.GMAIL_OAUTH_CLIENT_ID.trim())
                .add("code", code)
                .add("code_verifier", codeVerifier)
                .add("redirect_uri", REDIRECT_URI)
                .add("grant_type", "authorization_code")
                .build()

            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(body)
                .build()

            val tokenExchange = runCatching {
                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val errMsg = extractOAuthError(raw)
                        Log.e(TAG, "OAuth token exchange HTTP ${response.code}: $errMsg")
                        return@use OAuthResult.Failure(
                            "Token exchange failed (${response.code}): $errMsg"
                        ) to null
                    }
                    val json = JSONObject(raw)
                    val accessToken = json.getString("access_token")
                    val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() }
                    val expiresInSec = json.optLong("expires_in", 3600L)
                    val expiresAtMillis = System.currentTimeMillis() + (expiresInSec - 60L).coerceAtLeast(60L) * 1000L

                    val email = fetchUserEmail(accessToken)
                        ?: return@use OAuthResult.Failure("Signed in, but could not verify Gmail address.") to null

                    val session = EncryptedOAuthSession(
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        expiresAtMillis = expiresAtMillis,
                        emailAddress = email
                    )
                    Log.i(TAG, "OAuth 2.0 session established for $email (hasRefreshToken=${refreshToken != null})")
                    OAuthResult.Success(email) to session
                }
            }.getOrElse { ex ->
                Log.e(TAG, "Network error during OAuth token exchange", ex)
                OAuthResult.Failure("Network error during OAuth exchange: ${ex.message ?: "Unknown error"}") to null
            }

            val (result, session) = tokenExchange
            if (session != null) {
                settingsStore.saveOAuthSession(session)
            }
            result
        }

    suspend fun getValidAccessToken(): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val session = settingsStore.getOAuthSession()
            ?: return@withContext Result.failure(
                OAuthTokenException("Gmail OAuth is not connected.", isRetryable = false)
            )

        if (System.currentTimeMillis() < session.expiresAtMillis) {
            return@withContext Result.success(session.accessToken to session.emailAddress)
        }

        val refreshToken = session.refreshToken
            ?: return@withContext Result.failure(
                OAuthTokenException(
                    "OAuth token expired and no refresh token is available. Reconnect Gmail.",
                    isRetryable = false
                )
            )

        if (!isClientIdConfigured()) {
            return@withContext Result.failure(
                OAuthTokenException("GMAIL_OAUTH_CLIENT_ID is not configured.", isRetryable = false)
            )
        }

        val body = FormBody.Builder()
            .add("client_id", BuildConfig.GMAIL_OAUTH_CLIENT_ID.trim())
            .add("refresh_token", refreshToken)
            .add("grant_type", "refresh_token")
            .build()

        val request = Request.Builder()
            .url(TOKEN_ENDPOINT)
            .post(body)
            .build()

        val refreshOutcome = try {
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractOAuthError(raw)
                    val isRetryable = response.code == 429 || response.code >= 500
                    Log.w(TAG, "OAuth token refresh failed HTTP ${response.code} (retryable=$isRetryable): $detail")
                    return@withContext Result.failure(
                        OAuthTokenException(
                            message = "Token refresh failed (${response.code}): $detail",
                            isRetryable = isRetryable
                        )
                    )
                }
                val json = JSONObject(raw)
                val newAccess = json.getString("access_token")
                val rotatedRefresh = json.optString("refresh_token").takeIf { it.isNotBlank() }
                val expiresInSec = json.optLong("expires_in", 3600L)
                val newExpiresAt = System.currentTimeMillis() + (expiresInSec - 60L).coerceAtLeast(60L) * 1000L
                session.copy(
                    accessToken = newAccess,
                    refreshToken = rotatedRefresh ?: session.refreshToken,
                    expiresAtMillis = newExpiresAt
                )
            }
        } catch (ioe: IOException) {
            Log.w(TAG, "Temporary network error refreshing OAuth token: ${ioe.message}")
            return@withContext Result.failure(
                OAuthTokenException("Temporary network error refreshing OAuth token: ${ioe.message}", isRetryable = true, cause = ioe)
            )
        } catch (ex: Exception) {
            Log.e(TAG, "Unexpected error refreshing OAuth token", ex)
            return@withContext Result.failure(
                OAuthTokenException("Token refresh error: ${ex.message ?: "Unknown error"}", isRetryable = false, cause = ex)
            )
        }

        settingsStore.saveOAuthSession(refreshOutcome)
        Log.i(TAG, "Refreshed Gmail OAuth access token for ${refreshOutcome.emailAddress}")
        Result.success(refreshOutcome.accessToken to refreshOutcome.emailAddress)
    }

    suspend fun disconnectAndRevoke() = withContext(Dispatchers.IO) {
        val session = settingsStore.getOAuthSession()
        val tokenToRevoke = session?.refreshToken ?: session?.accessToken
        if (!tokenToRevoke.isNullOrBlank()) {
            runCatching {
                val form = FormBody.Builder().add("token", tokenToRevoke).build()
                val req = Request.Builder().url(REVOKE_ENDPOINT).post(form).build()
                httpClient.newCall(req).execute().close()
                Log.i(TAG, "Revoked Gmail OAuth token with Google endpoint.")
            }.onFailure { err ->
                Log.w(TAG, "Remote OAuth revoke failed (local tokens still wiped): ${err.message}")
            }
        }
        settingsStore.clearOAuthSession()
    }

    private fun fetchUserEmail(accessToken: String): String? {
        val request = Request.Builder()
            .url(USERINFO_ENDPOINT)
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string().orEmpty()
                JSONObject(raw).optString("email").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun extractOAuthError(raw: String): String {
        return runCatching {
            val json = JSONObject(raw)
            json.optString("error_description").ifBlank { json.optString("error") }
        }.getOrDefault(raw.take(120))
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateRandomState(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    companion object {
        private const val TAG = "SentinelGmailOAuth"
        private const val PLACEHOLDER_CLIENT_ID = "YOUR_GOOGLE_OAUTH_CLIENT_ID"
        private const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        private const val REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke"
        private const val USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v2/userinfo"
        const val REDIRECT_URI = "com.sentinel.antitheft:/oauth2redirect"
        private const val SCOPES =
            "https://www.googleapis.com/auth/gmail.send https://www.googleapis.com/auth/userinfo.email"
    }
}
