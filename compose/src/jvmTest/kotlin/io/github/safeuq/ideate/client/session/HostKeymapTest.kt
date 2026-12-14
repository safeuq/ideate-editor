package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HostKeymapTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * The model carries the whole parent chain, ending in an empty default.
   */
  @Test
  fun `the model carries the whole parent chain, ending in an empty default`() {
    // A three-step chain on this system: on a Mac Eclipse (Mac OS X) → Mac OS X 10.5+ → $default,
    // elsewhere Default for GNOME → Default for XWin → $default.
    val chain =
      if (IS_MAC) listOf("Eclipse (Mac OS X)", Keymap.MAC_OS_X_10_5_PLUS_KEYMAP)
      else listOf(Keymap.GNOME_KEYMAP, Keymap.X_WINDOW_KEYMAP)
    val model = toModel(checkNotNull(KeymapManager.findKeymap(chain[0])))
    assertEquals(chain[0], model.name)
    assertEquals(chain[1], model.parentName)
    assertTrue(model.xmlText.decodeToString().contains("name=\"${chain[0]}\""))
    val parent = checkNotNull(model.parentKeymap)
    assertEquals(chain[1], parent.name)
    val root = checkNotNull(parent.parentKeymap)
    assertEquals(Keymap.DEFAULT_IDEA_KEYMAP, root.name)
    assertEquals(0, root.xmlText.size)
    assertNull(root.parentName)
    assertNull(root.parentKeymap)
  }
}
