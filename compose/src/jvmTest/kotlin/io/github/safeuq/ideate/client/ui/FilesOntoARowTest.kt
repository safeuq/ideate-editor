package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import com.jetbrains.codeWithMe.model.DndEmptyResult
import com.jetbrains.codeWithMe.model.DndFileFromClientFsToBackend
import io.github.safeuq.ideate.client.session.ClientSession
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
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Files from the system's file manager over Project's rows, in the whole screen (issue 938). */
@OptIn(ExperimentalTestApi::class)
class FilesOntoARowTest {
  private val fakeBackend = FakeBackend()
  private lateinit var session: ClientSession
  private val drops = CopyOnWriteArrayList<DndFileFromClientFsToBackend>()
  private lateinit var tree: FileDropTarget

  @AfterTest fun close() = fakeBackend.close()

  private fun screen(dndEnabled: Boolean = true, check: ComposeUiTest.() -> Unit) {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val solution = protocol.addSolution(1, "/home/demo")
      val rows = mapOf(1 to projectRow(null, "demo", true), 2 to projectRow(1, "docs", true))
      addProjectPane(solution, rows, dndEnabled = dndEnabled).dnd.set { action ->
        drops += action as DndFileFromClientFsToBackend
        DndEmptyResult()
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
          LocalFileDrop provides
            {
              tree = it
              Modifier
            },
        ) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      check()
    }
  }

  private fun ComposeUiTest.row(name: String) =
    onAllNodesWithText(name).onFirst().fetchSemanticsNode().boundsInRoot.center

  /** The colour right of the row's text, where only its background is. */
  private fun ComposeUiTest.colourAt(row: Offset) =
    onAllNodes(isRoot()).onFirst().captureToImage().toPixelMap()[row.x.toInt() + 100, row.y.toInt()]

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * The row under the files is marked until they leave; it is the one the backend gets.
   */
  @Test
  fun filesGoToTheRowUnderThem() = screen {
    val row = row("docs")
    val plain = colourAt(row)
    tree.moved(row)
    waitForIdle()
    assertNotEquals(plain, colourAt(row))
    tree.left()
    waitForIdle()
    assertEquals(plain, colourAt(row))

    assertTrue(tree.dropped(row, listOf(File("a.txt"), File("b.txt"))))
    fakeBackend.settle()
    waitForIdle()
    assertEquals(2, drops.single().target)
    assertEquals(listOf("a.txt", "b.txt"), drops.single().remoteFiles.map { it.name })
    assertEquals(plain, colourAt(row))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * Below the last row nothing takes them.
   */
  @Test
  fun belowTheRowsNothingIsDropped() = screen {
    assertFalse(tree.dropped(row("docs") + Offset(0f, 300f), listOf(File("a.txt"))))
    fakeBackend.settle()
    assertTrue(drops.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * A backend that allows no drops in Project gets none.
   */
  @Test
  fun aTreeWithoutDropsTakesNoFiles() =
    screen(dndEnabled = false) {
      assertFalse(::tree.isInitialized)
    }
}
