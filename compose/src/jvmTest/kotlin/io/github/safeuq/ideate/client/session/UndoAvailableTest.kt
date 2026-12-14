package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdInMem
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Undo and Redo's enabled state from what the backend told about its undo stacks. */
class UndoAvailableTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/53
   *
   * Undo stays offered while the backend has not said its stack is empty; unknown counts as
   * undoable once an edit happened.
   */
  @Test
  fun undoIsOfferedUntilTheStacksAreKnownEmpty() {
    assertTrue(undoAvailable(sizesKnown = false, editedSince = false, anyUndo = false))
    assertFalse(undoAvailable(sizesKnown = true, editedSince = false, anyUndo = false))
    assertTrue(undoAvailable(sizesKnown = true, editedSince = true, anyUndo = false))
    assertTrue(undoAvailable(sizesKnown = true, editedSince = false, anyUndo = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/303
   *
   * Row 147: with the stacks unknown, the backend's `$Undo` update decides, e.g. disabled on
   * String.java from the JDK's src.zip; typing since still offers Undo.
   */
  @Test
  fun unknownStacksFollowTheBackendsUndoUpdate() {
    assertFalse(undoAvailable(sizesKnown = false, editedSince = false, anyUndo = false, false))
    assertTrue(undoAvailable(sizesKnown = false, editedSince = false, anyUndo = false, true))
    assertTrue(undoAvailable(sizesKnown = false, editedSince = true, anyUndo = false, false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/53
   *
   * Redo is offered only right after an undo, never while its stack is unknown or empty.
   */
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
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/240
   *
   * The commit message box runs the backend action.
   */
  @Test
  fun theCommitMessageBoxRunsTheBackendAction() {
    val documentId = RdDocumentIdWithFileId(RdFileIdInMem("commit-message"))
    val control =
      KernelAwareTextControlId(
        "pecp68j6afdfimptnf61",
        documentId,
        0,
        TextControlLocation.Unknown,
        "client",
        RdProjectId("project"),
      )
    val box = requireNotNull(EditorIdentity.of(documentId, control, null))
    assertEquals(UndoPath.BACKEND_ACTION, undoPath(box))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/240
   *
   * A guessed tab id runs the backend action until the real id arrives.
   */
  @Test
  fun aGuessedTabIdRunsTheBackendActionUntilTheRealIdArrives() {
    val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "Main.java"))
    val projectId = RdProjectId("project")
    val control =
      KernelAwareTextControlId(
        "editor",
        documentId,
        3,
        TextControlLocation.EditorTab,
        "c",
        projectId,
      )
    val composite = RdFileEditorCompositeId(documentId.fileId, "c", 3, projectId)
    val tab = requireNotNull(EditorIdentity.of(documentId, control, composite))
    assertEquals(UndoPath.BACKEND_ACTION, undoPath(tab))
    tab.fileEditorArrived(requireNotNull(tab.fileEditorId))
    assertEquals(UndoPath.UNDO_REDO_REQUEST, undoPath(tab))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/240
   *
   * Redo is offered on the backend action path.
   */
  @Test
  fun redoIsOfferedOnTheBackendActionPath() {
    assertTrue(redoAvailable(false, false, false, backendAction = true))
    assertFalse(redoAvailable(false, false, false, backendAction = false))
  }
}
