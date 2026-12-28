package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.KeyInjectionScope
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonNull

/** The keys of the debugger's values and watches, which come from the active keymap. */
@OptIn(ExperimentalTestApi::class)
class DebugKeysTest {
  @AfterTest fun reset() = KeymapManager.loadState(null)

  private fun use(keymap: String) =
    KeymapManager.setActiveKeymap(checkNotNull(KeymapManager.findKeymap(keymap)))

  private val value =
    DebugValue(0, null, DebugValue.Place.VALUE, "total", emptyList(), canBeModified = true)

  /** The keys that [action] takes, of those that [press] sends. */
  private fun taken(
    action: (KeyEvent) -> Boolean,
    press: KeyInjectionScope.() -> Unit,
  ): Int {
    var count = 0
    runComposeUiTest {
      setContent {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Box(
          Modifier.testTag("keys")
            .size(10.dp)
            .onPreviewKeyEvent {
              if (it.type == KeyEventType.KeyDown && action(it)) count++
              true
            }
            .focusRequester(focus)
            .focusable(),
        )
      }
      waitForIdle()
      onNodeWithTag("keys").performKeyInput(press)
    }
    return count
  }

  /**
   * New Watch… had Insert in every keymap; NetBeans has Ctrl+Shift+F7 for it. New…'s keys add a
   * watch too.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun newWatchHasTheKeymapsKeys() {
    use("\$default")
    assertEquals(1, taken({ it.isNewWatch() }) { pressKey(Key.Insert) })
    assertEquals(
      1,
      taken({ it.isNewWatch() }) { withKeysDown(listOf(Key.AltLeft)) { pressKey(Key.Insert) } },
    )
    use("NetBeans 6.5")
    assertEquals(0, taken({ it.isNewWatch() }) { pressKey(Key.Insert) })
    assertEquals(
      1,
      taken({ it.isNewWatch() }) {
        withKeysDown(listOf(Key.CtrlLeft, Key.ShiftLeft)) { pressKey(Key.F7) }
      },
    )
  }

  /**
   * Set Value… had no key in the menu, and its key was F2 whatever the keymap said.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun setValueHasTheKeymapsKey() {
    val actions = ValueActions()
    val variables = DebugVariables.ofValue(JsonNull, value)
    fun shown() =
      actions
        .entries(listOf(value), variables)
        .filterIsInstance<MenuItem>()
        .single { it.label == "Set Value…" }
        .shortcut
    fun sets(key: Key) = taken({ actions.ofKey(it, listOf(value)) != null }) { pressKey(key) }
    use("\$default")
    assertEquals("F2", shown())
    assertEquals(1, sets(Key.F2))
    val stroke = checkNotNull(KeyStrokeText.parse("F6"))
    val shortcut = KeymapShortcut.Keyboard(KeyboardShortcutModel(stroke, null))
    KeymapManager.setActiveKeymap(
      Keymap("Test", "\$default", mapOf("XDebugger.SetValue" to listOf(shortcut))),
    )
    assertEquals("F6", shown())
    assertEquals(0, sets(Key.F2))
    assertEquals(1, sets(Key.F6))
  }

  /**
   * Remove All Watches was grey while there was no watch, and two entries had no icon.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun theMenuIsAsInJetBrainsClient() {
    val variables = DebugVariables.ofValue(JsonNull, value)
    assertTrue(variables.canRemoveAllWatches)
    val icons =
      ValueActions()
        .entries(listOf(value), variables)
        .filterIsInstance<MenuItem>()
        .filter { it.iconPath != null }
        .associate { it.label to it.iconPath }
    assertEquals("expui/run/evaluateExpression.svg", icons["Evaluate Expression…"])
    assertEquals("expui/debugger/addToWatch.svg", icons["Add to Watches"])
  }
}
