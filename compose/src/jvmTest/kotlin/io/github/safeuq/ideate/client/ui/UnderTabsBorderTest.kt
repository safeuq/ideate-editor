package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.StickyRange
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The line under the editor tabs (`JBEditorTabsBorder`). */
@OptIn(ExperimentalTestApi::class)
class UnderTabsBorderTest {
  private val fakeBackend = FakeBackend()
  private var pinned by mutableStateOf(false)

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun session(withFile: Boolean): ClientSession {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val project = protocol.addSolution(1, "/home/demo").projectId
      if (withFile) protocol.openDocument(project, "/home/demo/A.java", TEXT, withCaret = true)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    return session
  }

  private fun screen(
    density: Float = 1f,
    withFile: Boolean = true,
    check: ComposeUiTest.() -> Unit,
  ) {
    val session = session(withFile)
    showUi(
      (WIDTH * density).toInt(),
      (HEIGHT * density).toInt(),
      {
        val state by session.state.collectAsState()
        val editors =
          state.editors.map {
            it.copy(
              stickyRanges = if (pinned) listOf(StickyRange(0, TEXT.length - 1)) else emptyList(),
            )
          }
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDensity provides Density(density),
        ) {
          ClientScreen(state.copy(editors = editors), session)
        }
      },
    ) {
      waitForIdle()
      check()
    }
  }

  private fun ComposeUiTest.pixels(): PixelMap {
    waitForIdle()
    return onAllNodes(isRoot()).onFirst().captureToImage().toPixelMap()
  }

  /** The rows below the toolbar, which has the same color, where the tabs' line is. */
  private fun PixelMap.lineRows(density: Float) =
    ((50 * density).toInt() until (200 * density).toInt()).filter {
      this[(700 * density).toInt(), it] == Islands.underTabsBorder
    }

  private fun ComposeUiTest.scrollDown(density: Float) {
    onAllNodes(isRoot()).onFirst().performMouseInput {
      moveTo(Offset(700 * density, 400 * density))
      scroll(20f)
    }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1139
   *
   * With pinned lines the tabs' line has their color but keeps its place: the text stays where it
   * is.
   */
  @Test fun pinnedLinesDoNotMoveTheText() = textStays(1f)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1139
   *
   * The same on a screen with two pixels in a dp.
   */
  @Test fun pinnedLinesDoNotMoveTheTextAtDensity2() = textStays(2f)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1139
   *
   * The same on a phone's screen, where a dp isn't a whole number of pixels.
   */
  @Test fun pinnedLinesDoNotMoveTheTextAtDensity275() = textStays(2.75f)

  private fun textStays(density: Float) =
    screen(density) {
      scrollDown(density)
      val before = pixels()
      assertTrue(before.lineRows(density).isNotEmpty(), "the line without pinned lines")
      pinned = true
      val after = pixels()
      assertEquals(emptyList(), after.lineRows(density), "the line with pinned lines")
      // The lower half of the editor, where no pinned line is: the same picture, row by row.
      val rows = (HEIGHT / 2 * density).toInt() until (HEIGHT * 3 / 4 * density).toInt()
      val columns = (WIDTH / 2 * density).toInt()
      val moved = rows.filter { y -> (0 until columns).any { before[it, y] != after[it, y] } }
      assertEquals(emptyList(), moved, "rows that changed")
      val colours = rows.flatMap { y -> (0 until columns).map { before[it, y] } }.toSet()
      assertTrue(colours.size > 5, "no text there: $colours")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1139
   *
   * With the find bar open the pinned lines are under the bar, so the tabs' line stays.
   */
  @Test
  fun theLineStaysOverTheFindBar() = screen {
    onAllNodes(isRoot()).onFirst().performMouseInput { click(Offset(700f, 400f)) }
    onAllNodes(isRoot()).onFirst().performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.F) } }
    scrollDown(1f)
    val before = pixels().lineRows(1f)
    assertTrue(before.isNotEmpty())
    pinned = true
    assertEquals(before, pixels().lineRows(1f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/361
   *
   * With every tab closed, the empty editor has no tab row line at its top.
   */
  @Test
  fun noFileOpenNoLine() =
    screen(withFile = false) { assertEquals(emptyList(), pixels().lineRows(1f)) }

  private companion object {
    const val WIDTH = 1000
    const val HEIGHT = 700
    val TEXT = (1..300).joinToString("") { "line $it\n" }
  }
}
