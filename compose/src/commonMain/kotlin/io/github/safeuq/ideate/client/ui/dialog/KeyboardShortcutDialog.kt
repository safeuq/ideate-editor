package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionPlace
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.ShortcutTextField
import io.github.safeuq.ideate.client.ui.component.text
import io.github.safeuq.ideate.client.ui.component.textOf
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeyboardShortcutInput
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.MODIFIER_KEYS
import io.github.safeuq.ideate.client.ui.keymap.SystemShortcuts
import io.github.safeuq.ideate.client.ui.keymap.allowsMouseDoubleClick
import io.github.safeuq.ideate.client.ui.keymap.allowsSecondStroke
import io.github.safeuq.ideate.client.ui.keymap.assignShortcut
import io.github.safeuq.ideate.client.ui.keymap.conflicts
import io.github.safeuq.ideate.client.ui.keymap.gestureKeyEventOf
import io.github.safeuq.ideate.client.ui.recordsMouseStrokes
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import java.io.IOException

/**
 * `KeymapPanel.addKeyboardShortcut`: asks for a shortcut for [actionId], asks what to do with other
 * actions that have it, and adds it to the active keymap or, when that came with Ideate, to a copy.
 * [placeOf] gives an action's name and place in the menus, null for one without. [onClose] is
 * called once, when it is all over.
 */
@Composable
internal fun AssignShortcut(
  actionId: String,
  placeOf: (String) -> ActionPlace?,
  /** The keymap the dialog shows shortcuts and conflicts of. */
  keymap: Keymap = remember { KeymapManager.activeKeymap },
  /** Gives the action the shortcut; by default at once, on the Keymap page only there. */
  assignTo: (KeymapShortcut, removeConflicts: Boolean, alsoRemove: List<KeymapShortcut>) -> Unit =
    { shortcut, removeConflicts, _ ->
      assignShortcut(keymap, actionId, shortcut, removeConflicts)
    },
  /**
   * The Keymap page only: also names what macOS uses the keys for, and asks about the action's own.
   */
  withSystemShortcuts: Boolean = false,
  /** `KeymapPanel.addMouseShortcut`: a click or the wheel instead of keys. */
  mouse: Boolean = false,
  /** The shortcut the dialog starts with; null for the action's first. */
  initial: KeymapShortcut? = null,
  onClose: () -> Unit,
) {
  // Set when the shortcut has other actions: the question about them.
  var asked by remember { mutableStateOf<KeymapShortcut?>(null) }
  // Then the questions about shortcuts the action has already and macOS uses itself.
  var taken by remember { mutableStateOf<TakenShortcuts?>(null) }
  var failure by remember { mutableStateOf<String?>(null) }
  DisposableEffect(Unit) {
    AssignShortcutDialogs.open = true
    onDispose { AssignShortcutDialogs.open = false }
  }
  fun assign(
    shortcut: KeymapShortcut,
    removeConflicts: Boolean,
    alsoRemove: List<KeymapShortcut>,
  ) {
    try {
      assignTo(shortcut, removeConflicts, alsoRemove)
      onClose()
    } catch (saveFailure: IOException) {
      failure = IdeateBundle.message("keymap.not.saved", saveFailure.message ?: "$saveFailure")
    }
  }
  fun askAboutTaken(shortcut: KeymapShortcut, removeConflicts: Boolean) {
    val ofMac =
      if (withSystemShortcuts && shortcut is KeymapShortcut.Keyboard)
        SystemShortcuts.takenOf(keymap, actionId)
      else emptyList()
    if (ofMac.isEmpty()) assign(shortcut, removeConflicts, emptyList())
    else taken = TakenShortcuts(shortcut, removeConflicts, ofMac)
  }
  val shortcut = asked
  val question = taken
  val failed = failure
  when {
    failed != null ->
      MessageDialog(
        IdeateBundle.message("keyboard.shortcut.dialog.title"),
        failed,
        MessageKind.ERROR,
        listOf(DialogAction(IdeateBundle.message("dialog.ok"), onClick = onClose)),
        onCancel = onClose,
      )
    question != null -> {
      val (ofMac, name) = question.left.first()
      fun answer(remove: Boolean) {
        val removed = if (remove) question.removed + ofMac else question.removed
        val left = question.left.drop(1)
        if (left.isEmpty()) assign(question.chosen, question.removeConflicts, removed)
        else taken = TakenShortcuts(question.chosen, question.removeConflicts, left, removed)
      }
      key(ofMac) {
        RemoveQuestion(
          IdeateBundle.message(
            "message.action.remove.system.assigned.shortcut",
            ofMac.text(),
            name,
          ),
          onRemove = { answer(remove = true) },
          onKeep = { answer(remove = false) },
          // As in the client: the chosen shortcut is still added.
          onCancel = { answer(remove = false) },
        )
      }
    }
    shortcut != null ->
      RemoveQuestion(
        IdeateBundle.message("conflict.shortcut.dialog.message"),
        onRemove = { askAboutTaken(shortcut, removeConflicts = true) },
        onKeep = { askAboutTaken(shortcut, removeConflicts = false) },
        onCancel = onClose,
      )
    else -> {
      val onChosen = { chosen: KeymapShortcut, hasConflicts: Boolean ->
        if (hasConflicts) asked = chosen else askAboutTaken(chosen, removeConflicts = false)
      }
      if (mouse) MouseShortcutDialog(actionId, keymap, placeOf, onClose, onChosen)
      else
        KeyboardShortcutDialog(
          actionId,
          keymap,
          placeOf,
          onClose,
          withSystemShortcuts,
          initial,
          onChosen,
        )
    }
  }
}

