package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.OPEN_IN_RIGHT_SPLIT
import io.github.safeuq.ideate.client.ui.SPLIT_ICON
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.theme.IdeScale

/**
 * The main menu items JetBrains Client adds from its own actions, which the backend's `MainMenu`
 * doesn't send (docs/plans/main-menu-client-items.tsv, 138 rows, read from client 263.7307.200).
 * Ideate shows them where the client has them: those it can run ([Row.on]) work, the others are
 * greyed. The main menu, Find Action and the Keymap page all read this one table.
 */
internal object MainMenuClientItems {
  enum class Kind {
    ITEM,
    /** A submenu, greyed as long as no row is in it. */
    MENU,
  }

  /**
   * One row of the table. [menu]: the top-level menu, e.g. `Edit`; empty for a whole top-level menu
   * (`Window`). [parent]: the submenu inside it at any depth, e.g. `Find`, or empty. [after]: the
   * label it follows under the same parent; empty: first. [actionId]: IntelliJ's id, null where the
   * client makes the action in code. [on]: when the row is enabled; null: Ideate can't run it yet
   * (MainMenuClientItemsTest fails when it can).
   */
  data class Row(
    val menu: String,
    val parent: String,
    val label: String,
    val kind: Kind,
    val after: String,
    val actionId: String? = null,
    val on: On? = null,
    val icon: String? = null,
  )

  /** When IntelliJ enables an action, as its `update` says. */
  enum class On(
    val test: (SessionState) -> Boolean,
    val isHiddenWhenOff: Boolean = false,
    /** Whether the row has a check mark; null: it is no toggle. */
    val isChecked: ((SessionState) -> Boolean)? = null,
  ) {
    ALWAYS({ true }),
    PROJECT({ it.project.shownProject != null }),
    /** Search Everywhere can open. */
    SEARCH({ it.searchAvailable }),
    /** A file, a diff or a terminal is selected. */
    FILE({ it.selectedEditor != null }),
    /** A text editor is selected. */
    EDITOR({ it.selectedTextFile != null }),
    /**
     * `ToggleLineBreakpointAction`: checked with a breakpoint on a caret's line.
     *
     * shortcut: also on where the line can't take a breakpoint (nothing happens then), as in
     * IntelliJ until it knows the line. Upgrade when the state knows the lines' breakpoint types.
     */
    LINE_BREAKPOINT(
      { it.selectedTextFile != null },
      isChecked = { state ->
        state.shownTextFile?.let {
          Breakpoints.isAtCaret(it, state.breakpoints.breakpoints.values)
        } == true
      },
    ),
    WHITESPACES({ it.selectedTextFile != null }, isChecked = EditorSwitch.WHITESPACES::isOn),
    LINE_NUMBERS({ it.selectedTextFile != null }, isChecked = EditorSwitch.LINE_NUMBERS::isOn),
    GUTTER_ICONS({ it.selectedTextFile != null }, isChecked = EditorSwitch.GUTTER_ICONS::isOn),
    INDENT_GUIDES({ it.selectedTextFile != null }, isChecked = EditorSwitch.INDENT_GUIDES::isOn),
    /** The find bar is open: off here, `EditorView` turns the row on (`SearchSession.KEY`). */
    FIND_BAR({ false }),
    NEXT_CHANGE({ state -> state.shownTextFile?.let(ChangeMarkers::hasNext) == true }),
    PREVIOUS_CHANGE({ state -> state.shownTextFile?.let(ChangeMarkers::hasPrevious) == true }),
    /** The selected debug session is paused, as [ClientSession.debugAction] asks. */
    PAUSED({ it.pausedTab != null }),
    STEP_OVER({ it.pausedTab?.canStepOver == true }),
    FORCE_STEP_INTO({ it.pausedTab?.canForceStepInto == true }),
    SMART_STEP_INTO({ it.pausedTab?.smartStepTitle != null }),
    STEP_OUT({ it.pausedTab?.canStepOut == true }),
    RUN_TO_CURSOR({ it.pausedTab?.canRunToCursor == true }),
    RESET_FRAME({ it.pausedTab?.pause?.currentFrame?.canDrop == true }),
    /** `SplitAction.update`: enabled and visible at once. */
    SPLIT({ SplitActions.SPLIT_RIGHT.isOnNow(it) }, isHiddenWhenOff = true),
    SPLIT_AND_MOVE({ SplitActions.MOVE_RIGHT.isOnNow(it) }, isHiddenWhenOff = true),
    STRETCH_TOP({ SplitActions.STRETCH_TOP.isOnNow(it) }),
    STRETCH_LEFT({ SplitActions.STRETCH_LEFT.isOnNow(it) }),
    STRETCH_BOTTOM({ SplitActions.STRETCH_BOTTOM.isOnNow(it) }),
    STRETCH_RIGHT({ SplitActions.STRETCH_RIGHT.isOnNow(it) }),
    IN_SPLITTER({ it.splitters.inSplitter() }),
    NEXT_TAB({ EditorTabActions.NEXT.isOn(it) }),
    PIN_TAB(
      { EditorTabActions.PIN.isOn(it) },
      isHiddenWhenOff = true,
      isChecked = { it.splitters.currentWindow.isSelectedPinned },
    ),
    KEEP_TAB_OPEN({ EditorTabActions.KEEP_OPEN.isOn(it) }),
    CLOSE_TAB({ EditorTabActions.CLOSE.isOn(it) }),
    CLOSE_OTHER_TABS({ EditorTabActions.CLOSE_OTHERS.isOn(it) }),
    CLOSE_ALL_TABS({ EditorTabActions.CLOSE_ALL.isOn(it) }),
    CLOSE_LEFT_TABS({ EditorTabActions.CLOSE_LEFT.isOn(it) }),
    CLOSE_RIGHT_TABS({ EditorTabActions.CLOSE_RIGHT.isOn(it) }),
    CLOSE_READ_ONLY_TABS({ EditorTabActions.CLOSE_READ_ONLY.isOn(it) }),
    CLOSED_TAB({ EditorTabActions.REOPEN.isOn(it) }, isHiddenWhenOff = true),
    HIDDEN_TABS({ EditorTabActions.SHOW_HIDDEN.isOn(it) }, isHiddenWhenOff = true),
    /** `OpenInRightSplitAction.update`: Project has the focus and a file is selected in it. */
    PROJECT_FILE(
      {
        it.toolWindowsState.focusedPane == FocusedPane.PROJECT && it.tree.selectedFiles.isNotEmpty()
      },
      isHiddenWhenOff = true,
    ),
  }

