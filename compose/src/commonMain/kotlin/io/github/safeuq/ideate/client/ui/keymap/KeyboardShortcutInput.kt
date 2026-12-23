package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jetbrains.rd.ide.model.KeyStrokeModel
import com.jetbrains.rd.ide.model.KeyboardShortcutModel

/**
 * What the "Keyboard Shortcut" dialog holds, IntelliJ's `KeyboardShortcutPanel`: one or two key
 * strokes, or a double press of a modifier. [initial] is the shortcut it opens with.
 */
internal class KeyboardShortcutInput(initial: KeymapShortcut?) {
  var first: KeyStrokeModel? by mutableStateOf(null)
    private set

  var second: KeyStrokeModel? by mutableStateOf(null)
    private set

  /** The "Second stroke:" check box. */
  var secondEnabled: Boolean by mutableStateOf(false)
    private set

  var gesture: KeymapShortcut.Gesture? by mutableStateOf(null)
    private set

  /** Find Shortcut's mouse area only. */
  var mouse: KeymapShortcut.Mouse? by mutableStateOf(null)
    private set

  private val doubleClick = ModifierDoubleClickShortcutDetector()

  init {
    when (initial) {
      is KeymapShortcut.Keyboard -> {
        first = initial.model.firstKeyStroke
        second = initial.model.secondKeyStroke
        secondEnabled = second != null
      }
      is KeymapShortcut.Gesture -> gesture = initial
      is KeymapShortcut.Mouse -> mouse = initial
      null -> Unit
    }
  }

  /** `newShortcut`: null until there is a first stroke or a double press. */
  val shortcut: KeymapShortcut?
    get() {
      mouse?.let {
        return it
      }
      gesture?.let {
        return it
      }
      val first = first ?: return null
      return KeymapShortcut.Keyboard(KeyboardShortcutModel(first, second.takeIf { secondEnabled }))
    }

  fun firstPressed(stroke: KeyStrokeModel) {
    gesture = null
    mouse = null
    first = stroke
  }

  fun secondPressed(stroke: KeyStrokeModel) {
    second = stroke
  }

  fun enableSecond(enabled: Boolean) {
    secondEnabled = enabled
    if (enabled) {
      gesture = null
      mouse = null
    }
  }

  fun mousePressed(pressed: MouseStroke) {
    mouse = KeymapShortcut.Mouse(pressed.toText())
    gesture = null
    first = null
    second = null
  }

  /** The first field's keys, for a double press (`applyModifierGestureShortcut`). */
  fun modifierEvent(event: GestureKeyEvent) {
    val pressed = doubleClick.detect(event) ?: return
    gesture = pressed
    mouse = null
    first = null
    second = null
    secondEnabled = false
  }
}

/**
 * `KeyboardShortcutPanel.ModifierDoubleClickShortcutDetector`: a modifier pressed and released
 * twice, each step within 300 ms of the one before, e.g. Shift, Shift with Alt held.
 */
internal class ModifierDoubleClickShortcutDetector {
  private var keyCode: Int? = null
  private var modifiers = 0
  private var firstReleased = false
  private var secondPressed = false
  private var lastTime = 0L

  fun detect(event: GestureKeyEvent): KeymapShortcut.Gesture? {
    val mask = MODIFIER_KEYS[event.keyCode]
    if (mask == null) {
      reset()
      return null
    }
    if (keyCode != null && event.time - lastTime > TIMEOUT_MS) reset()
    when (event.id) {
      KeyEventId.KEY_PRESSED -> {
        val pressed = KeyStrokeText.modifiersOf(event.modifiers) or mask
        if (firstReleased && keyCode == event.keyCode && modifiers == pressed) secondPressed = true
        else {
          keyCode = event.keyCode
          modifiers = pressed
          firstReleased = false
          secondPressed = false
        }
        lastTime = event.time
      }
      KeyEventId.KEY_RELEASED ->
        when {
          keyCode != event.keyCode -> reset()
          !firstReleased -> {
            firstReleased = true
            lastTime = event.time
          }
          secondPressed -> {
            val stroke =
              KeyStrokeModel(KeyStrokeText.UNDEFINED_CHAR, event.keyCode, modifiers, false)
            reset()
            return KeymapShortcut.Gesture(KeyStrokeText.toText(stroke), "dblClick")
          }
        }
      else -> Unit
    }
    return null
  }

  private fun reset() {
    keyCode = null
    modifiers = 0
    firstReleased = false
    secondPressed = false
    lastTime = 0
  }

  private companion object {
    const val TIMEOUT_MS = 300L
  }
}

/** `getModifierMask`: each modifier key's own bit. */
internal val MODIFIER_KEYS =
  mapOf(
    VK_SHIFT to KeyStrokeText.SHIFT,
    VK_CONTROL to KeyStrokeText.CONTROL,
    VK_ALT to KeyStrokeText.ALT,
    VK_META to KeyStrokeText.META,
  )
