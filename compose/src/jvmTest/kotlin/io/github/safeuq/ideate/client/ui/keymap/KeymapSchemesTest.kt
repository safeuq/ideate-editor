package io.github.safeuq.ideate.client.ui.keymap

import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import io.github.safeuq.ideate.client.connect.StoredFolder
import io.github.safeuq.ideate.client.testing.MemoryText
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The Keymap page's own list ([KeymapSchemes]): nothing is saved or sent before Apply. */
class KeymapSchemesTest {
  private val home: File = Files.createTempDirectory("ideate-keymaps").toFile()
  private val files = home.resolve("keymaps")
  private val state = MemoryText()
  private val logged = mutableListOf<String>()
  private val normalLog = KeymapManager.log

  /** "macOS" on a Mac, "XWin" (or GNOME, KDE) elsewhere. */
  private val base = checkNotNull(KeymapManager.findKeymap(KeymapManager.defaultKeymapName()))
  private val copyName = "${base.presentableName()} copy"

  private fun shortcut(first: String, second: String? = null) =
    KeymapShortcut.Keyboard(
      KeyboardShortcutModel(
        checkNotNull(KeyStrokeText.parse(first)),
        second?.let { checkNotNull(KeyStrokeText.parse(it)) },
      ),
    )

  @BeforeTest
  fun start() {
    KeymapManager.log = { logged += it }
    KeymapManager.storage = state
    restart()
  }

  /** What a new Ideate process does. */
  private fun restart() {
    KeymapManager.folder = StoredFolder(files)
    KeymapManager.loadUserKeymaps()
    KeymapManager.loadState(state.read())
  }

  @AfterTest
  fun reset() {
    files.deleteRecursivelyWithoutLinks()
    KeymapManager.loadUserKeymaps()
    KeymapManager.folder = null
    KeymapManager.storage = null
    KeymapManager.loadState(null)
    KeymapManager.log = normalLog
    home.delete()
  }

  /** Only the plain files this test wrote, then the folder. */
  private fun File.deleteRecursivelyWithoutLinks() {
    listFiles().orEmpty().forEach { it.delete() }
    delete()
  }

  private val control = shortcut("control alt R")
  private val other = shortcut("control alt 8")

  private fun shortcutsOf(keymap: Keymap, actionId: String) =
    KeymapShortcuts.allShortcuts(keymap)[actionId].orEmpty()

  private fun heard(during: () -> Unit): List<String> {
    val heard = mutableListOf<String>()
    val removeListener = KeymapManager.addListener { heard += it.name }
    try {
      during()
    } finally {
      removeListener()
    }
    return heard
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Two edits of a bundled keymap go into one copy, which the page shows at once; the files, the
   * active keymap and the listeners hear of it only on Apply, once.
   */
  @Test
  fun `edits stay on the page until Apply`() {
    val page = KeymapSchemes()
    assertFalse(page.isModified)
    val heard = heard {
      page.edit { it.withoutShortcuts("ReformatCode") }
      page.edit { it.withShortcut("Unwrap", control) }
      assertEquals(copyName, page.selected.name)
      assertTrue(page.isModified)
      assertSame(base, KeymapManager.activeKeymap)
      assertTrue(files.listFiles().isNullOrEmpty())
      page.apply()
    }
    assertEquals(listOf(copyName), heard)
    assertFalse(page.isModified)
    assertEquals(listOf("$copyName.xml"), files.list().orEmpty().toList())
    restart()
    assertEquals(copyName, KeymapManager.activeKeymap.name)
    assertEquals(emptyList(), shortcutsOf(KeymapManager.activeKeymap, "ReformatCode"))
    assertTrue(control in shortcutsOf(KeymapManager.activeKeymap, "Unwrap"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Reset Shortcuts gives the parent's shortcuts back, only where the action has its own; the copy
   * stays and stays active.
   */
  @Test
  fun `reset shortcuts gives the parent's back`() {
    assertFalse(KeymapSchemes().canReset("ReformatCode"))
    KeymapManager.applyChange(
      KeymapManager.mutableKeymap(base).withShortcut("ReformatCode", control),
    )
    val page = KeymapSchemes()
    assertTrue(page.canReset("ReformatCode"))
    page.edit { it.withParentShortcuts("ReformatCode") }
    assertFalse(page.canReset("ReformatCode"))
    page.apply()
    assertEquals(copyName, KeymapManager.activeKeymap.name)
    assertEquals(
      shortcutsOf(base, "ReformatCode"),
      shortcutsOf(KeymapManager.activeKeymap, "ReformatCode"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * "Revert changes" drops the edits and the copy they made; an edit taken back by hand leaves
   * nothing to apply.
   */
  @Test
  fun `revert and an undone edit leave nothing to apply`() {
    val page = KeymapSchemes()
    page.edit { it.withShortcut("Unwrap", control) }
    page.reset()
    assertFalse(page.isModified)
    assertSame(base, page.selected)
    page.edit { it.withShortcut("Unwrap", control) }
    page.apply()
    page.edit { it.withShortcut("Unwrap", other) }
    assertTrue(page.isModified)
    page.edit { it.withoutShortcut("Unwrap", other) }
    assertFalse(page.isModified)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Choosing another keymap is a change too, and Apply makes it active; the copy stays.
   */
  @Test
  fun `choosing a keymap makes it active on Apply`() {
    KeymapManager.applyChange(KeymapManager.mutableKeymap(base).withShortcut("Unwrap", control))
    val page = KeymapSchemes()
    page.select(base)
    assertTrue(page.isModified)
    assertEquals(copyName, KeymapManager.activeKeymap.name)
    page.apply()
    assertSame(base, KeymapManager.activeKeymap)
    assertTrue(page.keymaps.any { it.name == copyName })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Settings doesn't block the main window: a shortcut assigned there while the page has changes is
   * kept by Apply, for a copy made in both places as well; the page's own actions win.
   */
  @Test
  fun `a shortcut assigned elsewhere is not lost on Apply`() {
    val page = KeymapSchemes()
    page.edit { it.withShortcut("Unwrap", control) }
    assignShortcut(base, "ReformatCode", other, removeConflicts = false)
    page.savedChanged()
    page.edit { it.withoutShortcuts("OptimizeImports") }
    assignShortcut(KeymapManager.activeKeymap, "Unwrap", other, removeConflicts = false)
    page.savedChanged()
    page.apply()
    val active = KeymapManager.activeKeymap
    assertEquals(copyName, active.name)
    assertTrue(other in shortcutsOf(active, "ReformatCode"))
    assertTrue(control in shortcutsOf(active, "Unwrap"))
    assertFalse(other in shortcutsOf(active, "Unwrap"))
    assertEquals(emptyList(), shortcutsOf(active, "OptimizeImports"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * With no changes on the page, it shows what was changed elsewhere.
   */
  @Test
  fun `an unchanged page follows the active keymap`() {
    val page = KeymapSchemes()
    assignShortcut(base, "ReformatCode", other, removeConflicts = false)
    page.savedChanged()
    assertFalse(page.isModified)
    assertEquals(copyName, page.selected.name)
  }
}
