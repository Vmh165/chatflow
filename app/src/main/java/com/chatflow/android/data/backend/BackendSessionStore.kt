package com.chatflow.android.data.backend

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.chatflow.android.domain.auth.AuthProvider
import com.chatflow.android.domain.auth.ChatUser
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class StoredBackendSession(
    val user: ChatUser,
    val accessToken: String,
    val expiresAtMillis: Long,
)

internal class BackendSessionStore(context: Context) {
    private val file = File(context.noBackupFilesDir, "chatflow_backend_session.enc")
    private val keyAlias = "chatflow.backend.session.v1"

    @Synchronized fun read(): StoredBackendSession? {
        return try {
            if (!file.exists()) return null
            val encrypted = file.readBytes()
            if (encrypted.size <= 12) return clearAndNull()
            val iv = encrypted.copyOfRange(0, 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            val json = JSONObject(String(cipher.doFinal(encrypted.copyOfRange(12, encrypted.size)), Charsets.UTF_8))
            val expiresAt = json.optLong("expiresAtMillis", 0L)
            val token = json.optString("accessToken")
            if (token.isBlank() || expiresAt <= System.currentTimeMillis()) return clearAndNull()
            StoredBackendSession(
                user = ChatUser(
                    uid = json.getString("userId"),
                    email = json.optString("email"),
                    displayName = json.optString("displayName"),
                    provider = AuthProvider.BACKEND,
                ),
                accessToken = token,
                expiresAtMillis = expiresAt,
            )
        } catch (_: Exception) {
            clearAndNull()
        }
    }

    @Synchronized fun save(session: StoredBackendSession) {
        val json = JSONObject()
            .put("userId", session.user.uid)
            .put("email", session.user.email)
            .put("displayName", session.user.displayName)
            .put("accessToken", session.accessToken)
            .put("expiresAtMillis", session.expiresAtMillis)
            .toString().toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val bytes = cipher.iv + cipher.doFinal(json)
        val temp = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(temp).use { stream -> stream.write(bytes); stream.fd.sync() }
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IllegalStateException("Could not persist encrypted session")
        }
    }

    @Synchronized fun clear() {
        file.delete()
    }

    @Synchronized fun accessToken(): String? = read()?.accessToken

    private fun clearAndNull(): Nothing? {
        file.delete()
        return null
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }
}
