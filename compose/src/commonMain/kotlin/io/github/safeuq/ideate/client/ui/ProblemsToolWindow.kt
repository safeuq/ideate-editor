package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.Termux
import io.github.safeuq.ideate.client.connect.locationRelativeToUserHome
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.HighlightSeverity
import io.github.safeuq.ideate.client.session.HighlightingProblem
import io.github.safeuq.ideate.client.session.ProblemsOptions
import io.github.safeuq.ideate.client.session.ProblemsView
import io.github.safeuq.ideate.client.session.ProjectProblem
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.QuickFix
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/** The Problems window's tabs, with ProblemsViewBundle's titles. */
enum class ProblemsTab {
  FILE,
  PROJECT_ERRORS;

  val title: String
    get() =
      when (this) {
        FILE -> IdeateBundle.message("problems.tab.file")
        PROJECT_ERRORS -> IdeateBundle.message("problems.tab.project.errors")
      }

  companion object {
    /**
     * Which of our tabs stands for the backend's tab [name], e.g. "File 8"; null: the backend's own
     * content shows, e.g. an inspection's results. As `ProblemsViewToolWindowContentReplacer` picks
     * them (`FrontendProblemsViewContentProvider.matchesTabName`).
     */
    fun of(name: String): ProblemsTab? =
      when {
        name.startsWith(FILE.title) -> FILE
        PROJECT_ERRORS.title in name -> PROJECT_ERRORS
        else -> null
      }
  }
}

/** `HighlightingPanel.findSelectedFile`: a diff has no document, so it counts as no file. */
private fun SessionState.fileWithProblems() = editors.firstOrNull {
  it.path == selectedEditor && it.path !in diffs
}

/**
 * The number after each of [tabs]' names (`ProblemsViewPanel.getName`); null: not one of its tabs.
 */
@Composable
internal fun problemCounts(state: SessionState, tabs: List<String>): List<Int?> {
  val file = state.fileWithProblems()
  val options = state.problems.problemsOptions
  val inFile =
    remember(file?.text, file?.highlights, options) {
      if (file == null) 0 else ProblemsView.problemCount(file.text, file.highlights, options)
    }
  return tabs.map {
    when (ProblemsTab.of(it)) {
      ProblemsTab.FILE -> inFile
      ProblemsTab.PROJECT_ERRORS -> state.problems.projectErrors.size
      null -> null
    }
  }
}

/**
 * `ProblemsViewPanel`'s tree without rows: its text, and it takes the focus as a full one does.
 * `StatusText.getTextComponentBound` centres the text, with a third of the free height above it;
 * [actions] is its second line, 2 px below; `SimpleColoredComponent` has 2 px more above and below
 * its text.
 */
@Composable
private fun EmptyTree(text: String, modifier: Modifier, actions: AnnotatedString? = null) {
  val focus = remember { FocusRequester() }
  Box(
    modifier
      .focusRequester(focus)
      .focusable()
      .pointerInput(Unit) { detectTapGestures { focus.requestFocus() } }
      .padding(horizontal = 12.dp),
    contentAlignment = BiasAlignment(0f, -1 / 3f),
  ) {
    val style =
      LocalClientFonts.current
        .uiWrappedText(color = Islands.textSecondary)
        .copy(textAlign = TextAlign.Center)
    Column(Modifier, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
      BasicText(text, style = style)
      actions?.let { BasicText(it, style = style) }
    }
  }
}

/** `setupEmptyStatusActions`: links to Build Project and Inspect Code, with their shortcuts. */
private fun emptyStatusActions(run: (actionId: String) -> Unit) = buildAnnotatedString {
  val linkStyle = TextLinkStyles(SpanStyle(Islands.link))
  val actions =
    listOf(
      "CompileDirty" to IdeateBundle.message("action.CompileDirty.text"),
      "InspectCode" to IdeateBundle.message("action.InspectCode.text"),
    )
  actions.forEachIndexed { index, (actionId, name) ->
    if (index > 0) append(" ${IdeateBundle.message("problems.project.empty.or")} ")
    withLink(LinkAnnotation.Clickable(actionId, linkStyle) { run(actionId) }) { append(name) }
    ActionMenus.shortcutText(actionId)?.let { append(" ($it)") }
  }
}

