package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.dialogBalloon
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/**
 * Rename Session's balloon (`RenamePopup`, opened by `ToolWindowTabRenameActionBase`): the bold
 * "Session name:" label, a 2 gap, then a field holding [initialName] with all of it selected. Enter
 * with a name calls [onRename] and [onClose]; Enter on an empty field shows the field's error
 * outline (`JComponent.outline = error`) until the next edit; Escape calls [onClose] alone. Sizes
 * are the ones measured in terminal-parity.md (rename balloon addendum).
 */
@Composable
internal fun TerminalRenameBalloon(
  initialName: String,
  onRename: (String) -> Unit,
  onClose: () -> Unit,
  /** `RenameTerminalEditorTabAction`: the balloon is below the editor tab, not above. */
  below: Boolean = false,
) {
  val fonts = LocalClientFonts.current
  // Swing's line box (Inter 13: 17 high, as JBLabel measured), not Compose's 16.
  val labelStyle = fonts.uiWrappedText(weight = FontWeight.Bold)
  val labelText = IdeateBundle.message("terminal.rename.session.label")
  var name by remember { mutableStateOf(initialName) }
  var error by remember { mutableStateOf(false) }
  val focus = remember { FocusRequester() }
  // The panel is as wide as the wider of the label and the field's preferred width when it opens
  // (the text and its 3 + 9 insets on each side); typing doesn't resize it, as in Swing.
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val width =
    maxOf(
      measurer.stringWidth(labelText, labelStyle, density).dp,
      measurer.stringWidth(initialName, fonts.label(), density).dp + FIELD_INSETS * 2,
    )
  Column(
    Modifier.dialogBalloon(Islands.color("Panel.background"), BORDER, pointerAtBottom = !below)
      .width(width)
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
          Key.Escape -> onClose()
          Key.Enter ->
            if (name.isEmpty()) error = true
            else {
              onRename(name)
              onClose()
            }
          else -> return@onPreviewKeyEvent false
        }
        true
      },
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    // Compose lays the label out up to half a dp wider than the Swing width the column has.
    BasicText(labelText, style = labelStyle, softWrap = false, overflow = TextOverflow.Visible)
    // DarculaTextBorderNew's 3 insets around the visible field.
    Box(Modifier.padding(3.dp)) {
      TextField(
        name,
        {
          name = it
          error = false
        },
        Modifier.focusRequester(focus),
        selectAllAtStart = true,
        error = error,
      )
    }
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
}

/** The field's border insets (3) and its text margin (9) on one side. */
private val FIELD_INSETS = 12.dp

/** `fillDialogBalloonBuilder`'s border: `JBColor.DARK_GRAY` at alpha 75. */
private val BORDER = Color(0x40, 0x40, 0x40, 75)

/** `Balloon.Position.below` at `Point(width / 2, height)`: under the anchor's bottom centre. */
internal object BelowAnchorCentre : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset =
    windowSize.keep(
      anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2,
      anchorBounds.bottom,
      popupContentSize,
    )
}

/**
 * `Balloon.Position.above` at `Point(label.width / 2, 0)`: the pointer's tip at the anchor's top
 * centre, the balloon centred over it.
 */
internal object AboveAnchorCentre : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset =
    windowSize.keep(
      anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2,
      anchorBounds.top - popupContentSize.height,
      popupContentSize,
    )
}
