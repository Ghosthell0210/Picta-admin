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
import java.security.KeyStore

enum class SessionStorageStatus {
    ENCRYPTED,
    RECOVERED_ENCRYPTED,
    MEMORY_ONLY_NO_PERSISTENCE
}

enum class StorageFailureKind {
    CORRUPTED_KEY_OR_CIPHERTEXT,
    TRANSIENT_OR_UNAVAILABLE
}

interface SessionKeyValueStore {
    fun getString(key: String): String?
    fun getLong(key: String, defaultValue: Long): Long
    fun putToken(token: String, expiresAtMs: Long)
    fun putString(key: String, value: String)
    fun clear()
}

class InMemorySessionKeyValueStore : SessionKeyValueStore {
    private val strings = mutableMapOf<String, String>()
    private val longs = mutableMapOf<String, Long>()

    override fun getString(key: String): String? = strings[key]

    override fun getLong(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue

    override fun putToken(token: String, expiresAtMs: Long) {
        strings[SessionStore.KEY_ACCESS_TOKEN] = token
        longs[SessionStore.KEY_EXPIRES_AT] = expiresAtMs
    }

    override fun putString(key: String, value: String) {
        strings[key] = value
    }

    override fun clear() {
        strings.clear()
        longs.clear()
    }
}

private class SharedPrefsSessionKeyValueStore(
    private val prefs: SharedPreferences
) : SessionKeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun getLong(key: String, defaultValue: Long): Long = prefs.getLong(key, defaultValue)

    override fun putToken(token: String, expiresAtMs: Long) {
        prefs.edit()
            .putString(SessionStore.KEY_ACCESS_TOKEN, token)
            .putLong(SessionStore.KEY_EXPIRES_AT, expiresAtMs)
            .apply()
    }

    override fun putString(key: String, value: String) {
        prefs.edit()
            .putString(key, value)
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }
}

data class SessionStorageInitResult(
    val store: SessionKeyValueStore,
    val status: SessionStorageStatus,
    val notice: String? = null
)

