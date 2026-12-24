package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.unit.dp
import com.intellij.diff.util.Side
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The merge window of docs/plans/merge-window.md: base `f`, `left f` in the file, `right f` typed.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/690
 */
@OptIn(ExperimentalTestApi::class)
class MergeWindowTest {
  private val work = MergeWork("/work/demo/Main.java", "left f\nz", "f\nz", "right f\nz")
  private val applied = mutableListOf<String>()
  private var closed = 0
  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFF000000, background = 0xFFFFFFFF),
          "DIFF_CONFLICT" to TextStyle(background = 0xFFFFD5CC),
        ),
      ),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFFFFFFFF)),
      emptyMap(),
    )

  private fun showWindow(check: ComposeUiTest.() -> Unit) =
    showUi(
      1000,
      760,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          MergeWindow(work, scheme, apply = { applied += it }, close = { closed++ })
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
}
