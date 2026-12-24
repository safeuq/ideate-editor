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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performMultiModalInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.CodeVisionEntry
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.HintTree
import io.github.safeuq.ideate.client.session.InlineHint
import io.github.safeuq.ideate.client.session.SoftWraps
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorInlineHintsTest {
  private val red = 0xFFFF0000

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
      listOf(emptyMap()),
      emptyMap(),
    )
  private val carets = mutableListOf<Int>()

  @Composable
  private fun Editor(text: String, hints: List<Highlight>, tag: String) {
    CompositionLocalProvider(LocalClientFonts provides testFonts) {
      EditorView(
        EditorFile("/A.java", text, hints, emptyList(), editable = true),
        scheme,
        EditorActions({}, {}, { caret, _ -> carets += caret }, {}, {}),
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
        { _, _ -> },
        {},
        {},
        openMenu = { editorMenus++ },
        runAction = { _, _ -> shortcuts++ },
        hintClicked = { _, id, action, _ ->
          assertEquals(3L, id)
          clicks += action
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
   * By touch: a long press on a hint asks for its own menu, not the editor's, and a tap outside
   * closes the popup at the caret (that menu, Alt+Enter's list).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612
   */
  @Test
  fun aLongPressOpensAHintsMenuAndATapOutsideClosesIt() {
    val hint = InlineHint("Integer", InlineHint.Kind.DECLARATIVE)
    var menu by mutableStateOf(false)
    var editorMenus = 0
    val actions =
      EditorActions(
        {},
        {},
        { _, _ -> },
        {},
        {},
        openMenu = { editorMenus++ },
        hintClicked = { _, _, _, _ -> menu = true },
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
            caretPopup = if (menu) ({ Box(Modifier.size(60.dp, 40.dp).testTag("menu")) }) else null,
            onCaretPopupDismiss = { menu = false },
          )
        }
      },
    ) {
      val onHint = columns("editor", isBox).average().toFloat()
      onNodeWithTag("editor").performTouchInput { longClick(Offset(onHint, 10 * density)) }
      waitForIdle()
      onNodeWithTag("menu").assertExists()
      assertEquals(0, editorMenus)
      onNodeWithTag("editor").performTouchInput { click(Offset(250 * density, 180 * density)) }
      waitForIdle()
      onNodeWithTag("menu").assertDoesNotExist()
    }
  }

  /**
   * "2 usages" stands in a row of its own above the method. A click runs it and moves no caret, a
   * right click opens its menu instead of the editor's, and a click on the method's line still
   * finds that line.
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
    val carets = mutableListOf<Int>()
    var editorMenus = 0
    val actions =
      EditorActions(
        {},
        {},
        { offset, _ -> carets += offset },
        {},
        {},
        openMenu = { editorMenus++ },
        codeVisionClicked = { highlight, _, action -> clicks += highlight.id to action },
      )
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile("/A.java", text, listOf(method), emptyList(), editable = true),
            scheme,
            actions,
            Modifier.size(400.dp, 200.dp).testTag("editor"),
          )
        }
      },
    ) {
      val bounds = onNodeWithText("2 usages").fetchSemanticsNode().boundsInRoot
      onNodeWithText("2 usages").performMouseInput { click() }
      waitForIdle()
      assertEquals(listOf<Pair<Long, String?>>(7L to null), clicks)
      assertEquals(emptyList(), carets)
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
}
