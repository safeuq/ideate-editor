package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.CaretTimestampModel
import com.jetbrains.rd.ide.model.ControlTimestampModel
import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.DocumentTimestampModel
import com.jetbrains.rd.ide.model.EditorComponentId
import com.jetbrains.rd.ide.model.FileEditorTimestampModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.OffsetTimestampModel
import com.jetbrains.rd.ide.model.ProjectTimestampModel
import com.jetbrains.rd.ide.model.RangeMarkerTimestampModel
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCallEditorActionRequest
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateChange
import com.jetbrains.rd.ide.model.RdCaretStateSnapshot
import com.jetbrains.rd.ide.model.RdCmdGroupId
import com.jetbrains.rd.ide.model.RdCmdId
import com.jetbrains.rd.ide.model.RdCmdItem
import com.jetbrains.rd.ide.model.RdCmdItemVersion
import com.jetbrains.rd.ide.model.RdCmdVersion
import com.jetbrains.rd.ide.model.RdCommandName
import com.jetbrains.rd.ide.model.RdDelGroupId
import com.jetbrains.rd.ide.model.RdDocGroupId
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdEditorVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileEditorId
import com.jetbrains.rd.ide.model.RdFileEditorIdStrict
import com.jetbrains.rd.ide.model.RdFileId
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchCmdFinish
import com.jetbrains.rd.ide.model.RdPatchCmdStart
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchEditorVersion
import com.jetbrains.rd.ide.model.RdPatchItem
import com.jetbrains.rd.ide.model.RdPatchItemId
import com.jetbrains.rd.ide.model.RdPatchItemVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.RdSelectionChangeBase
import com.jetbrains.rd.ide.model.RdStackSizeItem
import com.jetbrains.rd.ide.model.RdStringGroupId
import com.jetbrains.rd.ide.model.RdTextModificationKind
import com.jetbrains.rd.ide.model.RdTextRange
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.RdUndoConfirmationPolicy
import com.jetbrains.rd.ide.model.RdUndoMeta
import com.jetbrains.rd.ide.model.RdUndoRedoRequest
import com.jetbrains.rd.ide.model.TextControlId
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.VirtualFileArrayTimestampModel
import com.jetbrains.rd.ide.model.VirtualFileTimestampModel
import io.github.safeuq.ideate.client.ui.ReplaceAll
import io.github.safeuq.ideate.client.ui.TextChange as TextReplacement
import io.github.safeuq.ideate.client.ui.deleteToWordRange
import io.github.safeuq.ideate.client.ui.deletedLines
import io.github.safeuq.ideate.client.ui.duplicatedLine
import io.github.safeuq.ideate.client.ui.replaceAll
import io.github.safeuq.ideate.client.ui.splitLineInsert
import io.github.safeuq.ideate.client.ui.startNewLineInsert
import io.github.safeuq.ideate.client.ui.trimmedChange
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

private const val MAX_CARETS_NOTIFY_INTERVAL_MS = 10_000

private val DEBUG = System.getenv("CLIENT_EDIT_DEBUG") != null
private const val CHOOSE_LOOKUP_ITEM = "#Choose Lookup Item"
private val EMPTY_PATCH = RdPatch(emptyList(), emptyList(), emptyList(), emptyList())

/**
 * The end of the backend's retry message when it can't shift an offset or range from the document
 * version a request names: "The offset was changed beyond recovering", "Range was changed beyond
 * recovering".
 */
private const val BEYOND_RECOVERING = "changed beyond recovering"

/** The backend's retry message when a patch's `expectedItemVersions` aren't its own. */
private const val NOT_MATCHED = "not matched expected versions"

/**
 * Ids of the client's commands, shared by all editors: negative and counting down, like JetBrains
 * Client's.
 */
class CommandChain {
  private var nextId = -2L

  /** The id of the last command the client finished; each patch expects it (`RdCmdItemVersion`). */
  var lastFinished = 0L
    private set

  fun next(): Long = nextId--

  fun finished(commandId: Long) {
    lastFinished = commandId
  }
}

/** What the backend needs to identify an open file's editor in commands and actions. */
class EditorIdentity(
  val documentId: RdDocumentId,
  val editorId: TextControlId,
  /**
   * Null for an editor outside any file editor, e.g. the Commit window's message box: JetBrains
   * Client then sends `RdFileEditorIdStrict(null, false)` (`RdCmdModelSupport.toModel(FileEditor)`
   * with no focused file editor).
   */
  fileEditorId: RdFileEditorId?,
  val projectId: RdProjectId,
  /**
   * `RdFileIdNew(backendId = 17)` for Main.java; `RdFileIdInMem(descriptor = "…")` for the box.
   * Null for a document without a file (`RdAbstractDocumentId`): the diff's Unified viewer.
   */
  val fileId: RdFileId? =
    requireNotNull(fileEditorId) { "fileEditorId or fileId needed" }.compositeId.fileId,
  /**
   * False while [fileEditorId] is only guessed from the composite: the backend's id comes with the
   * composite's model (`FileEditorCompositeModel.editors`), ~20 ms after the text control, and its
   * index is not always the composite's (pending row 101: Main.java in composite 3 had
   * `text-editor#2`). [EditSession] holds the user's actions until it is known.
   */
  fileEditorKnown: Boolean = true,
) {
  var fileEditorId = fileEditorId
    private set

  var fileEditorKnown = fileEditorKnown
    private set

  /** The backend's id for this editor's text editor arrived; true when it was for this editor. */
  fun fileEditorArrived(id: RdFileEditorId): Boolean {
    if (fileEditorKnown || fileEditorId?.compositeId != id.compositeId) return false
    fileEditorId = id
    fileEditorKnown = true
    return true
  }

  companion object {
    const val TEXT_EDITOR_PROVIDER = "text-editor"

    /**
     * A guess at the text editor in a composite: the composite's index. Often right (the second
     * file opened gets composite 2 and `text-editor` 2, 2026-11-16), but not when tabs are reopened
     * together (row 101). Only a stand-in until `FileEditorCompositeModel.editors` gives the id.
     */
    fun textEditorId(composite: RdFileEditorCompositeId) =
      RdFileEditorId(composite, TEXT_EDITOR_PROVIDER, composite.index)

    /**
     * For an editor the backend opened by itself, the file editor id comes from the text control
     * id: `KernelAwareTextControlId(documentId = file, tabIndex, clientId, projectId)` →
     * `RdFileEditorCompositeId(file, clientId, tabIndex, projectId)`.
     */
    fun of(
      documentId: RdDocumentId,
      editorId: TextControlId,
      knownComposite: RdFileEditorCompositeId?,
    ): EditorIdentity? {
      val control = editorId as? KernelAwareTextControlId ?: return null
      val fileId = (control.documentId as? RdDocumentIdWithFileId)?.fileId
      val projectId = control.projectId ?: return null
      if (control.kind != TextControlLocation.EditorTab)
        return EditorIdentity(documentId, editorId, null, projectId, fileId)
      if (fileId == null) return null
      val composite =
        knownComposite
          ?: RdFileEditorCompositeId(fileId, control.clientId, control.tabIndex, projectId)
      return EditorIdentity(
        documentId,
        editorId,
        textEditorId(composite),
        projectId,
        fileEditorKnown = false,
      )
    }
  }
}

/**
 * How many changes [EditSession.editsSince] knows.
 *
 * shortcut: JetBrains Client keeps them all until the backend has confirmed them; raise it if
 * highlighters come that late.
 */
private const val HISTORY_SIZE = 500
private val CHANGES = AtomicInteger()

/**
 * How long typed letters wait for the lines of a Unified diff's new text ([EditSession.compared]).
 */
private const val LINES_WAIT_MS = 200L

/** The id of a request that isn't sent yet; the backend's ids start at 1. */
private const val HELD = 0L

/** `EditorImpl.DND_COMMAND_GROUP`: one Undo takes back both halves of a drop. */
private val DROP_GROUP = RdStringGroupId("DndCommand")

/** How often the first edit's question goes to the backend when that can't place it. */
private const val MAX_QUESTION_TRIES = 3

/** How many lines around the caret are searched for two equal ones ([linesInOrder]). */
private const val EQUAL_LINES_DISTANCE = 20

/**
 * Local-first editing of one open editor over IntelliJ's patch engine, the way JetBrains Client's
 * `FrontendAsyncRequestExecutorNew` does it (docs/edit-protocol-client.md). Each user action is
 * applied here first and sent with its local result as the speculative patch. When an answer
 * differs, or the backend changes the document itself, the pending actions are undone, the
 * backend's change is applied (its versions must match ours before and after), and the pending
 * actions are run again on the new text. Typing never waits for the backend.
 */