  /** The rows Ideate runs, by their ids. */
  private val live by lazy { ROWS.filter { it.on != null }.associateBy { it.actionId } }

  /** The row is one Ideate runs itself, not the backend. */
  fun isClientAction(actionId: String): Boolean = actionId in live

  /**
   * False for an action of the table that is off now, and for one of the editor's while something
   * else had the focus last; true for every other id.
   */
  fun isOn(actionId: String, state: SessionState): Boolean =
    if (actionId in EDITOR_CLIENT_ACTIONS)
      On.EDITOR.test(state) && state.toolWindowsState.focusedPane == FocusedPane.EDITOR
    else live[actionId]?.on?.test?.invoke(state) ?: true

  private const val TOOL_WINDOWS = "Tool Windows"
  const val WINDOW = "Window"

  const val SWITCH_IDE_SCALE = "SwitchIdeScaleAction"

  /** The rows whose text changes ([label]). */
  val CHANGING_ROWS by lazy {
    val ids = EditorTabActions.entries.map { it.id } + SWITCH_IDE_SCALE + SplitActions.MAXIMIZE.id
    ROWS.filter { it.actionId in ids }
  }

  /** The text of [row] now, e.g. "Zoom IDE (Current: 125%)…" or "Normalize Splits". */
  fun label(row: Row, state: SessionState): String =
    when (row.actionId) {
      SWITCH_IDE_SCALE -> IdeateBundle.message("switch.ide.scale.action.format", IdeScale.percent)
      SplitActions.MAXIMIZE.id -> SplitActions.MAXIMIZE.labelNow(state)
      else ->
        EditorTabActions.entries.firstOrNull { it.id == row.actionId }?.labelNow(state) ?: row.label
    }

  const val EDITOR_TABS = "Editor Tabs"

  /** The rows of Window | Editor Tabs that come after a line, as in `EditorTabsGroup`. */
  private val EDITOR_TABS_GROUPS = setOf("Close Tab", "Reopen Closed Tab", "Configure Editor Tabs…")

  /** [menu], Window | Editor Tabs, with the lines between its groups. */
  fun withLines(menu: SubMenu, state: SessionState): SubMenu {
    val groupOf = mutableMapOf<String, Int>()
    var group = 0
    for (row in ROWS.filter { it.parent == EDITOR_TABS }) {
      if (row.label in EDITOR_TABS_GROUPS) group++
      groupOf[label(row, state)] = group
    }
    return menu.copy(
      entries =
        menu.entries.flatMapIndexed { index, entry ->
          val before = menu.entries.getOrNull(index - 1)
          val isNewGroup = before != null && groupOf[labelOf(before)] != groupOf[labelOf(entry)]
          if (isNewGroup) listOf(MenuSeparator, entry) else listOf(entry)
        },
    )
  }

  /** The texts of [CHANGING_ROWS] now, by their ids. */
  fun changingLabels(state: SessionState): Map<String, String> = CHANGING_ROWS.associate {
    checkNotNull(it.actionId) to label(it, state)
  }

