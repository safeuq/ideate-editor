package io.github.safeuq.ideate.client.ui.keymap

import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The keys macOS uses itself. */
class SystemShortcutsTest {
  @AfterTest
  fun forget() {
    SystemShortcuts.all = emptyList()
  }

  private fun stroke(text: String) = checkNotNull(KeyStrokeText.parse(text))

  private fun keys(first: String, second: String? = null) =
    KeymapShortcut.Keyboard(KeyboardShortcutModel(stroke(first), second?.let(::stroke)))

  private val keymap =
    Keymap(
      "Test",
      KeymapManager.defaultKeymapName(),
      mapOf(
        "Plain" to listOf(keys("control alt shift F11")),
        "First" to listOf(keys("control alt shift F11", "K")),
        "Second" to listOf(keys("control alt shift F10", "control alt shift F11")),
      ),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/535
   *
   * A conflict is a shortcut that starts with macOS's keys. The question before a new shortcut also
   * counts one that ends with them.
   */
  @Test
  fun `conflicts are found by the first keys`() {
    assertEquals(emptyList(), SystemShortcuts.conflicts(keymap))
    SystemShortcuts.all =
      listOf(
        SystemShortcut("36", stroke("control alt shift F11"), "Show Desktop"),
        SystemShortcut("1", stroke("control alt shift F9"), "Nothing here has it"),
      )
    val conflict = SystemShortcuts.conflicts(keymap).single()
    assertEquals("Show Desktop", conflict.system.name)
    assertEquals(setOf("Plain", "First"), conflict.actionIds.toSet())
    assertEquals(
      listOf("Show Desktop", "Show Desktop"),
      listOf("Plain", "Second").map { SystemShortcuts.takenOf(keymap, it).single().second },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/535
   *
   * The names macOS gives, e.g. a service's with its app and its id around it.
   */
  @Test
  fun `a service has a short name`() {
    assertEquals(
      "Search With WebSearchProvider",
      SystemShortcuts.nameFrom(
        "com.apple.Safari - Search With %WebSearchProvider@ - searchWithWebSearchProvider",
      ),
    )
    assertEquals("Mission Control", SystemShortcuts.nameFrom("Mission Control"))
    assertEquals("One - Two", SystemShortcuts.nameFrom("One - Two"))
    assertEquals("Unknown action", SystemShortcuts.nameFrom(null))
  }
}