class EditSession(
  identity: EditorIdentity,
  private val commands: CommandChain,
  /** Sends a request and returns its request id. */
  private val send: (RdRequest) -> Long,
  /**
   * Called after every change of text or caret, with the text's changes, each in the text the one
   * before left. A backend patch's come together, in one call.
   */
  private val changed: (List<TextEdit>) -> Unit,
  /**
   * Called when the versions here no longer match the backend's (a check before or after applying
   * one of its patches failed, or an answer came out of order). The caller then takes the backend's
   * state of every editor ([dropPending], [recovered]).
   */
  private val outOfStep: (String) -> Unit = {},
  private val log: (String) -> Unit = {},
  /** False while the backend's file is read-only: it doesn't take a change of the text then. */
  val isWritable: () -> Boolean = { true },
  /** Whether the backend may ask the user before the file's first edit ([askBeforeEdit]). */
  private val mayAsk: () -> Boolean = { false },
  /** An edit was refused because of [isWritable]; the text is unchanged. */
  private val refused: () -> Unit = {},
  /** The backend answered an edit with success but its text didn't change; [outOfStep] follows. */
  private val editLost: () -> Unit = {},
  /**
   * The edits that waited for the user's answer can't go to the backend. [unconfirmed] still has
   * them now; they are taken back after it.
   */
  private val heldEditsLost: () -> Unit = {},
  /** An action would have made more than [MAX_CARETS] carets. */
  private val tooManyCarets: () -> Unit = {},
  /** Whether the file indents with tabs (`EditorSettings.isUseTabCharacter`). */
  private val indentsWithTabs: () -> Boolean = { false },
  private val tabSize: () -> Int = { IndentGuides.TAB_SIZE },
  /** The view gets a changed text only later, with a call of [shown]. */
  private val isShownLater: () -> Boolean = { false },
  /** Runs the block after so many milliseconds, on the thread the session is used on. */
  private val later: (Long, () -> Unit) -> Unit = { _, _ -> },
) {
  /**
   * [cutFrom]: an insertion can be what is left of a replacement whose unchanged part was cut off,
   * e.g. "\n " → "\n " sent as two spaces inserted after "\n ". `RightSide` says that text before
   * the insertion was replaced too, `LeftSide` text after it. [blank]: the text inserted is only
   * spaces and line breaks. [wholeText]: it stands for a new text of the whole file, e.g. one read
   * from the disk again (`DocumentEvent.isWholeTextReplaced`). [pushesCaret]: spaces after a space,
   * which move a caret right where they are inserted (`CaretImpl.needToShiftWhiteSpaces`).
   */
  data class TextEdit(
    val offset: Int,
    val removedLength: Int,
    val insertedLength: Int,
    val cutFrom: RdTextModificationKind = RdTextModificationKind.NotSpecified,
    val blank: Boolean = false,
    val wholeText: Boolean = false,
    val pushesCaret: Boolean = false,
  ) {
    /**
     * Where the range [start]..[end] is after this edit, the way IntelliJ moves a non-greedy range
     * marker (what the backend's highlighters are): text inserted exactly at the end stays outside
     * the range, text inserted exactly at the start pushes the whole range right. Example: `;` at
     * 209..210, Enter typed at 210 → `;` stays 209..210. When the insertion was cut from a
     * replacement that reached into the range ([cutFrom]), the range takes the text in
     * (`RangeMarkerImpl.applyChange`, `VersionsExKt.applyDocumentChange`).
     */
    fun shift(start: Int, end: Int): Pair<Int, Int> {
      val newStart = shiftedStart(start, end)
      return newStart to shiftedEnd(start, end, newStart)
    }

    /** [shift]'s start; an empty range is not extended. */
    fun shiftedStart(start: Int, end: Int): Int =
      when {
        cutFrom == RdTextModificationKind.LeftSide && start == offset && start < end -> start
        start >= offset + removedLength -> start + insertedLength - removedLength
        start > offset -> offset + insertedLength
        else -> start
      }

    /** [shift]'s end; [newStart] is [shiftedStart]. */
    fun shiftedEnd(start: Int, end: Int, newStart: Int): Int {
      val editEnd = offset + removedLength
      val newEnd =
        when {
          end == start -> newStart
          cutFrom == RdTextModificationKind.RightSide && end == offset -> end + insertedLength
          end > editEnd || (end == editEnd && removedLength > 0) ->
            end + insertedLength - removedLength
          end > offset -> offset
          else -> end
        }
      return maxOf(newStart, newEnd)
    }
  }

  /** One user action (a key, a caret move, …): what runs again when pending edits are replayed. */
  private class Action(val caretModel: CaretModel, val run: () -> Unit)

  /**
   * A request the backend hasn't answered yet. [undoState] is the editor state before its local
   * change; [action] made it (null for undo and redo, which the backend's answer carries).
   */
  private class Pending(
    var requestId: Long,
    var request: RdRequest,
    var speculative: RdPatch,
    var undoState: Snapshot,
    var edits: List<TextEdit>,
    var action: Action?,
    /** How many backend patches and answers were applied when it was sent. */
    var sentAfter: Int,
    /** Sent only to learn whether the backend took the edit before it; see [replace]. */
    var checksEdit: Boolean,
    /** Part of the [FirstEditQuestion]. */
    val asks: Boolean = false,
    /** Made while the [FirstEditQuestion] was open: not sent before its answer. */
    var waits: Boolean = false,
  ) {
    /** Whether the backend already asked for it again (`RdRetryResponse`). */
    var retried = false
  }

  private data class Snapshot(
    val text: String,
    val version: RdDocumentVersion,
    /** One per editor, as in [caretModels]. */
    val caretModels: List<Pair<CaretModel, CaretModel.State>>,
  ) {
    /** An editor that came after the snapshot has only the carets it has now. */
    fun carets(of: CaretModel) =
      caretModels.firstOrNull { it.first === of }?.second?.carets ?: of.carets
  }

  /** The editors of this document, in the order they came. */
  private val caretModels = mutableListOf(CaretModel(identity))

  /** The editor the user works in; the actions act at its carets. */
  private var caretModel = caretModels.single()

  private val identity
    get() = caretModel.identity

  private fun caretModelOf(editorId: RdPatchItemId) = caretModels.firstOrNull {
    it.identity.editorId == editorId
  }

  /**
   * Another editor of this document, e.g. Main.java opened in a second part of the window. The
   * backend sends its caret, not the text again.
   */
  fun addEditor(identity: EditorIdentity) {
    require(identity.documentId == documentId) { "${identity.editorId} is not of $documentId" }
    if (caretModelOf(identity.editorId) != null) return
    val added = CaretModel(identity)
    caretModels += added
    // The document's first tab, after a diff side or preview.
    if (tab == null && identity.editorId.kind == TextControlLocation.EditorTab) tab = added
  }

  /** The user works in [editorId] from now on; what is still unanswered stays with its editor. */
  fun select(editorId: TextControlId) {
    caretModel = caretsOf(editorId)
    if (editorId.kind == TextControlLocation.EditorTab) tab = caretModel
  }

  private fun caretModelIn(compositeId: RdFileEditorCompositeId) = caretModels.firstOrNull {
    it.identity.fileEditorId?.compositeId == compositeId
  }

  /** The composite of the editor the user works in, once it is known. */
  val compositeId: RdFileEditorCompositeId?
    get() = caretModel.identity.fileEditorId?.compositeId

  /** The same by the editor's composite; false while its text control isn't there yet. */
  fun select(compositeId: RdFileEditorCompositeId): Boolean {
    caretModel = caretModelIn(compositeId) ?: return false
    tab = caretModel
    return true
  }

  /** What [read] sees with the carets of the editor in [compositeId]; null while it has none. */
  fun <T : Any> inEditor(compositeId: RdFileEditorCompositeId, read: () -> T): T? {
    val model = caretModelIn(compositeId) ?: return null
    var seen: T? = null
    inEditor(model) { seen = read() }
    return seen
  }

  /** The tab used last; a diff side or preview of its file can have the focus meanwhile. */
  private var tab = caretModel.takeIf { it.identity.editorId.kind == TextControlLocation.EditorTab }

  /** Whether the file is open in a tab, not only in a diff or a preview. */
  val hasTab
    get() = tab != null

  /** A diff side or preview lost the focus: actions act in the file's tab again, if it has one. */
  fun selectTab() {
    caretModel = tab ?: return
  }

  /** The editor the file's tab shows, also while a diff side has the focus. */
  internal val tabEditorId
    get() = (tab ?: caretModel).identity.editorId

  internal fun hasEditor(editorId: TextControlId) = caretModelOf(editorId) != null

  private fun caretsOf(editorId: TextControlId) =
    requireNotNull(caretModelOf(editorId)) { "$editorId is not an editor of $documentId" }

  /** Runs [body] in [editorId], wherever the user works. */
  internal fun inEditor(editorId: TextControlId, body: () -> Unit) =
    inEditor(caretsOf(editorId)) { body() }

  /** The editor closed. Answers whether the document has another one, which is selected then. */
  fun removeEditor(editorId: TextControlId): Boolean {
    val closed = caretModelOf(editorId) ?: return true
    if (caretModels.size == 1) return false
    caretModels -= closed
    if (closed === tab)
      tab = caretModels.lastOrNull { it.identity.editorId.kind == TextControlLocation.EditorTab }
    if (closed === caretModel) caretModel = tab ?: caretModels.last()
    return true
  }

  /** Runs [body] with the carets of [model] as the ones the actions act at. */
  private inline fun inEditor(model: CaretModel, body: () -> Unit) {
    val selected = caretModel
    caretModel = model
    try {
      body()
    } finally {
      caretModel = selected
    }
  }

  var text = ""
    private set

  /** How [text] came out of an earlier one, usually the last reported; null when unknown. */
  var change: TextChange? = null
    private set

  /** [text] when [changed] was last told, or when it was last [shown]. */
  private var reportedText: String? = null

  /** The view gets [text] now, so the next [change] starts here. */
  fun shown() {
    reportedText = text
  }

  private fun replaceText(offset: Int, end: Int, inserted: String) {
    change =
      if (text === reportedText) TextChange(text, offset, end - offset, inserted.length)
      else change?.then(offset, end - offset, inserted.length)
    text = text.replaced(offset, end, inserted)
  }

  /** The edits [rollBackPending] made, not reported yet. */
  private val rolledBack = mutableListOf<TextEdit>()

  /** The document version when [changed] was last told. */
  private var reportedVersion = RdDocumentVersion(-1, 0)

  /**
   * The last changes, each with the version it was made on, as JetBrains Client's `DocumentLog`.
   */
  private val history = ArrayDeque<Pair<RdDocumentVersion, List<TextEdit>>>()

  /** The changes since [version]; none when it isn't known. */
  fun editsSince(version: RdDocumentVersion): List<TextEdit> = knownEditsSince(version).orEmpty()

  /** [editsSince], null when [version] isn't known. */
  private fun knownEditsSince(version: RdDocumentVersion): List<TextEdit>? {
    if (version == documentVersion) return emptyList()
    val first = history.indexOfLast { it.first == version }
    return if (first < 0) null else history.drop(first).flatMap { it.second }
  }

  /**
   * Where [offset] of the file the view drew ([shown]) is in the text now. The view draws a letter
   * a moment after it was typed, so a click then is at a place of an earlier text; IntelliJ always
   * clicks into the finished one. So the place comes with the version it belongs to, and the
   * changes since move it.
   */
  private fun placeNow(offset: Int, shown: EditorFile?): Int {
    if (shown == null || shown.text == text) return offset
    val edits =
      shown.version?.let(::knownEditsSince)?.takeIf { all -> all.none { it.wholeText } }
        ?: return movedPlace(shown.text, text, offset)
    return movedPlace(shown.text, text, offset, edits)
  }

  /** The line [line] of [shown] is now. */
  fun lineNow(line: Int, shown: EditorFile): Int {
    val start = offsetOf(shown.text, TextPosition(line, 0))
    return positionOf(text, placeNow(start, shown)).line
  }

  /**
   * Places the view gave, for an action that can run again on another text ([rebase]): they are
   * found once in the text now, and go with it from there. Without [shown] a place isn't from the
   * view: a saved caret can be for a text the editor gets only later, so it stays the number it is.
   */
  private fun placesOf(shown: EditorFile?): (Int) -> () -> Int {
    if (shown == null) return { offset -> { offset.coerceIn(0, text.length) } }
    val asked = text
    return { offset ->
      val place = placeNow(offset, shown)
      ({ movedPlace(asked, text, place).coerceIn(0, text.length) })
    }
  }

  /**
   * Another number after each change of the text or a caret, for [EditorFile.changes]. Counted over
   * all sessions: the one after a reconnect goes on from what the view has drawn.
   */
  var changeCount = CHANGES.incrementAndGet()
    private set

  private fun report(edits: List<TextEdit>) {
    changeCount = CHANGES.incrementAndGet()
    if (!isShownLater()) shown()
    val all = rolledBack + edits
    rolledBack.clear()
    if (all.isNotEmpty()) {
      history += reportedVersion to all
      if (history.size > HISTORY_SIZE) history.removeFirst()
    }
    reportedVersion = documentVersion
    changed(all)
  }

  /**
   * The carets by their place in the text, as `CaretModelImpl.getAllCarets` sorts them; never
   * empty.
   */
  var carets
    get() = caretModel.carets
    private set(value) {
      caretModel.carets = value
    }

  private val newestNumber
    get() = caretModel.newestNumber

  private val caretActions = CaretActions(::notifyTooManyCarets)

  private var tooManyCaretsTold: Long? = null

  /** `EditorUtil.notifyMaxCarets`: once in ten seconds. */
  private fun notifyTooManyCarets() {
    val now = System.currentTimeMillis()
    tooManyCaretsTold?.let { if (now - it < MAX_CARETS_NOTIFY_INTERVAL_MS) return }
    tooManyCaretsTold = now
    tooManyCarets()
  }

  /** Column selection mode (`EditorEx.isColumnMode`), on this side only. */
  var columnMode
    get() = caretModel.columnMode
    private set(value) {
      caretModel.columnMode = value
    }

  val insertMode
    get() = caretModel.insertMode

  /** `ToggleInsertStateAction`. */
  fun toggleInsertMode() {
    caretModel.insertMode = !insertMode
    report(emptyList())
  }

  /**
   * Whether typing, Backspace, Delete and Paste go to the backend as finished changes (D59). It
   * knows neither [columnMode] nor carets behind a line's end, and would delete other text.
   */
  val editsColumns
    get() = columnMode && (carets.size > 1 || carets.any { it.past > 0 || it.anchorPast > 0 })

  internal val primary
    get() = caretModel.primary

  /** The primary caret's offset. */
  val caret
    get() = primary.offset

  /** The primary caret's selection; both are [caret] when nothing is selected. */
  val selectionStart
    get() = primary.selectionStart

  val selectionEnd
    get() = primary.selectionEnd

  private var documentVersion = RdDocumentVersion(-1, 0)
  private var uniqueId = ""
  private var editorVersion
    get() = caretModel.version
    set(value) {
      caretModel.version = value
    }

  private var undoSizes = listOf(0, 0)
  private var redoSizes = listOf(0, 0)

  /**
   * What is known about the backend's undo stacks. The backend tells their sizes only after an undo
   * or redo (`RdStackSizeItem`), so until the first one they are unknown, and a text edit made
   * since the last one isn't counted in them.
   */
  private var undoSizesKnown = false

  /**
   * The backend answered an undo with sizes -1 and -1: its stacks aren't the ones the request
   * expected (`RdUndoUtils.isUndoCorrupted`). From then on Undo and Redo are its own actions, as
   * with JetBrains Client's `SpeculativeUndoService.markSpeculativeUndoCorrupted`.
   */
  private var undoCorrupted = false

  /**
   * How often the backend moved the caret by itself, not in answer to a request: navigation, e.g. a
   * symbol chosen in Search Everywhere puts the caret on `method399` at offset 64440.
   */
  val backendCaretMoves
    get() = caretModel.backendCaretMoves

  /**
   * Stays true when the edit is later dropped (a failure, or a second retry in [rebase]): Undo can
   * then show enabled with nothing to undo, which does no harm.
   */
  private var editedSinceUndoSizes = false

  /**
   * The backend's `$Undo` update while the stacks' sizes are unknown ([ClientSession.askUndo]), as
   * IntelliJ greys its Undo: false for String.java from the JDK's src.zip (row 147). Null: not
   * asked.
   */
  var backendUndo: Boolean? = null

  /** Undo may do something: unknown counts as yes (the backend may hold older history). */
  val canUndo
    get() =
      canEdit() &&
        undoAvailable(undoSizesKnown, editedSinceUndoSizes, undoSizes.any { it > 0 }, backendUndo)

  /** Whether the backend's `$Undo` update would tell more than the stacks' sizes do now. */
  val undoUnknown
    get() = !undoSizesKnown && !editedSinceUndoSizes

  /**
   * Redo is known to have something: only right after an undo, before the next edit. On the
   * [UndoPath.BACKEND_ACTION] path the stacks' sizes never come, so Redo counts as available, as
   * [canUndo] does while the sizes are unknown; `$Redo` does nothing when its update is disabled.
   */
  val canRedo
    get() =
      canEdit() &&
        redoAvailable(
          undoSizesKnown,
          editedSinceUndoSizes,
          redoSizes.any { it > 0 },
          backendAction = undoPath == UndoPath.BACKEND_ACTION,
        )

  /** How Undo and Redo reach the backend for this editor: see [undoPath]. */
  val undoPath
    get() = if (undoCorrupted) UndoPath.BACKEND_ACTION else undoPath(identity)

  private val pending = ArrayDeque<Pending>()
  /** The action running now, for the requests it sends. */
  private var currentAction: Action? = null
  /**
   * While an action is replayed: its earlier requests, which the replay updates instead of sending.
   */
  private var replayed: ArrayDeque<Pending>? = null
  /**
   * While replaying: whether replayed requests go to the backend again (the retry timestamp moved).
   */
  private var resendReplayed = false
  /** Backend patches and answers applied so far (JetBrains Client's `backendChangesCounter`). */
  private var applied = 0
  /** Between [dropPending] and [recovered]: typing is ignored, backend patches too. */
  private var recovering = false

  val isReady
    get() = documentVersion.value >= 0

  /**
   * What completion requests name: `RdEditorVersion.caretModelVersion` and
   * `RdDocumentVersion.value`.
   */
  val caretModelVersion
    get() = editorVersion.caretModelVersion

  val documentVersionValue
    get() = documentVersion.value

  /**
   * The document version the backend last agreed, as JetBrains Client's
   * `DocumentSynchronizer.getVersion`.
   */
  val backendDocumentVersion: RdDocumentVersion
    get() = documentVersion

  /** The editor's id in Fleet RPC (`EditorId`): the `kernelEditorId` of its rd text control id. */
  val kernelEditorId
    get() = (identity.editorId as? KernelAwareTextControlId)?.kernelEditorId

  private val whenAnswered = mutableListOf<() -> Unit>()

  /**
   * Runs [action] once the backend has answered every pending edit, so it has the same text and
   * caret as here.
   */
  fun afterPendingEdits(action: () -> Unit) {
    if (pending.isEmpty()) action() else whenAnswered += action
  }

  /** How often the backend's state didn't come ([recovered]): the text may not be the backend's. */
  private var missedStates = 0

  /** The first change of the text the backend hasn't confirmed. */
  private val oldestEdit
    get() = pending.firstOrNull { it.edits.isNotEmpty() }

  /** The text the backend confirmed last. */
  val confirmedText
    get() = oldestEdit?.undoState?.text ?: text

  /** The text the backend confirmed last, if that is its document version [value]/[hash]. */
  fun confirmedText(value: Long?, hash: Long?): String? {
    val version = oldestEdit?.undoState?.version ?: documentVersion
    if (version.value.toLong() != value || version.hash != hash) return null
    return confirmedText
  }

  /** The deleted lines of a Unified diff in the text the backend confirmed last. */
  private var confirmedGuards: GuardedBlocks? = null

  /** What the backend's last comparison said: the text's version and the file's own lines in it. */
  private var comparison: Pair<RdDocumentVersion, List<DiffChange>>? = null

  /**
   * The places that take no edit now. Null for a file, and in a Unified diff between a new text of
   * the backend's comparison and the lines that go with it: the backend refuses an edit in a
   * deleted line then.
   */
  private fun guardedBlocks(): GuardedBlocks? =
    confirmedGuards?.movedBy(pending.flatMap { it.edits })

  /** The backend compared a Unified diff's files: only [fileLines] of its text [version] change. */
  fun compared(version: RdDocumentVersion, fileLines: List<DiffChange>) {
    comparison = version to fileLines
    val wereKnown = confirmedGuards != null
    guardComparedText()
    if (wereKnown || confirmedGuards == null) return
    // The letters on their way were repeated on the new text without its deleted lines.
    if (oldestEdit != null) rebase(null, completesHead = false, resend = false)
    awaitsLinesOf = null
    sendHeld()
  }

  /**
   * The text whose deleted lines are still to come, about 2 ms after it. What is typed until then
   * shows at once but isn't sent: at several carets the backend would refuse the letter at each of
   * them because one is in a deleted line.
   */
  private var awaitsLinesOf: RdDocumentVersion? = null

  /** Holds the requests until the lines are here, or for [LINES_WAIT_MS] if they don't come. */
  private fun awaitLines() {
    val version = documentVersion
    awaitsLinesOf = version
    later(LINES_WAIT_MS) {
      if (awaitsLinesOf != version) return@later
      log("No lines for the Unified diff's text $version")
      awaitsLinesOf = null
      sendHeld()
    }
  }

  /** Sends what is held, except what still waits for the lines or the user's answer. */
  private fun sendHeld() {
    for (request in pending) if (request.requestId == HELD) {
      request.requestId = sendOrHold(request.request, request.waits)
      request.sentAfter = applied
    }
  }

  /** The request's id, or [HELD] until [sendHeld]; [waits] as in [Pending]. */
  private fun sendOrHold(request: RdRequest, waits: Boolean): Long =
    if (awaitsLinesOf == null && !(waits && isAsking)) send(request) else HELD

  /** The lines can come before the text they belong to or after it. */
  private fun guardComparedText() {
    val (version, fileLines) = comparison ?: return
    val compared = confirmedText(version.value.toLong(), version.hash) ?: return
    confirmedGuards = GuardedBlocks.of(compared, fileLines)
  }

  /**
   * The edits the backend hasn't confirmed, of the file at [path]; null without any. For a Unified
   * diff the texts are the file's, without the deleted lines, so the edits go back as those of a
   * tab do. Without the lines of its text no place in the file is sure: then what was typed is only
   * shown ([UnconfirmedFile.project] is null).
   */
  fun unconfirmed(path: String, savedHash: String?, project: String?): UnconfirmedFile? {
    val oldest = oldestEdit ?: return null
    if (comparison != null) return unconfirmedOfDiff(oldest, path, savedHash, project)
    val edits = lostEditsOf(path.substringAfterLast('/'), text, pending.flatMap { it.edits })
    return UnconfirmedFile(
      path,
      oldest.requestId,
      edits,
      oldest.undoState.text,
      text,
      savedHash,
      project,
    )
  }

  private fun unconfirmedOfDiff(
    oldest: Pending,
    path: String,
    savedHash: String?,
    project: String?,
  ): UnconfirmedFile {
    val name = path.substringAfterLast('/')
    val edits = pending.flatMap { it.edits }
    val before = oldest.undoState.text
    var guards =
      confirmedGuards
        ?: return UnconfirmedFile(
          path,
          oldest.requestId,
          lostEditsOf(name, text, edits),
          before,
          text,
          savedHash,
          project = null,
        )
    val base = guards.fileText(before)
    val fileEdits = edits.map { edit ->
      edit.copy(offset = guards.fileOffset(edit.offset)).also {
        guards = guards.movedBy(listOf(edit))
      }
    }
    val result = guards.fileText(text)
    return UnconfirmedFile(
      path,
      oldest.requestId,
      lostEditsOf(name, result, fileEdits),
      base,
      result,
      savedHash,
      project,
    )
  }

  /** Whether the backend has yet to answer anything sent for this document. */
  val hasPending
    get() = pending.isNotEmpty()

  /** Whether the backend has yet to answer a change of the text. */
  fun hasPending(requestId: Long) = pending.any { it.requestId == requestId }

  /** Whether a backend patch touches this document or editor. */
  fun concerns(patch: RdPatch): Boolean =
    patch.changes.any { item ->
      (item is RdDocumentChange && item.documentId == identity.documentId) ||
        (item is RdResetDocumentChange && item.documentId == identity.documentId) ||
        (item is RdSelectionChangeBase && caretModelOf(item.editorId) != null)
    }

  // ---- User actions ----

  /**
   * One Undo takes back the letters of one group: IntelliJ's is the document (`TypedAction`). A
   * Unified diff's has no file to name it by, so it gets a name of its own.
   */
  private fun typingGroup(): RdCmdGroupId =
    identity.fileId?.let(::RdDocGroupId) ?: RdStringGroupId("Typing ${identity.editorId}")

  fun type(character: Char) {
    // The mode of the key press, also when the letter is replayed later.
    val inserts = insertMode
    perform(atEveryCaret = true) {
      if (editsColumns || !inserts) {
        return@perform editHere("#", "#Typing", typingGroup(), typingGroup()) {
          if (inserts) replaceInColumns(it, character.toString()) else overwrite(it, character)
        }
      }
      val typed =
        edit(
          "#",
          "#Typing",
          typingGroup(),
          typingGroup(),
          at = { replaceSelection(it, character.toString()) },
        ) { patch ->
          RdTypeKeyRequest(character, identity.editorId, patch)
        }
      if (typed) sendTransparentMarker()
    }
  }

  fun enter() {
    val inserts = insertMode
    perform(atEveryCaret = true) {
      if (!inserts) {
        if (!isWritable()) return@perform refused()
        return@perform editHere("#Enter", "#Typing", null, null, ::toNextLine)
      }
      editorAction("EditorEnter", "#Enter", "#Typing", null) { caret ->
        val offset = caret.selectionStart
        val lineStart = text.lastIndexOf('\n', offset - 1) + 1
        val indent = text.substring(lineStart, offset).takeWhile { it == ' ' || it == '\t' }
        replaceSelection(caret, "\n" + indent)
      }
    }
  }

  /**
   * `TabAction.insertTabAtCaret` when a caret without a selection stands behind its line's end,
   * which the backend doesn't know (D59): spaces fill the line up to the caret, then come those up
   * to the next multiple of [indent]. As in IntelliJ, a selection behind the line's end isn't
   * filled up. False when the backend's Tab is right.
   */
  fun tabInColumns(indent: Int): Boolean {
    if (!columnMode || carets.none { it.past > 0 && !it.hasSelection }) return false
    val columns = checkNotNull(caretModel.lineColumns) { "Column selection mode without columns" }
    perform(atEveryCaret = true) {
      editHere("#Tab", "#Typing", null, null) {
        // Up to the caret is enough of the line for its column.
        val lineStart = text.lastIndexOf('\n', it.selectionStart - 1) + 1
        val line = text.substring(lineStart, it.selectionStart)
        val column = columns.columnOf(line, line.length) + it.startPast
        val spaces = " ".repeat(indent - column % indent)
        if (it.hasSelection) replaceSelection(it, spaces) else replaceInColumns(it, spaces)
      }
    }
    return true
  }

  /**
   * Pastes [text] the way JetBrains Client does (docs/edit-protocol.md, "Paste"): the backend's
   * [actionId] action (`EditorPaste`, or `EditorPasteSimple` for Paste as Plain Text), with the
   * plain insertion as the local guess. The backend pastes from the `ClipboardModel` the session
   * filled just before; when it also reformats, adds imports or moves the caret, its answer differs
   * and replaces the guess. Several carets share the text ([pastedParts]).
   */
  fun paste(text: String, actionId: String = "EditorPaste") =
    perform(atEveryCaret = true) {
      if (text.isEmpty()) return@perform
      if (columnMode && carets.size == 1) {
        // Before the new carets, which are part of what waits.
        askBeforeEdit()
        addCaretsToPaste(text)
      }
      val parts = pastedParts(text, carets.size).iterator()
      if (editsColumns)
        return@perform editHere("Paste", "Paste", null, null) { caret ->
          val part = parts.next()
          if (part.isEmpty() && !caret.hasSelection) null else replaceInColumns(caret, part)
        }
      editorAction(actionId, "Paste", "Paste", null) { caret ->
        val part = parts.next()
        if (part.isEmpty() && caret.selectionStart == caret.selectionEnd) null
        else replaceSelection(caret, part)
      }
    }

  /**
   * [text], of one line, at every caret, in one piece and joined with the typing for Undo. The
   * backend's paste isn't asked: it would take the text from the clipboard and work on it.
   */
  fun insert(text: String) =
    perform(atEveryCaret = true) {
      val group = identity.fileId?.let(::RdDocGroupId)
      editHere("#", "#Typing", group, group) {
        if (editsColumns) replaceInColumns(it, text) else replaceSelection(it, text)
      }
    }

  /** The last [correct] found another text before a caret: its word isn't deleted. */
  private var correctionRefused = false

  /**
   * A soft keyboard corrects a word it typed: [deleted] characters go, [text] comes. It may do both
   * in two calls; the second one has no [typed]. The keyboard doesn't know where the caret is now,
   * so without [typed] before every caret nothing is deleted, and of [text] only what follows the
   * word is typed: the space that made the keyboard correct it.
   */
  fun correct(
    typed: String,
    deleted: Int,
    text: String,
    type: (Char) -> Unit = ::type,
    backspace: () -> Unit = ::backspace,
  ) {
    if (typed.isNotEmpty())
      correctionRefused =
        !carets.all {
          !it.hasSelection && it.past == 0 && this.text.startsWith(typed, it.offset - typed.length)
        }
    if (!correctionRefused) repeat(deleted) { backspace() }
    val written = if (correctionRefused) text.takeLastWhile { !it.isLetterOrDigit() } else text
    if (written.all { it.isLetterOrDigit() || it == '_' || it == ' ' }) written.forEach(type)
    else insert(written)
  }

  /**
   * A suggestion picked on the soft keyboard: [replacement] for the word from [start] to [end], or
   * a part of it, in one piece and with an Undo of its own. Only while the text is still [shown]
   * and the one caret stands in that range or at its ends; an edit or a caret move that was still
   * waiting makes it do nothing.
   */
  fun replaceWord(shown: String, start: Int, end: Int, replacement: String) {
    val offset = carets.singleOrNull()?.offset ?: return
    if (text != shown || offset !in start..end) return
    val word = shown.substring(start, end)
    perform {
      // Looked at again here, with a letter on both sides: the edit may run once more on a newer
      // text.
      val caret = carets.singleOrNull() ?: return@perform
      val from = caret.offset - (offset - start)
      val isSame =
        (-1..word.length).all {
          text.getOrNull(from + it) == shown.getOrNull(start + it)
        }
      if (caret.hasSelection || caret.past > 0 || !isSame) return@perform
      editHere("#", "#Typing", null, null) {
        CaretEdit(from, word, replacement, movesOnly = word == replacement)
      }
    }
  }

  /**
   * Cut at several carets, after the copy (`CutAction.Handler`): what [copiedRanges] gives goes,
   * and nothing at a caret without a selection when another has one. Sent as [replace] is.
   */
  fun cut() {
    perform(atEveryCaret = true) {
      val ranges =
        copiedRanges(text, carets).entries.associate { (caret, range) ->
          caret.id to range.last + 1 - range.first
        }
      val lines = carets.none { it.hasSelection }
      val edited =
        edit(
          "#Cut",
          "#Cut",
          null,
          null,
          at = at@{ caret ->
              if (!lines) return@at if (caret.hasSelection) deleteSelection(caret) else null
              val start = text.lastIndexOf('\n', caret.offset - 1) + 1
              val length = ranges[caret.id] ?: 0
              if (length == 0) null else CaretEdit(start, text.substring(start, start + length), "")
            },
        ) { patch ->
          RdApplyPatchRequest(patch)
        }
      if (edited) sendTransparentMarker(checksEdit = true)
    }
  }

  fun backspace() =
    perform(atEveryCaret = true) {
      if (editsColumns)
        return@perform editHere(
          "#Backspace",
          "#Backspace",
          null,
          RdDelGroupId(),
          ::backspaceInColumns,
        )
      deleteAtCarets("EditorBackSpace", "#Backspace") { caret -> maxOf(0, caret - 1) to caret }
    }

  fun delete() =
    perform(atEveryCaret = true) {
      if (editsColumns) {
        val several = carets.size > 1
        return@perform editHere("#Delete", "#Delete", null, RdDelGroupId()) {
          deleteInColumns(it, several)
        }
      }
      deleteAtCarets("EditorDelete", "#Delete") { caret -> caret to minOf(text.length, caret + 1) }
    }

  /**
   * Delete to Word Start / End, as `DeleteToWordBoundaryHandler.java`:37-60 does: a selection goes
   * first; otherwise [deleteToWordRange] deletes the range. `name` is "#" + the action's text
   * (`ActionsBundle.properties`:162-165), as "#Delete" is for EditorDelete.
   */
  fun deleteToWord(actionId: String, toStart: Boolean, camelWords: Boolean) =
    perform(atEveryCaret = true) {
      val name =
        when (actionId) {
          "EditorDeleteToWordStart" -> "#Delete to Word Start"
          "EditorDeleteToWordStartInDifferentHumpsMode" ->
            "#Delete to Word Start in Different \"CamelHumps\" Mode"
          "EditorDeleteToWordEnd" -> "#Delete to Word End"
          "EditorDeleteToWordEndInDifferentHumpsMode" ->
            "#Delete to Word End in Different \"CamelHumps\" Mode"
          else -> error("Not a delete-to-word action: $actionId")
        }
      val range = { caret: Int -> deleteToWordRange(text, caret, camelWords, toStart) }
      // The backend takes a selection behind the line's end for none and would delete a word.
      if (carets.any { it.hasSelection && it.selectionStart == it.selectionEnd })
        return@perform editHere(name, name, null, RdDelGroupId()) { caret ->
          if (caret.hasSelection) deleteSelection(caret)
          else
            range(caret.offset).let { (start, end) ->
              CaretEdit(start, text.substring(start, end), "").takeIf { start < end }
            }
        }
      deleteAtCarets(actionId, name, range)
    }

  /** Deletes each caret's selection, or [range] of a caret without one. */
  private fun deleteAtCarets(
    actionId: String,
    name: String,
    range: (caret: Int) -> Pair<Int, Int>,
  ) =
    editorAction(actionId, name, name, RdDelGroupId()) { caret ->
      val (start, end) =
        if (caret.selectionStart != caret.selectionEnd) caret.selectionStart to caret.selectionEnd
        else range(caret.offset)
      if (start < end) CaretEdit(start, text.substring(start, end), "") else null
    }

  /** Duplicates the caret's line, as `DuplicateAction.duplicateLinesRange` (:62-81) does it. */
  fun duplicateLine() = perform {
    if (selectionStart != selectionEnd) return@perform
    // The folds were checked by EditorView, which sends a fold-touched line to the backend.
    val line = duplicatedLine(text, caret, emptyList()) ?: return@perform
    editorAction(
      "EditorDuplicate",
      line.offset,
      "",
      line.inserted,
      line.caretAfter,
      "#Duplicate Line or Selection",
      "#Duplicate Line or Selection",
      null,
      null,
    )
  }

  /** Deletes the caret's line, as `DeleteLineAction.getRangeToDelete` (:78-100) does it. */
  fun deleteLine() = perform {
    val lines =
      deletedLines(text, caret, selectionStart, selectionEnd, emptyList()) ?: return@perform
    // The folds were checked by EditorView, which sends a fold-touched line to the backend.
    if (lines.start == lines.end) return@perform
    editorAction(
      "EditorDeleteLine",
      lines.start,
      text.substring(lines.start, lines.end),
      "",
      lines.caretAfter,
      "#Delete Line",
      "#Delete Line",
      null,
      null,
    )
  }

  /** Starts a new line after the caret's line, as `StartNewLineAction` (:28-38) does it. */
  fun startNewLine() = perform {
    val (offset, inserted) = startNewLineInsert(text, caret)
    editorAction(
      "EditorStartNewLine",
      offset,
      "",
      inserted,
      offset + inserted.length,
      "#Start New Line",
      "#Typing",
      null,
      null,
    )
  }

  /** Splits the caret's line, as `SplitLineAction.executeWriteAction` does it. */
  fun splitLine() = perform {
    // A selection goes to the backend: EditorView returns false for it already.
    if (selectionStart != selectionEnd) return@perform
    val split = splitLineInsert(text, caret)
    // The caret after is the old caret in both cases (SplitLineAction.executeWriteAction).
    editorAction(
      "EditorSplitLine",
      split.offset,
      "",
      split.inserted,
      caret,
      "#Split Line",
      if (split.viaEnter) "#Typing" else "#Split Line",
      null,
      null,
    )
  }

  /**
   * Moves the caret, with a selection when [anchor] differs from [offset]. The other carets go in
   * the same step: if they went first, the primary would be alone with its selection for a moment,
   * and the backend would mark that text's other places after the move (`BackgroundHighlighter`).
   * [shown]: the file as drawn when the places were taken from it, here and below ([placeNow]).
   */
  fun moveCaret(offset: Int, anchor: Int = offset, shown: EditorFile? = null) {
    val placeOf = placesOf(shown)
    val targetNow = placeOf(offset)
    val anchorNow = placeOf(anchor)
    perform(atEveryCaret = true) {
      val target = targetNow()
      val moved =
        listOf(
          EditorCaret(primary.id, target, minOf(anchorNow(), target), maxOf(anchorNow(), target)),
        )
      if (moved != carets) sendCaretChange(moved)
    }
  }

  /** [moveCaret], and the view shows it as it does a caret the backend moved. */
  fun showCaretAt(offset: Int) {
    caretModel.backendCaretMoves++
    moveCaret(offset)
  }

  /**
   * Moves each caret to its place in [moved], found by id, as one command; carets that meet become
   * one.
   */
  fun moveCarets(moved: List<EditorCaret>, shown: EditorFile? = null) {
    val placeOf = placesOf(shown)
    val places = moved.map { caret ->
      val offset = placeOf(caret.offset)
      val start = placeOf(caret.selectionStart)
      val end = placeOf(caret.selectionEnd)
      ({ EditorCaret(caret.id, offset(), start(), end(), caret.past, caret.anchorPast) })
    }
    perform(atEveryCaret = true) {
      val movedNow = places.map { it() }
      val (after, kept) =
        mergedCarets(
          carets.map { caret -> movedNow.find { it.id == caret.id } ?: caret },
          primary.id,
        )
      if (after != carets) sendCaretChange(after, kept)
    }
  }

  /**
   * Runs [actionId] of [CaretActions]; [offset] is where the mouse was clicked, [repeated] whether
   * the action before was one of [CaretActions.SELECT_ACTIONS]. False when it looked for one more
   * occurrence and there is none.
   */
  fun caretAction(
    actionId: String,
    offset: Int = caret,
    repeated: Boolean = false,
    shown: EditorFile? = null,
  ): Boolean {
    val clicked = placesOf(shown)(offset)
    var found = true
    perform(atEveryCaret = true) {
      val changed =
        caretActions.run(actionId, clicked(), text, carets, primary, newestNumber, repeated)
      found = !caretActions.notFound
      val kept = changed.find { it.id == primary.id && actionId == "EditorSwapSelectionBoundaries" }
      setCarets(changed, kept)
    }
    return found
  }

  /** The find bar's Select All Occurrences: a caret at the end of each of [ranges], selected. */
  fun selectRanges(ranges: List<IntRange>, shown: EditorFile? = null) {
    val placeOf = placesOf(shown)
    val places = ranges.map { placeOf(it.first) to placeOf(it.last + 1) }
    perform(atEveryCaret = true) {
      val inText = places.map { (start, end) -> start() until end() }.filterNot { it.isEmpty() }
      setCarets(caretActions.selecting(inText, null, carets, newestNumber))
    }
  }

  /** A caret at each of [places], the last one the primary, instead of those there are. */
  fun placeCarets(places: List<CaretPlace>, shown: EditorFile? = null) {
    val placeOf = placesOf(shown)
    val placesNow = places.map { place ->
      val offset = placeOf(place.offset)
      val anchor = placeOf(place.anchor)
      ({ place.copy(offset = offset(), anchor = anchor()) })
    }
    perform(atEveryCaret = true) {
      setCarets(caretActions.placing(placesNow.map { it() }, carets, newestNumber))
    }
  }

  /**
   * Turns [columnMode] on or off (`ToggleColumnModeAction.setSelected`). On: the oldest caret
   * stays, and its selection becomes a rectangle. Off: everything from the first caret's selection
   * to the last one's becomes one selection of the oldest caret.
   */
  fun toggleColumnMode(columns: LineColumns) {
    val on = !columnMode
    columnMode = on
    caretModel.lineColumns = columns
    perform(atEveryCaret = true) {
      val oldest = carets.minBy { it.id.number }
      if (!on) setCarets(listOf(oldest.selectingFrom(carets)))
      else if (oldest.hasSelection) {
        val lines = DocumentLines.of(text)
        val places =
          blockSelection(
            lines.placeOf(TextPlace(oldest.anchor), columns),
            lines.placeOf(TextPlace(oldest.offset), columns),
            columnMode = true,
          ) {
            lines.at(it, columns, virtualSpace = true)
          }
        setCarets(caretActions.placing(places, listOf(oldest), newestNumber))
      } else setCarets(listOf(oldest))
    }
    report(emptyList())
  }

  /** What turning the mode off selects, of [all] carets. */
  private fun EditorCaret.selectingFrom(all: List<EditorCaret>): EditorCaret {
    val (from, to) =
      if (all.first().id == primary.id) all.last() to all.first() else all.first() to all.last()
    val end = if (to.selectionStart == to.anchor) to.selectionEnd else to.selectionStart
    return EditorCaret(id, offset, minOf(from.anchor, end), maxOf(from.anchor, end))
  }

  /** ⇧↑, ⇧↓ and with [times] ⇧Page Up and Down in [columnMode] ([CaretActions.cloning]). */
  fun cloneCarets(above: Boolean, times: Int, repeated: Boolean) =
    perform(atEveryCaret = true) {
      val lines = DocumentLines.of(text)
      var cloned = carets
      repeat(times) {
        cloned =
          caretActions.cloning(
            above,
            repeated || it > 0,
            cloned,
            maxOf(newestNumber, cloned.maxOf { caret -> caret.id.number }),
          ) { caret, id ->
            clone(caret, id, if (above) -1 else 1, lines)
          }
      }
      setCarets(cloned)
    }

  /**
   * [caret] on the line [lineShift] further, at the same columns (`CaretImpl.clone` with virtual
   * space); null outside the text.
   */
  private fun clone(
    caret: EditorCaret,
    id: RdCaretId,
    lineShift: Int,
    lines: DocumentLines,
  ): EditorCaret? {
    val columns =
      checkNotNull(caretModel.lineColumns) { "Column selection mode without its columns" }
    fun shifted(place: TextPlace) =
      lines
        .placeOf(place, columns)
        .let { it.copy(line = it.line + lineShift) }
        .takeIf { it.line in 0 until lines.count }
        ?.let { lines.at(it, columns, virtualSpace = true) }
    val to = shifted(TextPlace(caret.offset, caret.past)) ?: return null
    val anchor = shifted(TextPlace(caret.anchor, caret.anchorPast)) ?: return null
    return EditorCaret(
      id,
      to.offset,
      minOf(to.offset, anchor.offset),
      maxOf(to.offset, anchor.offset),
      to.past,
      anchor.past,
    )
  }

  /**
   * One caret and several lines to paste: a caret on the next lines for each
   * (`EditorCopyPasteHelperImpl.pasteTransferable`), where the caret's selection starts.
   */
  private fun addCaretsToPaste(pasted: String) {
    val count = pasted.removeSuffix("\n").count { it == '\n' } + 1
    if (count == 1 || count > MAX_CARETS) return
    val lines = DocumentLines.of(text)
    val only = carets.single()
    val start = EditorCaret(only.id, only.selectionStart, past = only.startPast)
    val added =
      (1 until count).mapNotNull {
        clone(start, RdCaretId(true, newestNumber + it), it, lines)
      }
    if (added.isNotEmpty()) setCarets(listOf(only) + added)
  }

  private fun setCarets(changed: List<EditorCaret>, newPrimary: EditorCaret? = null) {
    val (after, kept) = mergedCarets(changed, (newPrimary ?: changed.maxBy { it.id.number }).id)
    if (after != carets) sendCaretChange(after, kept)
  }

  private fun sendCaretChange(
    after: List<EditorCaret>,
    newPrimary: RdCaretId = primary.id,
    group: RdCmdGroupId? = null,
  ) {
    val before = snapshot()
    val oldState = caretState()
    val editorBefore = editorVersion
    carets = after
    caretModel.primaryCaret = newPrimary
    val newState = caretState()
    editorVersion =
      RdEditorVersion(editorBefore.caretModelVersion + 1, documentVersion.hash, caretHash())
    val commandId = commands.next()
    val patch =
      RdPatch(
        changes =
          listOf(
            commandStart(commandId, "#", group),
            // `PatchEngineEditorSynchronizer.sendCaretState`: after a change of the text that left
            // the caret alone, the backend's old state still names the text's version before it.
            if (editorBefore.documentHash == documentVersion.hash)
              RdCaretStateChange(oldState, newState, identity.editorId)
            else RdCaretStateSnapshot(true, newState, identity.editorId),
            commandFinish(commandId, "#", group),
          ),
        features = emptyList(),
        expectedItemVersions =
          listOf(
            commandVersion(),
            RdPatchEditorVersion(editorBefore, identity.editorId),
            documentItemVersion(documentVersion),
          ),
        updatedItemVersions = listOf(RdPatchEditorVersion(editorVersion, identity.editorId)),
      )
    commands.finished(commandId)
    submit(RdApplyPatchRequest(patch), patch, before)
    // The question's own selection is gone again before anybody sees it.
    if (!makesQuestion || replayed != null) report(emptyList())
  }

  /**
   * Inserts a completion item like JetBrains Client's `EditorChooseLookupItem`: the typed [prefix]
   * before the caret becomes [lookupString]. Recorded: prefix "gre", item "greeting" → change(218,
   * +"eting"). The backend runs the item's insert handler (parentheses, imports) itself; its extra
   * edits arrive as a different answer, followed here.
   */
  fun chooseLookupItem(prefix: String, lookupString: String) =
    perform(atEveryCaret = true) {
      val group = RdStringGroupId("Completion${lookupString.hashCode()}")
      editorAction("EditorChooseLookupItem", CHOOSE_LOOKUP_ITEM, CHOOSE_LOOKUP_ITEM, group) {
        // LookupImpl.insertLookupString: at every caret, over as much text as the prefix is long.
        val start = maxOf(0, it.offset - prefix.length)
        val typed = text.substring(start, it.offset)
        if (lookupString.startsWith(typed))
          CaretEdit(it.offset, "", lookupString.drop(typed.length))
        else CaretEdit(start, typed, lookupString)
      }
    }

  /**
   * Undo or redo. Nothing changes here; the backend's answer carries the change (JetBrains Client
   * undoes locally first, Ideate has no undo history of its own). The stack sizes are the ones
   * expected after it, as the backend compares them after undoing (docs/edit-protocol-backend.md
   * 1.6b): undo moves one step from the file's undo stack to its redo stack, redo the other way.
   * The global stacks (index 0) only change with a command over several files; when that or a size
   * unknown here makes them differ, the backend says so ([undoCorrupted]).
   */
  fun undo(isUndo: Boolean = true) {
    if (!canEdit() || !identity.fileEditorKnown) return
    // The backend has none of the held edits: its last step is an older one.
    if (isAsking) return if (isUndo) takeBackLastHeldEdit() else Unit
    addUndo(isUndo)
  }

  private fun addUndo(isUndo: Boolean, asks: Boolean = false) {
    val step = if (isUndo) -1 else 1
    val expectedUndo = listOf(undoSizes[0], maxOf(0, undoSizes[1] + step))
    val expectedRedo = listOf(redoSizes[0], maxOf(0, redoSizes[1] - step))
    val request =
      RdUndoRedoRequest(
        RdFileEditorIdStrict(identity.fileEditorId, false),
        listOfNotNull(identity.fileId),
        expectedUndo,
        expectedRedo,
        isUndo,
        identity.projectId,
      )
    pending.addLast(
      Pending(
        sendOrHold(request, waits = false),
        request,
        EMPTY_PATCH,
        snapshot(),
        emptyList(),
        null,
        applied,
        false,
        asks,
      ),
    )
  }

  // ---- From the backend ----

  /**
   * A new editor's first caret, already at the place the file was opened for: Go to File with
   * `Main.java:80` in a file that wasn't open. An open file gets a caret change for it instead.
   */
  private fun isPlacedCaret(change: RdSelectionChangeBase, caretModel: CaretModel) =
    change is RdCaretStateSnapshot &&
      caretModel.version.caretModelVersion < 0 &&
      change.state.carets.any { it.offset.offset != 0 }

  /**
   * A patch the backend sent on its own (`backendPatches`): opening the file, changes made on the
   * backend, … With edits pending it is applied under them (rebase); dropped while recovering.
   */
  fun backendPatch(patch: RdPatch) {
    debug { "backend patch ${describe(patch)} with ${pending.size} pending" }
    if (recovering) return
    for (caretModel in caretModels) if (
      patch.changes.any {
        it is RdSelectionChangeBase &&
          it.editorId == caretModel.identity.editorId &&
          (it is RdCaretStateChange || isPlacedCaret(it, caretModel))
      }
    )
      caretModel.backendCaretMoves++
    // A change the backend made itself (Reformat Code, a rollback) can add undo history that no
    // RdStackSizeItem reports: the `$Undo` answer is stale, so Undo is offered again (row 152).
    if (
      patch.changes.any {
        (it is RdDocumentChange && it.documentId == identity.documentId) ||
          (it is RdResetDocumentChange && it.documentId == identity.documentId)
      }
    )
      backendUndo = null
    if (pending.isEmpty()) {
      if (applyChecked(patch)) applied++ else outOfStep("backend patch ${describe(patch)}")
    } else rebase(patch, completesHead = false, resend = false)
  }

  /** The answer to request [requestId]; [patch] is null for a refused request. */
  fun response(requestId: Long, patch: RdPatch?) {
    val head = pending.firstOrNull()
    if (head?.requestId != requestId) {
      if (pending.any { it.requestId == requestId })
        outOfStep("answer #$requestId before #${head?.requestId}")
      else debug { "answer #$requestId for no pending request" }
      return
    }
    debug {
      "answer #$requestId ${patch?.let(::describe)} same=${patch != null && sameEdit(head.speculative, patch)}"
    }
    // The carets' way there and back are ordinary requests.
    if (head.asks && head.request !is RdApplyPatchRequest) {
      questionAnswered(checkNotNull(question), head.request is RdUndoRedoRequest, patch)
      return runWhenAnswered()
    }
    val isAsGuessed = patch != null && sameEdit(head.speculative, patch)
    // With nothing later pending the answer's versions are simply taken; else the later requests
    // have to run again on them, or the backend refuses every caret move from here on.
    if (isAsGuessed && (pending.size == 1 || sameCaretSteps(head.speculative, patch))) {
      // Confirmed: the local text is already right. Its versions are those after this edit, so
      // they are ours only when nothing later is pending; otherwise ours already went further.
      confirmedGuards = confirmedGuards?.movedBy(head.edits)
      pending.removeFirst()
      actionTaken(head.action)
      if (pending.isEmpty()) takeVersions(patch)
      else for (item in patch.changes) if (item is RdStackSizeItem) applyItem(item)
      applied++
    } else rebase(patch, completesHead = true, resend = false)
    runWhenAnswered()
  }

  /**
   * The backend answered [action]'s edit, so the marker sent after it, which changes nothing, must
   * not run the action again when a change of the backend's own replays it (issue 614).
   */
  private fun actionTaken(action: Action?) {
    for (request in pending) if (request.action === action && request.edits.isEmpty())
      request.action = null
  }

  private fun runWhenAnswered() {
    if (pending.isEmpty() && whenAnswered.isNotEmpty())
      whenAnswered.toList().also { whenAnswered.clear() }.forEach { it() }
  }

  /**
   * The backend refused request [requestId] (`RdFailureResponse`, `RdNoEditorFoundResponse`): like
   * JetBrains Client, an answer without a patch. Its local change is undone, the later ones
   * replayed.
   */
  fun failure(requestId: Long) = response(requestId, null)

  /**
   * The backend asked for request [requestId] again (`RdRetryResponse`; the caller already took its
   * new retry timestamp). It drops, without an answer, every request sent with the older timestamp,
   * so every pending request goes again. A second retry of the same request gives up on it: its
   * local change is undone and the rest replayed and sent again (`FrontendAsyncRequestExecutorNew.
   * handleResponse`, docs/edit-protocol-client.md 4.4).
   *
   * Except when [message] says the backend can't find the document version the request names (an
   * editor action's caret timestamp, docs/edit-protocol-backend.md 3.2) a second time: our versions
   * are then not the backend's, so every later Enter would be dropped the same way while typed
   * characters still land (pending row 99, docs/plans/typing-out-of-step.md). That is a failed
   * version check, so the backend's state is taken instead.
   *
   * [resend] sends the pending requests again when none of them is given up.
   */
  fun retry(requestId: Long, message: String = "", resend: () -> Unit = ::resendPending) {
    val head = pending.firstOrNull() ?: return
    // A stale retry (not the oldest request, or something was applied since it went) only resends.
    if (head.requestId != requestId || head.sentAfter != applied) return resend()
    // Neither OK nor Cancel.
    if (head.retried && head.asks && isAsking) return askAgain(checkNotNull(question))
    if (head.retried && message.endsWith(BEYOND_RECOVERING)) {
      // The key is lost with the pending edits; always logged, so a sighting shows whose version
      // was wrong (row 99).
      println(
        "[edit] lost ${what(head.request)}: the backend can't place version " +
          "${head.undoState.version.value}/${head.undoState.version.hash} it was sent on " +
          "(${pending.size} pending, ${describe(head.speculative)})",
      )
      return outOfStep("request #$requestId retried twice: $message")
    }
    if (head.retried && head.checksEdit && message == NOT_MATCHED) {
      editLost()
      return outOfStep("the backend didn't take the edit before #$requestId")
    }
    if (head.retried) {
      rebase(null, completesHead = true, resend = true)
      return runWhenAnswered()
    }
    head.retried = true
    resend()
  }

  /** Sends every pending request again: the retry timestamp moved (here or for another editor). */
  fun resendPending() = resends().forEach { (_, resend) -> resend() }

  /** What [resendPending] does, by request id, for the caller to put between other requests. */
  fun resends(): List<Pair<Long, () -> Unit>> = pending.map { request ->
    request.requestId to
      {
        request.requestId = sendOrHold(request.request, request.waits)
        request.sentAfter = applied
      }
  }

  /** The editor's id in the rd protocol, as `getEditorStates` takes it. */
  val editorId
    get() = identity.editorId

  /** The same for every editor of the document. */
  val editorIds
    get() = caretModels.map { it.identity.editorId }

  val documentId
    get() = identity.documentId

  /** Forgets the pending edits and ignores typing until [recovered]. */
  fun dropPending() {
    if (isAsking) loseHeldEdits(checkNotNull(question))
    rollBackPending()
    pending.clear()
    recovering = true
  }

  /**
   * The backend's state of every open editor (`getEditorStates`: a reset of the text and the
   * caret), or null if it didn't come. Taken without checks, starting from its expected versions.
   *
   * After [dropPending] nothing is pending. A new editor asks for its state without that, and can
   * have a request on the way when the answer comes: the state goes under it, as in [rebase].
   */
  fun recovered(state: RdPatch?) {
    if (state == null) missedStates++
    val earlier = if (state == null) emptyList() else pending.toList()
    if (state != null) {
      rollBackPending()
      pending.clear()
      val caretBefore = caret
      takeVersions(state.expectedItemVersions)
      val edits = state.changes.mapNotNull(::applyItem)
      takeVersions(state)
      guardBackendText(state, edits)
      // The backend's caret move that put us out of step (a diff side's next difference) is
      // only applied here: count it, so the view centres it like any other backend move.
      if (caret != caretBefore) caretModel.backendCaretMoves++
      report(edits)
    }
    recovering = false
    applied++
    // The backend refuses them for their old versions, and they are sent again with these.
    replay(earlier, resend = false, done = null)
    // Replace in Files waits for its answer; there is none left to come.
    runWhenAnswered()
  }

  // ---- Internals ----

  private fun canEdit() = isReady && !recovering

  /** User actions that came before the backend's file editor id; run when it arrives. */
  private val heldActions = mutableListOf<Action>()

  /**
   * The composite's model gave the backend's id for a text editor. When it is this editor's, the
   * actions held until now run with it.
   */
  fun fileEditorArrived(id: RdFileEditorId) {
    val arrived = caretModels.firstOrNull { it.identity.fileEditorArrived(id) } ?: return
    val held = heldActions.filter { it.caretModel === arrived }
    heldActions -= held.toSet()
    if (held.isNotEmpty()) log("Running ${held.size} held actions with $id")
    inEditor(arrived) { held.forEach { it.run() } }
  }

  /** Runs a user action, remembered for replay with the requests it sends. */
  private fun perform(atEveryCaret: Boolean = false, body: () -> Unit) {
    // JetBrains Client makes its editor from the composite's model, so it never sends a request
    // without the backend's id. Here the text control can come first: hold the action.
    if (canEdit() && !identity.fileEditorKnown) return hold { perform(atEveryCaret, body) }
    if (!canEdit()) return
    if (carets.size > 1 && !atEveryCaret) {
      // Before the carets go: Cancel gives them back.
      askBeforeEdit()
      act(::keepPrimaryCaret)
    }
    act(body)
  }

  /** Runs [body] now, or in its turn with the user's actions once the editor has its id. */
  fun whenEditorKnown(body: () -> Unit) =
    if (canEdit() && !identity.fileEditorKnown) hold(body) else body()

  private fun hold(body: () -> Unit) {
    if (heldActions.isEmpty())
      log("Holding actions until the file editor id arrives (have ${identity.fileEditorId})")
    heldActions += Action(caretModel, body)
  }

  /**
   * Leaves only the primary caret: the backend is told before the user's own action goes to it.
   * Also for actions that act at one caret only.
   */
  private fun keepPrimaryCaret() = sendCaretChange(listOf(primary))

  /** Runs [body] as one action, sent now and replayed as a whole. */
  private fun act(body: () -> Unit) {
    currentAction = Action(caretModel, body)
    try {
      body()
    } finally {
      currentAction = null
    }
  }

  /**
   * JetBrains Client's rebase (`SpeculativeQueueProcessor.rebase`): undo every pending local
   * change, apply the backend's [patch] (null: a refused request), drop the answered request if
   * [completesHead], then run the remaining actions again on the new text. [resend]: the retry
   * timestamp moved, so the replayed requests go to the backend again.
   */
  private fun rebase(patch: RdPatch?, completesHead: Boolean, resend: Boolean) {
    val earlier = pending.toList()
    rollBackPending()
    pending.clear()
    if (patch != null && !applyChecked(patch, isAnswer = completesHead)) {
      // Kept for [dropPending]: the backend has never seen them.
      if (isAsking) replay(earlier.filter { it.waits }, resend = false, done = null)
      outOfStep("${if (completesHead) "answer" else "backend patch"} ${describe(patch)}")
      return
    }
    applied++
    if (completesHead) {
      replay(earlier.drop(1), resend, done = earlier.first().action)
      actionTaken(earlier.first().action)
    } else replay(earlier, resend, done = null)
    // The lines were known before this text, so nothing waits for them.
    sendHeld()
    if (rolledBack.isNotEmpty()) report(emptyList())
  }

  /**
   * Runs the actions of [earlier] again. Requests of the [done] action (the one just answered,
   * whose result came from the backend) are kept as they are, like the marker sent after a key.
   */
  private fun replay(earlier: List<Pending>, resend: Boolean, done: Action?) {
    var index = 0
    while (index < earlier.size) {
      val first = earlier[index]
      val action = first.action
      if (action == null || action === done) {
        // Undo/redo, or the rest of the answered action: nothing local to redo.
        first.undoState = snapshot()
        if (first.checksEdit) expectVersionNow(first)
        if (resend) {
          first.requestId = sendOrHold(first.request, first.waits)
          first.sentAfter = applied
        }
        pending.addLast(first)
        index++
        continue
      }
      val group = earlier.drop(index).takeWhile { it.action === action }
      index += group.size
      replayed = ArrayDeque(group)
      resendReplayed = resend
      currentAction = action
      try {
        inEditor(action.caretModel) { action.run() }
      } finally {
        currentAction = null
      }
      // Requests the replay didn't make again (Backspace at the start of the text, …): still sent,
      // so the backend answers them; nothing local is expected of them now.
      for (left in replayed.orEmpty()) {
        left.speculative = EMPTY_PATCH
        left.edits = emptyList()
        left.checksEdit = false
        left.undoState = snapshot()
        if (resend) {
          left.requestId = sendOrHold(left.request, left.waits)
          left.sentAfter = applied
        }
        pending.addLast(left)
      }
      replayed = null
    }
  }

  private fun replacedRange(): Pair<Int, String> =
    if (selectionStart != selectionEnd)
      selectionStart to text.substring(selectionStart, selectionEnd)
    else caret to ""

  /**
   * What an action does at one caret: [removed] at [offset] becomes [inserted], and the caret goes
   * to [caretAfter], [pastAfter] columns behind that line's end. [movesOnly]: the text stays.
   */
  private class CaretEdit(
    val offset: Int,
    val removed: String,
    val inserted: String,
    val caretAfter: Int = offset + inserted.length,
    val pastAfter: Int = 0,
    val movesOnly: Boolean = false,
  )

  /**
   * An edit in column selection or overwrite mode, which the backend doesn't know: worked out here
   * with IntelliJ's rules and sent as [replace] is, finished, with the empty command after it that
   * asks for its check.
   */
  private fun editHere(
    startName: String,
    finishName: String,
    startGroup: RdCmdGroupId?,
    finishGroup: RdCmdGroupId?,
    at: (EditorCaret) -> CaretEdit?,
  ) {
    if (edit(startName, finishName, startGroup, finishGroup, at = at) { RdApplyPatchRequest(it) })
      sendTransparentMarker(checksEdit = true)
  }

  /**
   * `EditorModificationUtilEx.deleteSelectedText`: the caret goes to the selection's start, which
   * in column selection mode can be behind the line's end.
   */
  private fun deleteSelection(caret: EditorCaret) =
    CaretEdit(
      caret.selectionStart,
      text.substring(caret.selectionStart, caret.selectionEnd),
      "",
      pastAfter = caret.startPast,
      movesOnly = caret.selectionStart == caret.selectionEnd,
    )

  /**
   * `EditorModificationUtilEx.insertStringAtCaret` after the selection is gone: spaces fill the
   * line up to a caret behind its end (`calcStringToFillVirtualSpace`), tabs first on an empty line
   * of a file that indents with them.
   *
   * shortcut: on an empty line IntelliJ takes the line's proper indent first, which only the
   * backend knows (D59).
   */
  private fun replaceInColumns(caret: EditorCaret, inserted: String): CaretEdit =
    if (inserted.isEmpty()) deleteSelection(caret)
    else replaceSelection(caret, fillTo(caret) + inserted)

  private fun fillTo(caret: EditorCaret): String {
    val start = caret.selectionStart
    val isLineEmpty = caret.selectionEnd < text.length && (start == 0 || text[start - 1] == '\n')
    if (caret.startPast == 0 || !isLineEmpty || !indentsWithTabs())
      return " ".repeat(caret.startPast)
    val tabSize = tabSize()
    return "\t".repeat(caret.startPast / tabSize) + " ".repeat(caret.startPast % tabSize)
  }

  /**
   * `EditorModificationUtilEx.insertStringAtCaret` in overwrite mode: the selection goes, and the
   * character after it unless the line ends there. The second half of a surrogate pair only joins
   * the first, which took the character's place.
   */
  private fun overwrite(caret: EditorCaret, character: Char): CaretEdit {
    val start = caret.selectionStart
    val end = caret.selectionEnd
    val joins = character.isLowSurrogate() && text.getOrNull(start - 1)?.isHighSurrogate() == true
    val atLineEnd = end == text.length || text[end] == '\n'
    val overwritten = if (joins || atLineEnd) end else Character.offsetByCodePoints(text, end, 1)
    return CaretEdit(
      start,
      text.substring(start, overwritten),
      " ".repeat(caret.startPast) + character,
    )
  }

  /**
   * `EnterAction.insertNewLineAtCaret` in overwrite mode: the selection goes and the caret moves to
   * the next line's start. Only the last line gets a new one after it.
   */
  private fun toNextLine(caret: EditorCaret): CaretEdit {
    val start = caret.selectionStart
    val selected = text.substring(start, caret.selectionEnd)
    // An empty document has no line at all (`Document.getLineCount`).
    if (selected.length == text.length) return deleteSelection(caret)
    val lineEnd = text.indexOf('\n', caret.selectionEnd)
    if (lineEnd >= 0)
      return CaretEdit(
        start,
        selected,
        "",
        caretAfter = lineEnd + 1 - selected.length,
        movesOnly = selected.isEmpty(),
      )
    if (selected.isEmpty()) return CaretEdit(text.length, "", "\n")
    return CaretEdit(start, text.substring(start), text.substring(caret.selectionEnd) + "\n")
  }

  /** `BackspaceAction.doBackSpaceAtCaret`: behind the line's end only the caret moves. */
  private fun backspaceInColumns(caret: EditorCaret): CaretEdit? {
    val offset = caret.offset
    if (caret.hasSelection) return deleteSelection(caret)
    if (caret.past > 0)
      return CaretEdit(offset, "", "", pastAfter = caret.past - 1, movesOnly = true)
    if (offset == 0) return null
    val start = Character.offsetByCodePoints(text, offset, -1)
    return CaretEdit(start, text.substring(start, offset), "")
  }

  /**
   * `DeleteInColumnModeHandler`: with [several] carets, one at or behind its line's end does
   * nothing. The only caret takes the next line up to where it stands
   * (`DeleteAction.deleteCharAtCaret`).
   */
  private fun deleteInColumns(caret: EditorCaret, several: Boolean): CaretEdit? {
    val offset = caret.offset
    if (caret.hasSelection) return deleteSelection(caret)
    val atLineEnd = offset == text.length || text[offset] == '\n'
    if (offset == text.length || several && atLineEnd) return null
    if (!atLineEnd) {
      val end = Character.offsetByCodePoints(text, offset, 1)
      return CaretEdit(offset, text.substring(offset, end), "")
    }
    val nextIsEmpty = offset + 1 == text.length || text[offset + 1] == '\n'
    if (nextIsEmpty) return CaretEdit(offset, "\n", "", pastAfter = caret.past)
    return CaretEdit(offset, "\n", " ".repeat(caret.past))
  }

  private fun replaceSelection(caret: EditorCaret, inserted: String) =
    CaretEdit(
      caret.selectionStart,
      text.substring(caret.selectionStart, caret.selectionEnd),
      inserted,
    )

  /** An editor action at every caret; [at] as for [edit]. */
  private fun editorAction(
    actionId: String,
    startName: String,
    finishName: String,
    finishGroup: RdCmdGroupId?,
    at: (EditorCaret) -> CaretEdit?,
  ) {
    val timestamps = actionTimestamps()
    val edited =
      edit(startName, finishName, null, finishGroup, at = at) { patch ->
        RdCallEditorActionRequest(actionId, identity.editorId, patch, timestamps)
      }
    if (edited) sendTransparentMarker()
  }

  private fun editorAction(
    actionId: String,
    offset: Int,
    oldText: String,
    newText: String,
    caretAfter: Int,
    startName: String,
    finishName: String,
    startGroup: RdCmdGroupId?,
    finishGroup: RdCmdGroupId?,
  ) {
    val timestamps = actionTimestamps()
    val change = CaretEdit(offset, oldText, newText, caretAfter)
    val edited =
      edit(startName, finishName, startGroup, finishGroup, at = { change }) { patch ->
        RdCallEditorActionRequest(actionId, identity.editorId, patch, timestamps)
      }
    if (edited) sendTransparentMarker()
  }

  /**
   * The find bar's Replace: a frontend command with no name sent as RdApplyPatchRequest
   * (feature-parity-plan.md, "what Replace sends"). [answered] runs once the backend has taken or
   * refused it, more than once if the edit was replayed.
   *
   * The answer to an RdApplyPatchRequest is success even when the document didn't take the change
   * (docs/edit-protocol-backend.md 1.6), so an empty command that expects the version after the
   * change follows it. The backend asks for that one again when its own version is another; when it
   * does so twice, the change is lost ([editLost]). A typed key or an editor action needs no such
   * check: its answer says what the backend did.
   *
   * [later]: changes further down in the text, made before this one from the last to the first, so
   * none moves another; one Undo takes all back. [caretAfter] is the place after all of them.
   */
  fun replace(
    offset: Int,
    oldText: String,
    newText: String,
    caretAfter: Int,
    wholeTextReplaced: Boolean,
    later: List<TextReplacement> = emptyList(),
    mayAsk: Boolean = this.mayAsk(),
    answered: (isAllowed: Boolean) -> Unit = {},
  ) {
    if (mayAsk) isMarkedOutside = true
    val asks = asksFirst()
    perform {
      makeReplacement(offset, oldText, newText, caretAfter, wholeTextReplaced, later)
      afterPendingEdits { answered(!asks || !asksFirst()) }
    }
  }

  /** The caller of [replace] knows it, e.g. by a match's colour, where [mayAsk] doesn't. */
  private var isMarkedOutside = false

  /** The user allowed the file's edits; as in IntelliJ that holds until the backend ends. */
  private var isAllowed = false

  private fun asksFirst() = !isAllowed && (isMarkedOutside || mayAsk())

  /**
   * "Non-Project Files Protection", which the backend shows before the first edit of a file outside
   * the project. It asks for an editor action (`EditorWriteActionHandler.doExecute`) but takes a
   * patch without a question, and its answer to a key doesn't stop the keys sent after it. So an
   * action that changes nothing goes first, and every edit waits until it is answered.
   */
  private class FirstEditQuestion {
    var isOpen = true

    /** Those the user had, in the text the backend has now. */
    var carets = emptyList<EditorCaret>()
    lateinit var primary: RdCaretId
    lateinit var actionId: String

    /** The text before the action when that changed it after all; Undo has to bring it back. */
    var textBefore: String? = null
    var tries = 1
  }

  /** The last one: its way back to the user's carets can still be pending when it is closed. */
  private var question: FirstEditQuestion? = null

  private val isAsking
    get() = question?.isOpen == true

  /** While the requests of the [question] are made. */
  private var makesQuestion = false

  /**
   * Asks if the user hasn't been asked about this file. Everything made from here on is held until
   * [questionAnswered]. Answers whether it asked.
   *
   * shortcut: without the file's Undo (an embedded editor) and without two lines in order nothing
   * is asked; needs a request of the backend that only asks.
   */
  private fun askBeforeEdit(): Boolean {
    if (!asksFirst() || isAsking || replayed != null || !isWritable()) return false
    if (linesToSort() == null && !canUndoEnter()) return false
    ask(FirstEditQuestion().also { question = it })
    return true
  }

  private fun canUndoEnter() =
    undoPath == UndoPath.UNDO_REDO_REQUEST &&
      guardedBlocks()?.refuses(text.length, text.length) != true

  private fun linesToSort() =
    linesInOrder(text, caret) { start, end -> guardedBlocks()?.refuses(start, end) != true }

  /**
   * Sort Lines on two lines in order changes nothing, and its answer has the selection it made
   * larger; after Cancel the answer is empty. Without such lines Enter at the text's end, which
   * [questionAnswered] takes back.
   */
  private fun ask(question: FirstEditQuestion) {
    val asking = currentAction
    askStep {
      question.carets = carets
      question.primary = primary.id
      val lines = linesToSort()
      question.actionId = if (lines == null) "EditorEnter" else "EditorSortLines"
      val (start, end) = lines ?: (text.length to text.length)
      sendCaretChange(listOf(EditorCaret(primary.id, end, start, end)))
    }
    askStep { sendUnchanging(question.actionId) }
    askStep { putCaretsBack(question) }
    currentAction = asking
  }

  private fun askStep(body: () -> Unit) = act {
    makesQuestion = true
    try {
      body()
    } finally {
      makesQuestion = false
    }
  }

  private fun putCaretsBack(question: FirstEditQuestion) =
    sendCaretChange(question.carets, question.primary)

  /** The backend's action [actionId], expected to leave the text and the caret as they are. */
  private fun sendUnchanging(actionId: String) {
    val before = snapshot()
    val timestamps = actionTimestamps()
    val editorBefore = editorVersion
    // One step for each caret item.
    editorVersion =
      RdEditorVersion(editorBefore.caretModelVersion + 2, documentVersion.hash, caretHash())
    val commandId = commands.next()
    val patch =
      RdPatch(
        changes =
          listOf(
            commandStart(commandId, "#", null),
            RdCaretStateSnapshot(true, caretState(), identity.editorId),
            RdCaretStateSnapshot(false, caretState(), identity.editorId),
            commandFinish(commandId, "#", null),
          ),
        features = emptyList(),
        expectedItemVersions =
          listOf(
            commandVersion(),
            RdPatchEditorVersion(editorBefore, identity.editorId),
            documentItemVersion(documentVersion),
          ),
        updatedItemVersions = listOf(RdPatchEditorVersion(editorVersion, identity.editorId)),
      )
    commands.finished(commandId)
    submit(
      RdCallEditorActionRequest(actionId, identity.editorId, patch, timestamps),
      patch,
      before,
    )
  }

  /**
   * The answer to the question's action, or to the Undo of it. An empty one is Cancel: the held
   * edits go and the carets are the user's. After OK they are sent, but only once the whole text is
   * what it was before the action.
   */
  private fun questionAnswered(question: FirstEditQuestion, isUndo: Boolean, patch: RdPatch?) {
    val isRun =
      patch?.changes.orEmpty().any { it is RdDocumentChange || it is RdSelectionChangeBase }
    if (!isUndo && !isRun) {
      // Not the user's Cancel then.
      if (patch == null && pending.any { it.waits && it.edits.isNotEmpty() }) editLost()
      takeBackHeld()
      question.isOpen = false
      return rebase(patch, completesHead = true, resend = false)
    }
    val before = question.textBefore ?: confirmedText
    rebase(patch, completesHead = true, resend = false)
    if (!question.isOpen) return
    when {
      confirmedText == before -> {
        isAllowed = true
        question.isOpen = false
        sendHeld()
      }
      !isUndo && undoPath == UndoPath.UNDO_REDO_REQUEST -> {
        question.textBefore = before
        val earlier = takePending()
        replay(earlier.filter { it.asks }, resend = false, done = null)
        addUndo(isUndo = true, asks = true)
        askStep { putCaretsBack(question) }
        replay(earlier.filter { it.waits }, resend = false, done = null)
        report(emptyList())
      }
      else -> {
        log("The text is not as before the question; the held edits are not sent")
        loseHeldEdits(question)
        report(emptyList())
      }
    }
  }

  /** The backend refused the question's request twice, e.g. since the text changed under it. */
  private fun askAgain(question: FirstEditQuestion) {
    // Undo a second time would take back an older step.
    if (question.textBefore != null || question.tries == MAX_QUESTION_TRIES)
      return outOfStep("the first edit's question can't be asked")
    question.tries++
    val earlier = takePending()
    ask(question)
    replay(earlier.filter { it.waits }, resend = false, done = null)
    report(emptyList())
  }

  /** Every pending request, their local changes undone. */
  private fun takePending(): List<Pending> {
    rollBackPending()
    return pending.toList().also { pending.clear() }
  }

  private fun loseHeldEdits(question: FirstEditQuestion) {
    if (pending.any { it.waits && it.edits.isNotEmpty() }) heldEditsLost()
    takeBackHeld()
    question.isOpen = false
  }

  private fun takeBackHeld() = takeBackFrom(pending.indexOfFirst { it.waits })

  /** Undo while the user is asked: the last held edit, with the caret moves after it. */
  private fun takeBackLastHeldEdit() {
    val last = pending.lastOrNull { it.waits && it.edits.isNotEmpty() } ?: return
    takeBackFrom(pending.indexOfFirst { it.action === last.action })
    report(emptyList())
  }

  /** Forgets the pending requests from [index] on (none for -1) with their local changes. */
  private fun takeBackFrom(index: Int) {
    if (index < 0) return
    rollBack(pending.drop(index))
    while (pending.size > index) pending.removeLast()
  }

  /** The find bar's Replace of a match in [shown]; nothing when the match is no longer there. */
  fun replace(change: TextReplacement, caretAfter: Int, shown: EditorFile) {
    val offset = placeNow(change.offset, shown)
    if (!text.startsWith(change.oldText, offset)) return
    replace(offset, change.oldText, change.newText, caretAfter + offset - change.offset, false)
  }

  /**
   * The find bar's Replace All (`FindUtil.doReplace`): one change of the whole text, one Undo.
   * [replaced] gets the count, also when the text stays the same
   * (`reportNumberReplacedOccurrences`).
   *
   * In a Unified diff only the matches in the file's own lines are replaced, each as its own change
   * of the one command, and only they count (D101): one change over all of them would write the
   * deleted lines between them into the file, as it does in JetBrains Client.
   */
  fun replaceAll(request: ReplaceAll, replaced: (count: Int) -> Unit = {}) {
    val asked = request.text
    if (text != asked) return
    val all = replaceAll(asked, request.replacements, caret)
    val whole = trimmedChange(asked, 0, asked.length, all.text)
    var isTold = false
    fun tell(count: Int) {
      // Not again when the backend makes the edit run again.
      if (count > 0 && !isTold) replaced(count)
      isTold = true
    }
    fun selectAgain() {
      val (start, end) = request.selection ?: return
      moveCaret(end + text.length - asked.length, start)
    }
    fun inOwnLines(): Pair<List<Pair<IntRange, String>>, List<TextReplacement>> {
      val guards = guardedBlocks()
      val taken =
        request.replacements.filter { (match, _) ->
          guards?.refuses(match.first, match.last + 1) != true
        }
      val changes =
        taken
          .mapNotNull { (match, replacement) ->
            trimmedChange(asked, match.first, match.last + 1, replacement)
          }
          .sortedBy { it.offset }
      return taken to changes
    }
    val asks = asksFirst()
    fun tellOnceAllowed(count: Int) {
      if (asks) afterPendingEdits { if (!asksFirst()) tell(count) } else tell(count)
    }
    perform {
      if (comparison == null) {
        if (whole != null)
          with(whole) { makeReplacement(offset, oldText, newText, all.caret, true) }
        return@perform tellOnceAllowed(all.count)
      }
      if (text != asked) return@perform
      val (taken, changes) = inOwnLines()
      val first = changes.firstOrNull()
      val caretAfter = replaceAll(asked, taken, caret).caret
      if (first != null)
        with(first) {
          makeReplacement(offset, oldText, newText, caretAfter, false, changes.drop(1))
        }
      tellOnceAllowed(taken.size)
    }
    selectAgain()
  }

  private fun makeReplacement(
    offset: Int,
    oldText: String,
    newText: String,
    caretAfter: Int,
    wholeTextReplaced: Boolean,
    later: List<TextReplacement> = emptyList(),
  ) {
    val edited =
      edit(
        "#",
        "#",
        null,
        null,
        splitReplacement = false,
        wholeTextReplaced = wholeTextReplaced,
        at = { CaretEdit(offset, oldText, newText, caretAfter) },
        elsewhere =
          later
            .sortedByDescending { it.offset }
            .map { CaretEdit(it.offset, it.oldText, it.newText) },
      ) { patch ->
        RdApplyPatchRequest(patch)
      }
    if (edited) sendTransparentMarker(checksEdit = true)
  }

  /**
   * `EditorImpl.handleDrop` and `EditorTransferHandler.removeDraggedOutFragment`: the dragged text
   * goes to its new place and is selected there, the caret at its start. One command, so one Undo
   * takes it back, and a refusal leaves the text where it was; the indentation stays (D82). Nothing
   * happens when the text is no longer the one the mouse was let go over.
   */
  fun drop(drop: TextDrop) = perform {
    if (drop.text != text || !drop.changes) return@perform
    // Before the text is taken from its old place.
    if (guardedBlocks()?.refuses(drop.to, drop.to) == true) return@perform
    val dragged = text.substring(drop.start, drop.end)
    val length = dragged.length
    val start = if (drop.copies || drop.to < drop.start) drop.to else drop.to - length
    val edited =
      edit(
        "#",
        "#",
        null,
        null,
        at = { CaretEdit(start, "", dragged, start) },
        elsewhere = if (drop.copies) emptyList() else listOf(CaretEdit(drop.start, dragged, "")),
      ) { patch ->
        RdApplyPatchRequest(patch)
      }
    if (!edited) return@perform
    sendTransparentMarker(checksEdit = true)
    sendCaretChange(listOf(EditorCaret(primary.id, start, start, start + length)))
  }

  /**
   * The first half of a drop from another file (`EditorImpl.handleDrop`): the text goes in and is
   * selected, the caret at its start. Its deletion in [source] follows once the backend has it
   * here, not after a refusal or without an answer (D135). A read-only source keeps it, as in
   * `EditorImpl.runMouseDraggedCommand`; null once its editor is closed.
   */
  internal fun dropIn(drop: TextDropBetween, source: () -> EditSession?) {
    val moves = !drop.copies && source()?.isWritable() == true
    val missedBefore = missedStates
    var isTaken = { false }
    var waits = false
    perform {
      isTaken = { false }
      if (drop.into.text != text || guardedBlocks()?.refuses(drop.to, drop.to) == true)
        return@perform
      val before = text
      val edited =
        edit(
          "Paste",
          "Paste",
          DROP_GROUP,
          DROP_GROUP,
          at = { CaretEdit(drop.to, "", drop.dragged, drop.to) },
        ) { patch ->
          RdApplyPatchRequest(patch)
        }
      if (!edited) return@perform
      val made = text
      sendTransparentMarker(checksEdit = true)
      val end = drop.to + drop.dragged.length
      // `CommandMerger.shouldFlush`: a command of another group would end the Undo step here.
      sendCaretChange(listOf(EditorCaret(primary.id, drop.to, drop.to, end)), group = DROP_GROUP)
      // The user may have typed on meanwhile: only what this edit put in counts.
      isTaken = {
        missedStates == missedBefore && mergedEdits(text, before, made) == Restored.Already
      }
      if (!waits) afterPendingEdits { if (moves && isTaken()) source()?.dropOut(drop) }
      waits = true
    }
  }

  /**
   * The second half (`EditorTransferHandler.removeDraggedOutFragment`): the dragged text goes from
   * its old place, unless something else is there by now.
   */
  internal fun dropOut(drop: TextDropBetween) =
    perform(atEveryCaret = true) {
      val start = movedPlace(drop.from.text, text, drop.from.selectionStart)
      if (!text.startsWith(drop.dragged, start)) return@perform
      val edited =
        edit(
          "Move Selection",
          "Move Selection",
          DROP_GROUP,
          DROP_GROUP,
          at = { null },
          elsewhere = listOf(CaretEdit(start, drop.dragged, "")),
        ) { patch ->
          RdApplyPatchRequest(patch)
        }
      if (edited) sendTransparentMarker(checksEdit = true)
    }

  /**
   * Puts the edits back that made [result] of [base], as [restoredEdits] says: one command, so one
   * Undo takes them back; the carets stay at their text. Compared anew whenever the edit runs
   * again, e.g. since another client's change came first. [answered] hears what became of them once
   * the backend has them or refused them.
   */
  internal fun putBack(
    base: String,
    result: String,
    savedHash: String?,
    mayMerge: Boolean = true,
    answered: (PutBack) -> Unit,
  ) {
    var outcome: () -> PutBack = { PutBack.Refused }
    var waits = false
    fun answerLater() {
      if (!waits) afterPendingEdits { answered(outcome()) }
      waits = true
    }
    perform(atEveryCaret = true) {
      val before = text
      val restored = restoredEdits(before, base, result, savedHash, mayMerge)
      if (restored !is Restored.Changes) {
        outcome = {
          if (restored == Restored.Already) PutBack.Already else PutBack.Conflict(before)
        }
        return@perform answerLater()
      }
      val changes =
        restored.changes.asReversed().map { CaretEdit(it.offset, it.removed, it.inserted) }
      val edited =
        edit(
          "#",
          "#",
          null,
          null,
          splitReplacement = false,
          at = { null },
          elsewhere = changes,
        ) { patch ->
          RdApplyPatchRequest(patch)
        }
      val made = text
      if (edited) sendTransparentMarker(checksEdit = true)
      outcome = {
        when {
          !edited -> PutBack.ReadOnly
          // The user may have typed on meanwhile: only what this edit put in counts.
          mergedEdits(text, before, made) == Restored.Already ->
            PutBack.Done(restored.changes.first().offset)
          else -> PutBack.Refused
        }
      }
      answerLater()
    }
  }

  /**
   * Every change of the text made here. As `EditorModificationUtil.requestWriting` before an edit
   * in JetBrains Client, it changes nothing in a read-only file: the backend answers a patch for
   * one with success and doesn't apply it, so the text here would no longer be the file's. Answers
   * whether it changed the text.
   *
   * One command for all carets, as `CaretModelImpl.runForEachCaret` runs an action: [at] gives the
   * change at one caret, from the first in the text to the last, each in the text and with the
   * places the changes before it left; null for none there. Then carets that meet become one.
   * [elsewhere]: changes in places without a caret, from the last in the text to the first.
   *
   * In a Unified diff's deleted lines nothing happens ([guardedBlocks]), as in IntelliJ, but the
   * other carets still do their edit (D91). The backend would run a key at every caret and stop at
   * the first refused one, so it gets the changes themselves then.
   */
  private fun edit(
    startName: String,
    finishName: String,
    startGroup: RdCmdGroupId?,
    finishGroup: RdCmdGroupId?,
    splitReplacement: Boolean = true,
    wholeTextReplaced: Boolean = false,
    at: (EditorCaret) -> CaretEdit?,
    elsewhere: List<CaretEdit> = emptyList(),
    request: (RdPatch) -> RdRequest,
  ): Boolean {
    var before = snapshot()
    var stateBefore = caretState()
    var editorBefore = editorVersion
    val oldVersion = documentVersion
    val documentChanges = mutableListOf<RdDocumentChange>()
    val textEdits = mutableListOf<TextEdit>()
    // The same as the document changes: what the other editors' carets see.
    val caretEdits = mutableListOf<TextEdit>()
    val moved = carets.toMutableList()
    var guards = guardedBlocks()
    fun isGuarded(change: CaretEdit) =
      guards?.refuses(change.offset, change.offset + change.removed.length) == true
    // Half of a command would double the text or lose it.
    if (elsewhere.any(::isGuarded)) return false
    var caretRefused = false
    fun make(change: CaretEdit): Boolean {
      if (textEdits.isEmpty() && !isWritable()) {
        refused()
        return false
      }
      if (textEdits.isEmpty() && askBeforeEdit()) {
        // The same carets, but the question counted them.
        before = snapshot()
        stateBefore = caretState()
        editorBefore = editorVersion
      }
      documentChanges += documentChanges(change, splitReplacement, wholeTextReplaced)
      val textEdit =
        TextEdit(
          change.offset,
          change.removed.length,
          change.inserted.length,
          blank = change.inserted.isBlank(),
          pushesCaret =
            change.inserted.isBlank() &&
              change.inserted.none { it == '\n' || it == '\r' } &&
              text.getOrNull(change.offset - 1)?.isWhitespace() == true,
        )
      textEdits += textEdit
      guards = guards?.movedBy(listOf(textEdit))
      caretEdits +=
        if (splitReplacement && textEdit.removedLength > 0 && textEdit.insertedLength > 0)
          listOf(
            TextEdit(textEdit.offset, textEdit.removedLength, 0),
            textEdit.copy(removedLength = 0),
          )
        else listOf(textEdit)
      for (other in moved.indices) moved[other] = moved[other].movedBy(textEdit)
      return true
    }
    for (change in elsewhere) if (!make(change)) return false
    for (index in moved.indices) {
      val change = at(moved[index]) ?: continue
      if (!change.movesOnly && isGuarded(change)) {
        caretRefused = true
        continue
      }
      if (!change.movesOnly && !make(change)) return false
      moved[index] = EditorCaret(moved[index].id, change.caretAfter, past = change.pastAfter)
    }
    if (textEdits.isEmpty()) {
      val (after, kept) = mergedCarets(moved, primary.id)
      if (after != carets) sendCaretChange(after, kept)
      return false
    }
    val newVersion = documentVersion
    caretModel.takeCarets(moved)
    // The backend moves the other editors' carets with the text, and tells of each of them in its
    // answer: one snapshot before the change and one after (trace in docs/plans/editor-splits.md).
    val others = caretModels.filter { it !== caretModel && it.version.caretModelVersion >= 0 }
    for (other in others) {
      other.takeCarets(other.carets.map { caretEdits.fold(it, EditorCaret::movedBy) })
      other.version =
        RdEditorVersion(
          other.version.caretModelVersion + 2,
          newVersion.hash,
          caretHash(other.carets),
        )
    }
    editorVersion =
      RdEditorVersion(editorBefore.caretModelVersion + 2, newVersion.hash, caretHash())
    val commandId = commands.next()
    val patch =
      RdPatch(
        changes =
          listOf(
            commandStart(commandId, startName, startGroup),
            RdCaretStateSnapshot(true, stateBefore, identity.editorId),
            *documentChanges.toTypedArray(),
            RdCaretStateSnapshot(false, caretState(), identity.editorId),
            commandFinish(commandId, finishName, finishGroup),
          ),
        features = emptyList(),
        expectedItemVersions =
          listOf(
            commandVersion(),
            RdPatchEditorVersion(editorBefore, identity.editorId),
            documentItemVersion(oldVersion),
          ),
        updatedItemVersions =
          listOf(
            RdPatchEditorVersion(editorVersion, identity.editorId),
            documentItemVersion(newVersion),
          ),
      )
    commands.finished(commandId)
    val expected =
      if (others.isEmpty()) patch
      else
        RdPatch(
          patch.changes +
            others.map { RdCaretStateSnapshot(false, caretState(it), it.identity.editorId) },
          patch.features,
          patch.expectedItemVersions,
          patch.updatedItemVersions,
        )
    submit(
      if (caretRefused) RdApplyPatchRequest(patch) else request(patch),
      expected,
      before,
      textEdits,
    )
    report(textEdits)
    return true
  }

  /** Makes [change] in the text; what the protocol says of it. */
  private fun documentChanges(
    change: CaretEdit,
    splitReplacement: Boolean,
    wholeTextReplaced: Boolean,
  ): List<RdDocumentChange> {
    // Replacing a selection is two document changes on the backend: delete the selection, then
    // insert. Recorded:
    // typing 'x' over ");" at 208 answers change(208, -');', +'') v0->1, then change(208, +'x')
    // v1->2.
    val parts =
      if (splitReplacement && change.removed.isNotEmpty() && change.inserted.isNotEmpty())
        listOf(change.removed to "", "" to change.inserted)
      else listOf(change.removed to change.inserted)
    val offset = change.offset
    return parts.map { (removed, inserted) ->
      val from = documentVersion
      val to =
        RdDocumentVersion(
          from.value + 1,
          VersionHashes.change(from.hash, offset, offset, text.length, removed, inserted),
        )
      replaceText(offset, offset + removed.length, inserted)
      documentVersion = to
      RdDocumentChange(
        offset,
        offset,
        inserted,
        removed,
        RdTextModificationKind.NotSpecified,
        text.length - inserted.length + removed.length,
        null,
        wholeTextReplaced,
        identity.documentId,
        to,
        from,
        uniqueId,
      )
    }
  }

  /** Takes [moved] as the carets; those that meet become one ([mergedCarets]). */
  private fun CaretModel.takeCarets(moved: List<EditorCaret>) {
    val (merged, kept) = mergedCarets(moved, primary.id)
    carets = merged
    primaryCaret = kept
  }

  /**
   * After every edit command JetBrains Client sends an empty transparent command; it advances the
   * command chain. [checksEdit]: it also expects the document's version; see [replace].
   */
  private fun sendTransparentMarker(
    checksEdit: Boolean = pending.lastOrNull()?.request is RdApplyPatchRequest,
  ) {
    val commandId = commands.next()
    val meta = undoMeta()
    val patch =
      RdPatch(
        changes =
          listOf(
            RdCmdItem(
              RdPatchCmdStart(
                commandId,
                null,
                null,
                RdCommandName("#"),
                RdUndoConfirmationPolicy.DEFAULT,
                true,
                meta,
              ),
            ),
            RdCmdItem(
              RdPatchCmdFinish(
                commandId,
                null,
                null,
                RdCommandName("#"),
                RdUndoConfirmationPolicy.DEFAULT,
                true,
                meta,
              ),
            ),
          ),
        features = emptyList(),
        expectedItemVersions =
          listOfNotNull(
            commandVersion(),
            documentItemVersion(documentVersion).takeIf { checksEdit },
          ),
        updatedItemVersions = emptyList(),
      )
    commands.finished(commandId)
    submit(RdApplyPatchRequest(patch), patch, snapshot(), checksEdit = checksEdit)
  }

  /** An edit's check that stays queued while the text under it changed expects the version now. */
  private fun expectVersionNow(check: Pending) {
    val patch = (check.request as RdApplyPatchRequest).patch
    check.request =
      RdApplyPatchRequest(
        RdPatch(
          patch.changes,
          patch.features,
          patch.expectedItemVersions.filterNot { it is RdPatchDocumentVersion } +
            documentItemVersion(documentVersion),
          patch.updatedItemVersions,
        ),
      )
  }

  private fun submit(
    request: RdRequest,
    patch: RdPatch,
    before: Snapshot,
    edits: List<TextEdit> = emptyList(),
    checksEdit: Boolean = false,
  ) {
    // A text change is a new undo step on the backend, and it empties the redo stack.
    if (edits.isNotEmpty()) editedSinceUndoSizes = true
    val again = replayed?.removeFirstOrNull()
    if (again != null) {
      again.request = request
      again.speculative = patch
      again.undoState = before
      again.edits = edits
      again.checksEdit = checksEdit
      if (resendReplayed) {
        again.requestId = sendOrHold(request, again.waits)
        again.sentAfter = applied
      }
      pending.addLast(again)
      debug { "replayed #${again.requestId} ${describe(patch)}" }
      return
    }
    val waits = isAsking && !makesQuestion
    val requestId = sendOrHold(request, waits)
    debug {
      "send #$requestId ${request::class.simpleName} ${describe(patch)} -> text ${text.length} chars, caret $caret ($selectionStart..$selectionEnd)"
    }
    pending.addLast(
      Pending(
        requestId,
        request,
        patch,
        before,
        edits,
        currentAction,
        applied,
        checksEdit,
        asks = makesQuestion,
        waits = waits,
      ),
    )
  }

  /**
   * A patch for the log: the editor's caret version and the document's value it expects and leaves,
   * ours now, then its items. Example: `expects [3, 1] leaves [5, 2] ours 7/3 [caret(159), …]`.
   */
  private fun describe(patch: RdPatch) =
    "expects ${versionNumbers(patch.expectedItemVersions)} leaves ${versionNumbers(patch.updatedItemVersions)} " +
      "ours ${editorVersion.caretModelVersion}/${documentVersion.value} ${describeItems(patch)}"

  /** A request for the log: `key 'x'`, `action EditorEnter`, or its class name. */
  private fun what(request: RdRequest) =
    when (request) {
      is RdTypeKeyRequest -> "key '${request.char}'"
      is RdCallEditorActionRequest -> "action ${request.actionId}"
      else -> request::class.simpleName.orEmpty()
    }

  private fun versionNumbers(versions: List<RdPatchItemVersion>) = versions.mapNotNull {
    (it as? RdPatchEditorVersion)?.version?.caretModelVersion
      ?: (it as? RdPatchDocumentVersion)?.version?.value
  }

  private fun describeItems(patch: RdPatch) =
    patch.changes.mapNotNull { item ->
      when (item) {
        is RdDocumentChange ->
          "change(${item.offset}, -'${item.oldText.replace("\n", "\\n")}', +'${item.newText.replace("\n", "\\n")}', len ${item.oldDocumentLength}, v${item.oldVersion.value}->${item.newVersion.value}, whole=${item.isWholeTextReplaced})"
        is RdResetDocumentChange -> "reset(${item.text.length} chars, v${item.newVersion.value})"
        is RdCaretStateSnapshot -> "caret(${describe(item.state)})"
        is RdCaretStateChange -> "caretChange(${describe(item.newState)})"
        else -> null
      }
    }

  /** Example: two carets, the second with a selection, `10 10..10, 50 50..53`. */
  private fun describe(state: RdCaretState) =
    state.carets.joinToString { caret ->
      "${caret.offset.offset} ${caret.selection.start.offset}..${caret.selection.end.offset}"
    }

  private inline fun debug(message: () -> String) {
    if (DEBUG) println("[edit] ${message()}")
  }

  /** Undoes all pending local edits (newest first); [pending] itself is left as it is. */
  private fun rollBackPending() = rollBack(pending)

  /** Undoes the local edits of [last], the end of [pending]. */
  private fun rollBack(last: List<Pending>) {
    val oldest = last.firstOrNull() ?: return
    // The highlights must hear how the text moves back, newest edit first; with the next report, so
    // that the text without the pending edits is never shown.
    for (request in last.reversed()) for (edit in request.edits.reversed()) {
      rolledBack += TextEdit(edit.offset, edit.insertedLength, edit.removedLength)
    }
    restore(oldest.undoState)
  }

  /**
   * Applies a backend patch like JetBrains Client (`applyBackendChangesOnly`): our versions must
   * equal its expected ones before and its updated ones after, computed here item by item. False
   * when they don't: Ideate and the backend are out of step.
   */
  private fun applyChecked(patch: RdPatch, isAnswer: Boolean = false): Boolean {
    if (!versionsMatch(patch.expectedItemVersions, "expected")) return false
    // Reported once for the whole patch, as IntelliJ's bulk update does: each report goes through
    // all highlights, and Reformat Code can change thousands of lines (issue 525).
    val edits = patch.changes.mapNotNull(::applyItem)
    // Compared before the listeners hear of it: one of them puts a saved caret back
    // (ClientSession.restoreCaret → moveCaret), which moves our editor version one step on.
    val matches = versionsMatch(patch.updatedItemVersions, "updated")
    guardBackendText(patch, edits)
    if (!isAnswer)
      question?.let {
        it.carets = it.carets.map { caret -> edits.fold(caret, EditorCaret::movedBy) }
      }
    report(edits)
    return matches
  }

  /**
   * Whether our document and editor versions are [versions] (only the entries for this editor and
   * its document). Not checked before the first version came (opening the file).
   */
  private fun versionsMatch(versions: List<RdPatchItemVersion>, what: String): Boolean {
    for (version in versions) {
      val (ours, theirs) =
        when {
          version is RdPatchDocumentVersion && version.id == identity.documentId ->
            documentVersion.takeIf { it.value >= 0 } to version.version
          version is RdPatchEditorVersion ->
            caretModelOf(version.id)?.version?.takeIf { it.caretModelVersion >= 0 } to
              version.version
          else -> null to null
        }
      if (ours != null && ours != theirs) {
        println("[edit] $what version: ours $ours, backend's $theirs")
        return false
      }
    }
    return true
  }

  /** A comparison replaces the whole text; any other change moves the deleted lines. */
  private fun guardBackendText(patch: RdPatch, edits: List<TextEdit>) {
    val isNewText = edits.any { it.wholeText } || patch.changes.any { it is RdResetDocumentChange }
    confirmedGuards = if (isNewText) null else confirmedGuards?.movedBy(edits)
    guardComparedText()
    if (confirmedGuards != null) awaitsLinesOf = null
    else if (isNewText && comparison != null) awaitLines()
  }

  /** Applies [item]; the change of the text, if it is one, for [changed]. */
  private fun applyItem(item: RdPatchItem): TextEdit? {
    when (item) {
      is RdResetDocumentChange ->
        if (item.documentId == identity.documentId) {
          val oldLength = text.length
          text = item.text
          change = null
          documentVersion = item.newVersion
          uniqueId = item.uniqueId
          return TextEdit(0, oldLength, text.length)
        }
      is RdDocumentChange ->
        if (item.documentId == identity.documentId) {
          val end = (item.offset + item.oldText.length).coerceAtMost(text.length)
          replaceText(item.offset, end, item.newText)
          documentVersion = item.newVersion
          return TextEdit(
            item.offset,
            item.oldText.length,
            item.newText.length,
            // Only an insertion has a side, and a whole text has none (`applyDocumentChange`).
            if (item.oldText.isEmpty() && item.isWholeTextReplaced != true) item.modificationKind
            else RdTextModificationKind.NotSpecified,
            blank = item.newText.isBlank(),
            wholeText = item.isWholeTextReplaced == true,
          )
        }
      is RdSelectionChangeBase ->
        caretModelOf(item.editorId)?.let { caretModel ->
          val state =
            when (item) {
              is RdCaretStateSnapshot -> item.state
              is RdCaretStateChange -> item.newState
              else -> null
            }
          if (state != null && state.carets.isNotEmpty()) {
            // Undo can bring back a caret behind a line's end; only the mode has places there.
            caretModel.carets =
              state.carets.map(::EditorCaret).map {
                if (caretModel.columnMode) it else it.copy(past = 0, anchorPast = 0)
              }
            caretModel.primaryCaret = state.primaryCaretId
          }
          // One step per caret item, as both sides count (docs/edit-protocol-backend.md 4.2).
          if (state != null)
            caretModel.version =
              RdEditorVersion(
                caretModel.version.caretModelVersion + 1,
                state.documentVersion.hash,
                caretHash(caretModel.carets),
              )
        }
      is RdStackSizeItem -> {
        if (item.undoSize == -1 && item.redoSize == -1) undoCorrupted = true
        undoSizesKnown = !undoCorrupted
        editedSinceUndoSizes = false
        if (undoCorrupted) backendUndo = null
        else if (item.fileId == null) {
          undoSizes = listOf(item.undoSize, undoSizes[1])
          redoSizes = listOf(item.redoSize, redoSizes[1])
        } else {
          undoSizes = listOf(undoSizes[0], item.undoSize)
          redoSizes = listOf(redoSizes[0], item.redoSize)
        }
      }
      else -> Unit
    }
    return null
  }

  /** The backend's versions win over our own computation. */
  private fun takeVersions(patch: RdPatch) {
    takeVersions(patch.updatedItemVersions)
    for (item in patch.changes) if (item is RdStackSizeItem) applyItem(item)
  }

  private fun takeVersions(versions: List<RdPatchItemVersion>) {
    for (version in versions) {
      when {
        version is RdPatchEditorVersion -> caretModelOf(version.id)?.version = version.version
        version is RdPatchDocumentVersion && version.id == identity.documentId ->
          documentVersion = version.version
      }
    }
  }

  /**
   * Same changes of this document and same final carets: the backend did exactly what we did
   * locally. An edit in a Unified diff is answered with the change of the file too.
   */
  private fun sameEdit(speculative: RdPatch, answer: RdPatch): Boolean {
    fun edits(patch: RdPatch) =
      patch.changes
        .filterIsInstance<RdDocumentChange>()
        .filter { it.documentId == identity.documentId }
        .map { Triple(it.offset, it.oldText, it.newText) }
    // By editor: the backend tells of all editors of the document, in an order of its own.
    fun lastCarets(patch: RdPatch) =
      patch.changes
        .filterIsInstance<RdSelectionChangeBase>()
        .filter { caretModelOf(it.editorId) != null }
        .associate { item ->
          val state =
            (item as? RdCaretStateSnapshot)?.state ?: (item as? RdCaretStateChange)?.newState
          item.editorId to
            state?.carets?.map {
              Triple(it.offset.offset, it.selection.start.offset, it.selection.end.offset)
            }
        }
    return edits(speculative) == edits(answer) && lastCarets(speculative) == lastCarets(answer)
  }

  /**
   * Whether the backend counted as many caret changes as we did. Its paste or Delete Line can move
   * the caret once more to the same place; JetBrains Client then keeps the text and goes on from
   * the backend's versions (docs/edit-protocol-client.md 4.1, "Equivalent").
   */
  private fun sameCaretSteps(speculative: RdPatch, answer: RdPatch): Boolean {
    fun steps(patch: RdPatch) =
      patch.updatedItemVersions
        .filterIsInstance<RdPatchEditorVersion>()
        .filter { caretModelOf(it.id) != null }
        .associate { it.id to it.version.caretModelVersion }
    val answered = steps(answer)
    return steps(speculative).all { (editor, count) -> (answered[editor] ?: count) == count }
  }

  private fun snapshot() = Snapshot(text, documentVersion, caretModels.map { it to it.state })

  private fun restore(snapshot: Snapshot) {
    text = snapshot.text
    change = null
    documentVersion = snapshot.version
    for ((caretModel, state) in snapshot.caretModels) caretModel.state = state
  }

  private fun caretState(of: CaretModel = caretModel): RdCaretState {
    fun position(offset: Int, past: Int = 0) = DocOffsetAndVirtualModel(offset, past, false)
    return RdCaretState(
      of.primary.id,
      of.carets.map {
        RdCaret(
          it.id,
          // As JetBrains Client: the caret's columns behind the line's end, not the selection's.
          position(it.offset, it.past),
          RdSelection(position(it.selectionStart), position(it.selectionEnd)),
        )
      },
      documentVersion,
    )
  }

  /** `EditorVersionsKt.computeHash`: only the first caret in the text counts. */
  private fun caretHash(carets: List<EditorCaret> = this.carets) =
    carets.first().let {
      VersionHashes.caret(it.id.number, it.offset, it.selectionStart, it.selectionEnd)
    }

  private fun commandVersion() = RdCmdItemVersion(RdCmdVersion(commands.lastFinished), RdCmdId())

  private fun documentItemVersion(version: RdDocumentVersion) =
    RdPatchDocumentVersion(version, uniqueId, identity.documentId)

  private fun undoMeta(): List<RdUndoMeta> {
    val strict = RdFileEditorIdStrict(identity.fileEditorId, false)
    return listOf(
      RdUndoMeta(null, strict, emptyList(), false),
      RdUndoMeta(identity.projectId, strict, emptyList(), false),
    )
  }

  private fun commandStart(commandId: Long, name: String, group: RdCmdGroupId?) =
    RdCmdItem(
      RdPatchCmdStart(
        commandId,
        identity.projectId,
        group,
        RdCommandName(name),
        RdUndoConfirmationPolicy.DEFAULT,
        false,
        undoMeta(),
      ),
    )

  private fun commandFinish(commandId: Long, name: String, group: RdCmdGroupId?) =
    RdCmdItem(
      RdPatchCmdFinish(
        commandId,
        identity.projectId,
        group,
        RdCommandName(name),
        RdUndoConfirmationPolicy.DEFAULT,
        false,
        undoMeta(),
      ),
    )

  /** The state the action is invoked in (caret before the action), as JetBrains Client sends it. */
  fun actionTimestamps(beforeRequest: Long? = null): ActionTimestampSetModel {
    val state =
      beforeRequest?.let { id -> pending.firstOrNull { it.requestId > id } }?.undoState
        ?: snapshot()
    val document = DocumentTimestampModel(identity.documentId, state.version)
    return ActionTimestampSetModel(
      listOf(
        com.jetbrains.rd.ide.model.EditorTimestampModel(
          identity.editorId,
          state.carets(caretModel).map {
            CaretTimestampModel(
              RangeMarkerTimestampModel(
                RdTextRange(it.selectionStart, it.selectionEnd),
                true,
                document,
              ),
              OffsetTimestampModel(it.offset, false, document),
            )
          },
        ),
        *listOfNotNull(identity.fileEditorId?.let(::FileEditorTimestampModel)).toTypedArray(),
        *placeTimestamps(identity.editorId).toTypedArray(),
      ),
    )
  }

  /**
   * The same for [editorId], another editor of this document (a diff side of a file with a tab),
   * without its carets: this session doesn't follow them, and the backend refuses a request whose
   * caret isn't where its own is.
   */
  fun actionTimestampsOf(editorId: TextControlId) =
    ActionTimestampSetModel(placeTimestamps(editorId))

  private fun placeTimestamps(editorId: TextControlId) =
    listOfNotNull(
      ProjectTimestampModel(identity.projectId),
      identity.fileId?.let(::VirtualFileTimestampModel),
      ControlTimestampModel(EditorComponentId(editorId)),
      identity.fileId?.let { VirtualFileArrayTimestampModel(listOf(it)) },
    )
}

