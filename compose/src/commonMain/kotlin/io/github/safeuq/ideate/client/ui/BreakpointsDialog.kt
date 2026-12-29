package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.BreakpointRow
import io.github.safeuq.ideate.client.session.BreakpointSettings
import io.github.safeuq.ideate.client.session.BreakpointType
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.ExpressionField
import io.github.safeuq.ideate.client.session.MasterBreakpoint
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.ProjectBreakpoint
import io.github.safeuq.ideate.client.session.ProjectBreakpoints
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.RowInsets
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.DialogFrame
import io.github.safeuq.ideate.client.ui.component.FieldLook
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.RadioButtonRow
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.component.fieldFrame
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogStyle
import io.github.safeuq.ideate.client.ui.dialog.DialogWrapper
import io.github.safeuq.ideate.client.ui.dialog.InputDialog
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.popup.textWithComment
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.withLargerText

/** What the Breakpoints dialog asks for. */
internal class BreakpointsDialogActions(
  val enable: (key: String, on: Boolean) -> Unit,
  val save: (key: String, BreakpointSettings, MasterBreakpoint?) -> Unit,
  /** Adds a breakpoint of the type; the new one's key comes once the user gave its details. */
  val add: (typeId: String, onAdded: (key: String) -> Unit) -> Unit,
  val move: (keys: List<String>, group: String?) -> Unit,
  val setDefaultGroup: (String?) -> Unit,
  val describe: (key: String, String) -> Unit,
  val remove: (keys: List<String>) -> Unit,
  val groupByFile: (Boolean) -> Unit,
  /** Shows the breakpoint's line in the editor. */
  val show: (ProjectBreakpoint) -> Unit,
  val close: () -> Unit,
)

@Composable
internal fun BreakpointsDialog(state: SessionState, session: ClientSession, keys: WindowKeys) {
  val actions =
    remember(session) {
      BreakpointsDialogActions(
        enable = session::setBreakpointEnabled,
        save = { key, settings, master ->
          session.saveBreakpoint(key, settings)
          session.setMasterBreakpoint(key, master)
        },
        add = session::addBreakpoint,
        move = session::moveBreakpoints,
        setDefaultGroup = session::setDefaultBreakpointGroup,
        describe = session::describeBreakpoint,
        remove = session::removeBreakpoints,
        groupByFile = session::groupBreakpointsByFile,
        show = { session.open(it.fields.path, it.fields.line, 0) },
        close = session::closeBreakpointsDialog,
      )
    }
  val places = LocalWindowBounds.current
  val project = state.project.projectId
  val bounds = remember { project?.let { places?.dialog(it, DIMENSION_KEY) } }
  val window =
    DialogFrame(
      // Measured in JetBrains Client 263.7307, as the size below.
      minimum = DpSize(461.dp, 476.dp),
      bounds,
      onClosed = { if (project != null) places?.saveDialog(project, DIMENSION_KEY, it) },
      toFront = state.breakpoints.breakpointsDialog.asked,
      keys,
    )
  BreakpointsDialog(state, actions, session::filePreview, window) { breakpoint, field, onEnter ->
    val editorActions = remember(session, onEnter) { expressionActions(session, onEnter) }
    val editor = expressionDocument(breakpoint.key, field, editorActions)
    expressionField(
      editor,
      state,
      editorActions,
      { session.recentExpressions(field) },
      session::replaceExpression,
    )
  }
}

/**
 * All breakpoints of the project (`BreakpointsDialog`): the tree on the left, the selected one's
 * fields on the right. They are saved when another row is selected and when the dialog closes.
 */
