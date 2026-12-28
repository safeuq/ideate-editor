package io.github.safeuq.ideate.client.ui.keymap

import io.github.safeuq.ideate.client.ui.IS_MAC
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * IntelliJ's six built-in modifier double-click registrations (`ModifierKeyDoubleClickHandler`'s
 * `init`, lines 78-87): double press the multi-caret modifier (Alt on macOS, Ctrl elsewhere,
 * `getMultiCaretActionModifier`, line 616), keep it held, then an arrow, Home or End.
 */
class MultiCaretGestureTest {
  private class RecordingContext : KeyContext {
    override val editableText = false
    val performed = mutableListOf<String>()

    override fun perform(actionId: String) = false

    override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) {
      performed += "backend:${actionIds.first()}"
      answered(true)
    }
  }

  private val modifierKeyCode = if (IS_MAC) VK_ALT else VK_CONTROL
  private val modifierFlag = if (IS_MAC) ALT_DOWN_MASK else CTRL_DOWN_MASK

  @AfterTest
  fun reset() {
    KeymapDispatcher.resetDoubleShift()
    KeymapDispatcher.reset()
    KeymapShortcuts.backend = emptyMap()
    KeymapManager.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/428
   *
   * Double press hold and up clones the caret above.
   */
  @Test
  fun doublePressHoldAndUpClonesTheCaretAbove() {
    assertEquals(listOf("backend:EditorCloneCaretAbove"), gesture(VK_UP))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/428
   *
   * Every key of the six.
   */
  @Test
  fun everyKeyOfTheSix() {
    assertEquals(
      listOf(
        "backend:EditorCloneCaretAbove",
        "backend:EditorCloneCaretBelow",
        "backend:EditorLeftWithSelection",
        "backend:EditorRightWithSelection",
        "backend:EditorLineStartWithSelection",
        "backend:EditorLineEndWithSelection",
      ),
      listOf(VK_UP, VK_DOWN, VK_LEFT, VK_RIGHT, VK_HOME, VK_END).flatMap {
        reset()
        gesture(it)
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/428
   *
   * IntelliJ's `repeatedInvocationOnKeyHold`: each press of the held arrow runs it again.
   */
  @Test
  fun aHeldArrowRepeats() {
    assertEquals(
      listOf("backend:EditorCloneCaretBelow", "backend:EditorCloneCaretBelow"),
      gesture(VK_DOWN, presses = 2),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/428
   *
   * A single press of the modifier and an arrow is an ordinary key, not the gesture.
   */
  @Test
  fun oneModifierPressIsNotTheGesture() {
    KeymapShortcuts.backend = MULTI_CARET_ACTIONS.associateWith { emptyList() }
    val context = RecordingContext()
    val now = System.currentTimeMillis()
    listOf(
        GestureKeyEvent(modifierKeyCode, KeyEventId.KEY_PRESSED, modifierFlag, now),
        GestureKeyEvent(VK_UP, KeyEventId.KEY_PRESSED, modifierFlag, now),
        GestureKeyEvent(VK_UP, KeyEventId.KEY_RELEASED, modifierFlag, now),
      )
      .forEach { KeymapDispatcher.runGesture(it, beforeSoftKeyboard = false, context) }
    assertEquals(emptyList(), context.performed)
  }

  /**
   * Modifier down, up, down; [presses] presses of [keyCode] with the modifier held; all released.
   */
  private fun gesture(keyCode: Int, presses: Int = 1): List<String> {
    KeymapShortcuts.backend = MULTI_CARET_ACTIONS.associateWith { emptyList() }
    val context = RecordingContext()
    val now = System.currentTimeMillis()
    val events =
      listOf(
        GestureKeyEvent(modifierKeyCode, KeyEventId.KEY_PRESSED, modifierFlag, now),
        GestureKeyEvent(modifierKeyCode, KeyEventId.KEY_RELEASED, 0, now),
        GestureKeyEvent(modifierKeyCode, KeyEventId.KEY_PRESSED, modifierFlag, now),
      ) +
        List(presses) { GestureKeyEvent(keyCode, KeyEventId.KEY_PRESSED, modifierFlag, now) } +
        listOf(
          GestureKeyEvent(keyCode, KeyEventId.KEY_RELEASED, modifierFlag, now),
          GestureKeyEvent(modifierKeyCode, KeyEventId.KEY_RELEASED, 0, now),
        )
    events.forEach { KeymapDispatcher.runGesture(it, beforeSoftKeyboard = false, context) }
    return context.performed
  }

  private companion object {
    val MULTI_CARET_ACTIONS =
      listOf(
        "EditorCloneCaretAbove",
        "EditorCloneCaretBelow",
        "EditorLeftWithSelection",
        "EditorRightWithSelection",
        "EditorLineStartWithSelection",
        "EditorLineEndWithSelection",
      )
  }
}