  val ROWS =
    listOf(
      Row("File", "New", "Package", Kind.ITEM, "Scratch File", "NewDir"),
      Row("File", "New", "Data Source", Kind.MENU, "Markdown File"),
      Row("File", "New", "Data Source from Cloud Provider", Kind.MENU, "Data Source"),
      Row(
        "File",
        "New",
        "Data Source Templates",
        Kind.ITEM,
        "Data Source from Cloud Provider",
        "DatabaseView.AddDataSourceFromTemplate",
      ),
      Row(
        "File",
        "New",
        "Workspace Data Source",
        Kind.ITEM,
        "Data Source Templates",
        "DatabaseView.AddWorkspaceDataSource",
      ),
      Row(
        "File",
        "New",
        "Data Source from File/Folder",
        Kind.ITEM,
        "Workspace Data Source",
        "DatabaseView.AddDataSourceFromPath",
      ),
      Row(
        "File",
        "New",
        "Data Source from URL",
        Kind.ITEM,
        "Data Source from File/Folder",
        "DatabaseView.AddDataSourceFromUrl",
      ),
      Row(
        "File",
        "New",
        "Data Source in Path",
        Kind.ITEM,
        "Data Source from URL",
        "DatabaseView.AddDataSourceHere",
      ),
      Row("File", "New", "DDL Data Source", Kind.ITEM, "Data Source in Path"),
      Row("File", "New", "Driver", Kind.ITEM, "DDL Data Source", "DatabaseView.AddDriver"),
      Row("File", "", "Close Project", Kind.ITEM, "Recent Projects", "CloseProject", On.PROJECT),
      Row("File", "", "Plugins…", Kind.ITEM, "Project Structure…", "ShowPlugins"),
      Row(
        "File",
        "File Properties",
        "Make file read-only",
        Kind.ITEM,
        "Associate with File Type…",
        "ToggleReadOnlyAttribute",
      ),
      Row("File", "", "Cache Recovery", Kind.MENU, "Reload All from Disk"),
      Row("File", "Manage IDE Settings", "Import Settings…", Kind.ITEM, "", "ImportSettings"),
      Row(
        "File",
        "Manage IDE Settings",
        "Export Settings…",
        Kind.ITEM,
        "Import Settings…",
        "ExportSettings",
      ),
      Row(
        "File",
        "Manage IDE Settings",
        "Restore Default Settings…",
        Kind.ITEM,
        "Backup and Sync…",
        "RestoreDefaultSettings",
      ),
      Row(
        "File",
        "Export",
        "Project to Eclipse…",
        Kind.ITEM,
        "Files or Selection to HTML…",
        "ExportToEclipse",
      ),
      Row("File", "", "Power Save Mode", Kind.ITEM, "Print…", "TogglePowerSave"),
      Row(
        "File",
        "",
        "Essential Highlighting",
        Kind.ITEM,
        "Power Save Mode",
        "ToggleEssentialHighlighting",
      ),
      Row(
        "Edit",
        "",
        "Search In Selection",
        Kind.ITEM,
        "Delete",
        "ToggleFindInSelection",
        On.FIND_BAR,
      ),
      Row("Edit", "Find", "Find…", Kind.ITEM, "", "Find", On.EDITOR),
      Row("Edit", "Find", "Replace…", Kind.ITEM, "Find…", "Replace", On.EDITOR),
      Row("Edit", "Find", "Find Next Occurrence", Kind.ITEM, "Replace…", "FindNext", On.EDITOR),
      Row(
        "Edit",
        "Find",
        "Find Previous Occurrence",
        Kind.ITEM,
        "Find Next Occurrence",
        "FindPrevious",
        On.EDITOR,
      ),
      Row(
        "Edit",
        "Find",
        "Select All Occurrences",
        Kind.ITEM,
        "Find Previous Occurrence",
        "SelectAllOccurrences",
        On.EDITOR,
      ),
      Row(
        "Edit",
        "Find",
        "Add Selection for Next Occurrence",
        Kind.ITEM,
        "Select All Occurrences",
        "SelectNextOccurrence",
        On.EDITOR,
      ),
      Row(
        "Edit",
        "Find",
        "Unselect Occurrence",
        Kind.ITEM,
        "Add Selection for Next Occurrence",
        "UnselectPreviousOccurrence",
        On.EDITOR,
      ),
      Row(
        "Edit",
        "Find",
        "Search In Selection",
        Kind.ITEM,
        "Unselect Occurrence",
        "ToggleFindInSelection",
        On.FIND_BAR,
      ),
      Row(
        "Edit",
        "Find",
        "Next Occurrence of the Word at Caret",
        Kind.ITEM,
        "Scroll to Results During Typing",
        "FindWordAtCaret",
        On.EDITOR,
      ),
      Row(
        "Edit",
        "Find",
        "Previous Occurrence of the Word at Caret",
        Kind.ITEM,
        "Next Occurrence of the Word at Caret",
        "FindPrevWordAtCaret",
        On.EDITOR,
      ),
      Row(
        "Edit",
        "Find",
        "Find in Files…",
        Kind.ITEM,
        "Previous Occurrence of the Word at Caret",
        "FindInPath",
        On.PROJECT,
      ),
      Row(
        "Edit",
        "Find",
        "Replace in Files…",
        Kind.ITEM,
        "Find in Files…",
        "ReplaceInPath",
        On.PROJECT,
      ),
      Row(
        "Edit",
        "",
        "Column Selection Mode",
        Kind.ITEM,
        "Find Usages",
        "EditorToggleColumnMode",
        On.EDITOR,
      ),
      Row("Edit", "", "Select All", Kind.ITEM, "Column Selection Mode", "\$SelectAll", On.EDITOR),
      Row(
        "Edit",
        "",
        "Add Carets to Ends of Selected Lines",
        Kind.ITEM,
        "Select All",
        "EditorAddCaretPerSelectedLine",
        On.EDITOR,
      ),
      Row("Edit", "Macros", "Play Back Last Macro", Kind.ITEM, "", "PlaybackLastMacro"),
      Row(
        "Edit",
        "Macros",
        "Start Macro Recording",
        Kind.ITEM,
        "Play Back Last Macro",
        "StartStopMacroRecording",
      ),
      Row("Edit", "Macros", "Edit Macros", Kind.ITEM, "Start Macro Recording", "EditMacros"),
      Row(
        "Edit",
        "Macros",
        "Play Saved Macros…",
        Kind.ITEM,
        "Edit Macros",
        "PlaySavedMacrosAction",
      ),
      Row(
        "Edit",
        "Bookmarks",
        "Add Mnemonic Bookmark…",
        Kind.ITEM,
        "Toggle Bookmark",
        "ToggleBookmarkWithMnemonic",
      ),
      Row(
        "Edit",
        "Bookmarks",
        "Show Line Bookmarks…",
        Kind.ITEM,
        "Next Line Bookmark",
        "ShowBookmarks",
      ),
      Row("View", "", TOOL_WINDOWS, Kind.MENU, ""),
      Row(
        "View",
        "",
        IdeateBundle.message("editor.open.in.right.split"),
        Kind.ITEM,
        "Jump to Source",
        OPEN_IN_RIGHT_SPLIT,
        On.PROJECT_FILE,
        SPLIT_ICON,
      ),
      Row("View", "Appearance", "Enter Presentation Mode", Kind.ITEM, "", "TogglePresentationMode"),
      Row(
        "View",
        "Appearance",
        "Enter Distraction Free Mode",
        Kind.ITEM,
        "Enter Presentation Mode",
        "ToggleDistractionFreeMode",
      ),
      Row(
        "View",
        "Appearance",
        "Enter Full Screen",
        Kind.ITEM,
        "Enter Distraction Free Mode",
        "ToggleFullScreen",
      ),
      Row("View", "Appearance", "Enter Zen Mode", Kind.ITEM, "Enter Full Screen", "ToggleZenMode"),
      Row("View", "Appearance", "Compact Mode", Kind.ITEM, "Enter Zen Mode", "ToggleCompactMode"),
      Row(
        "View",
        "Appearance",
        "Zoom IDE (Current: 100%)…",
        Kind.ITEM,
        "Compact Mode",
        SWITCH_IDE_SCALE,
        On.ALWAYS,
      ),
      Row(
        "View",
        "Appearance",
        "Toolbar",
        Kind.ITEM,
        "Presentation Assistant",
        "ViewNewToolbarAction",
      ),
      Row("View", "Appearance", "Tool Window Bars", Kind.ITEM, "Navigation Bar", "ViewToolButtons"),
      Row("View", "Appearance", "Status Bar", Kind.ITEM, "Tool Window Bars", "ViewStatusBar"),
      Row(
        "View",
        "",
        "Quick Documentation",
        Kind.ITEM,
        "Quick Type Definition",
        "QuickJavaDoc",
        On.FILE,
      ),
      Row(
        "View",
        "",
        "Recent Locations",
        Kind.ITEM,
        "Context Info",
        "RecentLocations",
        On.PROJECT,
      ),
      Row("View", "", "Recent Files", Kind.ITEM, "Recent Changes", "RecentFiles", On.PROJECT),
      Row(
        "View",
        "",
        "Recently Changed Files",
        Kind.ITEM,
        "Recent Files",
        "RecentChangedFiles",
        On.PROJECT,
      ),
      Row(
        "View",
        "",
        "Quick Switch Scheme…",
        Kind.ITEM,
        "Compare with Clipboard",
        "QuickChangeScheme",
        On.PROJECT,
      ),
      Row(
        "View",
        "Active Editor",
        "Show Whitespaces",
        Kind.ITEM,
        "Soft-Wrap",
        "EditorToggleShowWhitespaces",
        On.WHITESPACES,
      ),
      Row(
        "View",
        "Active Editor",
        "Show Line Numbers",
        Kind.ITEM,
        "Show Whitespaces",
        "EditorToggleShowLineNumbers",
        On.LINE_NUMBERS,
      ),
      Row(
        "View",
        "Active Editor",
        "Show Gutter Icons",
        Kind.ITEM,
        "Show Line Numbers",
        "EditorToggleShowGutterIcons",
        On.GUTTER_ICONS,
      ),
      Row(
        "View",
        "Active Editor",
        "Show Indent Guides",
        Kind.ITEM,
        "Show Gutter Icons",
        "EditorToggleShowIndentLines",
        On.INDENT_GUIDES,
      ),
      Row(
        "View",
        "Active Editor",
        "Increase Font Size",
        Kind.ITEM,
        "Show Breadcrumbs",
        "EditorIncreaseFontSize",
        On.EDITOR,
      ),
      Row(
        "View",
        "Active Editor",
        "Decrease Font Size",
        Kind.ITEM,
        "Increase Font Size",
        "EditorDecreaseFontSize",
        On.EDITOR,
      ),
      Row(
        "View",
        "",
        "Increase Font Size in All Editors",
        Kind.ITEM,
        "Active Editor",
        "EditorIncreaseFontSizeGlobal",
        On.EDITOR,
      ),
      Row(
        "View",
        "",
        "Decrease Font Size in All Editors",
        Kind.ITEM,
        "Increase Font Size in All Editors",
        "EditorDecreaseFontSizeGlobal",
        On.EDITOR,
      ),
      Row(
        "View",
        "",
        "Reset Font Size in All Editors",
        Kind.ITEM,
        "Decrease Font Size in All Editors",
        "EditorResetFontSizeGlobal",
        On.EDITOR,
      ),
      Row(
        "View",
        "",
        "Highlight Only Current Declaration",
        Kind.ITEM,
        "Reset Font Size in All Editors",
        "ToggleFocusMode",
      ),
      Row(
        "View",
        "Bidi Text Base Direction",
        "Content-Based",
        Kind.ITEM,
        "",
        "EditorSetContentBasedBidiTextDirection",
      ),
      Row(
        "View",
        "Bidi Text Base Direction",
        "Left-to-Right",
        Kind.ITEM,
        "Content-Based",
        "EditorSetLtrBidiTextDirection",
      ),
      Row(
        "View",
        "Bidi Text Base Direction",
        "Right-to-Left",
        Kind.ITEM,
        "Left-to-Right",
        "EditorSetRtlBidiTextDirection",
      ),
      Row("Navigate", "", "Text…", Kind.ITEM, "Symbol…", "TextSearchAction", On.SEARCH),
      Row("Navigate", "", "Line:Column…", Kind.ITEM, "Text…", "GotoLine", On.FILE),
      Row(
        "Navigate",
        "",
        "Next Highlighted Error",
        Kind.ITEM,
        "Line:Column…",
        "GotoNextError",
        On.EDITOR,
      ),
      Row(
        "Navigate",
        "",
        "Previous Highlighted Error",
        Kind.ITEM,
        "Next Highlighted Error",
        "GotoPreviousError",
        On.EDITOR,
      ),
      Row(
        "Navigate",
        "Navigate in File",
        "Next Change",
        Kind.ITEM,
        "Custom Folding…",
        "VcsShowNextChangeMarker",
        On.NEXT_CHANGE,
      ),
      Row(
        "Navigate",
        "Navigate in File",
        "Previous Change",
        Kind.ITEM,
        "Next Change",
        "VcsShowPrevChangeMarker",
        On.PREVIOUS_CHANGE,
      ),
      Row("Navigate", "", "Select In…", Kind.ITEM, "Navigate in File", "SelectIn", On.EDITOR),
      Row(
        "Navigate",
        "",
        "Jump to Navigation Bar",
        Kind.ITEM,
        "Select In…",
        "ShowNavBar",
        On.PROJECT,
      ),
      Row(
        "Navigate",
        "",
        "File Structure",
        Kind.ITEM,
        "Related Symbol…",
        "FileStructurePopup",
        On.FILE,
      ),
      Row("Code", "Folding", "Expand", Kind.ITEM, "", "ExpandRegion", On.EDITOR),
      Row(
        "Code",
        "Folding",
        "Expand Recursively",
        Kind.ITEM,
        "Expand",
        "ExpandRegionRecursively",
        On.EDITOR,
      ),
      Row(
        "Code",
        "Folding",
        "Expand All",
        Kind.ITEM,
        "Expand Recursively",
        "ExpandAllRegions",
        On.EDITOR,
      ),
      Row("Code", "Folding", "Collapse", Kind.ITEM, "Expand All", "CollapseRegion", On.EDITOR),
      Row(
        "Code",
        "Folding",
        "Collapse Recursively",
        Kind.ITEM,
        "Collapse",
        "CollapseRegionRecursively",
        On.EDITOR,
      ),
      Row(
        "Code",
        "Folding",
        "Collapse All",
        Kind.ITEM,
        "Collapse Recursively",
        "CollapseAllRegions",
        On.EDITOR,
      ),
      Row(
        "Code",
        "Folding",
        "Toggle Folding",
        Kind.ITEM,
        "Collapse Doc Comments",
        "ExpandCollapseToggleAction",
        On.EDITOR,
      ),
      Row(
        "Run",
        "",
        "Profile 'Main.java' with 'IntelliJ Profiler'",
        Kind.MENU,
        "Run 'Main.java' with Coverage",
      ),
      Row("Run", "", "Stop Background Processes…", Kind.ITEM, "Stop", "StopBackgroundProcesses"),
      Row(
        "Run",
        "Debugging Actions",
        "Compile and Reload Modified Files",
        Kind.ITEM,
        "",
        "XDebugger.Hotswap.Modified.Files",
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Step Over",
        Kind.ITEM,
        "Compile and Reload Modified Files",
        "StepOver",
        On.STEP_OVER,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Force Step Over",
        Kind.ITEM,
        "Throw Exception",
        "ForceStepOver",
        On.PAUSED,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Step Into",
        Kind.ITEM,
        "Force Step Over",
        "StepInto",
        On.PAUSED,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Force Step Into",
        Kind.ITEM,
        "Step Into",
        "ForceStepInto",
        On.FORCE_STEP_INTO,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Smart Step Into",
        Kind.ITEM,
        "Force Step Into",
        SMART_STEP_INTO,
        On.SMART_STEP_INTO,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Step Out",
        Kind.ITEM,
        "Smart Step Into",
        "StepOut",
        On.STEP_OUT,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Run to Cursor",
        Kind.ITEM,
        "Step Out",
        "RunToCursor",
        On.RUN_TO_CURSOR,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Force Run to Cursor",
        Kind.ITEM,
        "Run to Cursor",
        "ForceRunToCursor",
        On.RUN_TO_CURSOR,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Reset Frame",
        Kind.ITEM,
        "Force Run to Cursor",
        "Debugger.PopFrame",
        On.RESET_FRAME,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Resume Program",
        Kind.ITEM,
        "Reset Frame",
        "Resume",
        On.PAUSED,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Evaluate Expression…",
        Kind.ITEM,
        "Resume Program",
        "EvaluateExpression",
        On.PAUSED,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Show Execution Point",
        Kind.ITEM,
        "Evaluate Expression…",
        "ShowExecutionPoint",
        On.PAUSED,
      ),
      Row(
        "Run",
        "Debugging Actions",
        "Get Thread Dump",
        Kind.ITEM,
        "Show Execution Point",
        "DumpThreads",
      ),
      Row(
        "Run",
        "Toggle Breakpoint",
        "Line Breakpoint",
        Kind.ITEM,
        "",
        "ToggleLineBreakpoint",
        On.LINE_BREAKPOINT,
      ),
      Row(
        "Run",
        "Toggle Breakpoint",
        "Temporary Line Breakpoint",
        Kind.ITEM,
        "Line Breakpoint",
        "ToggleTemporaryLineBreakpoint",
        On.EDITOR,
      ),
      Row(
        "Run",
        "Toggle Breakpoint",
        "Toggle Breakpoint Enabled",
        Kind.ITEM,
        "Temporary Line Breakpoint",
        "ToggleBreakpointEnabled",
      ),
      Row(
        "Run",
        "",
        "View Breakpoints…",
        Kind.ITEM,
        "Toggle Breakpoint",
        "ViewBreakpoints",
        On.PROJECT,
      ),
      Row("Run", "", "Import Tests from File…", Kind.ITEM, "Test History", "ImportTestsFromFile"),
      Row(
        "Tools",
        "",
        "Create Command Line Launcher…",
        Kind.ITEM,
        "Generate Javadoc…",
        "CreateLauncherScript",
      ),
      Row("Tools", "", "Internal Actions", Kind.MENU, "Services"),
      Row(
        "Tools",
        "",
        "Show Plugin Loading State",
        Kind.ITEM,
        "XML Actions",
        "ShowPluginLoadingState",
      ),
      Row(
        "Tools",
        "",
        "Ask Agent with Context",
        Kind.ITEM,
        "Show Plugin Loading State",
        "AgentPrompt.OpenGlobalPalette",
      ),
      Row(
        "Tools",
        "",
        "Ask Agent Depending on Context",
        Kind.ITEM,
        "Ask Agent with Context",
        "AgentPrompt.OpenGlobalPaletteAutoSelect",
      ),
      Row("Tools", "Qodana", "Log in to Qodana…", Kind.ITEM, "Add Qodana to CI Pipeline"),
      Row("", "", WINDOW, Kind.MENU, "VCS"),
      Row("Window", "", "Editor Tabs", Kind.MENU, ""),
      Row("Window", "Editor Tabs", "Select Next Tab", Kind.ITEM, "", "NextTab", On.NEXT_TAB),
      Row(
        "Window",
        "Editor Tabs",
        "Select Previous Tab",
        Kind.ITEM,
        "Select Next Tab",
        "PreviousTab",
        On.NEXT_TAB,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Pin Tab",
        Kind.ITEM,
        "Select Previous Tab",
        "PinActiveEditorTab",
        On.PIN_TAB,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Keep Tab Open",
        Kind.ITEM,
        "Pin Tab",
        "KeepTabOpen",
        On.KEEP_TAB_OPEN,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Show Hidden Tabs",
        Kind.ITEM,
        "Keep Tab Open",
        "TabList",
        On.HIDDEN_TABS,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Close Tab",
        Kind.ITEM,
        "Show Hidden Tabs",
        "CloseContent",
        On.CLOSE_TAB,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Close Other Tabs",
        Kind.ITEM,
        "Close Tab",
        "CloseAllEditorsButActive",
        On.CLOSE_OTHER_TABS,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Close All Tabs",
        Kind.ITEM,
        "Close Other Tabs",
        "CloseAllEditors",
        On.CLOSE_ALL_TABS,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Close All but Pinned",
        Kind.ITEM,
        "Close All Tabs",
        "CloseAllUnpinnedEditors",
        On.CLOSE_ALL_TABS,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Close Tabs to the Left",
        Kind.ITEM,
        "Close All but Pinned",
        "CloseAllToTheLeft",
        On.CLOSE_LEFT_TABS,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Close Tabs to the Right",
        Kind.ITEM,
        "Close Tabs to the Left",
        "CloseAllToTheRight",
        On.CLOSE_RIGHT_TABS,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Close All Read-Only",
        Kind.ITEM,
        "Close Tabs to the Right",
        "CloseAllReadonly",
        On.CLOSE_READ_ONLY_TABS,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Reopen Closed Tab",
        Kind.ITEM,
        "Close All Read-Only",
        "ReopenClosedTab",
        On.CLOSED_TAB,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Split Right",
        Kind.ITEM,
        "Reopen Closed Tab",
        "SplitVertically",
        On.SPLIT,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Split and Move Right",
        Kind.ITEM,
        "Split Right",
        "MoveTabRight",
        On.SPLIT_AND_MOVE,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Split Down",
        Kind.ITEM,
        "Split and Move Right",
        "SplitHorizontally",
        On.SPLIT,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Split and Move Down",
        Kind.ITEM,
        "Split Down",
        "MoveTabDown",
        On.SPLIT_AND_MOVE,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Stretch Editor to Top",
        Kind.ITEM,
        "Split and Move Down",
        "StretchSplitToTop",
        On.STRETCH_TOP,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Stretch Editor to Left",
        Kind.ITEM,
        "Stretch Editor to Top",
        "StretchSplitToLeft",
        On.STRETCH_LEFT,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Stretch Editor to Bottom",
        Kind.ITEM,
        "Stretch Editor to Left",
        "StretchSplitToBottom",
        On.STRETCH_BOTTOM,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Stretch Editor to Right",
        Kind.ITEM,
        "Stretch Editor to Bottom",
        "StretchSplitToRight",
        On.STRETCH_RIGHT,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Change Splitter Orientation",
        Kind.ITEM,
        "Stretch Editor to Right",
        "ChangeSplitOrientation",
        On.IN_SPLITTER,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Maximize Editor/Normalize Splits",
        Kind.ITEM,
        "Change Splitter Orientation",
        "MaximizeEditorInSplit",
        On.IN_SPLITTER,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Unsplit",
        Kind.ITEM,
        "Maximize Editor/Normalize Splits",
        "Unsplit",
        On.IN_SPLITTER,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Unsplit All",
        Kind.ITEM,
        "Unsplit",
        "UnsplitAll",
        On.IN_SPLITTER,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Go to Next Splitter",
        Kind.ITEM,
        "Unsplit All",
        "NextSplitter",
        On.IN_SPLITTER,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Go to Previous Splitter",
        Kind.ITEM,
        "Go to Next Splitter",
        "PrevSplitter",
        On.IN_SPLITTER,
      ),
      Row(
        "Window",
        "Editor Tabs",
        "Configure Editor Tabs…",
        Kind.ITEM,
        "Go to Previous Splitter",
        ClientSession.CONFIGURE_EDITOR_TABS,
        On.ALWAYS,
      ),
      Row("Help", "", "Find Action…", Kind.ITEM, "", "GotoAction", On.SEARCH),
      Row("Help", "", "Help", Kind.ITEM, "Find Action…", "HelpTopics"),
      Row(
        "Help",
        "",
        "What's New in IntelliJ IDEA",
        Kind.ITEM,
        "Learn IDE Features",
        "WhatsNewAction",
      ),
      Row(
        "Help",
        "",
        "Getting Started",
        Kind.ITEM,
        "What's New in IntelliJ IDEA",
        "OnlineDocAction",
      ),
      Row("Help", "", "IntelliJ IDEA on YouTube", Kind.ITEM, "Getting Started", "Help.JetBrainsTV"),
      Row(
        "Help",
        "",
        "Keyboard Shortcuts PDF",
        Kind.ITEM,
        "IntelliJ IDEA on YouTube",
        "Help.KeymapReference",
      ),
      Row("Help", "", "Submit a Bug Report…", Kind.ITEM, "Keyboard Shortcuts PDF", "ReportProblem"),
      Row("Help", "", "Submit Feedback…", Kind.ITEM, "Submit a Bug Report…", "SendFeedback"),
      Row("Help", "", "Show Log in Finder", Kind.ITEM, "Open Log in Editor", "ShowLog"),
      Row(
        "Help",
        "",
        "Collect Host and Client Logs",
        Kind.ITEM,
        "Show Log in Finder",
        "CollectZippedLogs",
      ),
      Row(
        "Help",
        "Diagnostic Tools",
        "Collect Troubleshooting Information",
        Kind.ITEM,
        "Special Files and Folders…",
        "CollectTroubleshootingInformation",
      ),
      Row(
        "Help",
        "Diagnostic Tools",
        "Choose Trace Scenarios",
        Kind.ITEM,
        "Kotlin CRI Diagnostics",
        "LogTraceScenarios",
      ),
      Row(
        "Help",
        "Diagnostic Tools",
        "Show Patch Engine Diagnostics",
        Kind.ITEM,
        "Choose Trace Scenarios",
        "ShowPatchEngineDiagnosticDialog",
      ),
      Row(
        "Help",
        "",
        "Delete Leftover IDE Directories…",
        Kind.ITEM,
        "Edit Custom VM Options…",
        "DeleteOldAppDirs",
      ),
      Row("Help", "", "Register…", Kind.ITEM, "Delete Leftover IDE Directories…", "Register"),
    ) +
      levels(IdeateBundle.message("group.ExpandToLevel.text"), "ExpandToLevel") +
      levels(IdeateBundle.message("group.ExpandAllToLevel.text"), "ExpandAllToLevel")

