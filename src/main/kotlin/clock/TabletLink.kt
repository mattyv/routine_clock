package clock.probe

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class TabletLink(
    val origin: String, val readToken: String, val commandToken: String, val cacheId: String
) {
    init {
        require(UUID.fromString(cacheId).toString() == cacheId)
        try {
            ParentApi.https(origin, readToken, commandToken)
        } catch (_: IllegalArgumentException) {
            // URI syntax errors can include the original input.
            throw IllegalArgumentException("Invalid tablet pairing")
        }
    }

    companion object {
        fun parse(text: String): TabletLink {
            val fields = text.split(' ', limit = 4)
            require(fields.size == 3)
            val (origin, read, command) = fields
            return TabletLink(origin, read, command, UUID.randomUUID().toString())
        }
    }
}

internal class LinkStore(private val file: File, private val key: () -> SecretKey) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "tablet.link"), ::pairingKey)

    fun load(): TabletLink? {
        if (Files.notExists(file.toPath())) return null
        return decrypt(file.readBytes())
    }

    fun save(link: TabletLink) = replaceAtomically(encrypt(link))

    fun clear() {
        Files.deleteIfExists(file.toPath())
    }

    // File format v1: provider-generated nonce, then authenticated ciphertext and tag.
    private fun encrypt(link: TabletLink): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        check(cipher.iv.size == NONCE_BYTES)
        val record = "${link.origin} ${link.readToken} ${link.commandToken} ${link.cacheId}"
        return cipher.iv + cipher.doFinal(record.toByteArray())
    }

    private fun decrypt(bytes: ByteArray): TabletLink {
        if (bytes.size < NONCE_BYTES + TAG_BITS / 8) throw IOException("Incomplete tablet pairing")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, NONCE_BYTES))
        val record = cipher.doFinal(bytes, NONCE_BYTES, bytes.size - NONCE_BYTES)
        val fields = record.decodeToString().split(' ', limit = 5)
        require(fields.size == 4)
        val (origin, read, command, id) = fields
        return TabletLink(origin, read, command, id)
    }

    private fun replaceAtomically(bytes: ByteArray) {
        val pending = File.createTempFile("link-", ".tmp", file.parentFile)
        try {
            pending.outputStream().use {
                it.write(bytes)
                it.fd.sync()
            }
            Files.move(pending.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(pending.toPath())
        }
    }
}

private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val NONCE_BYTES = 12
private const val TAG_BITS = 128
private const val KEYSTORE = "AndroidKeyStore"
private const val ALIAS = "routine.tablet.link.v1"

@Synchronized
private fun pairingKey(): SecretKey {
    val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    val existing = store.getKey(ALIAS, null)
    if (existing != null) return existing as SecretKey
    val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    val spec = KeyGenParameterSpec.Builder(ALIAS, purposes)
        .setKeySize(256)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
        init(spec)
        generateKey()
    }
}
