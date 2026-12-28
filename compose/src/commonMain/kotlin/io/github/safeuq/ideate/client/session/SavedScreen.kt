package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.ConnectionKind
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the screen needs to draw itself again after Android ended the app's process: the parts of a
 * [SessionState] the user sees at once. Written when the app goes to the background; the next start
 * shows it (not interactive) while the connection comes back (`ConnectController.restoreSaved`).
 * [openWindows] are the open tool windows by place, e.g. `{"LEFT_TOP": "Project", "BOTTOM_LEFT":
 * "Terminal"}`.
 */
@Serializable
class SavedScreen(
  val projectName: String?,
  val tree: ProjectTree,
  val editors: List<EditorFile>,
  val tabIcons: Map<String, String>,
  val selectedEditor: String?,
  val scheme: EditorScheme?,
  val toolWindows: List<BackendToolWindow>,
  val terminals: List<TerminalTabState>,
  val openWindows: Map<String, String>,
  val windows: SavedWindows? = null,
  val currentWindow: Int = 0,
  val previewLayouts: List<Pair<EditorTab, TabPreview>> = emptyList(),
  val tabsOptions: EditorTabsOptions = EditorTabsOptions(),
) {
  fun toState() =
    SessionState(
        splitters =
          (windows?.let { EditorsSplitters.of(it.toTree(), currentWindow) } ?: EditorsSplitters())
            .copy(options = tabsOptions),
        previewLayouts = previewLayouts.toMap(),
        project = ProjectState(projectName = projectName),
        tree = tree,
        editors = editors,
        tabIcons = tabIcons,
        selectedEditor = selectedEditor,
        scheme = scheme,
        toolWindowsState = ToolWindowsState(toolWindows = toolWindows),
        terminals = terminals,
      )
      .settled()

  companion object {
    /**
     * How many characters all files on screen may need together, the current window's first; one
     * over it isn't saved, its tab comes back empty until the backend sends the file. Android gives
     * the whole app 256 MB, and writing takes several times this size.
     */
    private const val LARGEST_FILES = 4_000_000
    /** About what a highlight, an icon or a guide needs. */
    private const val MARK_SIZE = 200
    /** How many lines above and below the caret and the first row on screen keep their colours. */
    private const val LINES_AROUND = 300

    /**
     * Only what the picture shows, or a large file needs more memory than an Android app has left
     * (issue 1120): the files on screen, each with the marks around its caret and its place in
     * [places], and the terminals' lines on screen, not the 5000 lines of history.
     */
    fun of(
      shown: SessionState,
      openWindows: Map<String, String>,
      places: Map<EditorTab, ViewPlace> = emptyMap(),
    ): SavedScreen {
      val state = shown.withoutTextDiffs().inMainWindow()
      val splitters = state.splitters
      // The current window's first: a file two windows show opens at its place there.
      val onScreen =
        (listOf(splitters.currentWindow) + splitters.windows.values)
          .distinctBy { it.id }
          .mapNotNull { window -> window.selected?.let { EditorTab(window.id, it) } }
          .groupBy({ it.path }) { places[it] }
      val selected = onScreen.keys + setOfNotNull(state.selectedEditor)
      var left = LARGEST_FILES
      val saved = HashMap<String, EditorFile>()
      for (path in selected) {
        val whole = state.editors.find { it.path == path } ?: continue
        val file =
          whole.takeIf { it.text.length <= left }?.around(onScreen[path].orEmpty().filterNotNull())
        val size = file?.savedSize() ?: whole.text.length
        if (file == null || size > left) {
          println("A file on screen is saved without its text: $size characters, $left left")
          continue
        }
        left -= size
        saved[path] = file
      }
      return SavedScreen(
        state.project.projectName,
        state.tree,
        state.editors.map { file ->
          saved[file.path]
            ?: EditorFile(file.path, "", emptyList(), emptyList(), title = file.title)
        },
        state.tabIcons,
        state.selectedEditor,
        state.scheme,
        state.toolWindowsState.toolWindows,
        state.terminals.map { tab ->
          tab.copy(screen = tab.screen.copy(lines = tab.screen.lines.takeLast(tab.screen.rows)))
        },
        openWindows,
        SavedWindows.of(state.splitters.root.map(state.splitters::window)),
        state.splitters.currentId,
        state.previewLayouts.toList(),
        state.splitters.options,
      )
    }

    private fun EditorFile.savedSize(): Int =
      text.length +
        MARK_SIZE *
          (highlights.size +
            gutterIcons.size +
            indentGuides.size +
            annotations.size +
            foldRegions.size)

    /**
     * This file as it looks at [places] and at its caret, opening at the first place. The text, the
     * folds and the texts above lines stay whole: they decide where a line stands.
     */
    private fun EditorFile.around(places: List<ViewPlace>): EditorFile {
      val near =
        (places.map { it.top } + caret).map { text.linesAround(it.coerceIn(0, text.length)) }
      fun isNear(start: Int, end: Int) = near.any { start <= it.last && end >= it.first }
      val nearLines = near.map { range ->
        val first = text.lineNumberAt(range.first)
        first..first + 2 * LINES_AROUND + 1
      }
      return copy(
        highlights = highlights.filter { it.codeVision != null || isNear(it.start, it.end) },
        gutterIcons = gutterIcons.filter { isNear(it.offset, it.offset) },
        indentGuides =
          indentGuides.filter { guide ->
            nearLines.any { guide.startLine <= it.last && guide.endLine >= it.first }
          },
        annotations = annotations.filter { note -> nearLines.any { note.line in it } },
        caretToShow = if (places.isEmpty()) caretToShow else maxOf(1, caretToShow),
        caretFromTop = if (places.isEmpty()) caretFromTop else places.first().fromTop,
        caretMakeVisible = caretMakeVisible && places.isEmpty(),
      )
    }

    /** The offsets of the [LINES_AROUND] lines before and after the one at [offset]. */
    private fun String.linesAround(offset: Int): IntRange {
      var start = offset
      repeat(LINES_AROUND + 1) {
        if (start > 0) start = lastIndexOf('\n', start - 1).coerceAtLeast(0)
      }
      var end = offset
      repeat(LINES_AROUND + 1) {
        if (end < length)
          end = indexOf('\n', end + 1).let { next -> if (next < 0) length else next }
      }
      return (if (start == 0) 0 else start + 1)..end
    }

    private fun String.lineNumberAt(offset: Int): Int {
      var line = 0
      for (index in 0..<offset) if (this[index] == '\n') line++
      return line
    }
  }
}

