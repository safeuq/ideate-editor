package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.ownsClipboard
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.small
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * The sizes of JetBrains Client's logpoint box (`XLogpointEditor`, module
 * `intellij.debugger.logpoints.frontend`), in dp, as measured in docs/plans/logpoint-inline-box.md.
 * Only the expression field follows the editor font; everything else is fixed.
 */
internal object LogpointBoxLayout {
  /** The inlay panel's `JBEmptyBorder`, top and bottom. */
  const val INLAY_INSET = 4
  /**
   * `LogpointLabel`: `UIUtil.ComponentStyle.SMALL` text, border 1 top and bottom, 6 at the sides.
   */
  const val LABEL_HEIGHT = 16
  const val LABEL_PADDING = 6
  /** The body's `ShadowJava2DBorder` insets (`ShadowJava2DPainter.Type.NOTIFICATION`). */
  const val SHADOW = 5
  const val ARC = 12
  /** `createPanel`: `JBEmptyBorder(8, 12, 8, 8)` around the expression editor. */
  const val PADDING_TOP = 8
  const val PADDING_LEFT = 12
  const val PADDING_BOTTOM = 8
  const val PADDING_RIGHT = 8
  /** `XDebuggerExpressionEditor`'s `EditorComponent` inset: the text starts 2 in. */
  const val TEXT_INSET = 2

  /**
   * The start padding around the document's embedded editor, whose own inset is [embeddedInset] (4
   * dp), so its text starts [PADDING_LEFT] + [TEXT_INSET] in as the client's.
   */
  fun editorPaddingLeft(embeddedInset: Int) = PADDING_LEFT + TEXT_INSET - embeddedInset

  /** `XLogpointInlayLayoutManager`: `min(500, available)`, at least 200. */
  const val MAX_WIDTH = 500
  const val MIN_WIDTH = 200
  /** Kept free right of the box (`calculateAvailableWidth`). */
  const val RIGHT_GAP = 8

  /** `LogpointEditorLayeredPane.calculateTopOverflow`: the label's part above the body. */
  val labelOverflow = maxOf(0, ceil(LABEL_HEIGHT * 0.6).toInt() - 4)

  /** The label's place (`doLayout`): x = body inset + 12 − 6, y above the body's border. */
  val labelX = SHADOW + PADDING_LEFT - LABEL_PADDING
  val labelY = floor(labelOverflow + SHADOW - LABEL_HEIGHT * 0.6).toInt()

  /** The box's height above and below its [fieldHeight] (`getTotalSize`). */
  fun boxHeight(fieldHeight: Int) =
    labelOverflow + SHADOW + PADDING_TOP + fieldHeight + PADDING_BOTTOM + SHADOW

  /**
   * The block inlay's height in px: the box (with a field [fieldHeightPx] high) plus
   * `XLogpointInlayLayoutManager.preferredLayoutSize`'s 8. At line height 22 it is 62, at 24 64.
   */
  fun inlayHeight(fieldHeightPx: Int, density: Float) =
    fieldHeightPx + ((boxHeight(0) + 2 * INLAY_INSET) * density).roundToInt()

  /** The box's width for [available] dp right of its x. */
  fun width(available: Float) =
    available.coerceAtMost(MAX_WIDTH.toFloat()).coerceAtLeast(MIN_WIDTH.toFloat())
}

/**
 * JetBrains Client's logpoint box (`XLogpointEditor`): a "Log:" caption on the top border of a
 * rounded field holding the log expression, in the editor font. Typing saves the text every 500 ms
 * (`setupSaveTypedExpressionEvery(500)`) through [onSave]. Esc (`handleEscapeKey`) calls [onEscape]
 * with `true` when the breakpoint should go (`shouldRemoveLogpointOnEscape`: focus never left and
 * nothing was typed since the box opened), else `false` (focus back to the editor). Plain arrows at
 * the field's edges go to [onArrow] (`XLogpointCaretBackForthHandler`, see [LogpointArrows]);
 * [focusRequest] puts the field caret at a column and takes focus.
 *
 * The body is `ShadowJava2DBorder`: [drawNotificationShadow], then the rounded field.
 *
 * With [editor] the field is the breakpoint's backend document in an embedded editor
 * (`XLogpointExpressionEditor`, issue 444); without it, a plain text field (no document yet).
 */
