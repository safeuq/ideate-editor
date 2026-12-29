package io.github.safeuq.ideate.client.session

import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import com.jetbrains.rd.ide.model.HighlightingSettingsState
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RemoteFileAddress
import com.jetbrains.rd.ide.model.TextControlId
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.session.terminal.TerminateQuestion
import io.github.safeuq.ideate.client.session.terminal.terminalIdOf
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.SubMenu
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** One piece of a tree node's label, e.g. the project name (bold) and its path (grey). */
@Serializable
data class TextFragment(
  val text: String,
  /**
   * IntelliJ `SimpleTextAttributes` style bits: 1 bold, 2 italic, 4 strikeout, 8 waved, 16
   * underline.
   */
  val style: Int,
  /** ARGB, or null for the tree's default foreground. */
  val foreground: Long?,
  /**
   * Drawn in the theme's secondary text colour (`Islands.textSecondary`) when [foreground] is null.
   */
  val secondary: Boolean = false,
  /** Marked as found by a search (`SimpleTextAttributes.STYLE_SEARCH_MATCH`). */
  val searchMatch: Boolean = false,
  /** Underlined, and a click on it goes to the tree's `onLink`. */
  val link: Boolean = false,
  /** The backend's colour, which follows the theme; goes before [foreground]. */
  @Transient val themed: ColorRef? = null,
)

/** One row of the Project view, as `RdProjectViewItem` describes it. */
@Serializable
data class TreeNode(
  val id: Int,
  val parentId: Int?,
  val fragments: List<TextFragment>,
  /** Icon paths inside the icons jar, e.g. `expui/nodes/module.svg`; first is the main icon. */
  val iconPaths: List<String>,
  val hasChildren: Boolean,
  val isDirectory: Boolean,
  /** File path on the backend; null for virtual nodes such as "External Libraries". */
  val path: String?,
  val sortKey: Int,
  /**
   * `RdProjectViewItemDescriptor.fileStatus`, the git status that colours the name, e.g. `IGNORED`;
   * null or `NOT_CHANGED` for the default colour.
   */
  val fileStatus: String? = null,
  /**
   * ARGB row background from the node's scope (Settings | Appearance | File Colors), as the
   * backend's theme computed it, or null; [backgroundName] wins when the current theme has it.
   */
  val background: Long? = null,
  /** The scope's color name, e.g. `Orange` for `FileColor.Orange`, or null. */
  val backgroundName: String? = null,
  /** Gray text at the row's right edge, e.g. a Build step's `1 sec, 251 ms`; null: none. */
  val trailing: String? = null,
  /** A check box before the icon (the Commit window's rows): checked or not; null: none. */
  val checked: Boolean? = null,
  /**
   * With [checked] false: some of the row's children are checked, so the box shows a dash
   * (`ThreeStateCheckBox.State.DONT_CARE`, e.g. a change list with 1 of 3 files ticked).
   */
  val partlyChecked: Boolean = false,
  /** A line instead of a name, as in the Keymap page's Main Menu. */
  val separator: Boolean = false,
  /** A link after the name, e.g. a long value's "View"; it stays in sight. */
  val trailingLink: String? = null,
  /**
   * What the icon turns into while a mouse stays over the row, e.g. a value's pin; a mouse click on
   * the icon then does something. Null for a plain icon.
   */
  val hoverIconPath: String? = null,
)

private val DISPLAY_ORDER = compareBy<TreeNode>({ it.sortKey }, { it.id })

@Serializable
data class ProjectTree(
  val nodes: Map<Int, TreeNode> = emptyMap(),
  val expanded: Set<Int> = emptySet(),
  /** The row the arrow keys go on from (`JTree.getLeadSelectionPath`). */
  val selected: Int? = null,
  /** The other selected rows. Ids of rows that went stay here for [replaced]. */
  val alsoSelected: Set<Int> = emptySet(),
  /** Where Shift's range starts (`JTree.getAnchorSelectionPath`); null: at [selected]. */
  val anchor: Int? = null,
) {
  /** The files among [selectedRows]. */
  val selectedFiles: List<TreeNode>
    get() = selectedRows.mapNotNull(::file)

  /**
   * The selected rows for an action, none that went. Several: those the user sees as selected, from
   * top to bottom, so none in a closed folder; one that is scrolled out of the window counts.
   * IntelliJ's order is that of the clicks (D117).
   */
  val selectedRows: List<Int>
    get() =
      if (alsoSelected.isEmpty()) listOfNotNull(selected?.takeIf { it in nodes })
      else visibleRows().map { it.first.id }.filter { it == selected || it in alsoSelected }

  fun isSelected(nodeId: Int) = nodeId == selected || nodeId in alsoSelected

  /**
   * The row the arrow keys go on from: the last one clicked, also when ⌘ took it out of the
   * selection.
   *
   * shortcut: wrong after ⇧⌘ and a click from such a row, where IntelliJ goes on from the clicked
   * one; keep the lead as a field of its own when somebody misses it.
   */
  val lead: Int?
    get() = anchor?.takeIf { it in nodes && !isSelected(it) } ?: selected

  /** [nodeId] is the only selected row. */
  fun select(nodeId: Int) = copy(selected = nodeId, alsoSelected = emptySet(), anchor = null)

  /** All of [nodeIds] are selected; the arrow keys and Shift go on as before (`selectAll`). */
  fun selectAll(nodeIds: Collection<Int>): ProjectTree {
    val lead = lead?.takeIf { it in nodeIds } ?: nodeIds.firstOrNull() ?: return this
    return copy(
      selected = lead,
      alsoSelected = nodeIds.toSet() - lead,
      anchor = anchor?.takeIf { it in nodeIds },
    )
  }

  /**
   * After a click on [nodeId] (`BasicTreeUI.selectPathForEvent`): with [extend] (Shift) the rows
   * from the anchor to it, with [toggle] (⌘, or Ctrl on other systems) it goes in or out, with both
   * its range is added to the others.
   */
  fun clicked(nodeId: Int, extend: Boolean, toggle: Boolean): ProjectTree {
    if (!extend && !toggle) return select(nodeId)
    val before = selectedRows
    if (!extend) {
      if (nodeId !in before)
        return copy(selected = nodeId, alsoSelected = before.toSet(), anchor = nodeId)
      val rest = before - nodeId
      val lead = selected?.takeIf { it in rest } ?: rest.lastOrNull()
      return copy(
        selected = lead,
        alsoSelected = rest.toSet() - setOfNotNull(lead),
        anchor = nodeId,
      )
    }
    val rows = visibleRows().map { it.first.id }
    val from = rows.indexOf(anchor ?: selected)
    val to = rows.indexOf(nodeId)
    if (from < 0 || to < 0) return select(nodeId)
    val start = rows[from]
    val range = rows.subList(minOf(from, to), maxOf(from, to) + 1).toSet()
    val all =
      when {
        !toggle -> range
        start in before -> range + before
        else -> before.toSet() - range
      }
    return copy(selected = nodeId, alsoSelected = all - nodeId, anchor = start)
  }

  /** The row [formerId] came back as [id]: its place in the selection goes on. */
  fun replaced(formerId: Int, id: Int) =
    copy(
      selected = if (selected == formerId) id else selected,
      alsoSelected = if (formerId in alsoSelected) alsoSelected - formerId + id else alsoSelected,
      anchor = if (anchor == formerId) id else anchor,
    )

  /**
   * When no selected row is left after [gone] went, its folder is selected, or the nearest one that
   * is still in sight, else the first row (`RestoreSelectionListener`).
   */
  fun withSelectionRestored(gone: TreeNode): ProjectTree {
    if (nodes.keys.any(::isSelected)) return this
    val rows = visibleRows().map { it.first }
    val row =
      rows.firstOrNull { it.id == gone.parentId }
        ?: rows
          .filter { it.path != null && gone.path?.startsWith(it.path + "/") == true }
          .maxByOrNull { it.path.orEmpty().length }
        ?: rows.firstOrNull()
        ?: return this
    return select(row.id)
  }

  /**
   * Only the folders [open] are open. A closed folder takes the place of the selected rows in it,
   * as `JTree.setExpandedState` does, so that no action is about a row out of sight (issue 1137).
   */
  fun withExpanded(open: Set<Int>): ProjectTree {
    val tree = copy(expanded = open)
    fun inSight(id: Int): Int =
      generateSequence(id) { nodes[it]?.parentId }
        .toList()
        .asReversed()
        .first {
          it == id || it !in open
        }
    val lead = selected?.let(::inSight)
    return tree.copy(
      selected = lead,
      alsoSelected = alsoSelected.map(::inSight).toSet() - setOfNotNull(lead),
      anchor = anchor?.let(::inSight),
    )
  }

  /** [nodeId]'s row when it is a file. */
  fun file(nodeId: Int): TreeNode? = nodes[nodeId]?.takeIf { it.path != null && !it.isDirectory }

  /** Children in display order. */
  fun children(parentId: Int?): List<TreeNode> =
    nodes.values.filter { it.parentId == parentId }.sortedWith(DISPLAY_ORDER)

  /**
   * The visible rows, depth-first, with their depth (1 for top-level nodes, like IntelliJ's root
   * handles).
   */
  fun visibleRows(): List<Pair<TreeNode, Int>> {
    val rows = mutableListOf<Pair<TreeNode, Int>>()
    val byParent = nodes.values.groupBy { it.parentId }
    fun add(parentId: Int?, depth: Int) {
      for (node in byParent[parentId].orEmpty().sortedWith(DISPLAY_ORDER)) {
        rows += node to depth
        if (node.id in expanded) add(node.id, depth + 1)
      }
    }
    add(null, 1)
    return rows
  }
}

