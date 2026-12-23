package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.BreakpointRow
import io.github.safeuq.ideate.client.session.BreakpointSettings
import io.github.safeuq.ideate.client.session.BreakpointType
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.ExpressionField
import io.github.safeuq.ideate.client.session.ProjectBreakpoint
import io.github.safeuq.ideate.client.session.ProjectBreakpoints
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.RadioButtonRow
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogStyle
import io.github.safeuq.ideate.client.ui.dialog.DialogWrapper
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/** What the Breakpoints dialog asks for. */
internal class BreakpointsDialogActions(
  val enable: (key: String, on: Boolean) -> Unit,
  val save: (key: String, BreakpointSettings) -> Unit,
  val remove: (keys: List<String>) -> Unit,
  val groupByFile: (Boolean) -> Unit,
  /** Shows the breakpoint's line in the editor. */
  val show: (ProjectBreakpoint) -> Unit,
  val close: () -> Unit,
)

@Composable
internal fun BreakpointsDialog(state: SessionState, session: ClientSession) {
  val actions =
    remember(session) {
      BreakpointsDialogActions(
        enable = session::setBreakpointEnabled,
        save = session::saveBreakpoint,
        remove = session::removeBreakpoints,
        groupByFile = session::groupBreakpointsByFile,
        show = { session.open(it.fields.path, it.fields.line, 0) },
        close = session::closeBreakpointsDialog,
      )
    }
  BreakpointsDialog(state, actions) { breakpoint, field, onEnter ->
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
  /** The editor of a field on a document of the backend's; null: a plain field. */
  expressionEditor:
    @Composable
    (ProjectBreakpoint, ExpressionField, onEnter: () -> Unit) -> BreakpointFieldEditor?,
) {
  val dialog = state.breakpointsDialog
  val rows =
    remember(state.projectBreakpoints, state.breakpointTypes, dialog.groupByFile) {
      ProjectBreakpoints.rows(
        state.projectBreakpoints.values,
        state.breakpointTypes,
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

  // The fields as last edited, of the breakpoint that shows.
  val edited = remember { arrayOfNulls<Pair<String, BreakpointSettings>>(1) }
  fun save() {
    edited[0]?.let { (key, settings) -> actions.save(key, settings) }
    edited[0] = null
  }
  fun select(key: String) {
    if (key == selected) return
    save()
    selected = key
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
  val removable = row?.keys.orEmpty().any { state.projectBreakpoints[it]?.isDefault == false }

  DialogWrapper(
    IdeateBundle.message("breakpoints.dialog.title"),
    // shortcut: no Help button, as Ideate's other dialogs; add it once they open web pages.
    listOf(DialogAction(IdeateBundle.message("breakpoint.editor.done")) { close() }),
    onCancel = { close() },
    width = 929.dp,
    maxHeight = 640.dp,
    contentPadding = PaddingValues(horizontal = 12.dp),
    scrollable = false,
    style = DialogStyle.NO_STYLE,
  ) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(526.dp)) {
      // One above the other where they don't fit side by side, as on a phone.
      val stacked = maxWidth < 640.dp
      var proportion by remember { mutableFloatStateOf(0.3f) }
      SplitPane(
        stacked,
        proportion,
        { proportion = it },
        gap = 7.dp,
        gapColor = Islands.islandBackground,
        first = {
          Column(Modifier.fillMaxSize()) {
            Row(Modifier.height(24.dp).padding(horizontal = 2.dp), Arrangement.spacedBy(4.dp)) {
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
                state.breakpointTypes.firstOrNull { it.id == breakpoint.fields.typeId },
                onEnabled = { actions.enable(breakpoint.key, it) },
                onChange = { edited[0] = breakpoint.key to it },
                expressionEditor = { expressionEditor(breakpoint, it) { close() } },
              )
            }
        },
      )
    }
  }
}

@Composable
private fun BreakpointTree(
  rows: List<BreakpointRow>,
  selected: String?,
  collapsed: Set<String>,
  onCollapse: (Set<String>) -> Unit,
  onSelect: (BreakpointRow) -> Unit,
  onCheck: (BreakpointRow) -> Unit,
  onShow: (BreakpointRow) -> Unit,
  onEnter: (BreakpointRow) -> Unit,
  modifier: Modifier,
) {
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
        TextFragment(row.name, 0, null, secondary = row.breakpoint?.fields?.enabled == false),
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
    modifier = modifier,
    onCheck = { node -> byNumber[node.id]?.let(onCheck) },
    onDoubleClick = { node -> byNumber[node.id]?.let(onShow) },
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
  onChange: (BreakpointSettings) -> Unit,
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
  SideEffect { onChange(settings) }
  // The panel's inset, and from row to row; the rows' heights are the client's.
  Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(5.dp),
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
    if (!actions) return@Column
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
    if (breakpoint.expressions)
      ExpressionFieldRow(
        IdeateBundle.message("breakpoint.editor.log.expression"),
        settings.logExpressionEnabled,
        settings.logExpression,
        log,
        "logField",
        onChecked = { edited = edited.copy(logExpressionEnabled = it) },
        onText = { edited = edited.copy(logExpression = it) },
      )
    if (type?.temporary != false)
      FieldRow(25) {
        CheckboxRow(
          IdeateBundle.message("breakpoint.editor.remove.once.hit"),
          settings.temporary,
        ) {
          edited = edited.copy(temporary = it)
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

/** `SimpleTextAttributes.STYLE_ITALIC`. */
private const val ITALIC = 2
