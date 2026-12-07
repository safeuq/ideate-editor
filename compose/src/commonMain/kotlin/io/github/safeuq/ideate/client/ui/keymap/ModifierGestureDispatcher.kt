package io.github.safeuq.ideate.client.ui.keymap

import com.jetbrains.rd.ide.model.KeyStrokeModel

// Key codes and modifier masks with the values of `java.awt.event.KeyEvent` and
// `java.awt.event.InputEvent`; commonMain is also built for Android, which has no AWT.
internal const val VK_BACK_SPACE = 8
internal const val VK_TAB = 9
internal const val VK_ENTER = 10
internal const val VK_SHIFT = 16
internal const val VK_CONTROL = 17
internal const val VK_ALT = 18
internal const val VK_ESCAPE = 27
internal const val VK_END = 35
internal const val VK_HOME = 36
internal const val VK_LEFT = 37
internal const val VK_UP = 38
internal const val VK_RIGHT = 39
internal const val VK_DOWN = 40
internal const val VK_META = 157
internal const val SHIFT_MASK = 1
internal const val CTRL_MASK = 2
internal const val META_MASK = 4
internal const val ALT_MASK = 8
internal const val SHIFT_DOWN_MASK = 64
internal const val CTRL_DOWN_MASK = 128
internal const val META_DOWN_MASK = 256
internal const val ALT_DOWN_MASK = 512

/** ModifierKeyDoubleClickHandler.kt:643-654. */
private val KEY_CODE_TO_MODIFIER_MAP =
  mapOf(VK_ALT to ALT_MASK, VK_CONTROL to CTRL_MASK, VK_META to META_MASK, VK_SHIFT to SHIFT_MASK)
private const val SUPPORTED_MODIFIER_MASKS = SHIFT_MASK or ALT_MASK or CTRL_MASK or META_MASK
private const val SUPPORTED_MODIFIER_DOWN_MASKS =
  SHIFT_DOWN_MASK or ALT_DOWN_MASK or CTRL_DOWN_MASK or META_DOWN_MASK
private const val SUPPORTED_MODIFIER_INPUT_MASKS =
  SUPPORTED_MODIFIER_MASKS or SUPPORTED_MODIFIER_DOWN_MASKS

/**
 * Within this time after another key, a press of the modifier doesn't start a gesture (line 430).
 */
private const val OTHER_KEY_MILLIS = 100L

/** A first press older than this starts over (line 436). */
private const val FIRST_PRESS_MILLIS = 500L

/** The longest gap between the steps of a double press (line 491). */
private const val STEP_MILLIS = 300L

/** AWT's `KeyEvent` ids. */
internal enum class KeyEventId {
  KEY_PRESSED,
  KEY_TYPED,
  KEY_RELEASED,
}

/**
 * One key event as the dispatcher reads it: AWT's `keyCode`, `id`, `when`, and `modifiers or
 * modifiersEx` (`getEventModifiers`, line 732).
 */
internal data class GestureKeyEvent(
  val keyCode: Int,
  val id: KeyEventId,
  val modifiers: Int,
  val time: Long,
)

/**
 * A double press of [modifierKeyCode] (Shift Shift, Ctrl Ctrl), or a double press followed by
 * [actionKeyCode] (Shift Shift Backspace), optionally while a modifier of [requiredModifierMask] is
 * held. A line-by-line port of the `Dispatcher` inner class of IntelliJ's
 * ModifierKeyDoubleClickHandler.kt (lines 392-548) and its helpers (715-750); its constructor takes
 * the mask directly (line 306). [run] stands for `run(event)`: it performs the action and returns
 * true when one ran. Whoever wires this in must call [resetState] on every dispatcher before any
 * other action runs, as `MyAnActionListener.beforeActionPerformed` does (lines 89-99).
 */