/**
 * The Show Usages popup for the editor of [path]: [title] is the target ("Method twice(int) of
 * demo.Caller"), [scope] the search scope ("Project and Libraries"); rows come in while the backend
 * searches, until [complete]. [place] is where in the editor's content it opens, dp; null: at the
 * caret.
 */
data class UsagesPopup(
  val path: String,
  val title: String,
  val scope: String,
  val rows: List<UsageRow>,
  val complete: Boolean,
  val selected: Int = 0,
  val place: IntOffset? = null,
)

/**
 * One usage: [text] is its line, trimmed; [matchStart] until [matchEnd] the usage in it; [line] is
 * 1-based, 0 when the backend didn't send it.
 */
data class UsageRow(
  val index: Int,
  val fileName: String,
  val line: Int,
  val text: String,
  val matchStart: Int,
  val matchEnd: Int,
)

/**
 * The line of a paused program's current frame, -1 once its text is deleted; [isTopFrame] false for
 * a caller's.
 */
data class ExecutionPoint(val path: String, val line: Int, val isTopFrame: Boolean)

/** A highlighted range. [style] is already resolved against the current scheme. */
@Serializable
data class Highlight(
  val id: Long,
  val start: Int,
  val end: Int,
  val layer: Int,
  val style: TextStyle,
  /** The problem this range marks (error, warning, …); null for syntax colors and the like. */
  val info: HighlightInfo? = null,
  /**
   * `RangeHighlighter.getErrorStripeMarkColor`, here always the text attributes' stripe color (the
   * backend sends no color of the highlighter's own); null: no mark on the scrollbar.
   */
  val errorStripeColor: Long? = null,
  /** `isThinErrorStripeMark`: a narrow mark at the bar's left edge instead of a wide one. */
  val thinErrorStripeMark: Boolean = false,
  /**
   * IntelliJ's `HighlighterTargetArea.LINES_IN_RANGE`: [style]'s background covers every line from
   * [start]'s to [end]'s across the editor's full width, under the text (a diff block).
   */
  val wholeLines: Boolean = false,
  /**
   * A diff block with no lines on this side: a 2 dp line in [style]'s background at the bottom of
   * the line before [start], or at the top of line 0.
   */
  val emptyBlock: Boolean = false,
  /** A diff block's background in the gutter (`DiffLineMarkerRenderer`'s gutter mode). */
  val gutterBackground: Long? = null,
  /** The lines at a diff block's top and bottom in the gutter, of a change that isn't included. */
  val gutterBorder: Long? = null,
  /**
   * `DiffDrawUtil.PaintMode.RESOLVED`: the lines in [gutterBorder]'s colour are dotted and go
   * through the text too (a change of a merge that is done).
   */
  val dottedBorder: Boolean = false,
  /**
   * From the editor's own markup (the identifier under the caret and the like), not the document's
   * project markup that holds the code analysis results.
   */
  val editorMarkup: Boolean = false,
  /** A link a click follows (`HyperlinkHighlighterModel`), e.g. `Main.java:9` in a console. */
  val link: Boolean = false,
  /** `RangeHighlighterEx.isVisibleIfFolded`: a collapsed region it is in shows its [style]. */
  val visibleIfFolded: Boolean = false,
  /** A hint shown at [start] (the range is empty), in [style]'s colours; null for the others. */
  val hint: InlineHint? = null,
  /** An entry shown above the line of [start], or after it ([CodeVisionLayout]). */
  val codeVision: CodeVisionEntry? = null,
  /** A bar in the gutter at the line of [start]; the text gets nothing of it. */
  val gutterFill: GutterFill? = null,
) {
  companion object {
    /** By layer, then start. Without `compareBy`, which makes an object for each number. */
    val DRAWING_ORDER =
      Comparator<Highlight> { first, second ->
        val byLayer = first.layer.compareTo(second.layer)
        if (byLayer != 0) byLayer else first.start.compareTo(second.start)
      }
  }
}

/** `FillingLineMarkerRenderer`, e.g. a line's coverage: a bar at most [maxWidth] dp wide. */
@Serializable
data class GutterFill(
  val color: Long,
  val maxWidth: Int,
  /** Its highlighter's id, and where the session finds its markup, as [GutterIcon.markupKey]. */
  val id: Long = 0,
  val markupKey: String = "",
)

/**
 * IntelliJ's `HighlightInfo` as the backend sends it with a highlighter (`HighlightInfoModel`).
 * [severity] is `HighlightSeverity.myVal`: ERROR 400, WARNING 300, WEAK WARNING 200.
 */
@Serializable
data class HighlightInfo(
  val severityId: String,
  val severity: Int,
  val description: String?,
  val toolTip: String?,
  val toolId: String?,
  val inspectionId: String?,
  val hasQuickFixes: Boolean,
  val suppressOnErrorStripe: Boolean,
)

/**
 * The backend's `BackendDaemonStateEnum` for a document, as `FrontendTrafficLightRenderer` reads it
 * into IntelliJ's `DaemonCodeAnalyzerStatus` (`fillDaemonCodeAnalyzerErrorsStatus`).
 */
