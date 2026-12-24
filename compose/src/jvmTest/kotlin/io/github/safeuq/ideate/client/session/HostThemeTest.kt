package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RemoteControlEditorColorScheme
import com.jetbrains.codeWithMe.model.RemoteControlSession
import com.jetbrains.codeWithMe.model.codeWithMeUnattendedHostControlModel
import com.jetbrains.rd.ide.model.RgbColor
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
   * The backend paints its panels with the editor scheme of Ideate's theme, with the parent's
   * colours in it. It gets each scheme once, though it sends its schemes again.
   */
  @Test
  fun theBackendGetsTheThemesEditorScheme() {
    val sent = mutableListOf<RemoteControlEditorColorScheme>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.expectEditorSchemes()
      val remote = RemoteControlSession()
      protocol.codeWithMeUnattendedHostControlModel.session.set(remote)
      remote.setHostEditorColorScheme.advise(Lifetime.Eternal) { sent += it }
    }
    fakeBackend.settle()
    fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    repeat(2) {
      fakeBackend.backend { it.sendEditorSchemes() }
      fakeBackend.settle()
    }
    assertEquals(listOf("Islands Dark" to true), sent.map { it.baseName to it.isDark })
    val text = sent.single().textAttributesPairs.single { it.key == "TEXT" }
    assertEquals(RgbColor(0x1E, 0x1F, 0x22), text.textAttributes.backgroundColor)
  }
}
