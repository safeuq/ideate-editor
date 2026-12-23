package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import io.github.safeuq.ideate.client.session.KeymapTreeRow
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.text
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapSchemes
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.withShortcut
import io.github.safeuq.ideate.client.ui.keymap.withoutShortcuts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Settings window's Keymap page. */
@OptIn(ExperimentalTestApi::class)
class KeymapPageTest {
  private val action = "ReformatCode"
  private val tree =
    listOf(
      KeymapTreeRow.Group(
        "Main Menu",
        null,
        listOf(
          KeymapTreeRow.Action("Reformat Code", action),
          KeymapTreeRow.Separator,
          KeymapTreeRow.Action("No Keys", "NoKeys"),
        ),
      ),
    )
  private val shortcut =
    KeymapShortcut.keyboard(
      KeyboardShortcutModel(checkNotNull(KeyStrokeText.parse("control alt F12")), null),
    )

  private fun shortcutsOf(keymap: Keymap) = KeymapShortcuts.allShortcuts(keymap)[action].orEmpty()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * A row shows its action's keys at the right end, 19 before it. "Remove ⌃⌥F12" in the row's menu
   * takes only that shortcut away, and Reset Shortcuts gives the parent's back. The active keymap
   * is still the old one, as nothing was applied.
   */
  @Test
  fun `a row's shortcut is removed and reset from its menu`() {
    val keymaps = KeymapSchemes()
    val active = KeymapManager.activeKeymap
    val inherited = shortcutsOf(active)
    assertTrue(inherited.isNotEmpty(), "the keymap gives $action a shortcut")
    keymaps.edit { it.withShortcut(action, shortcut) }
    showUi(
      600,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          KeymapPage(keymaps, loadKey = Unit, treeOf = { tree }, iconPath = { null })
        }
      },
    ) {
      fun shown(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
      waitUntil { shown("Main Menu") }
      onNodeWithText("macOS copy".takeIf { IS_MAC } ?: keymaps.selected.presentableName())
        .assertExists()
      assertTrue(!shown("Reformat Code"), "the groups start folded")
      onNodeWithText("Main Menu").performMouseInput { doubleClick() }
      waitUntil { shown("Reformat Code") }
      val cap = onNodeWithText("F12").getUnclippedBoundsInRoot()
      // 4 beside the text in the cap, 1 for its rounding; the page's padding is 16.
      assertEquals(600f - 16 - 19 - 4, cap.right.value, 1f)

      fun choose(item: String) {
        onNodeWithText("Reformat Code").performMouseInput { rightClick() }
        waitUntil { shown(item) }
        onNodeWithText(item).performClick()
        waitForIdle()
      }
      choose("Remove ${shortcut.text()}")
      assertEquals(inherited, shortcutsOf(keymaps.selected))
      assertTrue(!shown("F12"), "the row has lost the key cap")

      keymaps.edit { it.withoutShortcuts(action) }
      waitForIdle()
      choose("Reset Shortcuts")
      assertEquals(inherited, shortcutsOf(keymaps.selected))
      assertEquals(active, KeymapManager.activeKeymap)
    }
  }
}
