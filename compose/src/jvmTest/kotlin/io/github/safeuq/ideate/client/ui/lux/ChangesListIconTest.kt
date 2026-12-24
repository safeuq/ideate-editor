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
      assertEquals(listOf("expui/fileTypes/text.svg"), icons())
      state = state.copy(tabIcons = mapOf(file.path to "expui/nodes/class.svg"))
      waitForIdle()
      assertEquals(listOf("expui/nodes/class.svg"), icons())
    }
  }
}