@Composable
internal fun BreakpointsDialog(
  state: SessionState,
  actions: BreakpointsDialogActions,
  /** The file at a path that has no tab; null when it can't be read. */
  filePreview: suspend (path: String) -> EditorFile?,
  window: DialogFrame? = null,
  /** The editor of a field on a document of the backend's; null: a plain field. */
  expressionEditor:
    @Composable
    (ProjectBreakpoint, ExpressionField, onEnter: () -> Unit) -> BreakpointFieldEditor?,
) {
  val dialog = state.breakpoints.breakpointsDialog
  val rows =
    remember(
      state.breakpoints.projectBreakpoints,
      state.breakpoints.breakpointTypes,
      dialog.groupByFile,
    ) {
      ProjectBreakpoints.rows(
        state.breakpoints.projectBreakpoints.values,
        state.breakpoints.breakpointTypes,
        dialog.groupByFile,
      ) {
        fileIconPath(state, it)
      }
    }
  var selected by remember {
    mutableStateOf(dialog.initial ?: rows.firstOrNull { it.breakpoint != null }?.key)
  }
  var collapsed by remember { mutableStateOf(emptySet<String>()) }
  // Where the selection was: the row there now gets it when the selected one goes.
  var place by remember { mutableStateOf(0) }
  val index = rows.indexOfFirst { it.key == selected }
  LaunchedEffect(rows, selected) {
    if (index >= 0) place = index
    else selected = rows.getOrNull(place.coerceAtMost(rows.lastIndex))?.key
  }
  val row = rows.getOrNull(index)
  var question by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }

  // The fields as last edited, of the breakpoint that shows.
  val edited = remember { arrayOfNulls<EditedBreakpoint>(1) }
  fun save() {
    edited[0]?.let { actions.save(it.key, it.settings, it.master) }
    edited[0] = null
  }
  fun select(key: String) {
    if (key == selected) return
    save()
    selected = key
  }
  // Asked for again, on another breakpoint (`BreakpointsDialogFactory.selectInDialogShowing`).
  LaunchedEffect(dialog.asked) { dialog.initial?.let(::select) }
  // The one just added gets the selection once it is in the tree.
  var added by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(rows, added) {
    if (rows.any { it.key == added }) {
      added?.let(::select)
      added = null
    }
  }
  fun close() {
    save()
    actions.close()
  }
  fun remove() {
    // Nothing to save in what goes.
    edited[0] = null
    row?.let { actions.remove(it.keys) }
  }
  val removable =
    row?.keys.orEmpty().any { state.breakpoints.projectBreakpoints[it]?.isDefault == false }

  DialogWrapper(
    IdeateBundle.message("breakpoints.dialog.title"),
    // shortcut: no Help button, as Ideate's other dialogs; add it once they open web pages.
    listOf(DialogAction(IdeateBundle.message("breakpoint.editor.done")) { close() }),
    onCancel = { close() },
    width = 929.dp,
    maxHeight = 613.dp,
    contentPadding = PaddingValues(horizontal = 12.dp),
    scrollable = false,
    style = DialogStyle.NO_STYLE,
    ownWindow = window,
  ) {
    val isFramed = window != null && LocalPopupHost.current.framesPopups
    BoxWithConstraints(
      if (isFramed) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(526.dp),
    ) {
      // One above the other where they don't fit side by side, as on a phone.
      val stacked = maxWidth < 640.dp
      var proportion by remember { mutableFloatStateOf(0.3f) }
      SplitPane(
        stacked,
        proportion,
        { proportion = it },
        gap = 7.dp,
        gapColor = Color.Unspecified,
        first = {
          Column(Modifier.fillMaxSize()) {
            Row(Modifier.height(24.dp).padding(horizontal = 2.dp), Arrangement.spacedBy(4.dp)) {
              AddBreakpoint(
                state.breakpoints.breakpointTypes,
                Modifier.align(Alignment.CenterVertically),
              ) {
                save()
                actions.add(it.id) { key -> added = key }
              }
              IconButton(
                "expui/general/remove.svg",
                IdeateBundle.message("breakpoints.dialog.remove"),
                { remove() },
                Modifier.align(Alignment.CenterVertically),
                enabled = removable,
              )
              IconButton(
                "expui/actions/groupByFile.svg",
                IdeateBundle.message("breakpoints.dialog.group.by.file"),
                { actions.groupByFile(!dialog.groupByFile) },
                Modifier.align(Alignment.CenterVertically),
                selected = dialog.groupByFile,
              )
            }
            BreakpointTree(
              rows,
              state.breakpoints.defaultBreakpointGroup,
              selected,
              collapsed,
              onCollapse = { collapsed = it },
              onSelect = { select(it.key) },
              onCheck = { checked ->
                checked.keys.forEach { actions.enable(it, !checked.checked) }
              },
              onShow = { it.breakpoint?.takeIf { each -> each.onLine }?.let(actions.show) },
              onEnter = {
                it.breakpoint
                  ?.takeIf { each -> each.onLine }
                  ?.let { each ->
                    close()
                    actions.show(each)
                  }
              },
              menu = { breakpointMenu(it, state, actions) { shown -> question = shown } },
              Modifier.fillMaxSize().border(1.dp, Islands.borders).onPreviewKeyEvent { event ->
                val deletes = event.isDelete() && removable
                if (deletes && event.type == KeyEventType.KeyDown) remove()
                deletes
              },
            )
          }
        },
        second = {
          val breakpoint = row?.breakpoint
          if (breakpoint == null)
            Box(Modifier.fillMaxSize(), Alignment.Center) {
              BasicText(
                IdeateBundle.message("breakpoints.dialog.empty"),
                style = LocalClientFonts.current.label(Islands.textSecondary),
              )
            }
          else
            key(breakpoint.key) {
              BreakpointFields(
                breakpoint,
                state.breakpoints.breakpointTypes.firstOrNull { it.id == breakpoint.fields.typeId },
                onEnabled = { actions.enable(breakpoint.key, it) },
                onChange = { settings, master ->
                  edited[0] = EditedBreakpoint(breakpoint.key, settings, master)
                },
                master = state.breakpoints.masterBreakpoints[breakpoint.key],
                others =
                  remember(state.breakpoints.projectBreakpoints) {
                    (state.breakpoints.projectBreakpoints - breakpoint.key)
                      .values
                      .sortedWith(ProjectBreakpoints.masterOrder)
                  },
                types = state.breakpoints.breakpointTypes,
                source = { SourcePreview(breakpoint, state, filePreview, it) },
                expressionEditor = { expressionEditor(breakpoint, it) { close() } },
              )
            }
        },
      )
      // Over this dialog, in its window.
      question?.invoke()
    }
  }
  // The window can go with the dialog open: another project's tab, or the project closes. Last
  // here,
  // so that it runs before the fields let go of their documents.
  DisposableEffect(Unit) { onDispose { save() } }
}

