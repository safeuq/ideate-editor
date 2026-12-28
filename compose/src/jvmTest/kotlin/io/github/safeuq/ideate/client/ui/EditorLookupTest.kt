package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.session.OwnTextEditor
import io.github.safeuq.ideate.client.session.ParameterInfoState
import io.github.safeuq.ideate.client.session.SignatureRow
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupHost
import io.github.safeuq.ideate.client.ui.component.WindowLayerPopupHost
import io.github.safeuq.ideate.client.ui.component.isDockingWindow
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditorLookupTest {
  private val file =
    EditorFile("/Main.java", "class Main {}\n", emptyList(), emptyList(), editable = true)
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )
  private val lookup =
    Lookup(
      "/Main.java",
      listOf(LookupItem("1", "toString", "toString", "()", "String", null, false, false)),
      0,
      "to",
      true,
      null,
    )
  private val keys = mutableListOf<String>()
  private var shownLookup by mutableStateOf<Lookup?>(null)
  private val actions =
    EditorActions(
      type = { keys += "type $it" },
      key = { keys += "key $it" },
      moveCaret = { _, _, _ -> },
      undo = {},
      redo = {},
      lookupKey = { keys += "lookup $it" },
      chooseLookupItem = { keys += "choose $it" },
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/941
   *
   * The list stayed open behind Find in Files, which is a window of its own: the editor under it
   * keeps its Compose focus.
   */
  @Test
  fun theListClosesWhenAnotherWindowTakesTheFocus() {
    var isWindowFocused by mutableStateOf(true)
    showUi(
      400,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ResizableWindow(DpSize(400.dp, 400.dp), isWindowFocused) {
            EditorView(file, scheme, actions, Modifier.testTag("editor"), lookup = shownLookup)
          }
        }
      },
    ) {
      onNodeWithTag("editor").performClick()
      shownLookup = lookup
      waitForIdle()
      assertEquals(emptyList(), keys, "open in the focused window")
      isWindowFocused = false
      waitForIdle()
      assertEquals(listOf("lookup CANCEL"), keys)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/948
   *
   * In a turned tablet's new layout the editor has the focus back a frame after it lost it.
   */
  @Test
  fun theListStaysOpenWhenTheFocusIsBackAFrameLater() {
    val editor = FocusRequester()
    lateinit var focusManager: FocusManager
    showUi(
      400,
      400,
      {
        focusManager = LocalFocusManager.current
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.testTag("editor"),
            lookup = shownLookup,
            textFocus = editor,
          )
        }
      },
    ) {
      onNodeWithTag("editor").performClick()
      shownLookup = lookup
      waitForIdle()
      mainClock.autoAdvance = false
      runOnUiThread { focusManager.clearFocus() }
      mainClock.advanceTimeByFrame()
      runOnUiThread { editor.requestFocus() }
      mainClock.autoAdvance = true
      waitForIdle()
      assertEquals(emptyList(), keys)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/941
   *
   * What leaves the editor the focus leaves the list open: Parameter Info, a press or the wheel in
   * the list, less height for a soft keyboard, and a turned phone. So does Quick Documentation,
   * which has the focus in Ideate and closes back to the list.
   */
  @Test
  fun theListStaysOpenUnderWhatBelongsToTheEditor() {
    var isWindowFocused by mutableStateOf(true)
    var size by mutableStateOf(DpSize(400.dp, 800.dp))
    var parameterInfo by mutableStateOf<ParameterInfoState?>(null)
    var isDocumentationOpen by mutableStateOf(false)
    showUi(
      800,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ResizableWindow(size, isWindowFocused) {
            EditorView(
              file,
              scheme,
              actions,
              Modifier.testTag("editor"),
              lookup = shownLookup,
              parameterInfo = parameterInfo,
              caretPopup =
                if (isDocumentationOpen) {
                  EditorCaretPopup({ BasicText("documentation") }, isText = true)
                } else null,
            )
          }
        }
      },
    ) {
      onNodeWithTag("editor").performClick()
      shownLookup = lookup
      waitForIdle()
      parameterInfo = ParameterInfoState("/Main.java", 0, listOf(SignatureRow("int a", null)), null)
      waitForIdle()
      onNodeWithText("int a").assertExists()
      onNodeWithText("toString", substring = true).performMouseInput { scroll(3f) }
      size = DpSize(400.dp, 400.dp)
      waitForIdle()
      size = DpSize(800.dp, 400.dp)
      waitForIdle()
      isDocumentationOpen = true
      isWindowFocused = false
      waitForIdle()
      onNodeWithText("documentation").assertExists()
      isWindowFocused = true
      isDocumentationOpen = false
      // Issue 953: no room over the first line, so the hint is under the list, not over its rows.
      waitForIdle()
      val row = onNodeWithText("toString", substring = true).getBoundsInRoot()
      val hint = onNodeWithText("int a").getBoundsInRoot()
      assertTrue(hint.top >= row.bottom, "the hint at $hint, the list's row at $row")
      onNodeWithText("toString", substring = true).performMouseInput { click() }
      waitForIdle()
      assertEquals(listOf("choose 1"), keys)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1026
   *
   * Letters typed quickly take the caret past the range the backend sent last. The hint stays: the
   * backend closes it when the caret has left the call, as `BackendParameterInfoController` does.
   */
  @Test
  fun parameterInfoStaysOpenWhileTheRangeIsBehind() {
    var closed = 0
    val actionsWithClose =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        closeParameterInfo = { closed++ },
      )
    showUi(
      400,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actionsWithClose,
            Modifier.testTag("editor"),
            parameterInfo =
              ParameterInfoState("/Main.java", 2, listOf(SignatureRow("int a", null)), null),
          )
        }
      },
    ) {
      waitForIdle()
      mainClock.advanceTimeBy(1000)
      waitForIdle()
      assertEquals(0, closed)
      onNodeWithText("int a").assertExists()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/947
   *
   * In a wide window the documentation is beside the list, 5 dp from it and 450 dp wide, and leaves
   * the editor the keys. Another window with the focus closes the list then.
   */
  @Test
  fun theDocumentationIsBesideTheList() {
    var isWindowFocused by mutableStateOf(true)
    showUi(
      1600,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ResizableWindow(DpSize(1600.dp, 800.dp), isWindowFocused) {
            EditorView(
              file,
              scheme,
              actions,
              Modifier.testTag("editor"),
              lookup = shownLookup,
              caretPopup =
                if (shownLookup != null) {
                  EditorCaretPopup(
                    { Box(Modifier.testTag("documentation").height(900.dp)) },
                    isText = true,
                    isFocused = false,
                  )
                } else null,
            )
          }
        }
      },
    ) {
      onNodeWithTag("editor").performClick()
      shownLookup = lookup
      waitForIdle()
      val row = onNodeWithText("toString", substring = true).getBoundsInRoot()
      val page = onNodeWithTag("documentation").getBoundsInRoot()
      assertEquals(450.dp, page.right - page.left)
      assertEquals(300.dp, page.bottom - page.top)
      assertEquals(true, page.left > row.right)
      onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }
      waitForIdle()
      assertEquals(listOf("lookup DOWN"), keys)
      isWindowFocused = false
      waitForIdle()
      assertEquals(listOf("lookup DOWN", "lookup CANCEL"), keys)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/947
   *
   * A narrow window docks its popups, but not where they are windows of their own.
   */
  @Test
  fun aNarrowWindowOnTheDesktopDoesNotDock() {
    val desktop =
      object : PopupHost by WindowLayerPopupHost {
        override val framesPopups = true
      }
    val docking = mutableListOf<Boolean>()
    showUi(
      400,
      800,
      {
        ResizableWindow(DpSize(400.dp, 800.dp)) {
          docking += isDockingWindow()
          CompositionLocalProvider(LocalPopupHost provides desktop) { docking += isDockingWindow() }
        }
      },
    ) {
      waitForIdle()
      assertEquals(listOf(true, false), docking.take(2))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/947
   *
   * Where the list is above the caret's line, the lower edges are level, not the upper ones.
   */
  @Test
  fun theDocumentationEndsWithAListAboveTheCaret() {
    val text = (0..14).joinToString("\n") { "line$it" }
    val items = List(10) { lookup.items.single().copy(id = "$it", itemText = "item$it") }
    showUi(
      1600,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ResizableWindow(DpSize(1600.dp, 400.dp)) {
            EditorView(
              file.copy(text = text, caret = text.length),
              scheme,
              actions,
              Modifier.testTag("editor"),
              lookup = shownLookup,
              caretPopup =
                EditorCaretPopup(
                  { Box(Modifier.testTag("documentation").height(100.dp)) },
                  isText = true,
                  isFocused = false,
                ),
            )
          }
        }
      },
    ) {
      onNodeWithTag("editor").performClick()
      shownLookup = lookup.copy(items = items)
      waitForIdle()
      val first = onNodeWithText("item0", substring = true).getBoundsInRoot()
      val last = onNodeWithText("item9", substring = true).getBoundsInRoot()
      val page = onNodeWithTag("documentation").getBoundsInRoot()
      assertEquals(true, page.top > first.bottom, "$first $page")
      assertEquals(
        true,
        page.bottom >= last.bottom && page.bottom < last.bottom + 12.dp,
        "$last $page",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/961
   *
   * A window with room for 11 rows on neither side of the caret's line: the list is on the side
   * with more room, only as high as that, and scrolls to the selected row. It never covers the
   * line.
   */
  @Test
  fun aListWithTooLittleRoomLeavesTheCaretsLine() {
    val lines = List(15) { "line$it" }
    val items = List(30) { lookup.items.single().copy(id = "$it", itemText = "item$it") }
    var caretLine by mutableStateOf(7)
    val editorRows = LazyListState()
    showUi(
      1600,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ResizableWindow(DpSize(1600.dp, 400.dp)) {
            EditorView(
              file.copy(
                text = lines.joinToString("\n"),
                caret = lines.take(caretLine + 1).joinToString("\n").length,
              ),
              scheme,
              actions,
              Modifier.testTag("editor"),
              lookup = shownLookup,
              sharedListState = editorRows,
            )
          }
        }
      },
    ) {
      onNodeWithTag("editor").performClick()
      /** The rows of the list that show, each with its bounds. */
      fun shown() =
        items.indices.mapNotNull { index ->
          onAllNodesWithText("item$index")
            .fetchSemanticsNodes()
            .firstOrNull { !it.boundsInRoot.isEmpty }
            ?.let { index to it.boundsInRoot }
        }
      for ((line, isAbove) in listOf(7 to false, 10 to true)) {
        shownLookup = null
        caretLine = line
        waitForIdle()
        for (selected in listOf(0, 20)) {
          shownLookup = lookup.copy(items = items, selected = selected)
          waitForIdle()
          val row = editorRows.layoutInfo.visibleItemsInfo.single { it.index == line }
          val rows = shown()
          val place = "line from ${row.offset}, ${row.size} high, selected $selected: $rows"
          assertTrue(rows.size in 4..10, place)
          val room = if (isAbove) 0..row.offset else row.offset + row.size..400
          for ((_, bounds) in rows) {
            assertTrue(bounds.top >= room.first && bounds.bottom <= room.last, place)
          }
          val height = rows.maxOf { it.second.height }
          assertEquals(height, rows.single { it.first == selected }.second.height, place)
        }
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/961
   *
   * `LookupUi.calculatePosition`, for a line from 200 to 220 in a window 500 high.
   */
  @Test
  fun theListIsOnTheSideWithMoreRoom() {
    val place = LookupPlace()
    place.offset = IntOffset(40, 220)
    place.lineHeight = 20
    fun top(height: Int, window: Int = 500) =
      place
        .calculatePosition(
          IntRect.Zero,
          IntSize(1000, window),
          LayoutDirection.Ltr,
          IntSize(300, height),
        )
        .y
    assertEquals(220, top(280))
    // Too high for both sides: 280 under the line are more than 200 over it.
    assertEquals(220, top(300))
    assertEquals(280, place.mostHeight)
    // The soft keyboard opens: 180 are left under the line.
    assertEquals(0, top(280, window = 400))
    assertEquals(200, place.mostHeight)
    // Fewer entries would fit under the line, but the list stays over it.
    assertEquals(150, top(50, window = 400))
    place.closed()
    assertEquals(220, top(50, window = 400))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/947
   *
   * Right of the list, else left of it, else narrower on the side with more room.
   */
  @Test
  fun theDocumentationTakesTheSideWithRoom() {
    fun beside(left: Int, right: Int) = besideLookup(IntRect(left, 40, right, 240), 1000, 450, 5)
    assertEquals(305 to 450, beside(100, 300))
    assertEquals(145 to 450, beside(600, 900))
    assertEquals(705 to 295, beside(200, 700))
    assertEquals(0 to 295, beside(300, 800))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/44
   *
   * The soft keyboard's Enter (Gboard sends `commitText("\n")`) takes the selected suggestion while
   * the completion popup is open, as a hardware Enter does, instead of inserting a line break.
   */
  @Test
  fun theSoftKeyboardsEnterTakesTheSelectedSuggestion() {
    lateinit var keyboard: EditorTextTarget
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides
            { target ->
              keyboard = target
              Modifier
            },
        ) {
          EditorView(file, scheme, actions, Modifier.size(300.dp, 200.dp), lookup = lookup)
        }
      },
    ) {
      keys.clear()
      KeyboardText { keyboard }.commit("\n")
      assertEquals(listOf("lookup ACCEPT"), keys)
    }
  }

  /**
   * A swiped word is typed, as IntelliJ types what an input method commits; what typing would
   * change is inserted in one piece. Neither is a paste, which goes through the clipboard.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/808
   */
  @Test
  fun aWordFromTheSoftKeyboardIsTypedAndNotPasted() {
    lateinit var keyboard: EditorTextTarget
    val edits = mutableListOf<String>()
    val recorded =
      EditorActions(
        { edits += "$it" },
        {},
        { _, _, _ -> },
        {},
        {},
        paste = { edits += "paste" },
        insert = { edits += "insert $it" },
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides
            { target ->
              keyboard = target
              Modifier
            },
        ) {
          EditorView(file, scheme, recorded, Modifier.size(300.dp, 200.dp))
        }
      },
    ) {
      KeyboardText { keyboard }.setComposing("ab1")
      KeyboardText { keyboard }.commit("a(")
      assertEquals(listOf("a", "b", "1", "insert a("), edits)
    }
  }

  /**
   * A suggestion that corrects the word before the caret, with the space the keyboard adds: only
   * what differs changes, by the same keys as a user's own typing (so Undo groups it as that), and
   * the quote and the bracket behind the caret stay.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/808
   */
  @Test
  fun aCorrectedWordIsTypedAndLeavesTheTextAroundItAlone() {
    val edits = mutableListOf<String>()
    val editor = OwnTextEditor("f(\"helo\")", {})
    editor.act { moveCaret(7) }
    fun shown() =
      EditorFile(
        "/Main.java",
        editor.session.text,
        emptyList(),
        emptyList(),
        editable = true,
        caret = editor.session.caret,
      )
    var shownFile by mutableStateOf(shown())
    fun EditSession.letter(character: Char) {
      edits += "$character"
      type(character)
    }
    fun EditSession.back() {
      edits += "${EditorKey.BACKSPACE}"
      backspace()
    }
    val typing =
      EditorActions(
        type = { editor.act { letter(it) } },
        key = { editor.act { back() } },
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        paste = { edits += "paste" },
        insert = { edits += "insert" },
        correct = { typed, deleted, text ->
          editor.act { correct(typed, deleted, text, { letter(it) }, { back() }) }
        },
      )
    lateinit var target: EditorTextTarget
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides
            {
              target = it
              Modifier
            },
        ) {
          EditorView(shownFile, scheme, typing, Modifier.size(300.dp, 200.dp))
        }
      },
    ) {
      // Gboard takes the word before the caret for its own, then hands the correction over.
      val keyboard = KeyboardText { target }
      keyboard.setComposing("helo")
      assertEquals(emptyList(), edits)
      keyboard.commit("hello ")
      assertEquals("f(\"hello \")", editor.session.text)
      assertEquals(listOf("BACKSPACE", "l", "o", " "), edits)
      // Another keyboard deletes the word first (deleteSurroundingText).
      edits.clear()
      shownFile = shown()
      waitForIdle()
      repeat(6) { target.backspace() }
      KeyboardText { target }.commit("hello ")
      assertEquals("f(\"hello \")", editor.session.text)
      assertEquals(List(6) { "BACKSPACE" } + "hello ".map { "$it" }, edits)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/896
   *
   * The keyboard asks for the text around the caret while the view turns to another tab. The caret
   * of the long file with the text of the short one ended the app.
   */
  @Test
  fun theKeyboardReadsTheTextAndTheCaretOfTheSameFile() {
    fun file(text: String) =
      EditorFile("/$text.txt", text, emptyList(), emptyList(), editable = true, caret = text.length)
    var shownFile by mutableStateOf(file("a long file"))
    val nothing = EditorActions({}, {}, { _, _, _ -> }, {}, {})
    val targets = mutableListOf<EditorTextTarget>()
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides
            {
              targets += it
              Modifier
            },
        ) {
          EditorView(shownFile, scheme, nothing, Modifier.size(300.dp, 200.dp))
        }
      },
    ) {
      shownFile = file("short")
      waitForIdle()
      assertEquals(listOf("short"), targets.map { it.textBeforeCaret(64) }.distinct())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/16
   *
   * The completion popup closes when the editor loses focus, as IntelliJ's does when the editor
   * stops showing; on a phone it used to float over the tool window page the pager slid to.
   */
  @Test
  fun theCompletionPopupClosesWhenTheEditorLosesFocus() {
    val shownLookup = mutableStateOf<Lookup?>(null)
    val other = FocusRequester()
    showUi(
      300,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Column {
            EditorView(
              file,
              scheme,
              actions,
              Modifier.size(300.dp, 200.dp).testTag("editor"),
              lookup = shownLookup.value,
            )
            Box(Modifier.size(40.dp).focusRequester(other).focusable())
          }
        }
      },
    ) {
      onNodeWithTag("editor").performClick()
      waitForIdle()
      shownLookup.value = lookup
      waitForIdle()
      assertEquals(emptyList(), keys.filter { it.startsWith("lookup") }, "while focused")
      runOnIdle { other.requestFocus() }
      waitForIdle()
      assertEquals(listOf("lookup CANCEL"), keys.filter { it.startsWith("lookup") })
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/813
   *
   * A list that got empty while typing isn't drawn, but took the next key: Enter typed after "abc"
   * did nothing. As in IntelliJ, the key closes the list and does what it does without one.
   */
  @Test
  fun aListThatGotEmptyTakesNoKey() {
    val shownLookup = mutableStateOf<Lookup?>(lookup)
    lateinit var keyboard: EditorTextTarget
    val unhandled = mutableListOf<Key>()
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides
            { target ->
              keyboard = target
              Modifier
            },
        ) {
          Box(
            Modifier.onKeyEvent {
              if (it.type == KeyEventType.KeyDown) unhandled += it.key
              false
            },
          ) {
            EditorView(
              file,
              scheme,
              actions,
              Modifier.size(300.dp, 200.dp).testTag("editor"),
              lookup = shownLookup.value,
            )
          }
        }
      },
    ) {
      fun press(key: Key): List<String> {
        keys.clear()
        unhandled.clear()
        onNodeWithTag("editor").performKeyInput { pressKey(key) }
        waitForIdle()
        return keys.toList()
      }
      onNodeWithTag("editor").performClick()
      waitForIdle()
      assertEquals(listOf("lookup ACCEPT"), press(Key.Enter), "with a suggestion")
      assertEquals(listOf("lookup CANCEL"), press(Key.Escape), "with a suggestion")
      assertEquals(emptyList(), unhandled, "Escape with a suggestion")

      shownLookup.value = lookup.copy(items = emptyList())
      waitForIdle()
      assertEquals(listOf("lookup CANCEL", "key ENTER"), press(Key.Enter))
      assertEquals(listOf("lookup CANCEL"), press(Key.Escape))
      assertEquals(listOf(Key.Escape), unhandled, "Escape goes on")
      for (key in listOf(Key.Tab, Key.DirectionUp, Key.DirectionDown)) {
        assertEquals(listOf("lookup CANCEL"), press(key).filter { it.startsWith("lookup") }, "$key")
      }
      keys.clear()
      KeyboardText { keyboard }.commit("\n")
      assertEquals(listOf("key ENTER"), keys, "the soft keyboard's Enter")
    }
  }
}
