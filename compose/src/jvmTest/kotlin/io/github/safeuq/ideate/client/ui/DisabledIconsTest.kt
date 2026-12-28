package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ActionItemRow
import io.github.safeuq.ideate.client.session.ActionPlace
import io.github.safeuq.ideate.client.session.ActionRow
import io.github.safeuq.ideate.client.session.ExecutorStatus
import io.github.safeuq.ideate.client.session.FindInFilesOpen
import io.github.safeuq.ideate.client.session.KeymapTreeRow
import io.github.safeuq.ideate.client.session.RunToolbarButton
import io.github.safeuq.ideate.client.session.SearchBackend
import io.github.safeuq.ideate.client.session.SearchEverywhere
import io.github.safeuq.ideate.client.session.SearchPopup
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.assertIconIs
import io.github.safeuq.ideate.client.testing.onlyIcon
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.Menu
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.keymap.KeymapSchemes
import io.github.safeuq.ideate.client.ui.terminal.EditorKeyBar
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.lang.reflect.Proxy
import kotlin.test.Test

/** Disabled icons outside `IconButton`; the colours are JetBrains Client's in the dark theme. */
class DisabledIconsTest {
  private fun check(
    icon: String,
    gray: Color = Color(0xFF5A5A5A),
    content: @Composable () -> Unit,
  ) =
    showUi(
      900,
      800,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalIcons provides onlyIcon(icon),
          content = content,
        )
      },
    ) {
      assertIconIs(gray)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1083
   *
   * The main toolbar has a gray of its own (`HeaderToolbarButtonLook.getDisabledIcon`); Run was a
   * paler green.
   */
  @Test
  fun aDisabledRunButtonIsGray() =
    check("run/run", Color(0xFF56575A)) {
      Box(Modifier.background(Color(0xFF26282C))) {
        MainToolbar(
          "demo",
          null,
          true,
          runButtons =
            listOf(
              RunToolbarButton(
                "Run",
                "Run",
                null,
                "expui/run/run.svg",
                enabled = false,
                executorStatus = ExecutorStatus.NORMAL,
              ),
            ),
        )
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1083
   *
   * The second row, as the first is selected and keeps its colours.
   */
  @Test
  fun aDisabledActionInSearchEverywhereHasAGrayIcon() {
    fun action(name: String, icon: String?) =
      ActionItemRow(ActionRow(name, name, null, icon, null, null, enabled = false))
    val rows = listOf(action("First", null), action("Resume Program", "resume.svg"))
    val backend =
      Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SearchBackend::class.java)) { _, _, _ ->
        null
      } as SearchBackend
    val search = SearchEverywhere(backend, log = {}) {}
    val popup = SearchPopup(SearchTab.ACTIONS, query = "r", rows = rows)
    check("resume") { SearchEverywherePopup(popup, search, 46.dp, 500.dp, {}, SearchHistory()) }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1083 */
  @Test
  fun theArrowOfADisabledFileMaskIsGray() =
    FakeBackend().use { fakeBackend ->
      fakeBackend.backend { it.addSolution(1, "/home/demo") }
      fakeBackend.settle()
      val session = fakeBackend.session("/home/demo")
      fakeBackend.settle()
      check("chevronDown") {
        FindInFilesPopup(FindInFilesOpen("", false), session, null, 0.dp, 800.dp) {}
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1083
   *
   * The small arrow over Edit Shortcut's pencil, while no action is selected.
   */
  @Test
  fun theArrowOfKeymapsDisabledPencilIsGray() =
    check("dropdown") {
      KeymapPage(
        KeymapSchemes(),
        loadKey = Unit,
        treeOf = { listOf(KeymapTreeRow.Group("Main Menu", null, emptyList())) },
        iconPath = { null },
        placeOf = { ActionPlace("The $it", "Main Menu") },
      )
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1083 */
  @Test
  fun undoIsGrayInTheKeyBarWhileThereIsNothingToUndo() =
    check("undo") { EditorKeyBar(canUndo = false, canRedo = true, {}, {}) }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1111 */
  @Test
  fun aDisabledMenuRowHasAGrayIcon() =
    check("toolWindowRun") {
      Menu(
        {
          listOf(MenuItem("Run", enabled = false, iconPath = "expui/toolwindow/toolWindowRun.svg"))
        },
      ) {}
    }
}
