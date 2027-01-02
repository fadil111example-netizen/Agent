package com.nexus.agent.studio

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.nexus.agent.Graph
import com.nexus.agent.studio.core.Paths
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Token GitHub dienkripsi AES-GCM dengan kunci di Android Keystore. */
object TokenVault {
    private const val ALIAS = "nexus_studio_github"
    private val file: File get() = File(Graph.app.filesDir, "studio/github.bin")

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    fun set(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.doFinal(token.trim().toByteArray())
        Paths.atomicWrite(file, byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + data)
    }

    fun get(): String? = runCatching {
        if (!file.isFile) return null
        val all = file.readBytes()
        val n = all[0].toInt()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 1, n))
        String(cipher.doFinal(all, 1 + n, all.size - 1 - n))
    }.getOrNull()

    fun has(): Boolean = file.isFile

    fun clear() {
        file.delete()
    }
}
