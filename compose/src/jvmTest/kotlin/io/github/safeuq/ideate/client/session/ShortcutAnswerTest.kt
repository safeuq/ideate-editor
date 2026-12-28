package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.ui.EditorActions
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Row 137: every way a shortcut asks the backend answers, so KeymapDispatcher never waits its full
 * time on the UI thread for nothing. With nothing to ask (not connected, no project, no backend
 * editor) the answer is "not enabled" at once, and the key goes on.
 */
class ShortcutAnswerTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/239
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/312
   *
   * A session not connected answers at once.
   */
  @Test
  fun aSessionNotConnectedAnswersAtOnce() {
    val link = JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1")
    val session = ClientSession(link, initialFile = null)
    try {
      val answers = mutableListOf<Boolean>()
      session.runWindowAction(listOf("SaveAll"), answers::add)
      session.runEditorAction(listOf("GotoDeclaration"), answers::add)
      assertEquals(listOf(false, false), answers)
    } finally {
      session.stop()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/239
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/312
   *
   * The editors made without a backend (e.g. the Problems view's) answer instead of staying silent.
   */
  @Test
  fun anEditorWithoutBackendActionsAnswersAtOnce() {
    val answers = mutableListOf<Boolean>()
    EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {})
      .runAction(listOf("GotoDeclaration"), answers::add)
    assertEquals(listOf(false), answers)
  }
}
