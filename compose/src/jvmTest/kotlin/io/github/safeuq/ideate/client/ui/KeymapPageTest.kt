package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import io.github.safeuq.ideate.client.session.ActionPlace
import io.github.safeuq.ideate.client.session.KeymapTreeRow
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.text
import io.github.safeuq.ideate.client.ui.keymap.AbbreviationManager
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapSchemes
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.SystemShortcut
import io.github.safeuq.ideate.client.ui.keymap.SystemShortcuts
import io.github.safeuq.ideate.client.ui.keymap.withShortcut
import io.github.safeuq.ideate.client.ui.keymap.withoutShortcuts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Settings window's Keymap page. */
@OptIn(ExperimentalTestApi::class)
class KeymapPageTest {
  /** For tests that apply: the keymaps are the whole process's. */
  @AfterTest
  fun forgetKeymaps() {
    KeymapManager.forgetUserKeymaps()
    KeymapManager.loadState(null)
    AbbreviationManager.loadState(null)
    SystemShortcuts.all = emptyList()
  }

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
          Page(keymaps)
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

  @Composable
  private fun Page(
    keymaps: KeymapSchemes,
    lowRoom: Boolean = false,
    tree: List<KeymapTreeRow.Group> = this.tree,
  ) =
    KeymapPage(
      keymaps,
      loadKey = Unit,
      treeOf = { tree },
      iconPath = { null },
      placeOf = { id ->
        if (id == "NoSuchAction") null else ActionPlace("The $id", "Main Menu | Code")
      },
      lowRoom = lowRoom,
    )

