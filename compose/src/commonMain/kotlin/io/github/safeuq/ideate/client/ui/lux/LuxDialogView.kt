package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxInputMethodEvent
import com.jetbrains.rd.ide.model.LxInputMethodEventType
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxMouseWheelEvent
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.session.OFF_WINDOW
import io.github.safeuq.ideate.client.session.PanelBuildTree
import io.github.safeuq.ideate.client.session.PanelChangesView
import io.github.safeuq.ideate.client.session.PanelConsole
import io.github.safeuq.ideate.client.session.PanelEditor
import io.github.safeuq.ideate.client.session.PanelLocal
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.changes.ChangesView
import io.github.safeuq.ideate.client.session.changes.CommitHold
import io.github.safeuq.ideate.client.session.changes.changesTree
import io.github.safeuq.ideate.client.ui.EditorActions
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import io.github.safeuq.ideate.client.ui.EditorView
import io.github.safeuq.ideate.client.ui.LocalBackHandler
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.LocalEditorTextInput
import io.github.safeuq.ideate.client.ui.LocalLandscapeRequest
import io.github.safeuq.ideate.client.ui.LocalPopupProperties
import io.github.safeuq.ideate.client.ui.PreviewEditor
import io.github.safeuq.ideate.client.ui.PreviewedReplacement
import io.github.safeuq.ideate.client.ui.ProjectTreeView
import io.github.safeuq.ideate.client.ui.SidewaysScroll
import io.github.safeuq.ideate.client.ui.ToolWindowToolbar
import io.github.safeuq.ideate.client.ui.TreeSpeedSearch
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.WindowLayerPopupHost
import io.github.safeuq.ideate.client.ui.component.ownsClipboard
import io.github.safeuq.ideate.client.ui.console.ConsoleEditor
import io.github.safeuq.ideate.client.ui.dialog.DialogTitleBar
import io.github.safeuq.ideate.client.ui.dialog.dialogFrame
import io.github.safeuq.ideate.client.ui.highlightsWithMarks
import io.github.safeuq.ideate.client.ui.keymap.keyCodeOf
import io.github.safeuq.ideate.client.ui.popup.PopupLayer
import io.github.safeuq.ideate.client.ui.previewAt
import io.github.safeuq.ideate.client.ui.rememberFieldFocus
import io.github.safeuq.ideate.client.ui.reportsFocus
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.ThemeKeys
import io.github.safeuq.ideate.client.ui.theme.ZoomedLayer
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import io.github.safeuq.ideate.client.ui.typingActions
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The backend's open windows: each dialog in its own window, oldest below, and the popups (a
 * combo's list, …) over the top dialog at the place the backend put them, e.g. Rename's Scope list
 * just under the Scope combo. A popup with no dialog open gets a window of its own, or is drawn by
 * the open Settings window ([popupsInDialog]). [overlays]: see [BackendOverlays].
 */
@Composable
fun LuxDialogs(state: SessionState, session: ClientSession, overlays: @Composable () -> Unit) {
  val dialogs = state.luxDialogs
  val windows = dialogs.filterNot { it.popup }
  val popups = dialogs.filter { it.popup }
  val top = windows.lastOrNull()
  val popup = dialogPopup(state, session, PopupOwner.LUX_DIALOG)
  for (dialog in windows) key(dialog.id) {
    val isTop = dialog === top
    // One call for both: another one would start with an empty picture as a second dialog opens or
    // closes, and the backend only sends what changes.
    LuxDialogWindow(
      dialog,
      session,
      if (isTop) popups else emptyList(),
      popup.takeIf { isTop },
    ) {
      if (isTop) overlays()
    }
  }
  val ownerless = if (top == null && popupsInDialog(state) == null) popups else emptyList()
  if (LocalPopupHost.current !== WindowLayerPopupHost) {
    for (popup in ownerless) key(popup.id) { LuxOwnerlessPopup(popup, session) }
    return
  }
  // In the window (Android, tests) a focusable Compose Popup is modal and eats the outside press.
  // The client's popup is a window of its own: the press reaches the main window and the popup,
  // losing the focus, closes. PopupLayer does both, keys still go to the popup (issue 453).
  // Also with no popup: a layer that goes on the press takes the button's click along (issue 578).
  val (focusable, others) = ownerless.partition { it.focusableWindowState }
  PopupLayer(
    cancelOnClickOutside = true,
    onCancel = { for (popup in focusable) closeWindow { session.luxEvent(popup.id, it) } },
  ) {
    for (popup in focusable) key(popup.id) { LuxPopupInWindow(popup, session) }
  }
  for (popup in others) key(popup.id) { LuxOwnerlessPopup(popup, session) }
}

/** The dialog window that draws the backend's popups and menus; see [topmostDialog]. */
internal enum class PopupOwner {
  LUX_DIALOG,
  SETTINGS,
}

/**
 * The topmost open dialog, which draws the backend's list popups and menu ([BackendOverlays]): the
 * main window's would be under it (issues 564 and 580). Null: no dialog is open, the main window
 * draws them.
 */
internal fun topmostDialog(state: SessionState): PopupOwner? =
  when {
    state.luxDialogs.any { !it.popup } -> PopupOwner.LUX_DIALOG
    state.settings != null -> PopupOwner.SETTINGS
    else -> null
  }

/** The newest backend popup over a dialog; [cancel] closes it. */
internal class DialogPopup(
  /** A press beside the dialog closes it too (issue 581). */
  val cancelOnClickOutside: Boolean,
  /** It has the keyboard, so Escape reaches it by itself. */
  val isFocused: Boolean,
  val cancel: () -> Unit,
)

/**
 * The popup that Escape and Back close before [dialog], e.g. the red balloon at a wrong value; null
 * when [dialog] draws none (issue 834).
 */
internal fun dialogPopup(
  state: SessionState,
  session: ClientSession,
  dialog: PopupOwner,
): DialogPopup? {
  if (topmostDialog(state) != dialog) return null
  val popup = state.backendPopups.lastOrNull { !it.atCaret } ?: return null
  val settings = popup.model.settings
  if (!settings.cancelKeyEnabled) return null
  return DialogPopup(popup.cancelOnClickOutside, settings.isFocused) { session.popupCancel(popup) }
}

/**
 * Escape closes [popup] and not the dialog under it, as `StackingPopupDispatcherImpl` gives the key
 * to the popup first.
 */
internal fun Modifier.escapeCloses(popup: DialogPopup?): Modifier =
  if (popup == null || popup.isFocused) this
  else
    onPreviewKeyEvent { event ->
      val escape = event.key == Key.Escape && event.type == KeyEventType.KeyDown
      if (escape) popup.cancel()
      escape
    }

/**
 * Fills the window while [popup] is open, for a dialog that is centred in it: Compose takes a press
 * outside a dialog's content as one beside the dialog, also on the part of a popup that reaches
 * over the dialog's edge (issue 583). In JetBrains Client the popup is a window of its own. A press
 * beside both comes to the popups' own layer, which closes them by [closedByPress].
 */
internal fun Modifier.reachesPopup(popup: DialogPopup?): Modifier =
  if (popup == null) this else fillMaxSize()

/**
 * The dialog that draws the backend's Lux popups: [topmostDialog] on Android, where a dialog is a
 * window over the activity's. Null on the desktop: there each Lux popup is a window of its own,
 * over all of them.
 */
@Composable
internal fun popupsInDialog(state: SessionState): PopupOwner? =
  if (LocalPopupHost.current === WindowLayerPopupHost) topmostDialog(state) else null

/** [LuxOwnerlessPopup] drawn in the window, in [PopupLayer]. */
@Composable
private fun LuxPopupInWindow(popup: LuxDialog, session: ClientSession) {
  val density = luxDensity(LocalDensity.current).density
  fun send(event: LxEvent) = session.luxEvent(popup.id, event)
  LocalBackHandler.current(true) { closeWindow(::send) }
  KeepInWindow(popup, density, session)
  Box(Modifier.fillMaxSize()) {
    Box(
      Modifier.offset {
          IntOffset((popup.x * density).roundToInt(), (popup.y * density).roundToInt())
        }
        .dialogFrame(Islands.islandBackground),
    ) {
      LuxSurface(popup, session, 1f, ::send, softKeyboard = false)
    }
  }
}

/**
 * A popup with no dialog open (a tooltip over a panel, the Git branches list), in a window of its
 * own at the backend's position, as JetBrains Client's `LuxFrontendWindow` does: a `Dialog` here
 * would cover the whole window, the panel under the still mouse would get a pointer exit, the
 * backend would hide its tooltip, the panel would get the enter back and the backend would show it
 * again, about every 0.75 s. [LuxDialogs] is at the root of the client screen, so the anchor is the
 * window's top left and the backend's position (its pixels in the window) is added to it.
 */
@Composable
private fun LuxOwnerlessPopup(popup: LuxDialog, session: ClientSession) {
  val density = luxDensity(LocalDensity.current).density
  fun send(event: LxEvent) = session.luxEvent(popup.id, event)
  AppPopup(
    position =
      object : PopupPositionProvider {
        override fun calculatePosition(
          anchorBounds: IntRect,
          windowSize: IntSize,
          layoutDirection: LayoutDirection,
          popupContentSize: IntSize,
        ) =
          IntOffset(
            anchorBounds.left + (popup.x * density).roundToInt(),
            anchorBounds.top + (popup.y * density).roundToInt(),
          )
      },
    // As JetBrains Client: no close on an outside click. A focusable popup closes when its window
    // loses the focus (WindowPopupHost); the backend closes the others (a tooltip on mouse exit).
    onDismissRequest = if (popup.focusableWindowState) ({ closeWindow(::send) }) else null,
    focusable = popup.focusableWindowState,
  ) {
    Box(Modifier.dialogFrame(Islands.islandBackground)) {
      LuxSurface(popup, session, 1f, ::send, softKeyboard = false)
    }
  }
}

