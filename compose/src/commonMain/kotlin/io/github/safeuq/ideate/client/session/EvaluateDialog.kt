package io.github.safeuq.ideate.client.session

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** `EvaluationMode`, with `XDebuggerEditorBase`'s history of each. */
enum class EvaluationMode(val historyId: String) {
  EXPRESSION("evaluateExpression"),
  /** Statements, in an editor of several lines. */
  CODE_FRAGMENT("evaluateCodeFragment"),
}

/** The open Evaluate dialog of the debug session [id] ([DebugTab.id]). */
data class EvaluateDialogState(
  val id: String,
  /** Its field, by its key in [SessionState.embeddedEditors]; null until it is there. */
  val editor: String? = null,
  val mode: EvaluationMode = EvaluationMode.EXPRESSION,
  /** What the last Evaluate gave; null before the first one. */
  val result: ValueTree? = null,
  /** Another number brings the dialog to the front. */
  val asked: Int = 0,
)

/**
 * `XDebuggerEvaluationDialog`, one for each window (docs/deviations.md D83). An expression can
 * change the program, so only [evaluate] sends one, never typing or opening. Called on the rd
 * thread only.
 */
internal class EvaluateDialog(private val parts: Parts) {
  /** What the dialog needs of the session. */
  interface Parts {
    /** The dialog as the window shows it; null: closed. */
    var shown: EvaluateDialogState?

    /** The mode the user chose last (`XDebuggerGeneralSettings.evaluationDialogMode`). */
    var keptMode: EvaluationMode

    /** The expression in the field [editor] (`XExpressionDto`), with the text as it is now. */
    fun expression(editor: String): JsonObject?

    /** A new field with [expression] in [mode], for names as they are at [position]. */
    fun openEditor(
      id: String,
      position: DebugPosition?,
      expression: JsonObject,
      mode: EvaluationMode,
      onShown: (editor: String) -> Unit,
    )

    fun closeEditor(editor: String)

    fun selectAll(editor: String)

    fun caret(editor: String): Int

    fun moveCaret(editor: String, offset: Int)

    fun clearSelection(editor: String)

    fun addToHistory(expression: JsonObject, mode: EvaluationMode)

    fun evaluate(id: String, expression: JsonObject): ValueTree

    /** Nobody looks at the last result any more. */
    fun dropResult()

    fun addToWatches(id: String, expression: JsonObject)
  }

  /** The last field asked for, and the place in the program it is for. */
  private var requested: Any? = null
  private var position: DebugPosition? = null

  /** The field's expression, in the dialog's mode (`XExpressionImpl.changeMode`). */
  private fun expression(): JsonObject? {
    val dialog = parts.shown ?: return null
    val expression = dialog.editor?.let(parts::expression) ?: return null
    return JsonObject(expression + ("mode" to JsonPrimitive(dialog.mode.name)))
  }

  /**
   * Opens the dialog with [expression], all of it selected. One that is open comes to the front:
   * what its field had goes to the recent expressions; without an [expression] it stays in the
   * field. Several lines are a code fragment (`XDebuggerEvaluator.getEvaluationMode`), else the
   * mode is the kept one.
   */
  fun open(id: String, position: DebugPosition?, expression: RecentExpression?) {
    val text = expression?.text
    val before = parts.shown
    val same = before?.takeIf { it.id == id }
    if (same != null && text == null) {
      parts.shown = same.copy(asked = same.asked + 1)
      return
    }
    if (same == null) close() else expression()?.takeIf { it.text != text }?.let(::remember)
    val isFragment =
      text.orEmpty().contains('\n') || expression?.mode == EvaluationMode.CODE_FRAGMENT.name
    val mode = if (isFragment) EvaluationMode.CODE_FRAGMENT else parts.keptMode
    parts.shown =
      (same ?: EvaluateDialogState(id)).copy(asked = (before?.asked ?: 0) + 1, mode = mode)
    openEditor(position, expressionJson(expression ?: RecentExpression(""))) {
      if (mode == EvaluationMode.EXPRESSION) parts.selectAll(it)
    }
  }

  /**
   * `SwitchModeAction`: the text, its caret and the result stay. Only this changes
   * [Parts.keptMode].
   */
  fun switchMode() {
    val dialog = parts.shown ?: return
    val editor = dialog.editor ?: return
    val mode = EvaluationMode.entries.first { it != dialog.mode }
    parts.keptMode = mode
    val caret = parts.caret(editor)
    parts.shown = dialog.copy(mode = mode)
    openEditor(position, expression() ?: return) { parts.moveCaret(it, caret) }
  }

  private fun openEditor(
    position: DebugPosition?,
    expression: JsonObject,
    onShown: (editor: String) -> Unit = {},
  ) {
    val (id, _, mode) = parts.shown ?: return
    val request = Any()
    requested = request
    this.position = position
    val changed = JsonObject(expression + ("mode" to JsonPrimitive(mode.name)))
    parts.openEditor(id, position, changed, mode) { editor ->
      val dialog = parts.shown
      if (dialog == null || requested !== request) return@openEditor parts.closeEditor(editor)
      dialog.editor?.let(parts::closeEditor)
      parts.shown = dialog.copy(editor = editor)
      onShown(editor)
    }
  }

  /**
   * The programs changed. At a new place the field gets a new document, as names complete there
   * (`updateSourcePosition`); text and result stay, also while the program runs. The dialog closes
   * with its session (`sessionStopped`).
   */
  fun follow(tabs: List<DebugTab>) {
    val dialog = parts.shown ?: return
    val tab = tabs.firstOrNull { it.id == dialog.id }
    if (tab == null || tab.stopped) return close()
    val now = tab.pause?.position ?: return
    // Before the first field is there its text isn't known: that one stays at its place.
    if (now != position) expression()?.let { openEditor(now, it) }
  }

  fun evaluate() {
    val dialog = parts.shown ?: return
    val expression = expression() ?: return
    remember(expression)
    dialog.editor?.let(parts::clearSelection)
    parts.shown = dialog.copy(result = parts.evaluate(dialog.id, expression))
  }

  /** `addToWatches`: it isn't evaluated here. A code fragment is no watch. */
  fun addToWatches() {
    if (parts.shown?.mode != EvaluationMode.EXPRESSION) return
    val expression = expression()?.takeIf { it.text.isNotBlank() } ?: return
    parts.shown?.let { parts.addToWatches(it.id, expression) }
  }

  fun close() {
    val dialog = parts.shown ?: return
    expression()?.let(::remember)
    requested = null
    parts.dropResult()
    dialog.editor?.let(parts::closeEditor)
    parts.shown = null
  }

  /** `saveTextInHistory`. */
  private fun remember(expression: JsonObject) {
    val mode = parts.shown?.mode ?: return
    if (expression.text.isNotBlank()) parts.addToHistory(expression, mode)
  }

  private val JsonObject.text
    get() = getValue("expression").jsonPrimitive.content
}

/**
 * The tree of values that has the focus, in the Debug window or in the Evaluate dialog's result:
 * `XDebuggerEvaluateActionHandler.extractFocusedDataContext`.
 */
internal class FocusedValues {
  /** Evaluate Expression… for the tree's selected value; null while no tree has the focus. */
  var evaluate: (() -> Unit)? = null

  /** The focused tree's selected value, else [fromEditor]. */
  fun evaluateOr(fromEditor: () -> Unit) = (evaluate ?: fromEditor)()
}
