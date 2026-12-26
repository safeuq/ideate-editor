package io.github.safeuq.ideate.client.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import io.github.safeuq.ideate.client.ssh.SecretStore
import java.security.KeyStore
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Secrets, e.g. SSH keys and passwords, encrypted with AES-GCM under a key that lives in the
 * Android Keystore and never leaves it; the encrypted values sit in the app's private preferences
 * as base64 of `iv + ciphertext`.
 */
class AndroidSecretStore(
  context: Context,
  /** The preferences file and the Keystore's name for its key. */
  file: String = "ssh-secrets",
  keyAlias: String = "ideate-ssh-secrets",
  /** The Keystore's key; a test passes its own. */
  private val key: () -> SecretKey = { keystoreKey(keyAlias) },
) : SecretStore {
  private val preferences = context.getSharedPreferences(file, Context.MODE_PRIVATE)

  override fun read(name: String): String? {
    val stored = preferences.getString(name, null) ?: return null
    val bytes = Base64.getDecoder().decode(stored)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
    return try {
      cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE).toString(Charsets.UTF_8)
    } catch (otherKey: AEADBadTagException) {
      // Encrypted on another device or before the key was lost, e.g. restored from a backup: as if
      // it
      // was never saved, so the user is asked again. Any other failure may pass and must be seen.
      println("The secret can't be decrypted: ${otherKey::class.simpleName}")
      null
    }
  }

  override fun write(name: String, value: String) {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, key())
    val encrypted = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
    check(cipher.iv.size == IV_SIZE) { "Unexpected GCM IV size ${cipher.iv.size}" }
    preferences.edit { putString(name, Base64.getEncoder().encodeToString(encrypted)) }
  }

  override fun delete(name: String) = preferences.edit { remove(name) }
}

private const val KEYSTORE = "AndroidKeyStore"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val IV_SIZE = 12

private fun keystoreKey(alias: String): SecretKey {
  val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
  (keyStore.getKey(alias, null) as? SecretKey)?.let {
    return it
  }
  val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
  generator.init(
    KeyGenParameterSpec.Builder(
        alias,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
      )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build(),
  )
  return generator.generateKey()
}
