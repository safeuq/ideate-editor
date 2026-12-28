package io.github.safeuq.ideate.client.ui.keymap

import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import com.jetbrains.rd.ide.model.KeymapShortcutsModel
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Bug: https://github.com/safeuq/ideate-editor/issues/676 — a dead shortcut says so. */
class MissingActionsTest {
  private class Context(
    private val known: Set<String> = emptySet(),
    private val isEnabled: Boolean = true,
  ) : KeyContext {
    override val editableText = true

    override fun perform(actionId: String) = actionId in known

    override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) {
      answered(isEnabled)
    }
  }

  private fun press(key: String, context: KeyContext = Context()): Boolean =
    KeymapDispatcher.dispatch(checkNotNull(KeyStrokeText.parse(key)), context, now = 0)

  @AfterTest
  fun reset() {
    KeymapDispatcher.reset()
    KeymapShortcuts.backend = emptyMap()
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
    assertFalse(press("control shift RIGHT"))
    val first = checkNotNull(KeymapDispatcher.givenUp)
    assertEquals("Select Next Tab in Multi-Editor File isn't in Ideate yet", first.text)
    press("control shift RIGHT")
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
   * A backend action has the same key, as ⌘E's `RecentFilesFallback`. Disabled, it said nothing.
   * The keys of the editor's own actions stay silent when those are disabled.
   */
  @Test
  fun aDisabledBackendActionOnTheSameKeyDoesntHideTheNotice() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    val sameKey =
      KeyboardShortcutModel(checkNotNull(KeyStrokeText.parse("control shift RIGHT")), null)
    KeymapShortcuts.backend =
      mapOf(
        "RecentFilesFallback" to
          listOf(KeymapShortcutsModel(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP, listOf(sameKey))),
      )
    val disabled = Context(isEnabled = false)
    val before = KeymapDispatcher.givenUp
    for (key in
      listOf("ENTER", "TAB", "ESCAPE", "UP", "DOWN", "LEFT", "RIGHT", "BACK_SPACE")) press(
      key,
      disabled,
    )
    assertEquals(before, KeymapDispatcher.givenUp)
    assertFalse(press("control shift RIGHT", disabled))
    assertEquals(
      "Select Next Tab in Multi-Editor File isn't in Ideate yet",
      KeymapDispatcher.givenUp?.text,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * No action on the list is named anywhere else in the code, so none has a handler. TerminalView
   * only lists the ids a terminal leaves to the window, and the main menu's table has its own test.
   */
  @Test
  fun aMissingActionHasNoHandler() {
    val sources =
      File("src/commonMain/kotlin")
        .walk()
        .filter { it.extension == "kt" }
        .filterNot {
          it.name in setOf("MainMenuClientItems.kt", "MissingActions.kt", "TerminalView.kt")
        }
        .associate { it.name to it.readText() }
    assertTrue(sources.size > 100, "Only ${sources.size} files")
    val handled =
      MISSING_ACTIONS.keys.mapNotNull { id ->
        sources.entries.firstOrNull { "\"$id\"" in it.value }?.let { "$id in ${it.key}" }
      }
    assertEquals(emptyList(), handled)
  }
}