  const val FOLDING_GROUP = "FoldingGroup"

  /** The rows of Folding that come after a line, as in `FoldingGroup` (LangActions.xml). */
  private val FOLDING_GROUPS =
    setOf("CollapseRegion", "ExpandCollapseToggleAction").let { ids ->
      ROWS.filter { it.actionId in ids }.map { it.label } +
        IdeateBundle.message("group.ExpandToLevel.text")
    }

  /**
   * [menu], the Folding submenu of the editor's context menu, with the rows the main menu's has;
   * [run] runs a chosen one by its id.
   */
  fun withFoldingRows(menu: SubMenu, run: (actionId: String) -> Unit): SubMenu {
    val parents = setOf(menu.label) + menu.entries.filterIsInstance<SubMenu>().map { it.label }
    val rows = ROWS.filter { it.menu == "Code" && it.parent in parents }
    val code =
      merge(listOf(SubMenu("Code", listOf(menu))), rows) { row ->
          val actionId = checkNotNull(row.actionId) { row.label }
          MenuItem(row.label, ActionMenus.shortcutText(actionId)) { run(actionId) }
        }
        .single()
    return withFoldingLines(code.entries.single() as SubMenu)
  }

  /** [menu] with the lines of `FoldingGroup` where Folding misses them. */
  fun withFoldingLines(menu: SubMenu): SubMenu =
    if (menu.id != FOLDING_GROUP) menu
    else
      menu.copy(
        entries =
          menu.entries.flatMapIndexed { index, entry ->
            val isAfterLine = index == 0 || menu.entries[index - 1] == MenuSeparator
            if (labelOf(entry) in FOLDING_GROUPS && !isAfterLine) listOf(MenuSeparator, entry)
            else listOf(entry)
          },
      )

