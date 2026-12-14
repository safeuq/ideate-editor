package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.EmptyConfigurableComponentContent
import com.jetbrains.codeWithMe.model.RemoteSettingsSession
import com.jetbrains.codeWithMe.model.RemoteSettingsSessionKey
import com.jetbrains.codeWithMe.model.remoteSettingsModel
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Row 157 step B: the Settings window's pages are let go and asked for again, as the client's. */
class RemoteSettingsPagesTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * A page let go asks for its content again when shown.
   */
  @Test
  fun aPageLetGoAsksForItsContentAgainWhenShown() {
    // Requests per page id: each new ConfigurableComponent the client sets.
    val requests = ConcurrentHashMap<String, AtomicInteger>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      val settingsSession = RemoteSettingsSession(emptyList(), emptyList())
      protocol.remoteSettingsModel.remoteSettingsSessions[
          RemoteSettingsSessionKey(RdProjectId("p-alpha"))] = settingsSession
      settingsSession.configurablesModels.view(protocol.lifetime) { modelLifetime, id, model ->
        model.contentComponent.advise(modelLifetime) { component ->
          if (component == null) return@advise
          requests.getOrPut(id) { AtomicInteger() }.incrementAndGet()
          component.content.set(EmptyConfigurableComponentContent())
        }
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    session.openSettings {}
    fakeBackend.settle()
    val pages = HashMap<String, OpenPage>()
    // Seven pages one after another: the first falls out of the last six (PageCache) and is let go.
    val ids = (1..7).map { "page$it" }
    for (id in ids) {
      session.showSettingsPage(id) { pages[id] = it }
      fakeBackend.settle()
      session.leaveSettingsPage(id)
      fakeBackend.settle()
    }
    val first = assertNotNull(pages["page1"])
    assertNull(first.content, "page1 was let go")
    assertNotNull(pages["page2"]?.content, "page2 is still among the last six")
    assertEquals(1, requests["page1"]?.get())

    session.showSettingsPage("page1") {}
    fakeBackend.settle()
    assertEquals(2, requests["page1"]?.get())
    assertNotNull(first.content, "page1's content came again")
    session.closeSettings(ok = false)
    fakeBackend.settle()
  }
}
