package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.ui.WelcomeScreenRightTabComboBoxModel.ThemeModel
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARCULA
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARK
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_LIGHT
import io.github.safeuq.ideate.client.ui.theme.LafManager
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class WelcomeScreenRightTabComboBoxModelTest {
  @AfterTest fun reset() = LafManager.noStateLoaded()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Theme lists the 8 themes in IntelliJ's order.
   */
  @Test
  fun `Theme lists the 8 themes in IntelliJ's order`() {
    assertEquals(
      listOf(
        "Islands Dark",
        "Islands Light",
        "Islands Darcula",
        "High Contrast",
        "Dark",
        "Light",
        "Light with Light Header",
        "Darcula",
      ),
      ThemeModel().itemNames(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * SetByIndex switches the theme only when the name still matches.
   */
  @Test
  fun `setByIndex switches the theme only when the name still matches`() {
    val model = ThemeModel()
    model.setByIndex(1, "Islands Darcula")
    assertEquals(ISLANDS_DARK, LafManager.currentTheme)
    model.setByIndex(1, "Islands Light")
    assertEquals(ISLANDS_LIGHT, LafManager.currentTheme)
    assertEquals(1, model.currentItemIndex())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * The icon follows the theme's brightness and is in the client's icons jar.
   */
  @Test
  fun `the icon follows the theme's brightness and is in the client's icons jar`() {
    assertEquals("expui/meetNewUi/darkTheme.svg", ThemeModel.getIcon(ISLANDS_DARK))
    assertEquals("expui/meetNewUi/darkTheme.svg", ThemeModel.getIcon(ISLANDS_DARCULA))
    assertEquals("expui/meetNewUi/lightTheme.svg", ThemeModel.getIcon(ISLANDS_LIGHT))
    val clientLib =
      checkNotNull(System.getProperty("jetbrainsClientLib")) { "No jetbrainsClientLib property" }
    val jar = IconJar(File(clientLib, "intellij.platform.icons.jar"))
    for (theme in listOf(ISLANDS_DARK, ISLANDS_LIGHT)) {
      for (path in
        listOf(
          ThemeModel.getIcon(theme),
          WelcomeScreenRightTabComboBoxModel.KeymapModel.ICON,
          "expui/general/chevronDown.svg",
        )) assertNotNull(
        jar.svg(path, theme),
        "$path (${theme.id})",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Choosing a keymap makes it active.
   */
  @Test
  fun `choosing a keymap makes it active`() {
    val model = WelcomeScreenRightTabComboBoxModel.KeymapModel()
    try {
      val index = model.itemNames().indexOf("Emacs")
      model.setByIndex(index, "Emacs")
      assertEquals("Emacs", KeymapManager.activeKeymap.name)
      assertEquals(index, model.currentItemIndex())
    } finally {
      KeymapManager.loadState(null)
    }
  }
}
