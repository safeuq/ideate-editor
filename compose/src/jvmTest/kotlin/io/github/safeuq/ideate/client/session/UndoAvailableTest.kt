package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Undo and Redo's enabled state from what the backend told about its undo stacks. */
class UndoAvailableTest {
  @Test
  fun undoIsOfferedUntilTheStacksAreKnownEmpty() {
    assertTrue(undoAvailable(sizesKnown = false, editedSince = false, anyUndo = false))
    assertFalse(undoAvailable(sizesKnown = true, editedSince = false, anyUndo = false))
    assertTrue(undoAvailable(sizesKnown = true, editedSince = true, anyUndo = false))
    assertTrue(undoAvailable(sizesKnown = true, editedSince = false, anyUndo = true))
  }

  /**
   * Row 147: with the stacks unknown, the backend's `$Undo` update decides, e.g. disabled on
   * String.java from the JDK's src.zip; typing since still offers Undo.
   */
  @Test
  fun unknownStacksFollowTheBackendsUndoUpdate() {
    assertFalse(undoAvailable(sizesKnown = false, editedSince = false, anyUndo = false, false))
    assertTrue(undoAvailable(sizesKnown = false, editedSince = false, anyUndo = false, true))
    assertTrue(undoAvailable(sizesKnown = false, editedSince = true, anyUndo = false, false))
  }

  @Test
  fun redoIsOfferedOnlyRightAfterAnUndo() {
    assertFalse(redoAvailable(sizesKnown = false, editedSince = false, anyRedo = false))
    assertTrue(redoAvailable(sizesKnown = true, editedSince = false, anyRedo = true))
    // Typing empties the backend's redo stack.
    assertFalse(redoAvailable(sizesKnown = true, editedSince = true, anyRedo = true))
  }
}

/** Row 150: which way Undo and Redo go, as JetBrains Client's UndoRedoActionCustomization picks. */
class UndoPathTest {
  @Test
  fun noFileEditorIdRunsTheBackendAction() {
    kotlin.test.assertEquals(UndoPath.BACKEND_ACTION, undoPath(fileEditorKnown = false))
    kotlin.test.assertEquals(UndoPath.UNDO_REDO_REQUEST, undoPath(fileEditorKnown = true))
  }

  @Test
  fun redoIsOfferedOnTheBackendActionPath() {
    assertTrue(redoAvailable(false, false, false, backendAction = true))
    assertFalse(redoAvailable(false, false, false, backendAction = false))
  }
}
