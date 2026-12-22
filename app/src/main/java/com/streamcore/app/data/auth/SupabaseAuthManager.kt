package com.streamcore.app.data.auth

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.streamcore.app.AppConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.ktor.client.engine.android.Android
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class AuthResult(
    val ok: Boolean,
    val signedIn: Boolean,
    val message: String?
)

/**
 * StreamCore authentication backed by Supabase Auth (email + password).
 * The supabase-kt SDK persists the session on disk, so the user stays signed in
 * across app restarts.
 */
object SupabaseAuthManager {
    private const val TAG = "SupabaseAuth"

    private val client: SupabaseClient by lazy {
        createSupabaseClient(
            supabaseUrl = AppConfig.SUPABASE_URL,
            supabaseKey = AppConfig.SUPABASE_ANON_KEY
        ) {
            install(Auth) {
                autoLoadFromStorage = true
                alwaysAutoRefresh = true
            }
            httpEngine = Android.create()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false

    var email by mutableStateOf<String?>(null)
        private set
    var displayName by mutableStateOf<String?>(null)
        private set
    var userId by mutableStateOf<String?>(null)
        private set
    var isSignedIn by mutableStateOf(false)
        private set
    var isRestoring by mutableStateOf(true)
        private set

    fun init() {
        if (started) return
        started = true
        scope.launch {
            try {
                client.auth.sessionStatus.collect { status ->
                    when (status) {
                        is SessionStatus.Authenticated -> applySession(status.session)
                        is SessionStatus.NotAuthenticated -> clearSession()
                        is SessionStatus.Initializing -> isRestoring = true
                        else -> isRestoring = false
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Session restore failed: ${e.message}")
                isRestoring = false
            }
        }
    }

    private fun applySession(session: io.github.jan.supabase.auth.user.UserSession) {
        val user = session.user
        email = user?.email
        userId = user?.id
        val metaName = user?.userMetadata?.get("display_name")?.jsonPrimitive?.contentOrNull
        displayName = metaName?.takeIf { it.isNotBlank() }
            ?: email?.substringBefore("@")?.replaceFirstChar { it.uppercase() }
        isSignedIn = user != null
        isRestoring = false
    }

    private fun clearSession() {
        email = null
        displayName = null
        userId = null
        isSignedIn = false
        isRestoring = false
    }

    suspend fun signIn(emailInput: String, password: String): AuthResult {
        val trimmed = emailInput.trim()
        if (trimmed.isEmpty() || !trimmed.contains("@")) {
            return AuthResult(false, false, "Enter a valid email address.")
        }
        if (password.isEmpty()) {
            return AuthResult(false, false, "Enter your password.")
        }
        return try {
            client.auth.signInWith(Email) {
                this.email = trimmed
                this.password = password
            }
            AuthResult(true, true, null)
        } catch (e: Exception) {
            Log.w(TAG, "Sign in failed: ${e.message}")
            AuthResult(false, false, friendlyError(e))
        }
    }

    suspend fun signUp(emailInput: String, password: String, name: String): AuthResult {
        val trimmed = emailInput.trim()
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            return AuthResult(false, false, "Enter your name.")
        }
        if (trimmed.isEmpty() || !trimmed.contains("@")) {
            return AuthResult(false, false, "Enter a valid email address.")
        }
        if (password.length < 6) {
            return AuthResult(false, false, "Password must have at least 6 characters.")
        }
        return try {
            client.auth.signUpWith(Email) {
                this.email = trimmed
                this.password = password
                data = buildJsonObject {
                    put("display_name", cleanName)
                }
            }
            val hasSession = try {
                client.auth.currentSessionOrNull() != null
            } catch (_: Exception) {
                false
            }
            if (hasSession) {
                AuthResult(true, true, "Welcome to StreamCore, $cleanName!")
            } else {
                AuthResult(
                    true,
                    false,
                    "Account created. Check your email to confirm it, then sign in."
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sign up failed: ${e.message}")
            AuthResult(false, false, friendlyError(e))
        }
    }

    suspend fun signOut() {
        try {
            client.auth.signOut()
        } catch (e: Exception) {
            Log.w(TAG, "Sign out failed: ${e.message}")
        }
        clearSession()
    }

    private fun friendlyError(e: Exception): String {
        val raw = (e.message ?: "").lowercase()
        val cause = (e.cause?.message ?: "").lowercase()
        val text = "$raw $cause"
        return when {
            text.contains("invalid login credentials") || text.contains("invalid_credentials") ->
                "Incorrect email or password."
            text.contains("already registered") || text.contains("already been registered") ||
                text.contains("user_already_exists") || text.contains("email exists") ->
                "An account with this email already exists. Sign in instead."
            text.contains("email not confirmed") || text.contains("email_not_confirmed") ->
                "Confirm your email first. Check your inbox for the link."
            text.contains("weak_password") || text.contains("password should be") || text.contains("at least 6") ->
                "Password is too weak. Use at least 6 characters."
            text.contains("rate limit") || text.contains("too many") ->
                "Too many attempts. Wait a minute and try again."
            text.contains("unable to resolve host") || text.contains("failed to connect") ||
                text.contains("timeout") || text.contains("unknownhost") || text.contains("network") ->
                "Cannot reach the sign-in server. Check your internet connection."
            else -> e.message?.takeIf { it.isNotBlank() } ?: "Something went wrong. Try again."
        }
    }
}
