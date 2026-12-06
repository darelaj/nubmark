package id.my.chromazone.nubmark.data.remote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.encodeToString

internal class KeystoreCloudSessionVault(context: Context) : CloudSessionVault {
    private val file = AtomicFile(File(context.noBackupFilesDir, "cloud-session.v1"))

    override fun load(): StoredCloudAccount? {
        val encoded = try {
            file.readFully()
        } catch (_: FileNotFoundException) {
            return null
        }
        val key = keystore().getKey(KEY, null) as? SecretKey ?: return null
        return try {
            cloudJson.decodeFromString(SessionCipher.decrypt(key, encoded).decodeToString())
        } catch (_: AEADBadTagException) {
            clear()
            null
        } catch (_: IllegalArgumentException) {
            clear()
            null
        }
    }

    override fun save(session: StoredCloudAccount) {
        val encoded = SessionCipher.encrypt(
            sessionKey(),
            cloudJson.encodeToString(session).encodeToByteArray(),
        )
        val stream = file.startWrite()
        try {
            stream.write(encoded)
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }

    override fun clear() {
        val store = keystore()
        // Invalidating the key also prevents reading any ciphertext left after a file failure.
        if (store.containsAlias(KEY)) store.deleteEntry(KEY)
        file.delete()
    }

    private fun sessionKey(): SecretKey =
        keystore().getKey(KEY, null) as? SecretKey ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE,
        ).apply {
            init(
                KeyGenParameterSpec.Builder(
                    KEY,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()

    private fun keystore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY = "nubmark-cloud-session"
    }
}

internal object SessionCipher {
    fun encrypt(key: SecretKey, clear: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        require(cipher.iv.size == IV_BYTES)
        return byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(clear)
    }

    fun decrypt(key: SecretKey, encoded: ByteArray): ByteArray {
        require(encoded.size >= 1 + IV_BYTES + 16 && encoded[0] == VERSION)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, encoded.copyOfRange(1, 1 + IV_BYTES)))
        return cipher.doFinal(encoded, 1 + IV_BYTES, encoded.size - 1 - IV_BYTES)
    }

    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val VERSION: Byte = 1
    private const val IV_BYTES = 12
}