/**
 * One backend dialog: [DialogTitleBar], then the content the backend paints, replayed onto a
 * bitmap, with [popups] over it. A backend pixel is a dp; a dialog wider than the screen is scaled
 * down to fit (see [dialogFit]), and input scaled back.
 */
@Composable
private fun LuxDialogWindow(
  dialog: LuxDialog,
  session: ClientSession,
  popups: List<LuxDialog>,
  /** See [dialogPopup]. */
  popup: DialogPopup?,
  overlays: @Composable () -> Unit,
) {
  fun send(event: LxEvent) = session.luxEvent(dialog.id, event)
  // The screen's, read outside the dialog: inside, the soft keyboard takes from the height.
  val screen = LocalWindowInfo.current.containerSize
  LocalDialog.current(
    popup?.cancel ?: { closeWindow(::send) },
    DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnClickOutside = popup?.cancelOnClickOutside ?: (dialog.popup || !dialog.modal),
    ),
    true,
  ) {
    val isDocked = LocalDock.current != null
    BoxWithConstraints(
      Modifier.escapeCloses(popup).reachesPopup(popup),
      contentAlignment = if (isDocked) Alignment.BottomCenter else Alignment.Center,
    ) {
      val scope = rememberCoroutineScope()
      val input = remember(dialog.id) { DialogRowInput(dialog, scope, ::send) }
      val parts = remember(dialog.id) { DialogParts(input) }
      val luxDensity = luxDensity(LocalDensity.current).density
      val factor = luxDensity / LocalDensity.current.density
      val room = (maxWidth.value - if (isDocked) 0f else 16f) / factor
      val least = leastFit(IdeScale.factor)
      val fit = dialogFit(room, dialog.width, least)
      LaunchedEffect(dialog, room, least) {
        if (!dialog.popup && room >= 1) session.luxDialogRoom(dialog, DialogWidths(room, least))
      }
      // Sideways when the dialog is cut off on an upright screen, and then until it closes: turned,
      // it is laid out anew, which mustn't turn it back. Example on a 393 dp wide phone: Tag with a
      // long path (665 dp, 499 dp at the least scale) turns it; Rename (358 dp) doesn't, nor does
      // Update Project (594 dp), which only has its buttons too far right.
      val upright = screen.width <= screen.height
      var sideways by remember(dialog.id) { mutableStateOf(false) }
      if (upright && !sideways && !dialog.popup && isCutOff(dialog, DialogWidths(room, least)))
        SideEffect { sideways = true }
      LocalLandscapeRequest.current(sideways)
      // As wide as the backend laid the dialog out; the title row mustn't widen it.
      // Docked, the frame shows beside a narrower dialog: in the dialog's own colour.
      val background =
        dialog.buttons.background?.takeIf { isDocked }
          ?: if (dialog.popup) Islands.islandBackground else Islands.dialogBackground
      val painted = dialog.buttons.shown
      val row =
        remember(painted, dialog.width, dialog.height, room, fit) {
          if (dialog.popup || dialog.width * fit <= room + 0.5f) null
          else dialogRow(painted, dialog.width.toFloat(), dialog.height.toFloat(), room / fit)
        }
      SideEffect { input.row = row }
      Column(
        // Docked, a dialog narrower than the screen stands in the middle of the frame.
        (if (isDocked) Modifier.fillMaxWidth()
          else Modifier.width((min(dialog.width * fit, room) * factor).dp))
          .dialogFrame(background),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        if (!dialog.popup && !dialog.undecorated) DialogTitleBar(dialog.title)
        // A finger pans the dialog only while that is wider or taller than its room, e.g. over the
        // soft keyboard: else its drag is the backend's, as a mouse's always is.
        val vertical = rememberScrollState()
        val horizontal = rememberScrollState()
        // When the room gets lower, or the caret moves, the text field's caret stays in view.
        val caret = dialog.caret
        val scale = fit * luxDensity
        LaunchedEffect(caret, vertical.viewportSize, horizontal.viewportSize) {
          if (caret == null) return@LaunchedEffect
          vertical.showCaret(caret.y, caret.height, scale)
          horizontal.showCaret(caret.x, caret.width, scale)
        }
        Box(
          Modifier.weight(1f, fill = false)
            .verticalScroll(vertical, enabled = vertical.maxValue > 0)
            .horizontalScroll(horizontal, enabled = horizontal.maxValue > 0),
        ) {
          Box(if (row == null) Modifier else Modifier.cutBelow(row.top * fit * luxDensity)) {
            LuxSurface(
              dialog,
              session,
              fit,
              input::send,
              softKeyboard = !dialog.popup,
              parts = parts,
            )
          }
          for (popup in popups) key(popup.id) {
            // A list of a button in the row opens where that button stands now.
            val shift = remember(popup.id) { input.shift }
            // The row doesn't scroll sideways with the content.
            val moved = shift?.let { (it * scale).roundToInt() + horizontal.value } ?: 0
            LuxPopup(popup, dialog, fit, session, moved)
          }
        }
        if (row != null) DialogButtonRow(dialog, row, parts, fit)
      }
      overlays()
    }
  }
}

/**
 * The scale for a dialog [dialogWidth] dp wide in [room] dp: whole when it fits, shrunk to fit when
 * not, but never below [least]; past that the content pans. Examples for a phone with 395 dp of
 * room: Rename (358 dp) 1, IntelliJ's alert (440 dp) 0.9, Refactoring's "Error" with a long jar
 * path (1920 dp, the whole screen the backend was told about) 0.75, so 1,440 dp to pan across.
 */
internal fun dialogFit(room: Float, dialogWidth: Int, least: Float = LEAST_FIT): Float =
  if (dialogWidth == 0) 1f else (room / dialogWidth).coerceIn(least, 1f)

/** Whether a dialog [dialogWidth] dp wide is cut off in [room] dp even at [least]. */
internal fun clipped(room: Float, dialogWidth: Int, least: Float): Boolean =
  dialogWidth * least > room

/**
 * Whether something in [dialog] is out of sight in [widths] even with its buttons moved. False
 * until the backend has painted it at the width it has there.
 */
private fun isCutOff(dialog: LuxDialog, widths: DialogWidths): Boolean {
  val width = dialog.width.toFloat()
  if (!clipped(widths.room, dialog.width, widths.least)) return false
  if (dialog.fittedTo != widths || abs(dialog.buttons.paintedWidth - width) > 0.5f) return false
  val room = widths.room / widths.least
  return !fitsWithMovedButtons(dialog.buttons.shown, width, dialog.height.toFloat(), room)
}

/**
 * How wide a dialog is laid out in a window with [room] backend pixels, drawn no smaller than at
 * [least]. One that would still be cut off gets the window's width, as if that were the screen, so
 * its text wraps. The backend's minimum still wins, e.g. for a message that can't wrap; that one
 * pans. Example in a window 413 dp wide, with 397 of room: the decompiler's licence dialog asks for
 * 555, 416 at the least scale, and gets 397; IntelliJ's alert keeps its 440 and is scaled.
 */
internal data class DialogWidths(val room: Float, val least: Float) {
  fun widthFor(preferred: Int): Int =
    if (clipped(room, preferred, least)) room.toInt() else preferred
}

/**
 * [LEAST_FIT] at Zoom IDE's [zoom]: the text is larger already, so it may shrink further and stay
 * as readable, e.g. to 0.5 at 150 %.
 */
internal fun leastFit(zoom: Float): Float = LEAST_FIT / zoom.coerceAtLeast(1f)

/** About 10 dp text from IntelliJ's 13: still readable. */
internal const val LEAST_FIT = 0.75f

/**
 * [popup] over its [owner], a dialog or a Settings page, at the backend's offset between the two,
 * scaled as the dialog is. Example: Rename at (282, 242) and its Scope list at (290, 467) put the
 * list 8 dp right of and 225 dp below the content's top left. It takes no soft keyboard: the combo
 * keeps the focus.
 */
@Composable
private fun LuxPopup(
  popup: LuxDialog,
  owner: LuxDialog,
  fit: Float,
  session: ClientSession,
  shift: Int = 0,
) {
  val density = luxDensity(LocalDensity.current).density
  fun send(event: LxEvent) = session.luxEvent(popup.id, event)
  KeepInWindow(popup, fit * density, session)
  Popup(
    offset =
      IntOffset(
        ((popup.x - owner.x) * fit * density).roundToInt() + shift,
        ((popup.y - owner.y) * fit * density).roundToInt(),
      ),
    onDismissRequest = if (popup.focusableWindowState) ({ closeWindow(::send) }) else null,
    properties =
      LocalPopupProperties.current(PopupProperties(focusable = popup.focusableWindowState)),
  ) {
    ZoomedLayer {
      Box(Modifier.dialogFrame(Islands.islandBackground)) {
        LuxSurface(popup, session, fit, ::send, softKeyboard = false)
      }
    }
  }
}