  /** `1` to `5` in a submenu of Folding (`ExpandToLevel1Action` and the like). */
  private fun levels(parent: String, actionId: String) =
    (1..5).map { level ->
      val after = if (level == 1) "" else "${level - 1}"
      Row("Code", parent, "$level", Kind.ITEM, after, "$actionId$level", On.EDITOR)
    }

  /** [menus] with [rows] in View | Tool Windows, which only the screen knows. */
  fun withToolWindows(menus: List<MenuEntry>, rows: List<MenuEntry>): List<MenuEntry> =
    if (rows.isEmpty()) menus
    else
      menus.map { menu ->
        if (menu !is SubMenu || menu.label != "View") menu
        else
          menu.copy(
            entries =
              menu.entries.map {
                if (it is SubMenu && it.label == TOOL_WINDOWS)
                  it.copy(entries = rows, enabled = true)
                else it
              },
          )
      }

  /**
   * [menus] with each of [rows] put in place, disabled unless [liveItem] has an item for it (which
   * also replaces an item with its label that is there already): after its [Row.after] label under
   * its parent; when that label isn't there, after the previous row of the table (when it went
   * under the same parent), else at the end. A row whose parent isn't there, or whose label is
   * there already (e.g. Ideate's own Search Everywhere items), is skipped.
   */
  fun merge(
    menus: List<SubMenu>,
    rows: List<Row> = ROWS,
    liveItem: (Row) -> MenuItem? = { null },
  ): List<SubMenu> {
    fun insert(entries: List<MenuEntry>, row: Row, previousLabel: String?) =
      insert(entries, row, previousLabel, liveItem(row))
    var result = menus
    var previous: Row? = null
    for (row in rows) {
      val previousLabel = previous?.takeIf { it.menu == row.menu && it.parent == row.parent }?.label
      previous = row
      result =
        if (row.menu.isEmpty()) insert(result, row, previousLabel).filterIsInstance<SubMenu>()
        else
          result.map { menu ->
            when {
              menu.label != row.menu -> menu
              row.parent.isEmpty() -> menu.filled(insert(menu.entries, row, previousLabel))
              else -> menu.withParent(row.parent) { insert(it, row, previousLabel) }
            }
          }
    }
    return result
  }