class SessionStore internal constructor(
    initResult: SessionStorageInitResult,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(createFailClosedStorage(context))

    private val json = Json { ignoreUnknownKeys = true }
    private val store: SessionKeyValueStore = initResult.store

    val storageStatus: SessionStorageStatus = initResult.status
    val storageNotice: String? = initResult.notice

    private val _user = MutableStateFlow<UserProfile?>(loadStoredUser())
    val user: StateFlow<UserProfile?> = _user.asStateFlow()

    private val _expiresAtMs = MutableStateFlow(
        if (_user.value != null || store.getString(KEY_ACCESS_TOKEN)?.isNotBlank() == true) {
            loadValidExpiresAt()
        } else {
            0L
        }
    )
    val expiresAtMs: StateFlow<Long> = _expiresAtMs.asStateFlow()

    private fun loadValidExpiresAt(): Long {
        val exp = store.getLong(KEY_EXPIRES_AT, 0L)
        return if (exp > 0L && clockMs() >= exp) 0L else exp
    }

    fun getAccessToken(): String? {
        val token = store.getString(KEY_ACCESS_TOKEN) ?: run {
            if (_user.value != null || _expiresAtMs.value != 0L) clear()
            return null
        }
        if (token.isBlank()) {
            clear()
            return null
        }
        val expiresAt = store.getLong(KEY_EXPIRES_AT, 0L)
        if (expiresAt > 0L && clockMs() >= expiresAt) {
            clear()
            return null
        }
        return token
    }

    fun getRemainingSeconds(): Long {
        val exp = _expiresAtMs.value
        if (exp <= 0L) return 0L
        return ((exp - clockMs()) / 1000L).coerceAtLeast(0L)
    }

    fun saveToken(accessToken: String, expiresInSeconds: Long) {
        val expiresAt = clockMs() + (expiresInSeconds * 1000L)
        store.putToken(accessToken, expiresAt)
        _expiresAtMs.value = expiresAt
    }

    fun saveUser(profile: UserProfile) {
        if (getAccessToken() == null) {
            clear()
            return
        }
        store.putString(KEY_USER_JSON, json.encodeToString(profile))
        _user.value = profile
    }

    private fun loadStoredUser(): UserProfile? {
        val token = store.getString(KEY_ACCESS_TOKEN) ?: return null
        val exp = store.getLong(KEY_EXPIRES_AT, 0L)
        if (token.isBlank() || (exp > 0L && clockMs() >= exp)) {
            return null
        }
        val raw = store.getString(KEY_USER_JSON) ?: return null
        return try {
            json.decodeFromString<UserProfile>(raw)
        } catch (ex: Exception) {
            Log.w(TAG, "Failed to parse stored user profile: ${ex.javaClass.simpleName}")
            null
        }
    }

    fun clear() {
        store.clear()
        _user.value = null
        _expiresAtMs.value = 0L
    }

    companion object {
        private const val TAG = "SessionStore"
        private const val PREFS_NAME = "picta_secure_session"
        private const val LEGACY_PLAINTEXT_PREFS_NAME = "picta_session_fallback"
        internal const val KEY_ACCESS_TOKEN = "access_token"
        internal const val KEY_EXPIRES_AT = "token_expires_at"
        internal const val KEY_USER_JSON = "auth_user"

        internal fun classifyStorageException(ex: Throwable): StorageFailureKind {
            val causes = generateSequence(ex) { it.cause }.take(8)
            for (cause in causes) {
                val fqcn = cause.javaClass.name
                val simple = cause.javaClass.simpleName
                val msg = cause.message.orEmpty().lowercase()

                if (fqcn == "javax.crypto.AEADBadTagException" ||
                    fqcn == "javax.crypto.BadPaddingException" ||
                    fqcn == "java.security.UnrecoverableKeyException" ||
                    fqcn == "java.security.InvalidKeyException" ||
                    fqcn == "android.security.keystore.KeyPermanentlyInvalidatedException" ||
                    simple == "InvalidProtocolBufferException"
                ) {
                    return StorageFailureKind.CORRUPTED_KEY_OR_CIPHERTEXT
                }
                if (cause is java.security.GeneralSecurityException &&
                    (msg.contains("decryption failed") || msg.contains("aead") || msg.contains("keyset") || msg.contains("invalidated"))
                ) {
                    return StorageFailureKind.CORRUPTED_KEY_OR_CIPHERTEXT
                }
            }
            return StorageFailureKind.TRANSIENT_OR_UNAVAILABLE
        }

        internal fun initializeWithRecovery(
            openEncrypted: () -> SessionKeyValueStore,
            wipeCorruptedEncryptedState: () -> Unit,
            onRecoveryWarning: (String) -> Unit = { msg -> Log.w(TAG, msg) }
        ): SessionStorageInitResult {
            val firstFailure = try {
                return SessionStorageInitResult(
                    store = openEncrypted(),
                    status = SessionStorageStatus.ENCRYPTED
                )
            } catch (ex: Exception) {
                ex
            }

            if (classifyStorageException(firstFailure) == StorageFailureKind.TRANSIENT_OR_UNAVAILABLE) {
                onRecoveryWarning(
                    "Encrypted session store temporarily unavailable (${firstFailure.javaClass.simpleName}); preserving disk state and using volatile in-memory session only."
                )
                return SessionStorageInitResult(
                    store = InMemorySessionKeyValueStore(),
                    status = SessionStorageStatus.MEMORY_ONLY_NO_PERSISTENCE,
                    notice = "Almacenamiento cifrado temporalmente no disponible: la sesión actual solo vive en memoria."
                )
            }

            onRecoveryWarning(
                "Corrupted encrypted session detected (${firstFailure.javaClass.simpleName}); resetting encrypted store."
            )
            try {
                wipeCorruptedEncryptedState()
            } catch (wipeEx: Exception) {
                onRecoveryWarning("Failed cleaning corrupted encrypted state: ${wipeEx.javaClass.simpleName}")
            }

            return try {
                SessionStorageInitResult(
                    store = openEncrypted(),
                    status = SessionStorageStatus.RECOVERED_ENCRYPTED,
                    notice = "El almacén cifrado de sesión se reinició tras corrupción de clave. Inicia sesión nuevamente."
                )
            } catch (secondEx: Exception) {
                onRecoveryWarning(
                    "Encrypted session store unavailable after recovery (${secondEx.javaClass.simpleName}); using volatile in-memory session only."
                )
                SessionStorageInitResult(
                    store = InMemorySessionKeyValueStore(),
                    status = SessionStorageStatus.MEMORY_ONLY_NO_PERSISTENCE,
                    notice = "Almacenamiento cifrado no disponible en este dispositivo: la sesión solo vive en memoria y se cerrará al salir de la app."
                )
            }
        }

        private fun createFailClosedStorage(context: Context): SessionStorageInitResult {
            // Remove any legacy unencrypted fallback preferences from prior builds.
            try {
                context.deleteSharedPreferences(LEGACY_PLAINTEXT_PREFS_NAME)
            } catch (ex: Exception) {
                Log.w(TAG, "Unable to delete legacy fallback prefs: ${ex.javaClass.simpleName}")
            }

            return initializeWithRecovery(
                openEncrypted = {
                    val masterKey = MasterKey.Builder(context)
                        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                        .build()
                    val encryptedPrefs = EncryptedSharedPreferences.create(
                        context,
                        PREFS_NAME,
                        masterKey,
                        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                    )
                    SharedPrefsSessionKeyValueStore(encryptedPrefs)
                },
                wipeCorruptedEncryptedState = {
                    context.deleteSharedPreferences(PREFS_NAME)
                    try {
                        val keyStore = KeyStore.getInstance("AndroidKeyStore")
                        keyStore.load(null)
                        if (keyStore.containsAlias(MasterKey.DEFAULT_MASTER_KEY_ALIAS)) {
                            keyStore.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
                        }
                    } catch (ksEx: Exception) {
                        Log.w(TAG, "Keystore alias cleanup warning: ${ksEx.javaClass.simpleName}")
                    }
                }
            )
        }
    }
}

