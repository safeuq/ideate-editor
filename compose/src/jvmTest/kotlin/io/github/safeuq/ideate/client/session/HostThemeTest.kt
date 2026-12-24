package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RemoteControlEditorColorScheme
import com.jetbrains.codeWithMe.model.RemoteControlSession
import com.jetbrains.codeWithMe.model.RemoteControlThemeInfo
import com.jetbrains.codeWithMe.model.RemoteControlUiTheme
import com.jetbrains.codeWithMe.model.codeWithMeUnattendedHostControlModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class HostThemeTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/656
   *
   * Ideate sends its theme without an editor scheme. The backend would make it its current one and
   * save its name over the scheme the user chose there.
   */
  @Test
  fun theThemeGoesOutWithoutAnEditorScheme() {
    val themes = mutableListOf<RemoteControlThemeInfo>()
    val schemes = mutableListOf<RemoteControlEditorColorScheme>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.expectEditorSchemes()
      val remote = RemoteControlSession()
      protocol.codeWithMeUnattendedHostControlModel.session.set(remote)
      remote.setHostTheme.advise(Lifetime.Eternal) { themes += it }
      remote.setHostEditorColorScheme.advise(Lifetime.Eternal) { schemes += it }
    }
    fakeBackend.settle()
    fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
    assertEquals(listOf(null), themes.map { (it as RemoteControlUiTheme).editorColorScheme })
    assertEquals(emptyList(), schemes)
  }
}
