package app.assister.core.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Сессия зашифрована ключом Android Keystore; пароль пользователя не сохраняется. */
class AndroidProtectedSessionStore(context: Context) : ProtectedSessionStore {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val lock = Any()

    override suspend fun read(): ProtectedSessionRead = withContext(Dispatchers.IO) {
        synchronized(lock) {
            try {
                val encoded = preferences.getString(DATA_KEY, null) ?: return@synchronized ProtectedSessionRead.Missing
                if (encoded.length > MAX_ENCODED) return@synchronized ProtectedSessionRead.Unavailable
                val data = Base64.decode(encoded, Base64.NO_WRAP)
                if (data.size < 1 + IV_SIZE + TAG_SIZE || data[0] != FORMAT) return@synchronized ProtectedSessionRead.Unavailable
                val key = existingKey() ?: return@synchronized ProtectedSessionRead.Unavailable
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, data.copyOfRange(1, 1 + IV_SIZE)))
                ProtectedSessionRead.Found(cipher.doFinal(data, 1 + IV_SIZE, data.size - 1 - IV_SIZE).toString(Charsets.UTF_8))
            } catch (_: Exception) {
                // Повреждение и недоступность Keystore не удаляют данные автоматически.
                ProtectedSessionRead.Unavailable
            }
        }
    }

    override suspend fun write(value: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            try {
                val plain = value.toByteArray(Charsets.UTF_8)
                if (plain.size > MAX_PLAINTEXT) return@synchronized false
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey())
                if (cipher.iv.size != IV_SIZE) return@synchronized false
                val encoded = Base64.encodeToString(byteArrayOf(FORMAT) + cipher.iv + cipher.doFinal(plain), Base64.NO_WRAP)
                preferences.edit().putString(DATA_KEY, encoded).commit()
            } catch (_: Exception) {
                false
            }
        }
    }

    override suspend fun clear(): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            try {
                // Сначала удаляем данные атомарно, затем — ключ; отказ не маскируем.
                if (!preferences.edit().remove(DATA_KEY).commit()) return@synchronized false
                keyStore().deleteEntry(KEY_ALIAS)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
    private fun existingKey(): SecretKey? = keyStore().getKey(KEY_ALIAS, null) as? SecretKey
    private fun createKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "assister.auth.session.v1"
        const val PREFERENCES = "assister.auth.secure"
        const val DATA_KEY = "session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val TAG_SIZE = 16
        const val IV_SIZE = 12
        const val FORMAT: Byte = 1
        const val MAX_PLAINTEXT = 131_072
        const val MAX_ENCODED = 180_000
    }
}