/**
 * The Problems tool window's File tab, IntelliJ's `HighlightingPanel`: the selected file as the
 * root row and one row per problem of its highlighters, drawn with the Project tree's rows.
 * JetBrains Client builds this on its own side too (`problems.view.split.enabled`). A tap selects a
 * problem; a double tap moves the caret to it and calls [onNavigated]. Left out: the Project Errors
 * tab, the toolbar, quick fixes and "Analyzing…".
 */
@Composable
fun ProblemsToolWindow(
  state: SessionState,
  session: ClientSession,
  tab: ProblemsTab,
  onNavigated: () -> Unit,
  modifier: Modifier,
  scroll: SidewaysScroll = remember { SidewaysScroll() },
) {
  if (tab == ProblemsTab.PROJECT_ERRORS) {
    ProjectErrorsPanel(state, session, onNavigated, modifier, scroll)
    return
  }
  val file = state.fileWithProblems()
  val problems =
    remember(file?.text, file?.highlights) {
      if (file == null) emptyList()
      else ProblemsView.highlightingProblems(file.text, file.highlights)
    }
  val options = state.problems.problemsOptions
  if (file == null || problems.isEmpty()) {
    val toolbar =
      problemsToolbar(
        options,
        state.problems.severities,
        session::setProblemsOptions,
        quickFixesEntry(null, emptyList()) { _, _ -> },
      )
    ToolbarBeside(toolbar, modifier) {
      EmptyTree(
        // ProblemsViewBundle: problems.view.highlighting.no.selected.file and
        // problems.view.highlighting.problems.not.found.
        if (file == null) IdeateBundle.message("problems.no.selected.file")
        else IdeateBundle.message("problems.not.found.in.file", file.path.substringAfterLast('/')),
        Modifier.fillMaxSize(),
      )
    }
    return
  }
  var selection by remember(file.path) { mutableStateOf(ProblemsSelection()) }
  var collapsed by remember(file.path) { mutableStateOf(false) }
  val arranged = remember(problems, options) { ProblemsView.arrange(problems, options) }
  val gray = Islands.textSecondary.toArgb().toLong() and 0xFFFFFFFFL
  val iconPath = state.tabIcons[file.path]
  val tree =
    remember(
      file.path,
      arranged,
      selection,
      collapsed,
      state.problems.severities,
      gray,
      iconPath,
      options,
    ) {
      selection.on(
        problemsTree(
          file.path,
          iconPath,
          arranged,
          state.problems.severities,
          gray,
          collapsed,
          options.groupByTool,
        ),
        arranged,
      )
    }
  fun problemOf(node: TreeNode) = if (node.id > FILE_NODE) arranged[node.sortKey] else null
  fun selectRows(selected: ProjectTree) {
    selection = ProblemsSelection.of(selected, arranged)
  }
  fun select(node: TreeNode) = selectRows(tree.select(node.id))
  fun collapse() {
    selectRows(tree.withExpanded(emptySet()))
    collapsed = true
  }
  fun goTo(node: TreeNode) {
    val problem = problemOf(node) ?: return
    select(node)
    session.jumpTo(problem.offset, file)
    onNavigated()
  }
  val clipboard = LocalClipboardManager.current
  // The row the context menu is for; set before the menu asks for its entries.
  var menuNode by remember { mutableStateOf<TreeNode?>(null) }
  // The selected problem's quick fixes load when it is selected, as
  // FrontendProblemsViewQuickFixService.selectProblem / loadQuickFixes.
  // shortcut: of several rows the topmost counts, where IntelliJ takes the one selected first; keep
  // the order of the clicks when somebody misses it.
  val selectedNodes = tree.selectedRows.mapNotNull(tree.nodes::get)
  val selectedProblem = selectedNodes.firstOrNull()?.let(::problemOf)
  val selected = selectedProblem?.highlightId
  LaunchedEffect(file.path, selected) {
    selected?.let { session.loadProblemQuickFixes(file.path, it) }
  }
  val quickFixes =
    quickFixesEntry(
      selectedProblem,
      state.problems.problemFixes?.takeIf { it.highlightId == selected }?.fixes.orEmpty(),
      session::runProblemQuickFix,
    )
  val toolbar =
    problemsToolbar(
      options,
      state.problems.severities,
      session::setProblemsOptions,
      quickFixes,
      canPreview = selectedNodes.isNotEmpty(),
    )
  ToolbarBeside(toolbar, modifier) {
    PreviewBeside(
      file
        .takeIf { options.showPreview }
        ?.let { previewed ->
          selectedProblem?.let { problem -> previewed.copy(caret = problem.offset) }
        },
      state.scheme,
    ) {
      ProjectTreeView(
        tree = tree,
        onToggle = { if (collapsed) collapsed = false else collapse() },
        onSelect = ::select,
        onSelectRows = ::selectRows,
        // Double click or Enter goes to the problem; a single click only selects, as in IntelliJ
        // (`ProblemsViewState.autoscrollToSource` is false by default).
        onOpen = ::goTo,
        modifier = Modifier.fillMaxSize(),
        scroll = scroll,
        speedSearch = remember { TreeSpeedSearch() },
        onMenu = { node -> menuNode = node },
        menuEntries = {
          val nodes = selectedNodes.takeIf { menuNode in it } ?: listOfNotNull(menuNode)
          // Below the rows without a selection: the one row, greyed (measured, issue 1135).
          if (nodes.isEmpty()) listOf(quickFixesEntry(null, emptyList()) { _, _ -> })
          else {
            val problem = nodes.firstOrNull()?.let(::problemOf)
            problemsMenu(
              nodes.mapNotNull(::problemOf),
              if (problem == null) quickFixesEntry(null, emptyList()) { _, _ -> } else quickFixes,
              copy = { clipboard.setText(AnnotatedString(it)) },
              // The file's own row: its editor is the shown one already, so only the focus moves.
              jumpToSource = {
                problem?.let { session.jumpTo(it.offset, file) }
                onNavigated()
              },
            )
          }
        },
      )
    }
  }
}

