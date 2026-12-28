package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.KeyStrokes
import io.github.safeuq.ideate.client.session.RecentFile
import io.github.safeuq.ideate.client.session.RecentFileKind
import io.github.safeuq.ideate.client.session.RecentFileLists
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.session.ShownPlace
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.MISSING_ACTIONS
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf

/** What the popup does outside itself. */
internal interface SwitcherActions {
  fun lists(): RecentFileLists

  /** The stripes' windows (`isAvailable && isShowStripeButton`). */
  fun windows(): List<ToolWindow>

  fun opened()

  fun open(file: RecentFile, inRightSplit: Boolean)

  fun openInNewWindow(file: RecentFile)

  fun close(kind: RecentFileKind, file: RecentFile)

  /** Shows [window] and gives it the focus. */
  fun open(window: ToolWindow)

  fun hide(window: ToolWindow)

  fun openLocations(onlyEdited: Boolean)

  fun goToFile(text: String)
}

/**
 * The open Recent Files or Switcher popup and its keys: IntelliJ's `BaseSwitcherAction`,
 * `SwitcherKeyReleaseListener` and the key handling of `SwitcherPanel`. The window's root and the
 * popup both pass their keys to [onKey]: Ctrl can be let go before the popup has the focus.
 */
internal class SwitcherHost(private val actions: SwitcherActions) {
  var model by mutableStateOf<SwitcherModel?>(null)
    private set

  /** The modifiers held at the last key, without Shift, which only turns the direction. */
  private var held = 0
  private var isShiftHeld = false
  private var launchedWith = 0

  /** An action chosen with the mouse or by its name, e.g. in the menu: no key is held for it. */
  fun noKeys() {
    held = 0
    isShiftHeld = false
  }

  /**
   * `actionPerformed` of `RecentFilesAction`, `RecentChangedFilesAction` and `BaseSwitcherAction`.
   */
  fun perform(actionId: String): Boolean {
    val current = model
    when (actionId) {
      ClientSession.RECENT_FILES,
      ClientSession.RECENT_CHANGED_FILES ->
        if (current == null)
          show(isRecentFiles = true, onlyEdited = actionId == ClientSession.RECENT_CHANGED_FILES)
        else current.toggleEdited()
      ClientSession.SWITCHER ->
        if (current == null || current.isRecentFiles) show(isRecentFiles = false)
        else current.go(forward = !isShiftHeld)
      else -> return false
    }
    return true
  }

  private fun show(isRecentFiles: Boolean, onlyEdited: Boolean = false) {
    launchedWith = held
    val isPinned = isRecentFiles || held == 0
    val windows =
      switcherWindows(actions.windows(), { toolWindowDigit(it.id) }) {
        if (isPinned) shortcutText(it) else null
      }
    model = SwitcherModel(isRecentFiles, isPinned, windows, actions.lists(), onlyEdited)
    actions.opened()
  }

  fun close() {
    model = null
  }

  /** A key at the window's root, before anything else: true when the popup took it. */
  fun onRootKey(event: KeyEvent): Boolean {
    if (event.type == KeyEventType.KeyUp) return released(event.key)
    held = modifiersOf(event)
    isShiftHeld = event.isShiftPressed
    return false
  }

  /** A key in the popup; [page] is how many rows a list shows. */
  fun onKey(event: KeyEvent, page: Int): Boolean {
    if (onRootKey(event)) return true
    val model = model ?: return false
    if (event.type != KeyEventType.KeyDown) return false
    val stroke = keyStrokeOf(event)
    val ids = stroke?.let(KeymapShortcuts::actionIdsFor).orEmpty()
    if (ids.any(::perform)) return true
    if (!model.isRecentFiles && stroke != null && (model.isPinned && held == 0 || isLaunchHeld())) {
      val window = model.windows.firstOrNull { it.mnemonic == stroke.keyCode.toChar().toString() }
      if (stroke.keyCode.toChar().isLetterOrDigit() && window != null) {
        close()
        actions.open(window.window)
        return true
      }
    }
    if (OPEN_IN_RIGHT_SPLIT in ids) {
      navigate(inRightSplit = true)
      return true
    }
    if (OPEN_IN_NEW_WINDOW in ids) {
      model.selectedFile?.let {
        close()
        actions.openInNewWindow(it)
      }
      return true
    }
    ids.firstNotNullOfOrNull(MISSING_ACTIONS::get)?.let {
      KeymapDispatcher.sayMissing(it)
      return true
    }
    val isSearching = model.search.isNotEmpty()
    when (event.key) {
      Key.Enter,
      Key.NumPadEnter -> navigate()
      Key.Escape -> if (isSearching) model.search("") else close()
      Key.Backspace,
      Key.Delete -> if (isSearching) model.search(model.search.dropLast(1)) else closeSelected()
      Key.DirectionUp -> model.move(-1)
      Key.DirectionDown -> model.move(1)
      Key.DirectionLeft -> model.switchList(toFiles = false)
      Key.DirectionRight -> model.switchList(toFiles = true)
      Key.PageUp -> model.moveTo(model.index - page)
      Key.PageDown -> model.moveTo(model.index + page)
      Key.MoveHome -> model.moveTo(0)
      Key.MoveEnd -> model.moveTo(Int.MAX_VALUE)
      // Else Compose would move the focus out of the popup's lists.
      Key.Tab -> Unit
      else -> return type(model, event)
    }
    return true
  }

