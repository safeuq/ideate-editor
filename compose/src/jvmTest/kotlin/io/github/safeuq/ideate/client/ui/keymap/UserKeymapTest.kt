package io.github.safeuq.ideate.client.ui.keymap

import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import com.jetbrains.rd.ide.model.KeymapShortcutsModel
import io.github.safeuq.ideate.client.connect.StoredFolder
import io.github.safeuq.ideate.client.session.toModel
import io.github.safeuq.ideate.client.testing.MemoryText
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The user's own keymaps: `~/.ideate/keymaps`, [KeymapManager.applyChange] and the edits. */
class UserKeymapTest {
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * The first change to a keymap that came with Ideate goes into a copy, which becomes active; the
   * next change goes into the same copy, and another copy gets a number.
   */
  @Test
  fun `a change to a bundled keymap makes a copy, as getMutableKeymap does`() {
    KeymapManager.applyChange(
      KeymapManager.mutableKeymap(base).withShortcut("Unwrap", shortcut("control alt R")),
    )
    val copy = KeymapManager.activeKeymap
    assertEquals(copyName, copy.name)
    assertEquals(base.name, copy.parentName)
    assertSame(copy, KeymapManager.mutableKeymap(copy))
    assertEquals("$copyName 1", KeymapManager.mutableKeymap(base).name)
    assertFailsWith<IllegalStateException> { KeymapManager.applyChange(base) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * The file is IntelliJ's: the changed actions only, sorted by id, `shift ctrl meta alt` in that
   * order, an empty element for an action with no shortcut left.
   */
  @Test
  fun `the file is written as writeScheme writes it and read back the same`() {
    val copy =
      KeymapManager.mutableKeymap(base)
        .withShortcut("Zoom <\"in\">", shortcut("control alt K", "meta shift BACK_SPACE"))
        .withShortcut("Zoom <\"in\">", KeymapShortcut.Mouse("control button2"))
        .withShortcut("Later", KeymapShortcut.Gesture("shift SHIFT", "dblClick"))
        .let { keymap ->
          KeymapShortcuts.allShortcuts(base)["Find"]!!.fold(keymap) { result, each ->
            result.withoutShortcut("Find", each)
          }
        }
    KeymapManager.applyChange(copy)
    val text = files.resolve("$copyName.xml").readText()
    assertEquals(
      """
      <keymap version="1" name="$copyName" parent="${base.name}">
        <action id="Find" />
        <action id="Later">
          <keyboard-gesture-shortcut keystroke="shift SHIFT" modifier="dblClick" />
        </action>
        <action id="Zoom &lt;&quot;in&quot;&gt;">
          <keyboard-shortcut first-keystroke="ctrl alt k" second-keystroke="shift meta back_space" />
          <mouse-shortcut keystroke="control button2" />
        </action>
      </keymap>
      """
        .trimIndent(),
      text,
    )
    restart()
    assertEquals(copyName, KeymapManager.activeKeymap.name)
    assertEquals(copy.own, KeymapManager.activeKeymap.own)
    assertEquals(emptyList(), KeymapShortcuts.shortcutsOf("Find"))
    assertEquals(listOf("$copyName.xml"), files.list()!!.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * A list that is the parent's again leaves no entry (`areShortcutsEqualToParent`).
   */
  @Test
  fun `adding a shortcut and taking it away again leaves nothing`() {
    val added =
      KeymapManager.mutableKeymap(base).withShortcut("Find", shortcut("control alt shift K"))
    val inherited = KeymapShortcuts.allShortcuts(base).getValue("Find")
    assertEquals(
      mapOf("Find" to inherited + shortcut("control alt shift K")),
      added.own,
    )
    assertEquals(
      emptyMap(),
      added.withoutShortcut("Find", shortcut("control alt shift K")).own,
    )
    assertEquals(
      emptyMap(),
      KeymapManager.mutableKeymap(base).withShortcut("Find", inherited.first()).own,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * Each edit reaches the listeners, also when the keymap was active before: that is what sends it
   * to the backend. The keys follow at once.
   */
  @Test
  fun `an edit of the active keymap reaches the listeners and the keys`() {
    val heard = mutableListOf<Keymap>()
    val remove = KeymapManager.addListener { heard += it }
    try {
      KeymapManager.applyChange(
        KeymapManager.mutableKeymap(base).withShortcut("One", shortcut("control alt shift K")),
      )
      assertTrue("One" in KeymapShortcuts.actionIdsFor(shortcut("control alt shift K").stroke))
      KeymapManager.applyChange(
        KeymapManager.activeKeymap.withShortcut("Two", shortcut("control alt shift L")),
      )
      assertTrue("Two" in KeymapShortcuts.actionIdsFor(shortcut("control alt shift L").stroke))
    } finally {
      remove()
    }
    assertEquals(listOf(copyName, copyName), heard.map { it.name })
    val sent = toModel(heard.last())
    assertEquals(base.name, sent.parentName)
    assertTrue("<action id=\"Two\">" in sent.xmlText.decodeToString())
    assertEquals(base.name, sent.parentKeymap?.name)
  }

  private val KeymapShortcut.Keyboard.stroke
    get() = model.firstKeyStroke

  /** Runs [test] with a backend that sent [backend], keymap name to shortcut per action. */
  private fun withBackend(
    vararg backend: Pair<String, Map<String, KeymapShortcut.Keyboard>>,
    test: () -> Unit,
  ) {
    KeymapShortcuts.backend = backend.associate { (actionId, keymaps) ->
      actionId to keymaps.map { (name, sent) -> KeymapShortcutsModel(name, listOf(sent.model)) }
    }
    try {
      test()
    } finally {
      KeymapShortcuts.backend = emptyMap()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * An action the user never touched has the backend's shortcut in a copy too: the one sent for the
   * copy's parent, or for the backend's own keymap of the copy's name.
   */
  @Test
  fun `an untouched action keeps the backend's shortcut in a copy`() {
    val sent = shortcut("control alt shift J")
    withBackend(
      "SentForTheParent" to mapOf(base.name to sent),
      "SentForTheCopy" to mapOf(copyName to sent),
    ) {
      KeymapManager.applyChange(
        KeymapManager.mutableKeymap(base).withShortcut("One", shortcut("control alt shift K")),
      )
      assertEquals(
        listOf("SentForTheCopy", "SentForTheParent"),
        KeymapShortcuts.actionIdsFor(sent.stroke).sorted(),
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * D27: a shortcut the user removed stays removed, also when the backend has its own keymap of the
   * copy's name.
   */
  @Test
  fun `a removed shortcut stays removed when the backend sends it for the copy`() {
    val sent = shortcut("control alt shift J")
    withBackend("Removed" to mapOf(base.name to sent, copyName to sent)) {
      KeymapManager.applyChange(KeymapManager.mutableKeymap(base).withoutShortcut("Removed", sent))
      assertEquals(mapOf("Removed" to emptyList()), KeymapManager.activeKeymap.own)
      assertEquals(emptyList(), KeymapShortcuts.actionIdsFor(sent.stroke))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * Until there is a Reset (issue 323), Keymap ▾ is the way back: choosing the parent gives its
   * shortcuts, and the copy stays in the list, right after its parent, also after a restart.
   */
  @Test
  fun `choosing the parent brings its shortcuts back and keeps the copy`() {
    KeymapManager.applyChange(
      KeymapManager.mutableKeymap(base).withShortcut("One", shortcut("control alt shift K")),
    )
    KeymapManager.setActiveKeymap(base)
    repeat(2) {
      assertEquals(base.name, KeymapManager.activeKeymap.name)
      assertEquals(emptyList(), KeymapShortcuts.shortcutsOf("One"))
      assertEquals(
        listOf(base.name, copyName),
        KeymapManager.popupKeymaps().take(2).map { it.name },
      )
      restart()
    }
    KeymapManager.setActiveKeymap(checkNotNull(KeymapManager.findKeymap(copyName)))
    assertEquals(listOf(shortcut("control alt shift K").model), KeymapShortcuts.shortcutsOf("One"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * A half file names its parent, which is used instead; without that, the default. One line says
   * so, the file stays as it is, and a new copy doesn't take its name.
   */
  @Test
  fun `an active keymap that can't be read falls back and its file is left alone`() {
    val emacs = checkNotNull(KeymapManager.findKeymap("Emacs"))
    KeymapManager.applyChange(
      KeymapManager.mutableKeymap(emacs).withShortcut("One", shortcut("control alt shift K")),
    )
    val file = files.resolve("Emacs copy.xml")
    val half = file.readText().dropLast(20)
    file.writeText(half)
    restart()
    assertEquals("Emacs", KeymapManager.activeKeymap.name)
    assertEquals("Emacs copy 1", KeymapManager.mutableKeymap(emacs).name)
    assertEquals(half, file.readText())
    assertEquals(1, logged.count { "using Emacs" in it }, "$logged")

    file.delete()
    logged.clear()
    restart()
    assertEquals(base.name, KeymapManager.activeKeymap.name)
    assertEquals(listOf("Keymap Emacs copy can't be used, using ${base.name}"), logged)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * The file name is IntelliJ's (`FileUtil.sanitizeFileName(name, false)`): it can't leave the
   * folder, and a taken name gets a number.
   */
  @Test
  fun `a keymap's name can't lead out of the folder`() {
    assertEquals("Mac OS X 10_5_ copy", StoredFolder.fileNameFor("Mac OS X 10.5+ copy", listOf()))
    assertEquals("______a_b_c", StoredFolder.fileNameFor("../../a/b:c", listOf()))
    assertEquals("a_b2", StoredFolder.fileNameFor("a:b", listOf("A_B")))
    KeymapManager.applyChange(Keymap("../../out:side", base.name, emptyMap()))
    assertEquals(listOf("______out_side.xml"), files.list()!!.toList())
    assertEquals(listOf("keymaps"), home.list()!!.toList())
    restart()
    assertEquals("../../out:side", KeymapManager.activeKeymap.name)
    assertNull(logged.firstOrNull())
  }
}
