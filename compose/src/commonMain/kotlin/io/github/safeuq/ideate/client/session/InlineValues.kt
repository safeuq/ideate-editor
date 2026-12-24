package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle

/**
 * A variable's value behind a line of the editor: `total: 3` (`InlineDebugRenderer`). Without
 * [pieces] only the name shows, for a value that could not be read (`isErrorMessage`). [row] is its
 * [DebugValue.id].
 */
data class InlineValue(
  val name: String,
  val pieces: List<InlinePiece>,
  val row: Int,
  /** An inline watch's: with its icon, and a cross that removes it (`isCustomNode`). */
  val isWatch: Boolean = false,
)

/** Part of a value; one that is not as it was before has another colour. */
data class InlinePiece(val text: String, val changed: Boolean)

/**
 * What a variable showed on a line, now and [before]: once it has changed it stays marked until the
 * program ends (`LinePainter.VariableValue`).
 */
data class InlineText(val now: String, val before: String? = null) {
  fun then(text: String) =
    when {
      text == now -> this
      isCollecting(now) -> copy(now = text)
      else -> InlineText(text, now)
    }

  /** Of an array only the elements that changed are marked (`produceChangedParts`). */
  fun pieces(): List<InlinePiece> {
    if (before == null || before == now || isCollecting(now)) return listOf(InlinePiece(now, false))
    val wrapper = wrapperOf(now)
    if (wrapper == null || wrapperOf(before) == null) return listOf(InlinePiece(now, true))
    val old = elementsOf(before)
    val elements = elementsOf(now)
    return listOf(InlinePiece(wrapper.first, false)) +
      elements.flatMapIndexed { index, element ->
        listOfNotNull(
          InlinePiece(element, element != old.getOrNull(index)),
          InlinePiece(DELIMITER, false).takeIf { index < elements.lastIndex },
        )
      } +
      InlinePiece(wrapper.second, false)
  }
}

private const val DELIMITER = ", "

private fun isCollecting(text: String) = IdeateBundle.message("debug.collecting.data") in text

private fun wrapperOf(text: String) =
  listOf("[" to "]", "{" to "}").find { text.startsWith(it.first) && text.endsWith(it.second) }

/** `StringUtil.split`: without the empty ones. */
private fun elementsOf(text: String) =
  text.drop(1).dropLast(1).split(DELIMITER).filter { it.isNotEmpty() }