/** Has the backend lay [popup] out no higher than the window; [scale] px are a backend pixel. */
@Composable
private fun KeepInWindow(popup: LuxDialog, scale: Float, session: ClientSession) {
  val height = (LocalWindowInfo.current.containerSize.height / scale).toInt()
  LaunchedEffect(popup, height) { if (height > 0) session.luxPopupRoom(popup, height) }
}

/** The window's close button: Swing gets WINDOW_CLOSING and the dialog its Cancel; Escape too. */
internal fun closeWindow(send: (LxEvent) -> Unit) {
  send(LxWindowEvent(LxWindowEventType.Closing, null))
  sendKey(send, KEY_ESCAPE, '\u001b', 0)
}

/** [dialog]'s bitmap and a counter that changes whenever a batch of draw operations was painted. */
internal class LuxFrame(val bitmap: ImageBitmap, private val paintedCount: IntState) {
  val painted: Int
    get() = paintedCount.intValue
}

/**
 * The backend's draw operations for [dialog], replayed onto a bitmap of the panel's size; null
 * until the session has its images. [LuxSurface] shows it whole, the stacked Build window cuts the
 * toolbar buttons out of it ([LuxCell]).
 */
@Composable
internal fun rememberLuxFrame(
  dialog: LuxDialog,
  session: ClientSession,
  onNewBitmap: (() -> Unit)?,
  /** Told of the buttons painted; see [LuxButtons]. */
  buttons: LuxButtons? = null,
): LuxFrame? {
  val images = session.luxImages ?: return null
  val density = luxDensity(LocalDensity.current)
  val fonts = LocalClientFonts.current
  val fontResolver = LocalFontFamilyResolver.current
  val painter =
    remember(dialog.id) {
      LuxPainter(
        images,
        fonts,
        fontResolver,
        density,
        dialog.graphicsState,
        dialog.diffBase,
        dialog.handles,
        buttons,
      )
    }
  val pixelSize =
    IntSize(
      (dialog.width * density.density).roundToInt().coerceAtLeast(1),
      (dialog.height * density.density).roundToInt().coerceAtLeast(1),
    )
  // A new size starts from the old pixels, so the panel keeps its picture until the backend has
  // painted it again at that size instead of showing an empty bitmap (a flicker while a tool window
  // page slides and its rounded corners come and go).
  var previous by remember(dialog.id) { mutableStateOf<ImageBitmap?>(null) }
  val bitmap =
    remember(dialog.id, pixelSize) {
      ImageBitmap(pixelSize.width, pixelSize.height).also { next ->
        previous?.let { GraphicsCanvas(next).drawImage(it, Offset.Zero, Paint()) }
      }
    }
  SideEffect { previous = bitmap }
  val painted = remember { mutableIntStateOf(0) }
  LaunchedEffect(bitmap) { onNewBitmap?.invoke() }
  LaunchedEffect(dialog.version, bitmap) {
    val canvas = GraphicsCanvas(bitmap)
    while (true) {
      val batch = dialog.nextBatch() ?: break
      painter.paint(canvas, density.density, batch)
    }
    painted.intValue++
    buttons?.publish()
  }
  return LuxFrame(bitmap, painted)
}

/**
 * [dialog]'s content: the backend's draw operations replayed onto a bitmap, and input sent back.
 */
@Composable
internal fun LuxSurface(
  dialog: LuxDialog,
  session: ClientSession,
  fit: Float,
  send: (LxEvent) -> Unit,
  softKeyboard: Boolean,
  /** A pane, not a window: it doesn't take the focus by itself. */
  pane: Boolean = false,
  /**
   * Called when the surface starts over on an empty bitmap of a new size. The backend then repaints
   * only what moved, so a pane asks it for a whole frame here, as JetBrains Client's
   * `LuxFrontendPanelAdapter.forceHostToRepaint` does.
   */
  onNewBitmap: (() -> Unit)? = null,
  /** What a row of buttons cut out of the dialog needs; see [DialogButtonRow]. */
  parts: DialogParts? = null,
) {
  val frame =
    rememberLuxFrame(dialog, session, onNewBitmap, dialog.buttons.takeIf { parts != null })
      ?: return
  if (parts != null) SideEffect { parts.frame = frame }
  val painted = frame.painted
  val bitmap = frame.bitmap
  LuxScale {
    LuxContent(dialog, bitmap, painted, fit, send, softKeyboard, pane, parts)
  }
}

@Composable
private fun LuxContent(
  dialog: LuxDialog,
  bitmap: ImageBitmap,
  painted: Int,
  fit: Float,
  send: (LxEvent) -> Unit,
  softKeyboard: Boolean,
  pane: Boolean,
  parts: DialogParts?,
) {
  val clipboard = LocalClipboardManager.current
  val keyboard = remember(dialog.id) { LuxKeyboard(send) { clipboard.getText()?.text } }
  val textInput = LocalEditorTextInput.current
  // The soft keyboard only while a text field has the focus: the backend then reports where its
  // caret is (`inputLocation`), as JetBrains Client turns input methods on and off with it. And
  // only after a tap on a text (issue 782): a tap on the line numbers sets the caret as well. The
  // canvas stays the same, so it keeps the focus; the keyboard connects when its modifier is added.
  // A dialog that opens with a text field in focus has it from the start, as Ideate's own have.
  var textTapped by remember(dialog.id) { mutableStateOf(!pane) }
  val wantsKeyboard = softKeyboard && dialog.acceptsText && textTapped
  val scope = rememberCoroutineScope()
  val keyboardRoom = WindowInsets.ime
  val screenDensity = LocalDensity.current
  val focus = remember(dialog.id) { parts?.focus ?: FocusRequester() }
  // As LuxFrontendPanel.setFocusable: LuxEventSynchronizer.mousePressed asks for the focus on every
  // press, and Swing gives it to a focusable panel only.
  Box(
    Modifier.luxPointer(
      dialog,
      fit,
      send,
      focus.takeIf { dialog.focusable },
      // Back had closed the keyboard: the input session would open it again on any tap.
      // shortcut: a floating keyboard takes no room, so a tap beside the text closes it.
      onPress = { if (keyboardRoom.getBottom(screenDensity) == 0) textTapped = false },
      onTap = { heldMillis ->
        scope.launch {
          delay(CURSOR_WAIT_MILLIS - heldMillis)
          if (dialog.overText) textTapped = true
        }
      },
    ),
  ) {
    LuxCanvas(
      dialog,
      bitmap,
      painted,
      fit,
      keyboard,
      focus,
      if (wantsKeyboard) textInput(keyboard) else Modifier,
      takeFocus = !pane,
    )
  }
}

/**
 * Pointer input for [dialog]'s content, sent to the backend in its pixels. It sits outside the
 * canvas whose modifiers change when the soft keyboard comes or goes, so a gesture goes on: e.g. a
 * finger pressing a checkbox while a text field had the focus, then panning.
 */
