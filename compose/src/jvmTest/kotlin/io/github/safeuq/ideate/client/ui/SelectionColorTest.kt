package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.StickyRange
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** `SelectionModelImpl.getTextAttributes`: blue where the focus is, else grey (green here). */
@OptIn(ExperimentalTestApi::class)
class SelectionColorTest {
  private val focus = FocusRequester()
  private val elsewhere = FocusRequester()
  private val places = EditorPlaces()
  private val text = "line\n".repeat(300)

  private fun scheme(vararg colors: Pair<String, Long>) =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFF000000, background = 0xFF000000))),
      listOf(mapOf(*colors)),
      emptyMap(),
    )

  private fun showEditor(check: ComposeUiTest.() -> Unit) =
    showUi(
      600,
      320,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Column {
            Box(Modifier.requiredSize(10.dp).focusRequester(elsewhere).focusable())
            EditorView(
              EditorFile(
                "/Main.java",
                text,
                emptyList(),
                emptyList(),
                editable = true,
                caret = text.length,
                selectionStart = 0,
                selectionEnd = text.length,
                stickyRanges = listOf(StickyRange(0, 1499), StickyRange(5, 1494)),
              ),
              scheme(
                "SELECTION_BACKGROUND" to 0xFF0000FF,
                "SELECTION_BACKGROUND_INACTIVE" to 0xFF00FF00,
              ),
              EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {}),
              Modifier.requiredSize(600.dp, 300.dp).testTag("editor"),
              places = places,
              textFocus = focus,
            )
          }
        }
      },
    ) {
      waitForIdle()
      check()
    }

  private fun ComposeUiTest.focusOn(requester: FocusRequester) {
    runOnIdle { requester.requestFocus() }
    waitForIdle()
  }

  /** Which of the two colours show, from the top down. */
  private fun ComposeUiTest.colours(): List<Color> {
    val pixels = onRoot().captureToImage().toPixelMap()
    return (0 until pixels.height)
      .flatMap { y ->
        (0 until pixels.width)
          .map { pixels[it, y] }
          .filter { it == Color.Blue || it == Color.Green }
          .distinct()
      }
      .distinct()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1132 */
  @Test
  fun theSelectionIsGreyWithoutTheFocus() = showEditor {
    assertEquals(listOf(Color.Green), colours())
    focusOn(focus)
    assertEquals(listOf(Color.Blue), colours())
    focusOn(elsewhere)
    assertEquals(listOf(Color.Green), colours())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1132
   *
   * The find bar is a part of the editor (`EditorImpl.isEditorOwningFocus`), also after it closed.
   */
  @Test
  fun theFindBarKeepsTheSelectionBlue() = showEditor {
    focusOn(focus)
    onNode(isFocused()).performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.F) } }
    waitForIdle()
    assertEquals(listOf(Color.Blue), colours())
    onNode(isFocused()).performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(listOf(Color.Blue), colours())
    focusOn(elsewhere)
    assertEquals(listOf(Color.Green), colours())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1132
   *
   * The lines pinned at the top are grey also in the editor with the focus.
   */
  @Test
  fun pinnedLinesAreAlwaysGrey() = showEditor {
    focusOn(focus)
    runOnIdle { runBlocking { places.of("/Main.java").listState.scrollToItem(100) } }
    waitForIdle()
    assertEquals(listOf(Color.Green, Color.Blue), colours())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1132
   *
   * A press on the selection of an editor without the focus: it doesn't turn blue at once, as the
   * click is going to clear it (`EditorImpl.shouldKeepSelectionInactiveOnMousePress`).
   */
  @Test
  fun aPressOnAGreySelectionLeavesItGrey() = showEditor {
    mainClock.autoAdvance = false
    onNodeWithTag("editor").performMouseInput {
      moveTo(Offset(200f, 100f))
      press(MouseButton.Primary)
    }
    mainClock.advanceTimeByFrame()
    assertEquals(listOf(Color.Green), colours())
    onNodeWithTag("editor").performMouseInput { release(MouseButton.Primary) }
    repeat(3) { mainClock.advanceTimeByFrame() }
    assertEquals(listOf(Color.Green), colours())
    mainClock.advanceTimeBy(1_000)
    assertEquals(listOf(Color.Blue), colours(), "this editor keeps its selection")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1132
   *
   * A scheme without the second colour: `ColorUtil.mix` of the background and the first one, made
   * paler, with IntelliJ's own results for a dark and a light scheme.
   */
  @Test
  fun aSchemeWithoutTheGreyGetsAMixedOne() {
    fun mixed(background: Long, selection: Long) =
      EditorScheme(
          "Test",
          listOf(mapOf("TEXT" to TextStyle(foreground = 0xFF000000, background = background))),
          listOf(mapOf("SELECTION_BACKGROUND" to selection)),
          emptyMap(),
        )
        .selectionBackground(isActive = false)
    assertEquals(Color(0xFF242D3F), mixed(0xFF1E1F22, 0xFF214283))
    assertEquals(Color(0xFFE9F4FF), mixed(0xFFFFFFFF, 0xFFA6D2FF))
    assertTrue(scheme().selectionBackground(isActive = false) == null)
  }
}