/**
 * Two neighbouring lines Sort Lines leaves as they are: equal ones near [caret], else the nearest
 * in the order of the backend's comparison (`Arrays.parallelSort` in `SortLinesAction`). Only where
 * [isFree]. The answer is the selection for them, from the second character of the first line to
 * before the last one of the second: it touches both lines and grows, so its answer isn't empty.
 */
internal fun linesInOrder(
  text: String,
  caret: Int,
  isFree: (start: Int, end: Int) -> Boolean = { _, _ -> true },
): Pair<Int, Int>? {
  val caretLine = (0 until caret).count { text[it] == '\n' }
  var best: Pair<Int, Int>? = null
  var bestRank = Int.MAX_VALUE
  var start = 0
  var line = 0
  while (true) {
    val end = text.indexOf('\n', start)
    if (end < 0) return best
    val nextEnd = text.indexOf('\n', end + 1).let { if (it < 0) text.length else it }
    val distance = abs(line - caretLine)
    if (nextEnd - end > 2) {
      val order = text.substring(start, end).compareTo(text.substring(end + 1, nextEnd))
      val rank =
        if (order == 0 && distance <= EQUAL_LINES_DISTANCE) distance
        else EQUAL_LINES_DISTANCE + 1 + distance
      if (order <= 0 && rank < bestRank && isFree(start, nextEnd)) {
        best = minOf(start + 1, end) to nextEnd - 1
        bestRank = rank
      }
    }
    start = end + 1
    line++
  }
}