/**
 * IntelliJ's `ProblemsViewPanel` with Show Preview on: a splitter, half each, the tree and
 * `DescriptorPreview`'s editor of the selected problem's file with the caret on it. ponytail:
 * read-only here (IntelliJ's preview can be typed in); no selection: the tree alone, as IntelliJ.
 */
@Composable
private fun PreviewBeside(
  preview: EditorFile?,
  scheme: EditorScheme?,
  /** The file is still being read: its half stays empty, so that the tree doesn't jump. */
  isComing: Boolean = false,
  tree: @Composable () -> Unit,
) {
  if (preview == null && !isComing || scheme == null) return tree()
  Row(Modifier.fillMaxSize()) {
    Box(Modifier.weight(1f).fillMaxHeight()) { tree() }
    Box(Modifier.width(1.dp).fillMaxHeight().background(Islands.separator))
    if (preview == null) {
      Spacer(Modifier.weight(1f))
      return@Row
    }
    EditorView(
      preview.copy(
        path = "problems-preview:${preview.path}",
        selectionStart = preview.caret,
        selectionEnd = preview.caret,
        // descriptor.navigateIn(editor): EditorView centres the caret line each time this
        // changes, so one value per problem (never 0, which means "don't scroll").
        caretToShow = preview.caret + 1,
        caretFromTop = null,
        editable = false,
      ),
      scheme,
      EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {}),
      Modifier.weight(1f).fillMaxHeight().testTag("problemsPreview"),
      kind = EditorKind.PREVIEW,
    )
  }
}

/**
 * `ProblemsView.Frontend.Toolbar`: View Options (Show: a toggle per severity and Show Other
 * Problems; Sort By: Severity, Name; Group by Inspection), Show Quick-Fixes ([quickFixes]), Open
 * Editor Preview, Expand All, Collapse All. [highlighting] false (the Project Errors tab): View
 * Options has only the sort items, as `SeverityFiltersActionGroup` and `GroupByToolId` give nothing
 * for a panel other than the File tab's. The File tab gives no [expandAll] and [collapseAll]
 * (`HighlightingPanel.getTreeExpander`), so it has neither button.
 */
