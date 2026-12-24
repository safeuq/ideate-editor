package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdEditorVersion

/**
 * The carets of one editor, with the version the patch engine counts for them: IntelliJ's
 * `CaretModelImpl`. The editors of a file share its document ([EditSession]), and each has a caret
 * model of its own, e.g. Main.java on both sides of a split.
 */
internal class CaretModel(val identity: EditorIdentity) {
  /** What an undone or replayed action puts back. */
  data class State(
    val carets: List<EditorCaret>,
    val primaryCaret: RdCaretId,
    val version: RdEditorVersion,
  )

  /**
   * The carets by their place in the text, as `CaretModelImpl.getAllCarets` sorts them; never
   * empty.
   */
  var carets = listOf(EditorCaret())
    set(value) {
      field = value
      newestNumber = maxOf(newestNumber, value.maxOf { it.id.number })
    }

  /** The highest number a caret had, on either side; a new one gets the next. */
  var newestNumber = FIRST_CARET.number
    private set

  /** The newest caret, which the view follows (`CaretModel.getPrimaryCaret`). */
  var primaryCaret = FIRST_CARET

  val primary
    get() = carets.firstOrNull { it.id == primaryCaret } ?: carets.first()

  /** Column selection mode (`EditorEx.isColumnMode`), on this side only. */
  var columnMode = false

  /** Typing inserts; false: it overwrites (`EditorEx.isInsertMode`), on this side only. */
  var insertMode = true

  /** The columns as this editor draws them, from when [columnMode] was turned on. */
  var lineColumns: LineColumns? = null

  var version = RdEditorVersion(-1, 0, -1)

  /** See [EditSession.backendCaretMoves]. */
  var backendCaretMoves = 0

  var state
    get() = State(carets, primaryCaret, version)
    set(value) {
      carets = value.carets
      primaryCaret = value.primaryCaret
      version = value.version
    }
}