/**
 * Whether Undo may do something. Examples: nothing known yet → [backendSays] (the `$Undo` update),
 * true while it hasn't answered; sizes known and all 0 → false; sizes 0 but typed since → true.
 */
internal fun undoAvailable(
  sizesKnown: Boolean,
  editedSince: Boolean,
  anyUndo: Boolean,
  backendSays: Boolean? = null,
) = editedSince || if (sizesKnown) anyUndo else backendSays ?: true

/**
 * Whether Redo has something: the sizes are known, say so, and nothing was typed since. On the
 * [backendAction] path (no file editor id, sizes never known) always true.
 */
internal fun redoAvailable(
  sizesKnown: Boolean,
  editedSince: Boolean,
  anyRedo: Boolean,
  backendAction: Boolean = false,
) = backendAction || (sizesKnown && !editedSince && anyRedo)

/**
 * The backend's answer to [asked]'s request [requestId]. Undo of a change in several files comes as
 * one patch, so the other open editors take their documents' part of it.
 */
internal fun List<EditSession>.answered(asked: EditSession, requestId: Long, patch: RdPatch?) {
  asked.response(requestId, patch)
  if (patch == null) return
  filter { it !== asked && it.concerns(patch) }.forEach { it.backendPatch(patch) }
}

/** How Undo and Redo reach the backend. */
enum class UndoPath {
  /** The speculative undo, `RdUndoRedoRequest` for the file editor ([EditSession.undo]). */
  UNDO_REDO_REQUEST,
  /** `$Undo` / `$Redo` run by the backend in the editor's data context, as a shortcut runs them. */
  BACKEND_ACTION,
}