/**
 * What an editor shows: its caret line's top is [fromTop] dp below the view's top, and its first
 * row starts at the offset [top]. A phone's user often reads far from the caret.
 */
data class ViewPlace(val fromTop: Int, val top: Int)

/** A [SplitTree] of editor windows in a [SavedScreen]: one [window], or two parts. */
@Serializable
class SavedWindows(
  val window: EditorWindow? = null,
  val isStacked: Boolean = false,
  val proportion: Float = 0.5f,
  val parts: List<SavedWindows> = emptyList(),
) {
  fun toTree(): SplitTree<EditorWindow> =
    if (window != null) SplitTree.Part(window)
    else SplitTree.Split(isStacked, parts[0].toTree(), parts[1].toTree(), proportion)

  companion object {
    fun of(tree: SplitTree<EditorWindow>): SavedWindows =
      when (tree) {
        is SplitTree.Part -> SavedWindows(tree.part)
        is SplitTree.Split ->
          SavedWindows(null, tree.stacked, tree.proportion, listOf(of(tree.first), of(tree.second)))
      }
  }
}

/**
 * A [SavedScreen] with what reconnects it: the connection as [text] (the join link last used, e.g.
 * `tcp://192.168.0.105:5990#jb=...`), the [identity] the backend accepted, and the `editorsKey`
 * that names the project (e.g. `link:192.168.0.105:5990`).
 */
@Serializable
class SavedSession(
  val kind: ConnectionKind,
  val text: String,
  val project: String?,
  val openFile: String?,
  val identity: String,
  val editorsKey: String,
  val screen: SavedScreen,
) {
  fun encode(): String = json.encodeToString(serializer(), this)

  companion object {
    private val json = Json { ignoreUnknownKeys = true }

    /** Null for nothing saved, or text this version can't read (saved by an older version). */
    fun decode(text: String?): SavedSession? =
      text
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
  }
}
