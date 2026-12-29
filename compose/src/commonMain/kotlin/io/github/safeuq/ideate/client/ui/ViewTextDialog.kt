package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.ViewedText
import io.github.safeuq.ideate.client.ui.component.DialogFrame
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.component.ownsClipboard
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogStyle
import io.github.safeuq.ideate.client.ui.dialog.DialogWrapper
import io.github.safeuq.ideate.client.ui.theme.Islands

@Composable
internal fun ViewTextDialog(
  viewed: ViewedText,
  state: SessionState,
  session: ClientSession,
  keys: WindowKeys,
) {
  val places = LocalWindowBounds.current
  val project = state.project.projectId
  val bounds = remember { project?.let { places?.dialog(it, DIMENSION_KEY) } }
  ViewTextDialog(
    viewed.text,
    viewed.set != null,
    state.scheme,
    { session.closeValueWindow(viewed, it) },
    DialogFrame(
      minimum = SIZE,
      bounds,
      onClosed = { if (project != null) places?.saveDialog(project, DIMENSION_KEY, it) },
      toFront = 0,
      keys,
    ),
  )
}

/**
 * `ViewTextActionBase.MyDialog`: the text of a value in a window that doesn't block. With
 * [editable] it can be changed, and [answer] gets the new one; null when it is only closed.
 */
@Composable
internal fun ViewTextDialog(
  text: String,
  editable: Boolean,
  scheme: EditorScheme?,
  answer: (String?) -> Unit,
  window: DialogFrame? = null,
) {
  var field by remember { mutableStateOf(TextFieldValue(text)) }
  // Its listener enables Set with the first change, also when the text is the old one again.
  var changed by remember { mutableStateOf(false) }
  val focus = remember { FocusRequester() }
  val set =
    DialogAction(IdeateBundle.message("debug.set.text"), enabled = changed) { answer(field.text) }
  val close = DialogAction(IdeateBundle.message("dialog.close"), isCancel = true) { answer(null) }
  DialogWrapper(
    if (editable) IdeateBundle.message("debug.view.edit.text")
    else IdeateBundle.message("debug.view.text"),
    listOfNotNull(set.takeIf { editable }, close),
    onCancel = { answer(null) },
    width = SIZE.width,
    maxHeight = SIZE.height,
    contentPadding = PaddingValues(horizontal = 12.dp),
    scrollable = false,
    style = DialogStyle.NO_STYLE,
    ownWindow = window,
  ) {
    LaunchedEffect(Unit) { focus.requestFocus() }
    val foreground = scheme?.let { Color(it.foreground) } ?: Islands.text
    val change = { new: TextFieldValue ->
      if (new.text != field.text) changed = true
      field = new
    }
    Box(
      Modifier.fillMaxSize()
        .background(scheme?.let { Color(it.background) } ?: Islands.popupBackground)
        .border(1.dp, Islands.controlBorder)
        .padding(1.dp),
    ) {
      if (!editable)
        Box(Modifier.focusRequester(focus).focusable()) {
          FullTextView(FullText(text), scheme, TEXT_FIELD_GUTTER)
        }
      else
        BasicTextField(
          field,
          change,
          Modifier.fillMaxSize()
            .ownsClipboard(field, onChange = change)
            // Ctrl+Enter presses a Swing dialog's default button.
            .onPreviewKeyEvent { event ->
              val sets = event.key == Key.Enter && event.isCtrlPressed
              if (sets && changed && event.type == KeyEventType.KeyDown) answer(field.text)
              sets
            }
            .verticalScroll(rememberScrollState())
            .padding(start = TEXT_FIELD_GUTTER)
            .testTag("viewedText")
            .focusRequester(focus),
          textStyle = editorTextStyle(foreground),
          cursorBrush = SolidColor(foreground),
          keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        )
    }
  }
}

/** The text's 300 x 200 with the title, the insets and the buttons; not measured. */
private val SIZE = DpSize(326.dp, 302.dp)

private const val DIMENSION_KEY = "#com.intellij.debugger.actions.ViewTextAction"