/** `BreakpointsDialog.getDimensionServiceKey`. */
private const val DIMENSION_KEY = "BreakpointsDialog"

/** The fields of the breakpoint [key] as last edited. */
private class EditedBreakpoint(
  val key: String,
  val settings: BreakpointSettings,
  val master: MasterBreakpoint?,
)

/** The Add button and its list of types (`BreakpointsDialog`'s `AddXBreakpointAction`s). */
@Composable
private fun AddBreakpoint(
  types: List<BreakpointType>,
  modifier: Modifier,
  onAdd: (BreakpointType) -> Unit,
) {
  var open by remember { mutableStateOf(false) }
  val addable = types.filter { it.canAdd }
  Box(modifier) {
    IconButton(
      "expui/general/add.svg",
      IdeateBundle.message("breakpoints.dialog.add"),
      { open = true },
      enabled = addable.isNotEmpty(),
    )
    if (open) {
      val list = remember {
        val rows = addable.mapIndexed { place, type ->
          // `ActionSelectionAid.NUMBERING` has a number for the first nine.
          PopupRow(type.enabledIcon, type.title, number = "${place + 1}".takeIf { place < 9 })
        }
        PopupList(rows, listPopup = true)
      }
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { open = false }) {
        ClientListPopupView(
          list,
          onChoose = { row ->
            open = false
            onAdd(addable[list.rows.indexOf(row)])
          },
          onCancel = { open = false },
        )
      }
    }
  }
}

