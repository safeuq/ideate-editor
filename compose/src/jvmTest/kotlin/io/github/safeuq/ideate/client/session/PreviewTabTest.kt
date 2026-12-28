package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RdFileSnapshot
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.framework.impl.RdTask
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.settingsModel
import fleet.rpc.RemoteApi
import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.client.proxy.ServiceProxy
import fleet.rpc.core.InstanceId
import fleet.util.UID
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.javaFile
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.resetDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive

/**
 * Enable Preview Tab (docs/plans/preview-tab.md): a file chosen in Project opens in a tab that the
 * next one replaces.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/835
 */
class PreviewTabTest {
  private val fakeBackend = FakeBackend()
  private val folder = Files.createTempDirectory("ideate").toFile()
  private val slot = slot()
  private val known = mutableMapOf<String, Int>()
  private val composites = mutableMapOf<Int, RdFileEditorCompositeId>()
  private val sent = CopyOnWriteArrayList<String?>()
  private val sentForProjects = CopyOnWriteArrayList<RdProjectId?>()
  /** The pinned tabs' own row: the value and the project. */
  private val sentSqueezes = CopyOnWriteArrayList<Pair<String?, RdProjectId?>>()
  private val sentPlacements = CopyOnWriteArrayList<Pair<String?, RdProjectId?>>()
  private val sentRows = CopyOnWriteArrayList<Pair<String?, RdProjectId?>>()
  private val lateName = RdTask<RdFileSnapshot?>()
  private lateinit var project: RdProjectId
  private lateinit var session: ClientSession

  /** The session asks for the running programs: its [DebugSessions] is there. */
  private val asksForPrograms = CompletableDeferred<Unit>()
  private var stops = 0

  private val services =
    object : ServiceProxy {
      override fun <A : RemoteApi<*>> proxy(
        remoteApiDescriptor: RemoteApiDescriptor<A>,
        route: UID,
        instanceId: InstanceId,
      ): A = remoteApiDescriptor.clientStub { method, _ ->
        if (method == "sessions") asksForPrograms.complete(Unit)
        awaitCancellation()
      }
    }

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun slot() =
    OpenEditors(
        MemoryText(),
        JetBrainsWorkspace(emptyList(), folder),
        uiChoices = MemoryText(),
      )
      .slot("link")

