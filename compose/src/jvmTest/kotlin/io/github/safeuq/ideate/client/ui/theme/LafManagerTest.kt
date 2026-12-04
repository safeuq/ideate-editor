package io.github.safeuq.ideate.client.ui.theme

import io.github.safeuq.ideate.client.connect.StoredText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LafManagerTest {
  private class MemoryText(var text: String? = null) : StoredText {
    override fun read(): String? = text

    override fun write(text: String) {
      this.text = text
    }
  }

  @AfterTest
  fun reset() {
    LafManager.storage = null
    LafManager.noStateLoaded()
  }

  @Test
  fun `laf xml round trip keeps autodetect, the preferred themes and the current one`() {
    val xml =
      """
      <application>
        <component name="LafManager" autodetect="true">
          <laf themeId="Islands Darcula" />
          <preferred-light-laf themeId="Islands Light" />
          <preferred-dark-laf themeId="Islands Darcula" />
        </component>
      </application>
      """
        .trimIndent()
    LafManager.loadState(xml)
    assertTrue(LafManager.autodetect)
    assertEquals(ISLANDS_DARCULA, LafManager.currentTheme)
    assertEquals("Islands Light", LafManager.preferredLightThemeId)
    assertEquals("Islands Darcula", LafManager.preferredDarkThemeId)
    // The default light theme is left out, as LafManagerImpl.getState does.
    assertEquals(
      """
      <application>
        <component name="LafManager" autodetect="true">
          <laf themeId="Islands Darcula" />
          <preferred-dark-laf themeId="Islands Darcula" />
        </component>
      </application>
      """
        .trimIndent() + "\n",
      LafManager.getState(),
    )
    val saved = LafManager.getState()
    LafManager.noStateLoaded()
    LafManager.loadState(saved)
    assertEquals(saved, LafManager.getState())
  }

  @Test
  fun `no state follows the system`() {
    LafManager.loadState(null)
    assertEquals(ISLANDS_DARK, LafManager.currentTheme)
    assertTrue(LafManager.autodetect)
    LafManager.syncTheme(systemIsDark = false)
    assertEquals(ISLANDS_LIGHT, LafManager.currentTheme)
    LafManager.loadState("not xml")
    assertEquals(ISLANDS_DARK, LafManager.currentTheme)
  }

  @Test
  fun `an unknown theme id gives Islands Dark`() {
    LafManager.loadState("""<component name="LafManager"><laf themeId="Nope" /></component>""")
    assertEquals(ISLANDS_DARK, LafManager.currentTheme)
  }

  @Test
  fun `defaults are left out of the state`() {
    LafManager.noStateLoaded()
    LafManager.autodetect = false
    LafManager.preferredLightThemeId = "Islands Light"
    LafManager.preferredDarkThemeId = "Islands Dark"
    assertEquals(
      "<application>\n  <component name=\"LafManager\">\n  </component>\n</application>\n",
      LafManager.getState(),
    )
  }

  @Test
  fun `syncTheme does nothing without autodetect`() {
    LafManager.loadState("""<component name="LafManager"></component>""")
    LafManager.syncTheme(systemIsDark = false)
    assertEquals(ISLANDS_DARK, LafManager.currentTheme)
  }

  @Test
  fun `syncTheme switches to the preferred theme and saves`() {
    val storage = MemoryText()
    LafManager.storage = storage
    LafManager.loadState(
      """<component name="LafManager" autodetect="true"><preferred-dark-laf themeId="Islands Darcula" /></component>""",
    )
    assertNull(storage.text)
    LafManager.syncTheme(systemIsDark = false)
    assertEquals(ISLANDS_LIGHT, LafManager.currentTheme)
    LafManager.syncTheme(systemIsDark = true)
    assertEquals(ISLANDS_DARCULA, LafManager.currentTheme)
    assertTrue("""<laf themeId="Islands Darcula" />""" in storage.text!!, storage.text)
  }

  @Test
  fun `every listed theme has its bundled theme json`() {
    for (theme in LafManager.themes) {
      assertTrue(theme.themeJson().decodeToString().contains("\"name\""), theme.themeJsonPath)
    }
  }

  @Test
  fun `findTheme finds all 8 themes, and the Islands ones and High Contrast draw islands`() {
    val ids =
      listOf(
        "Islands Dark",
        "Islands Light",
        "Islands Darcula",
        "JetBrainsHighContrastTheme",
        "ExperimentalDark",
        "ExperimentalLight",
        "ExperimentalLightWithLightHeader",
        "Darcula",
      )
    assertEquals(ids, ids.map { id -> LafManager.findTheme(id)?.id })
    assertEquals(ids.take(4), LafManager.themes.filter { it.isIslands }.map { it.id })
    assertEquals("Darcula", DARCULA.editorSchemeId)
  }
}