enum class AnalysisState {
  /** `INVALIDATED`, `IN_PROGRESS_LOCAL`: `errorAnalyzingFinished` is false. */
  RUNNING,
  /** `UP_TO_DATE`, `IN_PROGRESS_GLOBAL`, `HIDDEN`. */
  FINISHED,
  /** `SUSPENDED`, or no state from the backend yet ("Loading solution components"). */
  PAUSED,
  /** `UNSUPPORTED`, `DISABLED`: no analysis for this file. */
  OFF,
}

/**
 * The analysis state with what the counter and its hover popup say about it: [reason] is
 * `reasonWhySuspended` for [AnalysisState.PAUSED] and `reasonWhyDisabled` for [AnalysisState.OFF];
 * [heavyProcess] replaces "Paused…" while the backend indexes, syncs or processes.
 */
@Serializable
data class DaemonStatus(
  val analysis: AnalysisState = AnalysisState.PAUSED,
  val reason: String = IdeateBundle.message("problems.daemon.loading"),
  val heavyProcess: String? = null,
  /** How much of the file the backend analyses; null until it has said so. */
  val level: InspectionsLevel? = null,
)

/** IntelliJ's `InspectionsLevel`: what "Highlight:" in the counter's popup offers for a file. */
enum class InspectionsLevel(internal val state: HighlightingSettingsState) {
  NONE(HighlightingSettingsState.NONE),
  SYNTAX(HighlightingSettingsState.SYNTAX_ONLY),
  ESSENTIAL(HighlightingSettingsState.ESSENTIAL),
  ALL(HighlightingSettingsState.FULL);

  val label: String
    get() =
      when (this) {
        NONE -> IdeateBundle.message("problems.level.none")
        SYNTAX -> IdeateBundle.message("problems.level.syntax")
        ESSENTIAL -> IdeateBundle.message("problems.level.essential")
        ALL -> IdeateBundle.message("problems.level.all")
      }
}

/** One entry of the counter at the editor's corner: IntelliJ's `StatusItem` for a severity. */
data class StatusItem(
  val severityId: String,
  val iconPaths: List<String>,
  val count: Int,
  /** `HighlightSeverity.getCountMessage`, e.g. "2 errors". */
  val countMessage: String,
)

/** IntelliJ's `HighlightSeverity` with its icon, as the backend lists them once per connection. */
@Serializable
data class HighlightSeverity(
  val id: String,
  val value: Int,
  val iconPaths: List<String>,
  val displayName: String,
  val countMessageTemplate: String?,
)

/**
 * IntelliJ's `IndentGuideDescriptor`: a block opened on [startLine] whose lines are indented past
 * [indentLevel] (a column). The guide is drawn at that column on the lines after [startLine] and
 * before [endLine] (exclusive; equal to the line count when the block runs to the end).
 */
@Serializable data class IndentGuide(val indentLevel: Int, val startLine: Int, val endLine: Int)

/**
 * A gutter icon (run marker, override marker, …) on the line of [offset]; [iconPaths] are paths in
 * the icons jar. [id] is its highlighter's id, which names its click actions
 * ([GutterIcons.gutterActionId]); the `has…` flags say which of them the backend's renderer has
 * (`GutterMarkRendererModel.leftAction`, `rightAction`, `popupGroup` not null). [kindWeight] and
 * [priority] order several icons of one line ([GutterIcons.ordered]).
 */
@Serializable
data class GutterIcon(
  val offset: Int,
  val iconPaths: List<String>,
  val id: Long = 0,
  val hasLeftAction: Boolean = false,
  val hasRightAction: Boolean = false,
  val hasPopupGroup: Boolean = false,
  val kindWeight: Int = 0,
  val priority: List<Long> = emptyList(),
  val hasMiddleAction: Boolean = false,
  /** `GutterMarkRendererModel.isNavigatable`: a click goes to code (the hand pointer). */
  val isNavigatable: Boolean = false,
  /** `AlignmentModel` name: LEFT, RIGHT, CENTER or LINE_NUMBERS ([GutterIcons.iconLefts]). */
  val alignment: String = GutterIcons.LEFT,
  /** `"source:id"`, the key of the markup model it came in (ClientSession's gutterMarkups). */
  val markupKey: String = "",
)

/** [windowId] is a backend tool window id, e.g. `Run`; [show] false asks to hide it. */
/** A short message for the status bar's notice (ClientScreen shows it for 3 seconds). */
data class Notice(val text: String, val serial: Int) {
  /** The state keeps its last notice: a screen made anew, or its project chosen again, skips it. */
  internal var isShown = false
}

/**
 * Find in Files' popup: its first [query], e.g. the editor's selection, and its [replace] mode.
 * Another [asked]: it was opened again while it is pinned.
 */
data class FindInFilesOpen(val query: String, val replace: Boolean, val asked: Int = 0)

/**
 * The pane whose context the main menu uses, as JetBrains Client takes the focused component's data
 * context: the last of these to have the focus (opening the menu takes the focus away).
 */
enum class FocusedPane {
  EDITOR,
  PROJECT,

  /** Any other tool window. */
  TOOL_WINDOW,
}

/** [focus]: the window takes the focus, also when it is on screen already. */
data class ShowRequest(
  val windowId: String,
  val serial: Int,
  val show: Boolean = true,
  val focus: Boolean = false,
)

/** A console's text and its colors, e.g. the Run window's `Main` output. */
data class ConsoleText(
  val text: String,
  val highlights: List<Highlight>,
  /** As [EditorFile.softWrap], from the button in the console's toolbar. */
  val softWrap: Boolean? = null,
  /** As [EditorFile.tabSize]: `ConsoleViewUtil` sets none, so it is the project's general one. */
  val tabSize: Int = IndentGuides.TAB_SIZE,
)

/** What an editor shows, as IntelliJ's `EditorKind`: a file's text, or a console's output. */
enum class EditorKind(
  /** `EditorSettings.getAdditionalLinesCount`: the empty lines below the text. */
  val emptyLines: Int = 5,
  /** Whether "Show virtual space at file bottom" counts here. */
  val hasSpaceAtBottom: Boolean = true,
) {
  MAIN_EDITOR,
  CONSOLE(emptyLines = 0, hasSpaceAtBottom = false),
  /**
   * An editor inside a tool window, as IntelliJ's `EditorTextField`, e.g. the Commit window's
   * message box: no gutter, caret and typing as the main editor.
   */
  EMBEDDED(emptyLines = 0, hasSpaceAtBottom = false),
  /**
   * One side of a diff tab (IntelliJ's `EditorKind.DIFF`): the main editor's gutter and line
   * numbers. Typed into when its file is [EditorFile.editable], else read-only like a console.
   */
  DIFF_SIDE,
  /**
   * The Find window's and the Problems window's preview (IntelliJ's `EditorKind.PREVIEW`): like a
   * diff side, but the caret's row is drawn, as `navigateIn` puts the caret on the problem.
   */
  PREVIEW,
  /**
   * The read-only text of a [PopupCode] (`ImplementationViewComponent.tuneEditor`): no gutter, no
   * caret row.
   */
  DEFINITION(emptyLines = 1),
}