@Composable
internal fun LogpointBox(
  expression: String,
  textStyle: TextStyle,
  fieldHeight: Dp,
  editorBackground: Color,
  onSave: (String) -> Unit,
  onEscape: (remove: Boolean) -> Unit,
  modifier: Modifier = Modifier,
  /** A column to put the field's caret at and take focus ([LogpointArrows.intoBox]). */
  focusRequest: Int? = null,
  onFocusTaken: () -> Unit = {},
  /** An arrow key in the field, with its caret and length; true when the editor took it. */
  onArrow: (key: Key, caret: Int, length: Int) -> Boolean = { _, _, _ -> false },
  editor: LogpointBoxEditor? = null,
) {
  val fonts = LocalClientFonts.current
  val dark = LafManager.currentTheme.isDark
  // LogpointEditorColors.FIELD_BACKGROUND / FIELD_BORDER (JBColor light, dark).
  val fieldBackground = Color(logpointFieldBackground(dark))
  val fieldBorder = Color(if (dark) 0xFF393B40 else 0xFFC9CCD6)
  var value by remember { mutableStateOf(TextFieldValue(expression)) }
  val text = editor?.text ?: value.text
  val currentText by rememberUpdatedState(text)
  val currentEditor by rememberUpdatedState(editor)
  val fieldFocus = remember { FocusRequester() }
  LaunchedEffect(focusRequest) {
    val column = (focusRequest ?: return@LaunchedEffect).coerceIn(0, currentText.length)
    currentEditor?.moveCaret?.invoke(column)
      ?: run { value = value.copy(selection = TextRange(column)) }
    fieldFocus.requestFocus()
    onFocusTaken()
  }
  var saved by remember { mutableStateOf(expression) }
  var focused by remember { mutableStateOf(false) }
  var focusLostSinceOpen by remember { mutableStateOf(false) }
  var changedSinceOpen by remember { mutableStateOf(false) }
  // The document replacing the plain field is not a focus loss: read before the field goes, the
  // focus moves into the document's editor and the "lost since open" flag stays as it was.
  val documentShown = editor != null
  val focusedBeforeDocument = remember(documentShown) { focused }
  val lostBeforeDocument = remember(documentShown) { focusLostSinceOpen }
  LaunchedEffect(documentShown) {
    if (!documentShown || !focusedBeforeDocument) return@LaunchedEffect
    fieldFocus.requestFocus()
    focusLostSinceOpen = lostBeforeDocument
  }
  // The document's first text is the expression the backend put in it; any other is typed.
  var documentOpenText by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(editor?.text) {
    val documentText = editor?.text ?: return@LaunchedEffect
    if (documentOpenText == null) documentOpenText = documentText
    else if (documentText != documentOpenText) changedSinceOpen = true
  }
  val currentSave by rememberUpdatedState(onSave)
  LaunchedEffect(Unit) {
    while (true) {
      delay(500)
      if (currentText != saved) {
        saved = currentText
        currentSave(currentText)
      }
    }
  }
  fun caretIfCollapsed(): Int? {
    val shown = currentEditor
    return if (shown != null) shown.selectionStart.takeIf { it == shown.selectionEnd }
    else value.selection.takeIf { it.collapsed }?.start
  }
  // LogpointLabel.setActive: the caption turns yellow (orange in light themes) while focused.
  val labelColor =
    if (focused) Color(if (dark) 0xFFF2C55C else 0xFFED820E) else Islands.contextHelpForeground
  Box(modifier.testTag("logpointBox")) {
    Box(
      Modifier.padding(top = LogpointBoxLayout.labelOverflow.dp)
        .fillMaxWidth()
        .notificationBody(fieldBackground, fieldBorder)
        .padding(LogpointBoxLayout.SHADOW.dp)
        .padding(
          start =
            if (editor == null) LogpointBoxLayout.PADDING_LEFT.dp
            else LogpointBoxLayout.editorPaddingLeft(EMBEDDED_EDITOR_INSET).dp,
          top = LogpointBoxLayout.PADDING_TOP.dp,
          end = LogpointBoxLayout.PADDING_RIGHT.dp,
          bottom = LogpointBoxLayout.PADDING_BOTTOM.dp,
        ),
    ) {
      val fieldModifier =
        Modifier.fillMaxWidth()
          .height(fieldHeight)
          .testTag("logpointField")
          .focusRequester(fieldFocus)
          .onFocusChanged {
            // handleFocusLost: remembered, and the text saved.
            if (focused && !it.hasFocus) {
              focusLostSinceOpen = true
              if (currentText != saved) {
                saved = currentText
                currentSave(currentText)
              }
            }
            focused = it.hasFocus
          }
          .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
              Key.Escape -> {
                onEscape(!focusLostSinceOpen && !changedSinceOpen)
                true
              }
              // XLogpointCaretBackForthHandler: plain arrows only, no selection.
              Key.DirectionUp,
              Key.DirectionDown,
              Key.DirectionLeft,
              Key.DirectionRight ->
                !event.isShiftPressed &&
                  !event.isAltPressed &&
                  !event.isCtrlPressed &&
                  !event.isMetaPressed &&
                  caretIfCollapsed()?.let { caret -> onArrow(event.key, caret, currentText.length) }
                    ?: false
              else -> false
            }
          }
      val change = { changed: TextFieldValue ->
        if (changed.text != text) changedSinceOpen = true
        value = changed
      }
      if (editor != null) editor.content(fieldModifier)
      else
        BasicTextField(
          value = value,
          onValueChange = change,
          singleLine = true,
          textStyle = textStyle,
          cursorBrush = SolidColor(textStyle.color),
          keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
          modifier = fieldModifier.ownsClipboard(value, onChange = change),
          decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
              if (text.isEmpty()) {
                BasicText(
                  IdeateBundle.message("logpoint.placeholder"),
                  style = textStyle.copy(color = Islands.contextHelpForeground),
                  overflow = TextOverflow.Ellipsis,
                  maxLines = 1,
                )
              }
              field()
            }
          },
        )
    }
    // The caption sits on the border on the editor's background (fillRoundRect, arc 12).
    Box(
      Modifier.offset(LogpointBoxLayout.labelX.dp, LogpointBoxLayout.labelY.dp)
        .height(LogpointBoxLayout.LABEL_HEIGHT.dp)
        .background(editorBackground, RoundedCornerShape((LogpointBoxLayout.ARC / 2).dp))
        .padding(horizontal = LogpointBoxLayout.LABEL_PADDING.dp),
      contentAlignment = Alignment.Center,
    ) {
      BasicText(IdeateBundle.message("logpoint.label"), style = fonts.small(labelColor))
    }
  }
}

