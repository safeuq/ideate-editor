package io.github.safeuq.ideate.client.ui.keymap

/**
 * IntelliJ's `MouseShortcut`: [button] 1 (left), 2 (middle), 3 (right), 4 and up (side buttons), or
 * [WHEEL_UP] and [WHEEL_DOWN]; [modifiers] as in [KeyStrokeText]; [clicks] 1 or 2.
 */
data class MouseStroke(val button: Int, val modifiers: Int, val clicks: Int) {
  /** `KeymapTextContext.getMouseShortcutString`: `shift control meta alt button1 doubleClick`. */
  fun toText(): String = buildString {
    for ((bit, name) in NAMES) if (modifiers and bit != 0) append(name).append(' ')
    append("button").append(button)
    if (clicks > 1) append(" doubleClick")
  }

  companion object {
    const val WHEEL_UP = 143
    const val WHEEL_DOWN = 142

    private val NAMES =
      listOf(
        KeyStrokeText.SHIFT to "shift",
        KeyStrokeText.CONTROL to "control",
        KeyStrokeText.META to "meta",
        KeyStrokeText.ALT to "alt",
        KeyStrokeText.ALT_GRAPH to "altGraph",
      )

    /** `parseMouseShortcut`; null for `Force touch` and for what isn't a mouse shortcut. */
    fun parse(text: String): MouseStroke? {
      var button: Int? = null
      var modifiers = 0
      var clicks = 1
      for (word in text.split(' ').filter(String::isNotEmpty)) {
        val modifier =
          if (word == "ctrl") KeyStrokeText.CONTROL
          else NAMES.firstOrNull { it.second == word }?.first
        when {
          modifier != null -> modifiers = modifiers or modifier
          word == "doubleClick" -> clicks = 2
          word.startsWith("button") ->
            button = word.removePrefix("button").toIntOrNull() ?: return null
          else -> return null
        }
      }
      return button?.let { MouseStroke(it, modifiers, clicks) }
    }
  }
}
