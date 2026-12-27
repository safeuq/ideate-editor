package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performMouseInput
import com.jetbrains.codeWithMe.model.AbstractRdProjectViewDndAction
import com.jetbrains.codeWithMe.model.AbstractRdProjectViewDndResult
import com.jetbrains.codeWithMe.model.DndEmptyResult
import com.jetbrains.codeWithMe.model.DndFileFromBackendToClientFs
import com.jetbrains.codeWithMe.model.DndFileFromBackendToClientFsResult
import com.jetbrains.rd.ide.model.RemoteFileAddress
import com.jetbrains.rd.ide.model.SplitIde
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DownloadFolders
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Project's rows dragged out of the window: Ideate asks where to download them (issue 938). */
@OptIn(ExperimentalTestApi::class)
class RowsOutOfTheWindowTest {
  private val fakeBackend = FakeBackend()
  private lateinit var session: ClientSession
  private val drops = CopyOnWriteArrayList<AbstractRdProjectViewDndAction>()
  private val asked = mutableListOf<List<String>>()
  private var answer: AbstractRdProjectViewDndResult =
    DndFileFromBackendToClientFsResult(
      listOf(RemoteFileAddress("A.java", UUID.randomUUID(), SplitIde.Host)),
    )

  @BeforeTest
  fun allowDownloads() {
    // Never written to: nothing is fetched here.
    DownloadFolders.unfinished = File("unfinished")
  }

  @AfterTest
  fun close() {
    DownloadFolders.unfinished = null
    fakeBackend.close()
  }

  private fun screen(check: ComposeUiTest.() -> Unit) {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val solution = protocol.addSolution(1, "/home/demo")
      val rows = mapOf(1 to projectRow(null, "demo", true), 2 to projectRow(1, "A.java", false))
      addProjectPane(solution, rows, dndEnabled = true).dnd.set { action ->
        drops += action
        answer
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    showUi(
      1200,
      900,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDownloadChooser provides { names, _, _ -> asked += names },
        ) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      check()
    }
  }

  private fun ComposeUiTest.dragTo(place: Offset) {
    val row = onAllNodesWithText("A.java").onFirst().fetchSemanticsNode().boundsInRoot.center
    onAllNodes(isRoot()).onFirst().performMouseInput {
      moveTo(row)
      press()
      moveTo(row + Offset(10f, 0f))
      moveTo(place)
      release()
    }
    waitForIdle()
    fakeBackend.settle()
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * The backend gets the row once, and the files it names are asked about.
   */
  @Test
  fun aRowDroppedOutsideIsDownloaded() = screen {
    dragTo(Offset(-30f, 400f))
    val drop = drops.single() as DndFileFromBackendToClientFs
    assertEquals(listOf(2), drop.source)
    assertEquals(listOf("A.java"), asked.distinct().single())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * Over the window itself, here the empty room for the editors, nothing is downloaded.
   */
  @Test
  fun aRowDroppedInTheWindowIsNot() = screen {
    dragTo(Offset(900f, 400f))
    assertEquals(emptyList(), drops.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * The backend doesn't allow it, or only folders were dragged: no question.
   */
  @Test
  fun withoutFilesNothingIsAsked() = screen {
    answer = DndEmptyResult()
    dragTo(Offset(-30f, 400f))
    answer = DndFileFromBackendToClientFsResult(emptyList())
    dragTo(Offset(-30f, 400f))
    assertEquals(2, drops.size)
    assertEquals(emptyList(), asked)
  }
}