/**
 * JetBrains Client's rule (`UndoRedoActionCustomization.getActionCallStrategy`,
 * docs/edit-protocol-client.md 1.5): the local `FrontendOnly` undo (`RdUndoRedoRequest`) only when
 * the undo manager is a `FrontendUndoManager` for a file editor with a known id; otherwise null,
 * and the action falls back to the backend's `$Undo` / `$Redo`. Example: the commit message box, an
 * in-memory document in an embedded editor, has no file editor id → [UndoPath.BACKEND_ACTION]. The
 * box has no file editor id at all (`fileEditorId == null`, `fileEditorKnown` stays true), a
 * guessed tab id has `fileEditorKnown == false`; both go to the backend action.
 */
internal fun undoPath(identity: EditorIdentity) =
  if (identity.fileEditorKnown && identity.fileEditorId != null) UndoPath.UNDO_REDO_REQUEST
  else UndoPath.BACKEND_ACTION

/**
 * One caret of an editor: its [offset] and its selection, both ends equal to [offset] without one.
 * [id] is the protocol's: its number grows with every caret an editor gets, on either side, and is
 * never used again, so the smallest one is the oldest caret
 * (`PatchEngineEditorSynchronizer.createNextId`).
 *
 * In column selection mode the caret can stand [past] columns behind the line's end that [offset]
 * is (`CaretImpl.isInVirtualSpace`), and the other end of its selection [anchorPast] columns.
 */
