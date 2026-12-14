package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.BeControlConfigurableComponentContent
import com.jetbrains.codeWithMe.model.ConfigurableComponent
import com.jetbrains.codeWithMe.model.ConfigurableModel
import com.jetbrains.codeWithMe.model.RemoteSettingsSession
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.SettingsBackend
import io.github.safeuq.ideate.client.testing.addSettingsSession
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerSettings
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Settings scenes themselves (row 157), driven through the generated client model, not through
 * RemoteSettings, so they hold while its methods change; the tests of RemoteSettings build on them.
 */
class SettingsScenesTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The backend answers every content request and records the order.
   */
  @Test
  fun theBackendAnswersEveryContentRequestAndRecordsTheOrder() {
    lateinit var settingsBackend: SettingsBackend
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      settingsBackend =
        protocol.addSettingsSession(RdProjectId("p-alpha")).answerSettings(protocol.lifetime)
    }
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()

    lateinit var remote: RemoteSettingsSession
    val model = ConfigurableModel("http.proxy")
    val firstComponent = ConfigurableComponent()
    fakeBackend.client {
      remote = requireNotNull(requireNotNull(session.remoteSettings).session())
      assertEquals(4, remote.allHostSettings.size)
      remote.show.fire(Unit)
      remote.configurablesModels["http.proxy"] = model
      model.contentComponent.set(firstComponent)
    }
    fakeBackend.settle()
    fakeBackend.client {
      val content = firstComponent.content.valueOrNull as BeControlConfigurableComponentContent
      assertEquals("http.proxy", (content.beControl as BeLabel).text.value)
    }

    // Released, then asked again: a new component gets an answer too.
    val secondComponent = ConfigurableComponent()
    fakeBackend.client { model.contentComponent.set(null) }
    fakeBackend.settle()
    fakeBackend.client { model.contentComponent.set(secondComponent) }
    fakeBackend.settle()
    fakeBackend.client { assertTrue(secondComponent.content.valueOrNull != null) }

    fakeBackend.backend { settingsBackend.setModified("http.proxy", true) }
    fakeBackend.settle()
    fakeBackend.client {
      assertTrue(model.isModified.value)
      model.checkIsModified.fire(Unit)
      model.apply.fire(Unit)
      model.reset.fire(Unit)
      remote.apply.fire(Unit)
      remote.cancel.fire(Unit)
      remote.configurablesModels.remove("http.proxy")
    }
    fakeBackend.settle()
    assertEquals(
      listOf(
        "session show",
        "model added http.proxy",
        "content asked http.proxy",
        "content released http.proxy",
        "content asked http.proxy",
        "checkIsModified http.proxy",
        "page apply http.proxy",
        "page reset http.proxy",
        "session apply",
        "session cancel",
        "model removed http.proxy",
      ),
      settingsBackend.seen.toList(),
    )
  }
}
