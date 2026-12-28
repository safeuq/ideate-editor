package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.connect.WindowBoundsStore
import io.github.safeuq.ideate.client.session.DockPlace
import io.github.safeuq.ideate.client.session.DownloadTarget
import io.github.safeuq.ideate.client.ui.component.DialogPlace
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.theme.ZoomedLayer
import java.io.File

/**
 * Loads IntelliJ icons by their path in the icons jar, e.g. `expui/nodes/folder.svg`; the platform
 * supplies it.
 */
fun interface IconProvider {
  fun painter(path: String): Painter?

  /**
   * [path]'s dark variant whatever the theme, as `IconLoader.getDarkIcon(icon, dark = true)`: the
   * main toolbar's icons over a dark header in a light theme (Light).
   */
  fun darkPainter(path: String): Painter? = painter(path)
}

val LocalIcons = staticCompositionLocalOf { IconProvider { null } }

/** Reads a picture file; the platform supplies it. Null for a broken one. */
val LocalPictureDecoder = staticCompositionLocalOf { PictureDecoder { null } }

/** Takes the files that the system's file manager drags over it; places in px from the root. */
interface FileDropTarget {
  fun moved(position: Offset)

  fun left()

  /** False: nothing here takes them. */
  fun dropped(position: Offset, files: List<File>): Boolean
}

/** Lets a [FileDropTarget] take files; the platform supplies it. Android: nothing is dropped. */
val LocalFileDrop = staticCompositionLocalOf<(FileDropTarget) -> Modifier> { { Modifier } }

/**
 * Asks where the files with these names go. Desktop: a folder of this computer. Android: the
 * system's own dialogs.
 */
val LocalDownloadChooser =
  staticCompositionLocalOf<
    @Composable
    (names: List<String>, onChoose: (DownloadTarget) -> Unit, onCancel: () -> Unit) -> Unit,
  > {
    { _, onChoose, onCancel -> DownloadFolderChooser(onChoose, onCancel) }
  }

/**
 * Added to the editor so the platform's text input can reach it: given the editor's
 * [EditorTextTarget], a modifier (Android: opens the soft keyboard and connects it to the target).
 * Desktop: nothing; its keys arrive as key events.
 */
/**
 * The platform's Back (Android: the system Back gesture or button):
 * `LocalBackHandler.current(enabled) { … }` handles it while composed and enabled; the one composed
 * last wins, as with Android's `BackHandler`. Desktop: nothing.
 */
val LocalBackHandler =
  staticCompositionLocalOf<@Composable (enabled: Boolean, onBack: () -> Unit) -> Unit> {
    { _, _ -> }
  }

/**
 * The platform's beep, for the terminal's audible bell (`Toolkit.getDefaultToolkit().beep()` in
 * IntelliJ's `TerminalSessionController`). Desktop: the same AWT beep. Android: nothing.
 */
// shortcut: Android plays no sound for the bell, add a ToneGenerator beep if someone asks for it.
val LocalBeep = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * The platform's window for a dialog, given what closes it, its properties and its content.
 * Desktop: Compose's `Dialog`. Android: the same one kept clear of the soft keyboard, which common
 * code can't ask for, so the content gets less height while the keyboard is open. A dialog that
 * `docks` sits at the lower edge of a small screen there ([DialogPlace]).
 */
val LocalDialog =
  staticCompositionLocalOf<
    @Composable
    (
      onDismiss: () -> Unit,
      properties: DialogProperties,
      docks: Boolean,
      content: @Composable () -> Unit,
    ) -> Unit,
  > {
    { onDismiss, properties, _, content ->
      Dialog(onDismiss, properties) {
        ZoomedLayer { LocalPopupHost.current.Content(content) }
      }
    }
  }

/**
 * Where the project's dialogs with a window of their own were (`WindowStateService`). Null on
 * Android, where a dialog has no such window.
 */
val LocalWindowBounds = staticCompositionLocalOf<WindowBoundsStore?> { null }

/**
 * Whether the soft keyboard is open, where the platform knows: a floating one may take no room from
 * the window. Null: it is open when it takes room.
 */
val LocalSoftKeyboardOpen = staticCompositionLocalOf<(() -> Boolean)?> { null }

/** Whether an Android device has a hardware keyboard attached. The desktop doesn't ask. */
val LocalHardwareKeyboard = compositionLocalOf { false }

/** False where the editor starts at its island's top, without tabs above it. */
val LocalTabsAreAbove = staticCompositionLocalOf { true }

