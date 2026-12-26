package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.session.PasswordEntry
import io.github.safeuq.ideate.client.session.SavedLogin
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Against the real login Keychain, so only when asked for: `IDEATE_KEYCHAIN_TEST=1`. It uses one
 * made-up entry with a new name each time and removes exactly that one.
 */
class KeychainPasswordStoreTest {
  private val store = KeychainPasswordStore()

  private fun password(entry: PasswordEntry) =
    store.read(entry)?.let { it.userName to it.password?.decodeToString() }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * A login is added, read with and without its account, changed and removed; a missing one is
   * null.
   */
  @Test
  fun aLoginIsSavedChangedAndRemoved() {
    assumeTrue(System.getenv("IDEATE_KEYCHAIN_TEST") == "1", "IDEATE_KEYCHAIN_TEST is not set")
    val service = "IntelliJ Platform Ideate Test — ${UUID.randomUUID()}"
    val entry = PasswordEntry(service, "someone")
    assertNull(store.read(entry))
    store.remove(entry)
    try {
      store.save(entry, SavedLogin("someone", "first ü".toByteArray()))
      assertEquals("someone" to "first ü", password(entry))
      assertEquals("someone" to "first ü", password(PasswordEntry(service, null)))
      assertNull(store.read(PasswordEntry(service, "nobody")))
      store.save(PasswordEntry(service, "other"), SavedLogin("other", "second".toByteArray()))
      assertEquals("other" to "second", password(PasswordEntry(service, null)))
      assertNull(store.read(entry))
      store.save(PasswordEntry(service, "other", true), SavedLogin("other", "third".toByteArray()))
      assertEquals("", password(PasswordEntry(service, "other"))?.second.orEmpty())
    } finally {
      store.remove(PasswordEntry(service, null))
    }
    assertNull(store.read(PasswordEntry(service, null)))
  }
}