data class EditorCaret(
  val id: RdCaretId = FIRST_CARET,
  val offset: Int = 0,
  val selectionStart: Int = offset,
  val selectionEnd: Int = offset,
  val past: Int = 0,
  val anchorPast: Int = if (selectionStart == selectionEnd) past else 0,
) {
  internal constructor(
    caret: RdCaret,
  ) : this(
    caret.id,
    caret.offset.offset,
    caret.selection.start.offset,
    caret.selection.end.offset,
    caret.offset.virtualDelta,
  )

  /** `CaretImpl.hasSelection`: also of columns behind the line's end. */
  val hasSelection
    get() = selectionStart < selectionEnd || past != anchorPast

  /** The columns behind the line's end where the selection starts and ends. */
  internal val startPast
    get() = if (isAtStart) past else anchorPast

  internal val endPast
    get() = if (isAtStart) anchorPast else past

  private val isAtStart
    get() = if (selectionStart == selectionEnd) past <= anchorPast else offset == selectionStart

  /** The end of the selection that stays when it is extended; the caret without a selection. */
  val anchor
    get() = if (selectionStart == offset) selectionEnd else selectionStart

  internal fun within(length: Int) =
    EditorCaret(
      id,
      offset.coerceIn(0, length),
      selectionStart.coerceIn(0, length),
      selectionEnd.coerceIn(0, length),
      past,
      anchorPast,
    )

  /**
   * Where the caret and its selection are after [edit], made at another caret. Text inserted right
   * at it doesn't move it (`CaretImpl.PositionMarker`, `RangeMarkerImpl.processIfOnePoint`).
   */
  internal fun movedBy(edit: EditSession.TextEdit): EditorCaret {
    if (
      selectionStart == selectionEnd &&
        offset == edit.offset &&
        edit.removedLength == 0 &&
        !edit.pushesCaret
    )
      return this
    return EditorCaret(
      id,
      edit.shiftedStart(offset, offset),
      edit.shiftedStart(selectionStart, selectionStart),
      edit.shiftedStart(selectionEnd, selectionEnd),
      past,
      anchorPast,
    )
  }

  private val hasOnlyVirtualSelection
    get() = selectionStart == selectionEnd && past != anchorPast

  /** `CaretImpl.overlaps`. */
  internal fun overlaps(other: EditorCaret) =
    (offset == other.offset && past == other.past) ||
      ((hasOnlyVirtualSelection || other.hasOnlyVirtualSelection) &&
        (selectionStart == other.selectionStart || selectionEnd == other.selectionEnd)) ||
      (selectionStart < other.selectionStart && selectionEnd > other.selectionStart) ||
      (selectionStart > other.selectionStart && selectionStart < other.selectionEnd) ||
      (selectionStart == other.selectionStart &&
        other.selectionEnd != other.selectionStart &&
        selectionEnd > selectionStart)
}