/** [left] are still to be asked about: the action's shortcuts and what macOS does with them. */
private class TakenShortcuts(
  val chosen: KeymapShortcut,
  val removeConflicts: Boolean,
  val left: List<Pair<KeymapShortcut.Keyboard, String>>,
  val removed: List<KeymapShortcut> = emptyList(),
)

/** `Messages.showYesNoCancelDialog` with Remove, Keep and Cancel. */
@Composable
private fun RemoveQuestion(
  message: String,
  onRemove: () -> Unit,
  onKeep: () -> Unit,
  onCancel: () -> Unit,
) {
  val remove =
    DialogAction(
      IdeateBundle.message("conflict.shortcut.dialog.remove.button"),
      onClick = onRemove,
    )
  val keep =
    DialogAction(IdeateBundle.message("conflict.shortcut.dialog.keep.button"), onClick = onKeep)
  val cancel =
    DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true, onClick = onCancel)
  MessageDialog(
    IdeateBundle.message("conflict.shortcut.dialog.title"),
    message,
    MessageKind.WARNING,
    // Reversed on a Mac, as in ExitQuestionDialog.
    if (IS_MAC) listOf(remove, cancel, keep) else listOf(remove, keep, cancel),
    onCancel = onCancel,
    // AlertDialog.getPreferredFocusedComponent: on a Mac the first that is neither the default
    // nor Cancel.
    focused = if (IS_MAC) keep else remove,
  )
}

/**
 * Whether the shortcut dialogs are open: ⌘Q is a key for the field then. macOS also sends it to the
 * app menu's Quit, which does nothing meanwhile (`MacOSApplicationProvider.submit`: "component in
 * modal context").
 */
object AssignShortcutDialogs {
  @Volatile
  var open = false
    internal set
}

/**
 * IntelliJ's `KeyboardShortcutDialog` (`ShortcutDialog` with a `KeyboardShortcutPanel`), 300 × 250.
 * Measured in docs/plans/keymap-editor.md: Swing's 34 high fields are 28 drawn and 3 of insets each
 * side. [onChosen] gets the shortcut and whether other actions are listed for it.
 */