@Serializable
data class EditorFile(
  val path: String,
  val text: String,
  /** Sorted by layer, lowest first, so later ones paint over earlier ones. */
  val highlights: List<Highlight>,
  val indentGuides: List<IndentGuide>,
  /**
   * The comments and the string literals, for the find bar's Search Scope. Not in a saved tab: the
   * backend's highlighting brings them.
   */
  @Transient val comments: List<IntRange> = emptyList(),
  @Transient val strings: List<IntRange> = emptyList(),
  val gutterIcons: List<GutterIcon> = emptyList(),
  /** Scopes for sticky lines, sorted by start. */
  val stickyRanges: List<StickyRange> = emptyList(),
  /** The VCS change markers (modified, added, deleted lines) in the gutter. */
  val changeMarkers: List<ChangeMarker> = emptyList(),
  /** The code fold regions, with their expanded state here. */
  val foldRegions: List<FoldRegion> = emptyList(),
  /** How many columns apart the tab stops are (`EditorSettings.getTabSize`). */
  val tabSize: Int = IndentGuides.TAB_SIZE,
  /** What the user chose with "Soft-Wrap" for this editor; null follows [SoftWrapSettings]. */
  val softWrap: Boolean? = null,
  /** What the user switched in this editor with View | Active Editor. */
  @Transient val switches: Map<EditorSwitch, Boolean> = emptyMap(),
  /** This editor's own font size (`EditorColorSchemeDelegate`); null: that of all editors. */
  @Transient val fontSize: Float? = null,
  val caret: Int = 0,
  val selectionStart: Int = 0,
  val selectionEnd: Int = 0,
  /** The primary caret's id; [caret] and the selection are its own. */
  @Transient val caretId: RdCaretId = FIRST_CARET,
  /** The primary caret's [EditorCaret.past] and [EditorCaret.anchorPast]. */
  @Transient val caretPast: Int = 0,
  @Transient val anchorPast: Int = 0,
  /** The carets beside the primary one. */
  @Transient val otherCarets: List<EditorCaret> = emptyList(),
  /** Column selection mode (`EditorEx.isColumnMode`). */
  @Transient val columnMode: Boolean = false,
  /** False in overwrite mode (`EditorEx.isInsertMode`). */
  @Transient val insertMode: Boolean = true,
  /**
   * False until the backend has sent the document's version and the editor's caret, or while
   * catching up with it.
   */
  val editable: Boolean = false,
  /** The backend's file can't be written. */
  @Transient val readOnly: Boolean = false,
  /**
   * Bumped when the caret was put back where it was last time, or the backend moved it by itself
   * (navigation); the view then centres the caret's line, like IntelliJ's
   * `OpenFileDescriptor.navigateIn` (`scrollToCaret(ScrollType.CENTER)`).
   */
  val caretToShow: Int = 0,
  /**
   * For the [caretToShow] of a caret put back: dp from the view's top to the caret line's top, as
   * saved (`relative-caret-position`). Null for navigation, which centres the line.
   */
  val caretFromTop: Int? = null,
  /**
   * For the [caretToShow] of a debugger's step: the view scrolls only when the caret's line isn't
   * on the screen (`ScrollType.MAKE_VISIBLE`).
   */
  val caretMakeVisible: Boolean = false,
  /** Where the backend's code analysis of this file stands, for the counter at the corner. */
  val daemon: DaemonStatus = DaemonStatus(),
  /** Undo may do something (true while the backend's undo stack is unknown). */
  val canUndo: Boolean = false,
  /** Redo has something: right after an undo, until the next edit. */
  val canRedo: Boolean = false,
  @Transient val tabColors: TabColors = TabColors(),
  /** The tab's text when it isn't the file name, e.g. a diff tab's "Diff". */
  val title: String? = null,
  /** Text annotations (Git blame) of the open annotation providers, per line. */
  val annotations: List<LineAnnotation> = emptyList(),
  /**
   * The carets' offsets where text was just typed: there a caret stands before every inline hint
   * (`EditorModificationUtilEx.insertStringAtCaret`).
   */
  @Transient val typedAt: Set<Int> = emptySet(),
  /** How [text] came out of the one before, if known: the view then doesn't read all of it. */
  @Transient val change: TextChange? = null,
  /** The version of [text], for the places taken from it ([EditSession.editsSince]). */
  @Transient val version: RdDocumentVersion? = null,
  /** Grows with each change of the text or a caret, to know which state is drawn ([InputOrder]). */
  @Transient val changes: Int = 0,
) {
  val primaryCaret
    get() = EditorCaret(caretId, caret, selectionStart, selectionEnd, caretPast, anchorPast)

  /** Every caret, by its place in the text. */
  val carets
    get() = (otherCarets + primaryCaret).sortedWith(CARET_ORDER)

  /** Empty until the backend has named the file ([UNNAMED]): its tab shows the icon alone. */
  val name: String
    get() = title ?: if (path.startsWith(UNNAMED)) "" else path.substringAfterLast('/')
}

/** A file's colours in its editor tab (`TabsColorInfo`). */
data class TabColors(
  /** The scheme's colour for the name, by the file's status, e.g. `FILESTATUS_MODIFIED`. */
  val nameKey: String? = null,
  /** The colour of the file's scope, as [TreeNode.background] and [TreeNode.backgroundName]. */
  val background: Long? = null,
  val backgroundName: String? = null,
)

/**
 * What the tab of a picture (IntelliJ's `ImageFileEditorImpl`) or of an editor the backend paints
 * shows. Its tab is an [EditorFile] without text whose path is the key of [SessionState.pictures].
 */
sealed interface PictureFile {
  data object Loading : PictureFile

  class Loaded(val data: ByteArray) : PictureFile

  /** The text of an SVG as its editor has it. */
  data class Svg(val text: String) : PictureFile

  /** Over the limit for one file; [length] in bytes. */
  data class TooLarge(val length: Long) : PictureFile

  data object Unreadable : PictureFile

  /**
   * An editor the backend paints whole, e.g. a diagram. In a split tab each window has an editor
   * and a [panel] of its own, in [byWindow].
   */
  data class Painted(val panel: LuxDialog, val byWindow: Map<Int, LuxDialog> = emptyMap()) :
    PictureFile {
    /** Null while the second editor of a split tab is on its way. */
    fun inWindow(window: Int): LuxDialog? = if (byWindow.isEmpty()) panel else byWindow[window]
  }
}

/**
 * A diff tab's two panes (docs/plans/diff-viewer.md, step 1), left then right. Its tab is an
 * [EditorFile] whose path is the key of [SessionState.diffs].
 */
data class DiffTab(
  val sides: List<DiffSide> = emptyList(),
  /** Shown instead of panes, e.g. for a Unified viewer Ideate doesn't draw yet. */
  val notice: String? = null,
  /** `BeSideBySideDiffViewer.mapping`'s changed ranges, for the divider and synced scrolling. */
  val changes: List<DiffChange> = emptyList(),
  /** The diff toolbar the backend paints (a `BeneluxView`), drawn above the panes. */
  val toolbar: LuxDialog? = null,
  /** A viewer the backend paints, drawn instead of panes: the three sides of a merge conflict. */
  val paintedViewer: LuxDialog? = null,
  /** A Unified viewer's two number columns (row 96); null for other viewers. */
  val unifiedLineNumbers: UnifiedLineNumbers? = null,
  /** How the unchanged parts are folded; null until the viewer says it. */
  val folding: DiffFolding? = null,
)

