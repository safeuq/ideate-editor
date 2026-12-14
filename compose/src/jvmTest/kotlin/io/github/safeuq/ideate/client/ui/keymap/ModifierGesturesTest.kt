package io.github.safeuq.ideate.client.ui.keymap

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Every `dblClick` gesture of the active keymap gets a [ModifierGestureDispatcher], as IntelliJ's
 * `ModifierKeyDoubleClickHandler.syncKeymapShortcuts` and `toDoubleClickShortcut` (lines 167-190,
 * 694-716) do. `$default.xml`: `shift SHIFT` → SearchEverywhere, `ctrl control` → RunAnything.
 */
class ModifierGesturesTest {
  @AfterTest
  fun reset() {
    KeymapDispatcher.resetDoubleShift()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/427
   *
   * A modifier and its own flag is adouble click.
   */
  @Test
  fun aModifierAndItsOwnFlagIsADoubleClick() {
    assertEquals(DoubleClickShortcut(VK_SHIFT, 0), shortcut("shift SHIFT"))
    assertEquals(DoubleClickShortcut(VK_CONTROL, 0), shortcut("ctrl control"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/427
   *
   * Another held modifier is required.
   */
  @Test
  fun anotherHeldModifierIsRequired() {
    assertEquals(DoubleClickShortcut(VK_SHIFT, ALT_MASK), shortcut("alt shift SHIFT"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/427
   *
   * Not adouble click shortcut.
   */
  @Test
  fun notADoubleClickShortcut() {
    // Not a modifier key: the Mac keymaps' TestGestureAction.
    assertNull(shortcut("meta 1"))
    // The modifier's own flag is missing.
    assertNull(shortcut("SHIFT"))
    assertNull(shortcut("ctrl SHIFT"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/427
   *
   * Double ctrl finds run anything.
   */
  @Test
  fun doubleCtrlFindsRunAnything() {
    assertEquals(
      listOf(listOf(), listOf(), listOf(), listOf("RunAnything")),
      twice(VK_CONTROL, CTRL_DOWN_MASK),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/427
   *
   * Double shift still finds search everywhere.
   */
  @Test
  fun doubleShiftStillFindsSearchEverywhere() {
    assertEquals(
      listOf(listOf(), listOf(), listOf(), listOf("SearchEverywhere")),
      twice(VK_SHIFT, SHIFT_DOWN_MASK),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/427
   *
   * Ctrl between two shifts finds nothing.
   */
  @Test
  fun ctrlBetweenTwoShiftsFindsNothing() {
    val now = System.currentTimeMillis()
    val events =
      listOf(
        GestureKeyEvent(VK_SHIFT, KeyEventId.KEY_PRESSED, SHIFT_DOWN_MASK, now),
        GestureKeyEvent(VK_SHIFT, KeyEventId.KEY_RELEASED, 0, now),
        GestureKeyEvent(VK_CONTROL, KeyEventId.KEY_PRESSED, CTRL_DOWN_MASK, now),
        GestureKeyEvent(VK_CONTROL, KeyEventId.KEY_RELEASED, 0, now),
        GestureKeyEvent(VK_SHIFT, KeyEventId.KEY_PRESSED, SHIFT_DOWN_MASK, now),
        GestureKeyEvent(VK_SHIFT, KeyEventId.KEY_RELEASED, 0, now),
      )
    assertEquals(
      List(6) { emptyList<String>() },
      events.map { KeymapDispatcher.gestureActionIds(it, beforeSoftKeyboard = false) },
    )
  }

  private fun shortcut(text: String) =
    doubleClickShortcutOf(checkNotNull(KeyStrokeText.parse(text)) { text })

  /**
   * [keyCode] down, up, down, up within a few milliseconds: [flag] on each press, none on release.
   */
  private fun twice(keyCode: Int, flag: Int): List<List<String>> {
    val now = System.currentTimeMillis()
    val press = GestureKeyEvent(keyCode, KeyEventId.KEY_PRESSED, flag, now)
    val release = GestureKeyEvent(keyCode, KeyEventId.KEY_RELEASED, 0, now)
    return listOf(press, release, press, release).map {
      KeymapDispatcher.gestureActionIds(it, beforeSoftKeyboard = false)
    }
  }
}
