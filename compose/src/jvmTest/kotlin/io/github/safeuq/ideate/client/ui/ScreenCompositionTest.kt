package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ScreenCompositionTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(emptyMap()),
      emptyMap(),
    )

  /** Counts how often its entries are gone through. */
  private class CountedMenus(private val menus: List<SubMenu>) : List<SubMenu> by menus {
    var reads = 0

    override fun iterator(): Iterator<SubMenu> {
      reads++
      return menus.iterator()
    }
  }

  /**
   * The screen worked out the main menu's entries in its own body, with the editor's Cut, Copy and
   * Paste. The editor hands those up anew each time it is composed, so each typed letter composed
   * the whole screen twice. The entries are worked out when the menu opens, and are right then.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/710
   */
  @Test
  fun theMainMenuIsWorkedOutWhenItOpens() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val menus =
      CountedMenus(
        listOf(SubMenu("Edit", listOf(MenuItem("Paste", enabled = false, id = "\$Paste") {}))),
      )
    val file = EditorFile("/home/demo/A.java", "a\n", emptyList(), emptyList(), editable = true)
    var state by
      mutableStateOf(
        session.state.value.copy(
          scheme = scheme,
          mainMenu = menus,
          editors = listOf(file),
          selectedEditor = file.path,
        ),
      )
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(state, session)
        }
      },
    ) {
      waitForIdle()
      menus.reads = 0
      state = state.copy(editors = listOf(file.copy(text = "ab\n", caret = 2)))
      waitForIdle()
      assertEquals(0, menus.reads)
      onNodeWithContentDescription("Main Menu").performClick()
      waitForIdle()
      onNodeWithText("Edit").assertIsDisplayed()
      assertEquals(true, menus.reads > 0)
    }
  }
}
