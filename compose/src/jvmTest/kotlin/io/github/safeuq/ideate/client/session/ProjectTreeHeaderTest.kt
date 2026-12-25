package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.SettingChangeModel
import com.jetbrains.rd.ide.model.settingsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Project header's buttons and options, as IntelliJ's. */
class ProjectTreeHeaderTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/67
   *
   * Expand Selected opens the selected row and every folder under it, also the folders that arrive
   * only after their parent's `expand`; Collapse All closes them all.
   */
  @Test
  fun expandSelectedOpensFoldersAsTheyArrive() {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      addProjectPane(
        solution,
        rows = mapOf(1 to projectRow(null, "demo", true)),
        children =
          mapOf(
            1 to mapOf(2 to projectRow(1, "src", true)),
            2 to mapOf(3 to projectRow(2, "main", true)),
            3 to mapOf(4 to projectRow(3, "A.java", false)),
          ),
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.select(2)
    session.expandSelected()
    fakeBackend.settle()
    assertEquals(setOf(1, 2, 3), session.state.value.tree.expanded)
    session.collapseProjectTree()
    fakeBackend.settle()
    assertEquals(emptySet(), session.state.value.tree.expanded)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * `ProjectViewImpl.MyAutoScrollFromSourceHandler`: with Always Select Opened File on, the tree
   * selects the chosen editor's file, but not while the tree itself has the focus.
   */
  @Test
  fun projectFollowsTheChosenEditorWhenTheOptionIsOn() {
    val asked = CopyOnWriteArrayList<String>()
    val a = "/home/demo/A.java"
    val b = "/home/demo/B.java"
    lateinit var projectId: RdProjectId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      val rows =
        mapOf(
          1 to projectRow(null, "demo", true),
          2 to projectRow(1, "A.java", false),
          3 to projectRow(1, "B.java", false),
        )
      addProjectPane(solution, rows).expandByPath.set { path ->
        asked += path
        if (path.endsWith("A.java")) 2 else 3
      }
      projectId = solution.projectId
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    listOf(a, b).forEachIndexed { index, path ->
      fakeBackend.backend { protocol ->
        val composite = protocol.answerFileOpen(projectId, path, index + 1, index + 1)
        protocol.addComposite(composite.fileId, composite)
        protocol.openDocument(projectId, path, "class A {}", fileId = composite.fileId)
        protocol.setCompositeEditor(composite, index + 1)
      }
      fakeBackend.settle()
    }
    assertEquals(setOf(a, b), session.state.value.editors.map { it.path }.toSet())
    fun selected(): Int? {
      // The request goes out after `FOLLOW_DELAY_MS`.
      Thread.sleep(250)
      fakeBackend.settle()
      return session.state.value.tree.selected
    }
    session.selectEditor(a)
    assertEquals(null, selected())
    assertEquals(emptyList(), asked, "nothing is asked while the option is off")
    session.setAlwaysSelectOpenedFile(true)
    assertEquals(2, selected())
    session.selectEditor(b)
    session.selectEditor(a)
    session.selectEditor(b)
    assertEquals(3, selected())
    assertEquals(2, asked.size, "quick changes ask once: $asked")
    session.paneFocused(FocusedPane.PROJECT)
    session.selectEditor(a)
    assertEquals(3, selected(), "the tree has the focus")
    session.paneFocused(FocusedPane.EDITOR)
    assertEquals(2, selected(), "the editor has it again")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * The project's IntelliJ keeps the option: it sends the value once the project is ready on this
   * side, and gets every change. No value means off, IntelliJ's default.
   */
  @Test
  fun alwaysSelectOpenedFileIsKeptByTheBackend() {
    val received = CopyOnWriteArrayList<String?>()
    val key = "ProjectViewState.autoscrollFromSource"
    fakeBackend.backend { protocol ->
      val projectId = protocol.addSolution(1, "/home/demo").projectId
      val settings = protocol.settingsModel
      settings.projectIsReady.advise(protocol.lifetime) { event ->
        if (event.newValueOpt == true && event.key == projectId)
          settings.settingsChanges.fire(
            SettingChangeModel(projectId, key, "com.intellij", "ProjectViewState", cborOf("true")),
          )
      }
      settings.settingsChanges.advise(protocol.lifetime) { change ->
        if (change.projectId == projectId && change.key == key)
          received += change.value?.let(::cborText)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    assertEquals(true, session.state.value.alwaysSelectOpenedFile, "the backend's value")
    received.clear()
    session.setAlwaysSelectOpenedFile(false)
    session.setAlwaysSelectOpenedFile(true)
    fakeBackend.settle()
    assertEquals(listOf(null, "true"), received.toList())
    assertEquals(true, session.state.value.alwaysSelectOpenedFile)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * `true` as measured on the wire.
   */
  @Test
  fun aSettingsValueIsACborText() {
    assertEquals("6474727565", cborOf("true").toHexString())
    assertEquals("true", cborText(cborOf("true")))
    assertEquals(null, cborText(byteArrayOf(0x64, 0x74)), "cut off")
    assertEquals(null, cborText(byteArrayOf()))
  }
}