/** The menu of the tree's [row]; [ask] shows a dialog over this one, or none. */
private fun breakpointMenu(
  row: BreakpointRow,
  state: SessionState,
  actions: BreakpointsDialogActions,
  ask: ((@Composable () -> Unit)?) -> Unit,
): List<MenuEntry> {
  fun moveTo(group: String?, label: String) =
    MenuItem(label, onClick = { actions.move(row.keys, group) })
  val groups =
    state.breakpoints.projectBreakpoints.values.mapNotNull { it.group }.distinct().sorted()
  val move =
    listOf(moveTo(null, IdeateBundle.message("breakpoints.dialog.no.group"))) +
      groups.map { moveTo(it, it) } +
      MenuSeparator +
      MenuItem(
        IdeateBundle.message("breakpoints.dialog.create.new.group"),
        onClick = {
          ask {
            InputDialog(
              IdeateBundle.message("breakpoints.dialog.new.group"),
              IdeateBundle.message("breakpoints.dialog.new.group.name"),
              onCancel = { ask(null) },
              onEntered = {
                ask(null)
                actions.move(row.keys, it)
              },
            )
          }
        },
      )
  val isDefault = row.group != null && row.group == state.breakpoints.defaultBreakpointGroup
  val breakpoint = row.breakpoint
  return listOfNotNull(
    SubMenu(IdeateBundle.message("breakpoints.dialog.move.to.group"), move),
    row.group?.let { group ->
      MenuItem(
        if (isDefault) IdeateBundle.message("breakpoints.dialog.unset.as.default")
        else IdeateBundle.message("breakpoints.dialog.set.as.default"),
        onClick = { actions.setDefaultGroup(group.takeIf { !isDefault }) },
      )
    },
    breakpoint?.let {
      MenuItem(
        IdeateBundle.message("breakpoints.dialog.edit.description"),
        onClick = {
          ask {
            InputDialog(
              IdeateBundle.message("breakpoints.dialog.edit.description"),
              "",
              onCancel = { ask(null) },
              onEntered = {
                ask(null)
                actions.describe(breakpoint.key, it)
              },
              initial = breakpoint.description.orEmpty(),
              emptyAllowed = true,
            )
          }
        },
      )
    },
  )
}

/**
 * The breakpoint's line in its file (`DetailViewImpl.navigateInPreviewEditor`): the open tab's
 * text, else [filePreview]'s.
 */
@Composable
private fun SourcePreview(
  breakpoint: ProjectBreakpoint,
  state: SessionState,
  filePreview: suspend (path: String) -> EditorFile?,
  modifier: Modifier,
) {
  val scheme = state.scheme ?: return
  val path = breakpoint.fields.path
  val open = state.editors.firstOrNull { it.path == path }
  var unavailable by remember(path) { mutableStateOf(false) }
  val read by
    produceState<EditorFile?>(null, path, open == null) {
      if (open != null || !breakpoint.onLine) return@produceState
      value = filePreview(path)
      unavailable = value == null
    }
  val file = open ?: read
  if (file == null) {
    if (unavailable) UnavailableFile(modifier.border(1.dp, Islands.borders))
    return
  }
  val caret = remember(file.text) { offsetOfLine(file.text, breakpoint.fields.line) } ?: return
  EditorView(
    file.copy(
      path = "breakpoint-preview:${file.path}",
      caret = caret,
      selectionStart = caret,
      selectionEnd = caret,
      // EditorView centres the caret's line when this changes; 0 means "don't scroll".
      caretToShow = caret + 1,
      caretFromTop = null,
      editable = false,
      // As the client's: the analysis' colours and underlines, but none of its marks beside the
      // text.
      highlights =
        remember(file.highlights) { file.highlights.map { it.copy(errorStripeColor = null) } },
      gutterIcons = emptyList(),
      stickyRanges = emptyList(),
      changeMarkers = emptyList(),
    ),
    scheme,
    EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {}),
    modifier.testTag("breakpointSource").border(1.dp, Islands.borders).padding(1.dp),
    kind = EditorKind.PREVIEW,
    breakpoints = state.breakpoints.breakpoints.values.filter { it.path == file.path },
  )
}

