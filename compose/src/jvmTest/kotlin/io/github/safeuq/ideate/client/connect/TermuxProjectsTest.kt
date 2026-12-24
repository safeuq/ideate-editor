package io.github.safeuq.ideate.client.connect

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** Android's This device page: the projects of Termux's backend in the desktop's list. */
@OptIn(ExperimentalTestApi::class)
class TermuxProjectsTest {
  private val done = mutableListOf<String>()
  private val actions =
    testConnectActions(
      openDiscovered = { done += "join ${it.project}" },
      openSaved = { done += "start ${it.project}" },
      stopTermux = { done += "stop" },
      refresh = { done += "refresh" },
    )

  private fun saved(project: String) =
    SavedConnection(
      ConnectionKind.TERMUX,
      "This device",
      "127.0.0.1",
      5990,
      "${Termux.HOME}/$project",
      "",
      "",
      "",
      null,
      1000,
    )

  private fun open(project: String?) =
    DiscoveredBackend("This device", 5990, project?.let { "${Termux.HOME}/$it" }, "")

  private val state =
    idleConnectState.copy(
      page = ConnectPage.PHONE,
      termux = TermuxAccess.READY,
      discovered = listOf(open("work/ledger")),
      history = listOf(saved("work/payment"), saved("work/ledger")),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * The rows look as on the desktop: name, path below Termux's home and "Running", each with its
   * buttons, since a finger can't hover. A tap on a row opens its project.
   */
  @Test
  fun eachRowHasItsButtons() =
    showUi(
      360,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          androidx.compose.foundation.layout.Column {
            PhonePage(state, actions, ConnectStyles(testFonts, true), onNewProject = {})
          }
        }
      },
    ) {
      onNodeWithText("~/work/ledger").assertIsDisplayed()
      onNodeWithText("Running").assertIsDisplayed()
      onAllNodesWithText(THIS_DEVICE).assertCountEquals(0)
      onAllNodesWithContentDescription("More").assertCountEquals(2)
      onNodeWithText("payment").performClick()
      onNodeWithText("ledger").performClick()
      onNodeWithContentDescription("Stop").performClick()
      onNodeWithContentDescription("Refresh").performClick()
      assertEquals(
        listOf(
          "start ${Termux.HOME}/work/payment",
          "join ${Termux.HOME}/work/ledger",
          "stop",
          "refresh",
        ),
        done,
      )
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * Open projects come first and only once. One that was never saved can't be removed, a backend
   * without a project shows its port, and projects of the same name show their paths.
   */
  @Test
  fun openProjectsComeFirst() {
    val items =
      termuxProjectItems(
        state.copy(
          discovered = listOf(open("work/ledger"), open(null)),
          history = listOf(saved("work/payment"), saved("old/payment"), saved("work/ledger")),
        ),
        "",
        actions,
      )
    assertEquals(
      listOf(
        "ledger",
        "port 5990",
        "${Termux.HOME}/work/payment",
        "${Termux.HOME}/old/payment",
      ),
      items.map { it.name },
    )
    assertEquals(listOf(true, true, false, false), items.map { it.running })
    assertEquals(listOf(false, true, false, false), items.map { it.onRemove == null })
    assertEquals(
      listOf("~/old/payment"),
      termuxProjectItems(state.copy(history = listOf(saved("old/payment"))), "old", actions).map {
        it.location
      },
    )
  }
}