@Composable
internal fun KeyboardShortcutDialog(
  actionId: String,
  keymap: Keymap,
  placeOf: (String) -> ActionPlace?,
  onCancel: () -> Unit,
  withSystemShortcuts: Boolean = false,
  initial: KeymapShortcut? = null,
  onChosen: (KeymapShortcut, hasConflicts: Boolean) -> Unit,
) {
  val input = remember {
    KeyboardShortcutInput(
      initial
        ?: KeymapShortcuts.allShortcuts(keymap)[actionId].orEmpty().firstOrNull {
          it !is KeymapShortcut.Mouse
        },
    )
  }
  val firstFocus = remember { FocusRequester() }
  val secondFocus = remember { FocusRequester() }
  var focusSecond by remember { mutableStateOf(false) }
  val shortcut = input.shortcut
  ShortcutDialog(
    IdeateBundle.message("keyboard.shortcut.dialog.title"),
    actionId,
    keymap,
    shortcut,
    placeOf,
    shortcut?.takeIf { withSystemShortcuts }?.let(SystemShortcuts::nameOf),
    onCancel,
    onChosen,
  ) {
    // In the dialog's own composition, which starts after this one, and after a field was enabled.
    LaunchedEffect(focusSecond, input.secondEnabled) {
      (if (focusSecond && input.secondEnabled) secondFocus else firstFocus).requestFocus()
    }
    ShortcutTextField(
      input.gesture?.let(::gestureText) ?: input.first?.let(::textOf).orEmpty(),
      hasStroke = input.first != null,
      onStroke = {
        input.firstPressed(it)
        focusSecond = input.secondEnabled && input.second == null
      },
      firstFocus,
      Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 3.dp),
      onKeyEvent = { event -> gestureKeyEventOf(event)?.let(input::modifierEvent) },
    )
    if (allowsSecondStroke(actionId))
      Row(
        Modifier.padding(start = 10.dp, top = 5.dp, end = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CheckboxRow(
          IdeateBundle.message("dialog.enable.second.stroke.checkbox"),
          input.secondEnabled,
        ) { enabled ->
          input.enableSecond(enabled)
          focusSecond = enabled && input.first != null
        }
        ShortcutTextField(
          input.second?.let(::textOf).orEmpty(),
          hasStroke = input.second != null,
          onStroke = input::secondPressed,
          secondFocus,
          Modifier.weight(1f).padding(start = 6.dp, top = 3.dp, bottom = 3.dp),
          enabled = input.secondEnabled,
        )
      }
  }
}

/**
 * IntelliJ's `MouseShortcutDialog`: a pad that takes a click or a turn of the wheel, with the
 * modifiers held.
 */
