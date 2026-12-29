package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The shortcuts of the find bar's menus, and what Replace All tells the status bar. */
@OptIn(ExperimentalTestApi::class)
class FindBarActionsTest {
  private fun useKeymap(name: String) =
    KeymapManager.loadState("""<active_keymap name="$name" />""")

  @BeforeTest fun macKeymap() = useKeymap(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP)

  @AfterTest
  fun reset() {
    KeymapManager.loadState(null)
    lastFindOptions = FindOptions("")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * Search In Selection has its own shortcut, with the replace row that of Replace, and none with
   * the Emacs keymap; Open Results in Find Window has that of Find Usages.
   */
  @Test
  fun theMenusShowTheShortcuts() {
    val find = FindBarState()
    fun inSelection() = (filterEntries(find) {}.first() as MenuItem).shortcut
    val own = assertNotNull(ActionMenus.shortcutText("ToggleFindInSelection"))
    assertEquals(own, inSelection())
    find.replaceOpen = true
    assertEquals(assertNotNull(ActionMenus.shortcutText("Replace")), inSelection())
    val more = moreEntries(null, null) {}.filterIsInstance<MenuItem>()
    assertEquals(
      listOf("FindUsages", "SelectAllOccurrences").map {
        assertNotNull(ActionMenus.shortcutText(it))
      },
      more.take(2).map { it.shortcut },
    )
    useKeymap("Emacs")
    assertNull(inSelection())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * The shortcut the menu shows toggles Search In Selection from the field: ⌃⌥E, and ⌘R while the
   * replace row is open.
   */
  @Test
  fun theShortcutTogglesSearchInSelection() {
    val find = FindBarState().apply { options = FindOptions("local") }
    var toggled = 0
    showUi(
      1000,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          FindBar(
            find,
            5,
            0,
            {},
            {},
            replace = ReplaceActions({}, {}, {}),
            onToggleInSelection = { toggled++ },
          )
        }
      },
    ) {
      fun controlAltE() =
        onNode(isFocused()).performKeyInput {
          withKeyDown(Key.CtrlLeft) { withKeyDown(Key.AltLeft) { pressKey(Key.E) } }
        }
      fun commandR() =
        onNode(isFocused()).performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.R) } }
      onNode(hasSetTextAction()).performClick()
      waitForIdle()
      commandR()
      assertEquals(0, toggled)
      controlAltE()
      assertEquals(1, toggled)
      find.replaceOpen = true
      waitForIdle()
      commandR()
      assertEquals(2, toggled)
      controlAltE()
      assertEquals(2, toggled)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * Open Results in Find Window was always grey. Its item and the shortcut of Find Usages run it
   * from the bar, as long as something is found (`FindAllAction.update`).
   */
  @Test
  fun theResultsOpenInTheFindWindow() {
    val find = FindBarState().apply { options = FindOptions("local") }
    var matches by mutableStateOf(0)
    var opened = 0
    fun item(open: (() -> Unit)?) = moreEntries(null, open) {}.first() as MenuItem
    assertFalse(item(null).enabled)
    item { opened++ }.also { assertEquals(true, it.enabled) }.onClick()
    assertEquals(1, opened)
    showUi(
      1000,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          FindBar(
            find,
            matches,
            0,
            {},
            {},
            onToggleInSelection = {},
            onOpenInWindow = { opened++ },
          )
        }
      },
    ) {
      onNode(hasSetTextAction()).performClick()
      waitForIdle()
      fun findUsages() =
        onNode(isFocused()).performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.F7) } }
      findUsages()
      assertEquals(1, opened)
      matches = 3
      waitForIdle()
      findUsages()
      assertEquals(2, opened)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * New Line puts a line break at the caret, as its button and as ⇧⌘Enter (Ctrl+Shift+Enter); the
   * field grows to at most three lines, and Enter still finds the next match.
   */
  @Test
  fun newLineGrowsTheField() {
    val find = FindBarState().apply { options = FindOptions("one") }
    var steps = 0
    showUi(
      1000,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          FindBar(find, 5, 0, { steps++ }, {}, onToggleInSelection = {})
        }
      },
    ) {
      fun field() = onNode(hasSetTextAction())
      fun height() = field().getUnclippedBoundsInRoot().height
      waitForIdle()
      assertEquals(24.dp, height()) // compact mode; 28 otherwise
      field().performTextInputSelection(TextRange(1))
      onNodeWithContentDescription("New Line").performClick()
      waitForIdle()
      assertEquals("o\nne", find.options.query)
      assertEquals(43.dp, height())
      field().performTextInput("x")
      waitForIdle()
      assertEquals("o\nxne", find.options.query)
      val modifier = if (IS_MAC) Key.MetaLeft else Key.CtrlLeft
      repeat(3) {
        field().performKeyInput {
          withKeyDown(modifier) { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
        }
        waitForIdle()
      }
      assertEquals("o\nx\n\n\nne", find.options.query)
      assertEquals(60.dp, height())
      assertEquals(0, steps)
      field().performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertEquals(1, steps)
      assertEquals("o\nx\n\n\nne", find.options.query)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * The empty field tells which toggles are on and, with several lines selected, the shortcut that
   * searches for them.
   */
  @Test
  fun theEmptyFieldTellsTheOptions() {
    val find = FindBarState()
    assertEquals("Search", searchHint(find, manyLinesSelected = true))
    find.options = FindOptions("", regex = true)
    assertEquals("regex", searchHint(find, manyLinesSelected = false))
    find.options = FindOptions("", matchCase = true, wholeWords = true, regex = true)
    assertEquals("match case and words", searchHint(find, manyLinesSelected = false))
    find.inSelection = true
    assertEquals("Search in selection only", searchHint(find, manyLinesSelected = false))
    val shortcut = ActionMenus.shortcutText("ToggleFindInSelection")
    assertEquals(
      "Search in selection. $shortcut to search for selected text",
      searchHint(find, manyLinesSelected = true),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * Replace All takes every match but the excluded one.
   */
  @Test
  fun replaceAllTellsTheCount() {
    assertEquals("1 occurrence replaced", IdeateBundle.message("find.replaced", 1))
    assertEquals("3 occurrences replaced", IdeateBundle.message("find.replaced", 3))
    lastFindOptions = FindOptions("one")
    var file by
      mutableStateOf(
        EditorFile("/a.txt", "one two one\none", emptyList(), emptyList(), editable = true),
      )
    val counts = mutableListOf<Int>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, anchor, _ ->
          file =
            file.copy(
              caret = caret,
              selectionStart = minOf(caret, anchor),
              selectionEnd = maxOf(caret, anchor),
            )
        },
        undo = {},
        redo = {},
        replaceAll = { counts += it.replacements.size },
      )
    showUi(
      900,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, SCHEME, actions, Modifier.size(900.dp, 240.dp).testTag("editor"))
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput { click(Offset(300.dp.toPx(), 10.dp.toPx())) }
      waitForIdle()
      onNodeWithTag("editor").performKeyInput {
        withKeyDown(Key.MetaLeft) { pressKey(Key.R) }
      }
      waitUntil(timeoutMillis = 5_000) { file.selectionStart < file.selectionEnd }
      onNodeWithText("Replace All").performClick()
      waitForIdle()
      assertEquals(listOf(3), counts.toList())
      onNodeWithText("Exclude").performClick()
      waitForIdle()
      onNodeWithText("Replace All").performClick()
      waitForIdle()
      assertEquals(listOf(3, 2), counts.toList())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * Replace takes the current match also when a click has put the caret elsewhere, and a match the
   * caret comes to is the current one.
   */
  @Test
  fun replaceTakesTheCurrentMatchWithTheCaretElsewhere() {
    lastFindOptions = FindOptions("one")
    var file by
      mutableStateOf(
        EditorFile("/a.txt", "one\none two\none", emptyList(), emptyList(), editable = true),
      )
    fun moveTo(caret: Int, anchor: Int) {
      file =
        file.copy(
          caret = caret,
          selectionStart = minOf(caret, anchor),
          selectionEnd = maxOf(caret, anchor),
        )
    }
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, anchor, _ -> moveTo(caret, anchor) },
        undo = {},
        redo = {},
        replaceText = { change, caret, _ ->
          file =
            file.copy(
              text =
                file.text.replaceRange(
                  change.offset,
                  change.offset + change.oldText.length,
                  change.newText,
                ),
              caret = caret,
              selectionStart = caret,
              selectionEnd = caret,
            )
        },
      )
    showUi(
      900,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, SCHEME, actions, Modifier.size(900.dp, 240.dp).testTag("editor"))
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput { click(Offset(300.dp.toPx(), 10.dp.toPx())) }
      waitForIdle()
      moveTo(0, 0)
      waitForIdle()
      onNodeWithTag("editor").performKeyInput {
        withKeyDown(Key.MetaLeft) { pressKey(Key.R) }
      }
      waitUntil(timeoutMillis = 5_000) { file.selectionStart < file.selectionEnd }
      onNodeWithText("1/3").assertExists()
      // Into "two": the first match stays the current one.
      moveTo(10, 10)
      waitForIdle()
      onNodeWithText("1/3").assertExists()
      onAllNodesWithText("Replace").onLast().performClick()
      waitForIdle()
      assertEquals("\none two\none", file.text)
      waitUntil(timeoutMillis = 5_000) { file.selectionStart < file.selectionEnd }
      assertEquals(1 to 4, file.selectionStart to file.selectionEnd)
      // Into the last match.
      moveTo(10, 10)
      waitForIdle()
      onNodeWithText("2/2").assertExists()
      onAllNodesWithText("Replace").onLast().performClick()
      waitForIdle()
      assertEquals("\none two\n", file.text)
    }
  }

  /** An editor with its replace row open and the first "value" selected. */
  private fun showReplaceRow(check: ComposeUiTest.() -> Unit) {
    lastFindOptions = FindOptions("value")
    var file by
      mutableStateOf(
        EditorFile("/a.txt", "a value\n\n\n\n", emptyList(), emptyList(), editable = true),
      )
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, anchor, _ ->
          file =
            file.copy(
              caret = caret,
              selectionStart = minOf(caret, anchor),
              selectionEnd = maxOf(caret, anchor),
            )
        },
        undo = {},
        redo = {},
      )
    showUi(
      900,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, SCHEME, actions, Modifier.size(900.dp, 240.dp).testTag("editor"))
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput { click(Offset(300.dp.toPx(), 10.dp.toPx())) }
      waitForIdle()
      file = file.copy(caret = 0, selectionStart = 0, selectionEnd = 0)
      waitForIdle()
      onNodeWithTag("editor").performKeyInput {
        withKeyDown(Key.MetaLeft) { pressKey(Key.R) }
      }
      waitUntil(timeoutMillis = 5_000) { file.selectionStart < file.selectionEnd }
      waitForIdle()
      check()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * With Regex on, what the current match would become is shown under it, unless that is the
   * replace field's text itself.
   */
  @Test
  fun theReplacementIsShownUnderTheMatch() = showReplaceRow {
    fun replaceField() = onAllNodes(hasSetTextAction()).onLast()
    fun shown(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    fun toggleRegex() {
      onNodeWithContentDescription(IdeateBundle.message("search.everywhere.regex")).performClick()
      waitForIdle()
    }
    toggleRegex()
    // An empty replace field is what an empty replacement is.
    assertFalse(shown("<empty string>"))
    replaceField().performTextReplacement("\$0_new")
    waitForIdle()
    waitUntil(timeoutMillis = 5_000) { shown("value_new") }
    replaceField().performTextReplacement("\$1")
    waitForIdle()
    assertFalse(shown("value_new"))
    replaceField().performTextReplacement("\\l")
    waitForIdle()
    waitUntil(timeoutMillis = 5_000) { shown("<empty string>") }
    replaceField().performTextReplacement("plain")
    waitForIdle()
    assertEquals(1, onAllNodesWithText("plain").fetchSemanticsNodes().size)
    replaceField().performTextReplacement("\$0_new")
    waitForIdle()
    toggleRegex()
    assertFalse(shown("value_new"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * With a match selected and its replacement shown under it, the editor comes to rest: the popup
   * asks for the rows' places, so a row that is new in every composition would redraw for ever.
   */
  @Test
  fun aSelectionUnderThePreviewComesToRest() = showReplaceRow {
    onNodeWithContentDescription(IdeateBundle.message("search.everywhere.regex")).performClick()
    waitForIdle()
    // From here on by hand: `waitForIdle` would wait for ever.
    mainClock.autoAdvance = false
    onAllNodes(hasSetTextAction()).onLast().performTextReplacement("\$0_new")
    waitUntil(timeoutMillis = 5_000) {
      mainClock.advanceTimeByFrame()
      onAllNodesWithText("value_new").fetchSemanticsNodes().isNotEmpty()
    }
    fun changes() = Recomposer.runningRecomposers.value.sumOf { it.changeCount }
    repeat(30) { mainClock.advanceTimeByFrame() }
    val before = changes()
    repeat(30) { mainClock.advanceTimeByFrame() }
    // The caret's blinking may be one of them.
    assertTrue(changes() - before < 5, "${changes() - before} changes in 30 frames")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * The preview shows at most 500 characters, and a tab as four spaces.
   */
  @Test
  fun aLongReplacementIsCut() {
    assertEquals("a".repeat(499) + "…", previewText("a".repeat(501)))
    assertEquals("a".repeat(500), previewText("a".repeat(500)))
    assertEquals("    a", previewText("\ta"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * The main menu's Search In Selection is grey until the find bar is open, then it switches the
   * bar's setting. Its Scroll to Results During Typing switches Ideate's setting and saves it.
   */
  @Test
  fun theMainMenuHasSearchInSelectionWhileTheBarIsOpen() {
    val file = EditorFile("/a.txt", "one two one", emptyList(), emptyList(), editable = true)
    val saved = mutableListOf<Boolean>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        saveScrollToResults = { saved += it },
      )
    val shownEditor = ShownEditor()
    val greyed = MenuItem("Search In Selection", enabled = false)
    fun row() = shownEditor.menu?.invoke(listOf(greyed), true)?.single() as MenuItem
    showUi(
      900,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            SCHEME,
            actions,
            Modifier.size(900.dp, 240.dp).testTag("editor"),
            shownEditor = shownEditor,
          )
        }
      },
    ) {
      waitForIdle()
      assertEquals(greyed, row())
      onNodeWithTag("editor").performMouseInput { click(Offset(300.dp.toPx(), 10.dp.toPx())) }
      waitForIdle()
      onNodeWithTag("editor").performKeyInput {
        withKeyDown(Key.MetaLeft) { pressKey(Key.F) }
      }
      waitForIdle()
      assertEquals(true to false, row().enabled to row().checked)
      row().onClick()
      waitForIdle()
      assertEquals(true, row().checked)
      val backends = MenuItem("Scroll", id = "ToggleScrollToResultsDuringTypingAction")
      fun scrollRow() = shownEditor.menu?.invoke(listOf(backends), true)?.single() as MenuItem
      assertEquals(true, scrollRow().checked)
      scrollRow().onClick()
      assertEquals(false to listOf(false), scrollRow().checked to saved.toList())
      scrollRow().onClick()
    }
  }

  private companion object {
    val SCHEME =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(mapOf("CARET_ROW_COLOR" to 0xFF1E1F22, "SELECTION_BACKGROUND" to 0xFF00FF00)),
        emptyMap(),
      )
  }
}
