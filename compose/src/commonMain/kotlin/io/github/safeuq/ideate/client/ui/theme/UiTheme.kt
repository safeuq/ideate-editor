package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import io.github.safeuq.ideate.client.connect.StoredText
import java.util.concurrent.CopyOnWriteArrayList

/**
 * One IntelliJ UI theme, as `UIThemeLookAndFeelInfo`: its [id] and [name], whether it [isDark], the
 * editor color scheme it brings along ([editorSchemeId], the theme JSON's `editorScheme`, e.g.
 * Islands Light → "Light"), and its `UIManager` colors.
 *
 * Generated from JetBrains Client itself (tools/ui-colors/): [ISLANDS_DARK], [ISLANDS_LIGHT],
 * [ISLANDS_DARCULA], [HIGH_CONTRAST], [DARK], [LIGHT], [LIGHT_WITH_LIGHT_HEADER], [DARCULA].
 */
class UiTheme
internal constructor(
  val id: String,
  val name: String,
  val isDark: Boolean,
  editorSchemeId: String,
  colorTable: List<String>,
) {
  private val colors by lazy { UiColorTable.parse(colorTable) }

  /**
   * The theme JSON's `editorScheme`. A theme without one (Darcula: the table says "null") gets the
   * scheme IntelliJ falls back to for its darkness: Darcula when dark, Default when light.
   */
  val editorSchemeId: String =
    editorSchemeId.takeIf { it != "null" } ?: if (isDark) "Darcula" else "Default"

  /**
   * IntelliJ's `IslandsUICustomization.isManyIslandEnabled`: `JBUI.getInt("Islands", 0) == 1`, a
   * `UIManager` value, so read from the merged table (`UIThemeBean.importFromParentTheme` puts the
   * parent's map under the theme's own): the three Islands themes and High Contrast (from its
   * parent Islands Dark). The others draw panels edge to edge with 1 dp lines between.
   */
  val isIslands: Boolean
    get() = int("Islands") == 1

  /**
   * [key] as `JBColor.namedColor` resolves it (`JBColor.calculateColorOrNull`): the `UIManager`
   * color, else the theme's `"*"` map's first suffix, in its order, that the key ends with; null
   * when neither has it, and the caller takes its fallback.
   */
  fun color(key: String): Color? =
    colors.named[key] ?: colors.wildcard.firstOrNull { (suffix) -> key.endsWith(suffix) }?.second

  /** [key]'s `UIManager` Integer, e.g. `TabbedPane.tabHeight` 40; null when the theme has none. */
  fun int(key: String): Int? = number(key)?.toIntOrNull()

  /** [key]'s `UIManager` Float or Double (an Integer reads too); null when the theme has none. */
  fun float(key: String): Float? = number(key)?.toFloatOrNull()

  /** [key]'s unscaled `Insets` as top, left, bottom, right, e.g. `[8, 12, 8, 12]`. */
  fun insets(key: String): List<Int>? = ints(key, 4)

  /** [key]'s unscaled `Dimension` as width, height, e.g. `Button.minimumSize` `[72, 28]`. */
  fun size(key: String): List<Int>? = ints(key, 2)

  private fun ints(key: String, count: Int): List<Int>? =
    number(key)?.split(',')?.takeIf { it.size == count }?.map { it.toInt() }

  /**
   * [key]'s number text, the `.compact` value first in compact density, as `LafManagerImpl` copies
   * every `<key>.compact` `UIManager` value onto `<key>` when `UI_DENSITY` is COMPACT; e.g. Darcula
   * `List.rowHeight` 20, `List.rowHeight.compact` 22.
   */
  private fun number(key: String): String? =
    (if (Islands.density == UiDensity.COMPACT) colors.numbers["$key.compact"] else null)
      ?: colors.numbers[key]

  /**
   * The theme's file as `UiThemeProviderListManager.getThemeJson` gives it, bundled unchanged from
   * JetBrains Client's `intellij.platform.resources.jar`, e.g.
   * `themes/islands/ManyIslandsLight.theme.json`.
   */
  val themeJsonPath: String
    get() = checkNotNull(THEME_JSON_PATHS[id]) { "No theme.json for theme $id" }

  /** The bytes of [themeJsonPath]. */
  fun themeJson(): ByteArray =
    checkNotNull(UiTheme::class.java.classLoader.getResourceAsStream(themeJsonPath)) {
        "Missing resource $themeJsonPath"
      }
      .use { it.readBytes() }

  override fun toString() = name

  private companion object {
    /** Theme id to file, from `<themeProvider>` in `intellij.platform.ide.impl.jar`. */
    val THEME_JSON_PATHS =
      mapOf(
        "Islands Dark" to "themes/islands/ManyIslandsDark.theme.json",
        "Islands Light" to "themes/islands/ManyIslandsLight.theme.json",
        "Islands Darcula" to "themes/islands/ManyIslandsDarcula.theme.json",
        "JetBrainsHighContrastTheme" to "themes/islands/HighContrast.theme.json",
        "ExperimentalDark" to "themes/expUI/expUI_dark.theme.json",
        "ExperimentalLight" to "themes/expUI/expUI_light.theme.json",
        "ExperimentalLightWithLightHeader" to
          "themes/expUI/expUI_light_with_light_header.theme.json",
        "Darcula" to "themes/darcula.theme.json",
      )
  }
}

