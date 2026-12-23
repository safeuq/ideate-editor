package io.github.safeuq.ideate.client.desktop

import com.jetbrains.JBR
import com.jetbrains.SystemShortcuts.Shortcut
import com.jetbrains.rd.ide.model.KeyStrokeModel
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.SystemShortcut
import io.github.safeuq.ideate.client.ui.keymap.SystemShortcuts
import java.awt.event.KeyEvent

/** IntelliJ's `SystemShortcuts.readSystem`: the Mac's own shortcuts, from JetBrains Runtime. */
object MacSystemShortcuts {
  /** Reads them now and whenever the Mac's settings change. Nothing off macOS. */
  fun install() {
    if (!System.getProperty("os.name").startsWith("Mac") || !JBR.isSystemShortcutsSupported())
      return
    val system = JBR.getSystemShortcuts()
    fun read() {
      // Without them only the Keymap page's warning is missing, so the app goes on.
      try {
        SystemShortcuts.all = shortcutsOf(system.querySystemShortcuts()?.toList().orEmpty())
      } catch (readFailure: RuntimeException) {
        System.err.println("The Mac's shortcuts could not be read: $readFailure")
      }
    }
    read()
    system.setChangeListener(::read)
  }

  /** Without those that have no modifier or no key, and the window switching Ideate does itself. */
  internal fun shortcutsOf(system: List<Shortcut>): List<SystemShortcut> {
    val all = system.mapNotNull { shortcut ->
      // Null for some, e.g. ⌘Space, though the interface says it never is.
      val id: String? = shortcut.id
      val keyCode =
        if (shortcut.keyChar == KeyEvent.CHAR_UNDEFINED) shortcut.keyCode
        else KeyEvent.getExtendedKeyCodeForChar(shortcut.keyChar.code)
      if (shortcut.modifiers == 0 || keyCode == KeyEvent.VK_UNDEFINED || id in OWN_ACTIONS)
        return@mapNotNull null
      val name = SystemShortcuts.nameFrom(shortcut.description)
      SystemShortcut(id ?: "", stroke(keyCode, shortcut.modifiers), name)
    }
    // Some are there twice, e.g. ⌃← for "Move left a space" and for "Windows: Tile Left Half".
    val read = all.distinctBy { KeyStrokeText.toText(it.stroke) }
    // JetBrains Runtime doesn't list these two; macOS has them since version 11.
    val tabs =
      listOf(
        KeyEvent.VK_OPEN_BRACKET to "Select Next Tab Window",
        KeyEvent.VK_CLOSE_BRACKET to "Select Previous Tab Window",
      )
    return read +
      tabs
        .map { (keyCode, name) ->
          val modifiers = KeyStrokeText.META or KeyStrokeText.SHIFT
          SystemShortcut("CustomShortcut_$name", stroke(keyCode, modifiers), name)
        }
        .filterNot { tab -> read.any { KeyStrokeText.same(it.stroke, tab.stroke) } }
  }

  private fun stroke(keyCode: Int, modifiers: Int) =
    KeyStrokeModel(
      KeyStrokeText.UNDEFINED_CHAR,
      keyCode,
      KeyStrokeText.modifiersOf(modifiers),
      false,
    )

  private val OWN_ACTIONS = setOf("FocusNextApplicationWindow", "FocusPreviousApplicationWindow")
}