internal fun problemsToolbar(
  options: ProblemsOptions,
  severities: List<HighlightSeverity>,
  setOptions: (ProblemsOptions) -> Unit,
  quickFixes: MenuEntry,
  /** `MyShowPreviewOption.isEnabled`: something with a file is selected. */
  canPreview: Boolean = false,
  /** The tree has rows to expand (`DefaultTreeExpander.canExpand`). */
  hasRows: Boolean = true,
  expandAll: (() -> Unit)? = null,
  collapseAll: (() -> Unit)? = null,
  highlighting: Boolean = true,
): List<MenuEntry> {
  val (main, other) = ProblemsView.severityFilters(severities)
  fun toggled(values: Collection<Int>, show: Boolean) =
    options.copy(
      hiddenSeverities =
        if (show) options.hiddenSeverities - values.toSet() else options.hiddenSeverities + values,
    )
  val show =
    main.map { severity ->
      val shown = severity.value !in options.hiddenSeverities
      MenuItem(
        capitalized(severity.displayName),
        checked = shown,
        onClick = { setOptions(toggled(listOf(severity.value), !shown)) },
      )
    } +
      listOfNotNull(
        other
          .takeIf { it.isNotEmpty() }
          ?.let { values ->
            val shown = !options.hiddenSeverities.containsAll(values)
            MenuItem(
              IdeateBundle.message("problems.toolbar.show.other.problems"),
              checked = shown,
              onClick = { setOptions(toggled(values, !shown)) },
            )
          },
      )
  val sortBy =
    listOf(
      MenuItem(
        IdeateBundle.message("problems.toolbar.sort.by.severity"),
        checked = options.bySeverity,
        onClick = { setOptions(options.copy(bySeverity = !options.bySeverity)) },
      ),
      MenuItem(
        IdeateBundle.message("problems.toolbar.sort.by.name"),
        checked = options.byName,
        onClick = { setOptions(options.copy(byName = !options.byName)) },
      ),
    )
  val viewOptions =
    SubMenu(
      IdeateBundle.message("problems.toolbar.view.options"),
      if (!highlighting) sortBy
      else
        show +
          MenuSeparator +
          sortBy +
          listOf(
            MenuSeparator,
            MenuItem(
              IdeateBundle.message("problems.toolbar.group.by.inspection"),
              checked = options.groupByTool,
              onClick = { setOptions(options.copy(groupByTool = !options.groupByTool)) },
            ),
          ),
      iconPath = "expui/general/show.svg",
      hasArrow = true,
    )
  return listOfNotNull(
    viewOptions,
    quickFixes,
    MenuItem(
      IdeateBundle.message("problems.toolbar.show.preview"),
      enabled = canPreview,
      checked = options.showPreview,
      iconPath = "expui/general/previewVertically.svg",
      onClick = { setOptions(options.copy(showPreview = !options.showPreview)) },
    ),
    expandAll?.let {
      MenuItem(
        IdeateBundle.message("tree.expand.all"),
        enabled = hasRows,
        iconPath = "expui/general/expandAll.svg",
        onClick = it,
      )
    },
    collapseAll?.let {
      MenuItem(
        IdeateBundle.message("tree.collapse.all"),
        enabled = hasRows,
        iconPath = "expui/general/collapseAll.svg",
        onClick = it,
      )
    },
  )
}

/**
 * Show Quick-Fixes (`FrontendShowProblemsViewQuickFixesAction`) as a submenu of the selected
 * problem's [fixes]; disabled while none are loaded. A fix with options has them in its own
 * submenu, after the fix itself. ponytail: a submenu, not IntelliJ's intention list popup.
 */
internal fun quickFixesEntry(
  problem: HighlightingProblem?,
  fixes: List<QuickFix>,
  run: (offset: Int, intentionId: String) -> Unit,
): MenuEntry {
  fun item(fix: QuickFix) =
    MenuItem(fix.text, onClick = { problem?.let { run(it.offset, fix.intentionId) } })
  return SubMenu(
    IdeateBundle.message("problems.menu.show.quick.fixes"),
    fixes.map { fix ->
      if (fix.options.isEmpty()) item(fix)
      else
        SubMenu(
          fix.text,
          listOf(item(fix)) + fix.options.map(::item),
          onClick = { problem?.let { run(it.offset, fix.intentionId) } },
        )
    },
    enabled = problem != null && fixes.isNotEmpty(),
    iconPath = "expui/codeInsight/intentionBulb.svg",
  )
}

/**
 * `ProblemsView.Frontend.TreePopup` on the selected rows, of which [problems] are problems: Show
 * Quick-Fixes, there but disabled on a file; Copy Problem Description, on problems only
 * (`NodeAction.update` hides it without one), for all of them (`copyProblemDescription`); Jump to
 * Source, always (`FileNode.getNavigatable`).
 */
