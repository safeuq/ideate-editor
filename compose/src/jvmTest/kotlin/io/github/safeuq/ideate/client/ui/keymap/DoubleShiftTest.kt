package io.github.safeuq.ideate.client.ui.keymap

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [KeymapDispatcher.gestureActionIds]: the keymap's `shift SHIFT` actions, Ideate's soft-keyboard
 * rule, and the reset when a keymap action runs. The timing rules are
 * [ModifierGestureDispatcherTest]'s.
 */
class DoubleShiftTest {
  @AfterTest
  fun reset() {
    KeymapDispatcher.resetDoubleShift()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/440
   *
   * Two quick Shift presses open Search Everywhere.
   */
  @Test
  fun twoQuickPressesOpenSearchEverywhere() {
    assertEquals(
      listOf(emptyList(), emptyList(), emptyList(), listOf(SEARCH_EVERYWHERE)),
      doubleShift().map { KeymapDispatcher.gestureActionIds(it, beforeSoftKeyboard = false) },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/87
   *
   * Typed characters' shift events do not count toward double Shift until the soft keyboard is
   * seen, so typing $$ no longer opens Search Everywhere.
   */
  @Test
  fun onlyEventsBeforeTheSoftKeyboardCountOnceSeen() {
    val events = doubleShift()
    events.forEach { KeymapDispatcher.gestureActionIds(it, beforeSoftKeyboard = true) }
    assertEquals(
      List(4) { emptyList<String>() },
      events.map { KeymapDispatcher.gestureActionIds(it, beforeSoftKeyboard = false) },
    )
    assertEquals(
      listOf(SEARCH_EVERYWHERE),
      events.map { KeymapDispatcher.gestureActionIds(it, beforeSoftKeyboard = true) }.last(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/440
   *
   * IntelliJ's MyAnActionListener: an action that runs between the presses ends the gesture.
   */
  @Test
  fun aKeymapActionBetweenEndsIt() {
    val (press, release, secondPress, secondRelease) = doubleShift()
    KeymapDispatcher.gestureActionIds(press, beforeSoftKeyboard = false)
    KeymapDispatcher.gestureActionIds(release, beforeSoftKeyboard = false)
    val context =
      object : KeyContext {
        override val editableText = false

        override fun perform(actionId: String) = true

        override fun runOnBackend(
          actionIds: List<String>,
          answered: (enabled: Boolean) -> Boolean,
        ) {
          answered(true)
        }
      }
    // Escape, `EditorEscape` in the default keymap, run by the view itself.
    assertEquals(
      true,
      KeymapDispatcher.dispatch(checkNotNull(KeyStrokeText.parse("ESCAPE")), context, 0),
    )
    assertEquals(
      listOf(emptyList<String>(), emptyList()),
      listOf(secondPress, secondRelease).map {
        KeymapDispatcher.gestureActionIds(it, beforeSoftKeyboard = false)
      },
    )
  }

  /** Shift down, up, down, up, as AWT gives them: Shift's flag on its press, none on release. */
  private fun doubleShift(): List<GestureKeyEvent> {
    val now = System.currentTimeMillis()
    val press = GestureKeyEvent(VK_SHIFT, KeyEventId.KEY_PRESSED, SHIFT_DOWN_MASK, now)
    val release = GestureKeyEvent(VK_SHIFT, KeyEventId.KEY_RELEASED, 0, now)
    return listOf(press, release, press, release)
  }

  private companion object {
    const val SEARCH_EVERYWHERE = "SearchEverywhere"
  }
}
