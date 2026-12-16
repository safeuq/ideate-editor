package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.closeProjectsWhenAsked
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.stopOrKeepRunningQuestion
import io.github.safeuq.ideate.client.ui.MenuItem
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** File | Close Project, a project tab's close button and Search Everywhere's row. */
class CloseProjectTest {
  private val fakeBackend = FakeBackend()
  private val closed = CopyOnWriteArrayList<RdProjectId>()
  private val fired = CopyOnWriteArrayList<String>()
  private val actionCalls = CopyOnWriteArrayList<RdCallActionRequest>()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun open(vararg hostPaths: String, exitSilently: Boolean = false) {
    fakeBackend.backend { protocol ->
      protocol.closeProjectsWhenAsked(closed)
      protocol.recordActionCalls(actionCalls)
      hostPaths.forEachIndexed { index, hostPath ->
        val solution = protocol.addSolution(index + 1, hostPath)
        protocol.stopOrKeepRunningQuestion(solution, fired, exitSilently)
      }
    }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * With another project open, closing one tells the backend as JetBrains Client does
   * (`closeProject` with its id), not by running the backend's CloseProject action, and asks
   * nothing; the backend removes it and its tab goes.
   */
  @Test
  fun closingOneOfTwoProjectsTellsTheBackend() {
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }

    session.closeProject("/work/beta")
    fakeBackend.settle()

    assertEquals(listOf(RdProjectId("p-beta")), closed)
    assertEquals(emptyList(), actionCalls)
    assertEquals(emptyList(), fired)
    assertEquals(listOf("/work/alpha"), session.state.value.openProjects.map { it.hostPath })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * Closing the last project asks the backend's question, as
   * `UnattendedHostClientApplicationListener.askUserAboutClosing`: `exitCall` first, nothing
   * closed; the answer fires its action and the session ends.
   */
  @Test
  fun closingTheLastProjectAsksTheBackendsQuestion() {
    open("/work/alpha")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }

    session.closeProject("/work/alpha")
    fakeBackend.settle()
    val question = assertNotNull(session.state.value.exitQuestion)
    assertEquals("Stop the IDE Backend or Keep It Running", question.title)
    assertEquals("Close and Stop", question.primary)
    assertEquals("Close and Keep Running", question.secondary)
    assertNull(question.third)
    assertEquals(listOf("exitCall"), fired)
    assertEquals(emptyList(), closed)

    session.answerExit(ExitAnswer.SECONDARY, doNotAsk = false)
    fakeBackend.settle()
    assertEquals(listOf("exitCall", "secondary"), fired)
    assertNull(session.state.value.exitQuestion)
    assertTrue(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * Cancel sends nothing more and keeps the project.
   */
  @Test
  fun cancelKeepsTheProject() {
    open("/work/alpha")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.closeProject("/work/alpha")
    fakeBackend.settle()

    session.answerExit(ExitAnswer.CANCEL, doNotAsk = true)
    fakeBackend.settle()

    assertEquals(listOf("exitCall"), fired)
    assertNull(session.state.value.exitQuestion)
    assertFalse(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * "Don't ask again" keeps the answer under the client's key; the next time nothing is asked and
   * that answer is sent.
   */
  @Test
  fun aKeptAnswerIsSentWithoutAsking() {
    open("/work/alpha")
    val choices = MemoryText()
    val first = fakeBackend.session("/work/alpha", exitChoices = choices)
    fakeBackend.settle()
    first.closeProject("/work/alpha")
    fakeBackend.settle()
    first.answerExit(ExitAnswer.PRIMARY, doNotAsk = true)
    fakeBackend.settle()
    assertEquals("UNATTHSTCLNT_ON_CLOSEstopOrKeep=0", choices.text)

    fired.clear()
    val second = fakeBackend.session("/work/alpha", exitChoices = choices)
    fakeBackend.settle()
    second.closeProject("/work/alpha")
    fakeBackend.settle()
    assertNull(second.state.value.exitQuestion)
    assertEquals(listOf("exitCall", "primary"), fired)
    assertTrue(second.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * `exitSilently`: no question, the primary action.
   */
  @Test
  fun aSilentExitAsksNothing() {
    open("/work/alpha", exitSilently = true)
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.closeProject("/work/alpha")
    fakeBackend.settle()
    assertNull(session.state.value.exitQuestion)
    assertEquals(listOf("exitCall", "primary"), fired)
    assertTrue(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * Search Everywhere's Close Project row (the backend's CloseProject action) closes the project as
   * the client does, not on the backend.
   */
  @Test
  fun searchEverywheresRowClosesAsTheClientDoes() {
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/beta").also { fakeBackend.settle() }
    session.runFoundAction("CloseProject")
    fakeBackend.settle()
    assertEquals(listOf(RdProjectId("p-beta")), closed)
    assertEquals(emptyList(), actionCalls)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * File | Close Project is enabled and closes the shown project.
   */
  @Test
  fun theMenuRowClosesTheShownProject() {
    val menu = MainMenuClientItems.merge(listOf(fileMenu()))
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/beta").also { fakeBackend.settle() }
    val item =
      session
        .withCloseProject(menu.single { it.label == "File" })
        .entries
        .filterIsInstance<MenuItem>()
        .single {
          it.label == "Close Project"
        }
    assertTrue(item.enabled)
    item.onClick()
    fakeBackend.settle()
    assertEquals(listOf(RdProjectId("p-beta")), closed)
  }

  private fun fileMenu() =
    io.github.safeuq.ideate.client.ui.SubMenu(
      "File",
      listOf(MenuItem("Recent Projects")),
      id = ClientSession.FILE_MENU,
    )
}