/** Where line [line] (from 0) of [text] starts; null when it has fewer lines. */
internal fun offsetOfLine(text: String, line: Int): Int? {
  var start = 0
  repeat(line) {
    val end = text.indexOf('\n', start)
    if (end < 0) return null
    start = end + 1
  }
  return start
}

@Composable
private fun BreakpointTree(
  rows: List<BreakpointRow>,
  defaultGroup: String?,
  selected: String?,
  collapsed: Set<String>,
  onCollapse: (Set<String>) -> Unit,
  onSelect: (BreakpointRow) -> Unit,
  onCheck: (BreakpointRow) -> Unit,
  onShow: (BreakpointRow) -> Unit,
  onEnter: (BreakpointRow) -> Unit,
  menu: (BreakpointRow) -> List<MenuEntry>,
  modifier: Modifier,
) {
  var menuRow by remember { mutableStateOf<String?>(null) }
  // The tree is the dialog's first control (`BreakpointsDialog.getPreferredFocusedComponent`).
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  // A row keeps its number while others come and go.
  val numbers = remember { mutableMapOf<String, Int>() }
  fun number(key: String) = numbers.getOrPut(key) { numbers.size }
  val byNumber = rows.associateBy { number(it.key) }
  val parents = rows.mapNotNull { it.parent }.toSet()
  val nodes = rows.mapIndexed { place, row ->
    val description = row.breakpoint?.description?.let { TextFragment(" ($it)", ITALIC, null) }
    TreeNode(
      number(row.key),
      row.parent?.let(::number),
      listOfNotNull(
        TextFragment(
          row.name,
          if (row.group != null && row.group == defaultGroup) BOLD else 0,
          null,
          secondary = row.breakpoint?.fields?.enabled == false,
        ),
        description,
      ),
      listOfNotNull(row.icon),
      hasChildren = row.key in parents,
      isDirectory = false,
      path = null,
      sortKey = place,
      checked = row.checked,
    )
  }
  ProjectTreeView(
    ProjectTree(
      nodes.associateBy { it.id },
      (parents - collapsed).map(::number).toSet(),
      selected?.let(::number),
    ),
    onToggle = { node ->
      byNumber[node.id]?.key?.let {
        onCollapse(if (it in collapsed) collapsed - it else collapsed + it)
      }
    },
    onSelect = { node -> byNumber[node.id]?.let(onSelect) },
    onOpen = { node -> byNumber[node.id]?.let(onEnter) },
    modifier = modifier.focusRequester(focus),
    onMenu = { node -> menuRow = node?.let { byNumber[it.id]?.key } },
    menuEntries = { rows.firstOrNull { it.key == menuRow }?.let(menu).orEmpty() },
    onCheck = { node -> byNumber[node.id]?.let(onCheck) },
    onDoubleClick = { node -> byNumber[node.id]?.let(onShow) },
    speedSearch = remember { TreeSpeedSearch() },
  )
}

/**
 * The fields of a breakpoint, all of them (`XLightBreakpointPropertiesPanel` with
 * `showAllOptions`); those its type doesn't have are left out.
 *
 * shortcut: fields only the type itself knows, e.g. an exception's Caught and Uncaught, are
 * missing: its plugin draws them in the client, and the backend sends nothing about them.
 */