  private fun insert(
    entries: List<MenuEntry>,
    row: Row,
    previousLabel: String?,
    liveItem: MenuItem?,
  ): List<MenuEntry> {
    fun indexAfter(label: String?): Int? =
      label
        ?.let { wanted -> entries.indexOfFirst { labelOf(it) == wanted } }
        ?.takeIf { it >= 0 }
        ?.plus(1)
    // By its id too: some labels change.
    fun isRow(entry: MenuEntry) =
      labelOf(entry) == row.label ||
        entry is MenuItem && entry.id != null && entry.id == liveItem?.id
    if (entries.any(::isRow))
      return if (liveItem == null) entries
      else entries.map { if (it is MenuItem && isRow(it)) liveItem else it }
    val entry =
      when (row.kind) {
        Kind.ITEM -> liveItem ?: MenuItem(row.label, enabled = false)
        Kind.MENU -> SubMenu(row.label, emptyList(), enabled = false)
      }
    val at =
      if (row.after.isEmpty()) 0
      else
        indexAfter(row.after)
          ?: indexAfter(previousLabel)
          // The menu bar's own: "VCS" is called "Git" in a Git project, and Help is always last.
          ?: entries.indexOfFirst { row.menu.isEmpty() && labelOf(it) == "Help" }.takeIf { it >= 0 }
          ?: entries.size
    return entries.take(at) + entry + entries.drop(at)
  }

  /** With the submenus called [parent], at any depth, filled by [fill]. */
  private fun SubMenu.withParent(
    parent: String,
    fill: (List<MenuEntry>) -> List<MenuEntry>,
  ): SubMenu =
    copy(
      entries =
        entries.map { entry ->
          when {
            entry !is SubMenu -> entry
            entry.label == parent -> entry.filled(fill(entry.entries))
            else -> entry.withParent(parent, fill)
          }
        },
    )

  /** With [entries]; one of our own had none before and was greyed. */
  private fun SubMenu.filled(entries: List<MenuEntry>) =
    copy(entries = entries, enabled = enabled || this.entries.isEmpty())

  private fun labelOf(entry: MenuEntry): String? =
    when (entry) {
      is MenuItem -> entry.label
      is SubMenu -> entry.label
      else -> null
    }
}
