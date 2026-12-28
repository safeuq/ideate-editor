package io.github.safeuq.ideate.client.session

/**
 * The text from [start] to [end] of [text] on its way to [to] in the same editor, where it is moved
 * or, with [copies], copied.
 */
data class TextDrop(
  val text: String,
  val start: Int,
  val end: Int,
  val to: Int,
  val copies: Boolean,
) {
  init {
    require(0 <= start && start < end && end <= text.length) { "No text from $start to $end" }
    require(to in 0..text.length) { "No place $to in the text" }
  }

  /**
   * False where the text would stay as it is: in the dragged text (`EditorImpl.handleDrop`), and
   * for a move right behind it.
   */
  val changes: Boolean
    get() = to < start || to > end || to == end && copies
}

/**
 * The selected text of [from] on its way to [to] in the file [into], both as they were shown then;
 * with [copies] it stays in [from] too.
 */
data class TextDropBetween(
  val from: EditorFile,
  val into: EditorFile,
  val to: Int,
  val copies: Boolean,
) {
  init {
    require(from.selectionStart < from.selectionEnd) { "No selected text" }
    require(to in 0..into.text.length) { "No place $to in the text" }
  }

  val dragged: String
    get() = from.text.substring(from.selectionStart, from.selectionEnd)
}
