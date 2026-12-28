package io.github.safeuq.ideate.client.session.terminal

import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.indexForNewTab
import io.github.safeuq.ideate.client.session.withoutEditor
import java.util.Base64

/** `ToolWindowEditorTabFileSystem`'s protocol, with the Terminal window's id. */
private const val TERMINAL_EDITOR_PREFIX = "tool-window-editor-tab://Terminal/"

/** The editor tab path of terminal [id] in the editor (`ToolWindowEditorTabFile`). */
internal fun terminalEditorPath(id: String) = TERMINAL_EDITOR_PREFIX + id

/** The id of the terminal the editor tab at [path] shows; null for any other editor tab. */
internal fun terminalIdOf(path: String): String? =
  path.takeIf { it.startsWith(TERMINAL_EDITOR_PREFIX) }?.removePrefix(TERMINAL_EDITOR_PREFIX)

/**
 * JetBrains Client's stored path of a tool window's editor tab
 * (`ToolWindowEditorTabFileSystem.kt`): `projectLocationHash/toolWindowId/persistenceId/name/icon`,
 * each base64url without padding, e.g. `NWMxZjBhN2I/VGVybWluYWw/SWplbnRTZXNzaW9uI214LTE/UmVtb3Rl/`
 * for `5c1f0a7b`, `Terminal`, `IjentSession#mx-1`, `Remote` and no icon. Paths from before the icon
 * have four segments.
 */
internal class PersistentToolWindowEditorTabPath(
  val projectLocationHash: String,
  val toolWindowId: String,
  val persistenceId: String,
  val name: String,
  /** As it is stored, e.g. `Cjljb20…`; Ideate only keeps it. */
  val icon: String = "",
) {
  override fun toString(): String =
    listOf(projectLocationHash, toolWindowId, persistenceId, name).joinToString("") {
      Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray()) + "/"
    } + icon

  companion object {
    fun parse(path: String): PersistentToolWindowEditorTabPath? {
      val segments = path.split('/')
      if (segments.size != 4 && segments.size != 5) return null
      return try {
        val (hash, window, id, name) =
          segments.take(4).map { String(Base64.getUrlDecoder().decode(it)) }
        PersistentToolWindowEditorTabPath(hash, window, id, name, segments.getOrNull(4).orEmpty())
      } catch (_: IllegalArgumentException) {
        null // not base64url: the file isn't ours to trust
      }
    }
  }
}

/**
 * This state with [terminals], and the editor tabs of the ones in the editor following them, as
 * `ToolWindowEditorTabManager` keeps them: a terminal moved to the editor gets a tab after the
 * selected one, which is then selected; the tab has the terminal's title; a terminal that ended or
 * went back to its window has none. A restored one isn't selected; [ClientSession] selects the tab
 * that was current.
 */
internal fun SessionState.withTerminals(terminals: List<TerminalTabState>): SessionState {
  val titles = terminals.filter { it.inEditor }.associate { terminalEditorPath(it.id) to it.title }
  val gone = editors.map { it.path }.filter { terminalIdOf(it) != null && it !in titles }
  val kept = gone.fold(copy(terminals = terminals), SessionState::withoutEditor)
  if (titles.isEmpty()) return kept
  val opened = titles - kept.editors.map { it.path }.toSet()
  val restored = terminals.filter { it.restored }.map { terminalEditorPath(it.id) }.toSet()
  return opened.entries.fold(kept.withTerminalTitles(titles)) { state, (path, title) ->
    state.withTerminalTab(path, title, isSelected = path !in restored)
  }
}

// Methods of their own: each `copy` of a SessionState takes a register for every field, and three
// in
// one method came near Android's limit (docs/android-app.md, issue 706).

private fun SessionState.withTerminalTitles(titles: Map<String, String>): SessionState =
  copy(editors = editors.map { file -> titles[file.path]?.let { file.copy(title = it) } ?: file })

private fun SessionState.withTerminalTab(
  path: String,
  title: String,
  isSelected: Boolean,
): SessionState {
  val index =
    indexForNewTab(
      editors.map { it.path },
      selectedEditor.takeIf { !splitters.options.opensAtTheEnd },
    )
  val file = EditorFile(path, "", emptyList(), emptyList(), title = title)
  return copy(
    editors = editors.take(index) + file + editors.drop(index),
    selectedEditor = if (isSelected) path else selectedEditor,
  )
}