internal fun Modifier.luxPointer(
  dialog: LuxDialog,
  fit: Float,
  send: (LxEvent) -> Unit,
  focus: FocusRequester?,
  /**
   * Where the pointer's top-left corner is in the panel, in backend pixels: a cell cut out of it.
   */
  origin: IntOffset = IntOffset.Zero,
  onPress: () -> Unit = {},
  /** A click or tap, with how long the button or finger was down. */
  onTap: (heldMillis: Long) -> Unit = {},
): Modifier =
  pointerInput(dialog.id, fit, origin) {
    val toBackend = 1f / (density * fit)
    var lastPress = 0L
    var lastPressAt = Offset.Zero
    var clicks = 0
    var downAt = Offset.Zero
    var inside = false
    // The mouse's last place, in the panel's units. Compose repeats a move at the same place when
    // something under the still pointer changes; AWT doesn't, and IntelliJ takes it for a new move:
    // `HelpTooltip.mouseMoved` shows a button's tooltip again, over the list that the button's
    // click just opened (issue 873).
    var mouseAt: IntOffset? = null
    var panned = false
    // A finger's press isn't sent until it is a tap, a long press or a drag: a finger that scrolls
    // must not move the caret, which would open the keyboard (issue 698).
    var pressHeld = false
    var pressTime = 0L
    // The finger scrolls, as `TouchScroll` takes it: the finger's last place that was sent.
    var scrolling = false
    var scrolledTo = Offset.Zero
    // Until when what the finger threw may roll on (uptime millis).
    var rollsUntil = 0L
    val speed = VelocityTracker()
    // The pressed button, AWT's numbering: BUTTON3 for a right click, so the backend's
    // PopupHandler opens its menu, e.g. a commit's in the Git log.
    var button = BUTTON1
    // A finger held still on its press: when the long press is due (uptime millis), and whether
    // it was sent as a right click, which opens the backend's context menu.
    var pressDeadline: Long? = null
    var lastEventTime = 0L
    var longPressed = false
    // An event that came just after the long press was due: handled after it.
    var waiting: PointerEvent? = null
    try {
      awaitPointerEventScope {
        while (true) {
          // After the pan around the content, which takes a finger's drag once it passes the
          // touch slop.
          val deadline = pressDeadline
          val event =
            waiting?.also { waiting = null }
              ?: if (deadline == null) awaitPointerEvent(PointerEventPass.Final)
              else
                withTimeoutOrNull(maxOf(1L, deadline - lastEventTime)) {
                  awaitPointerEvent(PointerEventPass.Final)
                }
                  // A busy device: the timer is up, but the finger's move may wait behind it. Its
                  // own time says whether it came before the long press was due (issue 894).
                  ?: withTimeoutOrNull(LATE_EVENT_MILLIS) {
                      awaitPointerEvent(PointerEventPass.Final)
                    }
                    ?.let { late ->
                      late.takeIf { it.changes.first().uptimeMillis < deadline }
                        ?: null.also { waiting = late }
                    }
          if (event == null) {
            // The long press: let go of the left press without a click (the row stays selected),
            // then right click at the press point. The left button is let go outside the window: a
            // button runs its action on the release (`ActionButton.processMouseEvent`) unless the
            // pointer left it, and AWT sends that exit first. Without a drag there, which would
            // select a text from the press point on.
            pressDeadline = null
            longPressed = true
            pressHeld = false
            val pressX = origin.x + (downAt.x * toBackend).roundToInt()
            val pressY = origin.y + (downAt.y * toBackend).roundToInt()
            if (focus != null) runCatching { focus.requestFocus() }
            send(
              LxMouseEvent(
                LxMouseEventType.Pressed,
                pressX,
                pressY,
                dialog.x + pressX,
                dialog.y + pressY,
                clicks,
                true,
                BUTTON1,
                false,
                BUTTON1_DOWN,
              ),
            )
            for ((type, pressedButton, popupTrigger) in touchLongPressEvents()) {
              button = pressedButton
              val x = if (pressedButton == BUTTON1) OFF_WINDOW else pressX
              val y = if (pressedButton == BUTTON1) OFF_WINDOW else pressY
              send(
                LxMouseEvent(
                  type,
                  x,
                  y,
                  dialog.x + x,
                  dialog.y + y,
                  if (pressedButton == BUTTON1) clicks else 1,
                  true,
                  pressedButton,
                  popupTrigger,
                  if (type == LxMouseEventType.Pressed) downMask(pressedButton) else 0,
                ),
              )
            }
            continue
          }
          val change = event.changes.firstOrNull() ?: continue
          lastEventTime = change.uptimeMillis
          if (longPressed) {
            // Moves after the long press are ignored, so the menu isn't dragged over; the
            // release only leaves.
            if (event.type == PointerEventType.Release) {
              longPressed = false
              button = BUTTON1
              inside = false
              val x = origin.x + (change.position.x * toBackend).roundToInt()
              val y = origin.y + (change.position.y * toBackend).roundToInt()
              send(
                LxMouseEvent(
                  LxMouseEventType.Exited,
                  x,
                  y,
                  dialog.x + x,
                  dialog.y + y,
                  0,
                  true,
                  button,
                  false,
                  0,
                ),
              )
            }
            event.changes.forEach { it.consume() }
            continue
          }
          val x = origin.x + (change.position.x * toBackend).roundToInt()
          val y = origin.y + (change.position.y * toBackend).roundToInt()
          val touch = change.type == PointerType.Touch
          if (event.type == PointerEventType.Press) downAt = change.position
          // Also for a quick swipe that comes without a move: the long press after it chose a row
          // (issue 894).
          if (event.type == PointerEventType.Release) pressDeadline = null
          if (touch) speed.addPointerInputChange(change)
          val downX = origin.x + (downAt.x * toBackend).roundToInt()
          val downY = origin.y + (downAt.y * toBackend).roundToInt()
          // xAbs/yAbs: the point on the screen the backend was told about.
          // AWT's MouseWheelEvent: WHEEL_UNIT_SCROLL (0), 3 lines a notch, rotation +1 = down.
          fun wheel(rotation: Int, precise: Double) =
            send(
              LxMouseWheelEvent(
                0,
                3,
                rotation,
                precise,
                LxMouseEventType.Wheel,
                x,
                y,
                dialog.x + x,
                dialog.y + y,
                0,
                touch,
                0,
                false,
                0,
              ),
            )
          // `TouchScrollUtil`: a finger's scroll in pixels, sideways with Shift. All at the point
          // it started on, so the same text scrolls when the finger leaves it.
          fun touchScroll(type: Int, pixels: Int, sideways: Boolean = false) =
            send(
              LxMouseWheelEvent(
                type,
                1,
                pixels,
                pixels.toDouble(),
                LxMouseEventType.Wheel,
                downX,
                downY,
                dialog.x + downX,
                dialog.y + downY,
                0,
                true,
                0,
                false,
                if (sideways) SHIFT else 0,
              ),
            )
          fun scrollToFinger() {
            val movedBy = (scrolledTo - change.position) * toBackend
            // A wheel moves a diagram by whole lines; the rest of the way waits for the next one.
            val type = if (dialog.scrollsByWheelOnly) WHEEL_UNITS else TOUCH_UPDATE
            val unit = if (dialog.scrollsByWheelOnly) WHEEL_LINE else 1
            val down = (movedBy.y / unit).toInt()
            val right = (movedBy.x / unit).toInt()
            if (down != 0) touchScroll(type, down)
            if (right != 0) touchScroll(type, right, sideways = true)
            scrolledTo -= Offset(right * unit / toBackend, down * unit / toBackend)
          }
          // `TouchScroll.FlingManager` throws the text 40 times as far as the last step alone, from
          // 3
          // pixels on. A late step can be many pixels long, so the last one says how far the finger
          // went in 1/60 s: 1200 pixels a second is a step of 20, a finger that stopped is none.
          fun lastStep(pixelsPerSecond: Float, sideways: Boolean) {
            val step = -(pixelsPerSecond * toBackend / 60).roundToInt()
            if (abs(step) >= FLING_FROM) {
              touchScroll(TOUCH_UPDATE, step, sideways)
              rollsUntil = change.uptimeMillis + ROLL_MILLIS
            } else {
              touchScroll(TOUCH_UPDATE, 1, sideways)
              touchScroll(TOUCH_UPDATE, -1, sideways)
            }
          }
          fun mouse(
            type: LxMouseEventType,
            count: Int,
            modifiers: Int,
            atX: Int = x,
            atY: Int = y,
            popupTrigger: Boolean = false,
          ) =
            send(
              LxMouseEvent(
                type,
                atX,
                atY,
                dialog.x + atX,
                dialog.y + atY,
                count,
                touch,
                button,
                popupTrigger,
                modifiers,
              ),
            )
          // Relative to the press, as `LuxEventSynchronizer.mouseDragged` sends it.
          fun drag() =
            send(
              LxMouseEvent(
                LxMouseEventType.Dragged,
                x - downX,
                y - downY,
                dialog.x + x,
                dialog.y + y,
                clicks,
                touch,
                button,
                false,
                downMask(button),
              ),
            )
          fun press(popupTrigger: Boolean = false) {
            pressHeld = false
            if (focus != null) runCatching { focus.requestFocus() }
            mouse(LxMouseEventType.Pressed, clicks, downMask(button), downX, downY, popupTrigger)
          }
          fun beginScroll() {
            scrolling = true
            pressHeld = false
            scrolledTo = downAt
            if (dialog.scrollsByWheelOnly) return
            touchScroll(TOUCH_BEGIN, 1)
            touchScroll(TOUCH_BEGIN, 1, sideways = true)
          }
          when (event.type) {
            PointerEventType.Move ->
              if (panned) {
                // The dialog moves under the finger; the backend hears nothing.
              } else if (touch && change.isConsumed) {
                // The pan around the content took the finger: let go of a drag that had begun,
                // where nothing runs.
                if (!pressHeld && !scrolling)
                  mouse(LxMouseEventType.Released, clicks, 0, atX = OFF_WINDOW, atY = OFF_WINDOW)
                panned = true
                pressHeld = false
                scrolling = false
                pressDeadline = null
                inside = false
                mouse(LxMouseEventType.Exited, 0, 0)
              } else if (scrolling) {
                scrollToFinger()
              } else if (pressHeld) {
                if ((change.position - downAt).getDistance() > 8 * density) {
                  pressDeadline = null
                  // Everything scrolls, as in an app of the device, but what is there to be moved.
                  if (
                    dialog.overDivider || Offset(downX.toFloat(), downY.toFloat()) in dialog.handles
                  ) {
                    press()
                    drag()
                  } else {
                    beginScroll()
                  }
                }
              } else if (change.pressed) drag()
              else if (mouseAt != IntOffset(x, y)) mouse(LxMouseEventType.Moved, 0, 0)
            PointerEventType.Scroll -> {
              val delta = change.scrollDelta.y
              if (delta != 0f) wheel(if (delta > 0) 1 else -1, delta.toDouble())
            }
            PointerEventType.Enter -> {
              inside = true
              mouse(LxMouseEventType.Entered, 0, 0)
            }
            PointerEventType.Exit -> {
              inside = false
              mouse(LxMouseEventType.Exited, 0, 0)
            }
            PointerEventType.Press -> {
              panned = false
              scrolling = false
              // As in an Android list, a touch on what still rolls stops it (`FlingManager` does on
              // the begin) and scrolls on from there; it chooses nothing (issue 894).
              val stopsRoll =
                touch &&
                  change.uptimeMillis < rollsUntil &&
                  dialog.isPainting &&
                  Offset(downX.toFloat(), downY.toFloat()) !in dialog.handles
              rollsUntil = 0
              if (stopsRoll) {
                if (!inside) mouse(LxMouseEventType.Entered, 0, 0)
                inside = true
                beginScroll()
                event.changes.forEach { it.consume() }
                continue
              }
              // A finger has no hover: enter the window and move to the point first, as a mouse
              // would. Swing ignores a press in a window the pointer never entered, and
              // IntelliJ's
              // list popups (`ListPopupImpl.isMouseMoved`) take the first move only as a start,
              // so the move comes twice, 1 px apart along the row: e.g. (52, 140) then (53, 140)
              // selects the Scope list's item under the finger before the press.
              if (touch) {
                if (!inside) mouse(LxMouseEventType.Entered, 0, 0)
                inside = true
                mouse(LxMouseEventType.Moved, 0, 0, atX = if (x > 0) x - 1 else x + 1)
                mouse(LxMouseEventType.Moved, 0, 0)
              }
              val near = (change.position - lastPressAt).getDistance() < 8 * density
              clicks =
                if (near && change.uptimeMillis - lastPress < DOUBLE_CLICK_MILLIS) clicks + 1 else 1
              lastPress = change.uptimeMillis
              lastPressAt = change.position
              button = if (event.buttons.isSecondaryPressed) BUTTON3 else BUTTON1
              pressTime = change.uptimeMillis
              onPress()
              if (touch) {
                pressHeld = true
                pressDeadline = change.uptimeMillis + viewConfiguration.longPressTimeoutMillis
              } else {
                // AWT on macOS and Linux marks the press of a right click as the popup trigger; the
                // release and click that follow aren't (PopupHandler opens on the one marked).
                press(popupTrigger = button == BUTTON3)
              }
            }
            PointerEventType.Release ->
              if (scrolling) {
                scrolling = false
                inside = false
                scrollToFinger()
                // shortcut: a diagram stops with the finger; roll it on here if that is missed.
                if (!dialog.scrollsByWheelOnly) {
                  val velocity = speed.calculateVelocity()
                  lastStep(velocity.y, sideways = false)
                  lastStep(velocity.x, sideways = true)
                  // `JBScrollPane` passes an event of 0 pixels on; an end doesn't scroll by its 1.
                  touchScroll(TOUCH_END, 1)
                  touchScroll(TOUCH_END, 1, sideways = true)
                }
                mouse(LxMouseEventType.Exited, 0, 0)
              } else if (pressHeld && (change.position - downAt).getDistance() > 8 * density) {
                // It left without a move that tells where to: no caret and no selection.
                pressHeld = false
                inside = false
                mouse(LxMouseEventType.Exited, 0, 0)
              } else if (!panned) {
                if (pressHeld) press()
                mouse(LxMouseEventType.Released, clicks, 0)
                if ((change.position - downAt).getDistance() < 8 * density) {
                  mouse(LxMouseEventType.Clicked, clicks, 0)
                  if (button == BUTTON1) onTap(change.uptimeMillis - pressTime)
                }
                // The finger leaves, so nothing stays hovered. One move before that: a toolbar with
                // hidden buttons shows them when the pointer moves over its arrow
                // (`ActionToolbarImpl.showAutoPopup`), and the press above closed them again. In
                // IntelliJ the press goes to that popup, as it is a window over the arrow.
                if (touch) {
                  inside = false
                  mouse(LxMouseEventType.Moved, 0, 0)
                  mouse(LxMouseEventType.Exited, 0, 0)
                }
              }
            else -> Unit
          }
          // The first move after the pointer came in is always sent.
          mouseAt =
            IntOffset(x, y).takeUnless {
              event.type == PointerEventType.Enter || event.type == PointerEventType.Exit
            }
          event.changes.forEach { it.consume() }
        }
      }
    } finally {
      // The panel goes away under the mouse, e.g. a diff's pencil opens the file over it: no Exit
      // comes then, and the backend would keep the button's tooltip open (issue 705).
      if (inside)
        send(
          LxMouseEvent(
            LxMouseEventType.Exited,
            OFF_WINDOW,
            OFF_WINDOW,
            dialog.x + OFF_WINDOW,
            dialog.y + OFF_WINDOW,
            0,
            false,
            button,
            false,
            0,
          ),
        )
    }
  }

