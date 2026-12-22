package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.terminal.OpenShellAction
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * New Predefined Session ▾ (`TerminalNewPredefinedSessionAction`): the shells, a separator, then
 * Settings.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
@OptIn(ExperimentalTestApi::class)
class TerminalPredefinedSessionListTest {
  private val opened = mutableListOf<OpenShellAction>()
  private var settings = 0
  private var closes = 0
  private val login = listOf("--login", "-i")
  private val shells =
    listOf(
      OpenShellAction("bash (/bin/bash)", listOf("/bin/bash") + login),
      OpenShellAction("bash (/opt/homebrew/bin/bash)", listOf("/opt/homebrew/bin/bash") + login),
      OpenShellAction("zsh", listOf("/bin/zsh") + login),
    )

  private fun list(
    actions: List<OpenShellAction> = shells,
    check: androidx.compose.ui.test.ComposeUiTest.() -> Unit,
  ) =
    showUi(
      400,
      300,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.testTag("list")) {
            TerminalPredefinedSessionList(
              actions,
              onOpen = { opened += it },
              onSettings = { settings++ },
              onClose = { closes++ },
            )
          }
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A shell's row opens a tab with its command and name, then the list closes.
   */
  @Test
  fun aShellsRowOpensItsTab() = list {
    onNodeWithText("zsh").performClick()
    waitForIdle()
    assertEquals(listOf(shells[2]), opened)
    assertEquals(1, closes)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Settings opens the Terminal settings, then the list closes.
   */
  @Test
  fun settingsOpensTheTerminalSettings() = list {
    onNodeWithText("Settings").performClick()
    waitForIdle()
    assertEquals(1, settings)
    assertEquals(emptyList(), opened)
    assertEquals(1, closes)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Three shells make JetBrains Client's popup: 8 + 4 rows + a 9 high separator + 8, which is 121
   * with its 24 high rows (`List.rowHeight`; the test theme's rows are 22). With no shell there is
   * no separator: 8 + 1 row + 8.
   */
  @Test
  fun theListIsAsHighAsJetBrainsClients() {
    list {
      val row = onNodeWithText("zsh").fetchSemanticsNode().size.height / density.density
      onNodeWithTag("list").assertHeightIsEqualTo((8 + 4 * row + 9 + 8).dp)
    }
    list(emptyList()) {
      val row = onNodeWithText("Settings").fetchSemanticsNode().size.height / density.density
      onNodeWithTag("list").assertHeightIsEqualTo((8 + row + 8).dp)
    }
  }
}