  /** Opens the page with [keymaps] and its groups unfolded by the toolbar's Expand All. */
  private fun showPage(
    keymaps: KeymapSchemes,
    width: Int = 700,
    height: Int = 600,
    tree: List<KeymapTreeRow.Group> = this.tree,
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      width,
      height,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) { Page(keymaps, tree = tree) }
      },
    ) {
      waitUntil { shown("Main Menu") }
      onNodeWithContentDescription("Expand All").performClick()
      waitUntil { shown("No Keys") }
      check()
    }

  private fun ComposeUiTest.shown(text: String) =
    onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

  /** In the topmost popup: the tree under it keeps its focus. */
  private fun ComposeUiTest.focused() = onAllNodes(isFocused()).onLast()

  /** Types ⌃⌥F12 into the shortcut dialog that the popup's Add Keyboard Shortcut opens. */
  private fun ComposeUiTest.addShortcut() {
    waitUntil { shown("Edit Shortcuts") }
    onNodeWithText("Add Keyboard Shortcut").performClick()
    waitUntil { shown("Keyboard Shortcut") }
    focused().performKeyInput {
      withKeysDown(listOf(Key.CtrlLeft, Key.AltLeft)) { pressKey(Key.F12) }
    }
    waitForIdle()
    onNode(hasText("OK") and hasClickAction()).performClick()
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * A double click on an action opens Edit Shortcuts at the pointer. ⌃⌥F12 in its dialog changes
   * the page's keymap only; the active one gets it with Apply.
   */
  @Test
  fun `a double click adds a shortcut that waits for Apply`() {
    val keymaps = KeymapSchemes()
    val active = KeymapManager.activeKeymap
    val inherited = shortcutsOf(active)
    showPage(keymaps) {
      onNodeWithText("Reformat Code").performMouseInput { doubleClick() }
      addShortcut()
      assertEquals(inherited + shortcut, shortcutsOf(keymaps.selected))
      assertEquals(active, KeymapManager.activeKeymap)
      assertTrue(!shown("Edit Shortcuts") && !shown("Keyboard Shortcut"), "both are closed")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Enter opens Edit Shortcuts under the selected row, 24 high; on a group without a shortcut it
   * folds the group. The toolbar's button does the same as Enter and is off for such a group.
   */
  @Test
  fun `Enter and the toolbar open Edit Shortcuts for the selected action`() {
    val keymaps = KeymapSchemes()
    showPage(keymaps) {
      onNodeWithContentDescription("Edit Shortcut").performClick()
      waitForIdle()
      assertTrue(!shown("Edit Shortcuts"), "Main Menu has no shortcut to edit")

      onNodeWithText("No Keys").performClick()
      waitForIdle()
      val row = onNodeWithText("No Keys").getUnclippedBoundsInRoot()
      focused().performKeyInput { pressKey(Key.Enter) }
      waitUntil { shown("Edit Shortcuts") }
      val popup = onNodeWithText("Edit Shortcuts").getUnclippedBoundsInRoot()
      assertTrue(popup.top > row.bottom && popup.top < row.bottom + 24.dp, "$popup is under $row")
      focused().performKeyInput { pressKey(Key.Escape) }
      waitUntil { !shown("Edit Shortcuts") }

      onNodeWithContentDescription("Edit Shortcut").performClick()
      addShortcut()
      assertEquals(
        listOf<KeymapShortcut>(shortcut),
        KeymapShortcuts.allShortcuts(keymaps.selected)["NoKeys"],
      )

      onNodeWithContentDescription("Collapse All").performClick()
      waitUntil { !shown("No Keys") }
      onNodeWithText("Main Menu").performClick()
      waitForIdle()
      focused().performKeyInput { pressKey(Key.Enter) }
      waitUntil { shown("No Keys") }
      assertTrue(!shown("Edit Shortcuts"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * ⌃⌥F12 already belongs to Reformat Code. Remove in the question takes it from there and gives it
   * to No Keys, in one new copy and still only on the page.
   */
  @Test
  fun `a taken shortcut moves to the action in the page's keymap`() {
    val keymaps = KeymapSchemes()
    val active = KeymapManager.activeKeymap
    val inherited = shortcutsOf(active)
    keymaps.edit { it.withShortcut(action, shortcut) }
    val copy = keymaps.selected.name
    showPage(keymaps) {
      onNodeWithText("No Keys").performMouseInput { doubleClick() }
      addShortcut()
      onNode(hasText("Remove") and hasClickAction()).performClick()
      waitForIdle()
      assertEquals(copy, keymaps.selected.name)
      assertEquals(inherited, shortcutsOf(keymaps.selected))
      assertEquals(
        listOf<KeymapShortcut>(shortcut),
        KeymapShortcuts.allShortcuts(keymaps.selected)["NoKeys"],
      )
      assertEquals(active, KeymapManager.activeKeymap)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The search shows the found rows unfolded; without it the groups are folded as before.
   */
  @Test
  fun `the search narrows the tree and gives its folding back`() {
    showUi(
      700,
      600,
      { CompositionLocalProvider(LocalClientFonts provides testFonts) { Page(KeymapSchemes()) } },
    ) {
      waitUntil { shown("Main Menu") }
      assertTrue(!shown("No Keys"), "the groups start folded")
      onNode(hasSetTextAction()).performTextInput("no keys")
      waitUntil(timeoutMillis = 3_000) { shown("No Keys") }
      assertTrue(!shown("Reformat Code"))
      onNode(hasSetTextAction()).performTextReplacement("nowhere")
      waitUntil(timeoutMillis = 3_000) { shown("Nothing to show") }
      onNode(hasSetTextAction()).performTextReplacement("")
      waitUntil(timeoutMillis = 3_000) { shown("Main Menu") }
      assertTrue(!shown("No Keys"), "folded again")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Find Actions by Shortcut narrows the tree at every stroke, also Escape's; the second Escape in
   * a row closes the popup. Clear Filtering shows all rows again.
   */
  @Test
  fun `a stroke finds its actions`() {
    val keymaps = KeymapSchemes()
    keymaps.edit { it.withShortcut(action, shortcut) }
    showPage(keymaps) {
      onNodeWithContentDescription("Find Actions by Shortcut").performClick()
      waitUntil { shown("Find Shortcut") }
      focused().performKeyInput {
        withKeysDown(listOf(Key.CtrlLeft, Key.AltLeft)) { pressKey(Key.F12) }
      }
      waitUntil(timeoutMillis = 3_000) { !shown("No Keys") }
      assertTrue(shown("Reformat Code"))
      focused().performKeyInput { pressKey(Key.Escape) }
      waitUntil(timeoutMillis = 3_000) { !shown("Reformat Code") }
      assertTrue(shown("Find Shortcut"), "the first Escape is a stroke")
      focused().performKeyInput { pressKey(Key.Escape) }
      waitUntil { !shown("Find Shortcut") }
      onNodeWithContentDescription("Clear Filtering").performClick()
      waitUntil(timeoutMillis = 3_000) { shown("No Keys") }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * On a phone the field for a shortcut is at the lower edge, over the whole width.
   */
  @Test
  fun `the shortcut field docks on a phone`() =
    showPage(KeymapSchemes(), 412, 915) {
      onNodeWithContentDescription("Find Actions by Shortcut").performClick()
      waitUntil { shown("Find Shortcut") }
      val field = focused().getUnclippedBoundsInRoot()
      assertTrue(field.left < 20.dp && field.right > 370.dp, "the field at $field")
      val mouse = onNodeWithText("Mouse shortcut").getUnclippedBoundsInRoot()
      assertTrue(mouse.bottom > 890.dp, "the last row at $mouse")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * A click on a group's arrow gives the tree the focus, so the keys go to it and not to the search
   * field.
   */
  @Test
  fun `a group's arrow takes the focus from the search field`() {
    showPage(KeymapSchemes()) {
      onNode(hasSetTextAction()).performClick()
      onNode(hasSetTextAction()).assertIsFocused()
      onAllNodesWithContentDescription("Collapse")[0].performClick()
      waitForIdle()
      onNode(hasSetTextAction()).assertIsNotFocused()
      onNode(isFocused()).assertExists()
    }
  }

  private fun ComposeUiTest.chooseSchemeAction(text: String) {
    onNodeWithContentDescription("Show Scheme Actions").performClick()
    waitUntil { shown(text) }
    onNodeWithText(text).performClick()
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The gear of a bundled keymap offers only Duplicate…. The new name is typed in place of the
   * combo box: Enter doesn't take one that is in use, and Escape leaves everything as it was.
   */
  @Test
  fun `Duplicate types the new name in place of the combo box`() {
    val keymaps = KeymapSchemes()
    val base = keymaps.selected
    val copy = "${base.presentableName()} copy"
    showPage(keymaps) {
      onNodeWithContentDescription("Show Scheme Actions").performClick()
      waitUntil { shown("Duplicate…") }
      assertTrue(!shown("Rename…") && !shown("Delete…"))
      onNodeWithText("Duplicate…").performClick()
      waitForIdle()
      assertTrue(shown("Enter to save, Esc to cancel"))
      onNodeWithContentDescription("Show Scheme Actions").assertDoesNotExist()

      onNodeWithText(copy).performTextReplacement(base.presentableName())
      focused().performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertTrue(shown("Name is already in use. Please change to unique name."))
      assertEquals(base, keymaps.selected)
      focused().performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals(base, keymaps.selected)
      assertTrue(!keymaps.isModified)

      chooseSchemeAction("Duplicate…")
      onNodeWithText(copy).performTextReplacement("Mine")
      focused().performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertEquals("Mine", keymaps.selected.name)
      waitUntil(timeoutMillis = 3_000) {
        onAllNodes(isFocused() and hasText("Mine")).fetchSemanticsNodes().isNotEmpty()
      }
      assertTrue(shown("Based on ${base.presentableName()} keymap"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * A name still being typed counts when the focus goes to the tree, and when Settings is applied
   * without the focus moving, as a click on OK leaves it in Compose.
   */
  @Test
  fun `a typed name is kept when the focus goes elsewhere`() {
    val keymaps = KeymapSchemes()
    keymaps.duplicate("Mine")
    showPage(keymaps) {
      chooseSchemeAction("Rename…")
      onNodeWithText("Mine").performTextReplacement("Yours")
      onNodeWithText("Reformat Code").performClick()
      waitForIdle()
      assertEquals("Yours", keymaps.selected.name)
      chooseSchemeAction("Rename…")
      onNodeWithText("Yours").performTextReplacement("Ours")
      keymaps.apply()
      assertEquals("Ours", KeymapManager.activeKeymap.name)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Restore Defaults is off for a keymap without changes; Delete asks first.
   */
  @Test
  fun `Restore Defaults and Delete`() {
    val keymaps = KeymapSchemes()
    val base = keymaps.selected
    keymaps.duplicate("Mine")
    showPage(keymaps) {
      onNodeWithContentDescription("Show Scheme Actions").performClick()
      waitUntil { shown("Restore Defaults") }
      onNode(hasText("Restore Defaults") and hasClickAction()).assertIsNotEnabled()
      onNodeWithText("Delete…").performClick()
      waitUntil { shown("Delete Scheme") }
      assertTrue(shown("Do you want to delete \"Mine\" scheme?"))
      onNode(hasText("Cancel") and hasClickAction()).performClick()
      waitForIdle()
      assertEquals("Mine", keymaps.selected.name)

      keymaps.edit { it.withShortcut(action, shortcut) }
      chooseSchemeAction("Restore Defaults")
      assertEquals(shortcutsOf(base), shortcutsOf(keymaps.selected))

      chooseSchemeAction("Delete…")
      onNode(hasText("Delete") and hasClickAction()).performClick()
      waitForIdle()
      assertEquals(base, keymaps.selected)
      assertTrue(keymaps.keymaps.none { it.canModify })
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/566
   *
   * In a low room the combo box's row makes place for the tree, but not while a name is typed.
   */
  @Test
  fun `a low room shows the search and the tree only`() {
    val keymaps = KeymapSchemes()
    val name = keymaps.selected.presentableName()
    var lowRoom by mutableStateOf(false)
    showUi(
      700,
      100,
      { CompositionLocalProvider(LocalClientFonts provides testFonts) { Page(keymaps, lowRoom) } },
    ) {
      waitUntil { shown(name) }
      lowRoom = true
      waitUntil { shown("Main Menu") }
      assertTrue(!shown(name))
      onNodeWithText("Main Menu").assertIsDisplayed()
      keymaps.startDuplicate()
      waitForIdle()
      assertTrue(shown("Enter to save, Esc to cancel"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Add Abbreviation in a row's menu takes a text, without the spaces around it; OK is off without
   * one. The row shows it, "Remove Abbreviation 'rc'" takes it away, and neither waits for Apply.
   */
  @Test
  fun `an abbreviation is added and removed from a row's menu`() {
    val keymaps = KeymapSchemes()
    showPage(keymaps) {
      fun choose(item: String) {
        onNodeWithText("No Keys").performMouseInput { rightClick() }
        waitUntil { shown(item) }
        onNodeWithText(item).performClick()
        waitForIdle()
      }
      choose("Add Abbreviation")
      waitUntil { shown("Enter new abbreviation:") }
      val ok = onNode(hasText("OK") and hasClickAction())
      ok.assertIsNotEnabled()
      focused().performTextInput("  ")
      ok.assertIsNotEnabled()
      focused().performTextInput("rc ")
      ok.performClick()
      waitForIdle()
      assertTrue(!shown("Enter new abbreviation:"), "the dialog is closed")
      assertEquals(setOf("rc"), AbbreviationManager.abbreviationsOf("NoKeys"))
      assertTrue(shown("rc"), "the row shows it")
      assertTrue(!keymaps.isModified, "Apply has nothing to do")

      choose("Remove Abbreviation 'rc'")
      assertEquals(emptySet(), AbbreviationManager.abbreviationsOf("NoKeys"))
      assertTrue(!shown("rc"), "the row has lost it")
    }
  }

  /** macOS uses ⌃⌥F12, which the page's keymap gives to Reformat Code. */
  private fun conflicting(): KeymapSchemes {
    SystemShortcuts.all =
      listOf(
        SystemShortcut(
          "36",
          checkNotNull(KeyStrokeText.parse("control alt F12")),
          "Show Desktop",
        ),
      )
    return KeymapSchemes().also { keymaps -> keymaps.edit { it.withShortcut(action, shortcut) } }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/535
   *
   * The toolbar's button shows only the actions with keys that macOS uses itself, unfolded; a
   * second click shows all again, folded.
   */
  @Test
  fun `only the conflicts with macOS are shown`() {
    val keymaps = conflicting()
    showPage(keymaps) {
      val button = onNodeWithContentDescription("Show conflicts with system shortcuts")
      button.performClick()
      waitUntil { !shown("No Keys") }
      assertTrue(shown("Reformat Code"))
      button.performClick()
      waitUntil { !shown("Reformat Code") }
      onNodeWithContentDescription("Expand All").performClick()
      waitUntil { shown("No Keys") }

      // Without a conflict nothing is left of it.
      SystemShortcuts.all = emptyList()
      waitForIdle()
      assertEquals(0, onAllNodesWithText("conflict", substring = true).fetchSemanticsNodes().size)
      button.assertDoesNotExist()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/535
   *
   * The warning's link opens the shortcut dialog with the keys macOS uses and says what for. After
   * another shortcut is typed, Remove takes the old one away.
   */
  @Test
  fun `the warning leads to another shortcut`() {
    val keymaps = conflicting()
    val inherited = shortcutsOf(KeymapManager.activeKeymap)
    showPage(keymaps) {
      onNodeWithText("The $action shortcuts conflict with the macOS", substring = true)
        .performFirstLinkClick()
      waitUntil { shown("Keyboard Shortcut") }
      onNodeWithText("Show Desktop in macOS shortcuts").assertExists()
      focused().performKeyInput {
        withKeysDown(listOf(Key.CtrlLeft, Key.AltLeft)) { pressKey(Key.F11) }
      }
      waitForIdle()
      onNodeWithText("Show Desktop in macOS shortcuts").assertDoesNotExist()
      onNode(hasText("OK") and hasClickAction()).performClick()
      waitUntil {
        onAllNodesWithText("system action 'Show Desktop'", substring = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
      }
      onNode(hasText("Remove") and hasClickAction()).performClick()
      waitForIdle()
      val typed =
        KeymapShortcut.keyboard(
          KeyboardShortcutModel(checkNotNull(KeyStrokeText.parse("control alt F11")), null),
        )
      assertEquals(inherited + typed, shortcutsOf(keymaps.selected))
      onNodeWithText("conflict with the macOS", substring = true).assertDoesNotExist()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/535
   *
   * An action of the keymap that the page doesn't know, e.g. JetBrains Client's "PreviousTab", has
   * only its id; it comes after those with a name.
   */
  @Test
  fun `the warning names the known actions first`() {
    val keymaps = conflicting()
    val other = checkNotNull(KeyStrokeText.parse("control alt F11"))
    SystemShortcuts.all = listOf(SystemShortcut("1", other, "Zoom")) + SystemShortcuts.all
    keymaps.edit {
      it.withShortcut("NoSuchAction", KeymapShortcut.keyboard(KeyboardShortcutModel(other, null)))
    }
    showPage(keymaps) {
      waitUntil {
        onAllNodesWithText("The $action, NoSuchAction shortcuts conflict", substring = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/579
   *
   * Add Mouse Shortcut takes the click made on its pad. Find Shortcut's mouse area finds the action
   * by the same click.
   */
  @Test
  fun `a mouse shortcut is added and found`() {
    val keymaps = KeymapSchemes()
    showPage(keymaps) {
      onNodeWithText("No Keys").performMouseInput { rightClick() }
      waitUntil { shown("Add Mouse Shortcut") }
      onNodeWithText("Add Mouse Shortcut").performClick()
      waitUntil { shown("Mouse Shortcut") }
      val pad = onNodeWithText("Enter a shortcut here", substring = true)
      fun cancelTop() =
        onAllNodesWithText("Cancel").fetchSemanticsNodes().maxOf { it.boundsInRoot.top }
      val cancelTop = cancelTop()
      pad.performMouseInput { doubleClick(button = MouseButton.Tertiary) }
      waitForIdle()
      onNodeWithText("Double Middle-Click").assertExists()
      assertEquals(cancelTop, cancelTop(), "the dialog keeps its size")
      onNode(hasText("OK") and hasClickAction()).performClick()
      waitUntil { shown("Double Middle-Click") && !shown("Mouse Shortcut") }

      onNodeWithContentDescription("Find Actions by Shortcut").performClick()
      waitUntil { shown("Mouse shortcut") }
      onNodeWithText("Mouse shortcut").performMouseInput {
        doubleClick(button = MouseButton.Tertiary)
      }
      waitUntil(timeoutMillis = 3_000) { shown("No Keys") && !shown("Reformat Code") }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/770
   *
   * The second click comes while the tree for the first one is made: the tree for the second one
   * was folded, so the action it found wasn't to be seen. Here the first tree waits for the click.
   */
  @Test
  fun `a click while the tree for the one before is made leaves the tree unfolded`() {
    val keymaps = KeymapSchemes()
    keymaps.edit { it.withShortcut("NoKeys", KeymapShortcut.Mouse("button3")) }
    val isHeld = AtomicBoolean()
    val hasStarted = CountDownLatch(1)
    val secondClick = CountDownLatch(1)
    val children = tree.single().children
    val slowTree =
      listOf(
        KeymapTreeRow.Group(
          "Main Menu",
          null,
          object : AbstractList<KeymapTreeRow>() {
            override val size = children.size

            override fun get(index: Int): KeymapTreeRow {
              if (isHeld.compareAndSet(true, false)) {
                hasStarted.countDown()
                secondClick.await(5, TimeUnit.SECONDS)
              }
              return children[index]
            }
          },
        ),
      )
    // Called when the second click's filter is set, before anything is composed with it.
    val observer = Snapshot.registerApplyObserver { changed, _ ->
      val isFilter = changed.any { (it as? State<*>)?.value is KeymapFilter.Shortcut }
      if (isFilter && hasStarted.count == 0L && secondClick.count == 1L) {
        secondClick.countDown()
        // For the first tree to be done.
        Thread.sleep(200)
      }
    }
    try {
      showPage(keymaps, tree = slowTree) {
        onNodeWithContentDescription("Find Actions by Shortcut").performClick()
        waitUntil { shown("Mouse shortcut") }
        isHeld.set(true)
        onNodeWithText("Mouse shortcut").performMouseInput { click(button = MouseButton.Tertiary) }
        waitUntil(timeoutMillis = 5_000) { hasStarted.count == 0L }
        onNodeWithText("Mouse shortcut").performMouseInput { click(button = MouseButton.Secondary) }
        waitUntil(timeoutMillis = 5_000) { shown("Main Menu") && !shown("Reformat Code") }
        waitForIdle()
        assertEquals(0L, secondClick.count, "the second click came while the first tree was made")
        waitUntil("The action that the second click found is shown", 5_000) { shown("No Keys") }
      }
    } finally {
      observer.dispose()
    }
  }
}