internal val CARET_ORDER = compareBy(EditorCaret::offset, EditorCaret::past)

/**
 * [carets] by their place in the text, and carets that meet as one
 * (`CaretModelImpl.mergeOverlappingCaretsAndSelections`): the earlier one stays when the later one
 * is inside its selection or at the same place, otherwise the later one, with both selections as
 * one. The second value is the primary caret: [primary], or the one it became part of.
 */
internal fun mergedCarets(
  carets: List<EditorCaret>,
  primary: RdCaretId,
): Pair<List<EditorCaret>, RdCaretId> {
  val merged = mutableListOf<EditorCaret>()
  var keptPrimary = primary
  for (caret in carets.sortedWith(CARET_ORDER)) {
    var current = caret
    while (merged.isNotEmpty() && current.overlaps(merged.last())) {
      val earlier = merged.removeLast()
      val earlierStays = current.offset in earlier.selectionStart..earlier.selectionEnd
      val stays = if (earlierStays) earlier else current
      val goes = if (earlierStays) current else earlier
      if (goes.id == keptPrimary) keptPrimary = stays.id
      val start = minOf(earlier.selectionStart, current.selectionStart)
      val end = maxOf(earlier.selectionEnd, current.selectionEnd)
      current = if (start < end) stays.copy(selectionStart = start, selectionEnd = end) else stays
    }
    merged += current
  }
  return merged to keptPrimary
}