/**
 * A diff viewer's `DiffFoldingSettings`: [contextRange] lines stay shown around a change, e.g. 4
 * (-1 for no folds); [isExpanded] is what the toolbar's "Collapse Unchanged Fragments" turns off.
 */
data class DiffFolding(val contextRange: Int, val isExpanded: Boolean)

/**
 * A changed range of a two-side diff (`DiffRange`), in 0-based lines, end exclusive: left [start1]
 * until [end1], right [start2] until [end2]. E.g. (7, 7, 7, 9) is two lines inserted after line 7.
 */
@Serializable
data class DiffChange(val start1: Int, val end1: Int, val start2: Int, val end2: Int) {
  /**
   * Where this is after an edit of the left ([side] 0) or right text, which replaced the lines
   * [first] until [end] and made the text [shift] lines longer
   * (`SimpleDiffChange.processDocumentChange`).
   */
  fun movedBy(side: Int, first: Int, end: Int, shift: Int): DiffChange {
    val (start1, end1) = if (side == 0) moved(start1, end1, first, end, shift) else start1 to end1
    val (start2, end2) = if (side == 1) moved(start2, end2, first, end, shift) else start2 to end2
    return DiffChange(start1, end1, start2, end2)
  }

  /** `DiffUtil.updateRangeOnModification`. */
  private fun moved(from: Int, to: Int, first: Int, end: Int, shift: Int): Pair<Int, Int> =
    when {
      to <= first -> from to to
      from >= end -> from + shift to to + shift
      from <= first && to >= end -> from to to + shift
      from >= first && to <= end -> end + shift to end + shift
      from < first -> from to first
      else -> end + shift to to + shift
    }
}

/**
 * A Unified diff's line numbers: `UnifiedDiffState.leftSegments` and `rightSegments`
 * (`LineNumberConvertor.getRanges()`), where `start1/end1` are unified-editor lines and
 * `start2/end2` that side's file lines, 0-based, end exclusive. E.g. vcs-demo's left segments (0,
 * 4, 0, 4), (4, 5, 4, 5), (6, 9, 5, 8) give unified line 3 → 4, 4 → 5, 5 → none, 6 → 6.
 */
@Serializable
data class UnifiedLineNumbers(val left: List<DiffChange>, val right: List<DiffChange>) {
  /** The left file's 1-based number at this 0-based unified line, or null when it has none. */
  fun left(line: Int): Int? = numberOf(left, line)

  /** The right file's 1-based number at this 0-based unified line, or null when it has none. */
  fun right(line: Int): Int? = numberOf(right, line)

  /** The largest left number, for the primary column's width. */
  val maxLeft: Int
    get() = left.maxOfOrNull { it.end2 } ?: 0

  /** The largest right number, for the second column's width. */
  val maxRight: Int
    get() = right.maxOfOrNull { it.end2 } ?: 0

  /** `LineNumberConvertor.convertRaw`, strict: only a line inside an equal-length segment. */
  private fun numberOf(segments: List<DiffChange>, line: Int): Int? {
    val segment = segments.lastOrNull { it.start1 <= line } ?: return null
    if (line >= segment.end1) return null
    if (segment.end1 - segment.start1 != segment.end2 - segment.start2) return null
    return segment.start2 + (line - segment.start1) + 1
  }
}

/**
 * One pane: [title] above it, e.g. "abc1234" or "Your version"; its text is
 * [SessionState.embeddedEditors] under [key].
 */
data class DiffSide(
  val title: String,
  val key: String,
  /** The side's text control, for asking the backend about its lines. */
  val editorId: TextControlId? = null,
  /** Before the title, e.g. the lock of a side that can't be edited. */
  val titleIcon: String? = null,
  /** The file's path in [title], shown in grey (`DiffFilePathLabel`). */
  val path: String? = null,
  /** The icon of the tick box over the gutter that includes the whole file; null for none. */
  val tickIcon: String? = null,
) {
  /**
   * The text can't be edited, e.g. an old revision's: its title has `AllIcons.Ide.Readonly`
   * (`DiffUtil.isEditable`). The text control's `isReadonly` is false for it all the same.
   */
  val isLocked
    get() = titleIcon?.substringAfterLast('/') in setOf("locked.svg", "readonly.svg")
}

/**
 * A scope the backend marks with a `STICKY_LINE_MARKER` highlighter (`StickyLinesModelImpl`), in
 * document offsets: [start] is the scope's name (e.g. `Main` in `public class Main {`), where a tap
 * on its pinned line puts the caret; [end] is its end.
 */
@Serializable data class StickyRange(val start: Int, val end: Int)

/** Editor keys that become backend editor actions. */
enum class EditorKey {
  ENTER,
  BACKSPACE,
  DELETE,
}

/** Keys the completion popup takes while it is open. */
enum class LookupKey {
  UP,
  DOWN,
  ACCEPT,
  CANCEL,
}

/** The project a session shows, and those open beside it; one field of [SessionState]. */
data class ProjectState(
  val projectName: String? = null,
  /** The backend's project widget button; null until it is loaded, then [projectName] gives way. */
  val projectWidget: ProjectWidgetLook? = null,
  /** Every project open on the backend, in the order the backend listed them. */
  val openProjects: List<OpenProject> = emptyList(),
  /** The [OpenProject.hostPath] of the project this session shows; null until one is bound. */
  val shownProject: String? = null,
  /**
   * The shown project's id on the backend (`Solution.projectId`), e.g.
   * `23888a6f-…:3MDuM4gn3BvOPth1xHooNd9f6Q3`; null until one is bound.
   */
  val projectId: String? = null,
  /** True while the shown project is the welcome project (IntelliJ IDEA Home). */
  val welcomeProject: Boolean = false,
  /** A project that closes once a program running in it has ended. */
  val projectClosing: ProjectClosing? = null,
  val git: GitState = GitState(),
)

/** The tool windows a session shows, and the focus in them; one field of [SessionState]. */
data class ToolWindowsState(
  /** The tool windows the backend has, in the order it registered them. */
  val toolWindows: List<BackendToolWindow> = emptyList(),
  /** What the backend's tool windows on screen show, by id, e.g. `Gradle`. */
  val backendViews: Map<String, BackendToolWindowView> = emptyMap(),
  /** Null: the focus is in the editor or nowhere. */
  val toolWindowFocus: ToolWindowFocus? = null,
  /** The editor windows whose tab row has no room for all tabs. */
  val windowsWithHiddenTabs: Set<Int> = emptySet(),
  /**
   * The backend asked for a tool window to show (`BeToolWindow.state` went Active, e.g. Run when a
   * run starts); `serial` is new each time so the same window can be asked again.
   */
  val showRequest: ShowRequest? = null,
  /** The pane that had the focus last. */
  val focusedPane: FocusedPane = FocusedPane.EDITOR,
  /** The Build trees shown, by the backend's model id (`BeSplitComponentControl.modelUid`). */
  val buildTrees: Map<Int, ProjectTree> = emptyMap(),
  /** IntelliJ's advanced setting "Always show tool window header icons". */
  val alwaysShowsHeaderIcons: Boolean = false,
)

