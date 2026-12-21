package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.HeaderAction
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.ToolWindow
import io.github.safeuq.ideate.client.ui.ToolWindowPanel
import io.github.safeuq.ideate.client.ui.component.IconButton
import kotlin.test.Test

/** Rows 130 and 131: what dd605fd's unfocusable icon buttons broke. */
@OptIn(ExperimentalTestApi::class)
class HeaderAndIconButtonFocusTest {
  private val icons = IconProvider { ColorPainter(Color.Gray) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/236
   *
   * Row 131: a press on the title or a header button activates the window (its content focused).
   */
  @Test
  fun `header press makes the window active`() =
    runDesktopComposeUiTest(width = 400, height = 300) {
      setContent {
        val content = remember { FocusRequester() }
        CompositionLocalProvider(LocalIcons provides icons) {
          Column {
            Box(Modifier.size(20.dp).focusable().testTag("elsewhere"))
            ToolWindowPanel(
              ToolWindow.PROJECT,
              headerLine = false,
              title = "Project",
              headerContent = { isActive, _ -> BasicText(if (isActive) "active" else "inactive") },
              actions = listOf(HeaderAction("expui/general/locate.svg", "Locate", {})),
              onHeaderPress = { content.requestFocus() },
            ) {
              Box(Modifier.size(100.dp).focusRequester(content).focusable())
            }
          }
        }
      }
      onNodeWithText("inactive").assertExists()
      onNodeWithText("Project").performClick()
      waitForIdle()
      onNodeWithText("active").assertExists()
      // Out of the window, then a header button alone.
      onNodeWithTag("elsewhere").performSemanticsAction(SemanticsActions.RequestFocus)
      waitForIdle()
      onNodeWithText("inactive").assertExists()
      onNodeWithContentDescription("Locate").performClick()
      waitForIdle()
      onNodeWithText("active").assertExists()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The header's buttons show only while the pointer is over the window or the window is active, as
   * IntelliJ's `InternalDecoratorImpl.updateActiveAndHoverState`.
   */
  @Test
  fun `header buttons show on hover and focus only`() =
    runDesktopComposeUiTest(width = 400, height = 300) {
      setContent {
        CompositionLocalProvider(LocalIcons provides icons) {
          Column {
            Box(Modifier.size(20.dp).focusable().testTag("elsewhere"))
            ToolWindowPanel(
              ToolWindow.PROJECT,
              headerLine = false,
              title = "Project",
              modifier = Modifier.testTag("window"),
              headerContent = { _, alpha -> BasicText("alpha $alpha") },
              onHide = {},
            ) {
              Box(Modifier.size(100.dp).focusable().testTag("content"))
            }
          }
        }
      }
      onNodeWithText("alpha 0.0").assertExists()
      onNodeWithTag("window").performMouseInput { moveTo(center) }
      waitForIdle()
      onNodeWithText("alpha 1.0").assertExists()
      onNodeWithTag("window").performMouseInput { exit() }
      waitForIdle()
      onNodeWithText("alpha 0.0").assertExists()
      onNodeWithTag("content").performSemanticsAction(SemanticsActions.RequestFocus)
      waitForIdle()
      onNodeWithText("alpha 1.0").assertExists()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/237
   *
   * Row 130: Tab reaches a connect page's icon button.
   */
  @Test
  fun `tab reaches a focusable icon button`() =
    runDesktopComposeUiTest(width = 400, height = 300) {
      setContent {
        val start = remember { FocusRequester() }
        CompositionLocalProvider(LocalIcons provides icons) {
          Column {
            Box(Modifier.size(20.dp).focusRequester(start).focusable().testTag("start"))
            IconButton("expui/run/stop.svg", "Stop", {}, focusable = true)
          }
        }
        androidx.compose.runtime.LaunchedEffect(Unit) { start.requestFocus() }
      }
      waitForIdle()
      onNodeWithTag("start").assertIsFocused()
      onNodeWithTag("start").performKeyInput { pressKey(Key.Tab) }
      waitForIdle()
      onNodeWithContentDescription("Stop").assertIsFocused()
    }
}
