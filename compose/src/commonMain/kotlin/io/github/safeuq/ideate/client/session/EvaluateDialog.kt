package io.github.safeuq.ideate.client.session

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The open Evaluate dialog of the debug session [id] ([DebugTab.id]). */
data class EvaluateDialogState(
  val id: String,
  /** Its field, by its key in [SessionState.embeddedEditors]; null until it is there. */
  val editor: String? = null,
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

    /** The expression in the field [editor] (`XExpressionDto`), with the text as it is now. */
    fun expression(editor: String): JsonObject?

    /** A new field with [expression], for names as they are at [position]. */
    fun openEditor(
      id: String,
      position: DebugPosition?,
      expression: JsonObject,
      onShown: (editor: String) -> Unit,
    )

    fun closeEditor(editor: String)

    fun selectAll(editor: String)

    fun clearSelection(editor: String)

    fun addToHistory(expression: JsonObject)

    fun evaluate(id: String, expression: JsonObject): ValueTree

    /** Nobody looks at the last result any more. */
    fun dropResult()

    fun addToWatches(id: String, expression: JsonObject)
  }

  /** The last field asked for, and the place in the program it is for. */
  private var requested: Any? = null
  private var position: DebugPosition? = null

  private fun expression() = parts.shown?.editor?.let(parts::expression)

  /**
   * Opens the dialog with [text], all of it selected. One that is open comes to the front: what its
   * field had goes to the recent expressions; without a [text] it stays in the field.
   */
  fun open(id: String, position: DebugPosition?, text: String?) {
    val before = parts.shown
    val same = before?.takeIf { it.id == id }
    if (same != null && text == null) {
      parts.shown = same.copy(asked = same.asked + 1)
      return
    }
    if (same == null) close() else expression()?.takeIf { it.text != text }?.let(::remember)
    parts.shown = (same ?: EvaluateDialogState(id)).copy(asked = (before?.asked ?: 0) + 1)
    openEditor(position, expressionJson(text.orEmpty()), selects = true)
  }

  private fun openEditor(position: DebugPosition?, expression: JsonObject, selects: Boolean) {
    val id = parts.shown?.id ?: return
    val request = Any()
    requested = request
    this.position = position
    parts.openEditor(id, position, expression) { editor ->
      val dialog = parts.shown
      if (dialog == null || requested !== request) return@openEditor parts.closeEditor(editor)
      dialog.editor?.let(parts::closeEditor)
      parts.shown = dialog.copy(editor = editor)
      if (selects) parts.selectAll(editor)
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
    if (now != position) expression()?.let { openEditor(now, it, selects = false) }
  }

  fun evaluate() {
    val dialog = parts.shown ?: return
    val expression = expression() ?: return
    remember(expression)
    dialog.editor?.let(parts::clearSelection)
    parts.shown = dialog.copy(result = parts.evaluate(dialog.id, expression))
  }

  /** `addToWatches`: it isn't evaluated here. */
  fun addToWatches() {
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
    if (expression.text.isNotBlank()) parts.addToHistory(expression)
  }

  private val JsonObject.text
    get() = getValue("expression").jsonPrimitive.content
}
