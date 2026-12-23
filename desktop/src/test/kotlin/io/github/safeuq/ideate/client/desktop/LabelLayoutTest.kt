package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.HeaderTab
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Layouts sized by their text, with the real Inter files: as wide as JetBrains Client's. */
@OptIn(ExperimentalTestApi::class)
class LabelLayoutTest {
  private val fonts =
    DesktopResources.fonts(File(requireNotNull(System.getProperty("jetbrains.client.lib"))))

  private val oldDensity = Islands.density

  /** JetBrains Client was measured in its normal density. */
  @BeforeTest
  fun useNormalDensity() {
    Islands.density = UiDensity.NORMAL
  }

  @AfterTest
  fun restoreDensity() {
    Islands.density = oldDensity
  }

  private fun ComposeUiTest.show(density: Float, content: @Composable () -> Unit) {
    setContent {
      CompositionLocalProvider(
        LocalClientFonts provides fonts,
        LocalDensity provides Density(density),
        content = content,
      )
    }
    waitForIdle()
  }

  private fun ComposeUiTest.pixelWidth(tag: String) =
    onNodeWithTag(tag).fetchSemanticsNode().size.width

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/501
   *
   * Project's header tabs are 67, 84, 99 and 91 wide in JetBrains Client (`ContentTabLabel`).
   */
  @Test
  fun headerTabsAreAsWideAsTheClients() {
    for (density in listOf(1, 2)) runDesktopComposeUiTest(width = 1000, height = 100) {
      val names = listOf("Project", "Packages", "Project Files", "Production")
      show(density.toFloat()) {
        Row {
          for (name in names) Box(Modifier.testTag(name)) {
            HeaderTab(name, false, true, onSelect = {}, null)
          }
        }
      }
      assertEquals(
        listOf(67, 84, 99, 91),
        names.map { pixelWidth(it) / density },
        "density $density",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/501
   *
   * The exit question's buttons are 80, 188 and 132 wide in JetBrains Client. "Add Keyboard
   * Shortcut" is 144 wide there (a menu item), which makes a 182 button; drawn it is 145 at
   * density 1.
   */
  @Test
  fun messageDialogButtonsAreAsWideAsTheClients() =
    runDesktopComposeUiTest(width = 1000, height = 700) {
      val names =
        listOf("Cancel", "Close and Keep Running", "Close and Stop", "Add Keyboard Shortcut")
      show(1f) {
        MessageDialog(
          "Stop the IDE Backend or Keep It Running",
          "Closing the last project.",
          MessageKind.QUESTION,
          names.map { DialogAction(it) {} },
          onCancel = {},
        )
      }
      assertEquals(
        listOf(80.dp, 188.dp, 132.dp, 182.dp),
        names.map { name -> onNodeWithText(name).getBoundsInRoot().let { it.right - it.left } },
      )
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/501
   *
   * A label is its Swing width in a row and in a menu's widest-row measurement, and one with less
   * room than that keeps to the room it has.
   */
  @Test
  fun aLabelIsItsSwingWidthUnlessItHasLessRoom() =
    runDesktopComposeUiTest(width = 400, height = 100) {
      show(1f) {
        val style = fonts.label()
        Row {
          BasicText("Files", Modifier.testTag("plain").stringWidth("Files", style), style = style)
          Row(Modifier.width(IntrinsicSize.Max).testTag("menu")) {
            BasicText("Files", Modifier.weight(1f).stringWidth("Files", style), style = style)
          }
          Box(Modifier.width(20.dp)) {
            BasicText(
              "Files",
              Modifier.testTag("cut").stringWidth("Files", style),
              style = style,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      assertEquals(listOf(28, 28), listOf("plain", "menu").map { pixelWidth(it) })
      assertEquals(true, pixelWidth("cut") <= 20)
    }
}
