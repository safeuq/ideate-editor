package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.UiTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class DialogFrameTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/576
   *
   * The square panel a backend paints ends at the frame's rounded corners.
   */
  @Test
  fun theFrameCutsItsContentsCorners() {
    showUi(
      60,
      60,
      content = {
        Box(Modifier.size(60.dp).background(Color.Green)) {
          Box(Modifier.size(60.dp).dialogFrame()) {
            Box(Modifier.size(60.dp).background(Color.Red))
          }
        }
      },
    ) {
      val pixels = onRoot().captureToImage().toPixelMap()
      assertEquals(Color.Green, pixels[0, pixels.height - 1])
      assertNotEquals(Color.Green, pixels[pixels.width / 2, pixels.height / 2])
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/864
   *
   * A dialog has the color of IntelliJ's panels, not the one of the islands, and its second button
   * the one of a button. In Islands Dark all of them are the same.
   */
  @Test
  fun aDialogHasThePanelsColor() {
    try {
      assertEquals(Color(0xFFF7F8F9) to Color.White, colorsIn(LafManager.defaultLightTheme))
      assertEquals(Color(0xFF191A1C) to Color(0xFF191A1C), colorsIn(LafManager.defaultDarkTheme))
    } finally {
      LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/864
   *
   * A question has the panels' color in Islands Light, which sets no `AlertDialog.background`, and
   * the popups' in Islands Dark, which does.
   */
  @Test
  fun aQuestionHasTheAlertsColor() {
    try {
      LafManager.setCurrentLookAndFeel(LafManager.defaultLightTheme)
      assertEquals(Color(0xFFF7F8F9), questionColor())
      LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
      assertEquals(Color(0xFF26282C), questionColor())
    } finally {
      LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/871
   *
   * The line around a dialog is light in a light theme, and as measured in a dark one.
   */
  @Test
  fun theOutlineFollowsTheTheme() {
    try {
      assertEquals(Color(0xFFD1D3D9), outlineIn(LafManager.defaultLightTheme))
      assertEquals(Color(0xFF393B40), outlineIn(LafManager.defaultDarkTheme))
    } finally {
      LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
    }
  }

  /** The color at the left edge of a dialog's frame. */
  private fun outlineIn(theme: UiTheme): Color {
    LafManager.setCurrentLookAndFeel(theme)
    var color = Color.Unspecified
    showUi(60, 60, { Box(Modifier.size(60.dp).dialogFrame()) }) {
      color = onRoot().captureToImage().toPixelMap()[0, 30]
    }
    return color
  }

  /** The color of a message dialog under its text. */
  private fun questionColor(): Color {
    var color = Color.Unspecified
    showUi(
      700,
      400,
      {
        MessageDialog(
          "Title",
          "Message",
          MessageKind.QUESTION,
          listOf(DialogAction("OK") {}),
          onCancel = {},
          details = { Box(Modifier.size(20.dp).testTag("details")) },
        )
      },
    ) {
      color = onNodeWithTag("details").captureToImage().toPixelMap()[5, 5]
    }
    return color
  }

  /** The color beside the content of a dialog, and the one inside its second button. */
  private fun colorsIn(theme: UiTheme): Pair<Color, Color> {
    LafManager.setCurrentLookAndFeel(theme)
    lateinit var colors: Pair<Color, Color>
    showUi(
      700,
      400,
      {
        DialogWrapper(
          "Title",
          listOf(DialogAction("OK") {}, DialogAction("Cancel") {}),
          onCancel = {},
        ) {
          Box(Modifier.size(100.dp).testTag("content"))
        }
      },
    ) {
      val content = onNodeWithTag("content").captureToImage().toPixelMap()
      val button = onNode(hasText("Cancel") and hasClickAction()).captureToImage().toPixelMap()
      colors = content[5, 5] to button[6, button.height / 2]
    }
    return colors
  }
}
