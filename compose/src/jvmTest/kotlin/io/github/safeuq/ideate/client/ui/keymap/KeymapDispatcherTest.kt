package io.github.safeuq.ideate.client.ui.keymap

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeymapDispatcherTest {
  private class RecordingContext(
    override val editableText: Boolean = false,
    private val known: Set<String> = emptySet(),
    private val backendEnabled: Boolean = true,
  ) : KeyContext {
    val performed = mutableListOf<String>()
    val asked = mutableListOf<String>()

    override fun perform(actionId: String): Boolean {
      asked += actionId
      if (actionId !in known) return false
      performed += actionId
      return true
    }

    override fun runOnBackend(actionId: String, answered: (enabled: Boolean) -> Unit) {
      performed += "backend:$actionId"
      answered(backendEnabled)
    }
  }

  private fun stroke(text: String) = checkNotNull(KeyStrokeText.parse(text))

  @AfterTest
  fun reset() {
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Emacs C-x waits, then C-f finds GotoFile.
   */
  @Test
  fun `Emacs C-x waits, then C-f finds GotoFile`() {
    KeymapManager.loadState("""<active_keymap name="Emacs" />""")
    val context = RecordingContext(known = setOf("GotoFile"))
    assertTrue(KeymapDispatcher.dispatch(stroke("control X"), context, now = 1_000))
    assertNotNull(KeymapDispatcher.waitingText)
    assertEquals(emptyList(), context.performed)
    assertTrue(KeymapDispatcher.dispatch(stroke("control F"), context, now = 1_500))
    assertEquals(listOf("GotoFile"), context.performed)
    assertNull(KeymapDispatcher.waitingText)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * A second stroke after two seconds is a first stroke again.
   */
  @Test
  fun `a second stroke after two seconds is a first stroke again`() {
    KeymapManager.loadState("""<active_keymap name="Emacs" />""")
    val context = RecordingContext(known = setOf("GotoFile"))
    KeymapDispatcher.dispatch(stroke("control X"), context, now = 1_000)
    KeymapDispatcher.dispatch(stroke("control F"), context, now = 3_500)
    assertFalse("GotoFile" in context.performed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * The go-to shortcuts find GotoClass.
   */
  @Test
  fun `the go-to shortcuts find GotoClass`() {
    val context = RecordingContext(known = setOf("GotoClass"))
    KeymapManager.loadState(null)
    val goToClass =
      if (KeymapManager.activeKeymap.name == Keymap.MAC_OS_X_10_5_PLUS_KEYMAP) "meta O"
      else "control N"
    assertTrue(KeymapDispatcher.dispatch(stroke(goToClass), context, now = 0))
    assertEquals(listOf("GotoClass"), context.performed)
    // macOS's ⌘O, wherever the Mac keymap is loaded.
    if (KeymapManager.findKeymap(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP) != null) {
      KeymapManager.loadState("""<active_keymap name="Mac OS X 10.5+" />""")
      context.performed.clear()
      assertTrue(KeymapDispatcher.dispatch(stroke("meta O"), context, now = 0))
      assertEquals(listOf("GotoClass"), context.performed)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * A letter in editable text types.
   */
  @Test
  fun `a letter in editable text types`() {
    val context = RecordingContext(editableText = true, known = setOf("\$SelectAll"))
    assertFalse(KeymapDispatcher.dispatch(stroke("A"), context, now = 0))
    assertFalse(KeymapDispatcher.dispatch(stroke("7"), context, now = 0))
    assertEquals(emptyList(), context.asked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * A stroke no keymap names is not a shortcut.
   */
  @Test
  fun `a stroke no keymap names is not a shortcut`() {
    val context = RecordingContext()
    assertFalse(KeymapDispatcher.dispatch(stroke("control alt shift meta F11"), context, now = 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * `IdeKeyEventDispatcher.processAction` keeps a key only when an action ran: a key whose backend
   * action is disabled goes on to the focused field or the system.
   */
  @Test
  fun `a key whose backend action is disabled is not taken`() {
    KeymapManager.loadState(null)
    val gotoDeclaration =
      if (KeymapManager.activeKeymap.name == Keymap.MAC_OS_X_10_5_PLUS_KEYMAP) "meta B"
      else "control B"
    KeymapShortcuts.backend = mapOf("GotoDeclaration" to emptyList())
    try {
      val off = RecordingContext(backendEnabled = false)
      assertFalse(KeymapDispatcher.dispatch(stroke(gotoDeclaration), off, now = 0))
      assertEquals(listOf("backend:GotoDeclaration"), off.performed)
      assertTrue(KeymapDispatcher.dispatch(stroke(gotoDeclaration), RecordingContext(), now = 0))
    } finally {
      KeymapShortcuts.backend = emptyMap()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * A backend answer slower than 100 ms leaves a line with the key, the ids and the time.
   */
  @Test
  fun `a slow backend answer is logged`() {
    KeymapManager.loadState(null)
    val gotoDeclaration =
      if (KeymapManager.activeKeymap.name == Keymap.MAC_OS_X_10_5_PLUS_KEYMAP) "meta B"
      else "control B"
    KeymapShortcuts.backend = mapOf("GotoDeclaration" to emptyList())
    val lines = mutableListOf<String>()
    val oldLog = KeymapDispatcher.log
    KeymapDispatcher.log = { lines += it }
    val slow =
      object : KeyContext {
        override fun perform(actionId: String) = false

        override val editableText = false

        override fun runOnBackend(actionId: String, answered: (enabled: Boolean) -> Unit) {
          Thread {
            Thread.sleep(150)
            answered(true)
          }
            .start()
        }
      }
    try {
      assertTrue(KeymapDispatcher.dispatch(stroke(gotoDeclaration), slow, now = 0))
      assertEquals(1, lines.size)
      assertTrue("[GotoDeclaration], ran" in lines.single(), lines.single())
      lines.clear()
      KeymapDispatcher.dispatch(stroke(gotoDeclaration), RecordingContext(), now = 0)
      assertEquals(emptyList(), lines)
    } finally {
      KeymapDispatcher.log = oldLog
      KeymapShortcuts.backend = emptyMap()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/304
   *
   * Row 146: ⌘D in the Commit list asks Compare.SameVersion before CompareTwoFiles, as IntelliJ's
   * VcsActionPromoter orders them; keymap order alone opened the Select File to Compare dialog.
   */
  @Test
  fun vcsPairsAreAskedInPromotedOrder() {
    assertEquals(
      listOf("Compare.SameVersion", "CompareTwoFiles", "Diff.ShowDiff"),
      KeymapDispatcher.promote(listOf("CompareTwoFiles", "Diff.ShowDiff", "Compare.SameVersion")),
    )
    // Already in order, or only one of a pair: unchanged.
    assertEquals(
      listOf("Diff.ShowDiff", "CompareTwoFiles"),
      KeymapDispatcher.promote(listOf("Diff.ShowDiff", "CompareTwoFiles")),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/300
   *
   * Row 151: an action answered twice (disabled, then dropped after it threw) asks the next
   * candidate once, not twice.
   */
  @Test
  fun aSecondAnswerForOneActionIsIgnored() {
    val ids = listOf("CompareTwoFiles", "Diff.ShowDiff", "Compare.SameVersion")
    KeymapShortcuts.backend = ids.associateWith { emptyList() }
    val asked = mutableListOf<String>()
    val twice =
      object : KeyContext {
        override fun perform(actionId: String) = false

        override val editableText = false

        override fun runOnBackend(actionId: String, answered: (enabled: Boolean) -> Unit) {
          asked += actionId
          answered(false)
          answered(false)
        }
      }
    try {
      KeymapManager.loadState(null)
      val compare =
        if (KeymapManager.activeKeymap.name == Keymap.MAC_OS_X_10_5_PLUS_KEYMAP) "meta D"
        else "control D"
      assertFalse(KeymapDispatcher.dispatch(stroke(compare), twice, now = 0))
      assertEquals(asked.distinct(), asked)
      assertTrue(asked.containsAll(ids), asked.toString())
    } finally {
      KeymapShortcuts.backend = emptyMap()
    }
  }
}
