package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.github.safeuq.ideate.client.session.EditorsSplitters

/** What the view of one `EditorWindow` keeps: where its tabs are scrolled to, and its focus. */
internal class EditorWindowState {
  val scroll = SidewaysScroll()

  /** The one of an editor the backend paints whole, e.g. a diagram. */
  val paintedScroll = SidewaysScroll()
  val places = EditorPlaces()
  val tabRow = TabRowScroll()

  /** The list of Show Hidden Tabs is open. */
  var hiddenTabsOpen by mutableStateOf(false)

  /** Each tab's left edge and width in the scrolling row with its padding, in px. */
  val tabs = mutableStateMapOf<String, Pair<Int, Int>>()

  /** The whole window with its tab row, in px from the root ([EditorTabDrag]). */
  var bounds by mutableStateOf(Rect.Zero)

  /** Set by the window's editor. */
  val shownEditor = ShownEditor()

  /**
   * The editor's text area alone, not the tabs before it: where a hidden tool window's focus goes.
   */
  val focus = FocusRequester()

  /**
   * The editor gets the focus as soon as it is laid out, in the same frame: a view in a
   * `BoxWithConstraints` can't take it before, and a letter typed until the next frame was lost.
   */
  var takesFocusOncePlaced = false

  fun placed(bounds: Rect) {
    this.bounds = bounds
    if (takesFocusOncePlaced && focus.requestFocus()) takesFocusOncePlaced = false
  }

  /** The focus is somewhere in the window. */
  var hasFocus by mutableStateOf(false)

  /** The window's view; it goes along to another place in the split tree. */
  val view = movableContentOf<@Composable () -> Unit> { it() }

  /** Whether a sideways drag from [down] scrolls this window (the phone's page swiper asks). */
  fun scrollsAt(down: Offset, dragX: Float): Boolean =
    if (tabRow.contains(down)) tabRow.canScroll(dragX)
    else
      places.stripScrollsAt(down, dragX) ||
        // Not where the text before it was scrolled to.
        (if (paintedScroll.painted != null) paintedScroll else scroll).scrollsAt(down, dragX) ||
        places.diffScrollsAt(down, dragX)
}

/** The [EditorWindowState]s of the windows in the session's [EditorsSplitters]. */
internal class EditorWindowStates(val popups: PopupOwners = PopupOwners()) {
  private val states = mutableMapOf<Int, EditorWindowState>()

  /** The one window seen while a phone's keyboard leaves no room for the others. */
  var only: Int? = null

  fun of(window: Int): EditorWindowState = states.getOrPut(window) { EditorWindowState() }

  fun scrollsAt(down: Offset, dragX: Float): Boolean = states.any { (id, state) ->
    (only ?: id) == id && state.scrollsAt(down, dragX)
  }

  private var followedRenames = emptyList<Pair<String, String>>()

  /**
   * Follows the user's splits: a tab takes its place along, a tab in two windows has two. So does a
   * file with a new path ([renames] is `SessionState.renamedFiles`; a new session's starts anew).
   */
  fun settle(splitters: EditorsSplitters, renames: List<Pair<String, String>> = emptyList()) {
    val known = followedRenames.size
    val isSameList = renames.take(known) == followedRenames
    for ((old, new) in if (isSameList) renames.drop(known) else renames) for (state in
      states.values) state.places.rename(old, new)
    followedRenames = renames
    val before = states.toMap()
    for ((id, window) in splitters.windows) for (path in window.paths) for ((other, state) in
      before) if (other != id)
      of(id).places.takeFrom(state.places, path, path in splitters.windows[other]?.paths.orEmpty())
    states.keys.retainAll(splitters.windows.keys)
    for ((id, state) in states) state.places.keep(splitters.window(id).paths.toSet())
  }
}
