package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import io.github.safeuq.ideate.client.session.LookupKey
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.terminal.MODIFIER_KEYS

/**
 * The keyboard of a list over the editor while the editor keeps the focus, so that a soft keyboard
 * stays open: what is typed goes to the list and never into the code, as in IntelliJ, where the
 * popup has the focus.
 */
abstract class ListKeys(private val clipboardText: () -> String?) : EditorTextTarget {
  /** A key press; false for Escape, Back and shortcuts, which aren't the list's. */
  fun key(event: KeyEvent): Boolean {
    if (onKey(event)) return true
    if (event.isPaste) {
      pasteClipboard()
      return true
    }
    val isShortcut = event.isCtrlPressed || event.isMetaPressed || event.isAltPressed
    return !isShortcut &&
      event.key != Key.Escape &&
      event.key != Key.Back &&
      event.key !in MODIFIER_KEYS
  }

  /** What the list does with a key press; false: nothing. */
  protected abstract fun onKey(event: KeyEvent): Boolean

  override fun delete() = Unit

  override fun pasteClipboard() {
    clipboardText()?.let(::paste)
  }

  override fun copy() = Unit

  override fun cut() = Unit

  override fun selectAll() = Unit

  // As a shell: the keyboard just types.
  override fun textBeforeCaret(count: Int) = ""

  override fun textAfterCaret(count: Int) = ""

  override fun selectedText() = ""
}

/** The keymap's Paste. */
internal val KeyEvent.isPaste: Boolean
  get() = "\$Paste" in keyStrokeOf(this)?.let(KeymapShortcuts::actionIdsFor).orEmpty()

/** The usages popup's: `ShowUsagesTable.MySpeedSearch` before the table's own keys. */
internal class UsagesKeys(
  private val search: TreeSpeedSearch,
  clipboardText: () -> String?,
  private val usagesKey: (LookupKey) -> Unit,
) : ListKeys(clipboardText) {
  override fun onKey(event: KeyEvent): Boolean {
    if (search.onKey(event)) return true
    when (event.key) {
      Key.DirectionUp -> usagesKey(LookupKey.UP)
      Key.DirectionDown -> usagesKey(LookupKey.DOWN)
      Key.Enter,
      Key.NumPadEnter -> usagesKey(LookupKey.ACCEPT)
      else -> return false
    }
    return true
  }

  override fun type(character: Char) = insert(character.toString())

  override fun insert(text: String) {
    search.type(text)
  }

  /**
   * `SpeedSearchBase` hands the key to its field only when that is open; a line break is a space.
   */
  override fun paste(text: String) {
    if (search.text != null) search.type(text.replace('\n', ' '))
  }

  override fun enter() {
    search.close()
    usagesKey(LookupKey.ACCEPT)
  }

  override fun backspace() = search.backspace()
}
