package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.ui.theme.UiDensity
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/** Row 119: a test run's `ideate.jetbrains.config` folder, never the user's, gives the density. */
class UiDensitySourceTest {
  private fun settingsFolder(density: String) =
    Files.createTempDirectory("jetbrains").toFile().also { folder ->
      folder.resolve("options").mkdirs()
      folder
        .resolve("options/ui.lnf.xml")
        .writeText(
          """<application><component name="UISettings">""" +
            """<option name="UI_DENSITY" value="$density" /></component></application>""",
        )
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/227
   *
   * The config override is read instead of the users settings.
   */
  @Test
  fun theConfigOverrideIsReadInsteadOfTheUsersSettings() {
    val scratch = settingsFolder("COMPACT")
    val usersRoot = Files.createTempDirectory("root").toFile()
    settingsFolder("NORMAL").copyRecursively(usersRoot.resolve("IntelliJIdea2026.3"))
    val density =
      DesktopResources.uiDensity(chosen = null, configOverride = scratch.path) { usersRoot }
    assertEquals(UiDensity.COMPACT, density)
    scratch.deleteRecursively()
    usersRoot.deleteRecursively()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/227
   *
   * The environment still wins.
   */
  @Test
  fun theEnvironmentStillWins() {
    val scratch = settingsFolder("COMPACT")
    assertEquals(
      UiDensity.NORMAL,
      DesktopResources.uiDensity(chosen = "normal", configOverride = scratch.path) {
        error("read")
      },
    )
    scratch.deleteRecursively()
  }
}