/**
 * Composed in a popup that leaves the focus and closes on a press outside: a key of the soft
 * keyboard is no such press. Android: [Popup][androidx.compose.ui.window.Popup] takes it for one.
 */
val LocalKeyboardIsNotOutside = staticCompositionLocalOf<@Composable () -> Unit> { {} }

/**
 * Composed in a docked popup: it is at its new place at once when its height changes. Android
 * slides a window there, and the popup would cover keys of the soft keyboard meanwhile.
 */
val LocalPopupMovesAtOnce = staticCompositionLocalOf<@Composable () -> Unit> { {} }

/**
 * Composed in a popup whose text field has the focus from the start: a soft keyboard that is open
 * stays open. Android closes it for a popup that takes the focus.
 */
val LocalPopupKeepsKeyboard = staticCompositionLocalOf<@Composable () -> Unit> { {} }

/**
 * Composed in a popup that takes the focus: the main window gets the soft keyboard's height from it
 * where Android tells only the window with the focus.
 */
val LocalKeyboardOfPopup = staticCompositionLocalOf<@Composable () -> Unit> { {} }

/**
 * Composed in a popup that has the focus while something in it handles Back: the platform's Back
 * gesture calls `onBack` and doesn't close the popup. Desktop: nothing.
 */
val LocalBackOfPopup =
  staticCompositionLocalOf<@Composable (onBack: () -> Unit) -> Unit> { { _ -> } }

/**
 * What the platform changes in the properties of every popup. Android: Compose keeps the Back
 * gesture out of a popup's area, and a popup is often as wide as the phone.
 */
val LocalPopupProperties = staticCompositionLocalOf<(PopupProperties) -> PopupProperties> { { it } }

/**
 * Whether any window of Ideate has the focus, where the platform knows: a menu, a dialog or a
 * window with editors has it for the whole app. Null: the window asked about is the only one.
 */
val LocalAppHasFocus = staticCompositionLocalOf<(() -> Boolean)?> { null }

/** Null on Android: no file opens in a window of its own (deviation D96). */
val LocalEditorDock = staticCompositionLocalOf<EditorDockHost?> { null }

/** Windows of the system with only editors. */
interface EditorDockHost {
  /**
   * One window, at the [place] it had (null: the default one). [onPlaced] learns how to ask where
   * it is, [onClose] is its X.
   */
  @Composable
  fun Window(
    title: String,
    place: WindowBounds?,
    onPlaced: (() -> DockPlace) -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
  )

  /**
   * Where a tab let go at [pointer] gets its window: around it, for editors of [size], all on one
   * screen. In the screen's points.
   */
  fun placeAround(pointer: Offset, size: Size): DockPlace
}

/** Puts the window this is in before another one of Ideate's that has the focus. */
val LocalBringToFront = staticCompositionLocalOf<() -> Unit> { {} }

val LocalEditorTextInput = staticCompositionLocalOf<(EditorTextTarget) -> Modifier> { { Modifier } }

/**
 * Asks the platform to turn the screen sideways while composed with `needed` true, and to put it
 * back once no caller needs it (Android: landscape either way round; a phone without landscape, a
 * split screen, or a screen already sideways is left as it is). Used by a backend dialog that would
 * be cut off on a portrait phone. Desktop: nothing.
 */
val LocalLandscapeRequest = staticCompositionLocalOf<@Composable (needed: Boolean) -> Unit> { {} }

/**
 * The platform's main menu bar, given the main menu (File, Edit, …) and what to call when one of
 * its menus is about to open (a refresh). Desktop on macOS: the system menu bar (MacMenuBar.kt);
 * null elsewhere, where the main toolbar shows the three-line button (MainMenuButton). `onSettings`
 * opens this window's Settings, for the app menu's Settings… (macOS).
 */
val LocalMainMenuBar =
  staticCompositionLocalOf<
    (@Composable
    (menus: List<MenuEntry>, onOpen: () -> Unit, onSettings: () -> Unit) -> Unit)?,
  > {
    null
  }

/**
 * Which embedded editor has the focus inside one window ([reportsFocus]). Each window keeps its own
 * focus while another one is in front, so the window that is used again tells the session: typing
 * and clicks in the main window went to the field of a dialog beside it.
 */
class WindowFocus {
  var embeddedEditor: String? = null

  /** Evaluate Expression… of the value tree with the focus ([ValueActions.evaluatesSelected]). */
  var evaluateValue: (() -> Unit)? = null
}

/** Null on Android, which has one window. */
val LocalWindowFocus = staticCompositionLocalOf<WindowFocus?> { null }
