package io.github.safeuq.ideate.client.ui.keymap

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * IntelliJ's second-stroke timeout (`IdeKeyEventDispatcher`'s `init`, lines 160-170): two seconds
 * after the first stroke, a dispatcher still waiting resets and clears the status text (`set(text =
 * null)`), without waiting for another key.
 */
class SecondStrokeTimeoutTest {
  private class NoContext : KeyContext {
    override val editableText = false

    override fun perform(actionId: String) = false

    override fun runOnBackend(actionId: String, answered: (enabled: Boolean) -> Unit) =
      answered(false)
  }

  @AfterTest
  fun reset() {
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  private fun waitAt(now: Long) {
    KeymapManager.loadState("""<active_keymap name="Emacs" />""")
    KeymapDispatcher.dispatch(checkNotNull(KeyStrokeText.parse("control X")), NoContext(), now)
  }

  @Test
  fun stillWaitingBeforeTwoSeconds() {
    waitAt(1_000)
    assertEquals(false, KeymapDispatcher.expireWait(now = 3_000))
    assertNotNull(KeymapDispatcher.waitingText)
  }

  @Test
  fun clearedAfterTwoSeconds() {
    waitAt(1_000)
    val text = KeymapDispatcher.waitingText
    assertEquals(true, KeymapDispatcher.expireWait(now = 3_001))
    assertNull(KeymapDispatcher.waitingText)
    // The status text that was shown, so the screen can clear it only if it still shows it.
    assertNotNull(text)
  }

  @Test
  fun nothingToExpireWhenNotWaiting() {
    assertEquals(false, KeymapDispatcher.expireWait(now = 10_000))
  }

  /** A wait that ended with its second stroke is not expired later. */
  @Test
  fun aFinishedWaitIsNotExpired() {
    waitAt(1_000)
    KeymapDispatcher.dispatch(checkNotNull(KeyStrokeText.parse("control F")), NoContext(), 1_500)
    assertEquals(false, KeymapDispatcher.expireWait(now = 3_001))
  }
}