/** Whether a session is connected, and what failed; one field of [SessionState]. */
data class ConnectionState(
  val failure: String? = null,
  /**
   * Set when the connection failed or dropped; [failure] also holds errors the session carries on
   * after.
   */
  val connectionLost: String? = null,
  /** The connection is down and is being resumed; the session goes on. */
  val disconnected: Boolean = false,
  /** The files whose editors warn that edits might be lost ([OfflineEditNotice]). */
  val editedWhileDisconnected: Set<String> = emptySet(),
  /**
   * A start-up step failed (ClientSession.runStartStep), e.g. `createModels:
   * java.lang.IllegalStateException: …`; the project is closed and the user told (row 118).
   */
  val startFailure: String? = null,
)

/** The severities and what the Problems window shows; one field of [SessionState]. */
data class ProblemsState(
  /** Every severity the backend knows, highest [HighlightSeverity.value] first. */
  val severities: List<HighlightSeverity> = emptyList(),
  /** The selected problem's quick fixes; null while none are loaded. */
  val problemFixes: ProblemFixes? = null,
  /** The Problems view's View Options. */
  val problemsOptions: ProblemsOptions = ProblemsOptions(),
  /** The Problems window's Project Errors rows, in the order they appeared. */
  val projectErrors: List<ProjectProblem> = emptyList(),
)

/** The project's breakpoints and what shows them; one field of [SessionState]. */
data class BreakpointsState(
  /** The project's line breakpoints (debugger API), by `XBreakpointId` JSON text. */
  val breakpoints: Map<String, LineBreakpoint> = emptyMap(),
  /**
   * The project's breakpoints of every type, by the same keys; [breakpoints] has those on lines.
   */
  val projectBreakpoints: Map<String, ProjectBreakpoint> = emptyMap(),
  val breakpointTypes: List<BreakpointType> = emptyList(),
  /** The breakpoints that wait for another one, by [ProjectBreakpoint.key]. */
  val masterBreakpoints: Map<String, MasterBreakpoint> = emptyMap(),
  /** The user's group that new breakpoints go to. */
  val defaultBreakpointGroup: String? = null,
  val breakpointsDialog: BreakpointsDialogState = BreakpointsDialogState(),
  /** The breakpoints (keys) whose logpoint "Log:" box shows ([Breakpoints.logpointBoxes]). */
  val logpointBoxes: Set<String> = emptySet(),
  /**
   * The last box a breakpoint change opened, which takes focus where its file shows (issue 472).
   */
  val addedLogpointBox: AddedLogpointBox? = null,
  /** The open breakpoint editor balloon, if any. */
  val breakpointEditor: BreakpointEditorRequest? = null,
)

/**
 * A project open on the backend, e.g. `OpenProject("beta", "/work/beta")`. [hostPath] is its folder
 * there (`RdCodeWithMeProject.hostProjectBasePath`); [name] is the folder's name.
 */
data class OpenProject(val name: String, val hostPath: String)

