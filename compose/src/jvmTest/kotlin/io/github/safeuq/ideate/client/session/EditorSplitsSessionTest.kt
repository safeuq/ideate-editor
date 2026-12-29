package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import com.jetbrains.rd.ide.model.OpenModeModel
import com.jetbrains.rd.ide.model.OpenWithFocusRequest
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFailureResponse
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequestHolder
import com.jetbrains.rd.ide.model.RdResponses
import com.jetbrains.rd.ide.model.RdSuccessResponse
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.TopBottomComponentUpdate
import com.jetbrains.rd.ide.model.TopBottomComponentUpdateType
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.ideFrameSynchronizerModel
import com.jetbrains.rd.ide.model.requestResponseModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.session.terminal.terminalEditorPath
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addGutterIcon
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.openSecondEditor
import io.github.safeuq.ideate.client.testing.renameFile
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.ui.MenuItem
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred

/** A session with one file open in two parts of the window (docs/plans/editor-splits.md). */
class EditorSplitsSessionTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  private val text = "class Main {}"
  private lateinit var project: RdProjectId
  private lateinit var documentId: RdDocumentId
  private lateinit var composite: RdFileEditorCompositeId
  private lateinit var session: ClientSession

  @AfterTest fun closeBackend() = fakeBackend.close()

  private val savedFiles = Files.createTempDirectory("ideate").toFile()
  private val slot = slot()

  private fun slot(opensWindows: Boolean = true) =
    OpenEditors(
        MemoryText(),
        JetBrainsWorkspace(emptyList(), savedFiles),
        opensWindows = opensWindows,
      )
      .slot("link")

  private fun openFile(missing: String? = null, savedEditors: OpenEditors.Slot = slot) {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24, missing = missing)
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", initialFile = path, savedEditors = savedEditors)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      documentId =
        protocol.openDocument(
          project,
          path,
          text,
          fileId = RdFileIdNew(7, 7, 0),
          withCaret = true,
          withMarkup = true,
        )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
  }

  private fun openSecond(): () -> Unit {
    lateinit var close: () -> Unit
    fakeBackend.backend { close = it.openSecondEditor(project, documentId, text, 25) }
    fakeBackend.settle()
    return close
  }

  private fun addIcon(id: Long, start: Int) {
    fakeBackend.backend { it.addGutterIcon(documentId, text, id, start, "icon.svg") }
    fakeBackend.settle()
  }

  private fun iconOffsets(): List<Int> {
    // Published after a short wait, with the marks that come right after.
    Thread.sleep(300)
    fakeBackend.settle()
    return session.state.value.editors.single().gutterIcons.map { it.offset }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Each editor has its own markup. The marks of both were drawn in the one that is shown, twice
   * where they are the same, and closing one editor took the other's marks along.
   */
  @Test
  fun anEditorShowsOnlyItsOwnMarks() {
    openFile()
    addIcon(1, 0)
    assertEquals(listOf(0), iconOffsets())
    val close = openSecond()
    // The ids are counted for each editor.
    addIcon(1, 6)
    assertEquals(listOf(6), iconOffsets())
    fakeBackend.backend { close() }
    assertEquals(listOf(0), iconOffsets())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The kept copy and the merge window take the edits from here: one document, each letter once.
   */
  @Test
  fun unconfirmedTextOfAFileInTwoEditorsIsKeptOnce() {
    openFile()
    openSecond()
    session.type('x')
    session.type('y')
    fakeBackend.settle()
    assertEquals("xy$text", session.state.value.editors.single().text)
    var unconfirmed: List<UnconfirmedFile>? = null
    fakeBackend.connection.askUnconfirmedEdits { unconfirmed = it }
    fakeBackend.settle()
    val file = checkNotNull(unconfirmed).single()
    assertEquals(path, file.path)
    assertEquals(listOf("xy"), file.edits.map { it.text })
    assertEquals(text, file.base)
    assertEquals("xy$text", file.result)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The backend runs Backspace and other actions only in the editor of the selected composite, so
   * it must hear which of a file's composites is used now, also when the tab stays the same.
   */
  @Test
  fun theBackendHearsWhichEditorOfTheFileIsUsed() {
    openFile()
    val selected = CopyOnWriteArrayList<Int?>()
    val second = composite.copyWithIndex(25)
    fakeBackend.backend { protocol ->
      val fileEditors = protocol.solutionFor(project).fileEditorsModel
      fileEditors.selectionChanged.advise(Lifetime.Eternal) { event ->
        selected += event.newEditorId?.compositeId?.index
      }
      protocol.addComposite(composite.fileId, second)
    }
    fakeBackend.settle()
    openSecond()
    fakeBackend.backend { it.setCompositeEditor(second, 25) }
    fakeBackend.settle()
    assertEquals(25, selected.lastOrNull())
    fakeBackend.backend {
      it.solutionFor(project).fileEditorsModel.backendDeferredComposites.remove(second)
    }
    fakeBackend.settle()
    assertEquals(24, selected.last())
  }

  /** Split Right on the open file; the backend's second editor is there when [arrives]. */
  private fun splitRight(
    arrives: Boolean = true,
    split: () -> Unit = {
      session.splitEditor(session.state.value.splitters.currentId, path, stacked = false)
    },
  ) {
    val second = composite.copyWithIndex(25)
    fakeBackend.backend { protocol ->
      protocol.solutionFor(project).fileEditorsModel.requestComposite.set { _ ->
        protocol.addComposite(composite.fileId, second)
        SuccessfulRequestComposite(second)
      }
    }
    split()
    fakeBackend.settle()
    if (!arrives) return
    openSecond()
    fakeBackend.backend { it.setCompositeEditor(second, 25) }
    fakeBackend.settle()
  }

  private fun caretIn(window: Int) = session.state.value.editorIn(window, path)?.caret

  private fun textIn(window: Int) = session.state.value.editorIn(window, path)?.text

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Split Right shows the file twice, with one text and a caret for each window.
   */
  @Test
  fun aSplitFileHasACaretInEachWindow() {
    openFile()
    val first = session.state.value.splitters.currentId
    session.type('a')
    session.type('b')
    fakeBackend.settle()
    splitRight()
    val state = session.state.value
    val second = state.splitters.currentId
    assertEquals(2, state.splitters.windowsWith(path).size)
    assertEquals(listOf(path), state.editors.map { it.path })
    assertEquals(listOf(2, 2), listOf(caretIn(first), caretIn(second)), "the caret came along")

    session.type('c')
    fakeBackend.settle()
    assertEquals(listOf("abc$text", "abc$text"), listOf(textIn(first), textIn(second)))
    assertEquals(3, caretIn(second))

    session.selectWindow(first)
    fakeBackend.settle()
    assertEquals(2, caretIn(first))
    session.type('d')
    fakeBackend.settle()
    assertEquals(listOf("abdc$text", "abdc$text"), listOf(textIn(first), textIn(second)))
    assertEquals(listOf(3, 4), listOf(caretIn(first), caretIn(second)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The new window types at once, in the editor of the old one until its own is there.
   */
  @Test
  fun typingDoesNotWaitForTheSecondEditor() {
    openFile()
    val first = session.state.value.splitters.currentId
    splitRight(arrives = false)
    session.type('x')
    session.selectWindow(first)
    session.type('y')
    fakeBackend.settle()
    assertEquals("xy$text", textIn(first))
    assertEquals("xy$text", textIn(session.state.value.splitters.orderedWindows.last().id))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Going to the other window tells the backend its editor, both files stay visible, and closing a
   * window's tab gives back only that window's composite.
   */
  @Test
  fun theBackendFollowsTheWindows() {
    openFile()
    val first = session.state.value.splitters.currentId
    val selected = CopyOnWriteArrayList<Int?>()
    fakeBackend.backend { protocol ->
      protocol.solutionFor(project).fileEditorsModel.selectionChanged.advise(Lifetime.Eternal) {
        selected += it.newEditorId?.compositeId?.index
      }
    }
    fakeBackend.settle()
    splitRight()
    val second = session.state.value.splitters.currentId
    assertEquals(25, selected.lastOrNull())
    assertEquals(mapOf(24 to true, 25 to true), visible())
    session.selectWindow(first)
    fakeBackend.settle()
    assertEquals(24, selected.last())
    assertEquals(mapOf(24 to true, 25 to true), visible())

    session.closeEditor(path, second)
    fakeBackend.settle()
    assertEquals(mapOf(24 to true), visible())
    assertEquals(listOf(first), session.state.value.splitters.windowsWith(path).map { it.id })
    assertEquals(emptyMap(), session.state.value.windowEditors)
    session.type('z')
    fakeBackend.settle()
    assertEquals("z$text", textIn(first))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/822
   *
   * Going to the other window changes nothing on screen, so the backend counted no activity and its
   * Structure window stayed on the old file. The event comes after the new selection, and only
   * while Ideate has the focus.
   */
  @Test
  fun goingToTheOtherWindowCountsAsActivityOnTheBackend() {
    openFile()
    val first = session.state.value.splitters.currentId
    val heard = CopyOnWriteArrayList<Any?>()
    fakeBackend.backend { protocol ->
      val solution = protocol.solutionFor(project)
      solution.fileEditorsModel.selectionChanged.advise(Lifetime.Eternal) {
        heard += it.newEditorId?.compositeId?.index
      }
      solution.ideFrameSynchronizerModel.transferEvent.advise(Lifetime.Eternal) {
        heard += (it as LxWindowEvent).type
      }
    }
    fakeBackend.settle()
    splitRight()
    val second = session.state.value.splitters.currentId
    session.setFrameFocused(true)
    fakeBackend.settle()
    heard.clear()
    session.selectWindow(first)
    fakeBackend.settle()
    assertEquals(listOf<Any?>(24, LxWindowEventType.GainedFocus), heard)
    session.selectWindow(first)
    session.type('x')
    fakeBackend.settle()
    assertEquals(2, heard.size, "only a change of the editor counts, not a key")

    session.setFrameFocused(false)
    fakeBackend.settle()
    heard.clear()
    session.selectWindow(second)
    fakeBackend.settle()
    assertEquals(listOf<Any?>(25), heard)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * "Module JDK is not defined" was one panel for both windows: the second one showed a gap, or a
   * piece of the first one's. Each editor has a panel of its own.
   */
  @Test
  fun eachWindowShowsItsOwnStrip() {
    openFile()
    val first = session.state.value.splitters.currentId
    addStrip(composite, 21)
    assertEquals(listOf(21), stripsIn(first))
    splitRight(arrives = false)
    val second = session.state.value.splitters.currentId
    assertEquals(listOf(21), stripsIn(first))
    assertEquals(emptyList(), stripsIn(second))
    openSecond()
    fakeBackend.backend { it.setCompositeEditor(composite.copyWithIndex(25), 25) }
    addStrip(composite.copyWithIndex(25), 22)
    assertEquals(listOf(21) to listOf(22), stripsIn(first) to stripsIn(second))
    session.closeEditor(path, second)
    fakeBackend.settle()
    assertEquals(listOf(21), stripsIn(first))
  }

  private fun stripsIn(window: Int) = session.state.value.stripsIn(window, path).map { it.panel.id }

  private fun addStrip(compositeId: RdFileEditorCompositeId, luxId: Int) {
    fakeBackend.backend { protocol ->
      protocol.addLuxPanel(luxId).preferredSize.set(LxSize(716, 39))
      val editor =
        protocol
          .solutionFor(project)
          .fileEditorsModel
          .backendDeferredComposites[compositeId]!!
          .model
          .valueOrNull!!
          .editors
          .single()
      val added = TopBottomComponentUpdateType.ADD
      editor.model.topBottomComponentsUpdates.set(
        arrayOf(TopBottomComponentUpdate(added, "strip", BeneluxView(luxId), true)),
      )
    }
    fakeBackend.settle()
  }

  private fun window(
    caret: Int,
    isCurrent: Boolean,
    layout: TabPreview? = null,
    pinned: Boolean = false,
  ): WorkspaceWindow {
    val position = TextPosition(0, caret)
    val saved = WorkspaceCaret(position, position, position)
    val tab =
      WorkspaceTab(path, current = true, caret = saved, pinned = pinned, previewLayout = layout)
    return WorkspaceWindow(listOf(tab), isCurrent)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A saved split is there again before the file's text is, with the part used last and a caret in
   * each part. Before, everything came back in one part.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/851
   *
   * The tab is pinned only in the part it was pinned in.
   */
  @Test
  fun aSavedSplitComesBack() {
    val saved =
      SplitTree.Split(
        stacked = true,
        SplitTree.Part(window(3, isCurrent = false)),
        SplitTree.Part(window(10, isCurrent = true, pinned = true)),
        0.3f,
      )
    slot.saveTabs("p-demo", saved)
    val second = CompletableDeferred<RdFileEditorCompositeId>()
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
      var asked = 0
      solution.fileEditorsModel.requestComposite.set { _ ->
        val answer = if (asked++ == 0) composite else composite.copyWithIndex(25)
        if (answer != composite) second.complete(answer)
        protocol.addComposite(composite.fileId, answer)
        SuccessfulRequestComposite(answer)
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", initialFile = path, savedEditors = slot)
    fakeBackend.settle()
    val early = session.state.value
    val root = early.splitters.root as SplitTree.Split
    assertEquals(true to 0.3f, root.stacked to root.proportion)
    assertEquals(root.parts()[1], early.splitters.currentId)
    assertEquals(setOf(path), early.awaited)
    val pinned = early.splitters.orderedWindows.map { it.pinned }
    assertEquals(listOf(emptySet(), setOf(path)), pinned)

    fakeBackend.backend { protocol ->
      documentId =
        protocol.openDocument(
          project,
          path,
          text,
          fileId = RdFileIdNew(7, 7, 0),
          withCaret = true,
          withMarkup = true,
        )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    openSecond()
    fakeBackend.backend { it.setCompositeEditor(second.getCompleted(), 25) }
    fakeBackend.settle()
    val (first, last) = root.parts()
    assertEquals(root, session.state.value.splitters.root)
    assertEquals(emptySet(), session.state.value.awaited)
    assertEquals(listOf(3, 10), listOf(caretIn(first), caretIn(last)))

    session.moveSplitDivider(session.state.value.splitters.root.let { first to last }, 0.6f)
    Thread.sleep(ClientSession.SAVE_DELAY_MS + 500)
    fakeBackend.settle()
    assertEquals(
      saved.copy(proportion = 0.6f),
      slot.readTabs(project.value)?.map { part ->
        part.copy(tabs = part.tabs.map { it.copy(url = null, relativeCaretPosition = null) })
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A part whose only file is gone goes too, instead of staying empty.
   */
  @Test
  fun aPartWhoseFileIsGoneIsNotRestored() {
    val gone = "/home/demo/Gone.java"
    slot.saveTabs(
      "p-demo",
      SplitTree.Split(
        stacked = false,
        SplitTree.Part(WorkspaceWindow(listOf(WorkspaceTab(gone, current = true)))),
        SplitTree.Part(window(4, isCurrent = true)),
        0.5f,
      ),
    )
    openFile(missing = gone)
    val state = session.state.value
    assertEquals(1, state.splitters.windows.size)
    assertEquals(listOf(path), state.splitters.currentWindow.paths)
    assertEquals(emptySet(), state.awaited)
    assertEquals(4, caretIn(state.splitters.currentId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/977
   *
   * The backend kept the file's editor, so it comes before the VFS's answer names it: its
   * placeholder went to the current part and stayed there as a tab too many. The restored tab is
   * the file's tab.
   */
  @Test
  fun aTabTheBackendKeptComesBackOnce() {
    val other = "/home/demo/Other.java"
    val shared =
      WorkspaceWindow(listOf(WorkspaceTab(other, current = true), WorkspaceTab(path)), true)
    slot.saveTabs(
      "p-demo",
      SplitTree.Split(
        stacked = false,
        SplitTree.Part(window(4, isCurrent = false)),
        SplitTree.Part(shared),
        0.5f,
      ),
    )
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24, known = mutableMapOf(other to 8))
      protocol.addComposite(RdFileIdNew(7, 7, 0), composite)
      protocol.openDocument(project, path, text, fileId = RdFileIdNew(7, 7, 0), withCaret = true)
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", savedEditors = slot)
    fakeBackend.settle()
    val splitters = session.state.value.splitters
    assertEquals(
      listOf(listOf(path), listOf(other, path)),
      splitters.orderedWindows.map { it.paths },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Shift+Enter on a found line: the file is there in the window on the right, at that line, and
   * the other window's caret stays. A second one goes to the window that is there.
   */
  @Test
  fun aFoundPlaceOpensInTheRightSplit() {
    openFile()
    val first = session.state.value.splitters.currentId
    session.type('a')
    fakeBackend.settle()
    splitRight { session.openSelected(path, 7, 0, inRightSplit = true) }
    val second = session.state.value.splitters.currentId
    assertEquals(2, session.state.value.splitters.windowsWith(path).size)
    assertEquals(listOf(1, 7), listOf(caretIn(first), caretIn(second)))

    session.selectWindow(first)
    session.openSelected(path, 3, 0, inRightSplit = true)
    fakeBackend.settle()
    assertEquals(second, session.state.value.splitters.currentId)
    assertEquals(2, session.state.value.splitters.windows.size)
    assertEquals(listOf(1, 3), listOf(caretIn(first), caretIn(second)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A file that wasn't open shows in the right window only, before its text is there.
   */
  @Test
  fun aNewFileOpensInTheRightSplit() {
    openFile()
    val other = "/home/demo/Other.java"
    session.open(other, inRightSplit = true)
    fakeBackend.settle()
    val splitters = session.state.value.splitters
    assertEquals(listOf(listOf(path), listOf(other)), splitters.orderedWindows.map { it.paths })
    assertEquals(other, splitters.currentWindow.selected)
  }

  /** A second file in the current window, with an editor of its own. */
  private fun openOther(): String {
    val other = "/home/demo/Other.java"
    lateinit var otherComposite: RdFileEditorCompositeId
    fakeBackend.backend { otherComposite = it.answerFileOpen(project, other, 8, 26) }
    session.open(other)
    fakeBackend.settle()
    fakeBackend.backend {
      it.openDocument(project, other, "class Other {}", fileId = RdFileIdNew(8, 8, 0))
      it.setCompositeEditor(otherComposite, 26)
    }
    fakeBackend.settle()
    return other
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/849
   *
   * Text dragged from one file's editor to another's: the deletion goes to the first file, and only
   * when the backend has taken the insertion.
   */
  @Test
  fun textDroppedInAnotherFileIsMoved() {
    openFile()
    val other = openOther()
    val requests = CopyOnWriteArrayList<RdRequestHolder>()
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) {
        requests += it.requests
      }
    }
    fun file(at: String) = session.state.value.editors.first { it.path == at }
    val from = file(path).copy(selectionStart = 0, selectionEnd = 3)
    val dragged = text.take(3)
    session.dropText(TextDropBetween(from, file(other), 6, copies = false))
    fakeBackend.settle()
    assertEquals("class ${dragged}Other {}", file(other).text)
    assertEquals(text, file(path).text, "deleted before the answer")

    val asked = requests.toList()
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.requestResponseModel.responsesWithTime.fire(
        RdResponses(
          asked.map {
            RdSuccessResponse((it.request as? RdApplyPatchRequest)?.patch, it.requestId)
          },
          0,
        ),
      )
    }
    fakeBackend.settle()
    assertEquals(text.drop(3), file(path).text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/763
   *
   * A file open in two parts, and a third one is current: whichever of the file's two editors the
   * backend asks for, e.g. from Go to File, the file is shown. With one of them nothing happened.
   */
  @Test
  fun theBackendShowsAFileOpenInTwoParts() {
    openFile()
    splitRight()
    val other = openOther()
    val current = session.state.value.splitters.currentId
    session.dropTab(current, other, TabDrop(current, side = DropSide.RIGHT), copy = false)
    fakeBackend.settle()
    val third = session.state.value.splitters.currentId
    assertEquals(listOf(other), session.state.value.splitters.currentWindow.paths)
    for (asked in listOf(composite, composite.copyWithIndex(25))) {
      session.selectWindow(third)
      fakeBackend.settle()
      fakeBackend.backend { protocol ->
        val open = protocol.solutionFor(project).fileEditorsModel.backendDeferredComposites
        open[asked]!!
          .model
          .valueOrNull!!
          .openWithFocus
          .set(OpenWithFocusRequest(asked.index, true, true, null, false, false, false))
      }
      fakeBackend.settle()
      assertEquals(path, session.state.value.selectedEditor, "asked for editor ${asked.index}")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * A tab let go on an edge moves into a window of its own there, one dropped in its row changes
   * places, and the order is kept for the next start.
   */
  @Test
  fun aDraggedTabMoves() {
    openFile()
    val other = openOther()
    val first = session.state.value.splitters.currentId
    fun tabs() = session.state.value.splitters.orderedWindows.map { it.paths }
    assertEquals(listOf(listOf(path, other)), tabs())

    session.dropTab(first, other, TabDrop(first, index = 0), copy = false)
    fakeBackend.settle()
    assertEquals(listOf(listOf(other, path)), tabs())
    assertEquals(listOf(other, path), session.state.value.editors.map { it.path })

    session.dropTab(first, path, TabDrop(first, side = DropSide.LEFT), copy = false)
    fakeBackend.settle()
    assertEquals(listOf(listOf(path), listOf(other)), tabs())
    assertEquals(path, session.state.value.splitters.currentWindow.selected)
    // Its editor went along: typing works at once.
    session.type('x')
    fakeBackend.settle()
    assertEquals("x$text", textIn(session.state.value.splitters.currentId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * With the copy key the file is in both windows, with an editor of the backend for each.
   */
  @Test
  fun aTabDraggedWithTheCopyKeyIsInBothWindows() {
    openFile()
    val first = session.state.value.splitters.currentId
    openOther()
    splitRight {
      session.dropTab(first, path, TabDrop(first, side = DropSide.RIGHT), copy = true)
    }
    val second = session.state.value.splitters.currentId
    assertEquals(
      listOf(first, second),
      session.state.value.splitters.windowsWith(path).map { it.id },
    )
    session.type('x')
    fakeBackend.settle()
    assertEquals("x$text", textIn(second))
    assertEquals(1, caretIn(second))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * A terminal is one component: with the copy key it moves too, and no blank tab stays behind
   * (deviation D97).
   */
  @Test
  fun aTerminalDraggedWithTheCopyKeyMoves() {
    openFile()
    session.openTerminal()
    fakeBackend.settle()
    val id = session.state.value.terminals.single().id
    session.moveTerminalToEditor(id)
    fakeBackend.settle()
    val first = session.state.value.splitters.currentId
    val terminal = terminalEditorPath(id)
    session.dropTab(first, terminal, TabDrop(first, side = DropSide.RIGHT), copy = true)
    fakeBackend.settle()
    assertEquals(
      listOf(listOf(path), listOf(terminal)),
      session.state.value.splitters.orderedWindows.map { it.paths },
    )
    assertEquals(id, session.state.value.terminals.single().id)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * The backend closed the file, or a window went away, while the tab was dragged.
   */
  @Test
  fun aTabDroppedTooLateChangesNothing() {
    openFile()
    val before = session.state.value.splitters
    session.dropTab(before.currentId, "/home/demo/Gone.java", TabDrop(before.currentId), false)
    session.dropTab(before.currentId, path, TabDrop(99, side = DropSide.LEFT), false)
    fakeBackend.settle()
    assertEquals(before, session.state.value.splitters)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Shift+Enter in Search Everywhere: the backend opens the file and asks for the right split. The
   * request's mode was not looked at, so the file came up in the current window.
   */
  @Test
  fun theBackendOpensInTheRightSplit() {
    openFile()
    val first = session.state.value.splitters.currentId
    val second = composite.copyWithIndex(25)
    fakeBackend.backend { protocol ->
      protocol.addComposite(
        composite.fileId,
        second,
        requestFocus = true,
        selectAsCurrent = true,
        openMode = OpenModeModel.RIGHT_SPLIT,
      )
    }
    openSecond()
    fakeBackend.backend { it.setCompositeEditor(second, 25) }
    fakeBackend.settle()
    val splitters = session.state.value.splitters
    assertEquals(listOf(listOf(path), listOf(path)), splitters.orderedWindows.map { it.paths })
    assertEquals(splitters.orderedWindows.last().id, splitters.currentId)
    assertEquals(mapOf(24 to true, 25 to true), visible())
    session.type('x')
    fakeBackend.settle()
    assertEquals(listOf(0, 1), listOf(caretIn(first), caretIn(splitters.currentId)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * For a file that is open already the backend sends the request on the editor it has. The tab
   * went to the right window instead of being in both.
   */
  @Test
  fun theBackendOpensAnOpenFileInTheRightSplit() {
    openFile()
    splitRight {
      fakeBackend.backend { protocol ->
        val open = protocol.solutionFor(project).fileEditorsModel.backendDeferredComposites
        open[composite]!!
          .model
          .valueOrNull!!
          .openWithFocus
          .set(
            OpenWithFocusRequest(1, true, true, OpenModeModel.RIGHT_SPLIT, false, false, false),
          )
      }
    }
    val splitters = session.state.value.splitters
    assertEquals(listOf(listOf(path), listOf(path)), splitters.orderedWindows.map { it.paths })
    assertEquals(splitters.orderedWindows.last().id, splitters.currentId)
    assertEquals(mapOf(24 to true, 25 to true), visible())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Move to Opposite Group closes the tab here, Open in Opposite Group keeps it, and Change
   * Splitter Orientation turns the split.
   */
  @Test
  fun theTabMenusOppositeGroupActions() {
    openFile()
    session.open("/home/demo/Other.java", inRightSplit = true)
    fakeBackend.settle()
    val (left, right) = session.state.value.splitters.orderedWindows.map { it.id }
    fun paths() =
      session.state.value.splitters.orderedWindows.map { window ->
        window.paths.map { it.substringAfterLast('/') }
      }
    session.runSplitAction(SplitActions.OPEN_OPPOSITE.id, left, path)
    fakeBackend.settle()
    assertEquals(listOf(listOf("Main.java"), listOf("Other.java", "Main.java")), paths())
    session.runSplitAction(SplitActions.CHANGE_ORIENTATION.id, left, path)
    fakeBackend.settle()
    assertEquals(true, (session.state.value.splitters.root as SplitTree.Split).stacked)
    session.runSplitAction(SplitActions.MOVE_OPPOSITE.id, left, path)
    fakeBackend.settle()
    // Other.java has no text yet, so its tab is the last.
    assertEquals(listOf(listOf("Main.java", "Other.java")), paths())
    assertEquals(right, session.state.value.splitters.currentId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The window closed within a second of the last change: the place was the one of before.
   */
  @Test
  fun aChangeJustBeforeTheEndIsSaved() {
    openFile()
    session.type('x')
    session.stop()
    fakeBackend.settle()
    val tab = checkNotNull(slot.readTabs(project.value)).parts().single().tabs.single()
    assertEquals(1, tab.caret?.position?.column)
  }

  private fun visible(): Map<Int, Boolean?> {
    lateinit var visible: Map<Int, Boolean?>
    fakeBackend.backend { protocol ->
      visible =
        protocol
          .solutionFor(project)
          .fileEditorsModel
          .backendDeferredComposites
          .map { (id, deferred) -> id.index to deferred.model.valueOrNull?.visible?.valueOrNull }
          .toMap()
    }
    return visible
  }

  private fun RdFileEditorCompositeId.copyWithIndex(index: Int) =
    RdFileEditorCompositeId(fileId, clientId, index, projectId)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/804
   *
   * A file renamed or moved in the backend keeps its tab, in both windows, and what was typed
   * belongs to the new path. The tab kept the old one.
   */
  @Test
  fun aRenamedFileKeepsItsTabsUnderTheNewPath() {
    openFile()
    val close = openSecond()
    session.type('x')
    fakeBackend.settle()
    val before = session.state.value
    val moved = "/home/demo/store/Renamed.java"
    fakeBackend.backend { it.renameFile(7, moved) }
    fakeBackend.settle()
    val state = session.state.value
    assertEquals(listOf(moved), state.editors.map { it.path })
    assertEquals("x$text", state.editors.single().text)
    assertEquals(moved, state.selectedEditor)
    assertEquals(before.splitters.rename(path, moved), state.splitters)
    assertEquals(emptyList(), state.windowEditors.keys.filter { it.path == path })
    assertEquals(before.windowEditors.size, state.windowEditors.size)

    session.type('y')
    fakeBackend.settle()
    var unconfirmed: List<UnconfirmedFile>? = null
    fakeBackend.connection.askUnconfirmedEdits { unconfirmed = it }
    fakeBackend.settle()
    val file = checkNotNull(unconfirmed).single()
    assertEquals(moved, file.path)
    assertEquals("xy$text", file.result)

    fakeBackend.backend { close() }
    fakeBackend.settle()
    assertEquals(listOf(moved), session.state.value.editors.map { it.path })
  }

  /** Open Tab in New Window on the open file; the id of the dock. */
  private fun openInDock(): Int {
    splitRight { session.openInNewWindow(path) }
    return session.state.value.splitters.docked.keys.single()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1156
   *
   * An editor's own window has no navigation bar, so its menu has no row for it.
   */
  @Test
  fun onlyTheMainWindowsEditorMenuHasTheNavigationBar() {
    openFile()
    fakeBackend.backend {
      it.answerToolbarGroups(
        mapOf(
          "EditorPopupMenu" to listOf("EditorPopupMenu.GoTo"),
          "EditorPopupMenu.GoTo" to listOf("GotoDeclaration"),
        ),
      )
    }
    fun rows(): List<String> {
      session.editorMenu()
      fakeBackend.settle()
      return checkNotNull(session.state.value.contextMenu?.entries).map { (it as MenuItem).label }
    }
    assertEquals(listOf("Navigation Bar", "GotoDeclaration"), rows())
    openInDock()
    assertEquals(listOf("GotoDeclaration"), rows())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The tab stays in the main window; the X of the new one closes only the tab there.
   */
  @Test
  fun aFileOpensInAWindowOfItsOwnAndStays() {
    openFile()
    val main = session.state.value.splitters.currentId
    val dock = openInDock()
    session.type('a')
    fakeBackend.settle()
    val dockWindow = session.state.value.splitters.currentId
    assertEquals(listOf("a$text", "a$text"), listOf(textIn(main), textIn(dockWindow)))

    session.closeDock(dock)
    fakeBackend.settle()
    val state = session.state.value
    assertEquals(emptyMap(), state.splitters.docked)
    assertEquals(main, state.splitters.currentId)
    assertEquals(listOf(path), state.editors.map { it.path })
    assertEquals("a$text", state.editors.single().text)
    session.type('b')
    fakeBackend.settle()
    assertEquals("ba$text", session.state.value.editors.single().text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The letters typed in the new window aren't confirmed yet when its X is clicked.
   */
  @Test
  fun closingTheNewWindowKeepsUnconfirmedLetters() {
    openFile()
    val dock = openInDock()
    session.type('x')
    session.type('y')
    session.closeDock(dock)
    fakeBackend.settle()
    var unconfirmed: List<UnconfirmedFile>? = null
    fakeBackend.connection.askUnconfirmedEdits { unconfirmed = it }
    fakeBackend.settle()
    assertEquals("xy$text", checkNotNull(unconfirmed).single().result)
  }

  private val somewhere = DockPlace(WindowBounds(10, 20, 700, 500), null)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The main window's only tab is dragged out while its letters aren't confirmed yet, and then back
   * in: nothing typed is lost, and the empty window closes.
   */
  @Test
  fun aTabDraggedOutAndBackKeepsUnconfirmedLetters() {
    openFile()
    val main = session.state.value.splitters.currentId
    session.type('x')
    session.type('y')
    session.dropTabOutside(main, path, somewhere, copy = false)
    fakeBackend.settle()
    val out = session.state.value.splitters
    assertEquals(listOf(emptyList(), listOf(path)), out.orderedWindows.map { it.paths })
    assertEquals(somewhere, session.dockPlaces[out.docked.keys.single()]?.invoke())
    assertEquals("xy$text", textIn(out.currentId))

    session.dropTab(out.currentId, path, TabDrop(main), copy = false)
    fakeBackend.settle()
    val back = session.state.value.splitters
    assertEquals(emptyMap(), back.docked)
    assertEquals(listOf(path), back.window(main).paths)
    var unconfirmed: List<UnconfirmedFile>? = null
    fakeBackend.connection.askUnconfirmedEdits { unconfirmed = it }
    fakeBackend.settle()
    assertEquals("xy$text", checkNotNull(unconfirmed).single().result)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A pinned tab stays pinned in the window it is dragged out into, and back in the first one.
   */
  @Test
  fun aPinnedTabDraggedOutStaysPinned() {
    openFile()
    val main = session.state.value.splitters.currentId
    session.pinTab(main, path, true)
    session.dropTabOutside(main, path, somewhere, copy = false)
    fakeBackend.settle()
    val out = session.state.value.splitters
    assertEquals(listOf(emptySet(), setOf(path)), out.orderedWindows.map { it.pinned })

    session.dropTab(out.currentId, path, TabDrop(main), copy = false)
    fakeBackend.settle()
    assertEquals(setOf(path), session.state.value.splitters.window(main).pinned)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * With the copy key a file stays in the window it is dragged out of; a terminal moves all the
   * same (deviation D97) and goes on running.
   */
  @Test
  fun theCopyKeyLeavesAFileButNoTerminal() {
    openFile()
    val main = session.state.value.splitters.currentId
    session.openTerminal()
    fakeBackend.settle()
    val id = session.state.value.terminals.single().id
    session.moveTerminalToEditor(id)
    fakeBackend.settle()
    val terminal = terminalEditorPath(id)
    session.dropTabOutside(main, terminal, somewhere, copy = true)
    fakeBackend.settle()
    splitRight { session.dropTabOutside(main, path, somewhere, copy = true) }
    assertEquals(
      listOf(listOf(path), listOf(terminal), listOf(path)),
      session.state.value.splitters.orderedWindows.map { it.paths },
    )
    assertEquals(id, session.state.value.terminals.single().id)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/833
   *
   * A terminal alone in a window of its own goes back to the Terminal window: its own window closes
   * and the terminal goes on running, in the cell that was active.
   */
  @Test
  fun aTerminalOutOfItsOwnWindowClosesThatOne() {
    openFile()
    val main = session.state.value.splitters.currentId
    repeat(2) { session.openTerminal() }
    fakeBackend.settle()
    val (stays, id) = session.state.value.terminals.map { it.id }
    session.moveTerminalToEditor(id)
    fakeBackend.settle()
    session.dropTabOutside(main, terminalEditorPath(id), somewhere, copy = false)
    fakeBackend.settle()
    assertEquals(1, session.state.value.splitters.docked.size)

    session.moveTerminalToToolWindow(id)
    fakeBackend.settle()
    val after = session.state.value
    assertEquals(0, after.splitters.docked.size)
    assertEquals(listOf(listOf(path)), after.splitters.orderedWindows.map { it.paths })
    assertEquals(listOf(stays, id), after.terminalWindowTabs.map { it.id })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * While the focus is in a dock, a restart still brings back the main window's tab and caret, and
   * not a file only the dock shows.
   */
  @Test
  fun onlyTheMainWindowIsSaved() {
    openFile()
    val main = session.state.value.splitters.currentId
    session.openInNewWindow("/home/demo/Other.java")
    fakeBackend.settle()
    val state = session.state.value
    assertEquals(listOf("/home/demo/Other.java"), state.splitters.currentWindow.paths)
    val saved = SavedScreen.of(state, emptyMap()).toState()
    assertEquals(listOf(path), saved.editors.map { it.path })
    assertEquals(listOf(main, path), listOf(saved.splitters.currentId, saved.selectedEditor))
    assertEquals(emptyMap(), saved.splitters.docked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The connection ends while the focus is in a dock: what was typed there is named and kept.
   */
  @Test
  fun aLostConnectionKeepsWhatWasTypedInTheNewWindow() {
    openFile()
    openInDock()
    session.type('x')
    fakeBackend.settle()
    fakeBackend.connection.connectionLost(IOException("gone")) {}
    fakeBackend.settle()
    val lost = fakeBackend.connection.lostFiles.flatMap { it.edits }
    assertEquals(listOf(LostEdit("Main.java", 1, "x")), lost)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The backend asks for a window of its own (`OpenMode.NEW_WINDOW`); without docks, as on Android,
   * the file opens in the window there is.
   */
  @Test
  fun theBackendOpensInANewWindow() {
    openFile()
    backendOpensInANewWindow()
    val splitters = session.state.value.splitters
    assertEquals(listOf(listOf(path), listOf(path)), splitters.orderedWindows.map { it.paths })
    assertEquals(splitters.docked.keys.single(), splitters.activeDock)
    assertEquals(mapOf(24 to true, 25 to true), visible())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/738 */
  @Test
  fun theBackendsNewWindowIsATabWithoutDocks() {
    openFile(savedEditors = slot(opensWindows = false))
    backendOpensInANewWindow()
    val splitters = session.state.value.splitters
    assertEquals(listOf(listOf(path)), splitters.orderedWindows.map { it.paths })
    assertEquals(emptyMap(), splitters.docked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The backend refuses a letter typed in the dock after its X was clicked: only that one goes, and
   * the main window's tab shows the other.
   */
  @Test
  fun aRefusedLetterLeavesTheOtherAfterTheWindowClosed() {
    openFile()
    val dock = openInDock()
    val sent = CopyOnWriteArrayList<Long>()
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) { requests ->
        sent += requests.requests.filter { it.request is RdTypeKeyRequest }.map { it.requestId }
      }
    }
    session.type('x')
    session.type('y')
    session.closeDock(dock)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.requestResponseModel.responsesWithTime.fire(
        RdResponses(listOf(RdFailureResponse("refused", sent.first())), 0),
      )
    }
    fakeBackend.settle()
    val state = session.state.value
    assertEquals(emptyMap(), state.splitters.docked)
    assertEquals("y$text", textIn(state.splitters.currentId))
  }

  private val dockPlace =
    DockPlace(WindowBounds(264, 175, 1200, 800), WindowBounds(0, 33, 1728, 1084))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The new window, its caret and its place are kept when the session ends, not before: an app that
   * was killed leaves nothing. A closed window is gone at the next end.
   */
  @Test
  fun theNewWindowIsKeptWhenTheSessionEnds() {
    openFile()
    val dock = openInDock()
    session.dockPlaces[dock] = { dockPlace }
    session.type('a')
    fakeBackend.settle()
    Thread.sleep(ClientSession.SAVE_DELAY_MS + 500)
    fakeBackend.settle()
    assertEquals(emptyList(), slot.readDocks(project.value))

    session.stop()
    fakeBackend.settle()
    val saved = slot.readDocks(project.value).single()
    assertEquals("1" to dockPlace.bounds, saved.id to saved.place?.bounds)
    val tab = saved.tabs.parts().single().tabs.single()
    assertEquals(listOf(path, 1), listOf(tab.path, tab.caret?.position?.column))
    assertEquals(path, slot.readTabs(project.value)?.parts()?.single()?.tabs?.single()?.path)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * After a restart the window is back with its own caret and place, the main window has the focus
   * until the new one takes it, and closing it takes it out of the file at the next end.
   */
  @Test
  fun aSavedWindowComesBack() {
    slot.saveTabs("p-demo", SplitTree.Part(window(3, isCurrent = true)))
    slot.saveDocks(
      "p-demo",
      listOf(WorkspaceDock(null, SplitTree.Part(window(10, isCurrent = false)), dockPlace)),
    )
    val second = reopen(slot)
    openSecond()
    fakeBackend.backend { it.setCompositeEditor(second.getCompleted(), 25) }
    fakeBackend.settle()
    val splitters = session.state.value.splitters
    val (dock, tree) = splitters.docked.entries.single()
    assertEquals(dockPlace.bounds, session.dockPlaces[dock]?.invoke()?.bounds)
    assertEquals(null, splitters.activeDock)
    assertEquals(
      listOf(3, 10),
      listOf(caretIn(splitters.currentId), caretIn(tree.parts().single())),
    )

    session.closeDock(dock)
    fakeBackend.settle()
    session.stop()
    fakeBackend.settle()
    assertEquals(emptyList(), slot.readDocks("p-demo"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * Every tab of the main window was closed, the new window had the only one.
   */
  @Test
  fun aSavedWindowComesBackBesideAnEmptyMainWindow() {
    slot.saveTabs("p-demo", SplitTree.Part(WorkspaceWindow(emptyList())))
    slot.saveDocks(
      "p-demo",
      listOf(WorkspaceDock(null, SplitTree.Part(window(10, isCurrent = false)), dockPlace)),
    )
    reopen(slot, initialFile = null)
    val splitters = session.state.value.splitters
    assertEquals(listOf(emptyList(), listOf(path)), splitters.orderedWindows.map { it.paths })
    assertEquals(10, caretIn(splitters.docked.keys.single()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * Android can't show the window (D96) and leaves it for the next start on a desktop.
   */
  @Test
  fun aSavedWindowStaysWhereItCannotBeShown() {
    slot.saveTabs("p-demo", SplitTree.Part(window(3, isCurrent = true)))
    val dock = WorkspaceDock(null, SplitTree.Part(window(10, isCurrent = false)), dockPlace)
    slot.saveDocks("p-demo", listOf(dock))
    val before = slot.readDocks("p-demo")
    reopen(slot(opensWindows = false))
    assertEquals(emptyMap(), session.state.value.splitters.docked)
    session.stop()
    fakeBackend.settle()
    assertEquals(1, before.size)
    assertEquals(before, slot.readDocks("p-demo"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The session that takes over after a lost connection reads the windows from the file.
   */
  @Test
  fun aLostConnectionKeepsTheNewWindow() {
    openFile()
    val dock = openInDock()
    session.dockPlaces[dock] = { dockPlace }
    fakeBackend.connection.connectionLost(IOException("gone")) {}
    fakeBackend.settle()
    assertEquals(1, slot.readDocks(project.value).size)
  }

  /** The project opens with what [savedEditors] has; the backend's second editor of the file. */
  private fun reopen(
    savedEditors: OpenEditors.Slot,
    initialFile: String? = path,
  ): CompletableDeferred<RdFileEditorCompositeId> {
    val second = CompletableDeferred<RdFileEditorCompositeId>()
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
      var asked = 0
      solution.fileEditorsModel.requestComposite.set { _ ->
        val answer = if (asked++ == 0) composite else composite.copyWithIndex(25)
        if (answer != composite) second.complete(answer)
        protocol.addComposite(composite.fileId, answer)
        SuccessfulRequestComposite(answer)
      }
    }
    fakeBackend.settle()
    session =
      fakeBackend.session("/home/demo", initialFile = initialFile, savedEditors = savedEditors)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      documentId =
        protocol.openDocument(
          project,
          path,
          text,
          fileId = RdFileIdNew(7, 7, 0),
          withCaret = true,
          withMarkup = true,
        )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    return second
  }

  private fun backendOpensInANewWindow() {
    val second = composite.copyWithIndex(25)
    fakeBackend.backend { protocol ->
      protocol.addComposite(
        composite.fileId,
        second,
        requestFocus = true,
        selectAsCurrent = true,
        openMode = OpenModeModel.NEW_WINDOW,
      )
    }
    openSecond()
    fakeBackend.backend { it.setCompositeEditor(second, 25) }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1025
   *
   * The client's own "Always show tool window header icons" is in the state once the project is
   * open.
   */
  @Test
  fun `the setting for the header's buttons is read with the project`() {
    openFile(
      savedEditors =
        object : OpenEditors.Slot by slot {
          override fun alwaysShowsHeaderIcons(projectId: String) = true
        },
    )
    assertTrue(session.state.value.toolWindowsState.alwaysShowsHeaderIcons)
  }

  /** With a limit of 2, the tabs left after opening two more files; [change] runs in between. */
  private fun tabsAfterTwoMore(change: () -> Unit): List<String> {
    openFile(
      savedEditors =
        object : OpenEditors.Slot by slot {
          override fun editorTabsOptions(projectId: String) = EditorTabsOptions(limit = 2)
        },
    )
    change()
    for (id in 31..32) {
      val another = "/home/demo/File$id.java"
      lateinit var opened: RdFileEditorCompositeId
      fakeBackend.backend { opened = it.answerFileOpen(project, another, id, id) }
      session.open(another)
      fakeBackend.settle()
      fakeBackend.backend { protocol ->
        protocol.openDocument(project, another, "class A {}", fileId = RdFileIdNew(id, id, 0))
        protocol.setCompositeEditor(opened, id)
      }
      fakeBackend.settle()
    }
    return session.state.value.splitters.currentWindow.paths
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/847
   *
   * A new tab over the limit closes the oldest one, on the backend too.
   */
  @Test
  fun aNewTabOverTheLimitClosesTheOldestOne() {
    val left = tabsAfterTwoMore {}
    assertEquals(listOf("/home/demo/File31.java", "/home/demo/File32.java"), left)
    fakeBackend.backend { protocol ->
      val composites = protocol.solutionFor(project).fileEditorsModel.backendDeferredComposites
      val files = composites.keys.map { (it.fileId as RdFileIdNew).backendId }
      assertEquals(setOf(31, 32), files.toSet())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/847
   *
   * The tab limit must not lose letters: a file the backend hasn't confirmed yet stays open.
   */
  @Test
  fun theTabLimitKeepsAFileWithUnconfirmedLetters() {
    assertEquals(
      listOf(path, "/home/demo/File32.java"),
      tabsAfterTwoMore { session.type('x') },
    )
  }

  /** The titles of the balloons on sorting. */
  private fun sortingBalloons() =
    session.notifications.entries.value.filter {
      it.balloon.title == "Alphabetical tabs order is turned off"
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * A tab dragged while the tabs are sorted stays where it was put, and a balloon says that sorting
   * is off now. "Always keep sorting enabled" keeps it from then on.
   */
  @Test
  fun draggingATabTurnsSortingOff() {
    val slot =
      OpenEditors(
          MemoryText(),
          JetBrainsWorkspace(emptyList(), savedFiles),
          uiChoices = MemoryText(),
        )
        .slot("link")
    openFile(savedEditors = slot)
    val other = openOther()
    val window = session.state.value.splitters.currentId
    fun options() = session.state.value.splitters.options
    fun drag(tab: String, index: Int) {
      session.dropTab(window, tab, TabDrop(window, index = index), copy = false)
      fakeBackend.settle()
    }
    drag(other, 0)
    assertEquals(emptyList(), sortingBalloons(), "sorting was off")
    session.setEditorTabsOptions(options().withSorting(true))
    fakeBackend.settle()
    val sorted = session.state.value.splitters.currentWindow.tabs
    drag(sorted.last(), 0)
    assertEquals(sorted.reversed(), session.state.value.splitters.currentWindow.tabs)
    assertEquals(false, options().sortsAlphabetically)
    assertEquals(false, slot.editorTabsOptions(project.value).sortsAlphabetically)
    sortingBalloons().single().balloon.actions.last().run()
    fakeBackend.settle()
    assertEquals(sorted, session.state.value.splitters.currentWindow.tabs)
    drag(sorted.last(), 0)
    assertEquals(sorted, session.state.value.splitters.currentWindow.tabs)
    assertEquals(true, slot.editorTabsOptions(project.value).alwaysSorts)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * A new order, limit or close button loses no pinned tab and no letters that the backend hasn't
   * confirmed.
   */
  @Test
  fun changedOptionsKeepPinnedTabsAndUnconfirmedLetters() {
    openFile()
    session.type('x')
    val typedIn = path
    val pinned = openOther()
    val window = session.state.value.splitters.currentId
    session.pinTab(window, pinned, true)
    fakeBackend.settle()
    session.setEditorTabsOptions(
      EditorTabsOptions(
        closeButton = CloseButtonPosition.NONE,
        sortsAlphabetically = true,
        limit = 1,
      ),
    )
    fakeBackend.settle()
    assertEquals(setOf(typedIn, pinned), session.state.value.editors.map { it.path }.toSet())
    assertEquals(setOf(pinned), session.state.value.splitters.currentWindow.pinned)
    assertEquals("x$text", session.state.value.editors.first { it.path == typedIn }.text)
  }
}
