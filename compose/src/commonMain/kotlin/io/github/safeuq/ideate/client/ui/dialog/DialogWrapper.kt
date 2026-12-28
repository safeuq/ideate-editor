package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.ui.CenteredInWindow
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.ArrowButton
import io.github.safeuq.ideate.client.ui.component.DefaultButton
import io.github.safeuq.ideate.client.ui.component.DialogFrame
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.OptionButton
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.alertButtonWidth
import io.github.safeuq.ideate.client.ui.component.arrowButtonWidth
import io.github.safeuq.ideate.client.ui.component.buttonWidth
import io.github.safeuq.ideate.client.ui.component.dockedFrame
import io.github.safeuq.ideate.client.ui.component.optionArrowWidth
import io.github.safeuq.ideate.client.ui.lux.DialogPopup
import io.github.safeuq.ideate.client.ui.lux.escapeCloses
import io.github.safeuq.ideate.client.ui.lux.reachesPopup
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth

/** One button of a dialog's south panel, as an `Action` from `DialogWrapper.createActions()`. */
class DialogAction(
  val label: String,
  val enabled: Boolean = true,
  /**
   * The action this one is another way of doing, which the dialog decides, never the texts: in a
   * narrow window it is in the list of that one's button (`OptionAction`). E.g. "Close and Keep
   * Running" is a variant of "Close and Stop".
   */
  val variantOf: DialogAction? = null,
  /** The one that leaves without an answer: it always has a button of its own. */
  val isCancel: Boolean = false,
  val onClick: () -> Unit,
)

/**
 * IntelliJ's `DialogWrapper` (platform-api/…/openapi/ui/DialogWrapper.java): the [title] row, the
 * center panel ([content]) and the south panel with [actions]. An [error] shows as an error
 * [MessageDialog] over the dialog, titled [title]; its OK or Escape calls [onErrorClosed], which
 * clears the error. The dialog stays open under it. [actions] are in `createActions()` order, the
 * first being the default (OK: filled, and Enter); macOS puts it rightmost (`sortActionsOnMac`).
 * Escape and Android's Back call [onCancel]; a click outside does nothing, as in IntelliJ.
 *
 * [contentPadding] is the center panel's inset: 14 at the sides for a form (Kotlin UI DSL panels
 * bring their own; 14 is what IntelliJ's dialogs measure); a dialog that places its parts itself,
 * like the folder chooser, passes 0. A [scrollable] center scrolls when taller than [maxHeight];
 * one that fills the height with a weighted child (a tree) sets it false.
 *
 * With [ownWindow] the dialog doesn't block (`setModal(false)`): on the desktop it has a window of
 * its own, [width] by [maxHeight] at first, which the user moves by the title and resizes. On
 * Android it blocks as any other.
 *
 * Example: Gateway's "Connect to SSH", actions Check Connection and Continue (default) and Cancel;
 * `[Cancel] [Check Connection and Continue]` on a Mac.
 */
@Composable
fun DialogWrapper(
  title: String,
  actions: List<DialogAction>,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
  width: Dp = DialogLook.width,
  maxHeight: Dp = DialogLook.maxHeight,
  error: String? = null,
  onErrorClosed: () -> Unit = {},
  contentPadding: PaddingValues = PaddingValues(horizontal = DialogLook.sideInset),
  scrollable: Boolean = true,
  style: DialogStyle = DialogStyle.COMPACT,
  ownWindow: DialogFrame? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val isFramed = ownWindow != null && LocalPopupHost.current.framesPopups
  val frame =
    ownWindow
      .takeIf { isFramed }
      ?.let {
        PopupFrame(
          pinned = true,
          titleHeight = DialogLook.titleHeight,
          minimum = it.minimum,
          size = DpSize(width, maxHeight),
          dialog = it,
        )
      }
  DialogWindow(actions, onCancel, focusFrame = false, frame = frame) {
    val size =
      if (isFramed) modifier.fillMaxSize() else modifier.width(width).heightIn(max = maxHeight)
    Column(size.dialogFrame()) {
      DialogTitleBar(title)
      // A center panel with no inset of its own (the folder chooser) reaches both lines.
      val padded = contentPadding.calculateStartPadding(LayoutDirection.Ltr) > 0.dp
      Column(
        Modifier.weight(1f, fill = isFramed)
          .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
          .then(
            if (padded) Modifier.padding(vertical = DialogLook.contentVertical) else Modifier,
          )
          .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
      )
      // The COMPACT south panel's line (DialogWrapper.createSouthPanel); NO_STYLE has none.
      if (style == DialogStyle.COMPACT) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.southPanelDivider))
      }
      DialogButtons(actions, Modifier.padding(DialogLook.southPadding))
    }
  }
  error?.let {
    MessageDialog(
      title = title,
      message = it,
      kind = MessageKind.ERROR,
      actions = listOf(DialogAction(IdeateBundle.message("dialog.ok"), onClick = onErrorClosed)),
      onCancel = onErrorClosed,
    )
  }
}

