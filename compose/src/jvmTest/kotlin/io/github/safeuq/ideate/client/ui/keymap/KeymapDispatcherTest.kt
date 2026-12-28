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

    override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) {
      performed += "backend:${actionIds.first()}"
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

        override fun runOnBackend(
          actionIds: List<String>,
          answered: (enabled: Boolean) -> Boolean,
        ) {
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
   * Bug: https://github.com/safeuq/ideate-editor/issues/520
   *
   * A backend that doesn't answer: the first key waits its time and is given up with a message, the
   * next ones don't wait, and a late answer runs nothing. After that answer keys run again.
   */
  @Test
  fun aKeyWithoutAnAnswerIsGivenUp() {
    KeymapManager.loadState(null)
    val gotoDeclaration =
      if (KeymapManager.activeKeymap.name == Keymap.MAC_OS_X_10_5_PLUS_KEYMAP) "meta B"
      else "control B"
    KeymapShortcuts.backend = mapOf("GotoDeclaration" to emptyList())
    KeymapShortcuts.backendTexts = mapOf("GotoDeclaration" to "Go to Declaration")
    val oldAnswerMs = KeymapDispatcher.answerMs
    KeymapDispatcher.answerMs = 400
    val open = mutableListOf<(Boolean) -> Boolean>()
    val silent =
      object : KeyContext {
        override fun perform(actionId: String) = false

        override val editableText = false

        override fun runOnBackend(
          actionIds: List<String>,
          answered: (enabled: Boolean) -> Boolean,
        ) {
          open += answered
        }
      }
    fun press(context: KeyContext): Long {
      val start = System.nanoTime()
      assertTrue(KeymapDispatcher.dispatch(stroke(gotoDeclaration), context, now = 0))
      return (System.nanoTime() - start) / 1_000_000
    }
    try {
      assertTrue(press(silent) >= 400)
      assertEquals(
        "Go to Declaration: no answer from the IDE Backend",
        KeymapDispatcher.givenUp?.text,
      )
      val second = press(silent)
      assertTrue(second < 300, "The second key waited $second ms")
      assertEquals(listOf(false, false), open.map { it(true) })
      // The backend answered, so a key waits for its answer again.
      assertTrue(press(silent) >= 400)
    } finally {
      KeymapDispatcher.answerMs = oldAnswerMs
      KeymapDispatcher.backendAnswered()
      KeymapShortcuts.backend = emptyMap()
      KeymapShortcuts.backendTexts = emptyMap()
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
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * Tab asks for the live template's actions before it indents, as IntelliJ registers them
   * (PriorityEditorLangActions.xml) and its TabActionsPromoter orders them; in keymap order it
   * replaced the template's selected field with spaces.
   */
  @Test
  fun tabIsAskedAfterTheTemplatesActions() {
    assertEquals(
      listOf(
        "EditorChooseLookupItemReplace",
        "ExpandLiveTemplateByTab",
        "NextTemplateVariable",
        "EditorIndentSelection",
        "BraceOrQuoteOut",
        "NextParameter",
        "EditorTab",
        "EmacsStyleIndent",
      ),
      KeymapDispatcher.promote(
        listOf(
          "EditorChooseLookupItemReplace",
          "NextParameter",
          "EditorTab",
          "EmacsStyleIndent",
          "ExpandLiveTemplateByTab",
          "EditorIndentSelection",
          "NextTemplateVariable",
          "BraceOrQuoteOut",
        ),
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * Shift+Tab goes to the template's previous field before it takes indentation away.
   */
  @Test
  fun shiftTabAsksForThePreviousFieldFirst() {
    assertEquals(
      listOf("PreviousTemplateVariable", "EditorUnindentSelection"),
      KeymapDispatcher.promote(listOf("EditorUnindentSelection", "PreviousTemplateVariable")),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * Tab expands an abbreviation, e.g. `fori`, though the backend doesn't name that action to its
   * clients. It is asked for in one go with `EditorTab`, before it.
   */
  @Test
  fun tabExpandsAnAbbreviation() {
    KeymapShortcuts.backend = mapOf("EditorTab" to emptyList())
    val asked = mutableListOf<String>()
    val editor =
      object : KeyContext {
        override fun perform(actionId: String) = false

        override val editableText = true

        override fun runOnBackend(
          actionIds: List<String>,
          answered: (enabled: Boolean) -> Boolean,
        ) {
          asked += actionIds
          answered("ExpandLiveTemplateByTab" in actionIds)
        }
      }
    try {
      KeymapManager.loadState(null)
      assertTrue(KeymapDispatcher.dispatch(stroke("TAB"), editor, now = 0))
      assertEquals(listOf("ExpandLiveTemplateByTab", "EditorTab"), asked)
    } finally {
      KeymapShortcuts.backend = emptyMap()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/300
   *
   * Row 151: a key answered twice (disabled, then dropped after it threw) asks for its actions
   * once, not twice.
   */
  @Test
  fun aSecondAnswerIsIgnored() {
    val ids = listOf("CompareTwoFiles", "Diff.ShowDiff", "Compare.SameVersion")
    KeymapShortcuts.backend = ids.associateWith { emptyList() }
    val asked = mutableListOf<String>()
    val twice =
      object : KeyContext {
        override fun perform(actionId: String) = false

        override val editableText = false

        override fun runOnBackend(
          actionIds: List<String>,
          answered: (enabled: Boolean) -> Boolean,
        ) {
          asked += actionIds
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
