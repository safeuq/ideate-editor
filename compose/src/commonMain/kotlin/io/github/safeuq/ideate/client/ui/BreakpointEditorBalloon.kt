package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.BreakpointSettings
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.ExpressionField
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.FieldLook
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.RadioButtonRow
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.fieldFrame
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
        val closes = !lookupShown && (event.key == Key.Escape || event.key == Key.Enter)
        if (closes && event.type == KeyEventType.KeyDown) onDone(settings)
        closes
      }
      // The pointer, then the panel's insets (8, 21, 8, 5 with the pointer inside the 21).
      .dialogBalloon(fill, border),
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
      Box(Modifier.width(DONE_LEFT)) {
        // shortcut: More (the full Breakpoints dialog) is issue 444.
        Link(IdeateBundle.message("breakpoint.editor.more"), onClick = {}, enabled = false)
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
 * The document replacing the plain field keeps the focus.
 *
 * shortcut: no history arrow and no expand icon (the client's combo has both).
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
  takesFocus: Boolean,
  tag: String,
) {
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
      if (editor == null) TextField(text, onText, fieldModifier.width(385.dp))
      else
        Box(
          Modifier.width(385.dp)
            .height(maxOf(FieldLook.height, editor.lineHeight))
            .fieldFrame(focused)
            // The text starts where the plain field's does: the editor has its own inset.
            .padding(
              start = FieldLook.horizontalPadding - EMBEDDED_EDITOR_INSET.dp,
              end = FieldLook.horizontalPadding,
            ),
          contentAlignment = Alignment.CenterStart,
        ) {
          editor.content(
            fieldModifier.fillMaxWidth().height(editor.lineHeight),
            FieldLook.background.toArgb().toLong() and 0xFFFFFFFF,
          )
        }
    }
  }
}

/**
 * A balloon field's backend document editor: its `embeddedEditors` [key], the document's [text],
 * whether its completion popup shows, its [lineHeight], and [content], drawn with the field's
 * modifier on its background (ARGB).
 */
class BreakpointFieldEditor(
  val key: String,
  val text: String,
  val lookupShown: Boolean,
  val lineHeight: Dp,
  val content: @Composable (modifier: Modifier, background: Long) -> Unit,
)

/** The client's text-less check box (28 wide) and its own label 33 from its left (issue 449). */
private val BALLOON_LABEL_GAP = 9.dp
