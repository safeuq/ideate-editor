package io.github.safeuq.ideate.client.ui.keymap

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class KeymapManagerTest {
  @AfterTest
  fun reset() {
    KeymapManager.storage = null
    KeymapManager.loadState(null)
  }

  @Test
  fun `the mac list is the client's list in its order`() {
    val names =
      KeymapManager.popupKeymaps(isMac = true).map { keymap ->
        if (keymap.name == Keymap.MAC_OS_X_10_5_PLUS_KEYMAP) "IntelliJ (macOS)"
        else keymap.presentableName(isMac = true)
      }
    assertEquals(
      listOf(
        "IntelliJ (macOS)",
        "Eclipse",
        "Eclipse (macOS)",
        "Emacs",
        "IntelliJ IDEA Classic",
        "macOS System Shortcuts",
        "NetBeans",
        "Sublime Text",
        "Sublime Text (macOS)",
        "Visual Studio",
        "Visual Studio (macOS)",
      ),
      names,
    )
  }

  @Test
  fun `off a mac the macOS keymaps are hidden and XWin comes first`() {
    val names = KeymapManager.popupKeymaps(isMac = false).map { it.name }
    assertEquals(Keymap.X_WINDOW_KEYMAP, names.first())
    assertFalse(names.any { it.startsWith("Mac OS X") || it.endsWith("OSX") })
  }

  @Test
  fun `keymap xml round trips`() {
    KeymapManager.setActiveKeymap(checkNotNull(KeymapManager.findKeymap("Emacs")))
    val saved = KeymapManager.getState()
    assertEquals(
      "<application>\n  <component name=\"KeymapManager\">\n" +
        "    <active_keymap name=\"Emacs\" />\n  </component>\n</application>\n",
      saved,
    )
    KeymapManager.loadState(null)
    KeymapManager.loadState(saved)
    assertEquals("Emacs", KeymapManager.activeKeymap.name)
  }

  @Test
  fun `the default keymap writes no element`() {
    assertEquals(
      "<application>\n  <component name=\"KeymapManager\">\n  </component>\n</application>\n",
      KeymapManager.getState(),
    )
  }

  @Test
  fun `an unknown or blank name loads the default`() {
    KeymapManager.loadState("""<active_keymap name="macOS copy" />""")
    assertEquals(KeymapManager.defaultKeymapName(), KeymapManager.activeKeymap.name)
    KeymapManager.loadState("""<active_keymap name="" />""")
    assertEquals(KeymapManager.defaultKeymapName(), KeymapManager.activeKeymap.name)
  }

  @Test
  fun `parent names come from the files`() {
    // Both files say parent="${'$'}default"; the plan's "Mac OS X 10.5+ → Mac OS X" was wrong.
    val parents = KeymapManager.allKeymaps(isMac = true).associate { it.name to it.parentName }
    assertEquals(Keymap.DEFAULT_IDEA_KEYMAP, parents[Keymap.MAC_OS_X_10_5_PLUS_KEYMAP])
    assertEquals(Keymap.DEFAULT_IDEA_KEYMAP, parents[Keymap.MAC_OS_X_KEYMAP])
    assertEquals(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP, parents["Eclipse (Mac OS X)"])
    assertNull(parents[Keymap.DEFAULT_IDEA_KEYMAP])
  }

  @Test
  fun `unix desktop picks the longest matching name first`() {
    assertEquals(UnixDesktop.GNOME, UnixDesktop.find("ubuntu:GNOME", null, null))
    assertEquals(UnixDesktop.OTHER, UnixDesktop.find("Budgie:GNOME", null, null))
    assertEquals(UnixDesktop.KDE, UnixDesktop.find(null, null, "true"))
    assertNull(UnixDesktop.find(null, null, null))
  }
}
