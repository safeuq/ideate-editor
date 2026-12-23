package io.github.safeuq.ideate.client.ui.keymap

import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import com.jetbrains.rd.ide.model.KeymapShortcutsModel
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KeymapShortcutsTest {
  private fun stroke(text: String) = checkNotNull(KeyStrokeText.parse(text)) { "No stroke $text" }

  private fun table(
    keymapName: String,
    backend: Map<String, List<KeymapShortcutsModel>> = emptyMap(),
  ) = KeymapShortcuts.tableFor(KeymapManager.loadBundledKeymap(keymapName), backend)

  private fun ids(keymapName: String, first: String, second: String? = null) =
    KeymapShortcuts.actionIdsFor(
      table(keymapName),
      stroke(first),
      second?.let(::stroke),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Every key stroke in the 15 keymap files parses.
   */
  @Test
  fun `every key stroke in the 15 keymap files parses`() {
    val folder = File(checkNotNull(javaClass.classLoader.getResource("keymaps")).toURI())
    val files = folder.listFiles { file -> file.name.endsWith(".xml") }.orEmpty()
    assertEquals(15, files.size)
    val strokes = Regex("""(?:first-|second-)keystroke="([^"]*)"""")
    for (file in files) {
      for (match in strokes.findAll(file.readText())) {
        val text = match.groupValues[1]
        val parsed = KeyStrokeText.parse(text)
        checkNotNull(parsed) { "${file.name}: $text" }
        // The same as AWT's own reading of it.
        val awt = javax.swing.KeyStroke.getKeyStroke(text.uppercaseKeyName())
        assertEquals(awt.keyCode, parsed.keyCode, "${file.name}: $text")
        assertEquals(awt.modifiers and ALL_DOWN_MASKS, parsed.modifiers, "${file.name}: $text")
      }
      // Reading the whole file (and its parents) fails on any stroke it can't read.
      table(file.name.removeSuffix(".xml"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * The key names are AWT's.
   */
  @Test
  fun `the key names are AWT's`() {
    for ((name, code) in KeyStrokeText.KEY_CODES) {
      assertEquals(KeyEvent::class.java.getField("VK_" + name.uppercase()).getInt(null), code, name)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * MacOS meta O is GotoClass.
   */
  @Test
  fun `macOS meta O is GotoClass`() {
    assertEquals("GotoClass", ids(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP, "meta O").first())
    assertEquals("GotoClass", ids(Keymap.DEFAULT_IDEA_KEYMAP, "control N").first())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * A Mac OS X keymap swaps Ctrl and Meta in what it takes from its parent.
   */
  @Test
  fun `a Mac OS X keymap swaps Ctrl and Meta in what it takes from its parent`() {
    // $default's Reformat Code is Ctrl+Alt+L; Mac OS X 10.5+ doesn't list it.
    assertEquals(listOf("ReformatCode"), ids(Keymap.DEFAULT_IDEA_KEYMAP, "control alt L"))
    assertTrue("ReformatCode" in ids(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP, "meta alt L"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * An action the keymap lists empty has no shortcut.
   */
  @Test
  fun `an action the keymap lists empty has no shortcut`() {
    // Mac OS X 10.5+: <action id="MainMenuButton.ShowMenu" />.
    assertEquals(
      emptyList(),
      table(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP).shortcuts["MainMenuButton.ShowMenu"],
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Emacs C-x C-f is a two-stroke GotoFile.
   */
  @Test
  fun `Emacs C-x C-f is a two-stroke GotoFile`() {
    assertEquals(listOf("GotoFile"), ids("Emacs", "control X", "control F"))
    assertEquals(emptyList(), ids("Emacs", "control F").filter { it == "GotoFile" })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/425
   *
   * The terminal plugin's own shortcuts go into the named keymaps and are inherited.
   */
  @Test
  fun `the terminal plugin's own shortcuts go into the named keymaps and are inherited`() {
    val copy = "Terminal.CopySelectedText"
    assertTrue(copy in ids("\$default", "control C"))
    assertTrue(copy in ids("Emacs", "control C"))
    assertTrue(copy in ids("Mac OS X 10.5+", "meta C"))
    assertTrue(copy !in ids("Mac OS X 10.5+", "control C"))
    assertTrue(copy in ids("Default for XWin", "control shift C"))
    assertTrue("Terminal.Paste" in ids("Mac OS X 10.5+", "meta V"))
    assertTrue("Terminal.ClearBuffer" in ids("Mac OS X 10.5+", "meta K"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/463
   *
   * Add Logpoint's shortcuts from intellij.debugger.logpoints.frontend.xml: Ctrl+Alt+F8 (⌘⌥F8 on
   * macOS through the Ctrl/⌘ swap), Ctrl+Alt+8 instead on the Linux keymaps.
   */
  @Test
  fun `Add Logpoint has the logpoint plugin's shortcuts`() {
    assertTrue("AddLogpoint" in ids("\$default", "control alt F8"))
    assertTrue("AddLogpoint" in ids("Mac OS X 10.5+", "meta alt F8"))
    assertTrue("AddLogpoint" in ids("Default for GNOME", "control alt 8"))
    assertTrue("AddLogpoint" !in ids("Default for GNOME", "control alt F8"))
    assertTrue("AddLogpoint" !in ids("Default for XWin", "control alt F8"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * The backend fills in actions the keymap doesn't cover, without Shift letters.
   */
  @Test
  fun `the backend fills in actions the keymap doesn't cover, without Shift letters`() {
    fun shortcut(text: String) = KeyboardShortcutModel(stroke(text), null)
    val backend =
      mapOf(
        "Terminal.SmartCommandExecution.Run" to
          listOf(
            KeymapShortcutsModel("\$default", listOf(shortcut("control C"), shortcut("shift C"))),
            KeymapShortcutsModel("Emacs", listOf(shortcut("alt W"))),
          ),
        // Listed by the keymap: the backend's entry is not used.
        "\$Copy" to listOf(KeymapShortcutsModel("\$default", listOf(shortcut("alt C")))),
      )
    val table = table(Keymap.DEFAULT_IDEA_KEYMAP, backend)
    assertEquals(
      listOf(stroke("control C")),
      table.shortcuts.getValue("Terminal.SmartCommandExecution.Run").map { it.firstKeyStroke },
    )
    assertEquals(
      listOf(stroke("control C"), stroke("control INSERT")),
      table.shortcuts.getValue("\$Copy").map { it.firstKeyStroke },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * The double Shift gesture is SearchEverywhere.
   */
  @Test
  fun `the double Shift gesture is SearchEverywhere`() {
    assertEquals(
      listOf("SearchEverywhere"),
      table(Keymap.DEFAULT_IDEA_KEYMAP).gestures["shift shift"],
    )
  }

  private companion object {
    const val ALL_DOWN_MASKS =
      InputEvent.SHIFT_DOWN_MASK or
        InputEvent.CTRL_DOWN_MASK or
        InputEvent.META_DOWN_MASK or
        InputEvent.ALT_DOWN_MASK or
        InputEvent.ALT_GRAPH_DOWN_MASK

    /** AWT's `getKeyStroke` wants the key name in capitals and `ctrl`, not `control`. */
    fun String.uppercaseKeyName(): String {
      val words = split(' ').filter { it.isNotEmpty() }
      val modifiers =
        words.dropLast(1).map {
          when (it.lowercase()) {
            "control" -> "ctrl"
            "altgr" -> "altGraph"
            else -> it.lowercase()
          }
        }
      return (modifiers + words.last().uppercase()).joinToString(" ")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * The tool window keys reach Ideate's windows by IntelliJ's action ids.
   */
  @Test
  fun `the tool window keys reach Ideate's windows by IntelliJ's action ids`() {
    val id = io.github.safeuq.ideate.client.ui.activateToolWindowActionId("Problems View")
    assertEquals("ActivateProblemsViewToolWindow", id)
    assertTrue("ActivateTerminalToolWindow" in ids("\$default", "alt F12"))
    assertTrue(id in ids("\$default", "alt 6"))
    assertTrue("ActivateProjectToolWindow" in ids("Mac OS X 10.5+", "meta 1"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Terminal.Find has Find's shortcuts (`use-shortcut-of="Find"`), so ⌘F finds in the terminal.
   */
  @Test
  fun `Terminal Find uses the shortcuts of Find`() {
    assertTrue("Terminal.Find" in ids(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP, "meta F"))
    assertTrue("Terminal.Find" in ids(Keymap.DEFAULT_IDEA_KEYMAP, "control F"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The Keymap page's External Build Systems didn't say "inherited from Jump to Source" and so on.
   */
  @Test
  fun `the External System actions borrow their shortcuts`() {
    val borrowed =
      listOf("DetachProject", "OpenConfig", "ExpandAll", "CollapseAll").associateWith {
        KeymapShortcuts.boundTo("ExternalSystem.$it")
      }
    assertEquals(
      mapOf(
        "DetachProject" to "\$Delete",
        "OpenConfig" to "EditSource",
        "ExpandAll" to "ExpandAll",
        "CollapseAll" to "CollapseAll",
      ),
      borrowed,
    )
    assertTrue("ExternalSystem.OpenConfig" in ids(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP, "F4"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The backend sends F4 in `$default` for Open External Config. macOS's own Jump to Source, ⌘↓ or
   * F4, counts: Ideate showed F4 only.
   */
  @Test
  fun `a borrowed shortcut is the keymap's, not the one the backend sent`() {
    val sent = checkNotNull(KeyStrokeText.parse("F4"))
    val backend =
      mapOf(
        "ExternalSystem.OpenConfig" to
          listOf(KeymapShortcutsModel("\$default", listOf(KeyboardShortcutModel(sent, null)))),
      )
    val keymap = checkNotNull(KeymapManager.findKeymap(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP))
    val all = KeymapShortcuts.tableFor(keymap, backend).all
    assertEquals(2, all["EditSource"]?.size)
    assertEquals(all["EditSource"], all["ExternalSystem.OpenConfig"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The terminal menu's shortcuts from the plugin's XML: ⌘T (Ctrl+Shift+T elsewhere) New Tab,
   * Shift+Page Up, Ctrl+↑, and Close Tab with CloseContent's.
   */
  @Test
  fun `terminal menu actions have the plugin's shortcuts`() {
    val mac = Keymap.MAC_OS_X_10_5_PLUS_KEYMAP
    assertTrue("Terminal.NewTab" in ids(mac, "meta T"))
    assertTrue("Terminal.NewTab" !in ids(mac, "meta shift T"))
    assertTrue("Terminal.NewTab" in ids(Keymap.DEFAULT_IDEA_KEYMAP, "control shift T"))
    assertTrue("Terminal.PageUp" in ids(Keymap.DEFAULT_IDEA_KEYMAP, "shift PAGE_UP"))
    assertTrue("Terminal.LineUp" in ids(Keymap.DEFAULT_IDEA_KEYMAP, "control UP"))
    assertTrue("Terminal.CloseTab" in ids(mac, "meta W"))
  }
}
