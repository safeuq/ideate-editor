package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.intellij.diff.util.Side
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.DARK
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARK
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_LIGHT
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LIGHT
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The merge window of docs/plans/merge-window.md: base `f`, `left f` in the file, `right f` typed.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/690
 */
@OptIn(ExperimentalTestApi::class)
class MergeWindowTest {
  private var work = MergeWork("/work/demo/Main.java", "left f\nz", "f\nz", "right f\nz")
  private val applied = mutableListOf<String>()
  private var closed = 0
  private var keptDeleted = 0
  private var colours = emptyMap<String, TextStyle>()
  private val scheme by lazy {
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFF000000, background = 0xFFFFFFFF),
          "DIFF_CONFLICT" to TextStyle(background = 0xFFFFD5CC),
        ) + colours,
      ),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFFFFFFFF, "TEARLINE_COLOR" to TEARLINE)),
      emptyMap(),
    )
  }

  @AfterTest fun backToDark() = LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)

  private fun showWindow(
    width: Int = 1000,
    keyboardOpen: () -> Boolean = { false },
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      width,
      760,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides { Modifier.testTag("soft keyboard") },
        ) {
          MergeWindow(
            work,
            scheme,
            apply = { applied += it },
            close = { closed++ },
            keepDeleted = { keptDeleted++ },
            keyboardOpen(),
          )
        }
      },
    ) {
      waitUntil(timeoutMillis = 10_000) { work.round != null }
      waitForIdle()
      check()
    }

  private val result
    get() = work.round!!.editor.session.text

  @Test
  fun anArrowTakesItsSideAndApplyAsksWhatIsLeft() = showWindow {
    // The left text's icons are between it and the divider; from there the arrow comes first.
    val line = boundsOfText("Local version").bottom + 20.dp
    for (x in 316 downTo 240 step 4) {
      if (work.round!!.isModified) break
      onNode(isDialog()).performMouseInput { click(Offset(x.dp.toPx(), line.toPx())) }
      waitForIdle()
    }
    assertEquals("left f\nz", result)
    onNodeWithText("Apply Changes").performClick()
    waitForIdle()
    assertEquals(emptyList(), applied)
    onNodeWithText("Apply Changes and Mark Resolved").performClick()
    assertEquals(listOf("left f\nz"), applied)
  }

  /**
   * On a Mac that click is a right click for Compose; IntelliJ's gutter runs the icon all the same.
   */
  @Test
  fun ctrlClickOnAnArrowSettlesTheConflict() = showWindow {
    val line = boundsOfText("Local version").bottom + 20.dp
    onNode(isDialog()).performKeyInput { keyDown(Key.CtrlLeft) }
    for (x in 316 downTo 240 step 4) {
      if (work.round!!.isModified) break
      onNode(isDialog()).performMouseInput {
        val arrow = Offset(x.dp.toPx(), line.toPx())
        if (IS_MAC) rightClick(arrow) else click(arrow)
      }
      waitForIdle()
    }
    onNode(isDialog()).performKeyInput { keyUp(Key.CtrlLeft) }
    assertEquals("left f\nz", result)
    onNodeWithText("Apply Changes").performClick()
    assertEquals(listOf("left f\nz"), applied)
  }

  @Test
  fun closingAsksOnlyWhenSomethingWasChosen() = showWindow {
    onNodeWithText("Cancel").performClick()
    assertEquals(1, closed)
    runOnIdle { work.round!!.act { ignore(0, Side.LEFT) } }
    onNodeWithText("Cancel").performClick()
    waitForIdle()
    assertEquals(1, closed)
    onNodeWithText("Continue Merge").performClick()
    waitForIdle()
    assertEquals(1, closed)
    onNodeWithText("Cancel").performClick()
    waitForIdle()
    onNodeWithText("Discard Changes and Cancel Merge").performClick()
    assertEquals(2, closed)
  }

  @Test
  fun acceptRightAppliesThatTextAtOnce() = showWindow {
    onNodeWithText("Accept Right").performClick()
    waitForIdle()
    assertEquals(listOf("right f\nz"), applied)
  }

  /** The file's text again: what the user takes to drop the kept text for good. */
  @Test
  fun acceptLeftAppliesTheFilesOwnText() = showWindow {
    onNodeWithText("Accept Left").performClick()
    waitForIdle()
    assertEquals(listOf("left f\nz"), applied)
  }

  /**
   * IntelliJ's icon column gets no narrower when the last arrow goes
   * (`EditorGutterComponentImpl.calcLineMarkerAreaWidth`), so the right text stays in its place.
   */
  @Test
  fun theTextsStayWhereTheyAreWhenTheLastArrowGoes() = showWindow {
    // The second line has the same text on every side and no arrow.
    val line = (boundsOfText("Patched version").bottom + 32.dp).value.toInt()
    fun inkOfTheRightSide(): List<Int> {
      waitForIdle()
      val pixels = onNode(isDialog()).captureToImage().toPixelMap()
      val background = pixels[pixels.width - 40, line]
      return (pixels.width * 2 / 3 until pixels.width - 40).filter { x ->
        (line..line + 16).any { y -> pixels[x, y] != background }
      }
    }
    val before = inkOfTheRightSide()
    runOnIdle {
      work.round!!.act {
        ignore(0, Side.LEFT)
        ignore(0, Side.RIGHT)
      }
    }
    check(before.isNotEmpty()) { "The right side has no text" }
    assertEquals(before, inkOfTheRightSide())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/720
   *
   * The change is one line, in each text and in the dividers between them: dots of 2 with 2 free,
   * in the line's first row and its last two. The row above it is outside the texts here.
   */
  @Test
  fun aChangeThatIsDoneHasADottedBorderInTheTexts() = showWindow {
    fun border(): Map<Int, List<Int>> {
      waitForIdle()
      val pixels = onNode(isDialog()).captureToImage().toPixelMap()
      val top = boundsOfText("Patched version").bottom.value.toInt()
      return (top..top + 40)
        .associateWith { y ->
          (0 until pixels.width).filter { pixels[it, y] == Color(0xFFFFD5CC) }
        }
        .filterValues { it.isNotEmpty() }
    }
    fun ignoreIt(side: Side) = runOnIdle { work.round!!.act { ignore(0, side) } }
    ignoreIt(Side.LEFT)
    ignoreIt(Side.RIGHT)
    val rows = border()
    val (first, last) = rows.keys.min() to rows.keys.max()
    assertEquals(setOf(first, last - 1, last), rows.keys)
    for ((row, dots) in rows) {
      val inRightText = dots.filter { it in 800 until 900 }
      assertEquals(50, inRightText.size, "row $row")
      assertEquals(2, inRightText.map { it % 4 }.toSet().size, "row $row")
      check(dots.any { it in 450 until 550 }) { "Nothing in the result, row $row" }
      check(dots.any { it in 100 until 200 }) { "Nothing in the left text, row $row" }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/721
   *
   * Only the keyword `int` has a colour here; the result's is there for what is typed too.
   */
  @Test
  fun theTextsHaveSyntaxColours() {
    val keyword = 0xFF0033B3
    work = MergeWork("/work/demo/Main.java", "int a;\nz", "a;\nz", "int b;\nz")
    colours = mapOf("JAVA_KEYWORD" to TextStyle(foreground = keyword))
    showWindow {
      fun thirdsWithKeyword(): List<Int> {
        waitForIdle()
        val pixels = onNode(isDialog()).captureToImage().toPixelMap()
        return (0..2).filter { third ->
          (pixels.width * third / 3 until pixels.width * (third + 1) / 3).any { x ->
            (0 until pixels.height).any { y -> pixels[x, y] == Color(keyword) }
          }
        }
      }
      assertEquals(listOf(0, 2), thirdsWithKeyword())
      runOnIdle { work.round!!.editor.act { "int ".forEach { type(it) } } }
      assertEquals(listOf(0, 1, 2), thirdsWithKeyword())
    }
  }

  /** While Apply is on its way nothing else can be pressed. */
  @Test
  fun nothingWorksWhileItIsApplied() = showWindow {
    runOnIdle { work.isApplying = true }
    onNodeWithText("Cancel").performClick()
    onNodeWithText("Accept Left").performClick()
    onNodeWithText("Apply Changes").performClick()
    waitForIdle()
    assertEquals(0 to emptyList(), closed to applied.toList())
  }

  /** Two changes and a conflict: the toolbar takes the changes, goes to what is left, and back. */
  @Test
  fun theToolbarTakesChangesAndGoesBack() {
    work =
      MergeWork(
        "/work/demo/Main.java",
        "left a\nb\nc\nd\nleft e",
        "a\nb\nc\nd\ne",
        "a\nb\nright c\nd\nright e",
      )
    showWindow {
      fun caretLine() = result.take(work.round!!.editor.session.caret).count { it == '\n' }
      onNodeWithText("2 changes, 1 conflict").assertExists()
      assertEquals(0, caretLine())
      onNodeWithContentDescription("Next Difference").performClick()
      waitForIdle()
      assertEquals(2, caretLine())
      onNodeWithContentDescription("Previous Difference").performClick()
      waitForIdle()
      assertEquals(0, caretLine())
      onNodeWithContentDescription("Previous Difference").assertIsNotEnabled()
      onNodeWithContentDescription("Revert Conflict Resolution").assertIsNotEnabled()

      onNodeWithText("Left").performClick()
      waitForIdle()
      assertEquals("left a\nb\nc\nd\ne", result)
      onNodeWithText("Left").assertIsNotEnabled()
      onNodeWithText("All").performClick()
      waitForIdle()
      assertEquals("left a\nb\nright c\nd\ne", result)
      assertEquals(4, caretLine())
      onNodeWithText("No changes, 1 conflict").assertExists()
      // Both sides changed the same word: nothing the magic wand can settle.
      onNodeWithContentDescription("Resolve Simple Conflicts").assertIsNotEnabled()

      onNodeWithContentDescription("Revert Conflict Resolution").performClick()
      waitForIdle()
      assertEquals("left a\nb\nright c\nd\ne", result)
      onNodeWithText("Revert").performClick()
      waitForIdle()
      assertEquals("a\nb\nc\nd\ne", result)
      onNodeWithText("2 changes, 1 conflict").assertExists()
    }
  }

  /** Deviation D72: stacked below 900, and only the result while the keyboard is open. */
  @Test
  fun aNarrowWindowStacksTheTexts() {
    var keyboardOpen by mutableStateOf(false)
    showWindow(390, { keyboardOpen }) {
      val titles = listOf("Local version", "Result  Main.java", "Patched version")
      val (left, middle, right) = titles.map { boundsOfText(it) }
      assertTrue(left.bottom < middle.top && middle.bottom < right.top)
      assertEquals(middle.top - left.top, right.top - middle.top)
      val next = onNodeWithContentDescription("Previous Difference").getBoundsInRoot()
      assertTrue(next.top > right.bottom)
      for (button in listOf("Accept Left", "Accept Right", "Cancel", "Apply Changes")) {
        val bounds = boundsOfText(button)
        assertTrue(bounds.left >= 0.dp && bounds.right <= 390.dp, "$button at $bounds")
      }

      runOnIdle { work.round!!.editor.act { type('x') } }
      keyboardOpen = true
      waitForIdle()
      onNodeWithText("Local version").assertDoesNotExist()
      onNodeWithText("Patched version").assertDoesNotExist()
      onNodeWithText("Result  Main.java").assertExists()
      keyboardOpen = false
      waitForIdle()
      onNodeWithText("Local version").assertExists()
      assertEquals("xf\nz", result)
    }
  }

  /** The keyboard would hide two of the texts before the user has seen them. */
  @Test
  fun theSoftKeyboardWaitsForATapInTheResult() =
    showWindow(390) {
      val line = boundsOfText("Result  Main.java").bottom + 20.dp
      fun keyboards() = onAllNodesWithTag("soft keyboard").fetchSemanticsNodes().size
      assertEquals(0, keyboards())
      // The focus is in the window all the same, not in the file behind it.
      onNode(isDialog()).performKeyInput { pressKey(Key.Delete) }
      waitForIdle()
      assertEquals("\nz", result)
      onNode(isDialog()).performTouchInput {
        swipe(Offset(200f, line.toPx() + 60), Offset(200f, line.toPx()))
      }
      waitForIdle()
      assertEquals(0, keyboards())
      onNode(isDialog()).performTouchInput { click(Offset(200f, line.toPx())) }
      waitForIdle()
      assertEquals(1, keyboards())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * The file is gone: the window says so, Apply needs no more decisions, and Keep Deleted asks
   * before the kept text goes.
   */
  @Test
  fun aDeletedFileIsCreatedAgainOrStaysDeleted() {
    work =
      MergeWork(
        "/work/demo/Main.java",
        "",
        "",
        "typed",
        note = "Another computer?",
        isDeleted = true,
        startsMerged = true,
      )
    showWindow {
      onNodeWithText("Another computer?").assertExists()
      onNodeWithText("Main.java no longer exists. Apply Changes creates it again.").assertExists()
      onNodeWithText("Local version (deleted)").assertExists()
      onNodeWithText("Accept Left").assertDoesNotExist()
      onNodeWithText("Keep Deleted").performClick()
      waitForIdle()
      assertEquals(0, keptDeleted)
      onNodeWithText("Continue Merge").performClick()
      waitForIdle()
      onNodeWithText("Apply Changes").performClick()
      assertEquals(listOf("typed"), applied.toList())
      onNodeWithText("Keep Deleted").performClick()
      waitForIdle()
      onAllNodesWithText("Keep Deleted")[2].performClick()
      assertEquals(1, keptDeleted)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/727 */
  @Test
  fun theWindowSaysWhyApplyDidNothing() = showWindow {
    work.failure = "Main.java is read-only"
    waitForIdle()
    onNodeWithText("Main.java is read-only").assertExists()
  }

  @Test
  fun aWindowOf900HasTheTextsNextToEachOther() =
    showWindow(900) {
      assertEquals(boundsOfText("Local version").top, boundsOfText("Patched version").top)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1027
   *
   * The toolbar of a diff (6 from the edges) and of the merge window (7) is a round panel in the
   * Islands themes and a flat row from edge to edge in the others.
   */
  @Test
  fun theToolbarIsFlatWithoutIslands() {
    for ((theme, isFlat) in listOf(LIGHT to true, DARK to true, ISLANDS_LIGHT to false)) {
      LafManager.setCurrentLookAndFeel(theme)
      for (inset in listOf(6, 7)) showUi(
        300,
        60,
        {
          Column {
            DiffToolbarPanel(inset.dp) { Box(Modifier.size(22.dp).testTag("button")) }
            Box(Modifier.size(1.dp).testTag("below"))
          }
        },
      ) {
        val button = onNodeWithTag("button").getBoundsInRoot()
        val height = onNodeWithTag("below").getBoundsInRoot().top
        assertEquals(if (isFlat) (inset + 3).dp else (inset + 9).dp, button.left)
        assertEquals(if (isFlat) 6.dp else 11.dp, button.top)
        assertEquals(if (isFlat) 34.dp else 42.dp, height)
        val pixels = onRoot().captureToImage().toPixelMap()
        val fill = Islands.color("Panel.background")
        val edges = listOf(pixels[0, 0], pixels[299, 0], pixels[0, 33], pixels[150, 33])
        if (isFlat) assertEquals(List(4) { fill }, edges) else assertTrue(pixels[0, 0] != fill)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1034
   *
   * The left text's gutter had the dialog's background, not the editor's (white here).
   */
  @Test
  fun everyGutterHasTheEditorsBackground() {
    for (theme in listOf(DARK, LIGHT, ISLANDS_DARK, ISLANDS_LIGHT)) {
      LafManager.setCurrentLookAndFeel(theme)
      showWindow {
        // Below the two lines of text, between the texts.
        val pixels = onNode(isDialog()).captureToImage().toPixelMap()
        val left = (246..314 step 4).map { pixels[it, 500] }
        val right = (688..752 step 4).map { pixels[it, 500] }
        assertEquals(setOf(Color.White), (left + right).toSet(), theme.id)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1040
   *
   * As measured in JetBrains Client: the titles are 19 high without Islands and 29 with, where a
   * line in the scheme's colour goes from edge to edge below them.
   */
  @Test
  fun theTitlesAreAsHighAsTheThemeSays() {
    for ((theme, height) in
      listOf(DARK to 19, LIGHT to 19, ISLANDS_DARK to 29, ISLANDS_LIGHT to 29)) {
      LafManager.setCurrentLookAndFeel(theme)
      showWindow {
        val title = boundsOfText(IdeateBundle.message("merge.patched.version"))
        val titleMiddle = ((title.top + title.bottom) / 2).value
        val pixels = onNode(isDialog()).captureToImage().toPixelMap()
        val panel = pixels[300, titleMiddle.toInt()]
        val textColumn = titleMiddle.toInt()..(titleMiddle.toInt() + 40)
        val isLine = textColumn.filter { pixels[300, it] == Color(TEARLINE) }
        val textsStart = textColumn.first { pixels[300, it] !in setOf(panel, Color(TEARLINE)) }
        // The title's 17 are in the middle of the height without the bottom inset's extra 2.
        val fromMiddle = if (height == 19) 8.5f + 2 else 8.5f + 6 + 1
        assertEquals(titleMiddle + fromMiddle, textsStart.toFloat(), 1f, theme.id)
        assertEquals(if (height == 19) 0 else 1, isLine.size, theme.id)
      }
    }
  }

  private companion object {
    const val TEARLINE = 0xFF12AB34
  }
}
