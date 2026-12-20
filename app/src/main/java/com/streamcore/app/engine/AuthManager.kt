package com.streamcore.app.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.streamcore.app.engine.SecurityVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class AuthType {
    EMAIL,
    PHONE,
    GUEST,
}

data class UserSession(
    val userId: String,
    val identifier: String,
    val authType: AuthType,
    val isLoggedIn: Boolean = true,
)

class AuthManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("streamcore_auth", Context.MODE_PRIVATE)
    private val keyAlias = "streamcore_auth_key"

    private val _session = MutableStateFlow<UserSession?>(null)
    val session: StateFlow<UserSession?> = _session.asStateFlow()

    init {
        _session.value = loadSession()
    }

    fun isSupabaseConfigured(): Boolean {
        val url = SecurityVault.supabaseUrl()
        val key = SecurityVault.supabaseAnonKey()
        return url.startsWith("http", ignoreCase = true) &&
            !url.contains("your-project", ignoreCase = true) &&
            !key.contains("your-supabase", ignoreCase = true) &&
            key.isNotBlank()
    }

    suspend fun sendOtp(identifier: String, authType: AuthType): Result<Unit> =
        withContext(Dispatchers.IO) {
            val normalized = identifier.trim()
            if (!isValidIdentifier(normalized, authType)) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid email or phone number"))
            }
            if (!isSupabaseConfigured()) {
                return@withContext Result.success(Unit)
            }
            val url = SecurityVault.supabaseUrl().trimEnd('/') + "/auth/v1/otp"
            val body = JSONObject().apply {
                if (authType == AuthType.EMAIL) {
                    put("email", normalized)
                } else {
                    put("phone", normalized)
                }
            }.toString()
            val request = Request.Builder()
                .url(url)
                .header("apikey", SecurityVault.supabaseAnonKey())
                .header("Authorization", "Bearer ${SecurityVault.supabaseAnonKey()}")
                .header("Content-Type", "application/json")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            try {
                NetworkClient.shared.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(IOException("HTTP ${response.code}"))
                    }
                    Result.success(Unit)
                }
            } catch (error: Exception) {
                Result.failure(error)
            }
        }

    suspend fun verifyOtp(identifier: String, otp: String, authType: AuthType): Result<UserSession> =
        withContext(Dispatchers.IO) {
            val normalized = identifier.trim()
            if (!isValidIdentifier(normalized, authType)) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid email or phone number"))
            }
            if (otp.trim().length != 6) {
                return@withContext Result.failure(IllegalArgumentException("Enter the 6-digit code"))
            }
            if (!isSupabaseConfigured()) {
                if (otp.trim() != "123456") {
                    return@withContext Result.failure(IllegalArgumentException("Incorrect code"))
                }
                val session = UserSession(
                    userId = "local-$normalized",
                    identifier = normalized,
                    authType = authType,
                )
                _session.value = session
                persist(session)
                return@withContext Result.success(session)
            }
            val url = SecurityVault.supabaseUrl().trimEnd('/') + "/auth/v1/verify"
            val body = JSONObject().apply {
                if (authType == AuthType.EMAIL) {
                    put("email", normalized)
                    put("token", otp.trim())
                    put("type", "email")
                } else {
                    put("phone", normalized)
                    put("token", otp.trim())
                    put("type", "sms")
                }
            }.toString()
            val request = Request.Builder()
                .url(url)
                .header("apikey", SecurityVault.supabaseAnonKey())
                .header("Authorization", "Bearer ${SecurityVault.supabaseAnonKey()}")
                .header("Content-Type", "application/json")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            try {
                NetworkClient.shared.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(IOException("HTTP ${response.code}"))
                    }
                    val text = response.body?.string().orEmpty()
                    val json = runCatching { JSONObject(text) }.getOrNull()
                    val userObject = json?.optJSONObject("user")
                    val userId = userObject?.optString("id").orEmpty()
                        .ifBlank { json?.optString("id").orEmpty() }
                        .ifBlank { "supabase-$normalized" }
                    val session = UserSession(
                        userId = userId,
                        identifier = normalized,
                        authType = authType,
                    )
                    _session.value = session
                    persist(session)
                    Result.success(session)
                }
            } catch (error: Exception) {
                Result.failure(error)
            }
        }

    fun continueAsGuest(): UserSession {
        val session = UserSession(
            userId = "guest",
            identifier = "Guest User",
            authType = AuthType.GUEST,
        )
        _session.value = session
        persist(session)
        return session
    }

    fun signOut() {
        _session.value = null
        persist(null)
    }

    private fun isValidIdentifier(identifier: String, authType: AuthType): Boolean {
        if (authType == AuthType.EMAIL) {
            return identifier.contains("@") && identifier.contains(".") && identifier.length >= 5
        }
        val cleaned = identifier.replace(" ", "")
        return cleaned.matches(Regex("^\\+?[0-9]{10,15}$"))
    }

    private fun persist(session: UserSession?) {
        if (session == null) {
            prefs.edit().remove("session").apply()
            return
        }
        val json = JSONObject().apply {
            put("userId", session.userId)
            put("identifier", session.identifier)
            put("authType", session.authType.name)
            put("isLoggedIn", session.isLoggedIn)
        }.toString()
        prefs.edit().putString("session", encrypt(json)).apply()
    }

    private fun loadSession(): UserSession? {
        val raw = prefs.getString("session", null) ?: return null
        val jsonText = decrypt(raw) ?: return null
        return try {
            val json = JSONObject(jsonText)
            UserSession(
                userId = json.optString("userId"),
                identifier = json.optString("identifier"),
                authType = AuthType.valueOf(json.optString("authType", "GUEST")),
                isLoggedIn = json.optBoolean("isLoggedIn", true),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let {
            return it
        }
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String? {
        return try {
            val combined = Base64.decode(value, Base64.NO_WRAP)
            val iv = combined.copyOfRange(0, 12)
            val encrypted = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}