/** LogpointEditorColors.FIELD_BACKGROUND (JBColor light, dark), as ARGB. */
internal fun logpointFieldBackground(dark: Boolean): Long = if (dark) 0xFF2B2D30 else 0xFFF7F8FA

/**
 * A Log box's field as its breakpoint's backend document (issue 444): the document's [text] and
 * selection, [moveCaret] to put its caret at an offset, and [content], the embedded editor drawn
 * with the box's field modifier (focus, keys, test tag).
 */
internal class LogpointBoxEditor(
  val text: String,
  val selectionStart: Int,
  val selectionEnd: Int,
  val moveCaret: (Int) -> Unit,
  val content: @Composable (Modifier) -> Unit,
)

/**
 * Where an arrow key goes between the editor and a logpoint's box: JetBrains Client's
 * `XLogpointCaretBackForthHandler` (`Up`, `Down`, `Left`, `Right`), the editor action handlers of
 * `EditorUp` / `EditorDown` / `EditorLeft` / `EditorRight` in
 * `intellij.debugger.logpoints.frontend`. Columns are characters from the line start
 * (`LogicalPosition.column`, no tab widths).
 */
internal object LogpointArrows {
  /**
   * The box above document line [line] takes focus, its caret at [column] (clamped to its text).
   */
  data class IntoBox(val line: Int, val column: Int)

