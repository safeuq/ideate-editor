package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import com.jetbrains.rd.ide.model.KeyStrokeModel

/**
 * A Compose key event as the key stroke a keymap names, IntelliJ's `KeyStrokeAdapter
 * .getDefaultKeyStroke`: the AWT key code (`KeyEvent.VK_*`) and modifiers. Null for a modifier key
 * alone and for keys no keymap names.
 */
fun keyStrokeOf(event: KeyEvent): KeyStrokeModel? =
  keyStrokeOf(
    event.key,
    event.isShiftPressed,
    event.isCtrlPressed,
    event.isAltPressed,
    event.isMetaPressed,
  )

/** Whether this key is one of [actionId]'s in the active keymap; one with a second stroke isn't. */
internal fun KeyEvent.isKeyOf(actionId: String): Boolean {
  val stroke = keyStrokeOf(this)
  return KeymapShortcuts.shortcutsOf(actionId).any {
    it.secondKeyStroke == null && KeyStrokeText.same(it.firstKeyStroke, stroke)
  }
}

fun keyStrokeOf(
  key: Key,
  shift: Boolean,
  control: Boolean,
  alt: Boolean,
  meta: Boolean,
): KeyStrokeModel? {
  val keyCode = keyCodeOf(key) ?: return null
  var modifiers = 0
  if (shift) modifiers = modifiers or KeyStrokeText.SHIFT
  if (control) modifiers = modifiers or KeyStrokeText.CONTROL
  if (alt) modifiers = modifiers or KeyStrokeText.ALT
  if (meta) modifiers = modifiers or KeyStrokeText.META
  return KeyStrokeModel(KeyStrokeText.UNDEFINED_CHAR, keyCode, modifiers, false)
}

private val LETTERS =
  listOf(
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
private val DIGITS =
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
private val FUNCTION_KEYS =
  listOf(
    Key.F1,
    Key.F2,
    Key.F3,
    Key.F4,
    Key.F5,
    Key.F6,
    Key.F7,
    Key.F8,
    Key.F9,
    Key.F10,
    Key.F11,
    Key.F12,
  )
private val NUMPAD_DIGITS =
  listOf(
    Key.NumPad0,
    Key.NumPad1,
    Key.NumPad2,
    Key.NumPad3,
    Key.NumPad4,
    Key.NumPad5,
    Key.NumPad6,
    Key.NumPad7,
    Key.NumPad8,
    Key.NumPad9,
  )

/** `KeyEvent.VK_*` for [key]. */
internal fun keyCodeOf(key: Key): Int? {
  LETTERS.indexOf(key)
    .takeIf { it >= 0 }
    ?.let {
      return 0x41 + it
    }
  DIGITS.indexOf(key)
    .takeIf { it >= 0 }
    ?.let {
      return 0x30 + it
    }
  FUNCTION_KEYS.indexOf(key)
    .takeIf { it >= 0 }
    ?.let {
      return 0x70 + it
    }
  NUMPAD_DIGITS.indexOf(key)
    .takeIf { it >= 0 }
    ?.let {
      return 0x60 + it
    }
  return when (key) {
    Key.Enter,
    Key.NumPadEnter -> 0x0A
    Key.Backspace -> 0x08
    Key.Tab -> 0x09
    Key.Escape -> 0x1B
    Key.Spacebar -> 0x20
    Key.PageUp -> 0x21
    Key.PageDown -> 0x22
    Key.MoveEnd -> 0x23
    Key.MoveHome -> 0x24
    Key.DirectionLeft -> 0x25
    Key.DirectionUp -> 0x26
    Key.DirectionRight -> 0x27
    Key.DirectionDown -> 0x28
    Key.Comma -> 0x2C
    Key.Minus -> 0x2D
    Key.Period -> 0x2E
    Key.Slash -> 0x2F
    Key.Semicolon -> 0x3B
    Key.Equals -> 0x3D
    Key.LeftBracket -> 0x5B
    Key.Backslash -> 0x5C
    Key.RightBracket -> 0x5D
    Key.NumPadMultiply -> 0x6A
    Key.NumPadAdd -> 0x6B
    Key.NumPadSubtract -> 0x6D
    Key.NumPadDivide -> 0x6F
    Key.Delete -> 0x7F
    Key.Insert -> 0x9B
    Key.Grave -> 0xC0
    Key.Apostrophe -> 0xDE
    Key.Break -> 0x13
    Key.Menu -> 0x020D
    else -> null
  }
}
