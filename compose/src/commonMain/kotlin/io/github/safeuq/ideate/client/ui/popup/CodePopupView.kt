package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.session.BackendPopup
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.PopupCode
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.ui.EditorView
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.LocalWindowBounds
import io.github.safeuq.ideate.client.ui.component.ComboBox
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.reportsFocus
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import io.github.safeuq.ideate.client.ui.typingActions
import kotlin.math.roundToInt

internal fun isCodePopup(popup: BackendPopup) = codeOf(popup) != null

private fun codeOf(popup: BackendPopup) = popup.items.firstNotNullOfOrNull { it as? PopupCode }

/**
 * `ImplementationPopupManager` makes the popup `setResizable` and `setMovable`. Its three kinds
 * share one size, kept per [project].
 */
@Composable
internal fun codePopupFrame(popup: BackendPopup, project: String?): PopupFrame? {
  if (!isCodePopup(popup) || !popup.model.settings.isResizable) return null
  val places = LocalWindowBounds.current
  val stored = remember(popup.id, project) { project?.let { places?.dialog(it, DIMENSION_KEY) } }
  return PopupFrame(
    pinned = false,
    titleHeight = CodeLook.boxHeaderHeight,
    minimum = CodeLook.minimum,
    size = stored?.let { DpSize(it.width.dp, it.height.dp) } ?: CodeLook.size,
    movable = popup.model.settings.isMovable,
    onResized = { size ->
      // Only the size counts: the popup opens at the caret.
      val bounds = WindowBounds(0, 0, size.width.value.roundToInt(), size.height.value.roundToInt())
      if (project != null) places?.saveDialog(project, DIMENSION_KEY, bounds)
    },
  )
}

/**
 * Quick Definition, Quick Type Definition and Show Siblings, IntelliJ's
 * `ImplementationViewComponent`: the element's line, or a combo box when there are several, over
 * its source. Measured in JetBrains Client, docs/plans/quick-definition.md.
 */
@Composable
internal fun CodePopupView(
  popup: BackendPopup,
  session: ClientSession,
  editors: Map<String, EditorFile>,
  scheme: EditorScheme?,
) {
  val code = codeOf(popup) ?: return
  val popupFocus = remember { FocusRequester() }
  val boxFocus = remember { FocusRequester() }
  val textFocus = remember { FocusRequester() }
  val file = code.editorKey?.let(editors::get)
  val hasBox = code.results.isNotEmpty()
  // The preferred focus: the combo box, else the editor. The popup itself first, as nothing in it
  // may be there yet, and on Android the box can't have the focus after a touch.
  if (popup.model.settings.isFocused)
    LaunchedEffect(hasBox, file != null) {
      runCatching { popupFocus.requestFocus() }
      // The box and the editor are composed in the layout.
      withFrameNanos {}
      runCatching { (if (hasBox) boxFocus else textFocus).requestFocus() }
    }
  Column(
    (if (LocalDock.current == null) Modifier.size(CodeLook.size)
      else Modifier.fillMaxWidth().height(CodeLook.size.height))
      .popupContainer(CodeLook.radius)
      // Its content is a plain panel, also darker than a popup in Islands Dark.
      .background(
        Islands.color("Panel.background"),
        RoundedCornerShape(if (LocalDock.current == null) CodeLook.radius else 0.dp),
      )
      .onPreviewKeyEvent { event -> codeKey(event, popup, code, session) }
      .focusRequester(popupFocus)
      .focusable(),
  ) {
    val header = code.header
    if (hasBox) ResultBox(code, boxFocus, session) { session.popupCancel(popup, true) }
    else if (header != null) SingleResult(header)
    val key = code.editorKey
    Box(
      Modifier.weight(1f)
        .fillMaxWidth()
        .padding(
          start = CodeLook.codeSide,
          top = CodeLook.headerGap + CodeLook.codeEnd,
          end = CodeLook.codeSide,
          bottom = CodeLook.codeEnd,
        ),
      propagateMinConstraints = true,
    ) {
      if (key != null && file != null && scheme != null)
        key(key) { CodeView(key, file, scheme, textFocus, session) }
    }
  }
}

