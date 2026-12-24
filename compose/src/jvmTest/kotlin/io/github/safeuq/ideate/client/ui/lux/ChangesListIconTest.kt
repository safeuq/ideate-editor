package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.changes.ChangeListGroup
import io.github.safeuq.ideate.client.session.changes.ChangedFile
import io.github.safeuq.ideate.client.session.changes.ChangesView
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonObject

class ChangesListIconTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/641
   *
   * A row of the changes list shows the file's icon when the backend sends it after the row.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aRowTakesTheIconThatComesAfterIt() {
    val none = JsonObject(emptyMap())
    val file = ChangedFile("/p/Main.java", "MODIFIED", none, none)
    val view = ChangesView(lists = listOf(ChangeListGroup("1", "Changes", true, listOf(file))))
    var state by mutableStateOf(SessionState())
    var tree = ProjectTree()
    fun icons() = tree.nodes.values.single { it.path == file.path }.iconPaths
    showUi(100, 100, { tree = changesListTree(view, state) }) {
      assertEquals(listOf("expui/fileTypes/java.svg"), icons())
      state = state.copy(tabIcons = mapOf(file.path to "expui/nodes/class.svg"))
      waitForIdle()
      assertEquals(listOf("expui/nodes/class.svg"), icons())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/711
   *
   * A deleted file has no icon on the backend: its row shows the one of its file type.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aDeletedFileShowsTheIconOfItsType() {
    val none = JsonObject(emptyMap())
    val files =
      listOf("Gone.java", "gone.xml", "gone.zig", "GONE").map {
        ChangedFile("/p/$it", "DELETED", none, none)
      }
    val view = ChangesView(lists = listOf(ChangeListGroup("1", "Changes", true, files)))
    val state =
      SessionState(
        tabIcons =
          mapOf(
            "/p/Shape.java" to "expui/nodes/interface.svg",
            "/p/pom.xml" to "expui/fileTypes/xml.svg",
          ),
      )
    var tree = ProjectTree()
    showUi(100, 100, { tree = changesListTree(view, state) }) {
      assertEquals(
        listOf("java", "xml", "text", "text").map { "expui/fileTypes/$it.svg" },
        files.map { file -> tree.nodes.values.single { it.path == file.path }.iconPaths.single() },
      )
    }
  }
}