data class SessionState(
  /** Whether the session is connected, and what failed. */
  val connectionState: ConnectionState = ConnectionState(),
  /** Where Code Vision entries go in every editor. */
  val codeVision: CodeVisionLayout = CodeVisionLayout(),
  /** The shown project and the others open on the backend. */
  val project: ProjectState = ProjectState(),
  /** The main toolbar's connection widget; null until the backend has named it. */
  val connectionWidget: ConnectionWidgetLook? = null,
  val tree: ProjectTree = ProjectTree(),
  /** The open files, each once, also when more than one window of [splitters] has it. */
  val editors: List<EditorFile> = emptyList(),
  /**
   * The reopened files whose text isn't here yet: they keep their tabs' places.
   *
   * shortcut: a file with an editor Ideate can't show stays here, and a part with only such files
   * is empty; give it a tab with a message once such files matter.
   */
  val awaited: Set<String> = emptySet(),
  /** The open files' new paths, old to new, in their order: a view's scroll place goes along. */
  val renamedFiles: List<Pair<String, String>> = emptyList(),
  /** The windows of the editor area; [selectedEditor] is what the current one shows. */
  val splitters: EditorsSplitters = EditorsSplitters(),
  /**
   * A file open in several windows as each of them shows it, by window and path: the text of
   * [editors], with that editor's carets and folds.
   */
  val windowEditors: Map<EditorTab, EditorFile> = emptyMap(),
  /** The tabs whose file has a preview, once the user chose a layout ([previewOf]). */
  val previewLayouts: Map<EditorTab, TabPreview> = emptyMap(),
  val previewDefaults: PreviewDefaults = PreviewDefaults(),
  /** The project's breakpoints, and the dialog, balloon and boxes that show them. */
  val breakpoints: BreakpointsState = BreakpointsState(),
  /**
   * The icons the backend gave for the open files and those shown in the changes list, e.g.
   * `/…/Main.java` to `nodes/class.svg`.
   */
  val tabIcons: Map<String, String> = emptyMap(),
  val selectedEditor: String? = null,
  /**
   * The backend's consoles by `KernelAwareTextControlId.kernelEditorId`, e.g.
   * `g9ojv29tmj8vgr2tv7gf`.
   */
  val consoles: Map<String, ConsoleText> = emptyMap(),
  /**
   * Editors without a tab that a Lux panel draws, by [embeddedEditorKey] of their text control,
   * e.g. the Commit window's message box `"kernel:pecp68j6afdfimptnf61"`.
   */
  val embeddedEditors: Map<String, EditorFile> = emptyMap(),
  /** Diff tabs by their [EditorFile.path] in [editors], e.g. `diff:2:RdFileIdInMem(…)`. */
  val diffs: Map<String, DiffTab> = emptyMap(),
  /** The pictures open in tabs, by path. */
  val pictures: Map<String, PictureFile> = emptyMap(),
  /**
   * What the backend shows over and under the text of a file, by [EditorFile.path], e.g. "Project
   * JDK is not defined" with "Setup SDK".
   */
  val editorStrips: Map<String, List<EditorStrip>> = emptyMap(),
  /** The same for a file open in several windows: each editor has panels of its own. */
  val windowStrips: Map<EditorTab, List<EditorStrip>> = emptyMap(),
  /**
   * The found places in Find's preview of a file that has a tab, by the preview's key: it draws
   * them over the tab's own highlights.
   */
  val diffMarks: Map<String, List<Highlight>> = emptyMap(),
  /** Each diff side's own gutter icons by side key: the arrows and tick boxes of its changes. */
  val diffIcons: Map<String, List<GutterIcon>> = emptyMap(),
  /**
   * The files of the usage previews (`UsagePreviewPanel` in the Find window) and diff sides, by the
   * [embeddedEditorKey] of their text control.
   */
  val previewFiles: Map<String, String> = emptyMap(),
  /** The Commit window's changes list, while it shows. */
  val changesView: io.github.safeuq.ideate.client.session.changes.ChangesView? = null,
  /** The Commit window's toolbar above the changes list, from the backend's action group. */
  val changesToolbar: List<MenuEntry> = emptyList(),
  /** The selected editor's floating toolbar boxes ([FloatingToolbars]), in row order. */
  val floatingToolbars: List<io.github.safeuq.ideate.client.ui.FloatingToolbar> = emptyList(),
  /**
   * Text the backend put on the clipboard (`ClipboardModel.content` set by the backend, e.g. its
   * Copy Reference); the UI copies it to the system clipboard. [ClipboardText.serial] tells two
   * copies of the same text apart.
   */
  val backendClipboard: ClipboardText? = null,
  val scheme: EditorScheme? = null,
  /** The severities and what the Problems window shows. */
  val problems: ProblemsState = ProblemsState(),
  /**
   * Structure's chosen tab when the file has two views, kept per project as IntelliJ's
   * `StructureViewState.selectedTab`.
   */
  val structureTab: String = StructureViews.LOGICAL,
  /** The completion popup, if one is open. */
  val lookup: Lookup? = null,
  /** The Parameter Info popup (Cmd+P), if one is open. */
  val parameterInfo: ParameterInfoState? = null,
  /** The file whose editor shows the "File is read-only" hint, after an edit it didn't take. */
  val readOnlyHint: String? = null,
  /** The file whose editor says that Add Selection for Next Occurrence found no other one. */
  val notFoundHint: String? = null,
  /** IntelliJ's Show Usages popup, if one is open (⌘B or ⌘-click on a declaration). */
  val usages: UsagesPopup? = null,
  /** The open File Structure popup (⌘F12); null while it's closed. */
  val fileStructure: FileStructureState? = null,
  /** The lists of Recent Files (⌘E) and the Switcher (⌃Tab). */
  val recentFiles: RecentFileLists = RecentFileLists(),
  /** The open Quick Documentation popup (F1); null while it's closed. */
  val quickDocumentation: QuickDocumentation? = null,
  /** What the Documentation tool window shows; null without one, and then there is no window. */
  val documentationWindow: QuickDocumentation? = null,
  val documentationOptions: DocumentationOptions = DocumentationOptions(),
  /** The open Search Everywhere popup. */
  val search: SearchPopup? = null,
  /** The open Find in Files (⇧⌘F) or Replace in Files (⇧⌘R) popup. */
  val findInFiles: FindInFilesOpen? = null,
  /**
   * An action chosen in Search Everywhere's Actions tab, after the popup closed: the screen runs it
   * as a shortcut would, Ideate's own handler first ([foundActionTaken] clears it).
   */
  val chosenAction: String? = null,
  /** How often the backend asked for the focus in the editor (`OpenWithFocusRequest`). */
  val editorFocusRequests: Int = 0,
  /** The action whose "Keyboard Shortcut" dialog is open (Search Everywhere's Assign Shortcut). */
  val assignShortcut: String? = null,
  /** The Settings window, open while not null (row 157). */
  val settings: SettingsOpen? = null,
  /** Search Everywhere can be opened: the project has a kernel id (SearchEverywhere.kt). */
  val searchAvailable: Boolean = false,
  /** The Structure tool window's tree, for the file the backend sees as selected. */
  val structure: StructureTree = StructureTree(),
  /**
   * The same file's Physical view when [structure] is another one (its Logical view), from
   * `StructureTreeApi`; null when the file has one view. Then Structure shows tabs
   * (StructureViews).
   */
  val structurePhysical: StructureTree? = null,
  /**
   * The backend's main menu (`MainMenu`): File, Edit, View, … as submenus, with Ideate's own undo,
   * redo and Navigate items in place (ClientSession.refreshMainMenu).
   */
  val mainMenu: List<SubMenu> = emptyList(),
  /**
   * A short message for the status bar, e.g. "Type Hierarchy is not supported in Ideate yet";
   * `serial` is new each time so the same text shows again.
   */
  val notice: Notice? = null,
  /** The Debug window's tabs ([DebugSessions]), and what the debugger shows elsewhere. */
  val debug: DebugState = DebugState(),
  /** The backend's question before leaving the last project; answered by `answerExit`. */
  val exitQuestion: ExitQuestion? = null,
  /** The questions before closing running terminals, shown one after another. */
  val terminateQuestions: List<TerminateQuestion> = emptyList(),
  /**
   * A terminal `file:` link whose file the backend doesn't have, shown as "Cannot find file …"
   * until closed (`FileUrlHyperlinkInfo.navigate`).
   */
  val cannotFindFile: String? = null,
  /** Files of the backend that wait for the folder they go to; empty: no question is open. */
  val filesToDownload: List<RemoteFileAddress> = emptyList(),
  /** URLs the backend asked to open here, oldest first; each waits for the user's yes. */
  val urlsToOpen: List<String> = emptyList(),
  /** The last project was closed and the session is over: the screen goes back to connect. */
  val exited: Boolean = false,
  /** The run widget's buttons after the selector, as the backend says they are now. */
  val runButtons: List<RunToolbarButton> = emptyList(),
  /** The run widget's selector: the selected configuration, or "Current File". */
  val runSelector: RunSelector = RunSelector(),
  /** The open context menu built by the backend (ActionMenus). */
  val contextMenu: BackendMenu? = null,
  /** The backend's open dialogs over Lux (LuxDialogs), oldest first. */
  val luxDialogs: List<LuxDialog> = emptyList(),
  /** The backend's open BeControl popups (BackendPopups), e.g. New ▸ File's name popup. */
  val backendPopups: List<BackendPopup> = emptyList(),
  /** The tool windows and the focus among them. */
  val toolWindowsState: ToolWindowsState = ToolWindowsState(),
  /**
   * The Project tool window's views (Project, Packages, scopes), the current one and its options.
   */
  val projectViews: ProjectViews = ProjectViews(),
  /**
   * The backend's status bar widgets in IntelliJ's order, the visible ones (docs/status-bar.md).
   */
  val statusWidgets: List<StatusWidget> = emptyList(),
  /** The status bar's breadcrumbs to the caret, e.g. `smoke › src › demo › Main › main`. */
  val breadcrumbs: List<Crumb> = emptyList(),
  /** The breadcrumbs while one is selected; null when none is. */
  val crumbBar: CrumbBar? = null,
  /** The backend's running tasks, newest last. */
  val tasks: List<BackgroundTask> = emptyList(),
  /** The Terminal tool window's tabs, in the order they opened. */
  val terminals: List<TerminalTabState> = emptyList(),
  /** A terminal tab can open: the project is bound (its terminal model exists). */
  val terminalsReady: Boolean = false,
  /**
   * The backend's project has loaded and the editors reopened on connecting have been opened or
   * found gone (not that their text has arrived). A reconnect's hand-over ends on it.
   */
  val loaded: Boolean = false,
  /** The [embeddedEditors] key of the embedded editor with the focus; null for the selected tab. */
  val focusedEmbedded: String? = null,
) {
  /**
   * The status bar's breadcrumbs: for a terminal in the editor only its name, as JetBrains Client's
   * status bar shows it; the backend has no path for it. With no open file only the project.
   */
  val shownBreadcrumbs: List<Crumb>
    get() =
      selectedTerminalEditor?.let {
        listOf(Crumb(NO_CRUMB_NODE, it.name, null, canNavigate = false, inFile = false))
      }
        ?: crumbBar?.crumbs
        ?: if (selectedEditor == null || selectedEditor in diffs) breadcrumbs.take(1)
        else breadcrumbs

  /**
   * The status bar's widgets: without the file's own (its caret, encoding, …) while a terminal is
   * selected in the editor, as in JetBrains Client.
   */
  val shownStatusWidgets: List<StatusWidget>
    get() =
      if (selectedTerminalEditor == null)
        if (shownTextFile?.columnMode == true) withColumnWidget(statusWidgets) else statusWidgets
      else statusWidgets.filterNot { it.id in FILE_STATUS_WIDGETS }

  private val selectedTerminalEditor: EditorFile?
    get() = editors.firstOrNull { it.path == selectedEditor && terminalIdOf(it.path) != null }

  /** The selected editor's file, when it shows as text: not a diff or a terminal. */
  val selectedTextFile: String?
    get() = selectedEditor?.takeIf { terminalIdOf(it) == null && it !in diffs }

  /** The file of [selectedTextFile]. */
  val shownTextFile: EditorFile?
    get() = selectedTextFile?.let { path -> editors.firstOrNull { it.path == path } }

  /** The selected debug session, while it is paused and the backend can be asked. */
  val pausedTab: DebugTab?
    get() = debug.selectedTab?.takeIf { it.paused && !connectionState.disconnected }

  /** Only the welcome project is open: no Close Project then (`CloseProjectAction.shouldShow`). */
  val onlyWelcomeProject
    get() = project.welcomeProject && project.openProjects.size <= 1

  /** The Terminal window's tabs: the terminals that aren't in the editor. */
  val terminalWindowTabs: List<TerminalTabState>
    get() = terminals.filterNot { it.inEditor }

  /**
   * The editor Undo and Redo act on, as ClientSession.selectedEditSession picks it: the focused
   * embedded editor (a diff side, the commit message) while one has the focus, else the selected
   * tab's. The keyboard bar greys its Undo and Redo from this one (row 139).
   */
  fun undoTarget(): EditorFile? =
    if (focusedEmbedded != null) embeddedEditors[focusedEmbedded]
    else editors.firstOrNull { it.path == selectedEditor }

  /**
   * The editor whose Undo and Redo the keyboard bar shows: the [undoTarget] while the editor area
   * ([editorFocused]) or an embedded editor has the focus. The commit message box sits in the
   * Commit window, outside the editor area, and got no bar (row 139, checked on the emulator).
   */
  fun keyBarEditor(editorFocused: Boolean): EditorFile? =
    undoTarget()?.takeIf { editorFocused || focusedEmbedded != null }
}

