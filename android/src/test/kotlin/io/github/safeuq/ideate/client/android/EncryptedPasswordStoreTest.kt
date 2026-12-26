package io.github.safeuq.ideate.client.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.safeuq.ideate.client.session.EncryptedPasswordStore
import io.github.safeuq.ideate.client.session.PasswordEntry
import io.github.safeuq.ideate.client.session.SERVICE_NAME_PREFIX
import io.github.safeuq.ideate.client.session.SavedLogin
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The backend's saved logins in the app's own data. All logins here are made up. */
@RunWith(RobolectricTestRunner::class)
class EncryptedPasswordStoreTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val key = newKey()
  private val entry =
    PasswordEntry("$SERVICE_NAME_PREFIX Git HTTP — http://someone@made.up", "someone")

  private fun newKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

  /** A store as a new start of the app makes it. */
  private fun store(key: SecretKey = this.key) =
    EncryptedPasswordStore(AndroidSecretStore(context, "saved-passwords", key = { key }))

  private fun login(password: String) = SavedLogin("someone", password.toByteArray())

  private fun EncryptedPasswordStore.password(entry: PasswordEntry) =
    read(entry)?.password?.toString(Charsets.UTF_8)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * A saved login is there after the app starts again, can be changed, and is gone once removed.
   */
  @Test
  fun aLoginOutlastsTheApp() {
    assertNull(store().read(entry))
    store().save(entry, login("made üp \" 1"))
    assertEquals("made üp \" 1", store().password(entry))
    assertEquals("someone", store().read(entry)?.userName)
    store().save(entry, login("made up 2"))
    assertEquals("made up 2", store().password(entry))
    store().remove(entry)
    assertNull(store().read(entry))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * Another account of the same service gets nothing and removes nothing.
   */
  @Test
  fun anotherAccountIsAnotherLogin() {
    store().save(entry, login("made up"))
    val other = PasswordEntry(entry.serviceName, "other")
    assertNull(store().read(other))
    store().remove(other)
    assertEquals("made up", store().password(entry))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * Neither the password nor the account can be read in the file, also not in its keys.
   */
  @Test
  fun theFileHoldsNoPlainText() {
    store().save(entry, login("made up"))
    val file = context.getSharedPreferences("saved-passwords", Context.MODE_PRIVATE).all.toString()
    assertEquals(1, context.getSharedPreferences("saved-passwords", Context.MODE_PRIVATE).all.size)
    for (text in listOf("someone", "made", "IntelliJ")) assertFalse(text in file, text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * With another Keystore key the login counts as not saved, so the backend asks for it.
   */
  @Test
  fun anotherKeyReadsNothing() {
    store().save(entry, login("made up"))
    assertNull(store(newKey()).read(entry))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * The backend keeps such a password itself: only the account is saved.
   */
  @Test
  fun aPasswordForMemoryOnlyIsNotSaved() {
    val memoryOnly = PasswordEntry(entry.serviceName, "someone", isPasswordMemoryOnly = true)
    store().save(memoryOnly, login("made up"))
    assertEquals("someone", store().read(entry)?.userName)
    assertNull(store().password(entry))
  }
}
