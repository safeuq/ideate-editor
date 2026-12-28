package io.github.safeuq.ideate.client.ui.keymap

import io.github.safeuq.ideate.client.session.KeyStrokes
import io.github.safeuq.ideate.client.ui.IS_MAC
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The status text while a two-stroke shortcut waits for its second stroke, as IntelliJ's
 * `IdeKeyEventDispatcher.getSecondStrokeMessage` (lines 576-597) builds it: `Prefix key pressed:
 * <text> (<second stroke>), <text> (<second stroke>), …`.
 */
class SecondStrokeMessageTest {
  private class NoContext : KeyContext {
    override val editableText = false

    override fun perform(actionId: String) = false

    override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) {
      answered(false)
    }
  }

  @AfterTest
  fun reset() {
    KeymapDispatcher.reset()
    KeymapShortcuts.backendTexts = emptyMap()
    KeymapManager.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/429
   *
   * One action.
   */
  @Test
  fun oneAction() {
    assertEquals(
      "Prefix key pressed: Go to File (Ctrl+F)",
      secondStrokeMessage(listOf("Go to File" to "Ctrl+F")),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/429
   *
   * Several actions in order.
   */
  @Test
  fun severalActionsInOrder() {
    assertEquals(
      "Prefix key pressed: Go to File (Ctrl+F), Save All (Ctrl+S)",
      secondStrokeMessage(listOf("Go to File" to "Ctrl+F", "Save All" to "Ctrl+S")),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/429
   *
   * Emacs control xnames go to file.
   */
  @Test
  fun emacsControlXNamesGoToFile() {
    KeymapManager.loadState("""<active_keymap name="Emacs" />""")
    KeymapShortcuts.backendTexts = mapOf("GotoFile" to "Go to File…")
    KeymapDispatcher.dispatch(
      checkNotNull(KeyStrokeText.parse("control X")),
      NoContext(),
      now = 1_000,
    )
    val text = checkNotNull(KeymapDispatcher.waitingText)
    val controlF =
      checkNotNull(KeyStrokes.text(checkNotNull(KeyStrokeText.parse("control F")), IS_MAC))
    assertTrue(text.startsWith("Prefix key pressed: "), text)
    assertTrue("Go to File… ($controlF)" in text, text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/429
   *
   * An action the backend gave no text for is named by its id.
   */
  @Test
  fun anActionWithoutTextShowsItsId() {
    KeymapManager.loadState("""<active_keymap name="Emacs" />""")
    KeymapDispatcher.dispatch(
      checkNotNull(KeyStrokeText.parse("control X")),
      NoContext(),
      now = 1_000,
    )
    val controlF =
      checkNotNull(KeyStrokes.text(checkNotNull(KeyStrokeText.parse("control F")), IS_MAC))
    assertTrue("GotoFile ($controlF)" in checkNotNull(KeymapDispatcher.waitingText))
  }
}
