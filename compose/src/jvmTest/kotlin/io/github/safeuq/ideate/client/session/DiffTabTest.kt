package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeControlWithConstraints
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeGridBagLayoutPanel
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeRichText
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.framework.impl.RdTask
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.BeDiffContentPanel
import com.jetbrains.rd.ide.model.BeDiffFilePathLabel
import com.jetbrains.rd.ide.model.BeSideBySideDiffViewer
import com.jetbrains.rd.ide.model.ChangeReason
import com.jetbrains.rd.ide.model.DiffExtensionData
import com.jetbrains.rd.ide.model.DiffRange
import com.jetbrains.rd.ide.model.DiffSide as DiffSideModel
import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.ImageIconModel
import com.jetbrains.rd.ide.model.ImageIconModelId
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdAbstractDocumentId
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateChange
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchWithMetadata
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.SideBySideDiffMapping
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addCodeVision
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addDiffMark
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addTextControl
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.diffGrid
import io.github.safeuq.ideate.client.testing.diffGridItems
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.resetDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showDiffTab
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.sideBySideViewer
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.testing.unifiedViewer
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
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
   * Bug: https://github.com/safeuq/ideate-editor/issues/937
   *
   * The backend closes the diff in front: it hears of the tab that is in front then.
   */
  @Test
  fun theNextTabIsSelectedWhenTheBackendClosesTheDiff() {
    val project = RdProjectId("p-demo")
    val composites =
      listOf(5, 6).map {
        RdFileEditorCompositeId(RdFileIdOld("diff", "Diff$it"), "c", it, project)
      }
    val selected = CopyOnWriteArrayList<Int?>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo").fileEditorsModel.selectionChanged.advise(
        protocol.lifetime,
      ) {
        selected += it.newEditorId?.compositeId?.index
      }
      composites.forEach {
        val sides = List(2) { side -> control("side$side", side, project) }
        protocol.showDiffTab(it, diffGrid(sideBySideViewer(sides[0], sides[1])))
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val (left, right) = session.state.value.editors.map { it.path }
    session.selectEditor(right)
    fakeBackend.settle()
    assertEquals(6, selected.last())
    fakeBackend.backend {
      it.solutionFor(project).fileEditorsModel.backendDeferredComposites.remove(composites[1])
    }
    fakeBackend.settle()
    assertEquals(left, session.state.value.selectedEditor)
    assertEquals(5, selected.last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/696
   *
   * A viewer with three sides (a file with a merge conflict) has no model, the backend paints it: a
   * second `BeneluxView` under the toolbar's. It goes when the next file has a viewer of its own.
   */
  @Test
  fun aViewerTheBackendPaintsIsShown() {
    lateinit var grid: BeGrid
    lateinit var viewer: BeControl
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      val project = solution.projectId
      protocol.addLuxPanel(4)
      protocol.addLuxPanel(5)
      viewer = sideBySideViewer(control("left", 0, project), control("right", 1, project))
      grid = diffGrid(BeneluxView(4), BeneluxView(5))
      val fileId = RdFileIdOld("diff", "Main.java")
      protocol.showDiffTab(RdFileEditorCompositeId(fileId, "c", 5, project), grid)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun diff() = session.state.value.diffs.values.single()
    assertEquals(listOf(4, 5), listOf(diff().toolbar?.id, diff().paintedViewer?.id))
    fakeBackend.backend { grid.items.set(diffGridItems(BeneluxView(4), viewer)) }
    fakeBackend.settle()
    assertEquals(listOf(4, null), listOf(diff().toolbar?.id, diff().paintedViewer?.id))
    assertEquals(2, diff().sides.size)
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/635
   *
   * The changes list's diff titles its left side with a lock, the revision and the path; the lock
   * and the path are told apart, as they have their own look.
   */
  @Test
  fun aPaneTitleHasItsLockAndItsPath() {
    val project = RdProjectId("p-demo")
    val lock =
      BeRichText(false).apply {
        icon.set(ImageIconModel(ImageIconModelId(1, "lock", "", ""), 16, 16, 0, null))
      }
    val path = BeDiffFilePathLabel("src/Main.java", "/home/demo/src/Main.java")
    val title =
      BeGridBagLayoutPanel().apply {
        items.set(
          listOf(lock, BeLabel(false).apply { text.set("a1b2c3") }, path).map {
            BeControlWithConstraints("", it)
          },
        )
      }
    val pane =
      BeDiffContentPanel(
        title = title,
        content = BeLabel(false),
        topBreadcrumbs = BeLabel(false),
        bottomBreadcrumbs = BeLabel(false),
      )
    val viewer =
      BeSideBySideDiffViewer(
        diffGrid(pane),
        control("left", 0, project),
        ActionReferenceModel("Diff.Left"),
        control("right", 1, project),
        ActionReferenceModel("Diff.Right"),
        DiffExtensionData("", emptyList(), emptyList()),
      )
    val side = DiffViewerTree.read(viewer, { "lock.svg" }) {}.sides.first()
    assertEquals(
      listOf("lock.svg", "a1b2c3  src/Main.java", "src/Main.java"),
      listOf(side.titleIcon, side.title, side.path),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/204
   *
   * A Git log diff side's markup is filled before its edit session exists. The session replays the
   * side's early full-text patch, which must not move the marks: each changed block stays where the
   * backend put it, not past the end of the text.
   */
  @Test
  fun marksMadeBeforeTheSidesSessionStayInPlace() {
    val text = "class Main {\n  int a;\n}\n"
    lateinit var left: KernelAwareTextControlId
    lateinit var right: KernelAwareTextControlId
    fakeBackend.backend { it.expectEditorSchemes() }
    val sides = listOf("left" to "/home/demo/Main.java (a1b2c3)", "right" to "/home/demo/Main.java")
    val documents = mutableMapOf<String, RdDocumentId>()
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      for ((name, path) in sides) documents[name] =
        protocol.openDocument(
          project,
          path,
          text,
          kind = TextControlLocation.Diff,
          controlName = "diff-$name",
          withMarkup = true,
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      documents.values.forEachIndexed { index, documentId ->
        protocol.addDiffMark(
          RdProjectId("p-demo"),
          documentId,
          text,
          id = index + 1L,
          start = 13,
          end = 22,
        )
      }
    }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      val project = RdProjectId("p-demo")
      fun control(name: String) =
        KernelAwareTextControlId(
          "diff-$name",
          documents.getValue(name),
          24,
          TextControlLocation.Diff,
          "c",
          project,
        )
      left = control("left")
      right = control("right")
      protocol.showDiffTab(
        RdFileEditorCompositeId(RdFileIdOld("diff", "Main.java"), "c", 5, project),
        diffGrid(sideBySideViewer(left, right)),
      )
    }
    fakeBackend.settle()
    for (side in listOf(left, right)) {
      val editor = session.state.value.embeddedEditors[embeddedEditorKey(side)]
      assertEquals(text, editor?.text, "${side.kernelEditorId} text")
      assertEquals(
        listOf(13 to 22),
        editor?.highlights?.map { it.start to it.end },
        side.kernelEditorId,
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/637
   *
   * Two diffs can show one file on their right side, e.g. the changes list's preview and Compare
   * with Same Repository Version. Both have its text, also after the first one closes.
   */
  @Test
  fun twoDiffsShowTheSameFile() {
    val text = "class Main {}\n"
    val project = RdProjectId("p-demo")
    lateinit var documentId: RdDocumentId
    fun side(name: String, index: Int) =
      KernelAwareTextControlId(name, documentId, index, TextControlLocation.Diff, "c", project)
    fun key(name: String) = "kernel:$name"
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      documentId =
        protocol.openDocument(
          project,
          "/home/demo/Main.java",
          text,
          kind = TextControlLocation.Diff,
          controlName = "first",
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun textOf(name: String) = session.state.value.embeddedEditors[key(name)]?.text
    fun show(name: String, index: Int, composite: Int) {
      fakeBackend.backend { protocol ->
        protocol.showDiffTab(
          RdFileEditorCompositeId(RdFileIdOld("diff", name), "c", composite, project),
          diffGrid(sideBySideViewer(control("left of $name", 0, project), side(name, index))),
        )
      }
      fakeBackend.settle()
    }
    show("first", 24, composite = 5)
    assertEquals(text, textOf("first"))
    fakeBackend.backend { protocol ->
      protocol.addTextControl(documentId, project, "second", TextControlLocation.Diff)
    }
    show("second", 25, composite = 6)
    assertEquals(text, textOf("second"), "the second diff's side")
    val edited = "class Main {\n}\n"
    fakeBackend.backend { it.resetDocument(documentId, edited) }
    fakeBackend.settle()
    assertEquals(listOf(edited, edited), listOf("first", "second").map(::textOf), "after an edit")
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.documents[documentId]!!
        .textControls
        .remove(side("first", 24))
    }
    fakeBackend.settle()
    assertEquals(null, textOf("first"), "closed")
    assertEquals(edited, textOf("second"), "after the first one closed")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/935
   *
   * A Unified diff shows the file, then the file opens (F4 in the Commit window): the backend sends
   * the tab's editor without the text, traced live. Ideate asks for it, else there is no tab.
   */
  @Test
  fun aTabWithoutItsTextAsksForIt() {
    val text = "class Main {}"
    val project = RdProjectId("p-demo")
    val fileId = RdFileIdOld("file", "A.java")
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.answerEditorStates(RdDocumentIdWithFileId(fileId), text)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { it.openDocument(project, "/A.java", text = null, fileId = fileId) }
    val deadline = System.nanoTime() + 5_000_000_000
    do {
      Thread.sleep(50)
      fakeBackend.settle()
    } while (session.state.value.editors.isEmpty() && System.nanoTime() < deadline)
    assertEquals(listOf(text), session.state.value.editors.map { it.text })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/649
   *
   * `no usages` and the author show in the file's tab only: `CodeVisionHost.isEditorApplicable`
   * takes main editors.
   */
  @Test
  fun aDiffSideShowsNoUsages() {
    val path = "/home/demo/Main.java"
    val text = "class Main {}"
    val project = RdProjectId("p-demo")
    val fileId = RdFileIdNew(7, 7, 0)
    lateinit var documentId: RdDocumentId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.addSolution(1, "/home/demo").isLoaded.set(true)
      composite = protocol.answerFileOpen(project, path, backendId = 7, index = 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", initialFile = path)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.sendEditorSchemes()
      documentId =
        protocol.openDocument(
          project,
          path,
          text,
          fileId = fileId,
          withCaret = true,
          withMarkup = true,
        )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    fakeBackend.backend { it.addCodeVision(documentId, text, 1, 0..4, "no usages") }
    fakeBackend.settle()
    // Highlights are published a little later than they come (`MARKUP_DELAY_MS`).
    Thread.sleep(300)
    fakeBackend.settle()
    val side =
      KernelAwareTextControlId("right", documentId, 25, TextControlLocation.Diff, "c", project)
    fakeBackend.backend { protocol ->
      protocol.addTextControl(documentId, project, "right", TextControlLocation.Diff)
      protocol.showDiffTab(
        RdFileEditorCompositeId(RdFileIdOld("diff", "d"), "c", 5, project),
        diffGrid(sideBySideViewer(control("left", 0, project), side)),
      )
    }
    fakeBackend.settle()
    fun visions(file: EditorFile) = file.highlights.mapNotNull { it.codeVision?.text }
    assertEquals(
      listOf("no usages"),
      visions(session.state.value.editors.first { it.path == path }),
    )
    val inSide = session.state.value.embeddedEditors.getValue("kernel:right")
    assertEquals(listOf(text, emptyList<String>()), listOf(inSide.text, visions(inSide)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/651
   *
   * The toolbar's next difference moves the caret of the diff's own text control. A second diff of
   * the same file follows its own.
   */
  @Test
  fun aSecondDiffFollowsItsOwnCaret() {
    val project = RdProjectId("p-demo")
    lateinit var documentId: RdDocumentId
    fun side(name: String) =
      KernelAwareTextControlId(name, documentId, 0, TextControlLocation.Diff, "c", project)
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      documentId =
        protocol.openDocument(
          project,
          "/home/demo/Main.java",
          "class Main {}\n",
          kind = TextControlLocation.Diff,
          controlName = "first",
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.addTextControl(documentId, project, "second", TextControlLocation.Diff)
      for ((name, index) in listOf("first" to 24, "second" to 25)) {
        val side =
          KernelAwareTextControlId(name, documentId, index, TextControlLocation.Diff, "c", project)
        protocol.showDiffTab(
          RdFileEditorCompositeId(RdFileIdOld("diff", name), "c", index, project),
          diffGrid(sideBySideViewer(control("left of $name", 0, project), side)),
        )
      }
    }
    fakeBackend.settle()
    fun shown(name: String) =
      session.state.value.embeddedEditors.getValue("kernel:$name").let {
        it.caret to it.caretToShow
      }
    val before = shown("second")
    fakeBackend.backend { it.moveCaret(documentId, project, "second", 25, 6) }
    fakeBackend.settle()
    assertEquals(6 to before.second + 1, shown("second"))
    assertEquals(0, shown("first").first)
  }

  private fun IProtocol.moveCaret(
    documentId: RdDocumentId,
    project: RdProjectId,
    name: String,
    index: Int,
    offset: Int,
  ) {
    val side =
      KernelAwareTextControlId(name, documentId, index, TextControlLocation.Diff, "c", project)
    val id = RdCaretId(true, 1)
    val position = DocOffsetAndVirtualModel(offset, 0, false)
    val caret = RdCaret(id, position, RdSelection(position, position))
    val state = RdCaretState(id, listOf(caret), RdDocumentVersion(1, 0))
    val patch =
      RdPatch(
        listOf(RdCaretStateChange(state, state, side)),
        emptyList(),
        emptyList(),
        emptyList(),
      )
    documentsOperationModel.requestResponseModel.backendPatches.fire(
      RdPatchWithMetadata(patch, ChangeReason.INIT, "", 0),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/649
   *
   * The side with the current version takes typing at its own caret, and the file's tab shows it at
   * once with its caret kept. After the diff, typing goes on at the tab's caret.
   */
  @Test
  fun typingInADiffSideKeepsTheTabsCaret() {
    val path = "/home/demo/Main.java"
    val project = RdProjectId("p-demo")
    val fileId = RdFileIdNew(7, 7, 0)
    lateinit var documentId: RdDocumentId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo").isLoaded.set(true)
      composite = protocol.answerFileOpen(project, path, backendId = 7, index = 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", initialFile = path)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      documentId =
        protocol.openDocument(project, path, "class Main {}", fileId = fileId, withCaret = true)
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    val side =
      KernelAwareTextControlId("right", documentId, 25, TextControlLocation.Diff, "c", project)
    fun setReadonly(isReadonly: Boolean) {
      fakeBackend.backend { protocol ->
        protocol.documentsOperationModel.documents[documentId]!!
          .textControls[side]!!
          .isReadonly
          .set(isReadonly)
      }
      fakeBackend.settle()
    }
    fakeBackend.backend { protocol ->
      protocol.addTextControl(documentId, project, "right", TextControlLocation.Diff)
      protocol.showDiffTab(
        RdFileEditorCompositeId(RdFileIdOld("diff", "d"), "c", 5, project),
        diffGrid(sideBySideViewer(control("left", 0, project), side)),
      )
    }
    fakeBackend.settle()
    fakeBackend.backend { it.moveCaret(documentId, project, "right", 25, 6) }
    fakeBackend.settle()
    fun inSide() = session.state.value.embeddedEditors.getValue("kernel:right")
    fun inTab() = session.state.value.editors.first { it.path == path }
    assertEquals(false, inSide().editable, "until the backend says so")
    setReadonly(false)
    assertEquals(true, inSide().editable)

    session.focusEmbedded("kernel:right")
    session.type('x')
    fakeBackend.settle()
    assertEquals(listOf("class xMain {}", "class xMain {}"), listOf(inSide().text, inTab().text))
    assertEquals(listOf(7, 0), listOf(inSide().caret, inTab().caret))
    assertEquals("kernel:right", session.completionEditor("right")?.first)

    session.focusEmbedded(null)
    session.type('y')
    fakeBackend.settle()
    assertEquals(listOf("yclass xMain {}", "yclass xMain {}"), listOf(inSide().text, inTab().text))
    assertEquals(listOf(8, 1), listOf(inSide().caret, inTab().caret))
    // A lost connection keeps the side's letters like the tab's: once, in the file's order.
    var unconfirmed: List<UnconfirmedFile>? = null
    fakeBackend.connection.askUnconfirmedEdits { unconfirmed = it }
    fakeBackend.settle()
    val kept = checkNotNull(unconfirmed).single()
    assertEquals(listOf(path, "yclass xMain {}"), listOf(kept.path, kept.result))

    // The side goes on without the tab.
    session.closeEditor(path)
    fakeBackend.settle()
    assertEquals(emptyList(), session.state.value.editors.filter { it.path == path })
    session.focusEmbedded("kernel:right")
    session.type('z')
    fakeBackend.settle()
    assertEquals(listOf("yclass xzMain {}", 9), listOf(inSide().text, inSide().caret))
    setReadonly(true)
    assertEquals(false, inSide().editable)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/651
   *
   * The toolbar's next difference starts at the caret of the viewer's active side: the one that has
   * the focus here.
   */
  @Test
  fun theFocusedSideIsTheActiveOne() {
    val project = RdProjectId("p-demo")
    val left = control("left", 0, project)
    val right = control("right", 1, project)
    val viewer = sideBySideViewer(left, right)
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.showDiffTab(
        RdFileEditorCompositeId(RdFileIdOld("diff", "d"), "c", 5, project),
        diffGrid(viewer),
      )
    }
    fakeBackend.settle()
    for ((side, active) in listOf(right to DiffSideModel.RIGHT, left to DiffSideModel.LEFT)) {
      session.diffSideFocused(embeddedEditorKey(side))
      fakeBackend.settle()
      assertEquals(active, viewer.activeSide.valueOrNull)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/645
   *
   * The diff comes before its file has a path here. Once the file has a tab, the side shows that
   * tab's text, so it must follow from `document-7` to the real path.
   */
  @Test
  fun theSideFollowsItsFileIntoATab() {
    val path = "/home/demo/Main.java"
    val project = RdProjectId("p-demo")
    val fileId = RdFileIdNew(7, 7, 0)
    val documentId = RdDocumentIdWithFileId(fileId)
    val side =
      KernelAwareTextControlId("right", documentId, 24, TextControlLocation.Diff, "c", project)
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.answerFileOpen(project, path, backendId = 7, index = 1)
      protocol.openDocument(
        project,
        path,
        "class Main {}",
        kind = TextControlLocation.Diff,
        fileId = fileId,
        controlName = "right",
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.showDiffTab(
        RdFileEditorCompositeId(RdFileIdOld("diff", "d"), "c", 5, project),
        diffGrid(sideBySideViewer(control("left", 0, project), side)),
      )
    }
    fakeBackend.settle()
    fun sideFile() = session.state.value.embeddedEditors["kernel:right"]?.path
    assertEquals("document-7", sideFile())
    session.open(path)
    fakeBackend.settle()
    assertEquals(path, sideFile())
  }

  /** A diff whose right side is a file without a tab. */
  private fun sessionWithUntabbedSide(
    shown: (BeSideBySideDiffViewer) -> Unit = {},
  ): ClientSession {
    val project = RdProjectId("p-demo")
    val fileId = RdFileIdNew(7, 7, 0)
    val documentId = RdDocumentIdWithFileId(fileId)
    val side =
      KernelAwareTextControlId("right", documentId, 24, TextControlLocation.Diff, "c", project)
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.addSolution(1, "/home/demo")
      protocol.answerFileOpen(project, PATH, backendId = 7, index = 1)
      protocol.openDocument(
        project,
        PATH,
        "class Main {}",
        kind = TextControlLocation.Diff,
        fileId = fileId,
        withCaret = true,
        controlName = "right",
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.sendEditorSchemes()
      protocol.documentsOperationModel.documents[documentId]!!
        .textControls[side]!!
        .isReadonly
        .set(false)
      protocol.showDiffTab(
        RdFileEditorCompositeId(RdFileIdOld("diff", "d"), "c", 5, project),
        diffGrid(sideBySideViewer(control("left", 0, project), side).also(shown)),
      )
    }
    fakeBackend.settle()
    return session
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/919
   *
   * The backend takes a diff's mapping away on every edit. The strip between the sides was empty
   * until the next one, which looked like black blinking while typing.
   */
  @Test
  fun aDiffKeepsItsChangesWhileTheTextsAreCompared() {
    lateinit var viewer: BeSideBySideDiffViewer
    val session = sessionWithUntabbedSide { viewer = it }
    fun changes() = session.state.value.diffs.values.single().changes
    fun compared(vararg changes: DiffRange) {
      val version = RdDocumentVersion(0, 0)
      val mapping = SideBySideDiffMapping(0, version, version, changes.toList(), 6, 6)
      fakeBackend.backend { viewer.mapping.set(mapping) }
      fakeBackend.settle()
    }
    fun taken() {
      fakeBackend.backend { viewer.mapping.set(null) }
      fakeBackend.settle()
    }
    compared(DiffRange(0, 1, 0, 1), DiffRange(4, 4, 4, 6))
    session.focusEmbedded("kernel:right")
    session.type('x')
    taken()
    assertEquals(listOf(DiffChange(0, 1, 0, 1), DiffChange(4, 4, 4, 6)), changes())
    session.key(EditorKey.ENTER)
    fakeBackend.settle()
    assertEquals(listOf(DiffChange(0, 1, 0, 2), DiffChange(4, 4, 5, 7)), changes(), "a new line")
    compared()
    assertEquals(emptyList(), changes(), "both texts are the same now")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/919
   *
   * `DiffUtil.updateRangeOnModification`: three lines 5 until 8, with an edit of the right text.
   */
  @Test
  fun anEditMovesAChange() {
    val change = DiffChange(5, 8, 5, 8)
    fun right(first: Int, end: Int, shift: Int) =
      change
        .movedBy(1, first, end, shift)
        .also { assertEquals(5 to 8, it.start1 to it.end1) }
        .let {
          it.start2 to it.end2
        }
    assertEquals(5 to 8, right(8, 9, 2), "after it")
    assertEquals(7 to 10, right(1, 2, 2), "before it")
    assertEquals(5 to 9, right(6, 7, 1), "inside it")
    assertEquals(3 to 3, right(4, 9, -6), "all of it removed")
    assertEquals(5 to 7, right(7, 10, -2), "its end removed")
    assertEquals(4 to 6, right(3, 6, -2), "its start removed")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/649
   *
   * A lost connection keeps what was typed under the file's path, which a file without a tab
   * doesn't have until someone asks the backend.
   */
  @Test
  fun textTypedInADiffOfAFileWithoutATabIsKept() {
    val session = sessionWithUntabbedSide()
    session.focusEmbedded("kernel:right")
    session.type('x')
    fakeBackend.settle()
    var unconfirmed: List<UnconfirmedFile>? = null
    fakeBackend.connection.askUnconfirmedEdits { unconfirmed = it }
    fakeBackend.settle()
    val kept = checkNotNull(unconfirmed).map { it.path to it.result }
    assertEquals(listOf(PATH to "xclass Main {}"), kept)
    assertEquals(emptyList(), session.state.value.editors.filter { it.path == PATH })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/649
   *
   * The file gets a tab while the user types in the diff's side, e.g. after a reconnect: the next
   * letter still goes to the side's caret, and the tab keeps its own.
   */
  @Test
  fun aTabThatComesWhileTheSideIsTypedInTakesNoLetters() {
    val session = sessionWithUntabbedSide()
    session.focusEmbedded("kernel:right")
    session.type('x')
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.addTextControl(
        RdDocumentIdWithFileId(RdFileIdNew(7, 7, 0)),
        RdProjectId("p-demo"),
        "tab",
        TextControlLocation.EditorTab,
      )
    }
    fakeBackend.settle()
    session.type('y')
    fakeBackend.settle()
    val side = session.state.value.embeddedEditors.getValue("kernel:right")
    assertEquals(listOf("xyclass Main {}", 2), listOf(side.text, side.caret))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/649
   *
   * A click into the text of the side with the current version, then the keyboard's keys.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aDiffsPaneTakesKeys() {
    val session = sessionWithUntabbedSide()
    fun text() = session.state.value.embeddedEditors.getValue("kernel:right").text
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      fun settle() {
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        fakeBackend.settle()
        waitForIdle()
      }
      settle()
      onRoot().performMouseInput { click(Offset(1000f, 400f)) }
      settle()
      assertEquals("kernel:right", session.state.value.focusedEmbedded)
      onNode(isFocused()).performKeyInput { pressKey(Key.X) }
      settle()
      assertEquals("class Main {}x", text())
      onNode(isFocused()).performKeyInput { pressKey(Key.Backspace) }
      settle()
      assertEquals("class Main {}", text())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/648
   *
   * The Unified viewer's document has no file, and its text can come before its control: the side
   * then asks the backend for its state, and follows the edits after that.
   */
  @Test
  fun theUnifiedViewerAsksForATextItMissed() {
    val project = RdProjectId("p-demo")
    val documentId = RdAbstractDocumentId("unified")
    val unified =
      KernelAwareTextControlId("unified", documentId, 24, TextControlLocation.Diff, "c", project)
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.answerEditorStates(documentId, "class Main {}")
      protocol.openDocument(
        project,
        "",
        text = null,
        kind = TextControlLocation.Diff,
        controlName = "unified",
        documentId = documentId,
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.showDiffTab(
        RdFileEditorCompositeId(RdFileIdOld("diff", "d"), "c", 5, project),
        diffGrid(unifiedViewer(unified)),
      )
    }
    fakeBackend.settle()
    fun text() = session.state.value.embeddedEditors[embeddedEditorKey(unified)]?.text
    assertEquals("class Main {}", text())
    fakeBackend.backend { it.resetDocument(documentId, "class Other {}") }
    fakeBackend.settle()
    assertEquals("class Other {}", text(), "after an edit")
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.documents[documentId]!!
        .textControls[unified]!!
        .isReadonly
        .set(false)
    }
    fakeBackend.settle()
    assertEquals(
      true,
      session.state.value.embeddedEditors.getValue(embeddedEditorKey(unified)).editable,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/937
   *
   * The text of issue 935's tab comes late by itself, a letter is typed, and only then the answer
   * comes, older than the text on screen: the text is there once, and the letter stays.
   */
  @Test
  fun aLateAnswerKeepsTheTextOnceAndTheTypedLetter() {
    val text = "class Main {}"
    val fileId = RdFileIdOld("file", "A.java")
    val documentId = RdDocumentIdWithFileId(fileId)
    val composite = RdFileEditorCompositeId(fileId, "c", 24, RdProjectId("p-demo"))
    val answer = RdTask<RdPatch?>()
    val asked = CountDownLatch(1)
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.addComposite(fileId, composite)
      protocol.documentsOperationModel.requestResponseModel.getEditorStates.set { _, _ ->
        asked.countDown()
        answer
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend {
      it.openDocument(RdProjectId("p-demo"), "/A.java", text = null, fileId = fileId)
      it.setCompositeEditor(composite, 24)
    }
    val deadline = System.nanoTime() + 5_000_000_000
    while (asked.count > 0 && System.nanoTime() < deadline) {
      Thread.sleep(50)
      fakeBackend.settle()
    }
    assertEquals(0, asked.count, "asked for the text")
    fakeBackend.backend { it.resetDocument(documentId, text) }
    fakeBackend.settle()
    session.type('x')
    fakeBackend.settle()
    fun shown() = session.state.value.editors.map { it.text }
    assertEquals(listOf("x$text"), shown())
    fakeBackend.backend { answer.set(stateOf(documentId, "class Old {}", 0)) }
    fakeBackend.settle()
    assertEquals(listOf("x$text"), shown(), "after the answer")
  }

  /** `getEditorStates` gives [text] for [documentId]. */
  private fun IProtocol.answerEditorStates(documentId: RdDocumentId, text: String) =
    documentsOperationModel.requestResponseModel.getEditorStates.set { _ ->
      stateOf(documentId, text, 0)
    }

  private fun stateOf(documentId: RdDocumentId, text: String, number: Int): RdPatch {
    val version = RdDocumentVersion(number, VersionHashes.reset(text))
    return RdPatch(
      listOf(RdResetDocumentChange(text, documentId, version, RdDocumentVersion(-1, 0), "")),
      emptyList(),
      emptyList(),
      listOf(RdPatchDocumentVersion(version, "", documentId)),
    )
  }

  private companion object {
    const val PATH = "/home/demo/Main.java"
  }
}
