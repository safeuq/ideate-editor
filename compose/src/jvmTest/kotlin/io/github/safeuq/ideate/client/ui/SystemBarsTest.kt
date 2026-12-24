package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.theme.LafManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Light or dark icons in Android's bars and window buttons.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/632
 */
@OptIn(ExperimentalTestApi::class)
class SystemBarsTest {
  private val dark = DarkBars(top = true, bottom = true)
  private val light = DarkBars(top = false, bottom = false)

  @BeforeTest @AfterTest fun defaultTheme() = LafManager.loadState(null)

  private fun choose(name: String) =
    LafManager.setCurrentLookAndFeel(LafManager.themes.single { it.name == name })

  /** Bug: https://github.com/safeuq/ideate-editor/issues/632 — the colour painted counts. */
  @Test
  fun theBarsSuitTheColourBehindThem() {
    LafManager.autodetect = false
    val editor = mutableMapOf<String, DarkBars>()
    for (theme in LafManager.themes) {
      LafManager.setCurrentLookAndFeel(theme)
      editor[theme.name] = DarkBars.ofEditorWindow()
      assertEquals(
        if (theme.isDark) dark else light,
        DarkBars.ofConnectionsWindow(),
        "Connections window, ${theme.name}",
      )
    }
    assertEquals(
      mapOf(
        "Islands Dark" to dark,
        "Islands Light" to light,
        "Islands Darcula" to dark,
        "High Contrast" to dark,
        "Dark" to dark,
        // Its main toolbar is dark, the rest of the window light.
        "Light" to DarkBars(top = true, bottom = false),
        "Light with Light Header" to light,
        "Darcula" to dark,
      ),
      editor,
    )
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/632 — a theme chosen by hand. */
  @Test
  fun theSystemsModeDoesNotCount() {
    LafManager.autodetect = false
    for (systemIsDark in listOf(true, false)) {
      choose("Islands Light")
      LafManager.syncTheme(systemIsDark)
      assertEquals(light, DarkBars.ofEditorWindow())
      assertEquals(light, DarkBars.ofConnectionsWindow())
      choose("Islands Dark")
      LafManager.syncTheme(systemIsDark)
      assertEquals(dark, DarkBars.ofEditorWindow())
      assertEquals(dark, DarkBars.ofConnectionsWindow())
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/632 — with the window open. */
  @Test
  fun aNewThemeChangesTheBars() {
    val told = mutableListOf<DarkBars>()
    choose("Islands Dark")
    showUi(400, 300, { FollowDarkBars(DarkBars::ofEditorWindow) { told += it } }) {
      waitForIdle()
      for (theme in listOf("Dark", "Islands Light", "Light", "Islands Dark")) {
        choose(theme)
        waitForIdle()
      }
      // By "Sync with OS" too.
      LafManager.autodetect = true
      LafManager.syncTheme(systemIsDark = false)
      waitForIdle()
    }
    // Dark after Islands Dark changes nothing.
    assertEquals(
      listOf(dark, light, DarkBars(top = true, bottom = false), dark, light),
      told,
    )
  }
}