internal class ModifierGestureDispatcher(
  private val modifierKeyCode: Int,
  private val actionKeyCode: Int,
  private val requiredModifierMask: Int = 0,
  private val run: () -> Boolean,
) {
  private var firstPressed = false
  private var secondPressed = false
  private var firstReleased = false
  private var otherKeyWasPressed = false
  private var lastTimePressed = 0L

  /** True when the event completed a gesture and its action ran (the event is consumed). */
  fun dispatch(event: GestureKeyEvent): Boolean {
    val keyCode = event.keyCode
    if (keyCode == modifierKeyCode) {
      if (hasOtherModifiers(event) || !hasRequiredModifier(event)) {
        resetState()
        return false
      }
      if (
        actionKeyCode == -1 && otherKeyWasPressed && event.time - lastTimePressed < OTHER_KEY_MILLIS
      ) {
        resetState()
        return false
      }
      otherKeyWasPressed = false
      if (firstPressed && event.time - lastTimePressed > FIRST_PRESS_MILLIS) {
        resetState()
      }
      return handleModifier(event)
    } else if (isRequiredModifierKey(keyCode)) {
      if (hasOtherModifiers(event)) {
        resetState()
      }
      return false
    } else if (firstPressed && firstReleased && secondPressed && actionKeyCode != -1) {
      return keyCode == actionKeyCode &&
        !hasOtherModifiers(event) &&
        hasRequiredModifier(event) &&
        (event.id != KeyEventId.KEY_PRESSED || run())
    } else {
      lastTimePressed = event.time
      otherKeyWasPressed = true
      if (keyCode == VK_ESCAPE || keyCode == VK_TAB) {
        lastTimePressed = 0
      }
    }
    resetState()
    return false
  }

  fun resetState() {
    firstPressed = false
    secondPressed = false
    firstReleased = false
  }

  private fun hasOtherModifiers(event: GestureKeyEvent): Boolean {
    if (hasUnsupportedModifiers(event.modifiers)) return true
    val modifiers = normalizeModifiers(event.modifiers)
    val allowedModifiers = getModifierMask(modifierKeyCode) or requiredModifierMask
    return KEY_CODE_TO_MODIFIER_MAP.values.any { mask ->
      (modifiers and mask) != 0 && (allowedModifiers and mask) == 0
    }
  }

  private fun isRequiredModifierKey(keyCode: Int): Boolean {
    val modifierMask = getModifierMask(keyCode)
    return modifierMask != 0 && (requiredModifierMask and modifierMask) != 0
  }

  private fun hasRequiredModifier(event: GestureKeyEvent): Boolean =
    requiredModifierMask == 0 ||
      (normalizeModifiers(event.modifiers) and requiredModifierMask) == requiredModifierMask

  private fun handleModifier(event: GestureKeyEvent): Boolean {
    if (firstPressed && event.time - lastTimePressed > STEP_MILLIS) {
      resetState()
      return false
    }
    if (event.id == KeyEventId.KEY_PRESSED) {
      if (!firstPressed) {
        resetState()
        firstPressed = true
        lastTimePressed = event.time
        return false
      } else if (firstReleased) {
        secondPressed = true
        lastTimePressed = event.time
        return false
      }
    } else if (event.id == KeyEventId.KEY_RELEASED) {
      if (firstPressed && !firstReleased) {
        firstReleased = true
        lastTimePressed = event.time
        return false
      } else if (firstPressed && firstReleased && secondPressed) {
        resetState()
        // IntelliJ also requires ClientId.isCurrentlyUnderLocalId, always true in Ideate.
        if (actionKeyCode == -1) return run()
        return false
      }
    }
    resetState()
    return false
  }
}

private fun normalizeModifiers(modifiers: Int): Int {
  var normalized = modifiers
  if ((normalized and SHIFT_DOWN_MASK) != 0) normalized = normalized or SHIFT_MASK
  if ((normalized and ALT_DOWN_MASK) != 0) normalized = normalized or ALT_MASK
  if ((normalized and CTRL_DOWN_MASK) != 0) normalized = normalized or CTRL_MASK
  if ((normalized and META_DOWN_MASK) != 0) normalized = normalized or META_MASK
  return normalized
}

private fun hasUnsupportedModifiers(modifiers: Int): Boolean =
  (modifiers and SUPPORTED_MODIFIER_INPUT_MASKS.inv()) != 0

private fun getModifierMask(keyCode: Int): Int = KEY_CODE_TO_MODIFIER_MAP[keyCode] ?: 0

/**
 * The double click a keymap gesture stroke describes: a double press of its modifier key, needing
 * [requiredModifiers] held as well (0 when none), then optionally [actionKeyCode] (a double press
 * alone when -1). IntelliJ's `DoubleClickShortcut` (ModifierKeyDoubleClickHandler.kt lines
 * 682-693); its `ShortcutDispatcherKey` also carries the action key.
 */
internal data class DoubleClickShortcut(
  val modifierKeyCode: Int,
  val requiredModifiers: Int,
  val actionKeyCode: Int = -1,
)

/**
 * [DoubleClickShortcut] for a keymap gesture stroke, IntelliJ's `toDoubleClickShortcut`
 * (ModifierKeyDoubleClickHandler.kt lines 694-716) minus its `type != dblClick` check, since
 * Ideate's keymaps keep only `dblClick` gestures already. [stroke.keyCode] and [stroke.modifiers]
 * are AWT values, as `KeyStrokeText.parse` gives them (`*_DOWN_MASK` bits). Null when the key is
 * not a modifier, or the stroke's modifiers do not include the key's own flag.
 */
internal fun doubleClickShortcutOf(stroke: KeyStrokeModel): DoubleClickShortcut? {
  val modifierKeyCode = stroke.keyCode
  val modifierMask = KEY_CODE_TO_MODIFIER_MAP[modifierKeyCode] ?: return null
  val strokeModifiers = stroke.modifiers
  if (hasUnsupportedModifiers(strokeModifiers)) return null
  val shortcutModifiers = normalizeModifiers(strokeModifiers) and SUPPORTED_MODIFIER_MASKS
  if ((shortcutModifiers and modifierMask) == 0) return null
  val requiredModifiers = shortcutModifiers and modifierMask.inv()
  return DoubleClickShortcut(modifierKeyCode, requiredModifiers)
}
