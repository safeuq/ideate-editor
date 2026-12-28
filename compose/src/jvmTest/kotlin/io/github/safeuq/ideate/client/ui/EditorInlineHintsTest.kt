package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performMultiModalInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.RdCaretId
import io.github.safeuq.ideate.client.session.CodeVisionEntry
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.HintPart
import io.github.safeuq.ideate.client.session.HintTree
import io.github.safeuq.ideate.client.session.InlineHint
import io.github.safeuq.ideate.client.session.LookupKey
import io.github.safeuq.ideate.client.session.SoftWraps
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.UsagesPopup
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorFont
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorInlineHintsTest {
  private val red = 0xFFFF0000

  private val rowHeight =
    EditorLineMetrics.of(editorFont.size, editorFont.lineSpacing, false).lineHeight

  private fun highlight(offset: Int, hint: InlineHint) =
    Highlight(offset.toLong(), offset, offset, 0, TextStyle(red, red), hint = hint)

  private fun plain(text: String, preceding: Boolean = false) =
    InlineHint(text, InlineHint.Kind.PLAIN, relatesToPrecedingText = preceding)

  /**
   * The boxes' sizes, as measured in JetBrains Client at editor size 13 and line height 22: `e1:`
   * 20 × 14 five below the line's top, `Integer` 58 × 20.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun theBoxesHaveTheClientsSizes() {
    assertEquals(
      HintSize(24, boxLeft = 2, boxTop = 5, boxWidth = 20, boxHeight = 14, 4, baseline = 15),
      HintSize.of(plain("e1:"), 16, 12f, lineHeight = 22, lineBaseline = 16, spaceWidth = 8),
    )
    val type = InlineHint("Integer", InlineHint.Kind.DECLARATIVE, small = false)
    assertEquals(
      HintSize(58, boxLeft = 0, boxTop = 1, boxWidth = 58, boxHeight = 20, 7, baseline = 15),
      HintSize.of(type, 44, 13f, lineHeight = 22, lineBaseline = 16, spaceWidth = 8),
    )
  }

  /**
   * In a wrapped line a hint after the line stands behind the last row, and one inside the text is
   * on the row of its character only.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun aHintAfterAWrappedLineStandsBehindItsLastRow() {
    val visual = SoftWraps("x".repeat(30), 14f, 1f, 1f).rows(intArrayOf(0), emptyList())
    val measured = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr)
    val rows =
      RowHints.byRow(
        listOf(highlight(15, plain("e1:")), highlight(3, plain("behind").copy(atLineEnd = true))),
        visual,
      ) { column, _, hint ->
        PlacedHint(column, hint, 24f, HintSize(24, 0, 0, 0, 0, 0, 0), measured.measure(""), null)
      }
    assertEquals(
      mapOf(visual.visualRowOf(15) to listOf("e1:"), visual.rowCount - 1 to listOf("behind")),
      rows.mapValues { (_, hints) -> hints.hints.map { it.hint.text } },
    )
    assertEquals(listOf(1, 3), listOf(visual.visualRowOf(15), visual.rowCount))
  }

  /**
   * With a hint in the row, a character's x is not its column times the character's width: the
   * caret, the selection and a click must all count the hints before them, each on its own side.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun everyPlaceInTheRowCountsTheHintsBeforeIt() {
    val text = "of(1, name) {\n}\n"
    val visual =
      VisualLines(intArrayOf(0, 14, 16), text.length, listOf(FoldRegion(1, 12, 15, "{...}", false)))
    val measured = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr)
    val rows =
      RowHints.byRow(
        listOf(
          highlight(3, plain("e1:")),
          highlight(10, plain(": String", preceding = true)),
          highlight(13, plain("inside the fold")),
        ),
        visual,
      ) { column, _, hint ->
        PlacedHint(column, hint, 24f, HintSize(24, 0, 0, 0, 0, 0, 0), measured.measure(""), null)
      }
    val hints = rows.getValue(0)
    assertEquals(setOf(0), rows.keys)
    assertEquals(listOf(3, 10), hints.hints.map { it.column })
    // At `1`, whose name hint belongs to it: the caret stands right before the 1.
    assertEquals(
      listOf(0f, 24f, 24f),
      listOf(hints.endShift(3), hints.caretShift(3), hints.textShift(3)),
    )
    // At the `)` behind `name`, whose type hint belongs to the name: the caret stays at the name.
    assertEquals(
      listOf(24f, 24f, 48f),
      listOf(hints.endShift(10), hints.caretShift(10), hints.textShift(10)),
    )
    // Ten wide characters: before, in and after the first hint, then after both.
    assertEquals(
      listOf(2.5f, 3f, 3f, 4f),
      listOf(25f, 30f, 53f, 64f).map { hints.columnAt(it, RowColumns(10f, null)) },
    )
    assertEquals(11f, hints.columnAt(110f + 48f, RowColumns(10f, null)))
  }

  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
      emptyMap(),
    )
  private val carets = mutableListOf<Int>()

  @Composable
  private fun Editor(text: String, hints: List<Highlight>, tag: String) {
    CompositionLocalProvider(LocalClientFonts provides testFonts) {
      EditorView(
        EditorFile("/A.java", text, hints, emptyList(), editable = true),
        scheme,
        EditorActions({}, {}, { caret, _, _ -> carets += caret }, {}, {}),
        Modifier.size(300.dp, 100.dp).testTag(tag),
      )
    }
  }

  /** The columns of the first line with a pixel for which [isShown] holds. */
  private fun ComposeUiTest.columns(tag: String, isShown: (Color) -> Boolean): List<Int> {
    val pixels = onNodeWithTag(tag).captureToImage().toPixelMap()
    val height = (20 * density.density).toInt()
    return (0 until pixels.width).filter { x -> (0 until height).any { isShown(pixels[x, it]) } }
  }

  private val isText = { color: Color -> color.green > 0.7f }
  private val isBox = { color: Color -> color.red > 0.4f && color.green < 0.2f }

  /**
   * The editor drew no hints. One pushes the text behind it to the right, and a click on that text
   * puts the caret where it was clicked, not as many characters further as the hint is wide.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun aClickBehindAHintFindsItsCharacter() =
    showUi(
      300,
      100,
      { Editor("of(M);\n", listOf(highlight(3, plain("first:"))), "editor") },
    ) {
      val box = columns("editor", isBox)
      assertTrue(box.isNotEmpty() && box.last() - box.first() > 20 * density.density, "$box")
      val letter = columns("editor", isText).first { it > box.last() }
      onNodeWithTag("editor").performMouseInput {
        // Right part of the M, then the middle of the hint.
        for (x in listOf(letter + 6 * density, (box.first() + box.last()) / 2f)) {
          moveTo(Offset(x, 10 * density))
          press()
          release()
          advanceEventTime(1000)
        }
      }
      waitForIdle()
      assertEquals(listOf(4, 3), carets)
    }

  /**
   * Each part of the text between hints was drawn over the whole row, so with two hints the text
   * stood there three times (seen live). The parts must be the plain text, moved apart.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun hintsMoveTheTextApartWithoutRepeatingIt() {
    val text = "aaaa(M, W, wwww);\n"
    fun textColumns(hints: List<Highlight>): List<Int> {
      var found = emptyList<Int>()
      showUi(300, 100, { Editor(text, hints, "editor") }) { found = columns("editor", isText) }
      return found
    }
    // Without a box or a colour of their own the hints only make room.
    val clear = TextStyle(0xFF000000)
    val hints = listOf(5, 8).map { highlight(it, plain("name:")).copy(style = clear) }
    val without = textColumns(emptyList())
    val with = textColumns(hints)
    // A letter's soft edge may fall on another pixel.
    assertEquals(without.size.toFloat(), with.size.toFloat(), 4f, "not drawn exactly once")
    assertTrue(with.last() > without.last() + 40, "$without $with")
  }

  /**
   * A click on a hint did nothing. With ⌘ or Ctrl it runs the action of the part it hits; a plain
   * one opens the shortened list there, which stays open when the backend sends the hint again; a
   * right click asks for the hint's own menu instead of the editor's.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612
   */
  @Test
  fun aClickOnAHintReachesItsPart() {
    // List<…>: "List" has an action, "…" opens to "Integer".
    val tree =
      HintTree(
        firstChild = listOf(1, -1, 3, 4, -1, 6, 7, -1),
        nextChild = listOf(-1, 2, -1, 5, -1, -1, -1, -1),
        tags = listOf(0, 1, 9, 4, 1, 5, 3, 1),
        texts = listOf(null, "List", null, null, "Integer", null, null, "<...>"),
        actions = setOf(1),
      )
    val parts = tree.parts()
    val hint =
      InlineHint(
        parts.joinToString("") { it.text },
        InlineHint.Kind.DECLARATIVE,
        parts = parts,
        tree = tree,
        tooltip = "a tip",
      )
    val clicks = mutableListOf<Int?>()
    var editorMenus = 0
    var shortcuts = 0
    var hints by mutableStateOf(listOf(highlight(3, hint)))
    val actions =
      EditorActions(
        {},
        {},
        { _, _, _ -> },
        {},
        {},
        openMenu = { editorMenus++ },
        runAction = { _, _ -> shortcuts++ },
        hintClicked = { _, id, action, _ ->
          assertEquals(3L, id)
          clicks += action
        },
        hintMenu = { _, _, action, _ ->
          assertEquals(null, action, "a right click offers no action")
          clicks += null
        },
      )
    showUi(
      300,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile("/A.java", "of(M);\n", hints, emptyList(), editable = true),
            scheme,
            actions,
            Modifier.size(300.dp, 100.dp).testTag("editor"),
          )
        }
      },
    ) {
      val box = columns("editor", isBox)
      fun click(x: Float, button: MouseButton = MouseButton.Primary, control: Boolean = false) {
        onNodeWithTag("editor").performMultiModalInput {
          if (control) key { keyDown(Key.CtrlLeft) }
          mouse {
            moveTo(Offset(x, 10 * density))
            press(button)
            release(button)
            advanceEventTime(1000)
          }
          if (control) key { keyUp(Key.CtrlLeft) }
        }
        waitForIdle()
      }
      val onList = box.first() + 12f * density.density
      val onButton = box.last() - 12f * density.density
      click(onList, control = true)
      assertEquals(listOf<Int?>(1), clicks)
      assertEquals(0, shortcuts, "the click also ran a shortcut's action")
      onNodeWithText("a tip").assertExists()
      // Without Ctrl "List" does nothing, "<...>" opens.
      click(onList)
      assertEquals(box.last(), columns("editor", isBox).last())
      click(onButton)
      val opened = columns("editor", isBox).last()
      assertTrue(opened > box.last(), "${box.last()} $opened")
      hints = listOf(highlight(3, hint.copy(priority = 1)))
      waitForIdle()
      assertEquals(opened, columns("editor", isBox).last())
      assertEquals(listOf<Int?>(1), clicks)
      click(onList, MouseButton.Secondary)
      assertEquals(listOf(1, null), clicks)
      assertEquals(0, editorMenus)
    }
  }

  /**
   * By touch: a long press on a hint asks for its own menu, not the editor's, with the action of
   * the part under the finger, and a tap outside closes the popup at the caret (that menu,
   * Alt+Enter's list). A right click after that offers no action.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612 and
   * https://github.com/safeuq/ideate-editor/issues/682
   */
  @Test
  fun aLongPressOpensAHintsMenuAndATapOutsideClosesIt() {
    val parts = listOf(HintPart("List<", action = 1), HintPart("Integer>", action = 4))
    val hint = InlineHint("List<Integer>", InlineHint.Kind.DECLARATIVE, parts = parts)
    var menu by mutableStateOf(false)
    val asked = mutableListOf<Int?>()
    var editorMenus = 0
    val actions =
      EditorActions(
        {},
        {},
        { _, _, _ -> },
        {},
        {},
        openMenu = { editorMenus++ },
        hintMenu = { _, _, action, _ ->
          asked += action
          menu = true
        },
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile(
              "/A.java",
              "of(M);\n\n\n\n\n\n",
              listOf(highlight(3, hint)),
              emptyList(),
              editable = true,
            ),
            scheme,
            actions,
            Modifier.size(300.dp, 200.dp).testTag("editor"),
            caretPopup =
              if (menu)
                EditorCaretPopup(
                  { Box(Modifier.size(60.dp, 40.dp).testTag("menu")) },
                  onDismiss = { menu = false },
                )
              else null,
          )
        }
      },
    ) {
      val onHint = columns("editor", isBox).last() - 12f * density.density
      onNodeWithTag("editor").performTouchInput { longClick(Offset(onHint, 10 * density)) }
      waitForIdle()
      onNodeWithTag("menu").assertExists()
      assertEquals(0, editorMenus)
      onNodeWithTag("editor").performTouchInput { click(Offset(250 * density, 180 * density)) }
      waitForIdle()
      onNodeWithTag("menu").assertDoesNotExist()
      onNodeWithTag("editor").performMouseInput { rightClick(Offset(onHint, 10 * density)) }
      waitForIdle()
      assertEquals(listOf(4, null), asked)
    }
  }

  /**
   * The hint's menu gets the entry for the pressed part's action only by touch, and not for a part
   * without one or for the "..." that opens a list.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/682
   */
  @Test
  fun aHintsMenuOffersOnlyTheActionOfThePartUnderAFinger() {
    fun asked(part: HintPart, byTouch: Boolean): List<Int?> {
      val hint = InlineHint(part.text, InlineHint.Kind.DECLARATIVE, parts = listOf(part))
      val asked = mutableListOf<Int?>()
      val actions =
        EditorActions(
          {},
          {},
          { _, _, _ -> },
          {},
          {},
          hintMenu = { _, _, action, _ -> asked += action },
        )
      showUi(
        300,
        100,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            EditorView(
              EditorFile(
                "/A.java",
                "of(M);\n",
                listOf(highlight(3, hint)),
                emptyList(),
                editable = true,
              ),
              scheme,
              actions,
              Modifier.size(300.dp, 100.dp).testTag("editor"),
            )
          }
        },
      ) {
        val at = Offset(columns("editor", isBox).average().toFloat(), 10 * density.density)
        if (byTouch) onNodeWithTag("editor").performTouchInput { longClick(at) }
        else onNodeWithTag("editor").performMouseInput { rightClick(at) }
        waitForIdle()
      }
      return asked
    }
    assertEquals(listOf<Int?>(4), asked(HintPart("Integer", action = 4), byTouch = true))
    assertEquals(listOf(null), asked(HintPart("Integer", action = 4), byTouch = false))
    assertEquals(listOf(null), asked(HintPart("Integer"), byTouch = true))
    assertEquals(listOf(null), asked(HintPart("<...>", action = 4, list = 2), byTouch = true))
  }

  /**
   * "2 usages" stands in a row of its own above the method. A click runs it and moves no caret, a
   * right click opens its menu instead of the editor's, and a click on the method's line still
   * finds that line. The click says where it was, and the usages it asks for open there and not at
   * the caret.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612
   */
  @Test
  fun aCodeVisionEntryStandsAboveItsLineAndIsClicked() {
    val entry =
      CodeVisionEntry("usages", "2 usages", actions = listOf(CodeVisionEntry.Action("Own", "own")))
    val text = "class A {\n  void m() {}\n}\n"
    val method =
      Highlight(7, text.indexOf("void"), text.indexOf("()"), 0, TextStyle(), codeVision = entry)
    val clicks = mutableListOf<Pair<Long, String?>>()
    var place: IntOffset? = null
    val usagesKeys = mutableListOf<LookupKey>()
    var usages by mutableStateOf<UsagesPopup?>(null)
    val carets = mutableListOf<Int>()
    var editorMenus = 0
    val actions =
      EditorActions(
        {},
        {},
        { offset, _, _ -> carets += offset },
        {},
        {},
        openMenu = { editorMenus++ },
        usagesKey = { usagesKeys += it },
        codeVisionClicked = { highlight, point, action ->
          clicks += highlight.id to action
          place = point
        },
      )
    showUi(
      1000,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile("/A.java", text, listOf(method), emptyList(), editable = true),
            scheme,
            actions,
            Modifier.size(1000.dp, 200.dp).testTag("editor"),
            usages = usages,
          )
        }
      },
    ) {
      val bounds = onNodeWithText("2 usages").fetchSemanticsNode().boundsInRoot
      onNodeWithText("2 usages").performMouseInput { click(Offset(20 * density, 5 * density)) }
      waitForIdle()
      assertEquals(listOf<Pair<Long, String?>>(7L to null), clicks)
      assertEquals(emptyList(), carets)
      // The entry's row is the second one.
      assertEquals(rowHeight + 5f, place!!.y.toFloat(), 1.5f)
      usages = UsagesPopup("/A.java", "Method m()", "Project", emptyList(), true, place = place)
      waitForIdle()
      val list = onNodeWithText("Method m()").fetchSemanticsNode().boundsInRoot
      val pressed = Offset(bounds.left + 20 * density.density, bounds.top + 5 * density.density)
      assertTrue(
        list.left - pressed.x in 0f..20 * density.density &&
          list.top - pressed.y in 0f..20 * density.density,
        "the list at ${list.topLeft}, the click at $pressed",
      )
      onNodeWithTag("editor").performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals(listOf(LookupKey.CANCEL), usagesKeys)
      usages = null
      waitForIdle()
      onNodeWithText("2 usages").performMouseInput { rightClick() }
      waitForIdle()
      assertEquals(0, editorMenus)
      onNodeWithText("Own").performMouseInput { click() }
      waitForIdle()
      assertEquals(7L to "own", clicks.last())
      // The method's line is the one below the entry's row.
      onNodeWithTag("editor").performMouseInput {
        click(Offset(bounds.left + 2, bounds.bottom + 6 * density))
      }
      waitForIdle()
      assertEquals(text.indexOf("void"), carets.last())
    }
  }

  /**
   * A finger on the text right above "2 usages" sets the caret there. On a touch screen Compose
   * gives everything smaller than 48 dp the touches beside it too, so the usages opened.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/806
   *
   * A tap on the entry leaves a closed soft keyboard closed, one on the text opens it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1105
   */
  @Test
  fun aTapOnTheTextAboveACodeVisionEntrySetsTheCaret() {
    val text = "class A {\n  void m() {}\n}\n"
    val entry = CodeVisionEntry("usages", "2 usages")
    val method =
      Highlight(7, text.indexOf("void"), text.indexOf("()"), 0, TextStyle(), codeVision = entry)
    var clicks = 0
    lateinit var keyboard: EditorTextTarget
    val carets = mutableListOf<Int>()
    val actions =
      EditorActions(
        {},
        {},
        { offset, _, _ -> carets += offset },
        {},
        {},
        codeVisionClicked = { _, _, _ -> clicks++ },
      )
    showUi(
      1000,
      200,
      {
        val platform = LocalViewConfiguration.current
        // As on Android.
        val touchScreen =
          object : ViewConfiguration by platform {
            override val minimumTouchTargetSize = DpSize(48.dp, 48.dp)
          }
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalViewConfiguration provides touchScreen,
          LocalEditorTextInput provides
            { target ->
              keyboard = target
              Modifier
            },
        ) {
          EditorView(
            EditorFile("/A.java", text, listOf(method), emptyList(), editable = true),
            scheme,
            actions,
            Modifier.size(1000.dp, 200.dp).testTag("editor"),
          )
        }
      },
    ) {
      val bounds = onNodeWithText("2 usages").fetchSemanticsNode().boundsInRoot
      val editor = onNodeWithTag("editor").fetchSemanticsNode().boundsInRoot.topLeft
      assertFalse(keyboard.opensKeyboardAt(bounds.center - editor))
      assertTrue(
        keyboard.opensKeyboardAt(bounds.center - editor - Offset(0f, rowHeight * density.density)),
      )
      // The middle of the line above, and its lower edge.
      for (above in listOf(rowHeight / 2f, 2f)) {
        carets.clear()
        onNodeWithTag("editor").performTouchInput {
          click(Offset(bounds.left + 20 * density, bounds.top - above * density))
        }
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertEquals(0, clicks, "a tap $above above the entry")
        assertTrue(carets.single() in 1..text.indexOf('\n'), "$carets")
      }
      onNodeWithText("2 usages").performTouchInput { click() }
      waitForIdle()
      assertEquals(1, clicks)
    }
  }

  /**
   * Right and Left stop before and behind the hint `e1:`, every caret in its line; Up and Down and
   * a click choose the side that is nearer.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612
   */
  @Test
  fun everyCaretStopsBeforeAndBehindAHint() {
    val text = "of(1)\nof(1)\nlonger line"
    val second = EditorCaret(RdCaretId(true, 7), 8)
    val shown =
      EditorFile(
          "/A.java",
          text,
          listOf(highlight(3, plain("e1:")), highlight(9, plain("e1:")).copy(id = 2)),
          emptyList(),
          editable = true,
        )
        .copy(caret = 2, selectionStart = 2, selectionEnd = 2, otherCarets = listOf(second))
    var file by mutableStateOf(shown)
    val actions =
      EditorActions(
        {},
        {},
        { offset, anchor, _ ->
          file =
            file.copy(
              caret = offset,
              selectionStart = minOf(offset, anchor),
              selectionEnd = maxOf(offset, anchor),
              otherCarets = emptyList(),
            )
        },
        {},
        {},
        moveCarets = { carets, _ ->
          val primary = carets.first { it.id == file.caretId }
          file =
            file.copy(
              caret = primary.offset,
              selectionStart = primary.offset,
              selectionEnd = primary.offset,
              otherCarets = carets - primary,
            )
        },
      )
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(400.dp, 200.dp).testTag("editor"),
          )
        }
      },
    ) {
      val editor = onNodeWithTag("editor")
      /** The left edges of the carets drawn, one per line that has one, in px. */
      fun drawn(): List<Int> {
        val pixels = editor.captureToImage().toPixelMap()
        val height = (rowHeight * density.density).toInt()
        return (0 until 3).mapNotNull { row ->
          (0 until pixels.width).firstOrNull { x ->
            // Near the row's top: the hint's own text, lower down, is red too.
            pixels[x, row * height + 3] == Color.Red
          }
        }
      }
      fun press(key: Key): List<Int> {
        editor.performKeyInput { pressKey(key) }
        waitForIdle()
        return file.carets.map { it.offset }.sorted()
      }
      // For the keyboard focus; it leaves one caret.
      editor.performMouseInput { click(Offset(60f, 5f)) }
      waitForIdle()
      file = shown
      waitForIdle()
      assertEquals(listOf(3, 9), press(Key.DirectionRight))
      val before = drawn()
      assertEquals(2, before.size)
      assertEquals(before[0], before[1])
      assertEquals(listOf(3, 9), press(Key.DirectionRight))
      val behind = drawn()
      assertEquals(behind[0], behind[1])
      assertTrue(
        behind[0] > before[0] + 10,
        "$behind behind the hint, $before before it",
      )
      assertEquals(listOf(4, 10), press(Key.DirectionRight))
      assertEquals(listOf(3, 9), press(Key.DirectionLeft))
      assertEquals(behind, drawn())
      assertEquals(listOf(3, 9), press(Key.DirectionLeft))
      assertEquals(before, drawn())
      // A step over a hint shows the caret at once, whatever half of its blink it was in.
      mainClock.autoAdvance = false
      mainClock.advanceTimeUntil { drawn().isEmpty() }
      editor.performKeyInput { pressKey(Key.DirectionRight) }
      repeat(3) { mainClock.advanceTimeByFrame() }
      assertEquals(behind, drawn())
      mainClock.autoAdvance = true
      press(Key.DirectionLeft)
      // Down keeps the x, so the second line's caret stands on the same side.
      press(Key.DirectionDown)
      assertEquals(before[0], drawn().first())
      for ((x, expected) in listOf(before[0] + 4 to before[0], behind[0] - 4 to behind[0])) {
        editor.performMouseInput { click(Offset(x.toFloat(), 5f)) }
        waitForIdle()
        assertEquals(3, file.caret)
        assertEquals(listOf(expected), drawn())
      }
      // Behind text just typed there is no move: the file says that the caret is before the hint.
      file =
        file.copy(
          text = "of(a1)\nof(1)\nlonger line",
          highlights = listOf(highlight(4, plain("e1:"))),
          caret = 4,
          selectionStart = 4,
          selectionEnd = 4,
          typedAt = setOf(4),
        )
      waitForIdle()
      val typed = drawn().single()
      press(Key.DirectionRight)
      assertTrue(drawn().single() > typed + 10, "$typed is before the hint")
      file = file.copy(text = text)
      // Of two hints at one offset, the one of the text before it is the last.
      file =
        file.copy(
          highlights =
            listOf(
              highlight(3, plain(": a long one", preceding = true)),
              highlight(3, plain("b:")).copy(id = 2),
            ),
        )
      waitForIdle()
      press(Key.MoveHome)
      repeat(3) { press(Key.DirectionRight) }
      val first = drawn().single()
      press(Key.DirectionRight)
      val between = drawn().single()
      press(Key.DirectionRight)
      assertTrue(
        between - first < drawn().single() - between,
        "$first, $between, ${drawn()}: the short hint comes first",
      )
      // End goes behind a hint that belongs to the text before it, too.
      file = file.copy(highlights = listOf(highlight(5, plain(": int", preceding = true))))
      waitForIdle()
      press(Key.MoveEnd)
      val end = drawn().single()
      press(Key.DirectionLeft)
      assertEquals(5, file.caret)
      assertTrue(drawn().single() < end - 10, "${drawn()} before the hint, $end behind it")
    }
  }
}
