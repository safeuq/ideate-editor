package io.github.safeuq.ideate.client.ui.keymap

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/1
 *
 * A completed double-click gesture runs its actions the way a keymap key does
 * (`KeymapDispatcher.run`): the view's own handler first, else the backend's action. Ctrl Ctrl →
 * RunAnything, which only the backend has.
 */
class KeymapGestureRunTest {
  private class RecordingContext(
    private val known: Set<String> = emptySet(),
    private val backendEnabled: Boolean = true,
  ) : KeyContext {
    override val editableText = false
    val performed = mutableListOf<String>()

    override fun perform(actionId: String): Boolean {
      if (actionId !in known) return false
      performed += actionId
      return true
    }

    override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) {
      performed += "backend:${actionIds.first()}"
      answered(backendEnabled)
    }
  }

  @AfterTest
  fun reset() {
    KeymapDispatcher.resetDoubleShift()
    KeymapDispatcher.reset()
    KeymapShortcuts.backend = emptyMap()
    KeymapManager.loadState(null)
  }

  @Test
  fun doubleCtrlRunsRunAnythingOnTheBackend() {
    KeymapShortcuts.backend = mapOf("RunAnything" to emptyList())
    val context = RecordingContext()
    assertEquals(listOf(false, false, false, true), twice(VK_CONTROL, CTRL_DOWN_MASK, context))
    assertEquals(listOf("backend:RunAnything"), context.performed)
  }

  @Test
  fun doubleShiftRunsTheViewsOwnSearchEverywhere() {
    KeymapShortcuts.backend = mapOf("SearchEverywhere" to emptyList())
    val context = RecordingContext(known = setOf("SearchEverywhere"))
    assertTrue(twice(VK_SHIFT, SHIFT_DOWN_MASK, context).last())
    assertEquals(listOf("SearchEverywhere"), context.performed)
  }

  @Test
  fun aDisabledBackendActionIsNotTaken() {
    KeymapShortcuts.backend = mapOf("RunAnything" to emptyList())
    val context = RecordingContext(backendEnabled = false)
    assertFalse(twice(VK_CONTROL, CTRL_DOWN_MASK, context).last())
    assertEquals(listOf("backend:RunAnything"), context.performed)
  }

  @Test
  fun anActionTheBackendLacksIsNotTaken() {
    val context = RecordingContext()
    assertFalse(twice(VK_CONTROL, CTRL_DOWN_MASK, context).last())
    assertEquals(emptyList(), context.performed)
  }

  /**
   * [keyCode] down, up, down, up within a few milliseconds: [flag] on each press, none on release.
   */
  private fun twice(keyCode: Int, flag: Int, context: KeyContext): List<Boolean> {
    val now = System.currentTimeMillis()
    val press = GestureKeyEvent(keyCode, KeyEventId.KEY_PRESSED, flag, now)
    val release = GestureKeyEvent(keyCode, KeyEventId.KEY_RELEASED, 0, now)
    return listOf(press, release, press, release).map {
      KeymapDispatcher.runGesture(it, beforeSoftKeyboard = false, context)
    }
  }
}
