package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.KeyStrokeModel
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.KeyStrokes
import io.github.safeuq.ideate.client.ui.DropDownMenu
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.withLargerText

/**
 * IntelliJ's `ShortcutTextField`: shows [text] and takes each key pressed in it as a key stroke
 * ([onStroke]) instead of typing it. No shortcut runs meanwhile: it keeps every key, ⌘W too, but
 * the ones the dialog needs ([goesToDialog]). They are in the + menu at its end. [onKeyEvent] sees
 * the keys it keeps, modifiers alone too.
 */
@Composable
internal fun ShortcutTextField(
  text: String,
  hasStroke: Boolean,
  onStroke: (KeyStrokeModel) -> Unit,
  focus: FocusRequester,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  onKeyEvent: (KeyEvent) -> Unit = {},
  /**
   * `isFocusTraversalKeysEnabled`: Tab, Escape and Enter keep their own use, and a menu offers them
   * as strokes. False: they are strokes like any other key.
   */
  focusKeys: Boolean = true,
  /** `JTextField.variant` "search". */
  searchIcon: Boolean = false,
) {
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  var menuOpen by remember { mutableStateOf(false) }
  Row(
    modifier
      .height(FieldLook.height.withLargerText())
      .fieldFrame(focused, enabled)
      .pointerInput(enabled) { detectTapGestures { if (enabled) focus.requestFocus() } }
      .onKeyEvent { event ->
        if (focusKeys && goesToDialog(event, hasStroke)) return@onKeyEvent false
        onKeyEvent(event)
        if (event.type == KeyEventType.KeyDown) keyStrokeOf(event)?.let(onStroke)
        true
      }
      .focusRequester(focus)
      .focusable(enabled, interaction)
      .padding(start = FieldLook.horizontalPadding, end = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (searchIcon)
      LocalIcons.current.painter("expui/inline/searchHistory.svg")?.let {
        Image(it, null, Modifier.padding(end = 2.dp).size(width = 22.dp, height = 16.dp))
      }
    BasicText(
      text,
      Modifier.weight(1f),
      style = LocalClientFonts.current.label(if (enabled) Islands.text else Islands.textDisabled),
      maxLines = 1,
    )
    if (focusKeys)
      Box {
        IconButton(
          "expui/inline/inlineAdd.svg",
          IdeateBundle.message(
            "tooltip.text.add.shortcut.with.special.keys",
            SPECIAL_STROKES.filter { it.modifiers == 0 }.joinToString(transform = ::textOf),
          ),
          onClick = { menuOpen = true },
          size = 20.dp,
          enabled = enabled,
          inField = true,
        )
        if (menuOpen)
          DropDownMenu(
            SPECIAL_STROKES.map { stroke ->
              MenuItem(IdeateBundle.message("button.set.0", textOf(stroke))) {
                onStroke(stroke)
                focus.requestFocus()
              }
            },
            beside = true,
          ) {
            menuOpen = false
          }
      }
  }
}

/**
 * Escape and, once there is a stroke, Enter close the dialog; Tab moves the focus, as Swing's focus
 * keys do before the field sees them. The first two only without a modifier.
 */
private fun goesToDialog(event: KeyEvent, hasStroke: Boolean): Boolean {
  if (event.isAltPressed || event.isMetaPressed) return false
  if (event.key == Key.Tab) return true
  if (event.isCtrlPressed || event.isShiftPressed) return false
  return event.key == Key.Escape ||
    (hasStroke && (event.key == Key.Enter || event.key == Key.NumPadEnter))
}

/** `getKeyStrokes`: Enter, Escape and Swing's focus keys, forward and backward. */
private val SPECIAL_STROKES: List<KeyStrokeModel> =
  listOf("ENTER", "ESCAPE", "TAB", "control TAB", "shift TAB", "control shift TAB").map {
    checkNotNull(KeyStrokeText.parse(it))
  }

internal fun textOf(stroke: KeyStrokeModel): String =
  KeyStrokes.text(stroke, IS_MAC) ?: KeyStrokeText.toText(stroke)
