package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.BackendMenu
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.CodeVisionEntry
import io.github.safeuq.ideate.client.session.CodeVisionLayout
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.ExecutionPoint
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.GutterArea
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.InlinePiece
import io.github.safeuq.ideate.client.session.InlineValue
import io.github.safeuq.ideate.client.session.QuickValue
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.ValueStyle
import io.github.safeuq.ideate.client.session.ValueStyle.PLAIN
import io.github.safeuq.ideate.client.session.ValueText
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

@OptIn(ExperimentalTestApi::class)
class InlineValuesTest {
  private fun attributes(color: Long) = TextStyle(foreground = color, fontType = 2)

  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000),
          "DEBUGGER_INLINED_VALUES" to attributes(0xFFFF0000),
          "DEBUGGER_INLINED_VALUES_EXECUTION_LINE" to attributes(0xFF00FF00),
          "DEBUGGER_INLINED_VALUES_MODIFIED" to attributes(0xFF0000FF),
          "CTRL_CLICKABLE" to TextStyle(foreground = 0xFF0000FF),
        ),
      ),
      listOf(emptyMap()),
      emptyMap(),
    )

  /**
   * A paused program's values stood only in the Debug window. They are drawn behind their lines: in
   * grey (here red), on the debugger's line in a lighter colour (green), what changed in yellow
   * (blue).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/534
   */
  @Test
  fun valuesAreDrawnBehindTheirLines() {
    fun value(changed: Boolean) = InlineValue("a", listOf(InlinePiece("MMMM", changed)), row = 0)
    val file = EditorFile("/A.java", "int a;\nb;\nc;\n", emptyList(), emptyList(), editable = true)
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            executionPoint = ExecutionPoint("/A.java", 1, true),
            inlineValues =
              InlineValueLinks(
                mapOf(0 to listOf(value(false), value(true)), 1 to listOf(value(false))),
              ),
          )
        }
      },
    ) {
      val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
      fun columns(isShown: (Color) -> Boolean, rows: IntRange) =
        (0 until pixels.width).filter { x -> rows.any { isShown(pixels[x, it]) } }
      val line = EditorLineMetrics.of(EditorFont().size, EditorFont().lineSpacing).lineHeight
      val lineHeight = (line * density.density).toInt()
      val first = 0 until lineHeight
      val second = lineHeight until 2 * lineHeight
      val third = 2 * lineHeight until 3 * lineHeight
      val red = { color: Color -> color.red > 0.6f && color.green < 0.3f && color.blue < 0.3f }
      val green = { color: Color -> color.green > 0.6f && color.red < 0.3f && color.blue < 0.3f }
      val blue = { color: Color -> color.blue > 0.6f && color.red < 0.3f && color.green < 0.3f }
      val normal = columns(red, first)
      val changed = columns(blue, first)
      assertEquals(true, normal.isNotEmpty() && changed.isNotEmpty(), "$normal $changed")
      assertEquals(true, normal.first() < changed.first(), "the values are not side by side")
      assertEquals(true, columns(green, second).isNotEmpty(), "no value on the debugger's line")
      assertEquals(emptyList(), columns(red, second), "the wrong colour on the debugger's line")
      assertEquals(emptyList(), columns({ red(it) || green(it) || blue(it) }, third))
    }
  }

  /**
   * A value that could not be read shows only its name, as in JetBrains Client.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/534
   */
  @Test
  fun aValueWithAnErrorShowsItsName() {
    assertEquals("a: 1", inlineText(InlineValue("a", listOf(InlinePiece("1", false)), 0)))
    assertEquals("a", inlineText(InlineValue("a", emptyList(), 0)))
  }

  /**
   * A click on a value did nothing. The value under the pointer gets a link's colour, and a click
   * asks for its popup; one beside it doesn't.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/584
   */
  @Test
  fun aValueIsALink() {
    val opened = mutableListOf<Int>()
    val file = EditorFile("/A.java", "int a;\nb;\n", emptyList(), emptyList(), editable = true)
    val values = listOf(7, 8).map { InlineValue("a", listOf(InlinePiece("MMMM", false)), it) }
    val links =
      InlineValueLinks(mapOf(0 to values)) { value, _, _, close ->
        LaunchedEffect(value) {
          opened += value
          close()
        }
      }
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            inlineValues = links,
          )
        }
      },
    ) {
      val editor = onNodeWithTag("editor")
      fun columns(isShown: (Color) -> Boolean): List<Int> {
        val pixels = editor.captureToImage().toPixelMap()
        return (0 until pixels.width).filter { x -> (0 until 20).any { isShown(pixels[x, it]) } }
      }
      val red = { color: Color -> color.red > 0.6f && color.green < 0.3f && color.blue < 0.3f }
      val blue = { color: Color -> color.blue > 0.6f && color.red < 0.3f && color.green < 0.3f }
      val shown = columns(red)
      val second = Offset(shown.last() - 4f, 10f)
      editor.performMouseInput { moveTo(second) }
      waitForIdle()
      val hovered = columns(blue)
      assertEquals(true, hovered.isNotEmpty() && hovered.first() > shown.first(), "$hovered")
      assertEquals(true, columns(red).isNotEmpty(), "the other value changed too")
      editor.performMouseInput { click(second) }
      waitForIdle()
      assertEquals(listOf(8), opened)
      editor.performMouseInput { click(Offset(shown.first() - 6f, 10f)) }
      waitForIdle()
      assertEquals(listOf(8), opened, "a click before the text opened a popup")
    }
  }

  /**
   * An inline watch's value has the watch icon before it, which is no link, and behind it a cross
   * that removes it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun anInlineWatchHasACross() {
    val opened = mutableListOf<Int>()
    val removed = mutableListOf<Int>()
    val file = EditorFile("/A.java", "int a;\nb;\n", emptyList(), emptyList(), editable = true)
    val value = InlineValue("a", listOf(InlinePiece("MMMM", false)), 7, isWatch = true)
    val links =
      InlineValueLinks(mapOf(0 to listOf(value)), remove = { removed += it }) { row, _, _, close ->
        LaunchedEffect(row) {
          opened += row
          close()
        }
      }
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            inlineValues = links,
          )
        }
      },
    ) {
      val editor = onNodeWithTag("editor")
      waitForIdle()
      val placed = links.placed.getValue(0).single()
      assertEquals(true, placed.left - placed.start > 16f, "no room for the icon")
      fun click(x: Float) {
        editor.performMouseInput { click(Offset(x, 10f)) }
        waitForIdle()
      }
      click(placed.start + 4f)
      assertEquals(emptyList<Int>() to emptyList<Int>(), opened to removed)
      click(placed.left + 4f)
      assertEquals(listOf(7) to emptyList<Int>(), opened to removed)
      click(placed.textEnd + 4f)
      assertEquals(listOf(7) to listOf(7), opened to removed)
    }
  }

  /**
   * A value was drawn over "1 usage" behind the same line. It comes after the entries, as in
   * JetBrains Client, and is clicked there.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/703
   */
  @Test
  fun aValueComesAfterTheUsages() {
    val usages =
      Highlight(1, 0, 6, 0, TextStyle(), codeVision = CodeVisionEntry("usages", "1 usage"))
    val file = EditorFile("/A.java", "int a;\nb;\n", listOf(usages), emptyList(), editable = true)
    val links =
      InlineValueLinks(mapOf(0 to listOf(InlineValue("a", listOf(InlinePiece("MMMM", false)), 7))))
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            inlineValues = links,
            codeVision = CodeVisionLayout(afterLineByDefault = true),
          )
        }
      },
    ) {
      val entry = onNodeWithText("1 usage").fetchSemanticsNode().boundsInRoot
      val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
      val value =
        (0 until pixels.width).filter { x ->
          (0 until 20).any { y ->
            pixels[x, y].let { it.red > 0.6f && it.green < 0.3f && it.blue < 0.3f }
          }
        }
      assertTrue(value.isNotEmpty(), "no value")
      assertTrue(value.first() > entry.right, "${value.first()} is over the entry, $entry")
    }
  }

  /**
   * The click that opens a value's popup also moves the caret, so the popup's content is made anew;
   * the popup stays.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/584
   */
  @Test
  fun aPopupStaysWhenTheCaretMoves() {
    var caret by mutableStateOf(0)
    val values = mapOf(0 to listOf(InlineValue("a", listOf(InlinePiece("MMMM", false)), 7)))
    val file = EditorFile("/A.java", "int a;\nb;\n", emptyList(), emptyList(), editable = true)
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val caretNow = caret
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _, _ -> caret++ }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            inlineValues =
              rememberInlineValueLinks(file.path, values) { value, _, _, _ ->
                BasicText("popup $value at $caretNow")
              },
          )
        }
      },
    ) {
      val editor = onNodeWithTag("editor")
      val pixels = editor.captureToImage().toPixelMap()
      val red = { color: Color -> color.red > 0.6f && color.green < 0.3f && color.blue < 0.3f }
      val x = (0 until pixels.width).last { x -> (0 until 20).any { red(pixels[x, it]) } }
      editor.performMouseInput { click(Offset(x - 4f, 10f)) }
      waitForIdle()
      assertEquals(true, caret > 0, "the click didn't move the caret")
      onNodeWithText("popup 7 at $caret").assertExists()
    }
  }

  /**
   * The mouse over an expression, or Quick Evaluate Expression at the caret, didn't show its value.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/743
   */
  @Test
  fun theValueUnderTheMouseShows() {
    val asked = mutableListOf<Pair<Int, Boolean>>()
    val file = EditorFile("/A.java", "total;\nb;\n", emptyList(), emptyList(), editable = true)
    lateinit var links: InlineValueLinks
    fun value(hasChildren: Boolean): QuickValue {
      val row =
        DebugValue(
          0,
          null,
          DebugValue.Place.VALUE,
          "total",
          listOf(ValueText("total", ValueStyle.NAME), ValueText(" = ", ValueStyle.PLAIN)) +
            ValueText("42", ValueStyle.NUMBER),
          container = JsonPrimitive("value"),
          hasChildren = hasChildren,
        )
      val tree = ValueTree(DebugVariables.ofValue(JsonNull, row)) { _, _ -> }
      return QuickValue(0..4, tree, flowOf(row))
    }
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          links =
            rememberInlineValueLinks(
              file.path,
              emptyMap(),
              askQuick = { offset, sideEffects, onAnswer ->
                asked += offset to sideEffects
                onAnswer(if (offset < 6) value(hasChildren = asked.size > 1) else null)
              },
              quickPopup = { value, _, close ->
                BasicText("popup ${value.range}", Modifier.clickable { close() })
              },
            ) { _, _, _, _ ->
            }
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            inlineValues = links,
          )
        }
      },
    ) {
      val editor = onNodeWithTag("editor")
      val left =
        (0 until 400).first { x ->
          editor.performMouseInput { moveTo(Offset(x.toFloat(), 10f)) }
          mainClock.advanceTimeBy(VALUE_TIP_DELAY_MS + 100)
          waitForIdle()
          asked.isNotEmpty()
        }
      assertEquals(listOf(0 to false), asked)
      onNodeWithText("42").assertExists()
      // Away from the expression it goes.
      editor.performMouseInput { moveTo(Offset(left + 1f, 100f)) }
      mainClock.advanceTimeBy(HOVER_HIDE_DELAY_MS + 100)
      waitForIdle()
      onNodeWithText("42").assertDoesNotExist()

      // A value with children: a click on the tip opens them.
      editor.performMouseInput { moveTo(Offset(left + 1f, 10f)) }
      mainClock.advanceTimeBy(VALUE_TIP_DELAY_MS + 100)
      waitForIdle()
      onNodeWithText("popup 0..4").assertDoesNotExist()
      onNodeWithTag("quickValue").performClick()
      waitForIdle()
      onNodeWithText("popup 0..4").performClick()
      waitForIdle()
      onNodeWithText("popup 0..4").assertDoesNotExist()

      // At the caret they are open at once.
      runOnIdle { links.quick.showAtCaret(3) }
      waitForIdle()
      assertEquals(3 to true, asked.last())
      onNodeWithText("popup 0..4").assertExists()
    }
  }

  /**
   * Over a variable without a value here, e.g. of a method that isn't running, the backend was
   * asked again every 0.7 s while the mouse rested, and the documentation never came. Only a real
   * move asks, or other text under the mouse.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1021
   */
  @Test
  fun anErrorUnderARestingMouseIsAskedOnce() {
    val asked = mutableListOf<Int>()
    val documented = mutableListOf<Int?>()
    var page by mutableStateOf<Int?>(null)
    var frame by mutableStateOf(1)
    var answers = true
    val file =
      EditorFile("/A.java", "total;\n".repeat(60), emptyList(), emptyList(), editable = true)
    lateinit var tree: ValueTree
    fun failed(offset: Int): QuickValue {
      val row =
        DebugValue(
          0,
          null,
          DebugValue.Place.RESULT,
          "total",
          listOf(ValueText("not here", ValueStyle.ERROR)),
          waiting = !answers,
        )
      tree = ValueTree(DebugVariables.ofValue(JsonNull, row)) { _, _ -> }
      val start = offset - offset % 7
      return QuickValue(start..start + 4, tree, flowOf(row))
    }
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions(
              {},
              {},
              { _, _, _ -> },
              {},
              {},
              hoverDocumentation = {
                documented += it
                page = it
              },
            ),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            hoverDocumentation = page?.let { offset -> { BasicText("page at $offset") } },
            inlineValues =
              rememberInlineValueLinks(
                file.path,
                emptyMap(),
                askQuick = { offset, _, onAnswer ->
                  asked += offset
                  onAnswer(failed(offset))
                },
                frame = frame,
              ) { _, _, _, _ ->
              },
          )
        }
      },
    ) {
      mainClock.autoAdvance = false
      val editor = onNodeWithTag("editor")
      fun moveTo(x: Float, y: Float) {
        editor.performMouseInput { moveTo(Offset(x, y)) }
        mainClock.advanceTimeBy(VALUE_TIP_DELAY_MS + 300)
      }
      // The gutter's width is the font's: the first place over the text.
      val left =
        (0 until 400).first { x ->
          moveTo(x.toFloat(), 10f)
          asked.isNotEmpty()
        }
      moveTo(left + 3f, 10f)
      asked.clear()
      documented.clear()

      moveTo(left + 3f, 50f)
      // Compose sends moves for a resting mouse when what is under it changes.
      repeat(4) { moveTo(left + 3f, 50f) }
      assertEquals(1, asked.size, "$asked")
      assertEquals(1, documented.filterNotNull().size, "$documented")
      onNodeWithText("page at ${documented.last()}").assertExists()

      // The next pause: a real move over the same variable gets the new value.
      frame = 2
      mainClock.advanceTimeBy(100)
      moveTo(left + 4f, 50f)
      assertEquals(2, asked.size, "$asked")

      // Other text under the resting mouse is another place.
      editor.performMouseInput { scroll(3f) }
      mainClock.advanceTimeBy(1000)
      moveTo(left + 4f, 50f)
      assertEquals(3, asked.size, "$asked")
      assertTrue(asked[2] > asked[1], "$asked")

      // "Evaluating…" of a slow answer covers the page, which comes back after the error.
      answers = false
      moveTo(left + 5f, 50f)
      mainClock.advanceTimeBy(500)
      onNodeWithTag("quickValue").assertExists()
      onNodeWithText("page at ${documented.last()}").assertDoesNotExist()
      tree.change { it.evaluationFailed(null, "not here") }
      mainClock.advanceTimeBy(500)
      onNodeWithTag("quickValue").assertDoesNotExist()
      onNodeWithText("page at ${documented.last()}").assertExists()
    }
  }

  /**
   * Over a variable with a value the documentation showed for 0.2 s before the value. While a
   * program is paused it comes only where there is no value, and not after the tip or the pause.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1032
   */
  @Test
  fun documentationWaitsForTheValue() {
    val documented = mutableListOf<Int>()
    val answers = mutableListOf<(QuickValue?) -> Unit>()
    var paused by mutableStateOf(true)
    val file =
      EditorFile("/A.java", "total;\n".repeat(20), emptyList(), emptyList(), editable = true)
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions(
              {},
              {},
              { _, _, _ -> },
              {},
              {},
              hoverDocumentation = { offset -> offset?.let(documented::add) },
            ),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            inlineValues =
              rememberInlineValueLinks(
                file.path,
                emptyMap(),
                askQuick = if (paused) ({ _, _, onAnswer -> answers += onAnswer }) else null,
                frame = 1.takeIf { paused },
              ) { _, _, _, _ ->
              },
          )
        }
      },
    ) {
      mainClock.autoAdvance = false
      val editor = onNodeWithTag("editor")
      fun moveTo(x: Float, y: Float) {
        editor.performMouseInput { moveTo(Offset(x, y)) }
        mainClock.advanceTimeBy(VALUE_TIP_DELAY_MS + 300)
      }
      // The gutter's width is the font's: the first place over the text.
      val left =
        (0 until 400).first { x ->
          moveTo(x.toFloat(), 10f)
          answers.isNotEmpty()
        }
      moveTo(left + 3f, 50f)
      assertEquals(emptyList(), documented, "before the answer")

      val row =
        DebugValue(
          0,
          null,
          DebugValue.Place.RESULT,
          "total",
          listOf(ValueText("7", ValueStyle.PLAIN)),
          container = JsonNull,
        )
      val tree = ValueTree(DebugVariables.ofValue(JsonNull, row)) { _, _ -> }
      answers.last()(QuickValue(14..18, tree, flowOf(row)))
      mainClock.advanceTimeBy(1000)
      onNodeWithTag("quickValue").assertExists()
      moveTo(300f, 10f)
      mainClock.advanceTimeBy(1000)
      onNodeWithTag("quickValue").assertDoesNotExist()
      assertEquals(emptyList(), documented, "with a value")

      moveTo(left + 3f, 90f)
      assertEquals(emptyList(), documented, "before the next answer")
      runOnUiThread { answers.last()(null) }
      mainClock.advanceTimeBy(100)
      assertEquals(1, documented.size, "no value there")

      // The program runs on before the answer: nothing opens under the resting mouse.
      moveTo(left + 3f, 130f)
      paused = false
      mainClock.advanceTimeBy(2000)
      assertEquals(1, documented.size, "after the pause")

      // Without a paused program it doesn't wait.
      moveTo(left + 4f, 50f)
      assertEquals(2, documented.size, "not paused")
    }
  }

  /**
   * A text opens as text, and "Show as object" leads to its tree.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/584
   */
  @Test
  fun aTextOpensAsText() {
    val value =
      DebugValue(0, null, DebugValue.Place.VALUE, "name", listOf(ValueText("name = a", PLAIN)))
    val tree = ValueTree(DebugVariables.ofValue(JsonNull, value)) { _, _ -> }
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          InlineValuePopup(
            tree,
            flowOf(FullText("first\nsecond")),
            scheme,
            { emptyFlow() },
            PopupPlacement(IntOffset.Zero, 0),
            {},
          )
        }
      },
    ) {
      onNodeWithText("second").assertExists()
      onNodeWithText("name = a").assertDoesNotExist()
      onNodeWithText("Show as object").performClick()
      waitForIdle()
      onNodeWithText("name = a").assertExists()
      onNodeWithText("second").assertDoesNotExist()
    }
  }

  /**
   * The popups had no Set Value. A text is changed in the popup itself: Set sends it, Cancel leaves
   * it; a tree says which row is to be changed.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/532
   *
   * Its tree had no Create Renderer either: https://github.com/safeuq/ideate-editor/issues/701
   */
  @Test
  fun aPopupSetsItsValue() {
    val value =
      DebugValue(
        0,
        null,
        DebugValue.Place.VALUE,
        "name",
        listOf(ValueText("name = a", PLAIN)),
        plainText = "a",
        canBeModified = true,
        kind = "JavaValue",
      )
    val tree = ValueTree(DebugVariables.ofValue(JsonNull, value)) { _, _ -> }
    val asked = mutableListOf<String>()
    val changes =
      ValueChanges(
        edit = { asked += "row $it" },
        setText = { asked += it },
        createRenderer = { asked += "renderer $it" },
      )
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          InlineValuePopup(
            tree,
            flowOf(FullText("a")),
            scheme,
            { emptyFlow() },
            PopupPlacement(IntOffset.Zero, 0),
            {},
            changes,
          )
        }
      },
    ) {
      onNodeWithText("Set value").performClick()
      waitForIdle()
      onNodeWithTag("valueText").performTextInput("b")
      onNodeWithText("Show as object").assertDoesNotExist()
      onNodeWithText("Cancel").performClick()
      waitForIdle()
      onNodeWithText("a").assertExists()
      assertEquals(emptyList(), asked)

      onNodeWithText("Set value").performClick()
      waitForIdle()
      onNodeWithTag("valueText").performTextInput("c")
      onNodeWithText("Set").performClick()
      waitForIdle()
      onNodeWithText("ac").assertExists()
      onNodeWithText("Create renderer").assertDoesNotExist()
      onNodeWithText("Show as object").performClick()
      waitForIdle()
      onNodeWithText("Set value").performClick()
      onNodeWithText("Create renderer").performClick()
      assertEquals(listOf("ac", "row 0", "renderer 0"), asked)
    }
  }

  /**
   * A value's popup had no link for an inline watch: it gives the selected row, an inline watch's
   * own popup edits it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun aPopupAddsAnInlineWatch() {
    val value = DebugValue(0, null, DebugValue.Place.VALUE, "a", listOf(ValueText("a = 1", PLAIN)))
    val tree = ValueTree(DebugVariables.ofValue(JsonNull, value)) { _, _ -> }
    val asked = mutableListOf<String?>()
    var text by mutableStateOf<FullText?>(null)
    var isInlineWatch by mutableStateOf(false)
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val changes =
            ValueChanges(isInlineWatch = isInlineWatch, inlineWatch = { asked += it?.name })
          // Another popup: one keeps the form it opened with.
          key(text) {
            InlineValuePopup(
              tree,
              text?.let { flowOf(it) },
              scheme,
              { emptyFlow() },
              PopupPlacement(IntOffset.Zero, 0),
              {},
              changes,
            )
          }
        }
      },
    ) {
      onNodeWithText("Add as Inline Watch").performClick()
      assertEquals(listOf<String?>("a"), asked)
      isInlineWatch = true
      waitForIdle()
      onNodeWithText("Add as Inline Watch").assertDoesNotExist()
      onNodeWithText("Edit Watch Expression").performClick()
      text = FullText("one")
      waitForIdle()
      onNodeWithText("Edit Watch Expression").performClick()
      assertEquals(listOf("a", "a", null), asked)
    }
  }

  /**
   * An inline watch's field is centred on its line: from the caret, else from the text's end, to
   * the right edge.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun anInlineWatchsFieldIsInItsLine() {
    val file = EditorFile("/A.java", "int a;\nbb;\n", emptyList(), emptyList(), editable = true)
    var line by mutableStateOf<Int?>(null)
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file.copy(caret = 4),
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp),
            inlineValues =
              rememberInlineValueLinks(
                file.path,
                emptyMap(),
                fieldLine = line,
                field = { width -> Box(Modifier.size(width, 40.dp).testTag("field")) },
              ) { _, _, _, _ ->
              },
          )
        }
      },
    ) {
      fun field() = onNodeWithTag("field").fetchSemanticsNode().boundsInRoot
      onNodeWithTag("field").assertDoesNotExist()
      line = 0
      waitForIdle()
      val first = field()
      line = 1
      waitForIdle()
      val second = field()
      assertEquals(400f, first.right, 1f)
      assertEquals(40f, first.height, 1f)
      assertTrue(second.center.y - first.center.y in 10f..30f, "one line further down")
      assertTrue(second.left < first.left, "at column 3, not at the caret's 4")
      assertTrue(second.left > 0)
    }
  }

  /**
   * An inline watch's field opens in its line also when that is out of view or folded away.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun aHiddenLineIsShownForItsField() {
    val text = (0..99).joinToString("\n") { "line $it" }
    var folds by
      mutableStateOf(
        listOf(FoldRegion(1, text.indexOf("line 60"), text.indexOf("line 90"), "...", false)),
      )
    var line by mutableStateOf<Int?>(null)
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile("/A.java", text, emptyList(), emptyList(), foldRegions = folds),
            scheme,
            EditorActions(
              {},
              {},
              { _, _, _ -> },
              {},
              {},
              setFoldsExpanded = { changes ->
                folds = folds.map { it.copy(expanded = changes[it.id] ?: it.expanded) }
              },
            ),
            Modifier.size(400.dp, 200.dp),
            inlineValues =
              rememberInlineValueLinks(
                "/A.java",
                emptyMap(),
                fieldLine = line,
                field = { width -> Box(Modifier.size(width, 9.dp).testTag("field")) },
              ) { _, _, _, _ ->
              },
          )
        }
      },
    ) {
      line = 40
      waitForIdle()
      onNodeWithTag("field").assertIsDisplayed()
      assertEquals(false, folds.single().expanded)
      line = 70
      waitForIdle()
      onNodeWithTag("field").assertIsDisplayed()
      assertEquals(true, folds.single().expanded)
      line = 0
      waitForIdle()
      onNodeWithTag("field").assertIsDisplayed()
    }
  }

  /**
   * The editor's menu had none of the debugger's items while a program is paused; they stand above
   * the run items. Run to Cursor is left out where it can't run.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582 Bug:
   * https://github.com/safeuq/ideate-editor/issues/747
   */
  @Test
  fun theEditorsMenuAddsWatches() {
    val asked = mutableListOf<Boolean>()
    val run = mutableListOf<String>()
    fun labels(vararg ids: String, canRunToCursor: Boolean = true) =
      BackendMenu(1, ids.map { MenuItem(it, id = it) }, isEditorPopup = true)
        .withDebugItems(canRunToCursor, { run += it }) { asked += it }
        .orEmpty()
        .onEach { if (it is MenuItem && it.id == null) it.onClick() }
        .filterIsInstance<MenuItem>()
        .map { it.label }
    val cursor = listOf("Run to Cursor", "Force Run to Cursor")
    val watches = listOf("Add to Watches", "Add Inline Watch")
    val added = listOf("Evaluate Expression…") + cursor + watches
    assertEquals(listOf("Generate") + added + "RunClass", labels("Generate", "RunClass"))
    assertEquals(listOf(false, true), asked)
    assertEquals(listOf("EvaluateExpression", "RunToCursor", "ForceRunToCursor"), run)
    assertEquals(listOf("Find") + added, labels("Find"))
    assertEquals(listOf("Find") + (added - cursor), labels("Find", canRunToCursor = false))
  }

  /**
   * While a program is paused, only the editor's own menu gets the debugger's rows: not the menu of
   * a gutter icon (Run, Debug) nor the gutter's.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/771
   */
  @Test
  fun onlyTheEditorsMenuGetsTheDebuggersRows() {
    val link = JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1")
    val session = ClientSession(link, initialFile = null)
    fun rows(open: ClientSession.() -> Unit): Int {
      session.open()
      val menu = checkNotNull(session.state.value.contextMenu)
      val answered = menu.copy(entries = listOf(MenuItem("Debug", id = "RunClass")))
      return checkNotNull(answered.withDebugItems(true, {}, {})).size
    }
    try {
      assertEquals(1, rows { gutterMenu("group") }, "a gutter icon's")
      assertEquals(1, rows { gutterAreaMenu(GutterArea.LINE_NUMBERS, 3) }, "the gutter's")
      assertTrue(rows { editorMenu() } > 1, "the editor's")
    } finally {
      session.stop()
    }
  }

  /**
   * In a window narrower than 600 a long value's popup takes the whole width, from 600 on half of
   * it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/584
   */
  @Test
  fun aNarrowWindowGivesThePopupItsWholeWidth() {
    assertEquals(360f, treeWidthIn(360), 1f)
    assertEquals(599f, treeWidthIn(599), 1f)
    assertEquals(300f, treeWidthIn(600), 1f)
  }

  /** In a window that is wider than tall: in a tall one it docks. */
  private fun treeWidthIn(window: Int): Float {
    val text = "name = " + "long ".repeat(60)
    val value = DebugValue(0, null, DebugValue.Place.VALUE, "name", listOf(ValueText(text, PLAIN)))
    val tree = ValueTree(DebugVariables.ofValue(JsonNull, value)) { _, _ -> }
    var width = 0f
    showUi(
      window,
      300,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val placement = PopupPlacement(IntOffset.Zero, 0)
          val measured =
            object : PopupPositionProvider {
              override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
              ): IntOffset {
                width = popupContentSize.width.toFloat()
                return placement.calculatePosition(
                  anchorBounds,
                  windowSize,
                  layoutDirection,
                  popupContentSize,
                )
              }
            }
          InlineValuePopup(tree, null, scheme, { emptyFlow() }, measured, {})
        }
      },
    ) {}
    return width
  }
}