@Composable
private fun MouseShortcutDialog(
  actionId: String,
  keymap: Keymap,
  placeOf: (String) -> ActionPlace?,
  onCancel: () -> Unit,
  onChosen: (KeymapShortcut, hasConflicts: Boolean) -> Unit,
) {
  var shortcut by remember {
    mutableStateOf(
      KeymapShortcuts.allShortcuts(keymap)[actionId].orEmpty()
        .filterIsInstance<KeymapShortcut.Mouse>()
        .firstOrNull(),
    )
  }
  ShortcutDialog(
    IdeateBundle.message("mouse.shortcut.dialog.title"),
    actionId,
    keymap,
    shortcut,
    placeOf,
    null,
    onCancel,
    onChosen,
  ) {
    Column(
      Modifier.fillMaxWidth().background(Islands.mouseShortcutBackground).recordsMouseStrokes(
        allowsMouseDoubleClick(actionId),
      ) {
        shortcut = KeymapShortcut.Mouse(it.toText())
      },
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
      Column(
        Modifier.padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        LocalIcons.current.painter("general/mouse.svg")?.let {
          Image(it, null, Modifier.size(16.dp))
        }
        // Three lines of 17; a shortcut is in the middle one, so the pad keeps its size.
        Box(Modifier.height(51.dp), Alignment.Center) {
          BasicText(
            shortcut?.text() ?: IdeateBundle.message("dialog.mouse.pad.default.text"),
            style =
              LocalClientFonts.current
                .label()
                .copy(
                  color = if (shortcut == null) Islands.textSecondary else Islands.text,
                  textAlign = TextAlign.Center,
                  lineHeight = 17.sp,
                ),
          )
        }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
    }
  }
}

/** `ShortcutDialog`: the action, a panel for the [shortcut], and the other actions that have it. */
@Composable
private fun ShortcutDialog(
  title: String,
  actionId: String,
  keymap: Keymap,
  shortcut: KeymapShortcut?,
  placeOf: (String) -> ActionPlace?,
  /** What macOS uses [shortcut] for. */
  systemName: String?,
  onCancel: () -> Unit,
  onChosen: (KeymapShortcut, hasConflicts: Boolean) -> Unit,
  panel: @Composable () -> Unit,
) {
  // setShortcut: an action without a place isn't listed and doesn't count.
  val conflicts =
    remember(shortcut, systemName) {
      shortcut?.let { keymap.conflicts(actionId, it).keys.mapNotNull(placeOf) }.orEmpty() +
        listOfNotNull(
          systemName?.let {
            ActionPlace(it, IdeateBundle.message("action.group.macos.shortcuts.text"))
          },
        )
    }
  DialogWrapper(
    title,
    listOf(
      DialogAction(IdeateBundle.message("dialog.ok"), enabled = shortcut != null) {
        shortcut?.let { onChosen(it, conflicts.isNotEmpty()) }
      },
      DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true, onClick = onCancel),
    ),
    onCancel,
    width = 300.dp,
    contentPadding = PaddingValues(0.dp),
    scrollable = false,
    style = DialogStyle.NO_STYLE,
  ) {
    Column {
      ActionPlaceText(
        placeOf(actionId),
        actionId,
        Modifier.padding(start = 10.dp, top = 10.dp, end = 10.dp, bottom = 5.dp),
      )
      panel()
      // Its room stays when there are none: the dialog doesn't change its size.
      Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 10.dp, top = 10.dp, end = 10.dp)) {
        if (conflicts.isEmpty()) return@Row
        LocalIcons.current.painter("expui/status/warning.svg")?.let {
          Image(it, null, Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f)) {
          BasicText(
            IdeateBundle.message("dialog.conflicts.text"),
            Modifier.padding(start = 2.dp),
            style = LocalClientFonts.current.label(),
          )
          Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            for (place in conflicts) Box(
              Modifier.height(21.dp),
              contentAlignment = Alignment.CenterStart,
            ) {
              ActionPlaceText(place, place.name)
            }
          }
        }
      }
    }
  }
}

/** `ShortcutDialog.fill`: "Reformat Code" and in grey "in Main Menu | Code"; else the id. */
@Composable
private fun ActionPlaceText(place: ActionPlace?, actionId: String, modifier: Modifier = Modifier) {
  val grey = Islands.textSecondary
  BasicText(
    buildAnnotatedString {
      if (place == null) withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(actionId) }
      else {
        append(place.name)
        withStyle(SpanStyle(grey)) {
          append(" " + IdeateBundle.message("shortcut.in.group.text", place.group))
        }
      }
    },
    modifier,
    style = LocalClientFonts.current.label(),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

/** `KeymapTextContext.getModifierDoubleClickText`: "⇧ ⇧", or "⌥⇧ ⇧" with Alt held. */
internal fun gestureText(gesture: KeymapShortcut.Gesture, mac: Boolean = IS_MAC): String {
  val stroke = KeyStrokeText.parse(gesture.keystroke) ?: return gesture.keystroke
  val names =
    if (mac)
      listOf(
        KeyStrokeText.CONTROL to "\u2303",
        KeyStrokeText.ALT to "\u2325",
        KeyStrokeText.SHIFT to "\u21E7",
        KeyStrokeText.META to "\u2318",
      )
    else
      listOf(
        KeyStrokeText.META to "Meta",
        KeyStrokeText.CONTROL to "Ctrl",
        KeyStrokeText.ALT to "Alt",
        KeyStrokeText.SHIFT to "Shift",
      )
  val ownMask = MODIFIER_KEYS[stroke.keyCode] ?: return gesture.keystroke
  val key = names.first { it.first == ownMask }.second
  val required = names.filter { (mask, _) -> mask != ownMask && stroke.modifiers and mask != 0 }
  return required.joinToString("") { (_, name) -> if (mac) name else "$name+" } + "$key $key"
}
