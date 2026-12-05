package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

data class MailboxCredentials(
  val mailboxId: String,
  val remoteAccountId: String,
  val address: String,
  val password: String,
) {
  override fun toString(): String {
    return "MailboxCredentials(mailboxId=$mailboxId, remoteAccountId=$remoteAccountId, address=$address, password=[REDACTED])"
  }
}

interface CredentialStore {
  fun saveCredentials(credentials: MailboxCredentials)

  fun getCredentials(mailboxId: String): MailboxCredentials?

  fun removeCredentials(mailboxId: String)

  fun clearAll()
}

class InMemoryCredentialStore : CredentialStore {
  private val storage = ConcurrentHashMap<String, MailboxCredentials>()

  override fun saveCredentials(credentials: MailboxCredentials) {
    storage[credentials.mailboxId] = credentials
  }

  override fun getCredentials(mailboxId: String): MailboxCredentials? = storage[mailboxId]

  override fun removeCredentials(mailboxId: String) {
    storage.remove(mailboxId)
  }

  override fun clearAll() {
    storage.clear()
  }
}

/**
 * Persists active mailbox credentials encrypted with an AES-256-GCM key stored in AndroidKeyStore.
 * Access tokens are kept in memory only and never written to disk.
 */
class AndroidKeystoreCredentialStore(
  context: Context,
) : CredentialStore {

  companion object {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "tempmail_mailbox_creds_aes_v1"
    private const val PREFS_NAME = "tempmail_encrypted_credentials"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_BITS = 128
  }

  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  override fun saveCredentials(credentials: MailboxCredentials) {
    try {
      val payload =
        JSONObject()
          .put("mailboxId", credentials.mailboxId)
          .put("remoteAccountId", credentials.remoteAccountId)
          .put("address", credentials.address)
          .put("password", credentials.password)
          .toString()

      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
      val iv = cipher.iv
      val encryptedBytes = cipher.doFinal(payload.toByteArray(StandardCharsets.UTF_8))

      val combined = ByteArray(iv.size + encryptedBytes.size)
      System.arraycopy(iv, 0, combined, 0, iv.size)
      System.arraycopy(encryptedBytes, 0, combined, iv.size, encryptedBytes.size)

      val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
      prefs.edit().putString(credentials.mailboxId, encoded).apply()
    } catch (e: Exception) {
      removeCredentials(credentials.mailboxId)
      throw IllegalStateException("Failed to encrypt mailbox credentials in AndroidKeyStore", e)
    }
  }

  override fun getCredentials(mailboxId: String): MailboxCredentials? {
    val encoded = prefs.getString(mailboxId, null) ?: return null
    return try {
      val combined = Base64.decode(encoded, Base64.NO_WRAP)
      if (combined.size <= GCM_IV_LENGTH_BYTES) {
        removeCredentials(mailboxId)
        return null
      }
      val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
      val cipherBytes = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)

      val cipher = Cipher.getInstance(TRANSFORMATION)
      val spec = GCMParameterSpec(GCM_TAG_BITS, iv)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)

      val plainJson = String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
      val obj = JSONObject(plainJson)
      MailboxCredentials(
        mailboxId = obj.getString("mailboxId"),
        remoteAccountId = obj.getString("remoteAccountId"),
        address = obj.getString("address"),
        password = obj.getString("password"),
      )
    } catch (_: Exception) {
      removeCredentials(mailboxId)
      null
    }
  }

  override fun removeCredentials(mailboxId: String) {
    prefs.edit().remove(mailboxId).apply()
  }

  override fun clearAll() {
    prefs.edit().clear().apply()
  }

  private fun getOrCreateSecretKey(): SecretKey {
    val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec =
      KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setRandomizedEncryptionRequired(true)
        .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
  }
}