  private fun type(model: SwitcherModel, event: KeyEvent): Boolean {
    val typed = event.utf16CodePoint
    if (!model.isRecentFiles || typed < ' '.code || typed == 127 || typed == 0xFFFF) return false
    if (event.isCtrlPressed || event.isMetaPressed) return false
    val character = typed.toChar()
    // A search starts with a letter, a digit or a punctuation mark, not with a space.
    if (model.search.isEmpty() && !character.isLetterOrDigit() && character !in PUNCTUATION_MARKS)
      return false
    model.search(model.search + character)
    return true
  }

  /** `SwitcherKeyReleaseListener`: letting go of the key that keeps the popup open chooses. */
  private fun released(key: Key): Boolean {
    val model = model ?: return false
    if (model.isPinned || modifierOf(key) and launchedWith == 0) return false
    go(model.choiceOnRelease())
    return true
  }

  fun navigate(inRightSplit: Boolean = false) {
    go(model?.choice(), inRightSplit)
  }

  private fun go(choice: SwitcherChoice?, inRightSplit: Boolean = false) {
    val onlyEdited = model?.onlyEdited == true
    close()
    when (choice) {
      is SwitcherChoice.File -> actions.open(choice.file, inRightSplit)
      is SwitcherChoice.Window ->
        if (choice.window.id == ClientSession.RECENT_LOCATIONS) actions.openLocations(onlyEdited)
        else actions.open(choice.window)
      is SwitcherChoice.Search -> actions.goToFile(choice.text)
      null -> Unit
    }
  }

  /** `closeTabOrToolWindow`: a file leaves the list; a tool window hides and stays in it. */
  private fun closeSelected() {
    val model = model ?: return
    model.selectedWindow?.let {
      if (!it.isRecentLocations) actions.hide(it.window)
      return
    }
    val file = model.selectedFile ?: return
    model.remove(file)
    actions.close(model.kind, file)
  }

  private fun isLaunchHeld() = launchedWith != 0 && held == launchedWith

  private fun shortcutText(window: ToolWindow): String? =
    shortcutText(activateToolWindowActionId(window.id))

  companion object {
    /** An action's first shortcut, e.g. `⌘E`. */
    fun shortcutText(actionId: String): String? =
      KeymapShortcuts.shortcutsOf(actionId).firstOrNull()?.firstKeyStroke?.let {
        KeyStrokes.text(it, IS_MAC)
      }

    private fun modifiersOf(event: KeyEvent): Int =
      (if (event.isCtrlPressed) KeyStrokeText.CONTROL else 0) or
        (if (event.isAltPressed) KeyStrokeText.ALT else 0) or
        (if (event.isMetaPressed) KeyStrokeText.META else 0)

    private fun modifierOf(key: Key): Int =
      when (key) {
        Key.CtrlLeft,
        Key.CtrlRight -> KeyStrokeText.CONTROL
        Key.AltLeft,
        Key.AltRight -> KeyStrokeText.ALT
        Key.MetaLeft,
        Key.MetaRight -> KeyStrokeText.META
        else -> 0
      }
  }
}

/** The Switcher and Recent Locations of a project's screen, which gives them its tool windows. */
internal class ScreenSwitcher(private val session: () -> ClientSession) :
  SwitcherActions, RecentLocationsActions {
  val host = SwitcherHost(this)
  val locations = RecentLocationsHost(this)
  var stripeWindows: () -> List<ToolWindow> = { emptyList() }
  var openWindow: (ToolWindow) -> Unit = {}
  var hideWindow: (ToolWindow) -> Unit = {}
  var fileChosen: () -> Unit = {}

  override fun lists() = session().state.value.recentFiles

  override fun windows() = stripeWindows()

  override fun opened() {
    session().recentFilesOpened()
  }

  override fun open(file: RecentFile, inRightSplit: Boolean) {
    session().openRecentFile(file, inRightSplit)
    fileChosen()
  }

  override fun openInNewWindow(file: RecentFile) {
    session().openRecentFileInNewWindow(file)
    fileChosen()
  }

  override fun close(kind: RecentFileKind, file: RecentFile) {
    session().closeRecentFile(kind, file)
  }

  override fun open(window: ToolWindow) = openWindow(window)

  override fun hide(window: ToolWindow) = hideWindow(window)

  override fun openLocations(onlyEdited: Boolean) = locations.show(onlyEdited)

  override fun places(onlyEdited: Boolean, found: (List<ShownPlace>) -> Unit) =
    session().recentPlaces(onlyEdited, found)

  override fun open(place: ShownPlace) {
    session().openRecentPlace(place)
    fileChosen()
  }

  override fun remove(place: ShownPlace) = session().removeRecentPlace(place)

  /** Runs the action when it is one of these popups'. */
  fun perform(actionId: String) = host.perform(actionId) || locations.perform(actionId)

  override fun goToFile(text: String) {
    val search = session().searchEverywhere ?: return
    search.open(SearchTab.FILES)
    search.query(text)
  }
}

/** `ActivateToolWindowAction.getMnemonicForToolWindow`: ⌘1 or Alt+1 is `1`. */
internal fun toolWindowDigit(windowId: String): Char? =
  KeymapShortcuts.shortcutsOf(activateToolWindowActionId(windowId)).firstNotNullOfOrNull {
    val stroke = it.firstKeyStroke
    stroke.keyCode.toChar().takeIf { digit ->
      digit in '0'..'9' &&
        (stroke.modifiers == KeyStrokeText.ALT || stroke.modifiers == KeyStrokeText.META)
    }
  }
