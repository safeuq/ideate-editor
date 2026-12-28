package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.BreakpointSettings
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.ExpressionField
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.FieldLook
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.RadioButtonRow
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.fieldFrame
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * JetBrains Client's breakpoint editor balloon (DebuggerUIUtil.showXBreakpointEditorBalloon with
 * XLightBreakpointPropertiesPanel and BreakpointEditor): the breakpoint's name, Enabled (sent at
 * once through [onEnabled]), the suspend policy, the condition, the logging rows (once Suspend is
 * off, XLightBreakpointPropertiesPanel.showActionOptionsIfNeeded, and they stay), More (disabled)
 * and Done. Done, Escape and Enter call [onDone] with the fields; [onChange] gets every change, so
 * a close from outside (a click outside, Escape with nothing focused) saves them too; [logging]
 * opens it as Add Logging Breakpoint ([Breakpoints.withLogging]).
 *
 * [expressionEditor] gives a field's backend document editor while it shows, null until the
 * document comes (a plain text field then). Enter and Escape stay with the field while its
 * completion popup shows (BreakpointEditor's doneAction is disabled with an active lookup). It
 * opens with the focus in the condition, or in the log expression for a breakpoint that doesn't
 * suspend or whose condition is off (XLightBreakpointPropertiesPanel's focus listener).
 */
@Composable
fun BreakpointEditorBalloon(
  breakpoint: LineBreakpoint,
  logging: Boolean,
  onEnabled: (Boolean) -> Unit,
  onDone: (BreakpointSettings) -> Unit,
  modifier: Modifier = Modifier,
  onMore: (BreakpointSettings) -> Unit = {},
  onChange: (BreakpointSettings) -> Unit = {},
  expressionEditor: @Composable (ExpressionField) -> BreakpointFieldEditor? = { null },
) {
  val fonts = LocalClientFonts.current
  var edited by
    remember(breakpoint.id) {
      val loaded = Breakpoints.settingsOf(breakpoint)
      mutableStateOf(if (logging) Breakpoints.withLogging(loaded) else loaded)
    }
  var showActions by remember(breakpoint.id) { mutableStateOf(!edited.suspend) }
  val conditionEditor = expressionEditor(ExpressionField.CONDITION)
  val logEditor = if (showActions) expressionEditor(ExpressionField.LOG) else null
  // A field on a document has the document's text.
  val settings =
    edited.copy(
      condition = conditionEditor?.text ?: edited.condition,
      logExpression = logEditor?.text ?: edited.logExpression,
      conditionEditor = conditionEditor?.key,
      logExpressionEditor = logEditor?.key,
    )
  val lookupShown = conditionEditor?.lookupShown == true || logEditor?.lookupShown == true
  val focusedField =
    remember(breakpoint.id) {
      when {
        edited.suspend && edited.conditionEnabled -> ExpressionField.CONDITION
        edited.logExpressionEnabled -> ExpressionField.LOG
        else -> null
      }
    }
  SideEffect { onChange(settings) }
  val fill = Islands.color("Panel.background")
  val border = Islands.color("DebuggerPopup.borderColor")
  Column(
    modifier
      .width(BREAKPOINT_BALLOON_WIDTH)
      .onPreviewKeyEvent { event ->
        // Shift+Enter expands a field on a document (ExpandExpandableComponent).
        val enter = event.key == Key.Enter && !(event.isShiftPressed && conditionEditor != null)
        val closes = !lookupShown && (event.key == Key.Escape || enter)
        if (closes && event.type == KeyEventType.KeyDown) onDone(settings)
        closes
      }
      // The pointer, then the panel's insets (8, 21, 8, 5 with the pointer inside the 21).
      .dialogBalloon(fill, border)
      .then(
        if (LocalDock.current == null) Modifier else Modifier.verticalScroll(rememberScrollState()),
      ),
    verticalArrangement = Arrangement.spacedBy(ROW_GAP),
  ) {
    Box(Modifier.height(21.dp).padding(start = 4.dp), contentAlignment = Alignment.CenterStart) {
      BasicText(breakpoint.generalDescription, style = fonts.label())
    }
    Box(Modifier.height(32.dp).padding(start = 4.dp), contentAlignment = Alignment.CenterStart) {
      CheckboxRow(
        IdeateBundle.message("breakpoint.editor.enabled"),
        settings.enabled,
        labelGap = BALLOON_LABEL_GAP,
      ) {
        edited = edited.copy(enabled = it)
        onEnabled(it)
      }
    }
    // The client's hidden row between Enabled and Suspend keeps one more gap.
    Box(
      Modifier.padding(top = ROW_GAP).height(33.dp).fillMaxWidth(),
      contentAlignment = Alignment.CenterStart,
    ) {
      CheckboxRow(
        IdeateBundle.message("breakpoint.editor.suspend"),
        settings.suspend,
        Modifier.padding(start = 4.dp),
        labelGap = BALLOON_LABEL_GAP,
      ) {
        edited = edited.copy(suspend = it)
        if (!it) showActions = true
      }
      RadioButtonRow(
        IdeateBundle.message("breakpoint.editor.suspend.all"),
        !settings.suspendThread,
        Modifier.padding(start = 103.dp),
        enabled = settings.suspend,
      ) {
        edited = edited.copy(suspendThread = false)
      }
      RadioButtonRow(
        IdeateBundle.message("breakpoint.editor.suspend.thread"),
        settings.suspendThread,
        Modifier.padding(start = 155.dp),
        enabled = settings.suspend,
      ) {
        edited = edited.copy(suspendThread = true)
      }
    }
    ExpressionRow(
      IdeateBundle.message("breakpoint.editor.condition"),
      hasExpression = breakpoint.condition != null,
      checked = settings.conditionEnabled,
      text = settings.condition,
      onChecked = { edited = edited.copy(conditionEnabled = it) },
      onText = { edited = edited.copy(condition = it) },
      editor = conditionEditor,
      onDone = { onDone(settings) },
      takesFocus = focusedField == ExpressionField.CONDITION,
      tag = "conditionField",
    )
    // shortcut: the logging rows' spacing was not measured (the client showed only the suspend
    // rows); they use the same 5 gap and 4 start.
    if (showActions) {
      Row(
        Modifier.padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        BasicText(IdeateBundle.message("breakpoint.editor.log"), style = fonts.label())
        CheckboxRow(IdeateBundle.message("breakpoint.editor.log.message"), settings.logMessage) {
          edited = edited.copy(logMessage = it)
        }
        CheckboxRow(IdeateBundle.message("breakpoint.editor.log.stack"), settings.logStack) {
          edited = edited.copy(logStack = it)
        }
      }
      ExpressionRow(
        IdeateBundle.message("breakpoint.editor.log.expression"),
        hasExpression = breakpoint.logExpression != null,
        checked = settings.logExpressionEnabled,
        text = settings.logExpression,
        onChecked = { edited = edited.copy(logExpressionEnabled = it) },
        onText = { edited = edited.copy(logExpression = it) },
        editor = logEditor,
        onDone = { onDone(settings) },
        takesFocus = focusedField == ExpressionField.LOG,
        tag = "logField",
      )
      CheckboxRow(
        IdeateBundle.message("breakpoint.editor.remove.once.hit"),
        settings.temporary,
        Modifier.padding(start = 4.dp),
      ) {
        edited = edited.copy(temporary = it)
      }
    }
    // The client's five hidden rows before the buttons: 25 more than the gap.
    Row(
      Modifier.padding(top = 25.dp).height(40.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Docked, Done stands at the right edge.
      Box(if (LocalDock.current != null) Modifier.weight(1f) else Modifier.width(DONE_LEFT)) {
        val more = IdeateBundle.message("breakpoint.editor.more")
        val shortcut = ActionMenus.shortcutText(ClientSession.VIEW_BREAKPOINTS)
        Link(shortcut?.let { "$more ($it)" } ?: more, onClick = { onMore(settings) })
      }
      OutlinedButton(IdeateBundle.message("breakpoint.editor.done")) { onDone(settings) }
    }
  }
}

/** The balloon's width: the client's 400 content and its 8 insets (gutter-icons.md, measured). */
val BREAKPOINT_BALLOON_WIDTH = 416.dp

private val ROW_GAP = 5.dp

/** Done's left edge: its button at x 102 with the 3 focus inset. */
private val DONE_LEFT = 105.dp

/**
 * A condition or log expression: a checkbox once the breakpoint has an expression, else a plain
 * label (the panels' loadProperties `hideCheckbox`), and the expression under it: [editor], the
 * breakpoint's backend document (XDebuggerExpressionComboBox), or a plain text field without one.
 * The document replacing the plain field keeps the focus. The document's field has the combo's
 * expand icon (or Shift+Enter, [ExpandedExpression]) and its arrow, which lists the recent
 * expressions.
 */
@Composable
private fun ExpressionRow(
  label: String,
  hasExpression: Boolean,
  checked: Boolean,
  text: String,
  onChecked: (Boolean) -> Unit,
  onText: (String) -> Unit,
  editor: BreakpointFieldEditor?,
  onDone: () -> Unit,
  takesFocus: Boolean,
  tag: String,
) = BoxWithConstraints {
  // 385 in the balloon's own width; docked, the window's width counts.
  val width = maxWidth - 15.dp
  val fieldFocus = remember { FocusRequester() }
  var focused by remember { mutableStateOf(takesFocus) }
  val documentShown = editor != null
  // Read before the plain field goes and loses the focus.
  val focusedBefore = remember(documentShown) { focused }
  LaunchedEffect(documentShown) { if (focusedBefore) fieldFocus.requestFocus() }
  // The client's label row (21, start 4, bottom 4), the gap, then the combo's 40 row with the field
  // at x 9 and y 6 inside its insets, 385 wide.
  Column(verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
    Box(
      Modifier.height(21.dp).padding(start = 4.dp, bottom = 4.dp),
      contentAlignment = Alignment.CenterStart,
    ) {
      if (hasExpression) CheckboxRow(label, checked, onCheckedChange = onChecked)
      else BasicText(label, style = LocalClientFonts.current.label())
    }
    Box(Modifier.height(40.dp).padding(start = 9.dp, top = 6.dp)) {
      val fieldModifier =
        Modifier.testTag(tag).focusRequester(fieldFocus).onFocusChanged { focused = it.hasFocus }
      if (editor == null) TextField(text, onText, fieldModifier.width(width))
      else ExpressionComboBox(editor, focused, fieldFocus, fieldModifier, onDone, width)
    }
  }
}

/**
 * `XDebuggerExpressionComboBox`: [editor], its expand icon and the arrow of its recent expressions,
 * in the combo's frame (391 wide in the client, with its border's 3 on each side).
 */
@Composable
internal fun ExpressionComboBox(
  editor: BreakpointFieldEditor,
  focused: Boolean,
  focus: FocusRequester,
  editorModifier: Modifier,
  onDone: () -> Unit,
  width: Dp = COMBO_WIDTH,
  /** The expand icon and Shift+Enter; a tree's row editor has none. */
  expands: Boolean = true,
  /** What the expand icon and its key do instead of the popup. */
  onExpand: (() -> Unit)? = null,
  /** Told before the list of recent expressions takes the focus, and once it is back. */
  onRecentShown: (Boolean) -> Unit = {},
) {
  var expanded by remember { mutableStateOf(false) }
  val expand = onExpand ?: { expanded = true }
  var recent by remember { mutableStateOf<PopupList?>(null) }
  // The field takes the keys back from a popup that closed.
  val popupShown = expanded || recent != null
  var popupWasShown by remember { mutableStateOf(false) }
  LaunchedEffect(popupShown) {
    if (popupWasShown && !popupShown) {
      focus.requestFocus()
      onRecentShown(false)
    }
    popupWasShown = popupShown
  }
  val height = maxOf(FieldLook.height, editor.lineHeight)
  Box(
    Modifier.width(width)
      .height(height)
      .fieldFrame(focused, error = editor.hasError)
      .onPreviewKeyEvent { event ->
        val expandKey =
          expands && event.key == Key.Enter && event.isShiftPressed && !editor.lookupShown
        if (expandKey && event.type == KeyEventType.KeyDown) expand()
        expandKey
      },
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(height)) {
      // The text starts where the plain field's does: the editor has its own inset.
      Box(
        Modifier.weight(1f).padding(start = FieldLook.horizontalPadding - EMBEDDED_EDITOR_INSET.dp),
      ) {
        // One editor of a document at a time: the expanded one covers this one.
        if (!expanded)
          editor.content(
            editorModifier.fillMaxWidth().height(editor.lineHeight),
            FieldLook.background.toArgb().toLong() and 0xFFFFFFFF,
            false,
          )
      }
      if (expands) {
        ExpandIcon("expand", IdeateBundle.message("expression.expand"), expand)
        Spacer(Modifier.width(6.dp))
      }
      Box(Modifier.width(1.dp).fillMaxHeight().background(Islands.controlBorder))
      RecentExpressionsArrow(editor, ARROW_WIDTH) {
        onRecentShown(true)
        recent = it
      }
    }
    recent?.let { RecentExpressions(it, editor, width) { recent = null } }
    if (expanded)
      AppPopup(ExpandedPosition, onDismissRequest = { expanded = false }) {
        ExpandedExpression(editor, width, { expanded = false }, onDone)
      }
  }
}

/** The combo's arrow; [onOpen] gets the recent expressions of [editor] to show. */
@Composable
internal fun RecentExpressionsArrow(
  editor: BreakpointFieldEditor,
  width: Dp,
  onOpen: (PopupList) -> Unit,
) =
  // Not focusable, as the client's arrow: a click leaves the keys with the editor.
  Box(
    Modifier.width(width)
      .fillMaxHeight()
      .semantics { contentDescription = IdeateBundle.message("expression.recent") }
      .pointerHoverIcon(PointerIcon.Default)
      .pointerInput(editor.key) {
        detectTapGestures {
          // An empty combo box opens no list.
          val texts = editor.recentExpressions().distinct()
          if (texts.isNotEmpty())
            onOpen(
              PopupList(texts.map { PopupRow(null, oneLine(it)) }, listPopup = true)
                // `fillComboBox` leaves the combo without a selected item.
                .apply { selected = -1 },
            )
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    LocalIcons.current.painter("expui/general/chevronDown.svg")?.let {
      Image(it, null, Modifier.size(16.dp))
    }
  }

/** The list under the combo: a chosen expression goes into [editor]. */
@Composable
internal fun RecentExpressions(
  list: PopupList,
  editor: BreakpointFieldEditor,
  width: Dp,
  close: () -> Unit,
) =
  AppPopup(DropDownPosition(beside = false), onDismissRequest = close) {
    ClientListPopupView(
      list,
      onChoose = { row ->
        close()
        editor.replaceText(editor.recentExpressions().distinct()[list.rows.indexOf(row)])
      },
      onCancel = close,
      width = width,
      maximumRows = 10,
      plainInset = 2.dp,
    )
  }

/**
 * The popup's top left at its field's (`expand`'s `RelativePoint(getComponent(), Point(0, 0))`).
 */
private object ExpandedPosition : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ) = windowSize.keep(anchorBounds.left, anchorBounds.top, popupContentSize)
}

/**
 * `XDebuggerEditorBase.expand`: [editor]'s document in a taller editor over its field, with the
 * collapse icon and the line about the history below. Alt+Down goes to the older expression, Alt+Up
 * to the newer one; Escape and Shift+Enter collapse it, Ctrl+Enter also closes the balloon.
 *
 * shortcut: no soft wraps (Ideate's editors have none); a long line scrolls sideways.
 */
@Composable
private fun ExpandedExpression(
  editor: BreakpointFieldEditor,
  width: Dp,
  collapse: () -> Unit,
  onDone: () -> Unit,
) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val historyKey = rememberHistoryKey(editor)
  val background = Islands.color("TextField.background")
  Column(
    Modifier.width(width).popupContainer(8.dp).padding(1.dp).onPreviewKeyEvent { event ->
      val action: (() -> Unit)? =
        when {
          editor.lookupShown -> null
          event.key == Key.Escape -> collapse
          event.key == Key.Enter && event.isShiftPressed -> collapse
          event.key == Key.Enter && event.isCtrlPressed -> {
            {
              collapse()
              onDone()
            }
          }
          else -> historyKey(event)
        }
      if (event.type == KeyEventType.KeyDown) action?.invoke()
      action != null
    },
  ) {
    Box(Modifier.fillMaxWidth().height(100.dp).background(background)) {
      editor.content(
        Modifier.fillMaxSize().padding(end = 22.dp).testTag("expandedField").focusRequester(focus),
        background.toArgb().toLong() and 0xFFFFFFFF,
        true,
      )
      Box(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 2.dp)) {
        ExpandIcon("collapse", IdeateBundle.message("expression.collapse"), collapse)
      }
    }
    PopupAdText(historyKeysHint())
  }
}

