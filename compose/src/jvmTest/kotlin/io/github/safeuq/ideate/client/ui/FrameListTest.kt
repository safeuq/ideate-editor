package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ColorRef
import io.github.safeuq.ideate.client.session.DebugFrame
import io.github.safeuq.ideate.client.session.DebugPause
import io.github.safeuq.ideate.client.session.DebugState
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive

@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class FrameListTest {
  private fun frame(id: Int, name: String) =
    DebugFrame(JsonPrimitive(id), listOf(TextFragment(name, 0, null)))

  private fun pause(context: Int, vararg frames: DebugFrame) =
    DebugPause(
      JsonPrimitive(context),
      null,
      frame = frames.first().id,
      frames = frames.toList(),
      framesLoading = false,
    )

  /**
   * The list grows from one frame to three at the next pause, and a click gives that row's frame.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theNextPausesFramesAllShow() = runComposeUiTest {
    var pause by mutableStateOf(pause(1, frame(1, "main:5, Main")))
    val chosen = mutableListOf<DebugFrame>()
    setContent { FrameList(pause, chosen::add, Modifier.size(400.dp, 200.dp)) }
    onNodeWithText("main:5, Main").assertIsDisplayed()
    pause =
      pause(2, frame(2, "lambda:11, Main"), frame(3, "2 hidden frames"), frame(4, "main:10, Main"))
    onNodeWithText("2 hidden frames").assertIsDisplayed()
    onNodeWithText("main:10, Main").performClick()
    assertEquals(listOf(pause.frames[2]), chosen)
  }

  /**
   * A step that took longer than 100 ms emptied the list, and the focus went with it: the next F8
   * went nowhere.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theFocusStaysWhileTheProgramRuns() = runComposeUiTest {
    var pause by mutableStateOf<DebugPause?>(pause(1, frame(1, "main:5, Main")))
    setContent { FramesView(pause, {}, Modifier.size(400.dp, 200.dp)) { _, _ -> } }
    onNodeWithText("main:5, Main").performClick()
    onNode(isFocused()).assertExists()
    pause = null
    mainClock.advanceTimeBy(500)
    onNodeWithText("Frames are not available").assertIsDisplayed()
    onNode(isFocused()).assertExists()
    pause = pause(2, frame(2, "main:4, Main"))
    onNodeWithText("main:4, Main").assertIsDisplayed()
    onNode(isFocused()).assertExists()
  }

  /**
   * The list had no Reset Frame arrow: the selected row has it, the row under the mouse takes it
   * over, and only a click on it resets the frame.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/524
   */
  @Test
  fun theArrowResetsTheFrameUnderTheMouse() = runComposeUiTest {
    val top = frame(1, "top:5, Main").copy(canDrop = true)
    val caller = frame(2, "caller:7, Main").copy(canDrop = null)
    var pause by mutableStateOf(pause(1, top, caller))
    val asked = mutableListOf<DebugFrame>()
    val dropped = mutableListOf<DebugFrame>()
    setContent {
      CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
        FrameList(pause, {}, Modifier.size(400.dp, 200.dp), asked::add, dropped::add)
      }
    }
    val arrow = onNodeWithContentDescription("Reset Frame")
    val atTop = arrow.getBoundsInRoot().top
    assertEquals(emptyList(), asked)
    onNodeWithText("caller:7, Main").performMouseInput { moveTo(center) }
    waitForIdle()
    assertEquals(listOf(caller), asked)
    arrow.assertDoesNotExist()
    val allowed = caller.copy(canDrop = true)
    pause = pause(1, top, allowed)
    assertTrue(arrow.getBoundsInRoot().top > atTop)
    onNodeWithText("caller:7, Main").performClick()
    assertEquals(emptyList(), dropped)
    arrow.performClick()
    assertEquals(listOf(allowed), dropped)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1108
   *
   * A right click on a frame selects it and opens a menu. Reset Frame waits for the backend's word
   * on that frame, and Copy Stack copies every row, with the separators.
   */
  @Test
  fun aFramesMenuResetsItAndCopiesTheStack() = runComposeUiTest {
    val top = frame(1, "top:5, Main")
    val caller =
      frame(2, "caller:7, Main").copy(separatorAbove = true, caption = "Async", canDrop = true)
    var pause by mutableStateOf(pause(1, top, caller))
    val dropped = mutableListOf<DebugFrame>()
    // A stand-in: a test leaves the system's clipboard alone.
    val clipboard =
      object : ClipboardManager {
        var copied: AnnotatedString? = null

        override fun getText() = copied

        override fun setText(annotatedString: AnnotatedString) {
          copied = annotatedString
        }
      }
    setContent {
      CompositionLocalProvider(LocalClipboardManager provides clipboard) {
        FrameList(
          pause,
          { pause = pause.copy(frame = it.id) },
          Modifier.size(400.dp, 200.dp),
          onDrop = dropped::add,
        )
      }
    }
    onNodeWithText("top:5, Main").performMouseInput { rightClick() }
    onNodeWithText("Reset Frame").performClick()
    assertEquals(emptyList(), dropped)
    onNodeWithText("Copy Stack").performClick()
    assertEquals("top:5, Main\n - Async\ncaller:7, Main", clipboard.copied?.text)
    onNodeWithText("caller:7, Main").performMouseInput { rightClick() }
    assertEquals(caller.id, pause.frame)
    onNodeWithText("Reset Frame").performClick()
    assertEquals(listOf(caller), dropped)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1107
   *
   * The rows of the toolbar's ⋮ in IntelliJ's order, on as in the Run menu. Reset Frame is for the
   * current frame.
   */
  @Test
  fun theToolbarsMoreHasIntellijsRows() {
    fun state(top: DebugFrame, paused: Boolean) =
      SessionState(
        debug =
          DebugState(
            tabs = listOf(DebugTab("a", "Main", paused = paused, pause = pause(1, top))),
            selected = "a",
          ),
      )
    val ran = mutableListOf<String>()
    fun rows(state: SessionState) = moreDebugEntries(state, ran::add).filterIsInstance<MenuItem>()
    val paused = rows(state(frame(1, "top"), paused = true))
    assertEquals(
      listOf(
        "Force Step Over",
        "Force Step Into",
        "Smart Step Into",
        "Run to Cursor",
        "Force Run to Cursor",
        "Show Execution Point",
        "Evaluate Expression…",
        "Reset Frame",
      ),
      paused.map { it.label },
    )
    assertFalse(paused.last().enabled)
    val canReset = rows(state(frame(1, "top").copy(canDrop = true), paused = true)).last()
    assertTrue(canReset.enabled)
    canReset.onClick()
    assertEquals(listOf("Debugger.PopFrame"), ran)
    assertTrue(rows(state(frame(1, "top"), paused = false)).none { it.enabled })
  }

  /**
   * Typing in the list did nothing. It selects the next frame with the text, ↑ and ↓ go through
   * those frames, and Backspace takes a letter away instead of resetting the frame.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/844
   */
  @Test
  fun typingFindsAFrame() {
    val frames =
      listOf(
        frame(1, "main:5, Main").copy(canDrop = true),
        frame(2, "forEach:75, Iterable"),
        frame(3, "run:11, Other").copy(canDrop = true),
        frame(4, "format:9, Main"),
      )
    var pause by mutableStateOf(pause(1, *frames.toTypedArray()))
    val searches = mutableStateListOf<TreeSpeedSearch>()
    val dropped = mutableListOf<DebugFrame>()
    showUi(
      400,
      240,
      {
        CompositionLocalProvider(LocalTreeSpeedSearches provides searches) {
          FrameList(
            pause,
            { pause = pause.copy(frame = it.id) },
            Modifier.padding(top = 40.dp).size(400.dp, 200.dp),
            onDrop = dropped::add,
          )
        }
      },
    ) {
      fun press(key: Key, character: Int = 0xFFFF) {
        onNode(isFocused()).performKeyPress(KeyEvent(key, KeyEventType.KeyDown, character))
        waitForIdle()
      }
      fun selected() = frames.first { it.id == pause.frame }.text.single().text
      onNodeWithText("main:5, Main").performClick()
      press(Key.F, 'f'.code)
      press(Key.O, 'o'.code)
      assertEquals("forEach:75, Iterable", selected())
      press(Key.DirectionDown)
      assertEquals("format:9, Main", selected())
      press(Key.DirectionDown)
      assertEquals("forEach:75, Iterable", selected())
      press(Key.Backspace)
      assertEquals("f", searches.single().text)
      assertEquals(emptyList(), dropped)
      press(Key.Escape)
      assertNull(searches.single().text)
      press(Key.DirectionDown)
      assertEquals("run:11, Other", selected())
    }
  }

  /**
   * After a change of the theme the frames kept the text colour of the old one: black on a dark
   * list.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1053
   */
  @Test
  fun theFramesTextFollowsTheTheme() = runComposeUiTest {
    val black = ColorRef(null, 0xFF000000, dark = 0xFFBBBBBB)
    val frame =
      DebugFrame(JsonPrimitive(1), listOf(TextFragment("main:5, Main", 0, null, themed = black)))
    LafManager.setCurrentLookAndFeel(LafManager.defaultLightTheme)
    try {
      setContent {
        FrameList(pause(1, frame(2, "size:8"), frame), {}, Modifier.size(400.dp, 200.dp))
      }
      fun color() =
        onNodeWithText("main:5, Main")
          .fetchSemanticsNode()
          .config[SemanticsProperties.Text]
          .single()
          .spanStyles
          .first()
          .item
          .color
      assertEquals(Color(0xFF000000), color())
      LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
      waitForIdle()
      assertEquals(Color(0xFFBBBBBB), color())
    } finally {
      LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
    }
  }

  /**
   * The grey "(first)" of the selected frame stayed grey without the focus. A list of IntelliJ
   * draws the whole selected row in the selection's colour (`ColoredListCellRenderer`).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1053
   */
  @Test
  fun theSelectedFramesTextIsInOneColour() = runComposeUiTest {
    val grey = ColorRef(null, 0xFF808080)
    fun frame(id: Int, name: String) =
      DebugFrame(JsonPrimitive(id), listOf(TextFragment(name, 2, null, themed = grey)))
    setContent {
      FrameList(
        pause(1, frame(1, "size:8"), frame(2, "main:17")),
        {},
        Modifier.size(400.dp, 200.dp),
      )
    }
    fun color(name: String) =
      onNodeWithText(name)
        .fetchSemanticsNode()
        .config[SemanticsProperties.Text]
        .single()
        .spanStyles
        .first()
        .item
        .color
    assertEquals(Islands.text, color("size:8"))
    assertEquals(Color(0xFF808080), color("main:17"))
  }
}
