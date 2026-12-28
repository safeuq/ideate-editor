package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.dp
import com.jetbrains.codeWithMe.model.RdFileSnapshot
import com.jetbrains.codeWithMe.model.navigationBarModel
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.ide.model.uiautomation.BeContextIdTimestampModel
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.BeActionMenu
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.FileEditorTabPresentation
import com.jetbrains.rd.ide.model.FileEditorTimestampModel
import com.jetbrains.rd.ide.model.GroupIdAndChildrenModel
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.ImageIconModel
import com.jetbrains.rd.ide.model.ImageIconModelId
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxRoundRectShape
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorIdentity
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.PictureFile
import io.github.safeuq.ideate.client.session.SplitTree
import io.github.safeuq.ideate.client.session.WorkspaceTab
import io.github.safeuq.ideate.client.session.WorkspaceWindow
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerBreadcrumbs
import io.github.safeuq.ideate.client.testing.javaFile
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The tab of an editor the backend paints whole, e.g. Show Diagram's.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/1046
 */
@OptIn(ExperimentalTestApi::class)
class PaintedEditorTabTest {
  private val fakeBackend = FakeBackend()
  private val selected = CopyOnWriteArrayList<Pair<String?, Int?>>()
  private lateinit var project: RdProjectId
  private lateinit var session: ClientSession

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun connect() {
    fakeBackend.backend { protocol ->
      project = protocol.addSolution(1, "/work/alpha").projectId
      protocol.solutionFor(project).fileEditorsModel.selectionChanged.advise(Lifetime.Eternal) {
        selected += it.newEditorId?.providerId to it.newEditorId?.compositeId?.index
      }
      protocol.vfsModel.getFileIcon.set { request ->
        val name = if (request.fileId is RdFileIdOld) DIAGRAM_ICON else "expui/nodes/class.svg"
        ImageIconModel(ImageIconModelId(1, name, "com.intellij", ""), 16, 16, 2, null)
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
  }

  private fun composite(path: String, index: Int) =
    RdFileEditorCompositeId(RdFileIdOld("uml", path), "c", index, project)

  /** The backend opens [path], as for Show Diagram; its editor holds [content]. */
  private fun open(
    path: String = CIRCLE,
    index: Int = 1,
    provider: String = "UmlEditorProvider",
    content: BeControl = BeneluxView(index),
  ): LxPanel {
    lateinit var panel: LxPanel
    fakeBackend.backend {
      panel = it.addLuxPanel(index)
      val id = composite(path, index)
      it.addComposite(id.fileId, id, requestFocus = true, selectAsCurrent = true)
      it.setCompositeEditor(id, index, provider, content)
    }
    fakeBackend.settle()
    return panel
  }

  private fun composites() = buildSet {
    fakeBackend.backend {
      addAll(it.solutionFor(project).fileEditorsModel.backendDeferredComposites.keys)
    }
    fakeBackend.settle()
  }

  private fun paths() = session.state.value.editors.map { it.path }

  private fun panelIn(window: Int) =
    assertIs<PictureFile.Painted>(session.state.value.pictures[CIRCLE]).inWindow(window)?.id

  /** The tab has the file's name and icon, and the backend hears of its editor. */
  @Test
  fun aDiagramGetsATab() {
    connect()
    open()
    val state = session.state.value
    assertEquals(listOf("Circle"), state.editors.map { it.name })
    assertEquals(CIRCLE, state.selectedEditor)
    assertEquals(1, panelIn(state.splitters.currentId))
    assertEquals("UmlEditorProvider" to 1, selected.last())
    assertEquals(DIAGRAM_ICON, fileIconPath(state, CIRCLE))
  }

  @Test
  fun theTabHasTheTitleTheBackendSends() {
    connect()
    open()
    fakeBackend.backend {
      it
        .solutionFor(project)
        .fileEditorsModel
        .backendDeferredComposites[composite(CIRCLE, 1)]!!
        .model
        .valueOrNull!!
        .tabPresentation
        .set(FileEditorTabPresentation("Circle diagram", null))
    }
    fakeBackend.settle()
    assertEquals("Circle diagram", session.state.value.editors.single().name)
  }

  /** Closing one leaves the other, and the backend loses its editor too. It opens again. */
  @Test
  fun twoDiagramsCloseAndOpenAgain() {
    connect()
    open()
    open("JAVA/Square", 2)
    assertEquals(listOf(CIRCLE, "JAVA/Square"), paths())
    session.closeEditor("JAVA/Square")
    fakeBackend.settle()
    assertEquals(listOf(CIRCLE), paths())
    assertEquals(setOf(CIRCLE), session.state.value.pictures.keys)
    assertEquals(setOf(composite(CIRCLE, 1)), composites())
    assertEquals("UmlEditorProvider" to 1, selected.last())
    open("JAVA/Square", 3)
    assertEquals("JAVA/Square", session.state.value.selectedEditor)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1076
   *
   * A finger scrolls a diagram as a mouse wheel does; other panels know a finger's own events.
   */
  @Test
  fun onlyADiagramScrollsByWheel() {
    connect()
    open()
    open("JAVA/Other", 2, "OtherEditorProvider")
    val pictures = session.state.value.pictures
    val byWheel = pictures.mapValues { assertIs<PictureFile.Painted>(it.value).panel }
    assertEquals(
      mapOf(CIRCLE to true, "JAVA/Other" to false),
      byWheel.mapValues { it.value.scrollsByWheelOnly },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1076
   *
   * The phone's page stays while the diagram has more to show sideways, whatever the file shown
   * before it was scrolled to. The panel starts at 40, below the tabs.
   */
  @Test
  fun aDiagramKeepsASidewaysSwipe() {
    connect()
    open()
    val panel =
      assertIs<PictureFile.Painted>(session.state.value.pictures[CIRCLE])
        .inWindow(
          session.state.value.splitters.currentId,
        )!!
    panel.handles.filled(
      LxRoundRectShape(0.0, 0.0, 1.0, 1.0, 1.0, 1.0),
      Rect(3f, 143f, 200f, 150f),
      Rect(0f, 140f, 300f, 154f),
      1f,
    )
    val window = EditorWindowState()
    window.scroll.bounds = Rect(0f, 0f, 300f, 200f)
    window.scroll.fit(600f, 300f)
    var isShown by mutableStateOf(true)
    val state = session.state.value
    showUi(
      300,
      200,
      {
        if (isShown)
          LuxPaneView(
            panel,
            state,
            { _, _, _, _ -> },
            {},
            {},
            session,
            Modifier.padding(top = 40.dp).fillMaxSize(),
            scroll = window.paintedScroll,
          )
      },
    ) {
      val inIt = Offset(100f, 100f) * density.density
      assertTrue(window.scrollsAt(inIt, dragX = -50f), "more to the right")
      assertFalse(window.scrollsAt(inIt, dragX = 50f), "it is at its left end")
      isShown = false
      waitForIdle()
      window.scroll.fit(600f, 300f)
      assertTrue(window.scrollsAt(inIt, dragX = -50f), "the text's own again")
    }
  }

  /** The path at the bottom is asked for the diagram, instead of staying on the file before. */
  @Test
  fun theBreadcrumbsFollowTheDiagram() {
    connect()
    open()
    val asked = CopyOnWriteArrayList<ActionTimestampSetModel>()
    fakeBackend.backend { protocol ->
      val solution = protocol.solutionFor(project)
      answerBreadcrumbs(solution, "Circle", asked = asked)
      solution.navigationBarModel.updateNavBar.fire(Unit)
    }
    fakeBackend.settle()
    val editors = asked.last().models.filterIsInstance<FileEditorTimestampModel>()
    assertEquals(listOf("UmlEditorProvider"), editors.map { it.fileEditorId.providerId })
  }

  /** A menu opened on a class says where, so the backend knows the diagram it belongs to. */
  @Test
  fun aMenuInTheDiagramSendsWhereItWasOpened() {
    val contexts = CopyOnWriteArrayList<BeContextIdTimestampModel>()
    connect()
    open(content = BeneluxView(1).apply { dataId.set(42) })
    fakeBackend.backend { protocol ->
      protocol.asyncActionsModel.expandGroup.set { request ->
        contexts += request.timestampSetModel.models.filterIsInstance<BeContextIdTimestampModel>()
        error("only the request is checked")
      }
      val refactor =
        GroupModel(
          false,
          PresentationModel(0x882, "Refactor", null, null, emptyList(), false),
          emptyList(),
          OwnerAccessRequirementsModel(),
          ActionBehaviourSpecificationModel.BackendOnly,
          false,
          false,
          false,
          "Refactor",
        )
      protocol.uIAutomationInteractionModel.contextMenu.set(
        BeActionMenu(
          ActionReferenceModel("Diagram"),
          AsyncActionGroupExpandResponse(
            emptyList(),
            listOf(GroupIdAndChildrenModel("Diagram", listOf(refactor))),
            emptyList(),
          ),
          "Diagram",
          BePopupPositionDirectTransferContext(1, 30, 40, BePosition.BOTTOM),
        ),
      )
    }
    fakeBackend.settle()
    assertEquals(
      listOf(Triple(42, 30, 40)),
      contexts.map { Triple(it.contextId, it.point?.x, it.point?.y) },
    )
  }

  @Test
  fun theTabGoesWhenTheBackendClosesTheDiagram() {
    connect()
    open()
    assertEquals(listOf(CIRCLE), paths())
    fakeBackend.backend {
      it
        .solutionFor(project)
        .fileEditorsModel
        .backendDeferredComposites
        .remove(composite(CIRCLE, 1))
    }
    fakeBackend.settle()
    assertTrue(paths().isEmpty())
    assertTrue(session.state.value.pictures.isEmpty())
    assertNull(session.state.value.selectedEditor)
  }

  /** Each window has an editor of its own: one panel can't have two sizes. */
  @Test
  fun aSplitDiagramHasAPanelInEachWindow() {
    connect()
    open()
    val first = session.state.value.splitters.currentId
    fakeBackend.backend { protocol ->
      protocol.solutionFor(project).fileEditorsModel.requestComposite.set { _ ->
        val id = composite(CIRCLE, 2)
        protocol.addComposite(id.fileId, id)
        SuccessfulRequestComposite(id)
      }
    }
    session.splitEditor(first, CIRCLE, stacked = false)
    fakeBackend.settle()
    val second = session.state.value.splitters.currentId
    assertEquals(listOf(1, null), listOf(panelIn(first), panelIn(second)), "still on its way")
    fakeBackend.backend {
      it.addLuxPanel(2)
      it.setCompositeEditor(composite(CIRCLE, 2), 2, "UmlEditorProvider", BeneluxView(2))
    }
    fakeBackend.settle()
    assertEquals(listOf(1, 2), listOf(panelIn(first), panelIn(second)))
    assertEquals(listOf(CIRCLE), paths())

    session.closeEditor(CIRCLE, second)
    fakeBackend.settle()
    assertEquals(listOf(CIRCLE), paths())
    assertEquals(1, panelIn(session.state.value.splitters.currentId))
    assertEquals(setOf(composite(CIRCLE, 1)), composites())
  }

  /** Ideate starts again with a diagram in two windows: the second one stayed empty. */
  @Test
  fun aSavedSplitOfADiagramComesBack() {
    val files = Files.createTempDirectory("ideate").toFile()
    val slot =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), files), opensWindows = true)
        .slot("link")
    fun window(isCurrent: Boolean) =
      SplitTree.Part(WorkspaceWindow(listOf(WorkspaceTab(CIRCLE, current = true)), isCurrent))
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/work/alpha")
      solution.isLoaded.set(true)
      project = solution.projectId
      protocol.vfsModel.findFile.set { _ ->
        RdFileSnapshot(RdFileIdOld("uml", CIRCLE), javaFile(CIRCLE))
      }
      var asked = 0
      solution.fileEditorsModel.requestComposite.set { _ ->
        val id = composite(CIRCLE, ++asked)
        protocol.addComposite(id.fileId, id)
        SuccessfulRequestComposite(id)
      }
    }
    slot.saveTabs(project.value, SplitTree.Split(false, window(false), window(true), 0.5f))
    fakeBackend.settle()
    session = fakeBackend.session("/work/alpha", savedEditors = slot).also { fakeBackend.settle() }
    for (index in 1..2) {
      fakeBackend.backend {
        it.addLuxPanel(index)
        val id = composite(CIRCLE, index)
        it.setCompositeEditor(id, index, "UmlEditorProvider", BeneluxView(index))
      }
      fakeBackend.settle()
    }
    val windows = session.state.value.splitters.orderedWindows.map { it.id }
    assertEquals(setOf(1, 2), windows.map(::panelIn).toSet())
    assertEquals(emptySet(), session.state.value.awaited)
  }

  /** Content Ideate can't show gives no empty tab, and a text comes with its text control. */
  @Test
  fun otherEditorsGetNoPaintedTab() {
    connect()
    open(content = BeLabel(false))
    open("JAVA/Text", 2, EditorIdentity.TEXT_EDITOR_PROVIDER)
    assertTrue(paths().isEmpty())
    assertTrue(session.state.value.pictures.isEmpty())
  }

  /** The panel fills the editor area, and follows the window's size. */
  @Test
  fun thePanelFillsTheEditorArea() {
    connect()
    val sizes = CopyOnWriteArrayList<LxSize>()
    val panel = open()
    fakeBackend.backend { panel.size.advise(Lifetime.Eternal) { size -> sizes += size } }
    fakeBackend.settle()
    // No tool window opens beside the editor at these widths.
    for (width in listOf(600, 412)) {
      showUi(
        width,
        700,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            ClientScreen(session.state.collectAsState().value, session)
          }
        },
      ) {
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
      }
      fakeBackend.settle()
      val size = sizes.last()
      assertTrue(size.width in width - 4..width && size.height in 550..600, "$width: $size")
    }
  }

  private companion object {
    const val CIRCLE = "JAVA/Circle"
    const val DIAGRAM_ICON = "icons/diagram.svg"
  }
}