/**
 * IntelliJ's `LafManager` (`LafManagerImpl`): the current theme, "Sync with OS" ([autodetect]) and
 * the preferred light and dark themes, saved as `laf.xml`. Snapshot state, so whatever reads it
 * while composing or drawing is redone when it changes; code outside Compose registers a listener,
 * as with `LafManagerListener`.
 */
object LafManager {
  var currentTheme: UiTheme by mutableStateOf(ISLANDS_DARK)
    private set

  /** "Sync with OS", `LafManagerImpl.autodetect`. */
  var autodetect: Boolean = false

  var preferredLightThemeId: String? = null

  var preferredDarkThemeId: String? = null

  /**
   * Where [getState] goes after each change: `laf.xml`. Set once at startup, before [loadState].
   */
  var storage: StoredText? = null

  private val listeners = CopyOnWriteArrayList<(UiTheme) -> Unit>()

  /** The Theme ▾ list, in its order ([ThemeListProvider.getShownThemes]). */
  val themes: List<UiTheme>
    get() = ThemeListProvider.getShownThemes()

  /** IntelliJ's default pair for "Sync with OS" (`defaultDarkLaf`, `defaultLightLaf`). */
  val defaultDarkTheme: UiTheme
    get() = ISLANDS_DARK

  val defaultLightTheme: UiTheme
    get() = ISLANDS_LIGHT

  /** `UiThemeProviderListManager.findThemeById`. */
  fun findTheme(id: String): UiTheme? = themes.firstOrNull { theme -> theme.id == id }

  fun setCurrentLookAndFeel(theme: UiTheme) {
    if (theme == currentTheme) return
    currentTheme = theme
    storage?.write(getState())
    listeners.forEach { listener -> listener(theme) }
  }

  /** Calls [listener] after each theme change until the returned function is called. */
  fun addListener(listener: (UiTheme) -> Unit): () -> Unit {
    listeners += listener
    return { listeners -= listener }
  }

  /**
   * `LafManagerImpl.loadState` from `laf.xml`'s text; null or text without the `LafManager`
   * component is `noStateLoaded`. A theme id Ideate doesn't have gives the default theme, as
   * `loadThemeState` does.
   */
  fun loadState(xml: String?) {
    val component = xml?.let { COMPONENT.find(it) }
    if (component == null) {
      noStateLoaded()
      return
    }
    val attributes = component.groupValues[1]
    val body = component.groupValues[2]
    autodetect = AUTODETECT.containsMatchIn(attributes)
    preferredLightThemeId = themeId(body, ELEMENT_PREFERRED_LIGHT_LAF)
    preferredDarkThemeId = themeId(body, ELEMENT_PREFERRED_DARK_LAF)
    currentTheme = themeId(body, ELEMENT_LAF)?.let(::findTheme) ?: defaultDarkTheme
  }

  /**
   * `LafManagerImpl.noStateLoaded`, except that "Sync with OS" starts on (user, 2026-11-30: "Let
   * Ideate follow system"); IntelliJ starts it off. [syncTheme] then picks Islands Dark or Islands
   * Light from the system's mode.
   */
  fun noStateLoaded() {
    currentTheme = defaultDarkTheme
    preferredLightThemeId = null
    preferredDarkThemeId = null
    autodetect = true
  }