  /**
   * Project with the rows 2 to 5: A.java to D.java; the backend can open the [saved] file. It tells
   * the name of any other one with [lateName].
   */
  private fun start(on: Boolean, saved: String? = null, separatesPinned: Boolean = false) {
    if (on) slot.saveEditorTabsOptions(mapOf(PREVIEW_TAB to "true"))
    if (separatesPinned) slot.saveEditorTabsOptions(mapOf(SEPARATE_PINNED to "true"))
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      protocol.settingsModel.settingsChanges.advise(protocol.lifetime) { change ->
        if (change.key == "UISettings.OPEN_IN_PREVIEW_TAB_IF_POSSIBLE") {
          sent += change.value?.let(::cborText)
          sentForProjects += change.projectId
        }
        if (change.key == "UISettings.SHOW_PINNED_TABS_IN_A_SEPARATE_ROW")
          sentRows += change.value?.let(::cborText) to change.projectId
        if (change.key == "UISettings.EDITOR_TAB_PLACEMENT")
          sentPlacements += change.value?.let(::cborText) to change.projectId
        if (change.key == "UISettings.HIDE_TABS_IF_NEED")
          sentSqueezes += change.value?.let(::cborText) to change.projectId
      }
      val files =
        "ABCD".mapIndexed { index, name -> index + 2 to projectRow(1, "$name.java", false) }
      addProjectPane(solution, mapOf(1 to projectRow(null, "demo", true)) + files)
      saved?.let {
        composites[9] = protocol.answerFileOpen(project, it, 9, 9, known = known)
        val found = RdFileSnapshot(checkNotNull(composites[9]).fileId, javaFile(it))
        protocol.vfsModel.findFile.set { _, file ->
          if (file.path == it || file.id == found.id) RdTask.fromResult(found) else lateName
        }
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", savedEditors = slot, services = services)
    fakeBackend.settle()
  }

  private fun path(row: Int) = checkNotNull(session.state.value.tree.nodes[row]?.path)

  private fun answerOpen(row: Int) = fakeBackend.backend { protocol ->
    composites[row] = protocol.answerFileOpen(project, path(row), row, row, known = known)
  }

  private fun arrive(row: Int) {
    val composite = checkNotNull(composites[row])
    fakeBackend.backend { protocol ->
      protocol.openDocument(
        project,
        path(row),
        "class A {}",
        fileId = composite.fileId,
        withCaret = true,
      )
      protocol.setCompositeEditor(composite, row)
    }
    fakeBackend.settle()
  }

  /** The backend opens [path], [composites]' [row], unasked: the client learns its name later. */
  private fun IProtocol.openItself(path: String, row: Int) {
    val composite = checkNotNull(composites[row])
    addComposite(composite.fileId, composite)
    openDocument(project, path, "class X {}", fileId = composite.fileId, withCaret = true)
    setCompositeEditor(composite, row)
  }

  /** One click on [row]; the file opens after `FOLLOW_DELAY_MS`. */
  private fun click(row: Int, arrives: Boolean = true) {
    answerOpen(row)
    session.select(row)
    fakeBackend.settleAfter(session, ClientSession.FOLLOW_DELAY_MS)
    if (arrives) arrive(row)
  }

  /** A double click or Enter on [row]. */
  private fun openRow(row: Int) {
    val isOpen = session.state.value.editors.any { it.path == path(row) }
    if (!isOpen) answerOpen(row)
    session.openNode(row, path(row))
    fakeBackend.settle()
    if (!isOpen) arrive(row)
  }

  /** The tabs of each editor window, the preview in brackets, e.g. `A [B]`. */
  private fun tabs(): List<String> =
    session.state.value.splitters.orderedWindows.map { window ->
      window.paths.joinToString(" ") { path ->
        val name = path.substringAfterLast('/').removeSuffix(".java")
        if (path == window.preview) "[$name]" else name
      }
    }

  private fun selected() = session.state.value.selectedEditor

  private fun openInBackend(row: Int): Boolean {
    var isOpen = false
    fakeBackend.backend {
      isOpen = composites[row] in it.solutionFor(project).fileEditorsModel.backendDeferredComposites
    }
    fakeBackend.settle()
    return isOpen
  }

  @Test
  fun offNothingChanges() {
    start(on = false)
    openRow(2)
    click(3, arrives = false)
    assertEquals(listOf("A"), tabs(), "a click only selects the row")
    session.setProjectBehavior(ProjectBehavior.OPEN_FILES_WITH_SINGLE_CLICK, true)
    fakeBackend.settle()
    click(3)
    click(4)
    assertEquals(listOf("A B C"), tabs())
    assertEquals(emptyList(), sent.toList(), "the backend hears nothing of the option")
  }

  @Test
  fun theNextFileReplacesThePreview() {
    start(on = true)
    openRow(2)
    openRow(3)
    session.selectEditor(path(2))
    click(4)
    assertEquals(listOf("A [C] B"), tabs(), "right of the selected tab")
    assertEquals(path(4), selected())
    click(5)
    assertEquals(listOf("A [D] B"), tabs(), "in the place of the last one")
    assertEquals(path(5), selected())
    assertEquals(false, openInBackend(4), "the backend closes the file too")
    click(3, arrives = false)
    assertEquals(listOf("A [D] B"), tabs(), "an open tab is only shown")
    assertEquals(path(3), selected())
    openRow(4)
    assertEquals(listOf("A B C"), tabs(), "a normal tab closes the preview as well")
  }

  @Test
  fun aDoubleClickOpensANormalTab() {
    start(on = true)
    answerOpen(2)
    session.select(2)
    session.openNode(2, path(2))
    fakeBackend.settleAfter(session, ClientSession.FOLLOW_DELAY_MS)
    arrive(2)
    assertEquals(listOf("A"), tabs())
    click(3)
    openRow(3)
    assertEquals(listOf("A B"), tabs(), "also when the first click opened the preview already")
  }

  /** The second click came before the first file did. */
  @Test
  fun aPreviewThatComesTooLateGoesAgain() {
    start(on = true)
    openRow(2)
    click(3, arrives = false)
    click(4)
    assertEquals(listOf("A [C]"), tabs())
    arrive(3)
    assertEquals(listOf("A [C]"), tabs())
    assertEquals(path(4), selected())
    assertEquals(false, openInBackend(3))
  }

  /**
   * The debugger stops in the file of [row]. The pause goes the way a real one does: a session's
   * first "nothing is paused" comes 25 ms late and would undo a direct `showExecutionPoint`.
   */
  private fun stopIn(row: Int) {
    val isOpen = session.state.value.editors.any { it.path == path(row) }
    if (!isOpen) answerOpen(row)
    val fileId = checkNotNull(composites[row]).fileId as RdFileIdNew
    val line = stops++
    val position = DebugPosition(virtualFileIdJson(fileId), line, 0)
    val pause = DebugPause(JsonPrimitive(line), thread = null, position = position)
    runBlocking {
      withTimeout(5.seconds) {
        asksForPrograms.await()
        val programs = fakeBackend.connection.debugSessions.getValue(project.value)
        programs.state.update {
          it.copy(tabs = listOf(DebugTab("1", "Main", pause = pause)), selected = "1")
        }
        session.state.first { it.debug.executionPoint == ExecutionPoint(path(row), line, true) }
      }
    }
    fakeBackend.settle()
    if (!isOpen) arrive(row)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/835
   *
   * A file the debugger stops in is a preview, an open one stays what it is.
   */
  @Test
  fun theDebuggersFileIsAPreview() {
    start(on = true)
    openRow(2)
    stopIn(3)
    assertEquals(listOf("A [B]"), tabs())
    assertEquals(path(3), selected())
    stopIn(3)
    assertEquals(listOf("A [B]"), tabs(), "a step in the same file")
    stopIn(2)
    assertEquals(listOf("A [B]"), tabs(), "a normal tab stays one")
    stopIn(4)
    assertEquals(listOf("A [C]"), tabs())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/835 */
  @Test
  fun offTheDebuggersFileIsANormalTab() {
    start(on = false)
    openRow(2)
    stopIn(3)
    stopIn(4)
    assertEquals(listOf("A B C"), tabs())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * A letter in the file closes Smart Step Into's choice: its places in the text are old then.
   */
  @Test
  fun aLetterClosesTheSmartStepChoice() {
    start(on = true)
    openRow(2)
    stopIn(2)
    val programs = fakeBackend.connection.debugSessions.getValue(project.value)
    val calls = List(2) { SmartStepTarget(JsonPrimitive(it), "call", null, it, it + 1) }
    programs.state.update { debug ->
      debug.copy(
        tabs =
          debug.tabs.map {
            it.copy(paused = true, pause = it.pause?.copy(smartStep = SmartStep(calls)))
          },
      )
    }
    runBlocking {
      withTimeout(5.seconds) { session.state.first { it.pausedTab?.pause?.smartStep != null } }
    }
    session.type('x')
    fakeBackend.settle()
    assertNull(programs.state.value.selectedTab?.pause?.smartStep)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/998
   *
   * The backend still sends something for a file whose tab was just closed: the tab doesn't come
   * back, which would also close the preview. Opened again, it does.
   */
  @Test
  fun aClosedTabStaysClosed() {
    start(on = true)
    openRow(2)
    openRow(3)
    click(4)
    assertEquals(listOf("A B [C]"), tabs())
    session.closeEditor(path(3))
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      val documentId = RdDocumentIdWithFileId(checkNotNull(composites[3]).fileId)
      val document = checkNotNull(protocol.documentsOperationModel.documents[documentId])
      document.textControls.values.single().tabSize.set(8)
    }
    fakeBackend.settleAfter(session, ClientSession.MARKUP_DELAY_MS)
    assertEquals(listOf("A [C]"), tabs())
    assertEquals(path(4), selected())
    openRow(3)
    assertEquals(listOf("A B"), tabs())
  }

  /** The fake backend never confirms the letter. */
  @Test
  fun typedTextKeepsTheTab() {
    start(on = true)
    openRow(2)
    click(3)
    session.type('x')
    fakeBackend.settle()
    assertEquals(listOf("A B"), tabs())
    click(4)
    assertEquals(listOf("A B [C]"), tabs())
    session.type('x')
    // Right after the letter, which may still wait.
    click(5)
    assertEquals(listOf("A B C [D]"), tabs())
    assertEquals("xclass A {}", session.state.value.editors.first { it.path == path(4) }.text)
  }

  @Test
  fun aTabCanBeKept() {
    start(on = true)
    click(2)
    assertEquals(true, EditorTabActions.KEEP_OPEN.isOn(session.state.value))
    session.runTabAction(EditorTabActions.KEEP_OPEN.id)
    fakeBackend.settle()
    assertEquals(listOf("A"), tabs())
    assertEquals(false, EditorTabActions.KEEP_OPEN.isOn(session.state.value))
    click(3)
    val window = session.state.value.splitters.currentId
    session.pinTab(window, path(3), true)
    session.pinTab(window, path(3), false)
    fakeBackend.settle()
    assertEquals(1, tabs().size)
    assertEquals(null, session.state.value.splitters.currentWindow.preview, "a pinned tab stays")
  }

  @Test
  fun eachWindowHasItsOwnPreview() {
    start(on = true)
    click(2)
    val second = RdFileEditorCompositeId(checkNotNull(composites[2]).fileId, "c", 20, project)
    fakeBackend.backend { protocol ->
      protocol.solutionFor(project).fileEditorsModel.requestComposite.set { _ ->
        protocol.addComposite(second.fileId, second)
        SuccessfulRequestComposite(second)
      }
    }
    session.runSplitAction(SplitActions.SPLIT_RIGHT.id)
    fakeBackend.settle()
    assertEquals(listOf("[A]", "A"), tabs(), "the new window gets a normal tab")
    click(3)
    assertEquals(listOf("[A]", "A [B]"), tabs())
    val (left, right) = session.state.value.splitters.orderedWindows.map { it.id }
    session.selectWindow(left)
    fakeBackend.settle()
    click(4)
    assertEquals(listOf("[C]", "A [B]"), tabs())
    session.selectWindow(right)
    fakeBackend.settle()
    click(5)
    assertEquals(listOf("[C]", "A [D]"), tabs())
  }

  /** X.java as a normal tab, Y.java as the preview. */
  private fun saveTabs() {
    val caret = TextPosition(0, 0).let { WorkspaceCaret(it, it, it) }
    val tabs =
      listOf(
        WorkspaceTab("/home/demo/X.java", current = true, caret = caret),
        WorkspaceTab("/home/demo/Y.java", caret = caret, preview = true),
      )
    slot.saveTabs("p-demo", SplitTree.Part(WorkspaceWindow(tabs, isCurrent = true)))
  }

  @Test
  fun aSavedPreviewComesBackWhileTheOptionIsOn() {
    saveTabs()
    start(on = true)
    assertEquals(listOf("X [Y]"), tabs())
  }

  /** A restored file's text comes after its editor; that is no edit. */
  @Test
  fun aSavedPreviewStaysOneWhenItsTextComes() {
    val path = "/home/demo/Y.java"
    val tab = WorkspaceTab(path, current = true, preview = true)
    slot.saveTabs("p-demo", SplitTree.Part(WorkspaceWindow(listOf(tab), isCurrent = true)))
    start(on = true, saved = path)
    val composite = checkNotNull(composites[9])
    lateinit var documentId: RdDocumentId
    fakeBackend.backend {
      documentId = it.openDocument(project, path, null, fileId = composite.fileId)
      it.setCompositeEditor(composite, 9)
    }
    fakeBackend.settle()
    fakeBackend.backend { it.resetDocument(documentId, "class Y {}") }
    fakeBackend.settle()
    assertEquals("class Y {}", session.state.value.editors.single().text)
    assertEquals(listOf("[Y]"), tabs())
  }

  /** Its editor comes before its name, as a tab of its own that isn't a new file. */
  @Test
  fun aRestoredFileWithoutItsNameLeavesThePreview() {
    saveTabs()
    start(on = true, saved = "/home/demo/Y.java")
    fakeBackend.backend { it.openItself("/home/demo/Y.java", 9) }
    fakeBackend.settle()
    val path = "/home/demo/X.java"
    val snapshot = RdFileSnapshot(RdFileIdNew(8, 8, 0), javaFile(path))
    fakeBackend.backend {
      val composite = RdFileEditorCompositeId(snapshot.id, "c", 8, project)
      composites[8] = composite
      it.solutionFor(project).fileEditorsModel.requestComposite.set { _ ->
        SuccessfulRequestComposite(composite)
      }
      it.openItself(path, 8)
    }
    fakeBackend.settle()
    assertEquals(true, "[Y]" in tabs().single(), "${tabs()}")
    fakeBackend.backend { lateName.set(snapshot) }
    fakeBackend.settle()
    assertEquals(listOf("X [Y]"), tabs())
  }

  @Test
  fun aFileTheBackendOpensClosesThePreview() {
    start(on = true)
    openRow(2)
    click(3)
    assertEquals(listOf("A [B]"), tabs())
    val path = "/home/demo/X.java"
    fakeBackend.backend {
      composites[9] = it.answerFileOpen(project, path, 9, 9, known = known)
      it.openItself(path, 9)
    }
    fakeBackend.settle()
    assertEquals(setOf("A", "X"), tabs().single().split(" ").toSet())
  }

  @Test
  fun aSavedPreviewIsANormalTabWhileTheOptionIsOff() {
    saveTabs()
    start(on = false)
    assertEquals(listOf("X Y"), tabs())
  }

  /** IntelliJ's own value counts until the user chooses in Ideate; its file is never written. */
  @Test
  fun theOptionIsIdeatesOwn() {
    val file = File(folder, "options/ui.lnf.xml")
    file.parentFile.mkdirs()
    val xml =
      """<application><component name="UISettings">
        <option name="OPEN_IN_PREVIEW_TAB_IF_POSSIBLE" value="true" /></component></application>"""
    file.writeText(xml)
    start(on = false)
    assertEquals(true, session.state.value.splitters.options.opensPreviews)
    assertEquals(listOf<String?>("true"), sent.toList(), "the backend gets it at the start")
    session.setPreviewTab(false)
    fakeBackend.settle()
    assertEquals(false, session.state.value.splitters.options.opensPreviews)
    assertEquals(false, slot.editorTabsOptions(project.value).opensPreviews)
    assertEquals(listOf("true", null), sent.toList())
    assertEquals(xml, file.readText())
  }

  /**
   * An option of the application names no project; the backend ignores it otherwise.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1011
   */
  @Test
  fun theBackendGetsTheOptionWithoutAProject() {
    start(on = true)
    session.setPreviewTab(false)
    fakeBackend.settle()
    assertEquals(listOf("true", null), sent.toList())
    assertEquals(listOf<RdProjectId?>(null, null), sentForProjects.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * The pinned tabs' own row is the same kind of option.
   */
  @Test
  fun theBackendGetsThePinnedRowWithoutAProject() {
    start(on = false, separatesPinned = true)
    assertEquals(listOf<Pair<String?, RdProjectId?>>("true" to null), sentRows.toList())
    val options = session.state.value.splitters.options
    assertEquals(true, options.separatesPinned)
    session.setEditorTabsOptions(options.copy(showsFileIcon = false))
    fakeBackend.settle()
    assertEquals(1, sentRows.size, "another option changed")
    session.setEditorTabsOptions(options.copy(separatesPinned = false))
    fakeBackend.settle()
    assertEquals(listOf("true" to null, null to null), sentRows.toList<Any>())
    assertEquals(false, slot.editorTabsOptions(project.value).separatesPinned)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Off is the default, and the backend hears nothing of it.
   */
  @Test
  fun offTheBackendHearsNothingOfThePinnedRow() {
    start(on = false)
    assertEquals(false, session.state.value.splitters.options.separatesPinned)
    assertEquals(emptyList(), sentRows.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * Squeezing is IntelliJ's option to scroll, turned off.
   */
  @Test
  fun theBackendHearsThatTabsDontScroll() {
    start(on = false)
    assertEquals(emptyList(), sentSqueezes.toList())
    val options = session.state.value.splitters.options
    session.setEditorTabsOptions(options.copy(squeezes = true))
    fakeBackend.settle()
    assertEquals(listOf<Pair<String?, RdProjectId?>>("false" to null), sentSqueezes.toList())
    assertEquals(true, slot.editorTabsOptions(project.value).squeezes)
    session.setEditorTabsOptions(options)
    fakeBackend.settle()
    assertEquals(listOf("false" to null, null to null), sentSqueezes.toList<Any>())
    assertEquals(false, slot.editorTabsOptions(project.value).squeezes)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * The tabs' place is told as IntelliJ's number, the default as none; another option's change says
   * nothing about it.
   */
  @Test
  fun theBackendHearsWhereTheTabsAre() {
    start(on = false)
    val options = session.state.value.splitters.options
    session.setEditorTabsOptions(options.copy(squeezes = true))
    fakeBackend.settle()
    assertEquals(emptyList(), sentPlacements.toList())
    session.setEditorTabsOptions(options.copy(placement = TabPlacement.NONE))
    fakeBackend.settle()
    assertEquals(listOf<Pair<String?, RdProjectId?>>("0" to null), sentPlacements.toList())
    assertEquals(TabPlacement.NONE, slot.editorTabsOptions(project.value).placement)
    session.setEditorTabsOptions(options)
    fakeBackend.settle()
    assertEquals(listOf("0" to null, null to null), sentPlacements.toList<Any>())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1019 */
  @Test
  fun aFreshProfileHasItsTabsAtTheTop() {
    start(on = false)
    tabsAreAtTheTop()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1019 */
  @Test
  fun aProfileWithoutThePlacementHasItsTabsAtTheTop() {
    start(on = true, separatesPinned = true)
    tabsAreAtTheTop()
  }

  private fun tabsAreAtTheTop() {
    openRow(2)
    assertEquals(TabPlacement.TOP, session.state.value.splitters.options.placement)
    assertEquals(emptyList(), sentPlacements.toList(), "the backend hears nothing of it")
  }
}
