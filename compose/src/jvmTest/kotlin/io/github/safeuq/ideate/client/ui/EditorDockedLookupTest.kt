package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.session.DocumentationOptions
import io.github.safeuq.ideate.client.session.DocumentationPage
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.session.QuickDocumentation
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.PopupHost
import io.github.safeuq.ideate.client.ui.component.WindowLayerPopupHost
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Completion and Quick Documentation docked at the lower edge of a small screen, and the editor.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class EditorDockedLookupTest {
  private var size by mutableStateOf(DpSize(412.dp, 915.dp))
  private var keyboard by mutableStateOf(0)
  private var isWindowFocused by mutableStateOf(true)
  private var caretRow by mutableStateOf(LAST_ROW)
  private var lookup by mutableStateOf<Lookup?>(null)
  private var hasDocumentation by mutableStateOf(false)
  private val outside = FocusRequester()
  private var back: (() -> Unit)? = null
  private var takesFocus: Boolean? = null
  /** The app's own host, which also tells whether the last popup took the focus. */
  private val host =
    object : PopupHost {
      @Composable
      override fun Show(
        position: PopupPositionProvider,
        onDismissRequest: (() -> Unit)?,
        focusable: Boolean,
        frame: PopupFrame?,
        docks: Boolean,
        content: @Composable () -> Unit,
      ) {
        takesFocus = focusable
        WindowLayerPopupHost.Show(position, onDismissRequest, focusable, frame, docks, content)
      }
    }
  private var isText by mutableStateOf(true)
  private val keys = mutableListOf<String>()
  private val rows = LazyListState(LAST_ROW)
  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22),
          "IDENTIFIER_UNDER_CARET_ATTRIBUTES" to TextStyle(background = HIGHLIGHTED),
        ),
      ),
      listOf(emptyMap()),
      emptyMap(),
    )
  private val actions =
    EditorActions(
      type = {},
      key = {},
      moveCaret = { _, _, _ -> },
      undo = {},
      redo = {},
      lookupKey = { keys += "$it" },
    )
  private var text by mutableStateOf((0..LAST_ROW).joinToString("\n") { "line$it" })

  private fun items(count: Int, group: String? = null) =
    List(count) {
      LookupItem("$group$it", "e$it", "${group ?: "item"}$it", "", "", null, false, false, group)
    }

  private fun lookup(items: List<LookupItem>, selected: Int = 0) =
    Lookup("/Main.java", items, selected, "", true, null)

  private val documentation: @Composable () -> Unit = {
    CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
      QuickDocumentationPopup(
        QuickDocumentation("/Main.java").opened(DocumentationPage("<p>about it</p>", "alpha")),
        null,
        {},
        {},
        DocumentationOptions(),
        {},
        {},
      )
    }
  }

  /** 100 lines in a phone's window, 70 dp under its top; the caret is on [caretRow]. */
  private fun editor(check: ComposeUiTest.() -> Unit) =
    showUi(
      1000,
      1000,
      {
        val insets =
          object : PlatformWindowInsets {
            override val ime = PlatformInsets(bottom = keyboard)
          }
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalPlatformWindowInsets provides insets,
          LocalPopupHost provides host,
          LocalBackHandler provides { enabled, onBack -> back = onBack.takeIf { enabled } },
        ) {
          ResizableWindow(size, isWindowFocused) {
            val focus = remember { FocusRequester() }
            Column(Modifier.fillMaxSize().padding(bottom = keyboard.dp)) {
              Spacer(Modifier.height(EDITOR_TOP).focusRequester(outside).focusTarget())
              val caret = text.indexOf("line$caretRow")
              EditorView(
                EditorFile(
                  "/Main.java",
                  text,
                  emptyList(),
                  emptyList(),
                  editable = true,
                  caret = caret,
                ),
                scheme,
                actions,
                Modifier.testTag("editor").weight(1f).focusRequester(focus),
                lookup = lookup,
                caretPopup =
                  documentation
                    .takeIf { hasDocumentation }
                    ?.let {
                      EditorCaretPopup(it, isText, onDismiss = { hasDocumentation = false })
                    },
                sharedListState = rows,
              )
            }
            LaunchedEffect(Unit) { focus.requestFocus() }
          }
        }
      },
      check,
    )

  /** Upper and lower edge of the caret's line in the window; the editor draws its text itself. */
  private fun ComposeUiTest.caretLine(): Pair<Dp, Dp> {
    waitForIdle()
    val row = rows.layoutInfo.visibleItemsInfo.single { it.index == caretRow }
    return with(density) {
      EDITOR_TOP + row.offset.toDp() to EDITOR_TOP + (row.offset + row.size).toDp()
    }
  }

  private fun ComposeUiTest.assertCaretIsAbove(topItem: String) {
    val (top, bottom) = caretLine()
    assertTrue(top >= EDITOR_TOP, "caret's line from $top")
    assertTrue(bottom <= boundsOfText(topItem).top, "caret's line to $bottom, over $topItem")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The last line of a file goes above the list, also when that grows or the keyboard opens, and
   * back when the list closes.
   */
  @Test
  fun theCaretsLineStaysAboveTheList() = editor {
    val before = caretLine()
    lookup = lookup(items(2))
    assertCaretIsAbove("item1")
    lookup = lookup(items(8))
    assertCaretIsAbove("item7")
    keyboard = 336
    assertCaretIsAbove("item7")
    keyboard = 0
    lookup = null
    assertEquals(before, caretLine())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun aCaretThatIsAboveTheListScrollsNothing() = editor {
    caretRow = 2
    val before = caretLine()
    lookup = lookup(items(8))
    assertCaretIsAbove("item7")
    assertEquals(before, caretLine())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Little height: the list gets shorter, so that one line of the editor is left.
   */
  @Test
  fun aLongListLeavesTheCaretsLine() = editor {
    size = DpSize(412.dp, 640.dp)
    keyboard = 400
    lookup = lookup(items(30))
    val caretTop = caretLine().first
    assertTrue(caretTop >= EDITOR_TOP, "caret's line from $caretTop")
    val shown = (0 until 30).filter { onAllNodesWithText("item$it").fetchSemanticsNodes().any() }
    assertCaretIsAbove("item${shown.last { boundsOfText("item$it").height >= 15.dp }}")
    assertEquals(0, shown.first())
    assertTrue(shown.size < 11, "$shown")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The closest match is the lowest, over the whole width, and the arrows go the way they show.
   */
  @Test
  fun theListIsUpsideDown() = editor {
    lookup = lookup(items(3))
    waitForIdle()
    assertTrue(boundsOfText("item0").top > boundsOfText("item1").top)
    assertTrue(boundsOfText("item1").top > boundsOfText("item2").top)
    press(Key.DirectionUp)
    press(Key.DirectionDown)
    assertEquals(listOf("DOWN", "UP"), keys)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A group is above the other entries, with its header above its entries.
   */
  @Test
  fun aGroupsHeaderIsAboveItsEntries() = editor {
    lookup = lookup(items(2) + items(2, "Commands"))
    waitForIdle()
    val order = listOf("Commands", "Commands1", "Commands0", "item1", "item0")
    assertEquals(order, order.sortedBy { boundsOfText(it).top })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A long type text left no room for the entry's name; the name goes first, the tail last.
   */
  @Test
  fun aLongTypeTextLeavesTheNameItsWidth() = editor {
    lookup = lookup(items(2))
    waitForIdle()
    // The row merges its texts, so the name's own node is only in the unmerged tree.
    val name = onNodeWithText("item0", useUnmergedTree = true)
    val width = name.getBoundsInRoot().width
    val long = "Stores elements of java.util.Collection into array of the same type"
    lookup = lookup(items(2).map { it.copy(typeText = long) })
    waitForIdle()
    assertEquals(width, name.getBoundsInRoot().width)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun aLongListShowsTheSelectedEntry() = editor {
    lookup = lookup(items(30))
    waitForIdle()
    onNodeWithText("item0").assertExists()
    lookup = lookup(items(30), selected = 20)
    waitForIdle()
    onNodeWithText("item20").assertExists()
    onNodeWithText("item0").assertDoesNotExist()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * From 600 dp on and sideways: under the caret, the usual order and arrows, nothing scrolled.
   */
  @Test
  fun aWideWindowShowsItAtTheCaret() = editor {
    caretRow = 2
    for (wide in listOf(DpSize(700.dp, 915.dp), DpSize(915.dp, 412.dp))) {
      size = wide
      lookup = null
      keys.clear()
      val before = caretLine()
      lookup = lookup(items(3))
      assertEquals(before, caretLine())
      val first = boundsOfText("item0")
      assertTrue(first.top >= before.second && first.top < before.second + 24.dp, "$first")
      assertTrue(boundsOfText("item1").top > first.top)
      press(Key.DirectionUp)
      assertEquals(listOf("UP"), keys)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * With a hardware keyboard a row took the focus and was drawn darker, as a second selected row.
   */
  @Test
  fun theRowsTakeNoFocus() = editor {
    lookup = lookup(items(3))
    waitForIdle()
    for (item in 0..2) {
      val row = onNodeWithText("item$item")
      row.performSemanticsAction(SemanticsActions.RequestFocus)
      row.assertIsNotFocused()
    }
  }

  /** The lines with the highlighted background, seen at the right, where there is no text. */
  private fun ComposeUiTest.highlighted(): List<Int> {
    waitForIdle()
    val pixels = onAllNodes(isRoot()).onFirst().captureToImage().toPixelMap()
    return rows.layoutInfo.visibleItemsInfo
      .filter { row ->
        val y = EDITOR_TOP.value.toInt() + row.offset + row.size / 2
        y in 0 until pixels.height && pixels[300, y] == Color(HIGHLIGHTED)
      }
      .map { it.index }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The line of Quick Documentation is above it with the keyboard open and after that closes,
   * highlighted until the documentation closes.
   */
  @Test
  fun theDocumentationsLineIsHighlightedAboveIt() = editor {
    keyboard = 336
    caretLine()
    assertEquals(emptyList(), highlighted())
    runOnIdle { outside.requestFocus() }
    hasDocumentation = true
    assertCaretIsAbove("about it")
    assertEquals(listOf(LAST_ROW), highlighted())
    keyboard = 0
    assertCaretIsAbove("about it")
    assertEquals(listOf(LAST_ROW), highlighted())
    val popup = onNode(isPopup()).captureToImage().toPixelMap()
    val left = boundsOfText("about it").top.value.toInt()
    assertEquals(listOf(1f, 1f), listOf(popup[0, left].alpha, popup[411, left].alpha))
    hasDocumentation = false
    assertEquals(emptyList(), highlighted())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Scrolled so that the caret's line is cut by the editor's lower edge, or is out of view: the
   * documentation brings it into view, or its line would be highlighted where nobody sees it.
   */
  @Test
  fun aLineThatWasCutOrOutOfViewIsAboveTheDocumentation() = editor {
    caretRow = 50
    for (before in listOf(0, 336)) for (scrolledTo in listOf(null, 5, 70)) {
      hasDocumentation = false
      keyboard = before
      waitForIdle()
      runOnIdle { rows.requestScrollToItem(scrolledTo ?: 40) }
      waitForIdle()
      // The caret's line half over the lower edge.
      if (scrolledTo == null) {
        val row = rows.layoutInfo.visibleItemsInfo.single { it.index == 50 }
        val cut = rows.layoutInfo.viewportEndOffset - row.size / 2
        runOnIdle { rows.dispatchRawDelta((row.offset - cut).toFloat()) }
        waitForIdle()
      }
      hasDocumentation = true
      assertCaretIsAbove("about it")
      keyboard = 0
      assertCaretIsAbove("about it")
      assertEquals(listOf(50), highlighted())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Over an open keyboard the documentation leaves the editor the focus, or Android would close the
   * keyboard. Escape, Back, typing and a moved caret close it.
   */
  @Test
  fun theDocumentationLeavesTheKeyboardOpen() = editor {
    val closing =
      mapOf<String, () -> Unit>(
        "Escape" to { press(Key.Escape) },
        "Back" to { runOnIdle { back!!() } },
        "a moved caret" to { caretRow-- },
        "typing" to { text += "x" },
      )
    for ((name, close) in closing) {
      keyboard = 336
      waitForIdle()
      hasDocumentation = true
      assertCaretIsAbove("about it")
      assertEquals(false, takesFocus, name)
      // Closed by hand meanwhile: the documentation stays as it is.
      keyboard = 0
      assertCaretIsAbove("about it")
      assertEquals(false, takesFocus, name)
      close()
      waitForIdle()
      assertEquals(false, hasDocumentation, name)
      assertEquals(null, back, name)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Quick Documentation chosen in a menu: the menu took the focus, so the keyboard closed, and it
   * comes back when the menu gives the focus back. The documentation opens before that.
   */
  @Test
  fun aMenuThatClosedTheKeyboardMakesNoDifference() = editor {
    fun openFromMenu(): Boolean? {
      isWindowFocused = false
      waitForIdle()
      keyboard = 0
      waitForIdle()
      isWindowFocused = true
      waitForIdle()
      hasDocumentation = true
      waitForIdle()
      return takesFocus.also {
        hasDocumentation = false
        waitForIdle()
      }
    }
    keyboard = 336
    waitForIdle()
    assertEquals(false, openFromMenu())
    keyboard = 336
    waitForIdle()
    // The user closes the keyboard.
    keyboard = 0
    waitForIdle()
    assertEquals(true, openFromMenu())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Without the keyboard, and in a wide window with it, the documentation takes the focus and its
   * keys, as in IntelliJ.
   */
  @Test
  fun withoutAKeyboardTheDocumentationTakesTheFocus() = editor {
    for ((window, height) in listOf(DpSize(412.dp, 915.dp) to 0, DpSize(700.dp, 915.dp) to 336)) {
      hasDocumentation = false
      size = window
      keyboard = height
      waitForIdle()
      hasDocumentation = true
      waitForIdle()
      assertEquals(true, takesFocus, "$window")
      assertEquals(null, back)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * From 600 dp on, sideways, and for a list at the caret: as before, at the caret, without a
   * highlighted line. Turned upright again it docks.
   */
  @Test
  fun elsewhereTheDocumentationIsAtTheCaret() = editor {
    caretRow = 2
    for (wide in listOf(DpSize(700.dp, 915.dp), DpSize(915.dp, 412.dp))) {
      size = wide
      hasDocumentation = false
      val before = caretLine()
      hasDocumentation = true
      assertEquals(emptyList(), highlighted())
      assertEquals(before, caretLine())
      assertTrue(boundsOfText("about it").top - before.second in 0.dp..40.dp)
    }
    size = DpSize(412.dp, 915.dp)
    assertEquals(listOf(2), highlighted())
    assertTrue(boundsOfText("about it").top > 700.dp)
    isText = false
    assertEquals(emptyList(), highlighted())
    assertTrue(boundsOfText("about it").top < 200.dp)
  }

  private fun ComposeUiTest.press(key: Key) {
    onNodeWithTag("editor").performKeyInput { pressKey(key) }
    waitForIdle()
  }

  private companion object {
    const val LAST_ROW = 99
    const val HIGHLIGHTED = 0xFF373B39
    val EDITOR_TOP = 70.dp
  }
}
