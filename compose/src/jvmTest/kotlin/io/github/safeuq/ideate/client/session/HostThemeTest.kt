package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RemoteControlEditorColorScheme
import com.jetbrains.codeWithMe.model.RemoteControlSession
import com.jetbrains.codeWithMe.model.RemoteControlThemeInfo
import com.jetbrains.codeWithMe.model.RemoteControlUiTheme
import com.jetbrains.codeWithMe.model.codeWithMeUnattendedHostControlModel
import com.jetbrains.rd.ide.model.RgbColor
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.ui.theme.LafManager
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
   * colours in it. It gets each scheme once, though it sends its schemes again; a new theme goes
   * out with its scheme, and the scheme by itself too.
   */
  @Test
  fun theBackendGetsTheThemesEditorScheme() {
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
    repeat(2) {
      fakeBackend.backend { it.sendEditorSchemes() }
      fakeBackend.settle()
    }
    assertEquals(listOf("Islands Dark" to true), schemes.map { it.baseName to it.isDark })
    val text = schemes.single().textAttributesPairs.single { it.key == "TEXT" }
    assertEquals(RgbColor(0x1E, 0x1F, 0x22), text.textAttributes.backgroundColor)

    val theme = LafManager.currentTheme
    try {
      LafManager.setCurrentLookAndFeel(LafManager.themes.first { it.editorSchemeId == "Darcula" })
      fakeBackend.settle()
      assertEquals(listOf("Islands Dark", "Darcula"), schemes.map { it.baseName })
      assertEquals(schemes.last(), (themes.last() as RemoteControlUiTheme).editorColorScheme)
    } finally {
      LafManager.setCurrentLookAndFeel(theme)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/917
   *
   * A new theme goes out after its editor scheme, as in JetBrains Client: only then does the
   * backend repaint an open three-sided diff.
   */
  @Test
  fun aNewThemeGoesOutAfterItsEditorScheme() {
    val sent = mutableListOf<String>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.expectEditorSchemes()
      val remote = RemoteControlSession()
      protocol.codeWithMeUnattendedHostControlModel.session.set(remote)
      remote.setHostTheme.advise(Lifetime.Eternal) { sent += "theme ${it.name}" }
      remote.setHostEditorColorScheme.advise(Lifetime.Eternal) { sent += "scheme ${it.baseName}" }
    }
    fakeBackend.settle()
    fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
    sent.clear()

    val theme = LafManager.currentTheme
    val next = LafManager.themes.first { it.editorSchemeId == "Darcula" }
    try {
      LafManager.setCurrentLookAndFeel(next)
      fakeBackend.settle()
      assertEquals(listOf("scheme Darcula", "theme ${next.name}"), sent)
    } finally {
      LafManager.setCurrentLookAndFeel(theme)
    }
  }
}
