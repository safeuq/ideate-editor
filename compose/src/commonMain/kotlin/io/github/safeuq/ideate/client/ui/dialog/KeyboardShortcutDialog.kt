package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.Image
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionPlace
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.ShortcutTextField
import io.github.safeuq.ideate.client.ui.component.textOf
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeyboardShortcutInput
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.MODIFIER_KEYS
import io.github.safeuq.ideate.client.ui.keymap.allowsSecondStroke
import io.github.safeuq.ideate.client.ui.keymap.assignShortcut
import io.github.safeuq.ideate.client.ui.keymap.conflicts
import io.github.safeuq.ideate.client.ui.keymap.gestureKeyEventOf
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
  assignTo: (KeymapShortcut, removeConflicts: Boolean) -> Unit = { shortcut, removeConflicts ->
    assignShortcut(keymap, actionId, shortcut, removeConflicts)
  },
  onClose: () -> Unit,
) {
  // Set when the shortcut has other actions: the question about them.
  var asked by remember { mutableStateOf<KeymapShortcut?>(null) }
  var failure by remember { mutableStateOf<String?>(null) }
  DisposableEffect(Unit) {
    AssignShortcutDialogs.open = true
    onDispose { AssignShortcutDialogs.open = false }
  }
  fun assign(shortcut: KeymapShortcut, removeConflicts: Boolean) {
    try {
      assignTo(shortcut, removeConflicts)
      onClose()
    } catch (saveFailure: IOException) {
      failure = IdeateBundle.message("keymap.not.saved", saveFailure.message ?: "$saveFailure")
    }
  }
  val shortcut = asked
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
    shortcut != null -> {
      val remove =
        DialogAction(IdeateBundle.message("conflict.shortcut.dialog.remove.button")) {
          assign(shortcut, removeConflicts = true)
        }
      val keep =
        DialogAction(IdeateBundle.message("conflict.shortcut.dialog.keep.button")) {
          assign(shortcut, removeConflicts = false)
        }
      val cancel = DialogAction(IdeateBundle.message("dialog.cancel"), onClick = onClose)
      MessageDialog(
        IdeateBundle.message("conflict.shortcut.dialog.title"),
        IdeateBundle.message("conflict.shortcut.dialog.message"),
        MessageKind.WARNING,
        // Reversed on a Mac, as in ExitQuestionDialog.
        if (IS_MAC) listOf(remove, cancel, keep) else listOf(remove, keep, cancel),
        onCancel = onClose,
        // AlertDialog.getPreferredFocusedComponent: on a Mac the first that is neither the default
        // nor Cancel.
        focused = if (IS_MAC) keep else remove,
      )
    }
    else ->
      KeyboardShortcutDialog(actionId, keymap, placeOf, onClose) { chosen, hasConflicts ->
        if (hasConflicts) asked = chosen else assign(chosen, removeConflicts = false)
      }
  }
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
  onChosen: (KeymapShortcut, hasConflicts: Boolean) -> Unit,
) {
  val input = remember {
    KeyboardShortcutInput(
      KeymapShortcuts.allShortcuts(keymap)[actionId].orEmpty().firstOrNull {
        it !is KeymapShortcut.Mouse
      },
    )
  }
  val firstFocus = remember { FocusRequester() }
  val secondFocus = remember { FocusRequester() }
  var focusSecond by remember { mutableStateOf(false) }
  val shortcut = input.shortcut
  // ShortcutDialog.setShortcut: an action without a place isn't listed and doesn't count.
  val conflicts =
    remember(shortcut) {
      shortcut?.let { keymap.conflicts(actionId, it).keys.mapNotNull(placeOf) }.orEmpty()
    }
  DialogWrapper(
    IdeateBundle.message("keyboard.shortcut.dialog.title"),
    listOf(
      DialogAction(IdeateBundle.message("dialog.ok"), enabled = shortcut != null) {
        shortcut?.let { onChosen(it, conflicts.isNotEmpty()) }
      },
      DialogAction(IdeateBundle.message("dialog.cancel"), onClick = onCancel),
    ),
    onCancel,
    width = 300.dp,
    contentPadding = PaddingValues(0.dp),
    scrollable = false,
    style = DialogStyle.NO_STYLE,
  ) {
    // In the dialog's own composition, which starts after this one, and after a field was enabled.
    LaunchedEffect(focusSecond, input.secondEnabled) {
      (if (focusSecond && input.secondEnabled) secondFocus else firstFocus).requestFocus()
    }
    Column {
      ActionPlaceText(
        placeOf(actionId),
        actionId,
        Modifier.padding(start = 10.dp, top = 10.dp, end = 10.dp, bottom = 5.dp),
      )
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