  /**
   * Editor → box for [actionId] with the caret at [caret] (`moveFromHostToLogpointEditor`); null
   * leaves the key to the editor. Never with a selection (`moveInsideOrOutsideLogpointEditor`).
   * [boxLines] are the lines with a box above them.
   */
  fun intoBox(
    actionId: String,
    text: String,
    caret: Int,
    hasSelection: Boolean,
    boxLines: Set<Int>,
  ): IntoBox? {
    if (hasSelection) return null
    val line = lineOf(text, caret)
    val column = caret - lineStart(text, line)
    // Down and Up: the box only takes a caret right of its line's first non-space character.
    fun vertical(boxLine: Int) =
      boxLine
        .takeIf { it in boxLines && column >= indent(text, it) }
        ?.let { IntoBox(it, column - indent(text, it)) }
    return when (actionId) {
      "EditorDown" -> vertical(line + 1)
      "EditorUp" -> vertical(line)
      // focusExpressionAtEnd / focusExpressionAtStart.
      "EditorLeft" ->
        IntoBox(line, Int.MAX_VALUE).takeIf { caret == lineStart(text, line) && line in boxLines }
      "EditorRight" ->
        IntoBox(line + 1, 0).takeIf { caret == lineEnd(text, line) && line + 1 in boxLines }
      else -> null
    }
  }

  /**
   * Box → editor (`moveFromLogpointToHostEditor`, then `focusMainEditorAt`): the document offset
   * for [key] with the one-line field's caret at [fieldCaret] of [fieldLength], for the box above
   * [breakpointLine]; null leaves the key to the field.
   */
  fun outOfBox(
    key: Key,
    fieldCaret: Int,
    fieldLength: Int,
    text: String,
    breakpointLine: Int,
  ): Int? {
    fun at(line: Int, column: Int) =
      lineStart(text, line) + column.coerceAtMost(lineEnd(text, line) - lineStart(text, line))
    val indent = indent(text, breakpointLine)
    return when (key) {
      Key.DirectionDown -> at(breakpointLine, fieldCaret + indent)
      Key.DirectionUp ->
        (breakpointLine - 1).takeIf { it >= 0 }?.let { at(it, fieldCaret + indent) }
      Key.DirectionLeft ->
        if (fieldCaret == 0) (breakpointLine - 1).takeIf { it >= 0 }?.let { lineEnd(text, it) }
        else null
      Key.DirectionRight -> if (fieldCaret == fieldLength) lineStart(text, breakpointLine) else null
      else -> null
    }
  }

  private fun lineOf(text: String, offset: Int) = text.substring(0, offset).count { it == '\n' }

  private fun lineStart(text: String, line: Int): Int {
    var start = 0
    repeat(line) { start = text.indexOf('\n', start) + 1 }
    return start
  }

  private fun lineEnd(text: String, line: Int) =
    lineStart(text, line).let { start ->
      text.indexOf('\n', start).takeIf { it >= 0 } ?: text.length
    }

  /** `firstNonWhitespaceColumn`: the line's leading spaces and tabs. */
  private fun indent(text: String, line: Int) =
    text.substring(lineStart(text, line), lineEnd(text, line)).let {
      it.length - it.trimStart().length
    }
}

/** `ShadowJava2DPainter`'s `DEF_COLOR`, for a theme without the key: `Gray._200.withAlpha(50)`. */
private val SHADOW_DEFAULT_COLOR = Color(200, 200, 200, 50)