/**
 * What a finger's long press sends after its left press, as (type, button, popupTrigger): the left
 * button let go without a click, then a right click as AWT sends one on macOS and Linux, whose
 * marked press opens the backend's `PopupHandler` menu.
 */
internal fun touchLongPressEvents(): List<Triple<LxMouseEventType, Int, Boolean>> =
  listOf(
    Triple(LxMouseEventType.Released, BUTTON1, false),
    Triple(LxMouseEventType.Pressed, BUTTON3, true),
    Triple(LxMouseEventType.Released, BUTTON3, false),
    Triple(LxMouseEventType.Clicked, BUTTON3, false),
  )

/**
 * The pane's area in backend units (dp) from its position and size in pixels. Row 168: the size is
 * rounded down, the largest whole number of units that fits, so the panel's picture (units ×
 * density pixels) is never larger than the pane and isn't squeezed by a pixel. Example: 1001 px at
 * density 2 is 500 units, not 501. Left and top are rounded.
 */
internal fun paneArea(
  leftPx: Float,
  topPx: Float,
  widthPx: Int,
  heightPx: Int,
  density: Float,
): IntRect {
  val left = (leftPx / density).roundToInt()
  val top = (topPx / density).roundToInt()
  return IntRect(left, top, left + (widthPx / density).toInt(), top + (heightPx / density).toInt())
}

/**
 * The size a panel's bitmap is drawn at in its canvas, or null for its own size from the top-left
 * corner (row 168). Only a dialog fitted to a smaller screen (`fit` < 1) is scaled to the canvas.
 */
internal fun luxDrawSize(fit: Float, canvasSize: IntSize): IntSize? =
  if (fit >= 1f) null else canvasSize