/** `XDebuggerEditorBase.getAdText`. */
@Composable
internal fun historyKeysHint() =
  IdeateBundle.message(
    "expression.history.ad",
    if (IS_MAC) "⌥↓" else "Alt+Down",
    if (IS_MAC) "⌥↑" else "Alt+Up",
  )

/**
 * `XDebuggerEditorBase.goBackward` and `goForward`: what Alt+Down (the older expression) and Alt+Up
 * (the newer one) do in [editor]; null for any other key. Other [keys] start at the newest again.
 */
@Composable
internal fun rememberHistoryKey(
  editor: BreakpointFieldEditor?,
  vararg keys: Any?,
): (KeyEvent) -> (() -> Unit)? {
  var index by remember(*keys) { mutableStateOf(-1) }
  return { event ->
    val step =
      when (event.key) {
        Key.DirectionDown -> 1
        Key.DirectionUp -> -1
        else -> 0
      }
    if (step == 0 || !event.isAltPressed || editor == null) null
    else {
      {
        editor.recentExpressions().getOrNull(index + step)?.let {
          index += step
          editor.replaceText(it)
        }
      }
    }
  }
}

/** `AllIcons.General.ExpandComponent` or its collapse twin: 16 with 3 on either side. */
@Composable
internal fun ExpandIcon(icon: String, tooltip: String, onClick: () -> Unit) {
  HelpTooltip(tooltip, TooltipAlignment.BOTTOM, shortcut = if (IS_MAC) "⇧⏎" else "Shift+Enter") {
    LocalIcons.current.painter("expui/inline/$icon.svg")?.let {
      Image(
        it,
        tooltip,
        Modifier.padding(horizontal = 3.dp)
          .size(16.dp)
          .pointerHoverIcon(PointerIcon.Hand)
          .pointerInput(onClick) { detectTapGestures { onClick() } },
      )
    }
  }
}

