package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.lazy.LazyListState
import io.github.safeuq.ideate.client.session.VisualLines

/**
 * Where each open file's editor is scrolled to. In IntelliJ that belongs to the file's `Editor`
 * (`ScrollingModelImpl`), one component for as long as its tab is open. Here a view can go and be
 * built anew: a phone turned, an upright phone's bottom window shown instead. So the place is kept
 * outside of [EditorView].
 */
class EditorPlaces {
  private val byPath = mutableMapOf<String, EditorPlace>()

  internal fun of(path: String): EditorPlace = byPath.getOrPut(path) { EditorPlace() }

  /** Forgets the files that aren't [open] any more. */
  fun keep(open: Set<String>) {
    byPath.keys.retainAll(open)
  }
}

internal class EditorPlace {
  val listState = LazyListState()

  /** The rows [listState] counts in; null before the first layout. */
  var rows: ShownRows? = null

  /** The last `EditorFile.caretToShow` the view scrolled to. */
  var caretShown = 0

  /** The caret the view last followed: focus or a new view alone doesn't scroll to it again. */
  var caretFollowed: FollowedCaret? = null
}

internal class ShownRows(val text: String, val visual: VisualLines, val isWrapped: Boolean)

internal data class FollowedCaret(val row: Int, val offset: Int, val isBeforeWrap: Boolean)