/**
 * Context menu number [serial]; [entries] null until the backend has answered (a spinner shows
 * meanwhile).
 */
data class BackendMenu(
  val serial: Int,
  val entries: List<MenuEntry>?,
  /**
   * The backend opened this menu itself (BeActionMenu), e.g. on a right click in the Git log's Lux
   * panel, rather than Ideate asking for it. The client screen shows it on its own.
   */
  val sentByBackend: Boolean = false,
  /**
   * Where the backend asked for it, in dp of Ideate's window, e.g. `DpOffset(412.dp, 236.dp)` for a
   * click 236 dp down the window. Null: the middle of the window.
   */
  val anchor: DpOffset? = null,
  /** `EditorPopupMenu`, not e.g. that of an icon in the gutter. */
  val isEditorPopup: Boolean = false,
)

/**
 * The structure of [path] as the backend sends it (`CodeStructureTreeModel.treeNodes`,
 * docs/structure-protocol.md): [nodes] in pre-order, `nodes[0]` the root; each node's
 * [StructureNode.children] are indexes into [nodes], not ids. [rootShown] false hides `nodes[0]`
 * and shows its children at the top: JetBrains Client's
 * `ProtocolStructureViewBuilder.isRootNodeShown` is false for the rd tree; the Physical model says
 * it in `rootNodeShown`.
 */
data class StructureTree(
  val path: String? = null,
  val nodes: List<StructureNode> = emptyList(),
  val rootShown: Boolean = false,
)

data class StructureNode(
  /** The backend's id; new on every rebuild. */
  val id: Int,
  /** E.g. `hello(): void`, `name: String`. */
  val name: String,
  val iconPaths: List<String>,
  /** Start of the element in the document; -1 when it isn't a PSI element (the file root). */
  val offset: Int,
  val children: List<Int>,
)

/**
 * IntelliJ's Parameter Info popup for the editor of [path], from the backend's
 * `ParameterInfoContext` (docs/plans/parameter-info.md). The popup sits above [from], where the
 * call's arguments start; the backend closes it when the caret leaves them. [matched] is the row of
 * the signature that fits the arguments, if the backend knows it.
 */
data class ParameterInfoState(
  val path: String,
  val from: Int,
  val rows: List<SignatureRow>,
  val matched: Int?,
)

/** One signature, e.g. `"int a, String b"` with [bold] `7 until 15` while the caret is on `b`. */
data class SignatureRow(
  val text: String,
  val bold: IntRange?,
  val deprecated: Boolean = false,
  val disabled: Boolean = false,
)

/**
 * IntelliJ's completion popup ("lookup") for the editor of [path] (an embedded editor's key, e.g.
 * "kernel:<id>", for a field). [prefix] is the part of the identifier typed before the caret, which
 * the items replace; the popup sits under its first character.
 */
data class Lookup(
  val path: String,
  val items: List<LookupItem>,
  val selected: Int,
  val prefix: String,
  /**
   * False for an autopopup until the user moves the selection: the selected row is then grey, not
   * blue.
   */
  val focused: Boolean,
  /** The tip in the popup's footer ("Press ^. to choose the selected (or first) suggestion…"). */
  val advertisement: String?,
  /** The backend's id of the list, for what is asked about an item of it. */
  val requestId: String = "",
) {
  /**
   * False while there is nothing to suggest, or not yet: the popup isn't drawn then, and takes no
   * key (`LookupImpl.isAvailableToUser`).
   */
  val isShown: Boolean
    get() = items.isNotEmpty()
}

/**
 * One row: icon, item text (the typed prefix highlighted), tail in grey ("(String s)"), type text
 * on the right.
 */
data class LookupItem(
  val id: String,
  val lookupString: String,
  val itemText: String,
  val tail: String,
  val typeText: String,
  val iconPath: String?,
  val bold: Boolean,
  val strikeout: Boolean,
  /**
   * A group shown after the ungrouped items under its own header, e.g. "Commands"; null for
   * ordinary items.
   */
  val group: String? = null,
  val groupOrder: Int = 0,
  /** Stays in the autopopup although the text has it already ([autopopupIsMeaningless]). */
  val worthShowing: Boolean = false,
)

data class ClipboardText(val text: String, val serial: Int)

/**
 * The breadcrumbs with crumb [selected] of [crumbs] selected (IntelliJ's `NavBarVmImpl`). [crumbs]
 * are the caret's, or end with a folder chosen in a list, e.g. `demo › src › util`.
 */
data class CrumbBar(
  val crumbs: List<Crumb>,
  val selected: Int,
  /** The open list: the selected crumb's children; null when it is closed. */
  val items: List<Crumb>? = null,
  /** The row of [items] the list opens with. */
  val selectedItem: Int = 0,
  /** False after a click outside the open list, which leaves the keyboard where that click was. */
  val hasKeyboard: Boolean = true,
)

/**
 * A logpoint box that just opened: JetBrains Client's `XLogpointPromptObserver.createPrompt` calls
 * `createEditorsForOpenEditors(true)`, which focuses the first open editor's new box
 * (`XLogpointEditor.focus`), for a breakpoint just added or first seen alike. [serial] tells two
 * openings of one box apart.
 */
data class AddedLogpointBox(val key: String, val serial: Int) {
  companion object {
    /** After boxes went from [before] to [after]: a box that opened replaces [last]. */
    fun next(last: AddedLogpointBox?, before: Set<String>, after: Set<String>): AddedLogpointBox? =
      (after - before).firstOrNull()?.let { AddedLogpointBox(it, (last?.serial ?: 0) + 1) } ?: last
  }
}