@Composable
private fun BreakpointFields(
  breakpoint: ProjectBreakpoint,
  type: BreakpointType?,
  onEnabled: (Boolean) -> Unit,
  onChange: (BreakpointSettings, MasterBreakpoint?) -> Unit,
  master: MasterBreakpoint?,
  /** The other breakpoints, which this one can wait for. */
  others: List<ProjectBreakpoint>,
  types: List<BreakpointType>,
  source: @Composable (Modifier) -> Unit,
  expressionEditor: @Composable (ExpressionField) -> BreakpointFieldEditor?,
) {
  val fields = breakpoint.fields
  var edited by remember {
    mutableStateOf(
      // An empty expression's box is off here, unlike in the balloon.
      Breakpoints.settingsOf(fields)
        .copy(
          conditionEnabled = fields.condition != null && fields.conditionEnabled,
          logExpressionEnabled = fields.logExpression != null && fields.logExpressionEnabled,
        ),
    )
  }
  val actions = type == null || "ACTIONS" in type.panels
  val condition = if (breakpoint.expressions) expressionEditor(ExpressionField.CONDITION) else null
  val log = if (breakpoint.expressions && actions) expressionEditor(ExpressionField.LOG) else null
  val settings =
    edited.copy(
      // Sent at once, also from the tree.
      enabled = fields.enabled,
      condition = condition?.text ?: edited.condition,
      logExpression = log?.text ?: edited.logExpression,
      conditionEditor = condition?.key,
      logExpressionEditor = log?.key,
    )
  // `init`'s choice, which the dependencies may bring only after the dialog opened.
  var waitsFor by remember(master) { mutableStateOf(master) }
  // Read here: a read inside the effect wouldn't run it again.
  val waiting = waitsFor
  SideEffect { onChange(settings, waiting) }
  // The panel's inset, and from row to row; the rows' heights are the client's.
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val height = maxHeight
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(5.dp, 5.dp, 5.dp),
      Arrangement.spacedBy(5.dp),
    ) {
      BasicText(
        "${breakpoint.shortText}, ${fields.generalDescription}",
        Modifier.height(17.dp),
        style = LocalClientFonts.current.label().copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      FieldRow(30) {
        CheckboxRow(
          IdeateBundle.message("breakpoint.editor.enabled"),
          fields.enabled,
          Modifier.align(Alignment.BottomStart),
          onCheckedChange = onEnabled,
        )
      }
      if (type == null || "SUSPEND_POLICY" in type.panels)
        FieldRow(39) {
          val place = Modifier.align(Alignment.BottomStart).padding(bottom = 5.dp)
          CheckboxRow(IdeateBundle.message("breakpoint.editor.suspend"), settings.suspend, place) {
            edited = edited.copy(suspend = it)
          }
          if (type?.suspendThread != false) {
            RadioButtonRow(
              IdeateBundle.message("breakpoint.editor.suspend.all"),
              !settings.suspendThread,
              place.padding(start = 95.dp),
              enabled = settings.suspend,
            ) {
              edited = edited.copy(suspendThread = false)
            }
            RadioButtonRow(
              IdeateBundle.message("breakpoint.editor.suspend.thread"),
              settings.suspendThread,
              place.padding(start = 149.dp),
              enabled = settings.suspend,
            ) {
              edited = edited.copy(suspendThread = true)
            }
          }
        }
      if (breakpoint.expressions)
        ExpressionFieldRow(
          IdeateBundle.message("breakpoint.editor.condition"),
          settings.conditionEnabled,
          settings.condition,
          condition,
          "conditionField",
          onChecked = { edited = edited.copy(conditionEnabled = it) },
          onText = { edited = edited.copy(condition = it) },
        )
      if (actions)
        FieldRow(29) {
          val place = Modifier.align(Alignment.BottomStart)
          BasicText(
            IdeateBundle.message("breakpoint.editor.log"),
            place.padding(bottom = 4.dp),
            style = LocalClientFonts.current.label(),
          )
          CheckboxRow(
            IdeateBundle.message("breakpoint.editor.log.message"),
            settings.logMessage,
            place.padding(start = 37.dp),
          ) {
            edited = edited.copy(logMessage = it)
          }
          CheckboxRow(
            IdeateBundle.message("breakpoint.editor.log.stack"),
            settings.logStack,
            place.padding(start = 230.dp),
          ) {
            edited = edited.copy(logStack = it)
          }
        }
      if (breakpoint.expressions && actions)
        ExpressionFieldRow(
          IdeateBundle.message("breakpoint.editor.log.expression"),
          settings.logExpressionEnabled,
          settings.logExpression,
          log,
          "logField",
          onChecked = { edited = edited.copy(logExpressionEnabled = it) },
          onText = { edited = edited.copy(logExpression = it) },
        )
      if (actions && type?.temporary != false)
        FieldRow(25) {
          CheckboxRow(
            IdeateBundle.message("breakpoint.editor.remove.once.hit"),
            settings.temporary,
          ) {
            edited = edited.copy(temporary = it)
          }
        }
      if (type == null || "DEPENDENCY" in type.panels)
        MasterBreakpointFields(waitsFor, others, types) { waitsFor = it }
      // What the fields leave of the panel, and enough for a few lines where they leave little.
      if (breakpoint.onLine)
        source(Modifier.fillMaxWidth().height(maxOf(height - FIELDS_HEIGHT.dp, 90.dp)))
    }
  }
}

