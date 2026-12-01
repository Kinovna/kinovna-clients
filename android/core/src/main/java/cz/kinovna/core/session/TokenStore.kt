package cz.kinovna.core.session

import android.content.Context
import android.util.AtomicFile
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Tokens of the logged-in device. */
@Serializable
data class Tokens(
    val accessToken: String,
    val refreshToken: String,
    val deviceId: String,
)

/**
 * Token storage. [current] is a fast in-memory read (called from interceptors),
 * a write is atomic and completes before the method returns.
 */
interface TokenStore {
    fun current(): Tokens?

    suspend fun load(): Tokens?

    suspend fun save(tokens: Tokens)

    suspend fun clear()

    fun saveBlocking(tokens: Tokens) = runBlocking { save(tokens) }

    fun clearBlocking() = runBlocking { clear() }
}

/**
 * Tokens encrypted with AES-256-GCM (Tink), key protected by Android Keystore.
 * The file is written via [AtomicFile]: either the whole new content, or the original.
 */
class EncryptedTokenStore(context: Context) : TokenStore {
    private val file = AtomicFile(File(context.filesDir, "session.bin"))
    private val json = Json { ignoreUnknownKeys = true }
    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFS)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    @Volatile
    private var cached: Tokens? = null

    @Volatile
    private var loaded = false

    private val lock = Any()

    override fun current(): Tokens? {
        if (!loaded) runBlocking { load() }
        return cached
    }

    override suspend fun load(): Tokens? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (!loaded) {
                cached = runCatching {
                    val plain = aead.decrypt(file.readFully(), ASSOCIATED_DATA)
                    json.decodeFromString(Tokens.serializer(), plain.decodeToString())
                }.getOrNull()
                loaded = true
            }
            cached
        }
    }

    override suspend fun save(tokens: Tokens) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val encrypted = aead.encrypt(
                json.encodeToString(Tokens.serializer(), tokens).encodeToByteArray(),
                ASSOCIATED_DATA,
            )
            val out = file.startWrite()
            try {
                out.write(encrypted)
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
            cached = tokens
            loaded = true
        }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            file.delete()
            cached = null
            loaded = true
        }
    }

    private companion object {
        const val KEYSET_NAME = "kinovna_tokens_keyset"
        const val KEYSET_PREFS = "kinovna_tokens_keyset_prefs"
        const val MASTER_KEY_URI = "android-keystore://kinovna_tokens_master_key"
        val ASSOCIATED_DATA = "kinovna-tokens".encodeToByteArray()
    }
}

/** In-memory storage (tests, previews). */
class InMemoryTokenStore(initial: Tokens? = null) : TokenStore {
    @Volatile
    private var tokens: Tokens? = initial

    override fun current(): Tokens? = tokens

    override suspend fun load(): Tokens? = tokens

    override suspend fun save(tokens: Tokens) {
        this.tokens = tokens
    }

    override suspend fun clear() {
        tokens = null
    }
}
