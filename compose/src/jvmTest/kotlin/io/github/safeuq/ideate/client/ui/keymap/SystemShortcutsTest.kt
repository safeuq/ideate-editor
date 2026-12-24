package io.github.safeuq.ideate.client.ui.keymap

import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.NotificationBalloon
import io.github.safeuq.ideate.client.ui.shortcutConflictBalloon
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The keys macOS uses itself. */
class SystemShortcutsTest {
  @AfterTest
  fun forget() {
    SystemShortcuts.reset()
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/587
   *
   * A pressed shortcut that macOS also has tells so once; an action the user said "Don't Show
   * Again" for doesn't, also after a restart.
   */
  @Test
  fun `a pressed conflict is told once`() {
    val macKeys = stroke("control alt shift F11")
    SystemShortcuts.all = listOf(SystemShortcut("36", macKeys, "Show Desktop"))
    fun press(vararg actionIds: String) =
      SystemShortcuts.onUserPressedShortcut(actionIds.toList(), macKeys, keymap = keymap)

    var stored: String? = null
    SystemShortcuts.storage =
      object : StoredText {
        override fun read() = stored

        override fun write(text: String) {
          stored = text
        }
      }
    SystemShortcuts.mute("Plain")
    press("Plain")
    assertEquals(null, SystemShortcuts.pressed)
    press("Plain", "First")
    assertEquals("First", SystemShortcuts.pressed?.actionId)
    assertEquals(0, SystemShortcuts.pressed?.others)
    SystemShortcuts.pressed = null
    press("First")
    assertEquals(null, SystemShortcuts.pressed)

    val muted = stored
    SystemShortcuts.reset()
    SystemShortcuts.loadState(muted)
    SystemShortcuts.all = listOf(SystemShortcut("36", macKeys, "Show Desktop"))
    press("Plain")
    assertEquals(null, SystemShortcuts.pressed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/587
   *
   * One conflict offers all three ways out; with more, only the keymap and "Don't Show Again".
   */
  @Test
  fun `the notification names the action and the ways out`() {
    val system = SystemShortcut("36", stroke("control alt shift F11"), "Show Desktop")
    val closed = mutableListOf<NotificationBalloon>()
    fun balloon(others: Int) =
      shortcutConflictBalloon(
        SystemShortcuts.Pressed("First", system, others),
        "Find <b>",
        {},
        {},
        { closed += it },
      )
    val one = balloon(0)
    assertEquals(
      listOf("Modify Shortcut", "Don't Show Again", "Change System Shortcuts"),
      one.actions.map { it.text },
    )
    assertEquals(
      "The Find &lt;b> shortcut conflicts with macOS shortcut 'Show Desktop'. " +
        "Modify this shortcut or change macOS system settings.",
      one.content,
    )
    one.actions[1].run()
    assertEquals(listOf(one), closed)
    assertEquals(listOf("Modify Shortcuts", "Don't Show Again"), balloon(2).actions.map { it.text })
  }
}
