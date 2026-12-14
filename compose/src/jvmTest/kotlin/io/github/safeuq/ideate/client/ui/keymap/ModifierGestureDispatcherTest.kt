package io.github.safeuq.ideate.client.ui.keymap

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * IntelliJ's ModifierKeyDoubleClickHandlerTest.kt (platform-tests), the cases that use only its
 * three double-click registrations (setUp, lines 133-135): Shift Shift, Shift Shift Backspace, and
 * Ctrl Ctrl with Alt held. Events, helpers and the fixed clock are as there; `Clock` stays at 0
 * unless a test moves it. The keymap counts (`shiftKey`, `shiftOtherKey`) need IntelliJ's keymap
 * and are not asserted. Left out: every test that registers keymap shortcuts or suppresses actions.
 */
class ModifierGestureDispatcherTest {
  private var currentTime = 0L
  private var shiftShiftActionInvocationCount = 0
  private var shiftShiftKeyActionInvocationCount = 0
  private var ctrlCtrlWithAltActionInvocationCount = 0

  private val dispatchers =
    listOf(
      ModifierGestureDispatcher(VK_SHIFT, -1) { true.also { shiftShiftActionInvocationCount++ } },
      ModifierGestureDispatcher(VK_SHIFT, VK_BACK_SPACE) {
        true.also { shiftShiftKeyActionInvocationCount++ }
      },
      ModifierGestureDispatcher(VK_CONTROL, -1, ALT_MASK) {
        true.also { ctrlCtrlWithAltActionInvocationCount++ }
      },
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * Shift shift successful case.
   */
  @Test
  fun shiftShiftSuccessfulCase() {
    press()
    release()
    press()
    assertInvocationCounts(0, 0)
    release()
    assertInvocationCounts(1, 0)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * Long second click.
   */
  @Test
  fun longSecondClick() {
    press()
    release()
    press()
    currentTime += 400
    release()
    assertInvocationCounts(0, 0)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * Shift shift key successful case.
   */
  @Test
  fun shiftShiftKeySuccessfulCase() {
    press()
    release()
    press()
    key()
    assertInvocationCounts(0, 1)
    release()
    assertInvocationCounts(0, 1)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * IntelliJ asserts the keymap's Shift+Backspace ran once; neither double click runs.
   */
  @Test
  fun shiftKey() {
    press()
    key()
    assertInvocationCounts(0, 0)
    release()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * Repeated invocation on key hold.
   */
  @Test
  fun repeatedInvocationOnKeyHold() {
    press()
    release()
    press()
    key(2)
    assertInvocationCounts(0, 2)
    release()
    assertInvocationCounts(0, 2)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * IntelliJ also asserts the keymap's Shift+Enter ran once.
   */
  @Test
  fun noTriggeringAfterUnrelatedAction() {
    press()
    release()
    press()
    otherKey()
    // Shift+Enter runs the keymap's action there, and `MyAnActionListener.beforeActionPerformed`
    // (lines 89-99) resets every dispatcher before any action runs.
    dispatchers.forEach { it.resetState() }
    key()
    release()
    assertEquals(0, shiftShiftActionInvocationCount)
    assertEquals(0, shiftShiftKeyActionInvocationCount)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * Shift shift other modifier no action.
   */
  @Test
  fun shiftShiftOtherModifierNoAction() {
    press()
    release()
    press()
    dispatchEvent(KeyEventId.KEY_PRESSED, SHIFT_MASK or CTRL_MASK, VK_CONTROL)
    dispatchEvent(KeyEventId.KEY_PRESSED, SHIFT_MASK or CTRL_MASK, VK_BACK_SPACE)
    dispatchEvent(KeyEventId.KEY_TYPED, SHIFT_MASK or CTRL_MASK, 0)
    dispatchEvent(KeyEventId.KEY_RELEASED, SHIFT_MASK or CTRL_MASK, VK_BACK_SPACE)
    dispatchEvent(KeyEventId.KEY_RELEASED, SHIFT_MASK, VK_CONTROL)
    release()
    assertInvocationCounts(0, 0)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * Ctrl ctrl with required alt successful case.
   */
  @Test
  fun ctrlCtrlWithRequiredAltSuccessfulCase() {
    ctrlPressWithAlt()
    ctrlReleaseWithAlt()
    ctrlPressWithAlt()
    assertEquals(0, ctrlCtrlWithAltActionInvocationCount)
    ctrlReleaseWithAlt()
    assertEquals(1, ctrlCtrlWithAltActionInvocationCount)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * Ctrl ctrl with required alt allows physical alt key event.
   */
  @Test
  fun ctrlCtrlWithRequiredAltAllowsPhysicalAltKeyEvent() {
    altPress()
    ctrlPressWithAlt()
    ctrlReleaseWithAlt()
    ctrlPressWithAlt()
    ctrlReleaseWithAlt()
    altRelease()
    assertEquals(1, ctrlCtrlWithAltActionInvocationCount)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/426
   *
   * Ctrl ctrl with required alt does not trigger without alt.
   */
  @Test
  fun ctrlCtrlWithRequiredAltDoesNotTriggerWithoutAlt() {
    ctrlPress()
    ctrlRelease()
    ctrlPress()
    ctrlRelease()
    assertEquals(0, ctrlCtrlWithAltActionInvocationCount)
  }

  private fun assertInvocationCounts(shiftShiftCount: Int, shiftShiftKeyCount: Int) {
    assertEquals(shiftShiftCount, shiftShiftActionInvocationCount)
    assertEquals(shiftShiftKeyCount, shiftShiftKeyActionInvocationCount)
  }

  private fun press() = dispatchEvent(KeyEventId.KEY_PRESSED, SHIFT_MASK, VK_SHIFT)

  private fun release() = dispatchEvent(KeyEventId.KEY_RELEASED, 0, VK_SHIFT)

  private fun altPress() = dispatchEvent(KeyEventId.KEY_PRESSED, ALT_MASK, VK_ALT)

  private fun altRelease() = dispatchEvent(KeyEventId.KEY_RELEASED, 0, VK_ALT)

  private fun ctrlPress() = dispatchEvent(KeyEventId.KEY_PRESSED, CTRL_MASK, VK_CONTROL)

  private fun ctrlRelease() = dispatchEvent(KeyEventId.KEY_RELEASED, 0, VK_CONTROL)

  private fun ctrlPressWithAlt() =
    dispatchEvent(KeyEventId.KEY_PRESSED, CTRL_MASK or ALT_MASK, VK_CONTROL)

  private fun ctrlReleaseWithAlt() = dispatchEvent(KeyEventId.KEY_RELEASED, ALT_MASK, VK_CONTROL)

  private fun otherKey() = key(otherKey = true)

  private fun key(repeat: Int = 1, otherKey: Boolean = false) {
    val keyCode = if (otherKey) VK_ENTER else VK_BACK_SPACE
    repeat(repeat) {
      dispatchEvent(KeyEventId.KEY_PRESSED, SHIFT_MASK, keyCode)
      dispatchEvent(KeyEventId.KEY_TYPED, SHIFT_MASK, 0)
    }
    dispatchEvent(KeyEventId.KEY_RELEASED, SHIFT_MASK, keyCode)
  }

  /**
   * IntelliJ's `MyEventDispatcher.dispatch` (lines 126-131) offers each event to every dispatcher.
   */
  private fun dispatchEvent(id: KeyEventId, modifiers: Int, keyCode: Int) {
    val event = GestureKeyEvent(keyCode, id, modifiers, currentTime)
    dispatchers.forEach { it.dispatch(event) }
  }
}