internal fun problemsMenu(
  problems: List<HighlightingProblem>,
  quickFixes: MenuEntry,
  copy: (String) -> Unit,
  jumpToSource: () -> Unit,
): List<MenuEntry> =
  listOfNotNull(
    quickFixes,
    MenuItem(
        IdeateBundle.message("problems.menu.copy.description"),
        iconPath = "expui/general/copy.svg",
        onClick = {
          copy(
            problems.singleOrNull()?.description
              ?: problems.joinToString("") { "${it.description}\n" },
          )
        },
      )
      .takeIf { problems.isNotEmpty() },
    MenuItem(IdeateBundle.message("problems.menu.jump.to.source"), onClick = jumpToSource),
  )

/** `HighlightSeverity.getDisplayCapitalizedName`: "weak warning" → "Weak Warning". */
private fun capitalized(name: String) =
  name.split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }

/**
 * [content] with [toolbar] as `ProblemsViewPanel.orientationChangedTo` places it: a strip down the
 * left edge when the panel is wider than tall (the bottom window), a row on top otherwise.
 */
@Composable
private fun ToolbarBeside(
  toolbar: List<MenuEntry>,
  modifier: Modifier,
  content: @Composable () -> Unit,
) {
  BoxWithConstraints(modifier) {
    if (maxWidth > maxHeight)
      Row(Modifier.fillMaxSize()) {
        ToolWindowToolbar(toolbar, vertical = true, rightSide = false)
        Box(Modifier.weight(1f).fillMaxHeight()) { content() }
      }
    else
      Column(Modifier.fillMaxSize()) {
        ToolWindowToolbar(toolbar, rightSide = false)
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
      }
  }
}

/**
 * The Project Errors tab (`FrontendProblemsViewProjectErrorsRoot`): the backend's project problems,
 * grouped under a row per file; problems without a file come first. A double tap on a problem opens
 * its file at the problem's line and column; on a file row it opens the file. Open Editor Preview
 * shows the selected row's file, a file row's from its start (`FileNode.descriptor`).
 */
@Composable
private fun ProjectErrorsPanel(
  state: SessionState,
  session: ClientSession,
  onNavigated: () -> Unit,
  modifier: Modifier,
  scroll: SidewaysScroll,
) {
  val problems = state.problems.projectErrors
  var selected by remember { mutableStateOf<String?>(null) }
  var collapsed by remember { mutableStateOf(emptySet<String>()) }
  val gray = Islands.textSecondary.toArgb().toLong() and 0xFFFFFFFFL
  val options = state.problems.problemsOptions
  val rows =
    remember(problems, state.tabIcons, gray, options.byName) {
      projectErrorRows(problems, state.tabIcons, gray, options.byName)
    }
  val tree =
    remember(rows, selected, collapsed) {
      ProjectTree(
        rows.associate { it.node.id to it.node },
        rows.filter { it.problem == null && it.filePath !in collapsed }.map { it.node.id }.toSet(),
        rows.firstOrNull { it.key == selected }?.node?.id,
      )
    }
  val byId = remember(rows) { rows.associateBy { it.node.id } }
  val selectedRow = tree.selected?.let(byId::get)
  val previewed = selectedRow?.filePath
  val open = previewed?.let { path -> state.editors.firstOrNull { it.path == path } }
  var unavailable by remember(previewed) { mutableStateOf(false) }
  // The file is read again with every new list, as a build follows a change.
  val read by
    produceState<EditorFile?>(null, previewed, open == null, options.showPreview, problems) {
      if (previewed == null || open != null || !options.showPreview) return@produceState
      value = session.filePreview(previewed)
      unavailable = value == null
    }
  val file = open ?: read?.takeIf { it.path == previewed }
  val canPreview = previewed != null && !unavailable
  // Project errors are not highlighting problems: Show Quick-Fixes stays disabled, as
  // FrontendShowProblemsViewQuickFixesAction's update for them.
  val toolbar =
    problemsToolbar(
      options,
      state.problems.severities,
      session::setProblemsOptions,
      quickFixesEntry(null, emptyList()) { _, _ -> },
      canPreview = canPreview,
      hasRows = rows.isNotEmpty(),
      expandAll = { collapsed = emptySet() },
      collapseAll = { collapsed = rows.mapNotNull { row -> row.filePath }.toSet() },
      highlighting = false,
    )
  // The toolbar stays over an empty list too, as in IntelliJ.
  ToolbarBeside(toolbar, modifier) {
    if (problems.isEmpty()) {
      // ProblemsViewBundle: problems.view.project.empty.
      EmptyTree(
        IdeateBundle.message("problems.project.empty") + ".",
        Modifier.fillMaxSize(),
        emptyStatusActions(session::runProjectAction),
      )
      return@ToolbarBeside
    }
    val place = selectedRow?.problem
    val caret =
      remember(file?.text, place) {
        if (file == null || place == null) 0
        else ProblemsView.offsetAt(file.text, place.line, place.column)
      }
    PreviewBeside(
      file?.takeIf { options.showPreview }?.copy(caret = caret),
      state.scheme,
      isComing = options.showPreview && canPreview,
    ) {
      ProjectTreeView(
        tree = tree,
        onToggle = { node ->
          byId[node.id]?.filePath?.let { path ->
            collapsed = if (path in collapsed) collapsed - path else collapsed + path
          }
        },
        onSelect = { node -> selected = byId[node.id]?.key },
        onOpen = { node ->
          val row = byId[node.id] ?: return@ProjectTreeView
          selected = row.key
          row.filePath?.let { path ->
            val problem = row.problem
            if (problem == null) session.open(path)
            else session.open(path, problem.line, problem.column)
            onNavigated()
          }
        },
        modifier = Modifier.fillMaxSize(),
        scroll = scroll,
        speedSearch = remember { TreeSpeedSearch() },
      )
    }
  }
}

