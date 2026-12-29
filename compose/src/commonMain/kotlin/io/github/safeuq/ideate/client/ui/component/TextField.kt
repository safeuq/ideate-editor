package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlinx.coroutines.delay

private const val OWNER_WAIT_MS = 1000L

/**
 * IntelliJ's text field: `JBTextField` under `DarculaTextFieldUI` and `DarculaTextBorderNew`
 * (Jewel's `TextField.kt`, values from `IntUiBridgeTextField.kt`). Focused, its 1 px border turns
 * into a 2 px ring in the focus color. [secret] hides the text (`JBPasswordField`), also from the
 * keyboard's suggestions; a multi-line field ([singleLine] false) grows to [maxHeight], like a
 * `JBTextArea` in a scroll pane.
 *
 * Example: SSH's "Host:" field, `TextField(form.host, { host -> … })`, 28 high (24 compact).
 *
 * As in Jewel: [placeholder] shows in `text-secondary` while the field is empty (Swing's
 * `emptyText`); [leadingIcon] and [trailingIcon] sit inside the border, before and after the text
 * ([SearchTextField] puts its search and clear icons there); [undecorated] drops the border, the
 * background and the focus ring, as IntelliJ's welcome screen does with its search field (`border =
 * JBUI.Borders.empty()`).
 */
@Composable
fun TextField(
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  secret: Boolean = false,
  singleLine: Boolean = true,
  /**
   * A one-line field that takes line breaks (⇧⌘Enter, a paste) and grows with them, as
   * `SearchTextArea`. Its icons stay on the first line.
   *
   * shortcut: with a line break in it, a long line wraps (IntelliJ's scrolls sideways); change it
   * when `BasicTextField` can have several lines without wrapping.
   */
  newLines: Boolean = false,
  maxHeight: androidx.compose.ui.unit.Dp = 160.dp,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  placeholder: String? = null,
  leadingIcon: (@Composable () -> Unit)? = null,
  /** Its argument puts a text in place of the selection, e.g. the New Line button's line break. */
  trailingIcon: (@Composable (insert: (String) -> Unit) -> Unit)? = null,
  undecorated: Boolean = false,
  /** Starts with all its text selected, as the editor's find field opens. */
  selectAllAtStart: Boolean = false,
  /** A red border, as `SearchReplaceComponent.setNotFoundBackground` (a bad pattern). */
  error: Boolean = false,
  /** In place of the field's own background, e.g. [Islands.searchNotFound]. */
  background: Color? = null,
  /** Replaces [secret]'s dots, e.g. the join link's token only (`JoinLinkMask`). */
  visualTransformation: VisualTransformation? = null,
) {
  val fonts = LocalClientFonts.current
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  val height = FieldLook.height.withLargerText()
  val oneLine = if (newLines) '\n' !in value else singleLine
  // With several lines an icon keeps the first line's middle.
  val besideFirstLine =
    if (newLines) Modifier.height(height - 8.dp).wrapContentHeight(unbounded = true) else Modifier
  // The field keeps its own caret; text set from outside (a history entry, a cleared field) puts
  // the
  // caret at the end, as Swing's setText does.
  var fieldValue by remember {
    mutableStateOf(
      TextFieldValue(
        value,
        if (selectAllAtStart) TextRange(0, value.length) else TextRange(value.length),
      ),
    )
  }
  // The owner's value can come back a moment late (a session's state): a letter typed meanwhile
  // must stay, so a text of [sent] isn't one set from outside.
  val sent = remember { ArrayDeque<String>() }
  var known by remember { mutableStateOf(value) }
  fun takeValue() {
    sent.clear()
    if (fieldValue.text != value) fieldValue = TextFieldValue(value, TextRange(value.length))
  }
  if (value != known) {
    known = value
    val at = if (value == fieldValue.text) -1 else sent.indexOf(value)
    if (at < 0) takeValue() else repeat(at + 1) { sent.removeFirst() }
  }
  LaunchedEffect(fieldValue.text, value) {
    // Still another text after this time: the owner didn't take what was typed.
    if (fieldValue.text != value) delay(OWNER_WAIT_MS)
    takeValue()
  }
  fun edit(edited: TextFieldValue) {
    val isTyped = edited.text != fieldValue.text
    fieldValue = edited
    if (!isTyped) return
    sent += edited.text
    onValueChange(edited.text)
  }
  fun insert(text: String) {
    val selection = fieldValue.selection
    edit(
      TextFieldValue(
        fieldValue.text.replaceRange(selection.min, selection.max, text),
        TextRange(selection.min + text.length),
      ),
    )
  }
  BasicTextField(
    value = fieldValue,
    onValueChange = ::edit,
    enabled = enabled,
    singleLine = oneLine,
    textStyle =
      (if (enabled) Islands.text else Islands.textDisabled).let {
        if (newLines && !oneLine) fonts.uiWrappedText(color = it) else fonts.label(it)
      },
    visualTransformation =
      visualTransformation
        ?: if (secret) PasswordVisualTransformation() else VisualTransformation.None,
    // Compose asks for auto-correction by default, a plain Android field doesn't: names stay as
    // typed.
    keyboardOptions =
      keyboardOptions.copy(
        autoCorrectEnabled = false,
        keyboardType = if (secret) KeyboardType.Password else keyboardOptions.keyboardType,
      ),
    keyboardActions = keyboardActions,
    interactionSource = interaction,
    cursorBrush = SolidColor(Islands.text),
    modifier =
      modifier
        .ownsClipboard(fieldValue, secret, ::edit)
        .onPreviewKeyEvent { event ->
          val newLine = newLines && isNewLineStroke(event)
          if (newLine && event.type == KeyEventType.KeyDown) insert("\n")
          newLine
        }
        .fillMaxWidth()
        .heightIn(min = height, max = if (oneLine) height else maxHeight)
        .then(
          if (undecorated) Modifier else Modifier.fieldFrame(focused, enabled, error, background),
        ),
    decorationBox = { inner ->
      Row(
        Modifier.padding(
          horizontal = if (undecorated) 0.dp else FieldLook.horizontalPadding,
          vertical = 4.dp,
        ),
        verticalAlignment = if (oneLine) Alignment.CenterVertically else Alignment.Top,
      ) {
        if (leadingIcon != null) Box(besideFirstLine) { leadingIcon() }
        Box(
          // SearchTextArea's text starts 1 lower than the buttons beside it.
          Modifier.weight(1f)
            .padding(top = if (newLines && !oneLine) 1.dp else 0.dp)
            // Swing's text line is 17 high; in a search field 28 high it starts at 5, not at 5.5.
            .offset(y = if (leadingIcon != null && !undecorated && !newLines) (-1).dp else 0.dp),
          contentAlignment = if (oneLine) Alignment.CenterStart else Alignment.TopStart,
        ) {
          if (value.isEmpty() && placeholder != null)
            BasicText(placeholder, style = fonts.label(Islands.textSecondary), maxLines = 1)
          inner()
        }
        if (trailingIcon != null) Box(besideFirstLine) { trailingIcon(::insert) }
      }
    },
  )
}

