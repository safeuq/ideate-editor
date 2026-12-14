package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Row 139: the keyboard bar greys Undo and Redo from the editor Undo acts on. */
class UndoTargetTest {
  private val tab =
    EditorFile("/p/Main.java", "class Main", emptyList(), emptyList(), canUndo = false)
  private val diffSide =
    EditorFile("document-7", "class Main {}", emptyList(), emptyList(), canUndo = true)
  private val state =
    SessionState(
      editors = listOf(tab),
      selectedEditor = tab.path,
      embeddedEditors = mapOf("kernel:side" to diffSide),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/310
   *
   * The focused diff side is the undo target.
   */
  @Test
  fun theFocusedDiffSideIsTheUndoTarget() {
    assertEquals(diffSide, state.copy(focusedEmbedded = "kernel:side").undoTarget())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/310
   *
   * Without afocused embedded editor the selected tab is.
   */
  @Test
  fun withoutAFocusedEmbeddedEditorTheSelectedTabIs() {
    assertEquals(tab, state.undoTarget())
    // Its editor gone: no target, as selectedEditSession has no session to undo in.
    assertNull(state.copy(focusedEmbedded = "kernel:gone").undoTarget())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/310
   *
   * The commit message box has the focus outside the editor area: the bar still shows.
   */
  @Test
  fun aFocusedEmbeddedEditorGetsTheBarOutsideTheEditorArea() {
    assertEquals(diffSide, state.copy(focusedEmbedded = "kernel:side").keyBarEditor(false))
    assertEquals(tab, state.keyBarEditor(true))
    assertNull(state.keyBarEditor(false))
  }
}
