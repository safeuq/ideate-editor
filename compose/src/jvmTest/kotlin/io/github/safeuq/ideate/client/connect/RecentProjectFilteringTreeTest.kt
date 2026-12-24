package io.github.safeuq.ideate.client.connect

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.ssh.RecentProject
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The desktop's This device page: IntelliJ's list of recent projects. */
@OptIn(ExperimentalTestApi::class)
class RecentProjectFilteringTreeTest {
  private val opened = mutableListOf<String>()
  private val actions = sshActions(openProject = { _, project -> opened += project.projectPath })

  private fun project(name: String, running: Boolean = false) =
    RecentProject("/Users/me/work/$name", "/ide", 1000, running)

  private var local by
    mutableStateOf(
      SshHostView(
        localEntry,
        SshHostView.Phase.READY,
        projects = listOf(project("payment"), project("ledger", running = true), project("notes")),
        home = "/Users/me",
      ),
    )
  private var details by
    mutableStateOf(mapOf("/Users/me/work/payment" to ProjectDetails(branch = "feature/payouts")))

  @AfterTest fun backToDark() = LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)

  private fun page(width: Int = 500, height: Int = 600, check: ComposeUiTest.() -> Unit) =
    showUi(
      width,
      height,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          androidx.compose.foundation.layout.Column {
            LocalPage(local, details, actions, ConnectStyles(testFonts, false))
          }
        }
      },
      check,
    )

  private fun ComposeUiTest.row() = onNode(isSelected()).getBoundsInRoot()

  /** A row's texts are one node with the row for screen readers; this finds the text itself. */
  private fun ComposeUiTest.boundsOfText(text: String) =
    onNodeWithText(text, useUnmergedTree = true).getBoundsInRoot()

  private fun ComposeUiTest.press(key: Key) =
    onNode(hasSetTextAction()).performKeyInput { pressKey(key) }

  /** Which project is selected, by its place: the row whose name is inside the selected one. */
  private fun ComposeUiTest.selectedName(vararg names: String): String? {
    val selected = onAllNodes(isSelected()).fetchSemanticsNodes().singleOrNull() ?: return null
    return names.single {
      onNodeWithText(it).fetchSemanticsNode().boundsInRoot.center in selected.boundsInRoot
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * Sizes as measured on IntelliJ IDEA 263.7307.200: 72 high with a branch and 52 without, the name
   * 42 right of the selection's edge, the path 21 and the branch 40 below it.
   */
  @Test
  fun aRowIsAsHighAsItsLines() = page {
    val row = row()
    val name = boundsOfText("payment")
    assertEquals(72.dp, row.height)
    assertEquals(500.dp - 8.dp - 12.dp, row.width)
    assertEquals(42.dp, name.left - row.left)
    assertEquals(8.dp, name.top - row.top)
    assertEquals(21.dp, boundsOfText("~/work/payment").top - name.top)
    assertEquals(62.dp, boundsOfText("feature/payouts").left - row.left)
    press(Key.DirectionDown)
    assertEquals(52.dp, row().height)
    assertEquals(4.dp, boundsOfText("Running").left - boundsOfText("ledger").right)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * The mouse and the keys move one selection. Off the list nothing is selected; Down goes on from
   * the top then. Enter opens the selected project, a click any place of a row its project.
   */
  @Test
  fun mouseAndKeysMoveOneSelection() = page {
    val names = arrayOf("payment", "ledger", "notes")
    assertEquals("payment", selectedName(*names))
    onNodeWithText("notes").performMouseInput { moveTo(center) }
    waitForIdle()
    assertEquals("notes", selectedName(*names))
    press(Key.DirectionUp)
    assertEquals("ledger", selectedName(*names))
    press(Key.Enter)
    assertEquals(listOf("/Users/me/work/ledger"), opened)
    onRoot().performMouseInput { moveTo(Offset(5f, 5f)) }
    waitForIdle()
    assertEquals(null, selectedName(*names))
    press(Key.DirectionDown)
    assertEquals("payment", selectedName(*names))
    onNodeWithText("~/work/notes").performClick()
    assertEquals("/Users/me/work/notes", opened.last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * The mouse going straight from one row to another selects the new one, in both directions: the
   * row it leaves doesn't take the selection back.
   */
  @Test
  fun theMouseGoesFromRowToRow() = page {
    val names = arrayOf("payment", "ledger", "notes")
    for (name in listOf("payment", "notes", "ledger", "payment")) {
      onNodeWithText(name).performMouseInput { moveTo(center) }
      waitForIdle()
      assertEquals(name, selectedName(*names))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * A project that comes in at the top gets the selection, unless the user has moved it.
   */
  @Test
  fun theFirstRowIsSelectedUntilTheUserMovesIt() = page {
    fun comesFirst(name: String) {
      local = local.copy(projects = listOf(project(name)) + local.projects)
      waitForIdle()
    }
    comesFirst("gateway")
    assertEquals("gateway", selectedName("gateway", "payment", "ledger"))
    press(Key.DirectionDown)
    comesFirst("reports")
    assertEquals("payment", selectedName("reports", "gateway", "payment", "ledger"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * Search looks in the name and the path below the home folder, not in the branch and not in the
   * home folder's own path. The first match is selected, so Enter opens it.
   */
  @Test
  fun searchLooksInNameAndPath() = page {
    val field = onNode(hasSetTextAction())
    field.performTextInput("note")
    waitForIdle()
    onAllNodesWithText("payment").assertCountEquals(0)
    press(Key.Enter)
    assertEquals(listOf("/Users/me/work/notes"), opened)
    field.performTextInput(" nowhere")
    waitForIdle()
    onNodeWithText("No projects").assertIsDisplayed()
    fun found(search: String) = recentProjectItems(local, details, search, actions).map { it.name }
    assertEquals(listOf("payment"), found("payment"))
    assertEquals(3, found("work").size)
    assertEquals(emptyList(), found("payouts"))
    assertEquals(emptyList(), found("Users"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * The buttons are on the selected row only: Stop for a running project, More for each. More's
   * menu stays when the mouse leaves the row to reach it.
   */
  @Test
  fun buttonsAreOnTheSelectedRow() = page {
    onAllNodesWithContentDescription("More").assertCountEquals(1)
    onAllNodesWithContentDescription("Stop").assertCountEquals(0)
    onNodeWithText("ledger").performMouseInput { moveTo(center) }
    waitForIdle()
    val row = row()
    val more = onNodeWithContentDescription("More").getBoundsInRoot()
    val stop = onNodeWithContentDescription("Stop").getBoundsInRoot()
    assertEquals(12.dp, row.right - more.right)
    assertEquals(22.dp, more.height)
    assertEquals(26.dp, more.left - stop.left)
    onNodeWithContentDescription("More").performClick()
    // The menu is a window of its own, the second root.
    onAllNodes(isRoot()).onFirst().performMouseInput { moveTo(Offset(5f, 5f)) }
    waitForIdle()
    onNodeWithText("Remove from Recent Projects").assertIsDisplayed()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * Long names are cut off inside the row, and "Running" keeps its place.
   */
  @Test
  fun longTextIsCutOff() {
    val long = "a-very-long-project-name-" + "x".repeat(80)
    local = local.copy(projects = listOf(project(long, running = true)))
    page(width = 300) {
      val row = row()
      assertTrue(boundsOfText(long).right < boundsOfText("Running").left)
      assertTrue(boundsOfText("Running").right < row.right)
      assertTrue(boundsOfText("~/work/$long").right < row.right)
      assertEquals(52.dp, row.height)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * The name: what the IDE keeps, else the project's own, else its folder's. Two projects of the
   * same name show their paths, and a display name hides the branch.
   */
  @Test
  fun namesAsInIntelliJ() {
    val items =
      recentProjectItems(
        local.copy(
          projects =
            listOf(
              project("payment").copy(displayName = "Payments"),
              project("ledger"),
              project("old/notes"),
              project("notes"),
            ),
        ),
        details + ("/Users/me/work/ledger" to ProjectDetails(name = "General Ledger")),
        "",
        actions,
      )
    assertEquals(
      listOf("Payments", "General Ledger", "/Users/me/work/old/notes", "/Users/me/work/notes"),
      items.map { it.name },
    )
    assertEquals(null, items.first().branch)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * This computer's line shows only while there is something to say, and grey rows open nothing.
   */
  @Test
  fun theHostsLineShowsOnlyWithAnError() = page {
    onAllNodesWithText(THIS_DEVICE).assertCountEquals(0)
    local = local.copy(phase = SshHostView.Phase.UNREACHABLE, error = "sh failed")
    waitForIdle()
    onNodeWithText("Host unreachable").assertIsDisplayed()
    onNodeWithText("payment").performClick()
    press(Key.Enter)
    assertEquals(emptyList(), opened)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * Every theme has the list's colours (Darcula has no `Table.lightSelectionBackground`).
   */
  @Test
  fun everyThemeHasTheColours() = page {
    for (theme in LafManager.themes) {
      LafManager.setCurrentLookAndFeel(theme)
      waitForIdle()
      onNodeWithText("payment").assertIsDisplayed()
    }
  }
}
