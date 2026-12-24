package io.github.safeuq.ideate.client.ui.keymap

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Bug: https://github.com/safeuq/ideate-editor/issues/676 — a dead shortcut says so. */
class MissingActionsTest {
  private class Context(private val known: Set<String> = emptySet()) : KeyContext {
    override val editableText = true

    override fun perform(actionId: String) = actionId in known

    override fun runOnBackend(actionId: String, answered: (enabled: Boolean) -> Boolean) {
      answered(true)
    }
  }

  private fun press(key: String, context: KeyContext = Context()): Boolean =
    KeymapDispatcher.dispatch(checkNotNull(KeyStrokeText.parse(key)), context, now = 0)

  @AfterTest
  fun reset() {
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * The status bar names the action, again on a second press; the key itself goes on. An action
   * that ran, or a key like Enter whose ids aren't on the list, says nothing.
   */
  @Test
  fun aShortcutWithoutAnActionSaysSo() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    assertFalse(press("shift meta E"))
    val first = checkNotNull(KeymapDispatcher.givenUp)
    assertEquals("Recent Locations isn't in Ideate yet", first.text)
    press("shift meta E")
    val second = checkNotNull(KeymapDispatcher.givenUp)
    assertEquals(first.text, second.text)
    assertTrue(second.number > first.number)
    assertTrue(press("meta E", Context(setOf("RecentFiles"))))
    press("ENTER")
    assertEquals(second, KeymapDispatcher.givenUp)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * No action on the list is named anywhere else in the code, so none has a handler. TerminalView
   * only lists the ids a terminal leaves to the window.
   */
  @Test
  fun aMissingActionHasNoHandler() {
    val sources =
      File("src/commonMain/kotlin")
        .walk()
        .filter { it.extension == "kt" }
        .filterNot { it.name in setOf("MissingActions.kt", "TerminalView.kt") }
        .associate { it.name to it.readText() }
    assertTrue(sources.size > 100, "Only ${sources.size} files")
    val handled =
      MISSING_ACTIONS.keys.mapNotNull { id ->
        sources.entries.firstOrNull { "\"$id\"" in it.value }?.let { "$id in ${it.key}" }
      }
    assertEquals(emptyList(), handled)
  }
}