internal val FIRST_CARET = RdCaretId(true, 1)

/**
 * Whether [start] until [end] is a whole word of [text]: no letter goes on at either side. In `aaa`
 * the last two letters are none.
 */
internal fun isWholeWord(text: String, start: Int, end: Int): Boolean =
  start in 0..<end &&
    end <= text.length &&
    text.substring(start, end).none(Char::isWhitespace) &&
    text.getOrNull(start - 1)?.isInWord() != true &&
    text.getOrNull(end)?.isInWord() != true

/**
 * The word at [offset] of [text], empty when there is none. An apostrophe can be in it (`don't`).
 */
internal fun wordAround(text: String, offset: Int): IntRange {
  fun isLetter(at: Int) = text.getOrNull(at)?.isInWord() == true
  fun isInWord(at: Int) =
    isLetter(at) ||
      text.getOrNull(at)?.let { it in "'’" } == true && isLetter(at - 1) && isLetter(at + 1)
  var start = offset
  while (isInWord(start - 1)) start--
  var end = offset
  while (isInWord(end)) end++
  return start..<end
}

internal fun Char.isInWord() =
  isLetterOrDigit() || this == '_' || isSurrogate() || category in WORD_MARKS

/** Vowel signs and the like, which several scripts write as characters of their own. */
private val WORD_MARKS =
  setOf(
    CharCategory.NON_SPACING_MARK,
    CharCategory.COMBINING_SPACING_MARK,
    CharCategory.ENCLOSING_MARK,
    CharCategory.FORMAT,
  )

/**
 * Where [offset] of the text [earlier] is in [now], when nothing tells the changes between them; in
 * the part that differs the line and column count.
 */
internal fun movedPlace(earlier: String, now: String, offset: Int): Int {
  if (earlier == now) return offset
  val change = DocumentLines.changeFrom(earlier, now, null)
  if (offset > change.start && offset < change.start + change.removedLength)
    return offsetOf(now, positionOf(earlier, offset))
  val edit = EditSession.TextEdit(change.start, change.removedLength, change.insertedLength)
  return movedPlace(earlier, now, offset, listOf(edit))
}

/**
 * [offset] of [earlier] after [edits], which made it [now]. In text deleted since: where that was.
 * Where text was inserted: behind it, but the end of a line stays on that line.
 */
private fun movedPlace(
  earlier: String,
  now: String,
  offset: Int,
  edits: List<EditSession.TextEdit>,
): Int {
  var before = offset
  var after = offset
  for (edit in edits) {
    if (before != edit.offset || edit.removedLength > 0) before = edit.shiftedStart(before, before)
    after = edit.shiftedStart(after, after)
  }
  val wasLineEnd = offset >= earlier.length || earlier[offset] == '\n'
  val lineEnd = if (wasLineEnd && before < after) now.indexOf('\n', before) else -1
  return if (lineEnd in before until after) lineEnd else after
}