/** `SearchTextArea.getNewLineKeystroke`: ⇧⌘Enter, elsewhere Ctrl+Shift+Enter. */
internal fun isNewLineStroke(event: KeyEvent): Boolean =
  (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
    event.isShiftPressed &&
    (if (IS_MAC) event.isMetaPressed else event.isCtrlPressed)

/** A text field's background, border and focus ring, for [TextField] and embedded editors. */
@Composable
internal fun Modifier.fieldFrame(
  focused: Boolean,
  enabled: Boolean = true,
  error: Boolean = false,
  background: Color? = null,
): Modifier {
  val shape = RoundedCornerShape(FieldLook.radius)
  return drawBehind {
      if (!focused) return@drawBehind
      // The border is 1 px; the focus ring adds 1 px outside it, 2 px of focus color in all.
      val ring = 1.dp.toPx()
      drawRoundRect(
        if (error) Islands.textError else Islands.focusBorder,
        topLeft = Offset(-ring / 2, -ring / 2),
        size = Size(size.width + ring, size.height + ring),
        cornerRadius = CornerRadius(FieldLook.radius.toPx() + ring / 2),
        style = Stroke(ring),
      )
    }
    .background(background ?: FieldLook.background, shape)
    .border(
      1.dp,
      when {
        !enabled -> FieldLook.disabledBorder
        error -> Islands.textError
        focused -> Islands.focusBorder
        else -> Islands.controlBorder
      },
      shape,
    )
}

/** DarculaTextBorderNew and the Islands Dark theme (ManyIslandsDark.theme.json). */
internal object FieldLook {
  val radius = 4.dp // Component.arc 8, an arc diameter
  val height // TextField.minimumSize 49,28; compact 49,24
    get() = Islands.byDensity(28.dp, 24.dp)

  val horizontalPadding = 9.dp // IntUiBridgeTextField: 8 + the 1 px border
  val background
    get() = Islands.color("TextField.background") // control-bg

  val disabledBorder
    get() = Islands.color("Component.disabledBorderColor") // control-border-disabled
}