@Composable
private fun LuxCanvas(
  dialog: LuxDialog,
  bitmap: ImageBitmap,
  painted: Int,
  fit: Float,
  keyboard: LuxKeyboard,
  focus: FocusRequester,
  textInput: Modifier,
  takeFocus: Boolean,
) {
  Canvas(
    Modifier.size((dialog.width * fit).dp, (dialog.height * fit).dp)
      .focusRequester(focus)
      .ownsClipboard(keyboard::cut, keyboard::copy, keyboard::pasteClipboard)
      .then(textInput)
      .focusable(dialog.focusable)
      .onKeyEvent { event -> keyboard.key(event) },
  ) {
    painted // read, so a painted batch redraws
    val drawSize = luxDrawSize(fit, IntSize(size.width.roundToInt(), size.height.roundToInt()))
    if (drawSize == null) drawImage(bitmap) else drawImage(bitmap, dstSize = drawSize)
  }
  if (takeFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/**
 * Keys for a backend dialog: hardware keys as AWT key events (`LxKeyEvent`, as `EventsKt.toLx`
 * converts them), and a soft keyboard's text through [EditorTextTarget], each character as a key
 * press. Example: `x` is `Pressed(VK_X = 88, 'x')`, `Typed(0, 'x')`, `Released(88, 'x')`.
 *
 * Pasted text goes in as one input method commit (`LxInputMethodEvent` Text with all of it
 * committed), as JetBrains Client sends an input method's text: e.g. `"fooBar"` arrives whole, and
 * a tab or newline in it is text, not a key. The paste shortcut (⌘V on a Mac, Ctrl+V elsewhere) and
 * the keyboard's Paste take [clipboardText], the device's clipboard, so a backend on another
 * machine never pastes its own.
 */
private class LuxKeyboard(
  private val send: (LxEvent) -> Unit,
  private val clipboardText: () -> String?,
) : EditorTextTarget {
  fun key(event: KeyEvent): Boolean {
    // Before anything is sent: the backend would zoom itself, the user's own IntelliJ setting
    // (D84).
    if (IdeScale.onKey(event)) return true
    val character = event.utf16CodePoint.takeIf { it in 32..<0xFFFF && it != 127 }?.toChar()
    val modifiers = modifiersOf(event)
    // AltGr (Ctrl+Alt on Windows and Linux) or ⌥ made the character, e.g. `[` on a German keyboard.
    // Alt+O is a button's shortcut and stays one.
    val isAltCharacter =
      character != null &&
        modifiers and ALT != 0 &&
        modifiers and META == 0 &&
        character !in 'a'..'z' &&
        character !in 'A'..'Z' &&
        character !in '0'..'9' &&
        character != ' '
    val types = character != null && (isAltCharacter || modifiers and (CTRL or META) == 0)
    // A key outside the table counts when it types something, e.g. `:`, or `é` with no code.
    val code = awtKeyCode(event.key) ?: if (types) keyCodeOf(event.key) ?: 0 else return false
    if (code == 'V'.code && modifiers == PASTE_MODIFIER) {
      if (event.type == KeyEventType.KeyDown) pasteClipboard()
      return true
    }
    when (event.type) {
      KeyEventType.KeyDown -> {
        send(LxKeyEvent(LxKeyEventType.Pressed, code, character ?: UNDEFINED_CHAR, 1, modifiers))
        if (types && character != null)
          // A Swing field takes no character typed with Alt alone.
          send(
            LxKeyEvent(
              LxKeyEventType.Typed,
              0,
              character,
              0,
              if (isAltCharacter) modifiers and SHIFT else modifiers,
            ),
          )
      }
      KeyEventType.KeyUp ->
        send(LxKeyEvent(LxKeyEventType.Released, code, character ?: UNDEFINED_CHAR, 1, modifiers))
      else -> return false
    }
    return true
  }

  override fun type(character: Char) {
    if (character == '\n') return enter()
    sendKey(send, awtKeyCodeFor(character), character, 0)
  }

  override fun enter() = sendKey(send, KEY_ENTER, '\n', 0)

  override fun backspace() = sendKey(send, KEY_BACKSPACE, '\b', 0)

  override fun delete() = sendKey(send, KEY_DELETE, '\u007f', 0)

  override fun paste(text: String) {
    if (text.isEmpty()) return
    send(LxInputMethodEvent(LxInputMethodEventType.Text, text, text.length, null, false))
  }

  override fun pasteClipboard() {
    clipboardText()?.let(::paste)
  }

  /** The platform's shortcut, as [selectAll]. */
  override fun copy() = sendKey(send, 'C'.code, 'c', PASTE_MODIFIER)

  override fun cut() = sendKey(send, 'X'.code, 'x', PASTE_MODIFIER)

  // The dialog's text is pixels here: the keyboard gets no context around the caret.
  override fun textBeforeCaret(count: Int) = ""

  override fun textAfterCaret(count: Int) = ""

  override fun selectedText() = ""

  /** The keyboard's Select all: the platform's shortcut, as the backend's text field takes it. */
  override fun selectAll() = sendKey(send, 'A'.code, 'a', PASTE_MODIFIER)
}

/** Pressed, Typed and Released, as AWT sends one key stroke (Enter, Escape, Backspace type too). */
private fun sendKey(send: (LxEvent) -> Unit, code: Int, character: Char, modifiers: Int) {
  send(LxKeyEvent(LxKeyEventType.Pressed, code, character, 1, modifiers))
  // A shortcut (Ctrl or ⌘ held) types nothing, as in AWT.
  if (modifiers and (CTRL or META) == 0)
    send(LxKeyEvent(LxKeyEventType.Typed, 0, character, 0, modifiers))
  send(LxKeyEvent(LxKeyEventType.Released, code, character, 1, modifiers))
}

private fun modifiersOf(event: KeyEvent): Int {
  var modifiers = 0
  if (event.isShiftPressed) modifiers = modifiers or SHIFT
  if (event.isCtrlPressed) modifiers = modifiers or CTRL
  if (event.isMetaPressed) modifiers = modifiers or META
  if (event.isAltPressed) modifiers = modifiers or ALT
  return modifiers
}

/**
 * AWT's `VK_` code for [character]: letters and digits as their upper-case code, else undefined.
 */
private fun awtKeyCodeFor(character: Char): Int =
  when (val upper = character.uppercaseChar()) {
    in 'A'..'Z',
    in '0'..'9' -> upper.code
    ' ' -> 32
    else -> 0
  }

/** AWT's `VK_` code for a Compose key; null for keys a dialog doesn't need. */
private fun awtKeyCode(key: Key): Int? =
  when (key) {
    Key.Enter,
    Key.NumPadEnter -> KEY_ENTER
    Key.Escape -> KEY_ESCAPE
    Key.Tab -> 9
    Key.Backspace -> KEY_BACKSPACE
    Key.Delete -> KEY_DELETE
    Key.DirectionLeft -> 37
    Key.DirectionUp -> 38
    Key.DirectionRight -> 39
    Key.DirectionDown -> 40
    Key.MoveHome -> 36
    Key.MoveEnd -> 35
    Key.Spacebar -> 32
    Key.ShiftLeft,
    Key.ShiftRight -> 16
    Key.CtrlLeft,
    Key.CtrlRight -> 17
    Key.AltLeft,
    Key.AltRight -> 18
    Key.MetaLeft,
    Key.MetaRight -> 157
    else -> KEY_CODES[key]
  }

private val KEY_CODES: Map<Key, Int> =
  (listOf(
        Key.A,
        Key.B,
        Key.C,
        Key.D,
        Key.E,
        Key.F,
        Key.G,
        Key.H,
        Key.I,
        Key.J,
        Key.K,
        Key.L,
        Key.M,
        Key.N,
        Key.O,
        Key.P,
        Key.Q,
        Key.R,
        Key.S,
        Key.T,
        Key.U,
        Key.V,
        Key.W,
        Key.X,
        Key.Y,
        Key.Z,
      )
      .mapIndexed { index, key -> key to 'A'.code + index } +
      listOf(
          Key.Zero,
          Key.One,
          Key.Two,
          Key.Three,
          Key.Four,
          Key.Five,
          Key.Six,
          Key.Seven,
          Key.Eight,
          Key.Nine,
        )
        .mapIndexed { index, key -> key to '0'.code + index } +
      listOf(Key.Minus to 45, Key.Period to 46, Key.Comma to 44, Key.Slash to 47, Key.Equals to 61))
    .toMap()

// java.awt.event.KeyEvent / InputEvent values (the backend turns these into AWT events).
internal const val KEY_ENTER = 10
internal const val KEY_ESCAPE = 27
private const val KEY_BACKSPACE = 8
private const val KEY_DELETE = 127
private const val UNDEFINED_CHAR = '￿'
private const val SHIFT = 64 // SHIFT_DOWN_MASK
internal const val CTRL = 128 // CTRL_DOWN_MASK
internal const val META = 256 // META_DOWN_MASK
internal const val ALT = 512 // ALT_DOWN_MASK
internal const val BUTTON1 = 1 // MouseEvent.BUTTON1
internal const val BUTTON1_DOWN = 1024 // BUTTON1_DOWN_MASK
private const val BUTTON3 = 3 // MouseEvent.BUTTON3
private const val BUTTON3_DOWN = 4096 // BUTTON3_DOWN_MASK

/** AWT's modifier for [button] held down, e.g. BUTTON3_DOWN_MASK while a right click is pressed. */
private fun downMask(button: Int) = if (button == BUTTON3) BUTTON3_DOWN else BUTTON1_DOWN

private const val DOUBLE_CLICK_MILLIS = 500L

/**
 * How long after a press the backend has told the pointer's shape ([LuxDialog.cursor]). shortcut:
 * on a slower connection the shape is still the one of the tap before, so the keyboard may need a
 * second tap; ask the backend at the press then.
 */
private const val CURSOR_WAIT_MILLIS = 200L

// Two frames, in which a late event of the finger comes.
private const val LATE_EVENT_MILLIS = 32L

/** `MouseWheelEvent.WHEEL_UNIT_SCROLL`, and how far a diagram goes for one, at any zoom. */
private const val WHEEL_UNITS = 0
private const val WHEEL_LINE = 20

// `TouchScrollUtil`'s scroll types.
private const val TOUCH_BEGIN = 2
private const val TOUCH_UPDATE = 3
private const val TOUCH_END = 4

/** `idea.inertial.touch.fling.pixelThreshold` */
private const val FLING_FROM = 3

/** `idea.inertial.smooth.scrolling.touch.duration` */
private const val ROLL_MILLIS = 1500

/** The platform's shortcut modifier, as for ⌘V / Ctrl+V and ⌘A / Ctrl+A. */
private val PASTE_MODIFIER = if (io.github.safeuq.ideate.client.ui.IS_MAC) META else CTRL

/**
 * A Project view pane the backend paints, e.g. the welcome project's "Projects and Files": its Lux
 * panel fills the tool window, as JetBrains Client's `BeneluxViewControl` lays it out. The session
 * hears the area's size and place, so the backend lays the panel out to fit and puts its popups
 * (New ▾) next to their buttons.
 */
@Composable
fun LuxPaneView(
  panel: LuxDialog,
  state: SessionState,
  onResize: (x: Int, y: Int, width: Int, height: Int) -> Unit,
  onRepaint: () -> Unit,
  send: (LxEvent) -> Unit,
  session: ClientSession,
  modifier: Modifier,
  /** Phone upright: see [stackedBuildView]. */
  portrait: Boolean = false,
  /** The sideways scroll of the page's place it is in, for the page swiper. */
  scroll: SidewaysScroll = remember { SidewaysScroll() },
  softKeyboardOpen: Boolean = WindowInsets.ime.getBottom(LocalDensity.current) > 0,
  /** The popups opened from the panel that are drawn in its window; see [popupsInDialog]. */
  popups: List<LuxDialog> = emptyList(),
) {
  val density = luxDensity(LocalDensity.current)
  val factor = density.density / LocalDensity.current.density
  val stacked = stackedBuildView(portrait, panel.locals)
  val strips = if (stacked) buildStrips(panel.locals) else null
  var area by remember { mutableStateOf(IntRect.Zero) }
  // Stacked: the backend is told the width of its toolbar strips only, or the whole width when
  // there is no left strip, so its own toolbar row on top stays whole (spec 2026-11-23).
  fun panelWidth() = if (strips != null && strips.left > 0) BUILD_STRIPS_WIDTH else area.width
  // While the soft keyboard is open for a text field of the panel, the panel keeps the height it
  // had and Ideate scrolls it to the caret. Made lower, the backend would lay it out again but not
  // scroll to the field, which would be cut off below. Example: a Settings page 600 high with its
  // field at 450, in the 280 the keyboard leaves.
  var heightBefore by remember(area.width) { mutableIntStateOf(0) }
  if (!softKeyboardOpen) heightBefore = area.height
  val keepsHeight = softKeyboardOpen && !stacked && panel.acceptsText && heightBefore > area.height
  val panelHeight = if (keepsHeight) heightBefore else area.height
  val vertical = rememberScrollState()
  // Also for another panel in the same place, e.g. the next diff tab's toolbar.
  LaunchedEffect(panel.id, area, stacked, panelHeight, vertical.value) {
    val width = panelWidth()
    val scrolled = (vertical.value / density.density).roundToInt()
    if (width > 0 && panelHeight > 0) onResize(area.left, area.top - scrolled, width, panelHeight)
  }
  LaunchedEffect(panel.caret, vertical.viewportSize, keepsHeight) {
    val caret = panel.caret
    if (keepsHeight && caret != null) vertical.showCaret(caret.y, caret.height, density.density)
  }
  var consoleShare by remember { mutableFloatStateOf(BUILD_CONSOLE_SHARE) }
  val pane = modifier.reportsFocus(panel.id, session.luxFocus, send).leavesOnUnusedEscape(panel)
  Box(
    // The pane a backend-painted toolbar is laid out in: a test reads its top-left from here and
    // clicks the backend's pixels relative to it (docs/plans/regression-tests.md, 2026-12-09).
    pane.testTag("LuxPane").onGloballyPositioned { coordinates ->
      // The whole pane, not the part on screen (boundsInWindow is cut at the window's edge): while
      // a
      // tool window page slides in or out the panel moves, it doesn't get narrower, so the backend
      // isn't asked to lay it out and paint it again on every frame.
      val topLeft = coordinates.positionInWindow()
      area =
        paneArea(
          topLeft.x,
          topLeft.y,
          coordinates.size.width,
          coordinates.size.height,
          density.density,
        )
    },
  ) {
    if (stacked) {
      // The buttons are cut out of the panel's bitmap and drawn in a row above the console and one
      // above the tree; the backend's own top row (Run's), if any, is drawn whole above both.
      val frame = rememberLuxFrame(panel, session, onRepaint)
      val anchor = { panelX: Int, panelY: Int ->
        if (area.height > 0) onResize(panelX, panelY, panelWidth(), area.height)
      }
      val consoleCells = stripCells(BUILD_CONSOLE_LABELS, strips!!.consoleLeft, strips.top)
      Column(Modifier.fillMaxSize()) {
        if (frame != null && strips.top > 0)
          LuxScale {
            BuildCellView(
              panel,
              frame,
              BuildCell(
                IdeateBundle.message("build.toolbar"),
                0,
                0,
                width = area.width,
                height = strips.top,
              ),
              send,
              anchor,
            )
          }
        SplitPane(
          stacked = true,
          proportion = consoleShare,
          onProportion = { consoleShare = it },
          modifier = Modifier.fillMaxWidth().weight(1f),
          // The line between console and tree is the border itself, as IntelliJ's OnePixelSplitter:
          // setDividerWidth(1) is unscaled, 1 Swing px, which is 1 dp (2 device px on a Mac), and
          // OnePixelDivider paints JBColor.border() = Borders.color.
          gap = 1.dp,
          gapColor =
            checkNotNull(ThemeKeys.color("Borders.color")) {
              "Borders.color is missing from the UI color table"
            },
          first = {
            Column(Modifier.fillMaxSize()) {
              if (frame != null) BuildToolbarRow(panel, frame, consoleCells, send, anchor)
              Box(Modifier.fillMaxWidth().weight(1f)) {
                for (local in panel.locals.filterIsInstance<PanelConsole>()) PanelLocalView(
                  local,
                  state,
                  session,
                  Modifier.fillMaxSize(),
                  scroll,
                )
              }
            }
          },
          second = {
            Column(Modifier.fillMaxSize()) {
              if (frame != null && strips.left > 0)
                BuildToolbarRow(
                  panel,
                  frame,
                  stripCells(BUILD_VIEW_LABELS, 0, strips.top),
                  send,
                  anchor,
                )
              for (local in panel.locals.filterIsInstance<PanelBuildTree>()) PanelLocalView(
                local,
                state,
                session,
                Modifier.fillMaxWidth().weight(1f),
                scroll,
              )
            }
          },
        )
      }
    } else {
      var place by remember { mutableStateOf(Offset.Zero) }
      DisposableEffect(scroll, panel) {
        scroll.painted = { down, dragX ->
          panel.handles.scrollsSideways((down - place) / density.density, toRight = dragX < 0)
        }
        onDispose { scroll.painted = null }
      }
      Box(Modifier.fillMaxSize().verticalScroll(vertical, enabled = vertical.maxValue > 0)) {
        Box(
          Modifier.fillMaxWidth().height((panelHeight * factor).dp).onGloballyPositioned {
            place = it.positionInRoot()
          },
        ) {
          LuxSurface(
            panel,
            session,
            1f,
            send,
            softKeyboard = true,
            pane = true,
            onNewBitmap = onRepaint,
          )
          // The controls the client draws itself (spec 7.2), at the bounds the backend laid out.
          for (local in panel.locals) {
            PanelLocalView(
              local,
              state,
              session,
              Modifier.offset((local.bounds.x * factor).dp, (local.bounds.y * factor).dp)
                .size((local.bounds.width * factor).dp, (local.bounds.height * factor).dp),
              scroll,
            )
          }
          for (popup in popups) key(popup.id) { LuxPopup(popup, panel, 1f, session) }
        }
      }
    }
  }
}

/**
 * Scrolls just enough that the caret, [size] long from [place] in backend pixels of [scale] px
 * each, shows with its field's edge.
 */
private suspend fun ScrollState.showCaret(place: Int, size: Int, scale: Float) {
  val start = ((place - CARET_MARGIN) * scale).toInt()
  val end = ((place + size + CARET_MARGIN) * scale).roundToInt()
  if (start < value) scrollTo(start)
  else if (end > value + viewportSize) scrollTo(end - viewportSize)
}

/** From a text field's caret to the outside of its border and focus ring, and a little free. */
private const val CARET_MARGIN = 10

/**
 * Phone upright (`ScreenLayout.PORTRAIT` and narrower than 600 dp; a tablet upright keeps the
 * backend's layout), any panel whose locals hold a build tree and a console (IntelliJ's
 * `BuildView`: the Build window, and the Run window for a Gradle or Maven task): Ideate lays it
 * out, the console on top and the tree below it, instead of the backend's tree-left, console-right.
 * The buttons are cut out of the Lux bitmap and drawn as rows ([BuildToolbarRow]), their places
 * taken from the locals' bounds ([buildStrips]); the bounds are not used to place the controls.
 */
internal fun stackedBuildView(portrait: Boolean, locals: List<PanelLocal>) =
  portrait && locals.any { it is PanelBuildTree } && locals.any { it is PanelConsole }

/**
 * The width the backend is told for a stacked panel with a left strip (the Build window), in dp,
 * seen on the Mac backend (spec 2026-11-23): the left toolbar strip (Rerun, Stop, Pin, Filter) 33
 * with its divider, the tree's least width 8, the console's strip (Soft-Wrap, Scroll to the End,
 * Clear All) 32 at the panel's right edge. At 65 (33 + 32) the tree's border and the console's own
 * area cover the left 9 dp of the console's strip, so its buttons were cut; at 73 they are whole. A
 * panel with no left strip (the Run window, tree `x=0`) is told its pane's whole width, so the
 * backend's toolbar row on top stays whole. ponytail: fixed numbers from one backend; read them
 * from the locals' bounds if a theme or scale changes them.
 */
internal const val BUILD_STRIPS_WIDTH = 73

/** The console's share of the stacked Build window; the tree gets the rest (about a third). */
internal const val BUILD_CONSOLE_SHARE = 0.67f

/** A control the client draws inside a Lux panel (spec 7.2), placed by [modifier]. */
@Composable
private fun PanelLocalView(
  local: PanelLocal,
  state: SessionState,
  session: ClientSession,
  modifier: Modifier,
  scroll: SidewaysScroll,
) {
  when (local) {
    is PanelConsole -> {
      val console = state.consoles[local.kernelEditorId]
      val scheme = state.scheme
      // ponytail: a console shows once its text control and scheme are here, else blank.
      if (console != null && scheme != null)
        // The text is in the semantics so tests (and screen readers) can read it.
        ConsoleEditor(
          local.kernelEditorId,
          console,
          scheme,
          modifier.semantics { text = AnnotatedString(console.text) },
          scroll = scroll,
          followLink = { id -> session.followConsoleLink(local.kernelEditorId, id) },
        )
    }
    is PanelBuildTree -> BuildTreeView(local.modelUid, state, session, modifier)
    is PanelChangesView -> ChangesListView(state, session, modifier)
    is PanelEditor -> {
      val scheme = state.scheme
      // Hiding the window drops the box without a focus change; its document stays alive.
      DisposableEffect(local.key) { onDispose { session.embeddedEditorLeft(local.key) } }
      if (local.preview) return UsagePreview(local.key, state, session, modifier)
      val file = state.embeddedEditors[local.key]
      // ponytail: blank until the edit session has the text and the scheme is here.
      if (file != null && scheme != null)
        EditorView(
          file,
          scheme,
          EditorActions(
            type = session::type,
            key = session::key,
            moveCaret = session::moveCaret,
            undo = session::undo,
            redo = session::redo,
            paste = session::paste,
            pasteSimple = session::pasteSimple,
            insert = session::insert,
            correct = session::correct,
            replaceWord = session::replaceWord,
            copied = session::copied,
            deleteToWord = session::deleteToWord,
            inputOrder = session.inputOrder,
          ),
          // Keys go to this editor's edit session while it has the focus, not to the Lux panel.
          modifier.reportsFocus(local.key, session::focusEmbedded),
          textFocus = rememberFieldFocus(local.key),
          kind = EditorKind.EMBEDDED,
          // BeEditorSettings (BeIdeaEditorSettings) carries no hint; JetBrains Client shows this.
          hint = COMMIT_MESSAGE_HINT,
        )
    }
  }
}

/** The Find window's preview [previewKey]. Its keys go to its own editor, not to the Lux panel. */
@Composable
internal fun UsagePreview(
  previewKey: String,
  state: SessionState,
  session: ClientSession,
  modifier: Modifier,
) {
  val file = usagePreview(previewKey, state) ?: return
  key(previewKey) { UsagePreviewEditor(previewKey, file, state, session, modifier) }
}

/** The editor [previewKey] of a preview, in the Find window or in Find in Files' popup. */
@Composable
internal fun UsagePreviewEditor(
  previewKey: String,
  file: EditorFile,
  state: SessionState,
  session: ClientSession,
  modifier: Modifier,
  replacement: PreviewedReplacement? = null,
) {
  PreviewEditor(
    file,
    state.scheme ?: return,
    modifier.reportsFocus(previewKey, session::focusEmbedded),
    typing = remember(session) { typingActions(session) },
    textFocus = rememberFieldFocus(previewKey),
    lookup = state.lookup?.takeIf { it.path == previewKey },
    closeReadOnlyHint =
      session::closeReadOnlyHint.takeIf {
        state.readOnlyHint == state.previewFiles[previewKey] && state.focusedEmbedded == previewKey
      },
    replacement = replacement,
  )
}

/**
 * What the Find window's preview [key] shows: the file with its marked usages, the caret at the end
 * of the first one and its line in the middle (`UsagePreviewPanel.highlight`). Null until the text
 * is here. Once it can be typed into, its caret is the backend's editor's, which `highlight` moves.
 */
internal fun usagePreview(key: String, state: SessionState): EditorFile? {
  // Named by the key: the file's own path can come later, and the view starts anew with another.
  val path = "find-preview:$key"
  state.embeddedEditors[key]
    ?.takeIf { it.editable }
    // Never 0, which means "don't scroll": the caret can come with the text.
    ?.let {
      return it.copy(path = path, caretToShow = it.caretToShow + 1)
    }
  // The file's tab, or another Find tab's preview of the same file.
  val file =
    state.embeddedEditors[key]
      ?: (state.editors + state.embeddedEditors.values).firstOrNull {
        it.path == state.previewFiles[key]
      }
      ?: return null
  val usages = state.diffMarks[key].orEmpty()
  // In a file without a tab they are among its own highlights already.
  val highlights =
    if (key in state.embeddedEditors) file.highlights
    else highlightsWithMarks(file.highlights, usages)
  return file.previewAt(highlights, usages.minByOrNull { it.start }?.end ?: 0).copy(path = path)
}

/** The grey text of the empty commit message box, as JetBrains Client shows it. */
internal const val COMMIT_MESSAGE_HINT = "Commit Message"

/**
 * The Commit window's changes list (`FrontendCommitChangesViewWithToolbarPanel`): `Changes 1 file`
 * with its files, `Unversioned Files 6 files` closed, a check box on each row that adds or removes
 * it from the commit. Folders show relative to the Project tree's root.
 */
@Composable
private fun ChangesListView(state: SessionState, session: ClientSession, modifier: Modifier) {
  val client = session.changesView ?: return
  DisposableEffect(client) {
    client.open()
    session.refreshChangesToolbar()
    onDispose { client.close() }
  }
  val view = state.changesView ?: return
  val tree = changesListTree(view, state)
  // The toolbar row and the list fill the bounds the backend gave the changes view, as
  // ChangesViewPanel puts its toolbar on top of the tree.
  Column(modifier) {
    ToolWindowToolbar(state.changesToolbar)
    ProjectTreeView(
      tree,
      onToggle = { node -> node.path?.let(client::toggleGroup) },
      // A tap selects a row, and F4 on a file row opens the file. A double click and Enter show its
      // diff, as IntelliJ's `ChangesViewInputHandler.handleEnterOrDoubleClick` does.
      onSelect = { node -> view.keyOf(tree, node)?.let(client::select) },
      onSelectRows = client::selectRows,
      onOpen = { node -> node.path?.takeIf { node.parentId != null }?.let(session::open) },
      onDoubleClick = { node ->
        view.keyOf(tree, node)?.let(client::select)
        session.changesShowDiff()
      },
      onEnter = { session.changesShowDiff() },
      // Right click or long press: the backend's menu for the row, which onMenu selects first.
      onMenu = { session.changesMenu() },
      speedSearch = remember { TreeSpeedSearch() },
      menuEntries = { state.contextMenu?.entries },
      modifier =
        Modifier.fillMaxWidth().weight(1f).onPreviewKeyEvent { event ->
          val hasModifiers =
            event.isShiftPressed || event.isCtrlPressed || event.isMetaPressed || event.isAltPressed
          when {
            hasModifiers || event.type != KeyEventType.KeyDown -> false
            event.key == Key.Spacebar -> true.also { client.toggleIncluded() }
            // EditSource opens all selected files; one row is the tree's own.
            event.key == Key.F4 && view.alsoSelected.isNotEmpty() ->
              true.also { session.openFiles(view.selectedFiles.map { it.path }) }
            else -> false
          }
        },
      fileStatusColor = { status ->
        state.scheme?.color("FILESTATUS_$status")?.let { androidx.compose.ui.graphics.Color(it) }
      },
      onCheck = { node ->
        val key = view.keyOf(tree, node) ?: return@ProjectTreeView
        // ChangesTree.installCheckBoxClickHandler: the ticked row is the only selected one.
        client.select(key)
        val keys = if (node.parentId == null) client.groupKeys(key) else listOf(key)
        client.setIncluded(keys, node.checked != true)
      },
      onRowShown = { node ->
        node.path?.takeIf { node.parentId != null }?.let(session::fetchFileIcon)
      },
    )
    view.commitHold?.let { CommitHoldLine(it, client::cancelHold) }
  }
}

/**
 * Why Commit did nothing yet, under the list's rows: it takes its room from them, so nothing the
 * backend painted moves under a click that waits (issue 709).
 */
@Composable
internal fun CommitHoldLine(hold: CommitHold, onCancel: () -> Unit) {
  val fonts = LocalClientFonts.current
  val text =
    when (hold) {
      CommitHold.WAITING -> IdeateBundle.message("commit.waits.for.ticks")
      CommitHold.NOT_CONFIRMED -> IdeateBundle.message("commit.ticks.not.confirmed")
      CommitHold.PANEL_CHANGED -> IdeateBundle.message("commit.panel.changed")
    }
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    BasicText(
      text,
      Modifier.weight(1f, fill = false),
      style = fonts.uiWrappedText(color = Islands.textSecondary),
    )
    if (hold == CommitHold.WAITING)
      BasicText(
        IdeateBundle.message("commit.waits.cancel"),
        Modifier.clickable(onClick = onCancel),
        style = fonts.uiWrappedText(color = Islands.link),
      )
  }
}

/**
 * The rows of [view]; a file's icon can come after its row (`ClientSession.fetchFileIcon`). A
 * deleted file never gets one: its row shows [fileTypeIcons]' instead.
 */
@Composable
internal fun changesListTree(view: ChangesView, state: SessionState): ProjectTree {
  val projectRoot = state.tree.children(null).firstOrNull()?.path
  return remember(view, projectRoot, state.tabIcons, state.tree) {
    val typeIcons by lazy { fileTypeIcons(state) }
    changesTree(view, projectRoot) { path ->
      val icon = io.github.safeuq.ideate.client.ui.fileIconPath(state, path)
      if (icon == TEXT_ICON) typeIcons[extensionOf(path)] ?: icon else icon
    }
  }
}

private const val TEXT_ICON = "expui/fileTypes/text.svg"

private fun extensionOf(path: String) = path.substringAfterLast('/').substringAfterLast('.', "")

/**
 * A file extension's icon, e.g. `xml` → `expui/fileTypes/xml.svg`, for a file the backend has no
 * icon for. JetBrains Client asks its plugins (`VcsUtil.getIcon` →
 * `FileTypeManager.getFileTypeByFileName`).
 *
 * shortcut: taken from the icons the backend sent for other files, so a type none of them has keeps
 * the text icon; needs the backend's list of file types.
 */
private fun fileTypeIcons(state: SessionState): Map<String, String> {
  val treeIcons =
    state.tree.nodes.values
      .filterNot { it.isDirectory }
      .mapNotNull { node -> node.iconPaths.firstOrNull()?.let { (node.path ?: "") to it } }
  val sent =
    (treeIcons + state.tabIcons.toList())
      // `Main.java`'s is what it declares (class, interface), not its type.
      .filter { (path, icon) -> extensionOf(path) != "" && "expui/nodes/" !in icon }
      .associate { (path, icon) -> extensionOf(path) to icon }
  return sent + ("java" to "expui/fileTypes/java.svg")
}

/**
 * The Build tree of the build [uid] (`BuildTreeView`): the steps with status icons, bold titles,
 * hints and durations, drawn with the Project tree's rows. A tap on a step makes the backend show
 * that step's output in the console beside it.
 */
@Composable
private fun BuildTreeView(
  uid: Int,
  state: SessionState,
  session: ClientSession,
  modifier: Modifier,
) {
  DisposableEffect(uid) {
    session.openBuildTree(uid)
    onDispose { session.closeBuildTree(uid) }
  }
  val tree = state.toolWindowsState.buildTrees[uid] ?: return
  ProjectTreeView(
    tree,
    onToggle = { session.toggleBuildStep(uid, it.id) },
    onSelect = { session.selectBuildStep(uid, it.id) },
    onOpen = {},
    modifier = modifier,
    speedSearch = remember { TreeSpeedSearch() },
  )
}
