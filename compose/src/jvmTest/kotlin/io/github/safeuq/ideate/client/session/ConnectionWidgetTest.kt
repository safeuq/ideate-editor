package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.codeWithMeDiagnosticsModel
import com.jetbrains.ide.model.uiautomation.BeProgressColor
import com.jetbrains.rd.framework.impl.RdTask
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.testing.ConnectionPanel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.connectionPanel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** The main toolbar's connection widget and what its popup shows, from the backend's models. */
class ConnectionWidgetTest {
  private val fakeBackend = FakeBackend()
  private lateinit var panel: ConnectionPanel

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun open(hostname: String = "#GTW_CLIENT_HOSTNAME#"): ClientSession {
    fakeBackend.backend { protocol ->
      panel = protocol.connectionPanel(protocol.addSolution(1, "/work/alpha"), hostname)
    }
    fakeBackend.settle()
    return fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
  }

  private fun PanelNode?.all(): List<PanelNode> =
    when (this) {
      null -> emptyList()
      is PanelGrid -> listOf(this) + cells.flatMap { it.content.all() }
      is PanelMargin -> listOf(this) + content.all()
      else -> listOf(this)
    }

  private fun ClientSession.details() = assertNotNull(connectionDetails.value)

  private fun PanelNode?.texts() = all().filterIsInstance<PanelText>()

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun theWidgetIsNamedAfterTheHostTheClientConnectedTo() {
    assertEquals("127.0.0.1", open().state.value.connectionWidget?.name)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun aNameLongerThanTheBackendAllowsIsCut() {
    assertEquals(
      "a-very-long-host-name-" + "…",
      open("a-very-long-host-name-in-a-data-centre").state.value.connectionWidget?.name,
    )
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun aLinkThroughATunnelNamesTheMachineItself() {
    val link = "tcp://127.0.0.1:5990#jt=token&p=IU&fp=AB&cb=263.1&jb=21"
    assertEquals(null, JoinLink.parse(link).remoteId)
    assertEquals("mac.local", JoinLink.parse("$link&remoteId=mac.local").remoteId)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun theHeaderNamesTheIdeAndTheUser() {
    assertEquals(
      listOf("IntelliJ IDEA 2026.3" to true, "user@127.0.0.1" to false),
      open().details().header.texts().map { it.text to it.bold },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/518
   *
   * Ports is empty until it is selected and Settings has a text field: neither can be drawn yet.
   */
  @Test
  fun onlyTheTabsIdeateCanDrawAreThere() {
    assertEquals(listOf("Performance"), open().details().tabs.map { it.title })
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun performanceFollowsTheBackendsValues() {
    val session = open()
    fun meters() = session.details().tabs.single().content.all().filterIsInstance<PanelMeter>()
    assertEquals(listOf(PanelMeter(81.117, BeProgressColor.Yellow)), meters())
    assertTrue(
      session
        .details()
        .tabs
        .single()
        .content
        .texts()
        .single { it.text.endsWith("24.00GB") }
        .secondary,
    )

    fakeBackend.backend { panel.memory.fraction.set(40.0) }
    fakeBackend.settle()
    assertEquals(listOf(PanelMeter(40.0, BeProgressColor.Yellow)), meters())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun aPingWaitsForTheBackendsAnswer() {
    val session = open()
    fakeBackend.backend { protocol ->
      protocol.codeWithMeDiagnosticsModel.pingDirect.set { _, _ ->
        Thread.sleep(30)
        RdTask.fromResult(Unit)
      }
    }
    val millis = runBlocking { withTimeout(5_000) { session.pingBackend() } }
    assertTrue(millis >= 30, "The ping took $millis ms")
  }
}
