package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class IslandsTest {
  @AfterTest fun backToDark() = LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/114
   *
   * Each chrome color in Islands Dark (the values it had as constants) and in Islands Light.
   */
  @Test
  fun chromeColorsFollowTheTheme() {
    val colors = {
      with(Islands) {
        listOf(
          windowBackground,
          fullScreenControlBackground,
          islandBackground,
          text,
          textSecondary,
          textDisabled,
          textError,
          textSuccess,
          textOverAccent,
          link,
          controlBorder,
          controlBrandBackground,
          focusBorder,
          underTabsBorder,
          popupBackground,
          popupBorder,
          selectionBackground,
          selectionInactiveBackground,
          toolWindowBorder,
          tooltipBackground,
          tooltipShortcut,
          toolbarSeparator,
          treeHover,
          toolbarHover,
          tabSelectedBackground,
          tabSelectedBorder,
          stripeHighlight,
        )
      }
    }
    val dark =
      listOf(
        0xFF26282C,
        0xFF575A5C,
        0xFF191A1C,
        0xFFD1D3D9,
        0xFF73767C,
        0xFF4C4F56,
        0xFFF57E84,
        0xFF6DB083,
        0xFFFFFFFF,
        0xFF71A1FE,
        0xFF40434A,
        0xFF3871E1,
        0xFF3871E1,
        0xFF26282C,
        0xFF26282C,
        0xFF33353B,
        0xFF2A4371,
        0xFF33353B,
        0xFF26282C,
        0xFF33353B,
        0xFF9FA2A8,
        0x21FFFFFF,
        0x10FFFFFF,
        0x17FFFFFF,
        0xFF233558,
        0xFF2E4D89,
        0x29FFFFFF,
      )
    val light =
      listOf(
        0xFFE9EAEE,
        0xFF7A7B80,
        0xFFFFFFFF,
        0xFF000000,
        0xFF73767C,
        0xFF9FA2A8,
        0xFFC54E58,
        0xFF338555,
        0xFFFFFFFF,
        0xFF2F5EB9,
        0xFFD1D3D9,
        0xFF3871E1,
        0xFF3871E1,
        0xFFE9EAEE,
        0xFFFFFFFF,
        0xFFD1D3D9,
        0xFFD0DFFE,
        0xFFE9EAEE,
        0xFFE9EAEE,
        0xFFFFFFFF,
        0xFF73767C,
        0x20000000,
        0x08000000,
        0x12000000,
        0xFFE3EBFE,
        0xFFA7C5FF,
        0x20000000,
      )
    assertEquals(dark.map(::Color), colors())
    LafManager.setCurrentLookAndFeel(LafManager.defaultLightTheme)
    assertEquals(light.map(::Color), colors())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/368
   *
   * Does not fail without the fix for issue 122; kept as a behaviour check.
   *
   * GroupHeaderSeparator's keys through the theme's "*" map: separatorColor is popup-border in dark
   * (#33353B) but dialog-border in light (#E9EAEE); separatorForeground is text-secondary.
   */
  @Test
  fun groupHeaderKeysResolve() {
    val lines =
      listOf(LafManager.defaultDarkTheme to 0xFF33353B, LafManager.defaultLightTheme to 0xFFE9EAEE)
    for ((theme, line) in lines) {
      LafManager.setCurrentLookAndFeel(theme)
      assertEquals(Color(line), Islands.color("Popup.separatorColor"))
      assertEquals(Islands.textSecondary, Islands.color("Popup.separatorForeground"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/156
   *
   * IslandsTabPainter.getColors in Islands Dark: fill and border of a header tab per state.
   */
  @Test
  fun headerTabColorsFollowIslandsTabPainter() {
    fun colors(selected: Boolean, active: Boolean, hovered: Boolean) =
      Islands.headerTabColors(selected, active, hovered).let { (fill, border) ->
        listOf(fill, border)
      }
    // EditorTabs.underlinedTabBackground / underlinedBorderColor
    assertEquals(listOf(Color(0xFF233558), Color(0xFF2E4D89)), colors(true, true, false))
    // EditorTabs.hoverBackground / inactiveUnderlinedTabBorderColor
    assertEquals(listOf(Color(0x17FFFFFF), Color(0xFF40434A)), colors(true, false, true))
    // EditorTabs.inactiveUnderlinedTabBackground / inactiveUnderlinedTabBorderColor
    assertEquals(listOf(Color(0xFF26282C), Color(0xFF40434A)), colors(true, false, false))
    // EditorTabs.hoverBackground; Islands has no hoverBorderColor
    assertEquals(listOf(Color(0x17FFFFFF), Color.Transparent), colors(false, true, true))
    // Islands has no regularBackground or regularBorderColor
    assertEquals(listOf(Color.Transparent, Color.Transparent), colors(false, true, false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/225
   *
   * The selected editor tab follows the editor's focus (EditorTabbedContainer.isActiveTabs):
   * IslandsTabPainter.getColors with Islands, JBDefaultTabPainter.paintUnderline without.
   */
  @Test
  fun selectedEditorTabFollowsFocus() {
    fun theme(id: String) = LafManager.findTheme(id)!!
    fun islands(focused: Boolean) =
      Islands.headerTabColors(selected = true, active = focused, hovered = false).let {
        (fill, border) ->
        listOf(fill, border)
      }
    LafManager.setCurrentLookAndFeel(theme("Islands Dark"))
    assertEquals(listOf(Color(0xFF233558), Color(0xFF2E4D89)), islands(true))
    assertEquals(listOf(Color(0xFF26282C), Color(0xFF40434A)), islands(false))
    LafManager.setCurrentLookAndFeel(theme("JetBrainsHighContrastTheme"))
    assertEquals(listOf(Color(0xFF2121A6), Color(0xFF5959FF)), islands(true))
    assertEquals(listOf(Color(0xFF000000), Color(0xFF1AEBFF)), islands(false))
    // Dark sets neither EditorTabs key: its "*" underlineColor / inactiveUnderlineColor.
    LafManager.setCurrentLookAndFeel(theme("ExperimentalDark"))
    assertEquals(Color(0xFF3574F0), Islands.editorTabUnderline(true))
    assertEquals(Color(0xFF5A5D63), Islands.editorTabUnderline(false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Every colour getter, and every key other files read through [Islands.color], in all 8 themes.
   */
  @Test
  fun everyColorResolvesInEveryTheme() {
    val getters =
      Islands::class.java.methods.filter { method ->
        method.parameterCount == 0 &&
          method.name.startsWith("get") &&
          method.returnType == Long::class.javaPrimitiveType
      }
    // Color is a value class: its getters return the packed Long.
    kotlin.test.assertTrue(getters.size > 30, "${getters.size} getters")
    val keys =
      listOf(
        "ActionButton.hoverBackground",
        "ActionButton.pressedBackground",
        "Button.disabledBorderColor",
        "Button.focusedBorderColor",
        "CompletionPopup.foreground",
        "CompletionPopup.matchForeground",
        "Component.disabledBorderColor",
        "DisclosureButton.defaultBackground",
        "DisclosureButton.hoverOverlay",
        "DisclosureButton.pressedOverlay",
        "MainWindow.Tab.selectedInactiveBackground",
        "Popup.separatorColor",
        "Popup.separatorForeground",
        "ProgressBar.indeterminateEndColor",
        "ProgressBar.indeterminateStartColor",
        "ProgressBar.progressColor",
        "ProgressBar.trackColor",
        "RunWidget.hoverBackground",
        "RunWidget.pressedBackground",
        "RunWidget.runningBackground",
        "RunWidget.stopBackground",
        "SearchEverywhere.Tab.selectedBackground",
        "SearchEverywhere.Tab.selectedForeground",
        "SearchMatch.startBackground",
        "Slider.buttonColor",
        "StatusBar.Widget.foreground",
        "StatusBar.Widget.hoverBackground",
        "StatusBar.Widget.hoverForeground",
        "TextField.background",
      )
    for (theme in LafManager.themes) {
      LafManager.setCurrentLookAndFeel(theme)
      for (getter in getters) {
        runCatching { getter.invoke(Islands) }
          .onFailure { failure -> throw AssertionError("${getter.name} in ${theme.name}", failure) }
      }
      for (key in keys) Islands.color(key)
      for (selected in listOf(true, false)) for (active in listOf(true, false)) {
        for (hovered in listOf(true, false)) Islands.headerTabColors(selected, active, hovered)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Every string literal in compose/src/commonMain that names a key of some theme table resolves
   * through [Islands.color] in all 8 themes: a key read in one place (RunWidget.iconColor in
   * MainToolbar's `when`) is caught as well as a getter.
   */
  @Test
  fun everyKeyTheSourcesNameResolvesInEveryTheme() {
    val compose = java.io.File(System.getProperty("user.dir"))
    val tables = compose.resolve("../tools/ui-colors/tables")
    val tableKeys =
      checkNotNull(tables.listFiles { file -> file.name.endsWith(".tsv") })
        // Number lines (key<TAB>=40) aren't colours.
        .flatMap { table ->
          table.readLines().drop(1).filter { '=' !in it }.map { it.substringBefore('\t') }
        }
        .filter { it != "*" }
        .toSet()
    // Not a lookup with its own default, `color("…", 0x…` or `color("…") {`: it can't fail.
    val literal = Regex(""""([A-Za-z][A-Za-z0-9]*(?:\.[A-Za-z0-9]+)+)"(?!,\s*0x|\)\s*\{)""")
    val named =
      compose
        .resolve("src/commonMain/kotlin")
        .walk()
        .filter { it.extension == "kt" && !it.name.endsWith("UiColors.kt") }
        .flatMap { source -> literal.findAll(source.readText()).map { it.groupValues[1] } }
        .filter { it in tableKeys }
        .toSortedSet()
    kotlin.test.assertTrue(named.size > 50, "${named.size} keys")
    val missing =
      LafManager.themes.flatMap { theme ->
        LafManager.setCurrentLookAndFeel(theme)
        named
          .filter { key -> runCatching { Islands.color(key) }.isFailure }
          .map { "$it in ${theme.name}" }
      }
    assertEquals(emptyList(), missing)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * IntelliJ's isDarkHeader() without Islands: only Light has a dark toolbar in a light theme.
   */
  @Test
  fun onlyLightHasADarkHeader() {
    val dark =
      LafManager.themes.filter { theme ->
        LafManager.setCurrentLookAndFeel(theme)
        Islands.isDarkHeader
      }
    assertEquals(listOf("ExperimentalLight"), dark.map { it.id })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Row 169: off turns JetBrains Mono's `liga` and `calt` off; on leaves Compose's default.
   */
  @Test
  fun ligatureFeaturesFollowTheSetting() {
    kotlin.test.assertEquals("liga 0, calt 0", ligatureFeatures(false))
    kotlin.test.assertEquals(null, ligatureFeatures(true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/340
   *
   * Row 180: ToolWindowToolbar.kt line 61, `JBUI.Borders.customLineTop`, 1 unit above the first
   * button.
   */
  @Test
  fun stripeTopInsetIsOneUnit() {
    assertEquals(1.dp, Islands.stripeTopInset)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/343
   *
   * Row 184: IslandsTabPainter.kt lines 170-179, the tab row and the selected tab's shape.
   */
  @Test
  fun editorTabRowAndShapeFollowTheDensity() {
    inDensity(UiDensity.NORMAL) {
      assertEquals(40.dp, Islands.tabRowHeight)
      assertEquals(28.dp, Islands.editorTabShapeHeight)
      assertEquals(6.dp, Islands.editorTabShapeTop)
    }
    inDensity(UiDensity.COMPACT) {
      assertEquals(30.dp, Islands.tabRowHeight)
      assertEquals(24.dp, Islands.editorTabShapeHeight)
      assertEquals(3.dp, Islands.editorTabShapeTop)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Row 189: XNextIslandHolder insets a round island's content 3 units, and the painted area starts
   * `Island.borderWidth / 2` inside (3 normal, 4 compact halved): 0 normal, 1 compact.
   */
  @Test
  fun islandContentInsetFollowsTheDensity() {
    inDensity(UiDensity.NORMAL) {
      assertEquals(0.dp, Islands.islandContentInset)
    }
    inDensity(UiDensity.COMPACT) {
      assertEquals(1.dp, Islands.islandContentInset)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Row 189: EditorTabs.fontSizeOffset.compact and StatusBar.fontSizeOffset.compact, both -1, so
   * Inter 13 normal and Inter 12 compact.
   */
  @Test
  fun editorTabAndStatusBarTextFollowTheDensity() {
    inDensity(UiDensity.NORMAL) {
      assertEquals(13f, Islands.editorTabFontSize)
      assertEquals(13f, Islands.statusBarFontSize)
    }
    inDensity(UiDensity.COMPACT) {
      assertEquals(12f, Islands.editorTabFontSize)
      assertEquals(12f, Islands.statusBarFontSize)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * ColorUtil.blendColorsInRgb, measured on JetBrains Client: Islands Dark text #D1D3D9 blended
   * into the tab background #191A1C at unselectedBlend 0.7 is #AFB1B6.
   */
  @Test
  fun blendColorsInRgbMatchesTheClient() {
    assertEquals(
      Color(0xFFAFB1B6),
      Islands.blendColorsInRgb(Color(0xFF191A1C), Color(0xFFD1D3D9), 0.7f),
    )
    assertEquals(
      Color(0xFFD1D3D9),
      Islands.blendColorsInRgb(Color(0xFF191A1C), Color(0xFFD1D3D9), 1f),
    )
    assertEquals(
      Color(0xFF191A1C),
      Islands.blendColorsInRgb(Color(0xFF191A1C), Color(0xFFD1D3D9), 0f),
    )
  }

  private fun inDensity(density: UiDensity, block: () -> Unit) {
    val saved = Islands.density
    Islands.density = density
    try {
      block()
    } finally {
      Islands.density = saved
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/354
   *
   * Row 194: `Island.inactiveAlpha` follows the theme; Islands Dark 0.56, ExperimentalDark 0.5.
   */
  @Test
  fun inactiveAlphaFollowsTheTheme() {
    fun alpha(id: String) = LafManager.setCurrentLookAndFeel(LafManager.findTheme(id)!!)
    alpha("Islands Dark")
    assertEquals(0.56f, Islands.inactiveAlpha)
    alpha("ExperimentalDark")
    assertEquals(0.5f, Islands.inactiveAlpha)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/352
   *
   * Selected editor tab text when focused: Islands Dark has no EditorTabs.underlinedTabForeground
   * so it follows the fallback chain to #D1D3D9. Islands Light has the key set to #000000 in the
   * colour table dump, so the getter returns that directly.
   *
   * See: tools/ui-colors/tables/islands-dark.tsv (key absent),
   * tools/ui-colors/tables/islands-light.tsv:739 (EditorTabs.underlinedTabForeground = FF000000).
   */
  @Test
  fun editorTabSelectedForegroundFollowsTheFallbackChain() {
    fun fg(id: String) = LafManager.setCurrentLookAndFeel(LafManager.findTheme(id)!!)
    fg("Islands Dark")
    assertEquals(Color(0xFFD1D3D9), Islands.editorTabSelectedForeground)
    fg("Islands Light")
    // Colour table dump has EditorTabs.underlinedTabForeground = FF000000; no fallback.
    assertEquals(Color(0xFF000000), Islands.editorTabSelectedForeground)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/352
   *
   * Selected editor tab text when unfocused: EditorTabs.underlinedTabInactiveForeground doesn't
   * exist on any theme; falls back to black/light, white/dark.
   */
  @Test
  fun editorTabSelectedInactiveForegroundUsesTheFallback() {
    fun inactive(id: String) = LafManager.setCurrentLookAndFeel(LafManager.findTheme(id)!!)
    inactive("Islands Dark")
    assertEquals(Color(0xFFFFFFFF), Islands.editorTabSelectedInactiveForeground)
    inactive("Islands Light")
    assertEquals(Color(0xFF000000), Islands.editorTabSelectedInactiveForeground)
  }
}