  /**
   * `LafManagerImpl.getState` as the whole `laf.xml`: `autodetect` only when true, `laf` only when
   * it isn't the default theme, the preferred themes only when they aren't the defaults.
   */
  fun getState(): String = buildString {
    append("<application>\n  <component name=\"LafManager\"")
    if (autodetect) append(" autodetect=\"true\"")
    append(">\n")
    if (currentTheme.id != defaultDarkTheme.id) element(ELEMENT_LAF, currentTheme.id)
    preferredLightThemeId
      ?.takeIf { it != defaultLightTheme.id }
      ?.let { element(ELEMENT_PREFERRED_LIGHT_LAF, it) }
    preferredDarkThemeId
      ?.takeIf { it != defaultDarkTheme.id }
      ?.let { element(ELEMENT_PREFERRED_DARK_LAF, it) }
    append("  </component>\n</application>\n")
  }

  /**
   * `LafManagerImpl.syncTheme`: only with [autodetect], switches to the preferred dark or light
   * theme when the OS mode and the current theme's darkness differ, or the current theme isn't the
   * preferred one.
   */
  fun syncTheme(systemIsDark: Boolean) {
    if (!autodetect) return
    val expectedTheme =
      if (systemIsDark) preferredDarkThemeId?.let(::findTheme) ?: defaultDarkTheme
      else preferredLightThemeId?.let(::findTheme) ?: defaultLightTheme
    if (currentTheme.isDark != systemIsDark || currentTheme != expectedTheme) {
      QuickChangeLookAndFeel.switchLafAndUpdateUI(expectedTheme)
    }
  }

  private fun StringBuilder.element(name: String, themeId: String) {
    append("    <").append(name).append(" themeId=\"").append(themeId).append("\" />\n")
  }

  private fun themeId(body: String, element: String): String? =
    Regex("""<$element\s[^>]*themeId="([^"]*)"""").find(body)?.groupValues?.get(1)

  private const val ELEMENT_LAF = "laf"
  private const val ELEMENT_PREFERRED_LIGHT_LAF = "preferred-light-laf"
  private const val ELEMENT_PREFERRED_DARK_LAF = "preferred-dark-laf"
  private val COMPONENT =
    Regex(
      """<component\s+name="LafManager"([^>]*?)(?:/>|>(.*?)</component>)""",
      RegexOption.DOT_MATCHES_ALL,
    )
  private val AUTODETECT = Regex("""\sautodetect="true"""")
}

/** IntelliJ's `QuickChangeLookAndFeel`. */
object QuickChangeLookAndFeel {
  /** `switchLafAndUpdateUI`: makes [theme] current, which saves `laf.xml` and redraws. */
  fun switchLafAndUpdateUI(theme: UiTheme) = LafManager.setCurrentLookAndFeel(theme)
}

/**
 * The OS listener for IntelliJ's "Sync with OS" (Settings | Appearance | Theme): tells
 * [LafManager.syncTheme] the OS's dark or light mode, which switches the theme only when
 * [LafManager.autodetect] is on. Called at the top of every window's content, so what it composes
 * already reads the new theme.
 *
 * Only when this window's reading changes: a window behind another (Android's connect screen behind
 * the editor) isn't told of a switch until it shows again, and setting its stale mode on every
 * composition would flip the theme back and forth with the window in front, every frame.
 */
@Composable
fun SyncThemeWithOs() {
  val dark = isSystemInDarkTheme()
  remember(dark) { LafManager.syncTheme(dark) }
}

/**
 * [named]: `UIManager` key to color; [wildcard]: the `"*"` map's suffixes, in its order; [numbers]:
 * key to the text after `=` of a number line (`40`, `8,12,8,12`, `72,28`).
 */
internal class UiColorTable(
  val named: Map<String, Color>,
  val wildcard: List<Pair<String, Color>>,
  val numbers: Map<String, String>,
) {
  companion object {
    /**
     * Lines `key<TAB>AARRGGBB`, `*<TAB>suffix<TAB>AARRGGBB` for the wildcard map, and
     * `key<TAB>=value` for a number or size.
     */
    fun parse(parts: List<String>): UiColorTable {
      val named = HashMap<String, Color>()
      val wildcard = ArrayList<Pair<String, Color>>()
      val numbers = HashMap<String, String>()
      for (line in parts.joinToString("").lineSequence().filter { it.isNotEmpty() }) {
        val fields = line.split('\t')
        when {
          fields.size == 3 && fields[0] == "*" -> wildcard += fields[1] to argb(fields[2])
          fields.size == 2 && fields[1].startsWith('=') ->
            numbers[fields[0]] = fields[1].substring(1)
          fields.size == 2 -> named[fields[0]] = argb(fields[1])
          else -> throw IllegalArgumentException("Not a UI color line: $line")
        }
      }
      return UiColorTable(named, wildcard, numbers)
    }

    private fun argb(hex: String) = Color(hex.toLong(16).toInt())
  }
}
