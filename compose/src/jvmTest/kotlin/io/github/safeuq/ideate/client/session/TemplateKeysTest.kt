package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.RdTaskResult
import com.jetbrains.rd.framework.impl.RdTask
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdCallEditorActionRequest
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addTemplateField
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.removeHighlighters
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Enter and Tab while the backend's live template `for (int i = 0; …` is being filled in. */
class TemplateKeysTest {
  private val fakeBackend = FakeBackend()
  private val requests = CopyOnWriteArrayList<RdRequest>()
  private val asked = CopyOnWriteArrayList<String>()
  private lateinit var documentId: RdDocumentId

  /** The updates the backend has yet to answer ([answer]); null: it answers each at once. */
  private var open: ConcurrentHashMap<String, RdTask<PresentationModel?>>? = null

  @AfterTest fun closeBackend() = fakeBackend.close()

  private val ran
    get() = requests.mapNotNull {
      when (it) {
        is RdCallActionRequest -> it.actionId
        is RdCallEditorActionRequest -> it.actionId
        else -> null
      }
    }

  /** Main.java with the caret at the template's field `i`; [enabled] is the backend's answer. */
  private fun session(enabled: Boolean = true, inTemplate: Boolean = true): ClientSession {
    val projectId = RdProjectId("p-alpha")
    val fileId = RdFileIdOld("file", "Main.java")
    val composite = RdFileEditorCompositeId(fileId, "c", 1, projectId)
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.asyncActionsModel.update.set { _, request ->
        asked += request.actionId
        val held = open
        val task = RdTask<PresentationModel?>()
        if (held == null) task.set(presentation(request.actionId, enabled))
        else held[request.actionId] = task
        task
      }
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) { sent ->
        requests += sent.requests.map { it.request }
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.addComposite(fileId, composite)
      documentId = protocol.openDocument(projectId, "/demo/Main.java", TEXT, withMarkup = true)
      protocol.setCompositeEditor(composite, 1)
    }
    fakeBackend.settle()
    if (inTemplate) fakeBackend.backend { it.addTemplateField(documentId, TEXT, 7, 9..9) }
    session.moveCaret(10, anchor = 9)
    fakeBackend.settle()
    return session
  }

  private fun presentation(actionId: String, enabled: Boolean) =
    PresentationModel(if (enabled) 0x3 else 0x2, actionId, null, null, emptyList(), false)

  private fun answer(actionId: String, enabled: Boolean) {
    fakeBackend.backend {
      checkNotNull(open).getValue(actionId).set(presentation(actionId, enabled))
    }
    fakeBackend.settle()
  }

  private fun enter(session: ClientSession) {
    session.key(EditorKey.ENTER)
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * Enter in a live template goes to the next field. Before, it put a line break into every copy of
   * the field.
   */
  @Test
  fun enterInATemplateGoesToTheNextField() {
    enter(session())
    assertEquals(listOf("NextTemplateVariable"), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * The caret has left the field, where the backend has the action disabled: a line break.
   */
  @Test
  fun enterOutsideTheTemplatesFieldBreaksTheLine() {
    enter(session(enabled = false))
    assertEquals(listOf("NextTemplateVariable"), asked.toList())
    assertEquals(listOf("EditorEnter"), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * Without a template, and once it has ended, Enter breaks the line and asks for nothing first.
   */
  @Test
  fun enterWithoutATemplateAsksForNothing() {
    val session = session()
    fakeBackend.backend { it.removeHighlighters(documentId, 7) }
    fakeBackend.settle()
    enter(session)
    assertEquals(emptyList(), asked.toList())
    assertEquals(listOf("EditorEnter"), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * A plain Tab doesn't wait for the backend's answer about a list that isn't open and a selection
   * that isn't there; with a selection the backend decides.
   */
  @Test
  fun onlyWhatCanRunIsAsked() {
    val session = session(inTemplate = false)
    val answers = CopyOnWriteArrayList<Boolean>()
    fun press(actionId: String) {
      session.runEditorAction(listOf(actionId)) { answers.add(it) }
      fakeBackend.settle()
    }
    press("EditorChooseLookupItemReplace")
    press("EditorIndentSelection")
    session.moveCaret(9)
    press("EditorIndentSelection")
    assertEquals(listOf(false, true, false), answers.toList())
    assertEquals(listOf("EditorIndentSelection"), asked.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * Tab's actions are all asked for at once, so a plain Tab takes one round trip. The first one
   * that is on runs, whichever answer comes first, and it doesn't wait for those after it.
   */
  @Test
  fun aKeysActionsAreAskedAtOnce() {
    val session = session(inTemplate = false)
    open = ConcurrentHashMap()
    session.runEditorAction(TAB)
    fakeBackend.settle()
    assertEquals(TAB, asked.toList())
    answer("NextTemplateVariable", enabled = true)
    assertEquals(emptyList(), ran)
    answer("ExpandLiveTemplateByTab", enabled = false)
    assertEquals(listOf("NextTemplateVariable"), ran)
    answer("EditorTab", enabled = true)
    assertEquals(listOf("NextTemplateVariable"), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * One that failed right after typing is asked for again before a later one runs, or Tab would put
   * spaces into the template.
   */
  @Test
  fun aFailedOneIsAskedAgainBeforeTheNext() {
    val session = session(inTemplate = false)
    open = ConcurrentHashMap()
    session.runEditorAction(TAB)
    fakeBackend.settle()
    answer("ExpandLiveTemplateByTab", enabled = false)
    answer("EditorTab", enabled = true)
    fakeBackend.backend {
      checkNotNull(open)
        .getValue("NextTemplateVariable")
        .result
        .set(RdTaskResult.Fault(IllegalStateException("The offset changed")))
    }
    fakeBackend.settle()
    assertEquals(TAB + TAB, asked.toList())
    assertEquals(emptyList(), ran)
    answer("ExpandLiveTemplateByTab", enabled = false)
    answer("NextTemplateVariable", enabled = true)
    assertEquals(listOf("NextTemplateVariable"), ran)
  }

  /** Presses Tab in the editor of [session], then types `x`, both on the UI thread. */
  private fun tabThenLetter(session: ClientSession) {
    val editor =
      object : KeyContext {
        override fun perform(actionId: String) = false

        override val editableText = true

        override fun runOnBackend(
          actionIds: List<String>,
          answered: (enabled: Boolean) -> Boolean,
        ) = session.runEditorAction(actionIds, answered)
      }
    KeymapShortcuts.backend = mapOf("EditorTab" to emptyList())
    try {
      KeymapManager.loadState(null)
      val tab = checkNotNull(KeyStrokeText.parse("TAB"))
      assertTrue(KeymapDispatcher.dispatch(tab, editor, now = 0))
      session.type('x')
    } finally {
      KeymapShortcuts.backend = emptyMap()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * A letter typed while Tab still waits for the backend goes in after it.
   */
  @Test
  fun aLetterTypedWhileTabWaitsComesAfterIt() {
    val session = session(inTemplate = false)
    open = ConcurrentHashMap()
    val backend = thread {
      while (checkNotNull(open).size < 2) Thread.sleep(5)
      Thread.sleep(200)
      answer("ExpandLiveTemplateByTab", enabled = false)
      answer("EditorTab", enabled = true)
    }
    requests.clear()
    tabThenLetter(session)
    backend.join()
    fakeBackend.settle()
    val tab = requests.indexOfFirst { (it as? RdCallActionRequest)?.actionId == "EditorTab" }
    assertEquals(0, tab, requests.toString())
    assertTrue(requests.size > 1, "The letter was not sent")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1006
   *
   * Tab got no answer in time (1 s on Android): it is given up, the letter goes in, and an answer
   * that comes later doesn't indent behind it.
   */
  @Test
  fun aTabGivenUpDoesNotRunAfterTheLetter() {
    val session = session(inTemplate = false)
    open = ConcurrentHashMap()
    requests.clear()
    val oldAnswerMs = KeymapDispatcher.answerMs
    KeymapDispatcher.answerMs = 200
    try {
      tabThenLetter(session)
      fakeBackend.settle()
      val sent = requests.toList()
      assertTrue(sent.isNotEmpty(), "The letter was not sent")
      answer("ExpandLiveTemplateByTab", enabled = false)
      answer("EditorTab", enabled = true)
      assertEquals(sent, requests.toList())
      assertEquals(emptyList(), ran)
    } finally {
      KeymapDispatcher.answerMs = oldAnswerMs
      KeymapDispatcher.backendAnswered()
      KeymapDispatcher.reset()
    }
  }

  private companion object {
    val TAB = listOf("ExpandLiveTemplateByTab", "NextTemplateVariable", "EditorTab")
    const val TEXT = "for (int i = 0; i < 9; i++) {}"
  }
}