/** The popup's own actions go before the box's and the text's keys. */
private fun codeKey(
  event: KeyEvent,
  popup: BackendPopup,
  code: PopupCode,
  session: ClientSession,
): Boolean {
  if (event.type != KeyEventType.KeyDown) return false
  if (event.key == Key.Escape || event.key == Key.Back) {
    session.popupCancel(popup, true)
    return true
  }
  // `DefinitionSwitcher.navigationAction`, round at both ends; with one element the caret moves.
  // The backend's own action changes the source but doesn't tell which element is chosen then
  // (deviation D139).
  val step =
    when (event.key) {
      Key.DirectionLeft -> -1
      Key.DirectionRight -> 1
      else -> 0
    }
  if (
    step != 0 &&
      !event.isShiftPressed &&
      !event.isAltPressed &&
      !event.isMetaPressed &&
      !event.isCtrlPressed
  ) {
    if (code.results.size < 2) return false
    session.popupChooseResult(code, (code.selected + step).mod(code.results.size))
    return true
  }
  val stroke = keyStrokeOf(event) ?: return false
  val action = code.actions.firstOrNull { KeyStrokeText.same(it.first, stroke) } ?: return false
  session.popupAction(code, action.second)
  return true
}

@Composable
private fun ResultBox(
  code: PopupCode,
  focus: FocusRequester,
  session: ClientSession,
  cancel: () -> Unit,
) {
  val shown = code.results.getOrNull(code.selected)
  BoxWithConstraints(Modifier.fillMaxWidth().padding(CodeLook.boxMargin)) {
    val width = maxWidth - CodeLook.boxInset * 2
    ComboBox(
      shown?.text.orEmpty(),
      width,
      rows = { code.results },
      selected = { code.selected },
      onChoose = { session.popupChooseResult(code, it) },
      Modifier.focusRequester(focus),
      listWidth = width,
      maximumRows = CodeLook.maximumRows,
      content = {
        Spacer(Modifier.width(CodeLook.boxTextStart))
        if (shown == null) Spacer(Modifier.weight(1f)) else ResultLine(shown, CodeLook.boxIconGap)
        Spacer(Modifier.width(CodeLook.boxTextEnd))
      },
      plainInset = 0.dp,
      onEscape = cancel,
    )
  }
}

@Composable
private fun SingleResult(row: PopupRow) {
  Row(
    Modifier.fillMaxWidth()
      .heightIn(min = CodeLook.lineHeaderHeight.withLargerText())
      .padding(start = 8.dp, top = 9.dp, end = 8.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    ResultLine(row, CodeLook.lineIconGap)
  }
}

/** [row]'s icon and name at the left, its place at the right. */
@Composable
private fun RowScope.ResultLine(row: PopupRow, iconGap: Dp) {
  val icons = LocalIcons.current
  val text = LocalClientFonts.current.label()
  row.iconPath?.let(icons::painter)?.let {
    Image(it, null, Modifier.size(16.dp))
    Spacer(Modifier.width(iconGap))
  }
  BasicText(
    rowText(row, isSelected = false),
    Modifier.weight(1f),
    style = text,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
  val location = row.location ?: return
  location.iconPath?.let(icons::painter)?.let {
    Image(it, null, Modifier.padding(start = CodeLook.boxTextEnd).size(16.dp))
    Spacer(Modifier.width(iconGap))
  }
  BasicText(location.text, style = text, maxLines = 1)
}

/** `ImplementationViewComponent.tuneEditor`. */
@Composable
private fun CodeView(
  key: String,
  file: EditorFile,
  scheme: EditorScheme,
  textFocus: FocusRequester,
  session: ClientSession,
) {
  DisposableEffect(key) { onDispose { session.embeddedEditorLeft(key) } }
  val background = scheme.color("DOCUMENTATION_COLOR") ?: scheme.background
  Box(
    Modifier.background(Color(background))
      .padding(horizontal = CodeLook.textSide, vertical = CodeLook.textEnd),
    propagateMinConstraints = true,
  ) {
    EditorView(
      remember(file) { file.copy(editable = false, indentGuides = emptyList()) },
      scheme,
      remember(session) { typingActions(session) },
      Modifier.fillMaxSize().reportsFocus(key, session::focusEmbedded),
      textFocus = textFocus,
      kind = EditorKind.DEFINITION,
      background = background,
    )
  }
}

/** `DocumentationManager.JAVADOC_LOCATION_AND_SIZE`. */
private const val DIMENSION_KEY = "javadoc.popup"

private object CodeLook {
  val size = DpSize(600.dp, 400.dp)
  val minimum = DpSize(200.dp, 120.dp)
  val radius = 8.dp

  /** The combo box with its margin; the same height is the part the popup is moved by. */
  val boxHeaderHeight = 40.dp
  val boxMargin = 3.dp
  val boxInset = 3.dp
  val boxTextStart = 3.dp
  val boxIconGap = 2.dp
  val boxTextEnd = 17.dp
  val maximumRows = 8

  val lineHeaderHeight = 30.dp
  val lineIconGap = 4.dp

  val headerGap = 5.dp
  val codeSide = 6.dp
  val codeEnd = 12.dp

  /** The editor's border, 6, and 2 of the 4 more that the text starts after it. */
  val textSide = 8.dp
  val textEnd = 12.dp
}
