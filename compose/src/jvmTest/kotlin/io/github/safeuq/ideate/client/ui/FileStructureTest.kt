package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.MainMenuClientItems
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FileStructureTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/677
   *
   * Navigate | File Structure (and ⌘F12) did nothing. It shows the Structure window, and a second
   * press leaves it open, unlike the window's own ⌘7.
   */
  @Test
  fun fileStructureShowsTheStructureWindow() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val menus = MainMenuClientItems.merge(listOf(SubMenu("Navigate", listOf(MenuItem("Text…")))))
    val row =
      session
        .withFileStructure(menus.single { it.label == "Navigate" })
        .entries
        .filterIsInstance<MenuItem>()
        .single { it.label == "File Structure" }
    val windows = ToolWindowState()
    showUi(
      1200,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.requiredSize(DpSize(1200.dp, 900.dp))) {
            ClientScreen(session.state.collectAsState().value, session, windows = windows)
          }
        }
      },
    ) {
      waitForIdle()
      assertEquals(false, windows.isOpen(ToolWindow.STRUCTURE))
      repeat(2) {
        row.onClick()
        waitUntil(timeoutMillis = 5_000) { session.state.value.chosenAction == null }
        waitForIdle()
        assertEquals(true, windows.isOpen(ToolWindow.STRUCTURE), "press ${it + 1}")
      }
    }
  }
}
