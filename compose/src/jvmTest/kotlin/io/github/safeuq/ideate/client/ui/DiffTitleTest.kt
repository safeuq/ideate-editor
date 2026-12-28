package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DiffSide
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.DARK
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARK
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_LIGHT
import io.github.safeuq.ideate.client.ui.theme.LIGHT
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DiffTitleTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1040
   *
   * As measured in JetBrains Client: a side's title is 26 high without Islands and 37 with, all in
   * it is lower by the theme's top inset, and beside a tick box the text is 2 higher. The tick box
   * stands over the icons of the lines. A long path ends inside the title, on its one line.
   */
  @Test
  fun theTitleIsAsHighAsTheThemeSays() {
    val path = "src/main/java/".repeat(12) + "Main.java"
    val title = "a1b2c3  $path"
    val lock = "expui/general/locked.svg"
    val sides =
      listOf(
        DiffSide(title, "left", titleIcon = lock, path = path) to 2.5f,
        DiffSide(title, "right", tickIcon = lock, path = path) to 0.5f,
      )
    val themes = listOf(DARK to 26, LIGHT to 26, ISLANDS_DARK to 37, ISLANDS_LIGHT to 37)
    for ((theme, height) in themes) for ((side, textTop) in sides) {
      LafManager.setCurrentLookAndFeel(theme)
      val inset = if (height == 26) 0 to 4 else 6 to 6
      var iconAreaLeft = 0f
      showUi(
        400,
        60,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            Column(Modifier.width(300.dp)) {
              DiffTitle(
                side,
                diffGutterSize(listOf(99), 1).also { iconAreaLeft = it.iconAreaLeft },
              ) {}
              Box(Modifier.size(1.dp).testTag("below"))
            }
          }
        },
      ) {
        val name = "${theme.id} ${side.key}"
        assertEquals(height.dp, onNodeWithTag("below").getBoundsInRoot().top, name)
        val text = boundsOfText(title)
        assertEquals(inset.first + textTop, text.top.value, 0.5f, name)
        assertTrue(text.bottom <= height.dp && text.right <= (300 - inset.second).dp, name)
        if (side.tickIcon == null) assertEquals((inset.second + 24).dp, text.left, name)
        else {
          val box = onNode(hasClickAction()).getBoundsInRoot()
          assertEquals(iconAreaLeft + 2, box.left.value, 1f, name)
          assertEquals((inset.first + 5).dp, box.top, name)
        }
      }
    }
  }

  @AfterTest fun backToDark() = LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
}