/**
 * Where a line break and the blanks after it are drawn as ⏎ (`XDebuggerEditorBase.foldNewLines`).
 */
private val LINE_BREAK = Regex("\n\\s*")

private fun oneLine(text: String) = text.trimStart().replace(LINE_BREAK, "⏎")

/** `XDebuggerEditorBase.foldNewLines`: a one-line field shows each line break of [text] as ⏎. */
internal fun foldNewLines(text: String): List<FoldRegion> {
  val start = text.length - text.trimStart().length
  val leading =
    if (start == 0) emptyList()
    else listOf(FoldRegion(-1, 0, start, "", expanded = false, neverExpands = true))
  return leading +
    LINE_BREAK.findAll(text, start).map {
      FoldRegion(
        -2L - it.range.first,
        it.range.first,
        it.range.last + 1,
        "⏎",
        expanded = false,
        neverExpands = true,
      )
    }
}

/** The combo's frame inside its border's 3, and its arrow's part of it. */
private val COMBO_WIDTH = 385.dp
private val ARROW_WIDTH = 27.dp

/**
 * A balloon field's backend document editor: its `embeddedEditors` [key], the document's [text],
 * whether its completion popup shows, whether it [has an error][hasError], its [lineHeight], its
 * recent expressions (newest first) and what puts one into it, and [content], drawn with the
 * field's modifier on its background (ARGB), [expanded][ExpandedExpression] or as one line.
 */
class BreakpointFieldEditor(
  val key: String,
  val text: String,
  val lookupShown: Boolean,
  val hasError: Boolean,
  val lineHeight: Dp,
  val recentExpressions: () -> List<String>,
  val replaceText: (String) -> Unit,
  val content: @Composable (modifier: Modifier, background: Long, expanded: Boolean) -> Unit,
)

/** The combo's red outline shows (`XDebuggerExpressionComboBox`'s markup listener). */
internal fun hasError(highlights: List<Highlight>) = highlights.any {
  it.info?.severityId == "ERROR"
}

/** The client's text-less check box (28 wide) and its own label 33 from its left (issue 449). */
private val BALLOON_LABEL_GAP = 9.dp
