package cu.picta.adminstudio.core.network

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import cu.picta.adminstudio.core.model.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SessionStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    private val prefs: SharedPreferences = createSecurePrefs(context)

    private val _user = MutableStateFlow<UserProfile?>(loadStoredUser())
    val user: StateFlow<UserProfile?> = _user.asStateFlow()

    private val _expiresAtMs = MutableStateFlow(prefs.getLong(KEY_EXPIRES_AT, 0L))
    val expiresAtMs: StateFlow<Long> = _expiresAtMs.asStateFlow()

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (ex: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences fallback triggered: ${ex.javaClass.simpleName}")
            context.getSharedPreferences(PREFS_NAME_FALLBACK, Context.MODE_PRIVATE)
        }
    }

    fun getAccessToken(): String? {
        val token = prefs.getString(KEY_ACCESS_TOKEN, null) ?: return null
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (expiresAt > 0L && System.currentTimeMillis() >= expiresAt) {
            clear()
            return null
        }
        return token
    }

    fun getRemainingSeconds(): Long {
        val exp = _expiresAtMs.value
        if (exp <= 0L) return 0L
        return ((exp - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
    }

    fun saveToken(accessToken: String, expiresInSeconds: Long) {
        val expiresAt = System.currentTimeMillis() + (expiresInSeconds * 1000L)
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putLong(KEY_EXPIRES_AT, expiresAt)
            .apply()
        _expiresAtMs.value = expiresAt
    }

    fun saveUser(profile: UserProfile) {
        prefs.edit()
            .putString(KEY_USER_JSON, json.encodeToString(profile))
            .apply()
        _user.value = profile
    }

    private fun loadStoredUser(): UserProfile? {
        val token = prefs.getString(KEY_ACCESS_TOKEN, null) ?: return null
        val exp = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (token.isBlank() || (exp > 0L && System.currentTimeMillis() >= exp)) {
            return null
        }
        val raw = prefs.getString(KEY_USER_JSON, null) ?: return null
        return try {
            json.decodeFromString<UserProfile>(raw)
        } catch (ex: Exception) {
            Log.w(TAG, "Failed to parse stored user profile: ${ex.javaClass.simpleName}")
            null
        }
    }

    fun clear() {
        prefs.edit().clear().apply()
        _user.value = null
        _expiresAtMs.value = 0L
    }

    companion object {
        private const val TAG = "SessionStore"
        private const val PREFS_NAME = "picta_secure_session"
        private const val PREFS_NAME_FALLBACK = "picta_session_fallback"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_EXPIRES_AT = "token_expires_at"
        private const val KEY_USER_JSON = "auth_user"
    }
}
