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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.BreakpointSettings
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.RadioButtonRow
import io.github.safeuq.ideate.client.ui.component.TextField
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
 */
@Composable
fun BreakpointEditorBalloon(
  breakpoint: LineBreakpoint,
  logging: Boolean,
  onEnabled: (Boolean) -> Unit,
  onDone: (BreakpointSettings) -> Unit,
  modifier: Modifier = Modifier,
  onChange: (BreakpointSettings) -> Unit = {},
) {
  val fonts = LocalClientFonts.current
  var settings by
    remember(breakpoint.id) {
      val loaded = Breakpoints.settingsOf(breakpoint)
      mutableStateOf(if (logging) Breakpoints.withLogging(loaded) else loaded)
    }
  var showActions by remember(breakpoint.id) { mutableStateOf(!settings.suspend) }
  SideEffect { onChange(settings) }
  val fill = Islands.color("Panel.background")
  val border = Islands.color("DebuggerPopup.borderColor")
  Column(
    modifier
      .width(BREAKPOINT_BALLOON_WIDTH)
      .drawBehind {
        val shape = balloonShape(POINTER_LENGTH.toPx(), POINTER_WIDTH.toPx(), ARC.toPx())
        drawPath(shape, fill)
        drawPath(shape, border, style = Stroke(1.dp.toPx()))
      }
      .onPreviewKeyEvent { event ->
        val closes = event.key == Key.Escape || event.key == Key.Enter
        if (closes && event.type == KeyEventType.KeyDown) onDone(settings)
        closes
      }
      // The pointer, then the panel's insets (8, 21, 8, 5 with the pointer inside the 21).
      .padding(start = 8.dp, top = POINTER_LENGTH + 5.dp, end = 8.dp, bottom = 5.dp),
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
        settings = settings.copy(enabled = it)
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
        settings = settings.copy(suspend = it)
        if (!it) showActions = true
      }
      RadioButtonRow(
        IdeateBundle.message("breakpoint.editor.suspend.all"),
        !settings.suspendThread,
        Modifier.padding(start = 103.dp),
        enabled = settings.suspend,
      ) {
        settings = settings.copy(suspendThread = false)
      }
      RadioButtonRow(
        IdeateBundle.message("breakpoint.editor.suspend.thread"),
        settings.suspendThread,
        Modifier.padding(start = 155.dp),
        enabled = settings.suspend,
      ) {
        settings = settings.copy(suspendThread = true)
      }
    }
    ExpressionRow(
      IdeateBundle.message("breakpoint.editor.condition"),
      hasExpression = breakpoint.condition != null,
      checked = settings.conditionEnabled,
      text = settings.condition,
      onChecked = { settings = settings.copy(conditionEnabled = it) },
      onText = { settings = settings.copy(condition = it) },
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
          settings = settings.copy(logMessage = it)
        }
        CheckboxRow(IdeateBundle.message("breakpoint.editor.log.stack"), settings.logStack) {
          settings = settings.copy(logStack = it)
        }
      }
      ExpressionRow(
        IdeateBundle.message("breakpoint.editor.log.expression"),
        hasExpression = breakpoint.logExpression != null,
        checked = settings.logExpressionEnabled,
        text = settings.logExpression,
        onChecked = { settings = settings.copy(logExpressionEnabled = it) },
        onText = { settings = settings.copy(logExpression = it) },
      )
      CheckboxRow(
        IdeateBundle.message("breakpoint.editor.remove.once.hit"),
        settings.temporary,
        Modifier.padding(start = 4.dp),
      ) {
        settings = settings.copy(temporary = it)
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

/** `BalloonImpl.DIALOG_TOPBOTTOM_POINTER_LENGTH` and `_WIDTH`, and `DIALOG_ARC`. */
private val POINTER_LENGTH = 16.dp
private val POINTER_WIDTH = 24.dp
private val ARC = 6.dp

/** Done's left edge: its button at x 102 with the 3 focus inset. */
private val DONE_LEFT = 105.dp

/**
 * The dialog balloon's outline (`BalloonImpl.Below.getPointingShape`): the pointer's tip at the top
 * centre, the body under it with quadratic corners of [arc].
 */
private fun DrawScope.balloonShape(pointerLength: Float, pointerWidth: Float, arc: Float) =
  Path().apply {
    val top = pointerLength
    val right = size.width
    val bottom = size.height
    val centre = right / 2
    moveTo(arc, top)
    lineTo(centre - pointerWidth / 2, top)
    lineTo(centre, 0f)
    lineTo(centre + pointerWidth / 2, top)
    lineTo(right - arc, top)
    quadraticTo(right, top, right, top + arc)
    lineTo(right, bottom - arc)
    quadraticTo(right, bottom, right - arc, bottom)
    lineTo(arc, bottom)
    quadraticTo(0f, bottom, 0f, bottom - arc)
    lineTo(0f, top + arc)
    quadraticTo(0f, top, arc, top)
    close()
  }

/**
 * A condition or log expression: a checkbox once the breakpoint has an expression, else a plain
 * label (the panels' loadProperties `hideCheckbox`), and the expression under it.
 *
 * shortcut: a one-line text field, not JetBrains Client's code editor (XDebuggerExpressionComboBox
 * with completion and highlighting); issue 444 brings that
 * (https://github.com/safeuq/ideate-editor/issues/444).
 */
@Composable
private fun ExpressionRow(
  label: String,
  hasExpression: Boolean,
  checked: Boolean,
  text: String,
  onChecked: (Boolean) -> Unit,
  onText: (String) -> Unit,
) {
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
      TextField(text, onText, Modifier.width(385.dp))
    }
  }
}

/** The client's text-less check box (28 wide) and its own label 33 from its left (issue 449). */
private val BALLOON_LABEL_GAP = 9.dp
