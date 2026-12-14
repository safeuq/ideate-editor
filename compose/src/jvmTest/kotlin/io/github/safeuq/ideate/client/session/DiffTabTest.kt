package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeControlWithConstraints
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeGridBagLayoutPanel
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.BeDiffContentPanel
import com.jetbrains.rd.ide.model.BeSideBySideDiffViewer
import com.jetbrains.rd.ide.model.DiffExtensionData
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.diffGrid
import io.github.safeuq.ideate.client.testing.diffGridItems
import io.github.safeuq.ideate.client.testing.showDiffTab
import io.github.safeuq.ideate.client.testing.sideBySideViewer
import io.github.safeuq.ideate.client.testing.unifiedViewer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DiffTabTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun control(name: String, index: Int, project: RdProjectId) =
    KernelAwareTextControlId(
      "diff-$name",
      RdDocumentIdWithFileId(RdFileIdOld("file", "Main.java ($name)")),
      index,
      TextControlLocation.EditorTab,
      "c",
      project,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/209
   *
   * Switching an open diff tab from side by side to Unified sets a new list on the grid's `items`;
   * the tab must read its viewer again and show the one Unified pane.
   */
  @Test
  fun switchingToUnifiedRedrawsTheTab() {
    lateinit var grid: BeGrid
    lateinit var unified: KernelAwareTextControlId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      val project = solution.projectId
      unified = control("unified", 2, project)
      grid = diffGrid(sideBySideViewer(control("left", 0, project), control("right", 1, project)))
      val fileId = RdFileIdOld("diff", "Main.java")
      protocol.showDiffTab(RdFileEditorCompositeId(fileId, "c", 5, project), grid)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    assertEquals(2, session.state.value.diffs.values.single().sides.size, "side by side panes")
    fakeBackend.backend { grid.items.set(diffGridItems(unifiedViewer(unified))) }
    fakeBackend.settle()
    assertEquals(
      listOf(embeddedEditorKey(unified)),
      session.state.value.diffs.values.single().sides.map { it.key },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/205
   *
   * The diff tab shows the backend's diff toolbar: the Lux panel of the `BeneluxView` above the
   * panes becomes the tab's toolbar.
   */
  @Test
  fun theDiffTabTakesTheBackendsToolbar() {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      val project = solution.projectId
      protocol.addLuxPanel(4)
      val viewer = sideBySideViewer(control("left", 0, project), control("right", 1, project))
      val fileId = RdFileIdOld("diff", "Main.java")
      protocol.showDiffTab(
        RdFileEditorCompositeId(fileId, "c", 5, project),
        diffGrid(BeneluxView(4), viewer),
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    assertEquals(4, session.state.value.diffs.values.single().toolbar?.id, "toolbar Lux id")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/204
   *
   * The Git log diff's left pane title (revision and path) sits in a `BeGridBagLayoutPanel`; the
   * pane must show it instead of an empty title.
   */
  @Test
  fun aPaneTitleInsideAGridBagPanelIsShown() {
    val project = RdProjectId("p-demo")
    fun pane(title: String) =
      BeDiffContentPanel(
        title =
          BeGridBagLayoutPanel().apply {
            items.set(
              listOf(BeControlWithConstraints("", BeLabel(false).apply { text.set(title) })),
            )
          },
        content = BeLabel(false),
        topBreadcrumbs = BeLabel(false),
        bottomBreadcrumbs = BeLabel(false),
      )
    val viewer =
      BeSideBySideDiffViewer(
        diffGrid(pane("a1b2c3 Main.java"), pane("Main.java")),
        control("left", 0, project),
        ActionReferenceModel("Diff.Left"),
        control("right", 1, project),
        ActionReferenceModel("Diff.Right"),
        DiffExtensionData("", emptyList(), emptyList()),
      )
    val diff = DiffViewerTree.read(viewer) {}
    assertEquals(listOf("a1b2c3 Main.java", "Main.java"), diff.sides.map { it.title })
  }
}