/** A tree row with what it stands for: a file ([problem] null) or one problem. */
internal class ProjectErrorRow(
  val node: TreeNode,
  val filePath: String?,
  val problem: ProjectProblem?,
) {
  /** Keeps the row selected in the next list, where the rows' numbers can differ. */
  val key: String?
    get() = problem?.id ?: filePath
}

/** Problems without a file first, then each file with its problems by line and column. */
internal fun projectErrorRows(
  problems: List<ProjectProblem>,
  fileIcons: Map<String, String>,
  gray: Long,
  byName: Boolean = false,
): List<ProjectErrorRow> {
  val rows = mutableListOf<ProjectErrorRow>()
  fun problemNode(problem: ProjectProblem, parent: Int?) =
    TreeNode(
      id = rows.size,
      parentId = parent,
      fragments =
        listOfNotNull(
          TextFragment(problem.text, 0, null),
          problem.filePath?.let { TextFragment(" :${problem.line + 1}", 0, gray) },
        ),
      iconPaths = listOfNotNull(problem.iconPath),
      hasChildren = false,
      isDirectory = false,
      path = null,
      sortKey = rows.size,
    )
  problems
    .filter { it.filePath == null }
    .forEach { rows += ProjectErrorRow(problemNode(it, null), null, it) }
  val files = problems.filter { it.filePath != null }.groupBy { it.filePath!! }.toList()
  // Sort By Name: files by name, then a file's problems by text (ProblemsViewNodeComparator).
  val ordered = if (byName) files.sortedBy { (path, _) -> path.substringAfterLast('/') } else files
  for ((path, inFile) in ordered) {
    val count = if (inFile.size == 1) "1 problem" else "${inFile.size} problems"
    val fileId = rows.size
    rows +=
      ProjectErrorRow(
        TreeNode(
          id = fileId,
          parentId = null,
          fragments =
            listOf(
              TextFragment(path.substringAfterLast('/'), 0, null),
              TextFragment("  " + fileLocation(path), 0, gray),
              TextFragment("  $count", 0, gray),
            ),
          iconPaths = listOfNotNull(fileIcons[path]),
          hasChildren = true,
          isDirectory = true,
          path = null,
          sortKey = fileId,
        ),
        path,
        null,
      )
    val position = compareBy<ProjectProblem>({ it.line }, { it.column })
    inFile
      .sortedWith(if (byName) compareBy<ProjectProblem> { it.text }.then(position) else position)
      .forEach {
        rows += ProjectErrorRow(problemNode(it, fileId), path, it)
      }
  }
  return rows
}

private const val FILE_NODE = 0

/**
 * The File tab's selected rows ([ProjectTree.selected] and the others). A problem is kept by its
 * highlight, as the rows' numbers change with every edit: `problem-<highlight id>`, else
 * `node-<number>`.
 */