/** A balloon's shadow ([drawNotificationShadow]) and its rounded body in [fill] and [border]. */
internal fun Modifier.notificationBody(fill: Color, border: Color): Modifier = drawBehind {
  val inset = LogpointBoxLayout.SHADOW.dp.toPx()
  val arc = CornerRadius(LogpointBoxLayout.ARC.dp.toPx() / 2)
  drawNotificationShadow(inset, LogpointBoxLayout.ARC.dp.toPx()) { key ->
    LafManager.currentTheme.color("Notification.Shadow.$key") ?: SHADOW_DEFAULT_COLOR
  }
  val box = Size(size.width - 2 * inset + 2.dp.toPx(), size.height - 2 * inset + 2.dp.toPx())
  val topLeft = Offset(inset - 1.dp.toPx(), inset - 1.dp.toPx())
  drawRoundRect(fill, topLeft, box, arc)
  drawRoundRect(border, topLeft, box, arc, style = Stroke(1.dp.toPx()))
}

/**
 * `ShadowJava2DPainter.paintShadow` (type `NOTIFICATION`, no hidden sides, no border colour) over
 * the whole draw area, [inset] px on every side (`Notification.Shadow.borderInsets`). [color] gives
 * `Notification.Shadow.<key>`, e.g. `top1Color`; Islands Dark has `#00000000` outside and
 * `#00000010` inside. Each side is a linear gradient from its `0` colour at the outer edge to its
 * `1` colour at the body; each corner square runs from its centre to the body's corner; the four
 * [arc] squares under the body's rounded corners get the `1` colour.
 */
internal fun DrawScope.drawNotificationShadow(inset: Float, arc: Float, color: (String) -> Color) {
  val width = size.width
  val height = size.height
  val right = width - inset
  val bottom = height - inset
  fun fill(brush: Brush, x: Float, y: Float, w: Float, h: Float) =
    drawRect(brush, Offset(x, y), Size(w, h))
  fun gradient(side: String, from: String, to: String, start: Offset, end: Offset) =
    Brush.linearGradient(
      listOf(color(side + from + "Color"), color(side + to + "Color")),
      start,
      end,
    )
  if (arc > 0) {
    drawRect(color("topLeft1Color"), Offset(inset, inset), Size(arc, arc))
    drawRect(color("topRight1Color"), Offset(right - arc, inset), Size(arc, arc))
    drawRect(color("bottomRight1Color"), Offset(right - arc, bottom - arc), Size(arc, arc))
    drawRect(color("bottomLeft1Color"), Offset(inset, bottom - arc), Size(arc, arc))
  }
  val sideWidth = width - 2 * inset
  val sideHeight = height - 2 * inset
  fill(
    gradient("top", "0", "1", Offset(inset, 0f), Offset(inset, inset)),
    inset,
    0f,
    sideWidth,
    inset,
  )
  fill(
    gradient("bottom", "1", "0", Offset(inset, bottom), Offset(inset, height)),
    inset,
    bottom,
    sideWidth,
    inset,
  )
  fill(
    gradient("left", "0", "1", Offset(0f, inset), Offset(inset, inset)),
    0f,
    inset,
    inset,
    sideHeight,
  )
  fill(
    gradient("right", "1", "0", Offset(right, inset), Offset(width, inset)),
    right,
    inset,
    inset,
    sideHeight,
  )
  val half = inset / 2
  fun corner(side: String, x: Float, y: Float, toX: Float, toY: Float) =
    fill(gradient(side, "0", "1", Offset(x + half, y + half), Offset(toX, toY)), x, y, inset, inset)
  corner("topLeft", 0f, 0f, inset, inset)
  corner("topRight", right, 0f, right, inset)
  corner("bottomRight", right, bottom, right, bottom)
  corner("bottomLeft", 0f, bottom, inset, bottom)
}