/**
 * IntelliJ's `DialogHeader` (platform-impl/…/customFrameDecorations/header/DialogHeader.kt): the
 * title, left and in the label font, on `TitlePane.background`, then a 1 dp line in
 * `Separator.separatorColor`. No close button and no product icon: Escape, Cancel and Android's
 * Back close the dialog.
 */
@Composable
internal fun DialogTitleBar(title: String, height: Dp = DialogLook.titleHeight) {
  val fonts = LocalClientFonts.current
  Column(Modifier.fillMaxWidth()) {
    Box(
      Modifier.fillMaxWidth()
        .height(height)
        // Rounded at the top as the frame, so the fill stays inside its outline.
        .background(
          Islands.titlePaneBackground,
          if (LocalDock.current != null) RectangleShape
          else DialogLook.shape.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
        )
        .padding(start = DialogLook.titleInset),
      contentAlignment = Alignment.CenterStart,
    ) {
      BasicText(title, style = fonts.label(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
  }
}

/** Enter in a dialog: its first, default action when that is enabled. */
internal fun List<DialogAction>.runDefault() =
  firstOrNull()?.takeIf { it.enabled }?.onClick?.invoke()

/**
 * The dialog window both [DialogWrapper] and [MessageDialog] use: Escape and Android's Back cancel;
 * a click outside does nothing, as for IntelliJ's modal dialogs (`AlertDialog` too). Enter runs the
 * first, default action when it is enabled. A multi-line field keeps its Enter, as it handles the
 * key before the window sees it. [focusFrame]: a dialog without fields takes the focus itself, so
 * the keys reach it. It [docks] on a phone, but for one that fills the screen anyway.
 */
@Composable
internal fun DialogWindow(
  actions: List<DialogAction>,
  onCancel: () -> Unit,
  focusFrame: Boolean,
  /** The popup open over the dialog: Escape and Back close only that. */
  popup: DialogPopup? = null,
  /** Given for a dialog in a window of its own. */
  frame: PopupFrame? = null,
  docks: Boolean = true,
  content: @Composable () -> Unit,
) {
  val focus = remember { FocusRequester() }
  val window: @Composable (@Composable () -> Unit) -> Unit = { framed ->
    if (frame != null) AppPopup(CenteredInWindow, onCancel, frame = frame, content = framed)
    else
      LocalDialog.current(
        popup?.cancel ?: onCancel,
        DialogProperties(
          usePlatformDefaultWidth = false,
          dismissOnClickOutside = popup?.cancelOnClickOutside == true,
        ),
        docks,
        framed,
      )
  }
  window {
    Box(
      Modifier.then(if (focusFrame) Modifier.focusRequester(focus).focusable() else Modifier)
        .escapeCloses(popup)
        .reachesPopup(popup)
        .onKeyEvent { event ->
          if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
          when (event.key) {
            Key.Enter,
            Key.NumPadEnter -> actions.runDefault()
            Key.Escape -> onCancel()
            else -> return@onKeyEvent IdeScale.onKey(event)
          }
          true
        },
      contentAlignment = Alignment.Center,
      propagateMinConstraints = LocalDock.current != null,
    ) {
      content()
    }
  }
  if (focusFrame) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** A button of [DialogButtons]: [action], or the arrow button when null, and what its list has. */
internal class ShownButton(val action: DialogAction?, val options: List<DialogAction>)

/**
 * The buttons that fit into [room], in [actions]' order (Deviation D110, docs/deviations.md): all
 * of them; else variants share a button; else the last ones that are neither the default (the
 * first) nor Cancel go behind an arrow button, the last here, no more than needed. [widthOf] is a
 * button's width, [gap] the space between two.
 */
internal fun buttonsThatFit(
  actions: List<DialogAction>,
  room: Int,
  gap: Int,
  widthOf: (ShownButton) -> Int,
): List<ShownButton> {
  fun List<ShownButton>.fit() = sumOf(widthOf) + gap * (size - 1) <= room
  val all = actions.map { ShownButton(it, emptyList()) }
  if (all.fit()) return all
  val shared =
    actions
      .filter { it.variantOf == null }
      .map { action -> ShownButton(action, actions.filter { it.variantOf === action }) }
  if (shared.fit()) return shared
  val movable = shared.drop(1).filter { it.action?.isCancel != true }
  var shown = shared
  for (count in 1..movable.size) {
    val behind = movable.takeLast(count)
    val arrow = ShownButton(null, behind.flatMap { listOfNotNull(it.action) + it.options })
    shown = shared - behind.toSet() + arrow
    if (shown.fit()) break
  }
  return shown
}

/** The widest of [widths] made narrower, all to the same width, until they fit into [room]. */
internal fun cutToFit(widths: List<Int>, room: Int): List<Int> {
  if (widths.sum() <= room) return widths
  var left = room.coerceAtLeast(0)
  var cut = 0
  widths.sorted().forEachIndexed { place, width ->
    cut = left / (widths.size - place)
    if (width > cut) return widths.map { minOf(it, cut) }
    left -= width
  }
  return widths
}

/**
 * The south panel's buttons, right-aligned 12 apart (`DialogWrapper.BASE_BUTTON_GAP`), the default
 * one last on macOS and first elsewhere; always one row, see [buttonsThatFit]. [focused] starts
 * with the focus ring, as IntelliJ's `focusedOptionIndex`; Enter then presses that button, Escape
 * still cancels.
 */
@Composable
internal fun DialogButtons(
  actions: List<DialogAction>,
  modifier: Modifier = Modifier,
  focused: DialogAction? = null,
  /**
   * A [MessageDialog]'s buttons (`AlertDialog`): [alertButtonWidth] each and 18 apart, the buttons
   * panel's 12 between buttons plus their 3 insets.
   */
  alert: Boolean = false,
) {
  val measurer = rememberTextMeasurer()
  val labelStyle = LocalClientFonts.current.label()
  val density = LocalDensity.current
  val default = actions.firstOrNull() ?: return
  require(focused == null || focused in actions) { "The focused action must be one of the actions" }
  val focusRequester = remember { FocusRequester() }
  fun widthOf(button: ShownButton): Dp {
    val action = button.action ?: return arrowButtonWidth
    val text = measurer.stringWidth(action.label, labelStyle, density).dp
    val width = if (alert) alertButtonWidth(text) else buttonWidth(text)
    return if (button.options.isEmpty()) width else width + optionArrowWidth
  }
  val space = if (alert) 18.dp else 12.dp
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val room = constraints.maxWidth
    val gap = with(density) { space.roundToPx() }
    val fitting = buttonsThatFit(actions, room, gap) { with(density) { widthOf(it).roundToPx() } }
    val (arrows, buttons) = fitting.partition { it.action == null }
    val row = if (IS_MAC) buttons.drop(1) + buttons.first() else buttons
    // The arrow stands directly left of Cancel, or of the default without one.
    val cancel = row.find { it.action?.isCancel == true } ?: buttons.first()
    val place = row.indexOf(cancel)
    val shown = row.take(place) + arrows + row.drop(place)
    val full = shown.map { with(density) { widthOf(it).roundToPx() } }
    val widths = cutToFit(full, room - gap * (shown.size - 1))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(space, Alignment.End)) {
      shown.forEachIndexed { index, button ->
        // An action in a list: the list's button has the focus.
        val takesFocus = focused != null && (button.action === focused || focused in button.options)
        val sized =
          (if (alert || widths[index] < full[index])
              Modifier.width(with(density) { widths[index].toDp() })
            else Modifier)
            .then(if (takesFocus) Modifier.focusRequester(focusRequester) else Modifier)
        val options = button.options.mapIndexed { position, option -> option.row(position) }
        val action = button.action
        when {
          action == null -> ArrowButton(options, sized)
          options.isNotEmpty() ->
            OptionButton(
              action.label,
              options,
              sized,
              action.enabled,
              default = action === default,
              onClick = action.onClick,
            )
          action === default -> DefaultButton(action.label, sized, action.enabled, action.onClick)
          else -> OutlinedButton(action.label, sized, action.enabled, onClick = action.onClick)
        }
      }
    }
    if (focused != null) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
  }
}

/** The action in a button's list, with a line over all but the first (`addSeparator`). */
private fun DialogAction.row(position: Int) =
  PopupRow(
    null,
    label,
    header = "".takeIf { position > 0 },
    enabled = enabled,
    onChoose = onClick,
  )

/**
 * The dialog's own frame: background, rounded corners, also cut from the content, and outline.
 * Docked ([LocalDock]) it is a [dockedFrame].
 */
@Composable
internal fun Modifier.dialogFrame(
  background: Color = Islands.dialogBackground,
  outline: Color = DialogLook.outline,
): Modifier {
  LocalDock.current?.let {
    return dockedFrame(it, background, outline)
  }
  return clip(DialogLook.shape).background(background).border(1.dp, outline, DialogLook.shape)
}

/**
 * Measured on IntelliJ's "Open File or Project" dialog (Islands Dark, macOS, 2x screenshot), in dp
 * = pt. No theme keys: macOS draws the window's corners and border.
 */
internal object DialogLook {
  val width = 475.dp
  val maxHeight = 600.dp
  val shape = RoundedCornerShape(10.dp)

  /** No theme key: macOS draws this line around IntelliJ's window. The dark one is measured. */
  val outline
    get() = if (LafManager.currentTheme.isDark) Color(0xFF393B40) else Islands.popupBorder

  /**
   * The title strip, without the 1 line [DialogTitleBar] draws under it. Mac: the client's dialog
   * title bar is UIUtil.getTransparentTitleBarHeight (UIUtil.java:223-235), the theme key
   * `macOSWindow.Title.height` with default 29 on Big Sur and later, and that 29 already includes
   * the 1-unit line the client paints at its last row (ToolbarServiceImpl.kt:53-80). Ideate's value
   * is 28 because [DialogTitleBar] adds its own 1 line, so the two together are the client's 29.
   * Elsewhere HEADER_HEIGHT_NORMAL 40, HEADER_HEIGHT_COMPACT 32 (CustomWindowHeaderUtil). The main
   * window does not use this.
   */
  val titleHeight
    get() = if (IS_MAC) 28.dp else Islands.byDensity(40.dp, 32.dp)

  val titleInset = 12.dp // CustomHeader.H
  val sideInset = 14.dp
  // Above and below the center panel, between the two lines; ours, IntelliJ leaves it to each
  // dialog.
  val contentVertical = 12.dp
  /**
   * 15 / 11: IntelliJ's button slot sits 12 from the side and 8 from the bottom
   * (DialogWrapper.createSouthPanel: COMPACT's empty(8, 12), or NO_STYLE's emptyTop(8) inside the
   * root's createContentPaneBorder), and the drawn button is 3 inside its slot
   * (DarculaButtonPainter.getBorderInsets, JBInsets(3)). Ideate's buttons have no inset of their
   * own, so the 3 goes here.
   */
  val southPadding = PaddingValues(horizontal = 15.dp, vertical = 11.dp)
}

/**
 * IntelliJ's `DialogWrapper.DialogStyle`: COMPACT draws a line above the buttons, NO_STYLE none.
 */
enum class DialogStyle {
  COMPACT,
  NO_STYLE,
}