private data class ProblemsSelection(
  val selected: String? = null,
  val alsoSelected: Set<String> = emptySet(),
  val anchor: String? = null,
) {
  /** [tree] with these rows selected, those that are still there. */
  fun on(tree: ProjectTree, problems: List<HighlightingProblem>): ProjectTree {
    val ids = tree.nodes.keys.associateBy { keyOf(it, problems) }
    val others = alsoSelected.mapNotNull(ids::get)
    val lead = ids[selected] ?: others.lastOrNull()
    return tree.copy(
      selected = lead,
      alsoSelected = others.toSet() - setOfNotNull(lead),
      anchor = ids[anchor],
    )
  }

  companion object {
    fun of(tree: ProjectTree, problems: List<HighlightingProblem>) =
      ProblemsSelection(
        tree.selected?.let { keyOf(it, problems) },
        tree.alsoSelected.map { keyOf(it, problems) }.toSet(),
        tree.anchor?.let { keyOf(it, problems) },
      )

    private fun keyOf(nodeId: Int, problems: List<HighlightingProblem>) =
      if (nodeId > FILE_NODE) "problem-${problems[nodeId - 1].highlightId}" else "node-$nodeId"
  }
}

/**
 * A file row's folder, as `FileNode.update`: `getLocationRelativeToUserHome` with the client's own
 * home (JetBrains Client runs it on its side), e.g. `/Users/me/demo/src` → `~/demo/src`. Android
 * has no `user.home`; there the Termux home is used, as the connect page does.
 */
internal fun fileLocation(path: String, home: String = CLIENT_HOME) =
  locationRelativeToUserHome(path.substringBeforeLast('/', ""), home)

internal val CLIENT_HOME = System.getProperty("user.home").orEmpty().ifBlank { Termux.HOME }

/**
 * `FileNode` then its `ProblemNode`s. Example rows: `Main.java /work/demo/src 2 problems`, then
 * `Cannot resolve symbol 'Strin' :5`. A problem's node id is its index plus one; `sortKey` is the
 * index.
 */
internal fun problemsTree(
  path: String,
  iconPath: String?,
  problems: List<HighlightingProblem>,
  severities: List<HighlightSeverity>,
  gray: Long,
  collapsed: Boolean,
  groupByTool: Boolean = false,
): ProjectTree {
  val count = if (problems.size == 1) "1 problem" else "${problems.size} problems"
  val fileNode =
    TreeNode(
      id = FILE_NODE,
      parentId = null,
      fragments =
        listOf(
          TextFragment(path.substringAfterLast('/'), 0, null),
          TextFragment("  " + fileLocation(path), 0, gray),
          TextFragment("  $count", 0, gray),
        ),
      iconPaths = listOfNotNull(iconPath),
      hasChildren = true,
      isDirectory = true,
      path = null,
      sortKey = 0,
    )
  // Group by Inspection (ProblemsViewHighlightingChildrenBuilder): a row per inspection under the
  // file, by name, after the problems with no inspection. Group ids are below the file's (0), a
  // problem's above.
  val groups =
    if (!groupByTool) emptyMap()
    else
      problems
        .mapNotNull { it.inspectionId }
        .distinct()
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
        .withIndex()
        .associate { (index, inspection) -> inspection to -(index + 1) }
  val groupNodes = groups.map { (inspection, id) ->
    TreeNode(
      id = id,
      parentId = FILE_NODE,
      // ponytail: the inspection's id, e.g. `unused`; IntelliJ shows its display name
      // (`HighlightDisplayKey.getDisplayNameByKey`), which the highlight doesn't carry.
      fragments = listOf(TextFragment(inspection, 0, null)),
      iconPaths = emptyList(),
      hasChildren = true,
      isDirectory = true,
      path = null,
      sortKey = problems.size - id - 1,
    )
  }
  val problemNodes = problems.mapIndexed { index, problem ->
    TreeNode(
      id = index + 1,
      parentId = problem.inspectionId?.let(groups::get) ?: FILE_NODE,
      fragments =
        listOf(
          TextFragment(problem.text, 0, null),
          TextFragment(" :${problem.line + 1}", 0, gray),
        ),
      iconPaths = severityIconPaths(problem, severities),
      hasChildren = false,
      isDirectory = false,
      path = null,
      sortKey = index,
    )
  }
  val nodes = (listOf(fileNode) + groupNodes + problemNodes).associateBy { it.id }
  return ProjectTree(nodes, if (collapsed) emptySet() else setOf(FILE_NODE) + groups.values)
}

private fun severityIconPaths(
  problem: HighlightingProblem,
  severities: List<HighlightSeverity>,
): List<String> = ProblemsView.severityIconPaths(problem.severityId, problem.severity, severities)
