package io.github.safeuq.ideate.client.session.terminal

import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.indexForNewTab
import io.github.safeuq.ideate.client.session.withoutEditor

/** `ToolWindowEditorTabFileSystem`'s protocol, with the Terminal window's id. */
private const val TERMINAL_EDITOR_PREFIX = "tool-window-editor-tab://Terminal/"

/** The editor tab path of terminal [id] in the editor (`ToolWindowEditorTabFile`). */
internal fun terminalEditorPath(id: String) = TERMINAL_EDITOR_PREFIX + id

/** The id of the terminal the editor tab at [path] shows; null for any other editor tab. */
internal fun terminalIdOf(path: String): String? =
  path.takeIf { it.startsWith(TERMINAL_EDITOR_PREFIX) }?.removePrefix(TERMINAL_EDITOR_PREFIX)

/**
 * This state with [terminals], and the editor tabs of the ones in the editor following them, as
 * `ToolWindowEditorTabManager` keeps them: a terminal moved to the editor gets a tab after the
 * selected one, which is then selected; the tab has the terminal's title; a terminal that ended or
 * went back to its window has none.
 */
internal fun SessionState.withTerminals(terminals: List<TerminalTabState>): SessionState {
  val titles = terminals.filter { it.inEditor }.associate { terminalEditorPath(it.id) to it.title }
  val gone = editors.map { it.path }.filter { terminalIdOf(it) != null && it !in titles }
  val kept = gone.fold(copy(terminals = terminals), SessionState::withoutEditor)
  if (titles.isEmpty()) return kept
  val renamed =
    kept.copy(
      editors =
        kept.editors.map { file -> titles[file.path]?.let { file.copy(title = it) } ?: file },
    )
  val opened = titles - kept.editors.map { it.path }.toSet()
  return opened.entries.fold(renamed) { state, (path, title) ->
    val index = indexForNewTab(state.editors.map { it.path }, state.selectedEditor)
    val file = EditorFile(path, "", emptyList(), emptyList(), title = title)
    state.copy(
      editors = state.editors.take(index) + file + state.editors.drop(index),
      selectedEditor = path,
    )
  }
}
