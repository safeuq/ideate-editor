package io.github.safeuq.ideate.client.ui.component

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Keymap page's key caps, as `ShortcutTextList` lays them out; every character is 10 wide. */
class ShortcutKeyCapsTest {
  private fun keyboard(first: String, second: String? = null) =
    KeymapShortcut.keyboard(
      KeyboardShortcutModel(
        checkNotNull(KeyStrokeText.parse(first)),
        second?.let { checkNotNull(KeyStrokeText.parse(it)) },
      ),
    )

  private fun elements(shortcuts: List<KeymapShortcut>, maxWidth: Dp) =
    keyCapElements(shortcuts, maxWidth, { 10.dp * it.length }, { 10.dp * it.length }, mac = true)

  private fun text(elements: List<KeyCapElement>) =
    elements
      .mapNotNull {
        when (it) {
          is KeyCapElement.Cap -> "[${it.text}]"
          is KeyCapElement.Text -> it.text
          is KeyCapElement.Gap -> null
        }
      }
      .joinToString(" ")

  private val three =
    listOf(keyboard("alt meta L"), keyboard("control A"), KeymapShortcut.Mouse("meta button1"))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * One cap per key: ⌥, ⌘ and L are 20 wide with 3 between them, 66 in all; "Click" is its text
   * with 4 on each side, 58.
   */
  @Test
  fun `each key has its cap`() {
    assertEquals(66.dp, elements(three.take(1), 500.dp).width())
    assertEquals(20.dp + 3.dp + 58.dp, elements(three.drop(2), 500.dp).width())
    assertEquals(
      "[⌥] [⌘] [L] or [⌃] [A] or [⌘] [Click]",
      text(elements(three, 500.dp)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The last shortcuts go first: 66 + 8 + "or 2 more" (90) is 164; "…" is 10.
   */
  @Test
  fun `without room the last shortcuts are counted`() {
    assertEquals("[⌥] [⌘] [L] or [⌃] [A] or 1 more", text(elements(three, 250.dp)))
    assertEquals("[⌥] [⌘] [L] or 2 more", text(elements(three, 164.dp)))
    assertEquals("…", text(elements(three, 163.dp)))
    assertEquals("", text(elements(three, 9.dp)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The texts of `KeymapUtil.getShortcutText` and `getShortcutTexts`, on a Mac and off it.
   */
  @Test
  fun `the texts of every kind of shortcut`() {
    val chord = keyboard("meta K", "meta C")
    assertEquals("⌘K, ⌘C", chord.text(mac = true))
    assertEquals(listOf("⌘", "K", "⌘", "C"), chord.keyTexts(mac = true))
    assertEquals(listOf("Ctrl", "Alt", "L"), keyboard("control alt L").keyTexts(mac = false))
    val twice = KeymapShortcut.Mouse("control alt button1 doubleClick")
    assertEquals("⌃⌥Double Click", twice.text(mac = true))
    assertEquals(listOf("Ctrl", "Alt", "Double Click"), twice.keyTexts(mac = false))
    assertEquals("Middle-Click", KeymapShortcut.Mouse("button2").text(mac = true))
    assertEquals("Button 4 Click", KeymapShortcut.Mouse("button4").text(mac = true))
    assertEquals("Force touch", KeymapShortcut.Mouse("Force touch").text(mac = true))
    assertEquals("⇧ ⇧", KeymapShortcut.Gesture("shift SHIFT", "dblClick").text(mac = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Abbreviations come after the shortcuts, each as one cap of its text with 4 on each side, also a
   * single letter and an empty one.
   */
  @Test
  fun `abbreviations come after the shortcuts`() {
    fun caps(shortcuts: List<KeymapShortcut>, vararg abbreviations: String) =
      keyCapElements(
        shortcuts,
        500.dp,
        { 10.dp * it.length },
        { 10.dp * it.length },
        mac = true,
        abbreviations = abbreviations.toList(),
      )
    assertEquals("[⌥] [⌘] [L] or [rc] or [r]", text(caps(three.take(1), "rc", "r")))
    assertEquals(28.dp, caps(emptyList(), "rc").width())
    assertEquals(18.dp, caps(emptyList(), "r").width())
    assertEquals(8.dp, caps(emptyList(), "").width())
  }
}
