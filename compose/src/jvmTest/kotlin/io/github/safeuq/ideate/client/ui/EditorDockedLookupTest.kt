package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.session.BreakpointEditorRequest
import io.github.safeuq.ideate.client.session.ChangeMarker
import io.github.safeuq.ideate.client.session.ChangeMarkers
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.DocumentationOptions
import io.github.safeuq.ideate.client.session.DocumentationPage
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.FullValue
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.HighlightInfo
import io.github.safeuq.ideate.client.session.InlinePiece
import io.github.safeuq.ideate.client.session.InlineValue
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.QuickDocumentation
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.UsageRow
import io.github.safeuq.ideate.client.session.UsagesPopup
import io.github.safeuq.ideate.client.session.ValueStyle
import io.github.safeuq.ideate.client.session.ValueText
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.boundsOfTag
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.LocalWindowTop
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.PopupHost
import io.github.safeuq.ideate.client.ui.component.WindowLayerPopupHost
import io.github.safeuq.ideate.client.ui.component.endsLinePopups
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * The popups of a line of the editor on a small screen: as wide as the window, right below the
 * line.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class EditorDockedLookupTest {
  private var size by mutableStateOf(DpSize(412.dp, 915.dp))
  private var keyboard by mutableStateOf(0)
  private var isWindowFocused by mutableStateOf(true)
  private var caretRow by mutableStateOf(LAST_ROW)
  private var windowTop by mutableStateOf(0.dp)
  private var lookup by mutableStateOf<Lookup?>(null)
  private var usages by mutableStateOf<UsagesPopup?>(null)
  private var list by mutableStateOf<PopupList?>(null)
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
  private var problems by mutableStateOf<List<Highlight>>(emptyList())
  private var values by mutableStateOf(InlineValueLinks())
  private var breakpoint by mutableStateOf<LineBreakpoint?>(null)
  private var logging = false
  private var editorTop = 70.dp
  /** The rows between the editor and the keyboard or status bar, e.g. the path. */
  private var rowsUnder = 0.dp
  private var statusBar = 0.dp
  private var changes by mutableStateOf<List<ChangeMarker>>(emptyList())
  private var oldText = "was so"
  private val shownEditor = ShownEditor()
  private val keys = mutableListOf<String>()
  private lateinit var softKeyboard: EditorTextTarget
  private val rows = LazyListState(LAST_ROW)
  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22),
        ),
      ),
      listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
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
      usagesKey = { keys += "$it" },
      selectUsage = {
        keys += "$it"
        usages = usages?.copy(selected = it)
      },
      runAction = { id, answered ->
        keys += id
        answered(true)
      },
      changeMarkerOldContent = { _, found -> found(oldText) },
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
      Box(Modifier.testTag("documentation"), propagateMinConstraints = true) {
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
        val mainDensity = LocalDensity.current
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalPlatformWindowInsets provides insets,
          LocalPopupHost provides host,
          LocalWindowTop provides { with(mainDensity) { windowTop.roundToPx() } },
          LocalBackHandler provides { enabled, onBack -> back = onBack.takeIf { enabled } },
          LocalEditorTextInput provides
            { target ->
              softKeyboard = target
              Modifier
            },
        ) {
          ResizableWindow(size, isWindowFocused) {
            val focus = remember { FocusRequester() }
            Column(Modifier.fillMaxSize().padding(bottom = keyboard.dp)) {
              Spacer(Modifier.height(editorTop).focusRequester(outside).focusTarget())
              val caret = text.indexOf("line$caretRow")
              EditorView(
                EditorFile(
                  "/Main.java",
                  text,
                  problems,
                  emptyList(),
                  editable = true,
                  caret = caret,
                  changeMarkers = changes,
                ),
                scheme,
                actions,
                Modifier.testTag("editor").weight(1f).focusRequester(focus),
                lookup = lookup,
                usages = usages,
                caretPopup =
                  list?.let { open ->
                    EditorCaretPopup(
                      { ClientListPopupView(open, onChoose = {}, onCancel = {}) },
                      onDismiss = { list = null },
                    )
                  }
                    ?: documentation
                      .takeIf { hasDocumentation }
                      ?.let {
                        EditorCaretPopup(
                          it,
                          isText = true,
                          onDismiss = { hasDocumentation = false },
                        )
                      },
                inlineValues = values,
                sharedListState = rows,
                breakpoints = listOfNotNull(breakpoint),
                breakpointEditor =
                  breakpoint?.let { BreakpointEditorRequest(it.id.toString(), logging) },
                shownEditor = shownEditor,
              )
              Spacer(Modifier.height(rowsUnder))
              if (keyboard == 0) Spacer(Modifier.height(statusBar).endsLinePopups())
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
      editorTop + row.offset.toDp() to editorTop + (row.offset + row.size).toDp()
    }
  }

  private fun ComposeUiTest.assertCaretIsAbove(topItem: String) {
    val (top, bottom) = caretLine()
    assertTrue(top >= editorTop, "caret's line from $top")
    assertTrue(bottom <= boundsOfText(topItem).top, "caret's line to $bottom, over $topItem")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The list is right below the caret's line, as wide as the window. With too little room the code
   * scrolls the line up, also for a longer list and when the keyboard opens, and back at the end.
   */
  @Test
  fun theListIsRightBelowTheCaretsLine() = editor {
    val before = caretLine()
    lookup = lookup(items(2))
    assertRightBelow(LAST_ROW, 40.dp)
    // All rows, not only the five that usages get at least.
    lookup = lookup(items(11))
    assertRightBelow(LAST_ROW, 240.dp)
    keyboard = 336
    assertRightBelow(LAST_ROW, 240.dp)
    keyboard = 0
    lookup = null
    // Only the empty lines below the text (issue 1138) stay in view.
    val emptyLines = 22.dp * EditorKind.MAIN_EDITOR.emptyLines
    assertEquals(before.first - emptyLines to before.second - emptyLines, caretLine())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1064
   *
   * The list was seen at its place some frames before the code scrolled there, over the line being
   * typed. In no frame is it over the caret's line.
   */
  @Test
  fun theListIsNotSeenBeforeTheCodeScrolls() = editor {
    mainClock.autoAdvance = false
    lookup = lookup(items(8))
    var seenIn = 0
    repeat(30) { frame ->
      mainClock.advanceTimeByFrame()
      waitForIdle()
      if (onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty()) return@repeat
      val popup = onAllNodes(isPopup()).onLast().captureToImage().toPixelMap()
      val top =
        (0 until 915).firstOrNull { y -> (0..411).all { popup[it, y] == Islands.popupBorder } }
      if (top == null) return@repeat
      seenIn++
      val (_, bottom) = caretLine()
      assertTrue(top.dp >= bottom - 1.dp, "frame $frame: the list from $top, the line to $bottom")
    }
    assertTrue(seenIn > 15, "seen in $seenIn frames")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1092
   *
   * An editor in an Android popup, e.g. Find's preview, measures its place in that popup's window,
   * which here seems to be 60 dp under the main one's top: the list is that much lower, and moves
   * with it.
   */
  @Test
  fun theListMovesWithThePopupAroundTheEditor() {
    caretRow = 50
    editor {
      rows.requestScrollToItem(48)
      waitForIdle()
      lookup = lookup(items(2))
      waitForIdle()
      val before = boundsOfText("item0").top
      windowTop = 60.dp
      waitForIdle()
      assertEquals(before + 60.dp, boundsOfText("item0").top)
      windowTop = 30.dp
      waitForIdle()
      assertEquals(before + 30.dp, boundsOfText("item0").top)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1092
   *
   * In a docked popup, and in the same one of a wide window, the list is right below the line.
   */
  @Test
  fun inAPopupTheListIsRightBelowTheLine() {
    text = "\n\n\nword"
    editorTop = 0.dp
    var isOpen by mutableStateOf(false)
    showUi(
      1000,
      1000,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ResizableWindow(size) {
            AppPopup(
              object : PopupPositionProvider {
                override fun calculatePosition(
                  anchorBounds: IntRect,
                  windowSize: IntSize,
                  layoutDirection: LayoutDirection,
                  popupContentSize: IntSize,
                ) = IntOffset(100, 200)
              },
              docks = true,
            ) {
              EditorView(
                EditorFile(
                  "/Main.java",
                  text,
                  emptyList(),
                  emptyList(),
                  editable = true,
                  caret = 7,
                ),
                scheme,
                actions,
                Modifier.testTag("editor").size(400.dp, 500.dp),
                lookup = lookup.takeIf { isOpen },
                sharedListState = rows,
              )
            }
          }
        }
      },
    ) {
      lookup = lookup(items(2))
      for (window in listOf(DpSize(412.dp, 915.dp), DpSize(1000.dp, 915.dp))) {
        size = window
        isOpen = false
        waitForIdle()
        isOpen = true
        waitForIdle()
        val row = rows.layoutInfo.visibleItemsInfo.single { it.index == 3 }
        val line = boundsOfTag("editor").top + with(density) { (row.offset + row.size).toDp() }
        val top = boundsOfText("item0").top
        assertTrue(top >= line && top < line + 10.dp, "$window: the list $top, the line to $line")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1064
   *
   * On Android the list's window and the editor's don't show the same frame at the same time, so
   * the line is at its place for some frames before the list is seen.
   */
  @Test
  fun theListWaitsForTheEditorsWindow() = editor {
    mainClock.autoAdvance = false
    lookup = lookup(items(8))
    val lines = mutableListOf<Any>()
    val isSeen =
      (0 until 30).any {
        mainClock.advanceTimeByFrame()
        waitForIdle()
        lines += caretLine()
        if (onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty()) return@any false
        val popup = onAllNodes(isPopup()).onLast().captureToImage().toPixelMap()
        (0 until 915).any { y -> (0..411).all { popup[it, y] == Islands.popupBorder } }
      }
    assertTrue(isSeen, "the list isn't seen")
    assertTrue(lines.first() != lines.last(), "the code hasn't scrolled")
    assertEquals(1, lines.takeLast(4).distinct().size, "the line's places: $lines")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1064
   *
   * Only a list that the code scrolls for waits: with room below the line, and in a wide window, it
   * is seen as soon as it has its size.
   */
  @Test
  fun aListWithRoomIsSeenAtOnce() = editor {
    caretRow = 50
    waitForIdle()
    rows.requestScrollToItem(48)
    waitForIdle()
    assertSeenAtOnce()
    size = DpSize(1000.dp, 915.dp)
    caretRow = LAST_ROW
    waitForIdle()
    assertSeenAtOnce()
  }

  private fun ComposeUiTest.assertSeenAtOnce() {
    mainClock.autoAdvance = false
    lookup = lookup(items(8))
    var frames = 0
    while (onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty()) {
      assertTrue(frames++ < 30, "no list")
      mainClock.advanceTimeByFrame()
      waitForIdle()
    }
    // A popup's first frame is always empty, its size isn't known yet.
    val seenIn =
      (0..2).firstOrNull {
        val popup = onAllNodes(isPopup()).onLast().captureToImage().toPixelMap()
        val isSeen =
          (0 until popup.height).any { y ->
            (0 until popup.width).count { popup[it, y] == Islands.popupBorder } > 100
          }
        if (!isSeen) {
          mainClock.advanceTimeByFrame()
          waitForIdle()
        }
        isSeen
      }
    assertTrue(seenIn != null, "not seen in its first frames, $size")
    mainClock.autoAdvance = true
    lookup = null
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * While the user types the list gets shorter and longer: the line stays where it is, also the
   * last one of a file.
   */
  @Test
  fun theLineStaysWhileTheListChanges() = editor {
    keyboard = 336
    lookup = lookup(items(8))
    val before = caretLine()
    for (count in listOf(3, 1, 6, 8)) {
      lookup = lookup(items(count))
      assertEquals(before, caretLine(), "$count entries")
      assertRightBelow(LAST_ROW, 20.dp)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * An editor too low to scroll for it, e.g. the lower one of two: the list is above the line, and
   * stays there however short it gets.
   */
  @Test
  fun aLowEditorKeepsTheListAboveTheLine() {
    editorTop = 430.dp
    keyboard = 336
    // Room for one entry below the line, not for eight.
    caretRow = LAST_ROW - 2
    editor {
      for (count in listOf(8, 3, 1, 8)) {
        lookup = lookup(items(count))
        val (top) = caretLine()
        val last = boundsOfText("item${count - 1}")
        assertTrue(last.bottom <= top && last.bottom > top - 12.dp, "$count to $last, line at $top")
        assertTrue(boundsOfText("item0").top >= 0.dp)
      }
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun aCaretThatIsAboveTheListScrollsNothing() = editor {
    caretRow = 2
    val before = caretLine()
    lookup = lookup(items(8))
    assertCaretIsAbove("item0")
    assertEquals(before, caretLine())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Little height: the list gets shorter and scrolls, so that the caret's line is left.
   */
  @Test
  fun aLongListLeavesTheCaretsLine() = editor {
    size = DpSize(412.dp, 640.dp)
    keyboard = 336
    lookup = lookup(items(30))
    assertRightBelow(LAST_ROW, 150.dp)
    assertCaretIsAbove("item0")
    val shown = (0 until 30).filter { onAllNodesWithText("item$it").fetchSemanticsNodes().any() }
    assertTrue(shown.size < 11, "$shown")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Only a popup at the lower edge is upside down: the closest match is the highest, a group comes
   * after the other entries, and the arrows go the way they show.
   */
  @Test
  fun theListKeepsItsOrder() = editor {
    lookup = lookup(items(2) + items(2, "Commands"))
    waitForIdle()
    val order = listOf("item0", "item1", "Commands", "Commands0", "Commands1")
    assertEquals(order, order.sortedBy { boundsOfText(it).top })
    press(Key.DirectionUp)
    press(Key.DirectionDown)
    assertEquals(listOf("UP", "DOWN"), keys)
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Quick Documentation is right below its line, as wide as the window, with the keyboard open and
   * after that closes. With too little room the code scrolls the line up.
   */
  @Test
  fun theDocumentationIsRightBelowItsLine() = editor {
    for (row in listOf(3, 60)) {
      hasDocumentation = false
      caretRow = row
      keyboard = 336
      waitForIdle()
      hasDocumentation = true
      assertRightBelow(row, 30.dp)
      keyboard = 0
      assertRightBelow(row, 30.dp)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Scrolled so that the caret's line is cut by the editor's lower edge, or is out of view: the
   * documentation brings it into view.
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
   * The documentation of a suggestion covers the completion list. Escape and Back close only the
   * documentation, and the list is there again; a second time they close the list.
   */
  @Test
  fun theDocumentationOverTheListClosesFirst() = editor {
    keyboard = 336
    for ((name, close) in
      mapOf<String, () -> Unit>(
        "Escape" to { press(Key.Escape) },
        "Back" to { runOnIdle { back!!() } },
      )) {
      keys.clear()
      lookup = lookup(items(8), selected = 1)
      waitForIdle()
      hasDocumentation = true
      // As high as the list, which would show under a short text.
      val height = onNodeWithTag("documentation").getBoundsInRoot().height
      assertTrue(height >= 170.dp, "$height")
      assertRightBelow(LAST_ROW, 170.dp)
      close()
      waitForIdle()
      assertEquals(false, hasDocumentation, name)
      assertEquals(emptyList(), keys, name)
      assertCaretIsAbove("item0")
      close()
      waitForIdle()
      assertEquals(listOf("CANCEL"), keys, name)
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
   * From 600 dp on and sideways: at the caret, not as wide as the window. Turned upright again it
   * is as wide.
   */
  @Test
  fun elsewhereTheDocumentationIsAtTheCaret() = editor {
    caretRow = 2
    for (wide in listOf(DpSize(700.dp, 915.dp), DpSize(915.dp, 412.dp))) {
      size = wide
      hasDocumentation = false
      val before = caretLine()
      hasDocumentation = true
      assertEquals(before, caretLine())
      assertTrue(boundsOfText("about it").top - before.second in 0.dp..40.dp)
    }
    size = DpSize(412.dp, 915.dp)
    assertRightBelow(2, 30.dp)
  }

  private fun usages(count: Int, place: IntOffset? = null) =
    UsagesPopup(
      "/Main.java",
      "Method m()",
      "Project",
      List(count) { UsageRow(it, "File$it", it + 1, "use$it", 0, 3) },
      true,
      place = place,
    )

  /**
   * The popup right below [row]: over the whole width, a line at its top and one at its end, where
   * it ends.
   */
  private fun ComposeUiTest.assertRightBelow(
    row: Int,
    height: Dp,
    border: Color = Islands.popupBorder,
  ): Dp {
    waitForIdle()
    val item = rows.layoutInfo.visibleItemsInfo.single { it.index == row }
    val bottom = editorTop + with(density) { (item.offset + item.size).toDp() }
    // The last one covers the others, e.g. a value's whole text its tree.
    val popup = onAllNodes(isPopup()).onLast().captureToImage().toPixelMap()
    val y = bottom.value.roundToInt()
    // The picture has what is under the popup too.
    val lines =
      (0 until 915).filter { at ->
        (0..411).all { popup[it, at] == border }
      }
    assertEquals(y, lines.firstOrNull(), "its upper line, of $lines")
    // A problem's background has the line's colour here.
    if (border != Islands.tooltipBackground)
      assertTrue(popup[0, y + 2] != border, "no line at its side")
    val end = lines.last()
    assertTrue(end < 915 - keyboard, "to $end")
    assertTrue((end - y).dp >= height, "from $y to $end")
    return (end + 1).dp
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * As long as the code can scroll up, a popup ends at the editor's lower edge: it leaves the path
   * and the undo buttons whole.
   */
  @Test
  fun theRowsUnderTheEditorStayWhole() {
    rowsUnder = 60.dp
    editor {
      caretRow = 2
      keyboard = 336
      waitForIdle()
      val low = rows.layoutInfo.visibleItemsInfo.last { it.offset + it.size <= 440 }.index
      values = valueBehind(low)
      clickValue(low)
      assertEquals(519.dp, assertRightBelow(low, 60.dp), "a value")
      values = InlineValueLinks()
      waitForIdle()
      caretRow = LAST_ROW
      lookup = lookup(items(8))
      assertEquals(519.dp, assertRightBelow(LAST_ROW, 150.dp), "the completion")
      lookup = null
      waitForIdle()
      usages = usages(60)
      assertEquals(519.dp, assertRightBelow(LAST_ROW, 170.dp), "the usages")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * With the line as high as it goes and still too little room, a popup goes on right to the
   * keyboard, and doesn't end inside a row.
   */
  @Test
  fun aHighPopupGoesToTheKeyboard() {
    rowsUnder = 60.dp
    size = DpSize(412.dp, 700.dp)
    editor {
      keyboard = 336
      lookup = lookup(items(11))
      waitForIdle()
      assertEquals(364.dp, assertRightBelow(LAST_ROW, 220.dp))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Without a keyboard the status bar is the end. A problem scrolls nothing: one that doesn't fit
   * over the editor's lower edge goes above its line, at its own height.
   */
  @Test
  fun theStatusBarStaysInView() {
    rowsUnder = 90.dp
    statusBar = 30.dp
    editor {
      caretRow = 2
      problems = problemIn(3, (1..300).joinToString(" ") { "word$it" })
      pointAt(3)
      assertEquals(885.dp, assertRightBelow(3, 400.dp), "a long problem")
      pointAt(0, y = 5)
      val low =
        rows.layoutInfo.visibleItemsInfo
          .last { it.offset + it.size <= rows.layoutInfo.viewportEndOffset }
          .index
      problems = problemIn(low)
      pointAt(low)
      val text = boundsOfText("not good")
      val item = rows.layoutInfo.visibleItemsInfo.single { it.index == low }
      val line = editorTop + with(density) { item.offset.toDp() }
      assertTrue(line - text.bottom in 0.dp..24.dp, "a low problem at $text, line at $line")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A value's whole text is at most half the window high, so the code can always go up for it.
   */
  @Test
  fun aLongValueLeavesTheStatusBar() {
    rowsUnder = 90.dp
    statusBar = 30.dp
    editor {
      caretRow = 2
      values = valueBehind(20, (1..200).joinToString("\n") { "text$it" })
      clickValue(20)
      onNodeWithText("View", substring = true).performClick()
      assertEquals(795.dp, assertRightBelow(20, 250.dp))
    }
  }

  private fun ComposeUiTest.assertUsagesInOrder(count: Int) {
    val order = listOf("Method m()") + List(count) { "File$it" } + "Project"
    val tops = order.map { onNodeWithText(it, useUnmergedTree = true).getBoundsInRoot().top }
    assertEquals(tops.sorted(), tops)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Usages of the name at the caret: right below its line, over the whole width, in their normal
   * order. With too little room, also once the keyboard opens, the code scrolls the line up.
   */
  @Test
  fun theUsagesAreRightBelowTheCaretsLine() = editor {
    caretRow = 60
    waitForIdle()
    for (height in listOf(0, 336)) {
      keyboard = height
      usages = usages(3)
      assertRightBelow(60, 100.dp)
      assertEquals(false, takesFocus)
      assertUsagesInOrder(3)
      if (height == 0) {
        usages = null
        waitForIdle()
      }
    }
    press(Key.DirectionUp)
    press(Key.DirectionDown)
    assertEquals(listOf("UP", "DOWN"), keys)
    keyboard = 0
    waitForIdle()
    keyboard = 336
    assertRightBelow(60, 100.dp)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Usages with room for five rows below their line scroll nothing: a long list ends over the
   * keyboard and scrolls inside. At the end of the file the line goes up too.
   */
  @Test
  fun manyUsagesEndOverTheKeyboard() = editor {
    caretRow = 5
    rows.dispatchRawDelta(-100_000f)
    keyboard = 336
    val before = caretLine()
    usages = usages(60)
    assertRightBelow(5, 180.dp)
    assertEquals(before, caretLine())
    usages = null
    caretRow = LAST_ROW
    waitForIdle()
    usages = usages(60)
    assertRightBelow(LAST_ROW, 170.dp)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * In an editor too low for five rows below a line, e.g. the lower one of two, the usages are
   * above it.
   */
  @Test
  fun aLowEditorHasTheUsagesAboveTheLine() {
    editorTop = 450.dp
    editor {
      caretRow = 60
      keyboard = 336
      waitForIdle()
      val line = caretLine()
      usages = usages(3)
      assertEquals(line, caretLine())
      assertUsagesInOrder(3)
      val gap =
        line.first - onNodeWithText("Project", useUnmergedTree = true).getBoundsInRoot().bottom
      assertTrue(gap in 0.dp..12.dp, "$gap over the line")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A click on "2 usages" away from the caret: they are below the clicked line; the caret's line
   * isn't brought into view.
   */
  @Test
  fun theUsagesAreRightBelowTheClickedLine() = editor {
    caretRow = 2
    waitForIdle()
    val clicked = rows.layoutInfo.visibleItemsInfo.last { it.offset + it.size <= 800 }.index
    val height = rows.layoutInfo.visibleItemsInfo.first().size
    usages =
      usages(30, with(density) { IntOffset(40, ((clicked + 0.5f) * height).toDp().value.toInt()) })
    assertRightBelow(clicked, 170.dp)
    val shown = rows.layoutInfo.visibleItemsInfo.map { it.index }
    assertTrue(caretRow !in shown)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun aWideWindowShowsTheUsagesAtTheCaret() = editor {
    caretRow = 2
    for (wide in listOf(DpSize(700.dp, 915.dp), DpSize(915.dp, 412.dp))) {
      size = wide
      usages = null
      keys.clear()
      val before = caretLine()
      usages = usages(3)
      assertEquals(before, caretLine())
      assertTrue(boundsOfText("Method m()").top - before.second in 0.dp..24.dp)
      val tops = List(3) { onNodeWithText("File$it", useUnmergedTree = true).getBoundsInRoot().top }
      assertEquals(tops.sorted(), tops)
      press(Key.DirectionUp)
      assertEquals(listOf("UP"), keys)
    }
  }

  private fun fixes(count: Int, headerAt: Int = -1) =
    PopupList(
      List(count) { PopupRow(null, "fix$it", header = if (it == headerAt) "More" else null) },
      listPopup = true,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Alt+Enter's list doesn't dock: on a small screen too it is at the caret with its first fix on
   * top, narrower than the window, and takes the focus also over an open keyboard.
   */
  @Test
  fun theFixesAreAtTheCaret() = editor {
    caretRow = 5
    rows.dispatchRawDelta(-100_000f)
    for (height in listOf(0, 336)) {
      keyboard = height
      waitForIdle()
      val before = caretLine()
      list = fixes(4, headerAt = 2)
      assertEquals(before, caretLine())
      assertTrue(boundsOfText("fix0").top - before.second in 0.dp..24.dp)
      val order = listOf("fix0", "fix1", "More", "fix2", "fix3")
      assertEquals(order, order.sortedBy { boundsOfText(it).top })
      assertTrue(onNodeWithText("fix0").getBoundsInRoot().right < 300.dp)
      assertEquals(true, takesFocus)
      list = null
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * What is typed searches in the usages; the arrows go in their order.
   */
  @Test
  fun theSearchInTheUsagesGoesInTheirOrder() = editor {
    keyboard = 336
    usages = usages(3)
    waitForIdle()
    KeyboardText { softKeyboard }.commit("use")
    waitForIdle()
    press(Key.DirectionDown)
    press(Key.DirectionDown)
    press(Key.DirectionUp)
    assertEquals(listOf("1", "2", "1"), keys)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun aWideWindowShowsTheFixesAtTheCaret() = editor {
    caretRow = 2
    for (wide in listOf(DpSize(700.dp, 915.dp), DpSize(915.dp, 412.dp))) {
      size = wide
      list = null
      val before = caretLine()
      list = fixes(3, headerAt = 1)
      assertEquals(before, caretLine())
      assertTrue(boundsOfText("fix0").top - before.second in 0.dp..24.dp)
      val order = listOf("fix0", "More", "fix1", "fix2")
      assertEquals(order, order.sortedBy { boundsOfText(it).top })
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Completion leaves the caret in the code. A list that has the keys takes it away, as in
   * IntelliJ, also while the editor keeps the focus for the soft keyboard.
   */
  @Test
  fun onlyAListWithTheKeysHidesTheCaret() = editor {
    // Over more than one blink.
    fun isCaretDrawn() =
      (1..15).any {
        mainClock.advanceTimeBy(100)
        val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
        (0 until pixels.width).any { x ->
          (0 until pixels.height step 4).any { y -> pixels[x, y] == Color.Red }
        }
      }
    keyboard = 336
    lookup = lookup(items(3))
    waitForIdle()
    assertTrue(isCaretDrawn(), "completion")
    lookup = null
    usages = usages(3)
    waitForIdle()
    assertEquals(false, isCaretDrawn(), "usages")
    usages = null
    waitForIdle()
    assertTrue(isCaretDrawn(), "no list")
  }

  /** The mouse goes to the middle of [row], or to [y] px of the editor, and rests there. */
  private fun ComposeUiTest.pointAt(row: Int, y: Int? = null) {
    waitForIdle()
    val at =
      y
        ?: rows.layoutInfo.visibleItemsInfo
          .single { it.index == row }
          .let {
            it.offset + it.size / 2
          }
    onNodeWithTag("editor").performMouseInput {
      // The first event inside the editor isn't a move yet.
      moveTo(Offset(99f, at.toFloat()))
      moveTo(Offset(100f, at.toFloat()))
    }
    mainClock.advanceTimeBy(1500)
    waitForIdle()
  }

  private fun problemIn(row: Int, text: String = "not good"): List<Highlight> {
    val start = this.text.lines().take(row).sumOf { it.length + 1 }
    val info = HighlightInfo("ERROR", 400, text, null, null, null, false, false)
    return listOf(Highlight(1, start, start + 6, 4000, TextStyle(), info))
  }

  private fun ComposeUiTest.assertRowIsAbove(row: Int, popupTop: Dp) {
    val item = rows.layoutInfo.visibleItemsInfo.single { it.index == row }
    val bottom = editorTop + with(density) { (item.offset + item.size).toDp() }
    assertTrue(item.offset >= 0 && bottom <= popupTop, "row to $bottom, popup from $popupTop")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A problem under the mouse: its text is right below its line, or above it with too little room.
   * The code doesn't scroll by itself, and the text closes when the mouse goes elsewhere or the
   * user scrolls.
   */
  @Test
  fun aProblemsTextIsRightBelowItsLine() = editor {
    caretRow = 70
    waitForIdle()
    val high = rows.layoutInfo.visibleItemsInfo[5].index
    problems = problemIn(high)
    pointAt(high)
    assertRightBelow(high, 20.dp)
    pointAt(0, y = 5)
    onNodeWithText("not good").assertDoesNotExist()

    val low =
      rows.layoutInfo.visibleItemsInfo.last {
        it.offset + it.size <= rows.layoutInfo.viewportEndOffset
      }
    problems = problemIn(low.index)
    pointAt(low.index)
    val line = editorTop + with(density) { low.offset.toDp() }
    assertTrue(line - boundsOfText("not good").bottom in 0.dp..24.dp)
    assertEquals(
      low.offset,
      rows.layoutInfo.visibleItemsInfo.single { it.index == low.index }.offset,
    )
    runOnIdle { rows.dispatchRawDelta(-20f) }
    waitForIdle()
    onNodeWithText("not good").assertDoesNotExist()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The keyboard changes only the editor's height: a problem's text stays open below its line.
   */
  @Test
  fun theKeyboardLeavesAProblemOpen() = editor {
    caretRow = 2
    waitForIdle()
    problems = problemIn(12)
    pointAt(12)
    for (height in listOf(300, 0)) {
      keyboard = height
      assertRightBelow(12, 20.dp)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A problem with a long text goes from its line to the window's end.
   */
  @Test
  fun aLongProblemLeavesItsLine() = editor {
    caretRow = 2
    problems = problemIn(3, (1..300).joinToString(" ") { "word$it" })
    pointAt(3)
    assertRightBelow(3, 400.dp)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun aWideWindowShowsAProblemAtItsText() = editor {
    caretRow = 2
    size = DpSize(700.dp, 915.dp)
    problems = problemIn(3)
    pointAt(3)
    val row = rows.layoutInfo.visibleItemsInfo.single { it.index == 3 }
    val bottom = editorTop + with(density) { (row.offset + row.size).toDp() }
    assertTrue(boundsOfText("not good").top - bottom in 0.dp..24.dp)
    runOnIdle { rows.dispatchRawDelta(20f) }
    waitForIdle()
    onNodeWithText("not good").assertDoesNotExist()
  }

  /** A value behind [row]; its popup has the value's tree with a link to the whole text. */
  private fun valueBehind(row: Int, whole: String = "the whole text"): InlineValueLinks {
    val plain = ValueStyle.PLAIN
    val value =
      DebugValue(
        0,
        null,
        DebugValue.Place.VALUE,
        "name",
        listOf(ValueText("name = a", plain)),
        fullValue = FullValue(JsonNull, "View", popup = true),
      )
    val tree = ValueTree(DebugVariables.ofValue(JsonNull, value)) { _, _ -> }
    val shown = InlineValue("name", listOf(InlinePiece("MMMM", false)), 7)
    return InlineValueLinks(mapOf(row to listOf(shown))) { _, _, position, close ->
      val text = { _: FullValue -> flowOf(FullText(whole)) }
      InlineValuePopup(tree, null, scheme, text, position, close)
    }
  }

  private fun ComposeUiTest.clickValue(row: Int) {
    waitForIdle()
    val item = rows.layoutInfo.visibleItemsInfo.single { it.index == row }
    val x = values.placed.getValue(row).single().left + 12f
    onNodeWithTag("editor").performMouseInput { click(Offset(x, item.offset + item.size / 2f)) }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A value while debugging, and its whole text, which opens over the tree: both right below the
   * value's line, as wide as the window, and no line is highlighted.
   */
  @Test
  fun aValueIsRightBelowItsLine() = editor {
    caretRow = 2
    values = valueBehind(5)
    clickValue(5)
    assertRightBelow(5, 60.dp)
    onNodeWithText("View", substring = true).performClick()
    waitForIdle()
    boundsOfText("the whole text")
    assertRightBelow(5, 100.dp)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * With too little room under it, the value's line is scrolled up, and stays there while the whole
   * text closes over the tree.
   */
  @Test
  fun aLowValuesLineIsScrolledUp() = editor {
    caretRow = 70
    waitForIdle()
    val low = rows.layoutInfo.visibleItemsInfo.last { it.offset + it.size <= 800 }.index
    values = valueBehind(low)
    clickValue(low)
    val tree = onNodeWithText("name = a", substring = true)
    assertRowIsAbove(low, tree.getBoundsInRoot().top)
    onNodeWithText("View", substring = true).performClick()
    waitForIdle()
    assertRowIsAbove(low, boundsOfText("the whole text").top)
    assertRightBelow(low, 100.dp)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A value takes the focus, so Android closes the keyboard: the popup stays below its line
   * meanwhile. The keyboard that Set Value opens leaves both in view.
   */
  @Test
  fun aValueStaysWhileTheKeyboardCloses() = editor {
    caretRow = 2
    keyboard = 300
    values = valueBehind(3)
    waitForIdle()
    clickValue(3)
    val tree = onNodeWithText("name = a", substring = true)
    val first = tree.getBoundsInRoot().top
    keyboard = 0
    waitForIdle()
    assertEquals(first, tree.getBoundsInRoot().top)
    keyboard = 300
    waitForIdle()
    assertRowIsAbove(3, tree.getBoundsInRoot().top)
    assertTrue(tree.getBoundsInRoot().bottom < 615.dp, "over the keyboard")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun aWideWindowShowsAValueUnderIt() = editor {
    caretRow = 2
    size = DpSize(700.dp, 915.dp)
    values = valueBehind(3)
    clickValue(3)
    val row = rows.layoutInfo.visibleItemsInfo.single { it.index == 3 }
    val bottom = editorTop + with(density) { (row.offset + row.size).toDp() }
    val top = onNodeWithText("name = a", substring = true).getBoundsInRoot().top
    assertTrue(top - bottom in 0.dp..24.dp, "$top under $bottom")
  }

  /** The balloon of a breakpoint in [line] is open. */
  private fun openBreakpoint(line: Int) {
    breakpoint =
      LineBreakpoint(
        JsonPrimitive("b1"),
        "/Main.java",
        line,
        enabled = true,
        temporary = false,
        generalDescription = "Line breakpoint",
      )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The breakpoint balloon: over the whole width, right below its line. The code scrolls so that
   * all of it fits, also over the keyboard its field opens.
   */
  @Test
  fun aBreakpointsBalloonIsRightBelowItsLine() = editor {
    caretRow = 70
    waitForIdle()
    val low = rows.layoutInfo.visibleItemsInfo.last { it.offset + it.size <= 800 }.index
    openBreakpoint(low)
    assertRightBelow(low, 150.dp)
    val field = onNodeWithTag("conditionField").getBoundsInRoot()
    assertTrue(field.left in 0.dp..20.dp && field.right in 392.dp..412.dp, "the field at $field")
    keyboard = 336
    assertRightBelow(low, 150.dp)
    assertTrue(boundsOfText("Done").bottom <= (915 - 336).dp)
    assertTrue(boundsOfText("Done").right > 370.dp, "${boundsOfText("Done")}")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Little height: the balloon scrolls, down to its last button.
   */
  @Test
  fun aHighBreakpointBalloonScrolls() = editor {
    caretRow = 2
    size = DpSize(412.dp, 640.dp)
    keyboard = 336
    logging = true
    openBreakpoint(3)
    waitForIdle()
    onNodeWithText("Done").performScrollTo().assertIsDisplayed()
    assertRowIsAbove(
      3,
      onNode(hasScrollAction() and hasAnyDescendant(hasText("Done"))).getBoundsInRoot().top,
    )
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun aWideWindowShowsTheBreakpointBalloonUnderItsLine() = editor {
    caretRow = 2
    size = DpSize(700.dp, 915.dp)
    openBreakpoint(3)
    waitForIdle()
    val row = rows.layoutInfo.visibleItemsInfo.single { it.index == 3 }
    val middle = editorTop + with(density) { (row.offset + row.size / 2).toDp() }
    // The pointer's 16 and the 5 of the inset, then the title's row.
    assertTrue(boundsOfText("Line breakpoint").top - middle in 21.dp..27.dp)
    assertEquals(385.dp, onNodeWithTag("conditionField").getBoundsInRoot().width)
  }

  /** [count] changed lines from [line] on, and their popup from Next Change. */
  private fun ComposeUiTest.openChange(line: Int, count: Int) {
    fun startOf(row: Int) = text.lines().take(row).sumOf { it.length + 1 }
    changes =
      listOf(
        if (count == 0) ChangeMarker(1, startOf(line), startOf(line), ChangeMarkers.DELETED)
        else ChangeMarker(1, startOf(line), startOf(line + count) - 1, ChangeMarkers.MODIFIED),
      )
    waitForIdle()
    runOnIdle { assertTrue(checkNotNull(shownEditor.perform)("VcsShowNextChangeMarker")) }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The popup of changed lines: right below the last of them; a deletion's is below the line after
   * it.
   */
  @Test
  fun theOldTextIsRightBelowTheChangedLines() {
    for (count in listOf(3, 0)) {
      caretRow = 2
      editor {
        openChange(50, count)
        assertRightBelow(
          if (count == 0) 50 else 52,
          30.dp,
          Islands.color("VersionControl.MarkerPopup.borderColor"),
        )
        assertTrue(
          boundsOfText("was so").top >
            onNodeWithContentDescription("Next Change").getBoundsInRoot().top,
        )
        runOnIdle { checkNotNull(back)() }
        waitForIdle()
        onNodeWithText("was so").assertDoesNotExist()
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A long old text scrolls under the buttons and leaves the changed line.
   */
  @Test
  fun aLongOldTextScrollsUnderItsButtons() = editor {
    caretRow = 2
    oldText = (0..80).joinToString("\n") { "old$it" }
    openChange(50, 1)
    assertRowIsAbove(50, onNodeWithContentDescription("Next Change").getBoundsInRoot().top)
    onNodeWithText("old80").performScrollTo().assertIsDisplayed()
    onNodeWithContentDescription("Next Change").assertIsDisplayed()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun aWideWindowShowsAChangeUnderItsLines() = editor {
    caretRow = 2
    size = DpSize(700.dp, 915.dp)
    openChange(50, 1)
    val row = rows.layoutInfo.visibleItemsInfo.single { it.index == 50 }
    val bottom = editorTop + with(density) { (row.offset + row.size).toDp() }
    val top = onNodeWithContentDescription("Next Change").getBoundsInRoot().top
    assertTrue(top - bottom in 0.dp..12.dp, "$top under $bottom")
  }

  private fun ComposeUiTest.press(key: Key) {
    onNodeWithTag("editor").performKeyInput { pressKey(key) }
    waitForIdle()
  }

  private companion object {
    const val LAST_ROW = 99
  }
}