/** `XMasterBreakpointPanel`: what the breakpoint waits for, and what happens after that. */
@Composable
private fun MasterBreakpointFields(
  master: MasterBreakpoint?,
  others: List<ProjectBreakpoint>,
  types: List<BreakpointType>,
  onChange: (MasterBreakpoint?) -> Unit,
) = Column {
  BasicText(
    IdeateBundle.message("breakpoints.dialog.master"),
    Modifier.padding(bottom = 5.dp).height(17.dp),
    style = LocalClientFonts.current.label(),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
  MasterBreakpointComboBox(others.firstOrNull { it.key == master?.key }, others, types) { chosen ->
    onChange(chosen?.let { MasterBreakpoint(it.key, master?.leaveEnabled == true) })
  }
  FieldRow(30) {
    val place = Modifier.align(Alignment.CenterStart)
    BasicText(
      IdeateBundle.message("breakpoints.dialog.after.hit"),
      place.padding(start = 10.dp),
      style =
        LocalClientFonts.current.label(if (master == null) Islands.textDisabled else Islands.text),
    )
    RadioButtonRow(
      IdeateBundle.message("breakpoints.dialog.disable.again"),
      master?.leaveEnabled != true,
      place.padding(start = 73.dp),
      enabled = master != null,
    ) {
      onChange(master?.copy(leaveEnabled = false))
    }
    RadioButtonRow(
      IdeateBundle.message("breakpoints.dialog.leave.enabled"),
      master?.leaveEnabled == true,
      place.padding(start = 193.dp),
      enabled = master != null,
    ) {
      onChange(master?.copy(leaveEnabled = true))
    }
  }
}

/**
 * `BreakpointChooser`'s combo box: `<None>`, then [others], drawn as in the dialog's tree
 * (`XBreakpointItem.setupGenericRenderer`): the disabled ones grey, the description in italics.
 */
@Composable
private fun MasterBreakpointComboBox(
  chosen: ProjectBreakpoint?,
  others: List<ProjectBreakpoint>,
  types: List<BreakpointType>,
  onChoose: (ProjectBreakpoint?) -> Unit,
) {
  val none = IdeateBundle.message("breakpoints.dialog.master.none")
  fun iconOf(breakpoint: ProjectBreakpoint) =
    ProjectBreakpoints.icon(
      breakpoint,
      types.firstOrNull { it.id == breakpoint.fields.typeId },
    )
  val icons = LocalIcons.current
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  var open by remember { mutableStateOf(false) }
  BoxWithConstraints(
    Modifier.fillMaxWidth().padding(start = 13.dp, top = 3.dp, end = 3.dp, bottom = 3.dp),
  ) {
    val width = maxWidth
    Row(
      Modifier.fillMaxWidth()
        .height(FieldLook.height.withLargerText())
        .fieldFrame(focused = open || focused)
        .padding(1.dp)
        .background(Islands.color("ComboBox.nonEditableBackground"), RoundedCornerShape(3.dp))
        .testTag("masterBreakpoint")
        .clickable(interaction, indication = null) { open = true }
        .padding(start = 8.dp, end = 5.dp),
      Arrangement.spacedBy(4.dp),
      Alignment.CenterVertically,
    ) {
      chosen?.let { icons.painter(iconOf(it)) }?.let { Image(it, null, Modifier.size(16.dp)) }
      BasicText(
        textWithComment(chosen?.displayText ?: none, chosen?.description),
        Modifier.weight(1f),
        style =
          LocalClientFonts.current.label(
            if (chosen?.fields?.enabled == false) Islands.textSecondary else Islands.text,
          ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      icons.painter("expui/general/chevronDown.svg")?.let { Image(it, null, Modifier.size(16.dp)) }
    }
    if (open) {
      val list = remember {
        val rows =
          // BreakpointChooser's renderer: the icon's middle at 14, the text at 32, "<None>" at 16.
          listOf(PopupRow(null, none, insets = RowInsets(left = 24))) +
            others.map {
              PopupRow(
                iconOf(it),
                it.displayText,
                insets = RowInsets(left = 14, iconGap = 10),
                grayed = !it.fields.enabled,
                comment = it.description,
              )
            }
        PopupList(rows, listPopup = true).also {
          it.selected = others.indexOfFirst { other -> other.key == chosen?.key } + 1
        }
      }
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { open = false }) {
        ClientListPopupView(
          list,
          onChoose = { row ->
            open = false
            onChoose(others.getOrNull(list.rows.indexOf(row) - 1))
          },
          onCancel = { open = false },
          width = width,
          maximumRows = 20,
          plainInset = 0.dp,
        )
      }
    }
  }
}

@Composable
private fun FieldRow(
  height: Int,
  content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) = Box(Modifier.fillMaxWidth().height(height.dp), content = content)

/** A check box, and under it the expression, which takes keys while the box is on. */
@Composable
private fun ExpressionFieldRow(
  label: String,
  checked: Boolean,
  text: String,
  editor: BreakpointFieldEditor?,
  tag: String,
  onChecked: (Boolean) -> Unit,
  onText: (String) -> Unit,
) {
  val focus = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  // `DebuggerUIUtil.focusEditorOnCheck`: only a click on the box moves the focus.
  var takesFocus by remember { mutableStateOf(false) }
  LaunchedEffect(checked) {
    if (checked && takesFocus) focus.requestFocus()
    takesFocus = false
  }
  Column {
    FieldRow(25) {
      CheckboxRow(label, checked) {
        takesFocus = it
        onChecked(it)
      }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(34.dp).padding(start = 31.dp, end = 3.dp)) {
      val width = maxWidth
      val field =
        Modifier.testTag(tag).focusRequester(focus).onFocusChanged { focused = it.hasFocus }
      Box(Modifier.padding(top = 3.dp)) {
        if (editor == null || !checked)
          TextField(text, onText, field.fillMaxWidth(), enabled = checked)
        else ExpressionComboBox(editor, focused, focus, field, onDone = {}, width = width)
      }
    }
  }
}

/** From the panel's top to the source under a line breakpoint's fields. */
private const val FIELDS_HEIGHT = 389

/** `SimpleTextAttributes.STYLE_BOLD`. */
internal const val BOLD = 1

/** `SimpleTextAttributes.STYLE_ITALIC`. */
private const val ITALIC = 2
