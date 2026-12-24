package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConnectionPopupStateTest {
  private object Memory : StoredText {
    var text: String? = null

    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  @AfterTest
  fun reset() {
    ConnectionPopupState.storage = null
    ConnectionPopupState.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/571
   *
   * The pin and the size outlive the popup and the app: a popup that the reverse forwarding
   * question closed is pinned again when it is opened.
   */
  @Test
  fun thePinAndTheSizeAreKept() {
    ConnectionPopupState.storage = Memory
    ConnectionPopupState.toggleDetached()
    ConnectionPopupState.resized(ConnectionPopupState.Size(640, 500))
    ConnectionPopupState.loadState(null)
    assertFalse(ConnectionPopupState.isDetached)
    ConnectionPopupState.loadState(Memory.text)
    assertTrue(ConnectionPopupState.isDetached)
    assertEquals(ConnectionPopupState.Size(640, 500), ConnectionPopupState.size)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/571 */
  @Test
  fun anUnreadableFileMeansTheDefaults() {
    ConnectionPopupState.loadState("{not json")
    assertFalse(ConnectionPopupState.isDetached)
    assertNull(ConnectionPopupState.size)
  }
}
