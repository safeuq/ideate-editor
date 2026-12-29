package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.FontFamily2Size
import com.jetbrains.codeWithMe.model.FontPreferencesModel
import com.jetbrains.codeWithMe.model.FontsRelatedOptionsModel
import com.jetbrains.codeWithMe.model.RemoteControlEditorColorScheme
import com.jetbrains.codeWithMe.model.TextAttributesPair
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeModel
import com.jetbrains.ide.model.highlighterRegistration.IdeaTextAttributes
import com.jetbrains.ide.model.highlighterRegistration.IdeaTextAttributesKey
import com.jetbrains.ide.model.highlighterRegistration.TextAttributesKeyModel
import com.jetbrains.rd.ide.model.AbstractColor
import com.jetbrains.rd.ide.model.DualColor
import com.jetbrains.rd.ide.model.IdeaColorKey
import com.jetbrains.rd.ide.model.RgbColor
import com.jetbrains.rd.ide.model.RgbaColor
import io.github.safeuq.ideate.client.ui.theme.consoleFont
import io.github.safeuq.ideate.client.ui.theme.editorFont
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** IntelliJ's `EffectType`, as sent in `IdeaTextAttributes.effectType`. */
@Serializable
enum class TextEffect {
  LINE_UNDERSCORE,
  WAVE_UNDERSCORE,
  BOXED,
  STRIKEOUT,
  BOLD_LINE_UNDERSCORE,
  BOLD_DOTTED_LINE,
  /** Never sent, only for frames of the editor's own (`EditorLivePreviewPresentation`). */
  ROUNDED_BOX,
}

/**
 * Resolved text attributes. Colors are ARGB; null means "keep what is below" (the default
 * foreground, no background).
 */
@Serializable
data class TextStyle(
  val foreground: Long? = null,
  val background: Long? = null,
  /** IntelliJ `Font` style bits: 1 bold, 2 italic. */
  val fontType: Int = 0,
  val effect: TextEffect? = null,
  val effectColor: Long? = null,
  /** The color of the mark on the scrollbar (IntelliJ's error stripe); null: no mark. */
  val errorStripeColor: Long? = null,
) {
  /** This with [above] over it, as `TextAttributes.merge`. */
  fun under(above: TextStyle) =
    TextStyle(
      above.foreground ?: foreground,
      above.background ?: background,
      fontType or above.fontType,
      above.effect ?: effect,
      if (above.effect == null) effectColor else above.effectColor,
      above.errorStripeColor ?: errorStripeColor,
    )

  val isBold
    get() = fontType and 1 != 0

  val isItalic
    get() = fontType and 2 != 0
}

/**
 * One editor color scheme, resolved like IntelliJ's `EditorColorsSchemeImpl`: for a key, look in
 * the scheme, then its parent scheme; if neither has an entry, move to the key's fallback
 * (`JAVA_KEYWORD` → `DEFAULT_KEYWORD`) and repeat. The backend sends each scheme with only its own
 * entries ("Islands Dark" has 154; Darcula supplies the rest).
 */
@Serializable
class EditorScheme(
  val name: String,
  /**
   * Per scheme of the chain (the scheme, then its parent): its own entries by key. Null: the key
   * takes its fallback's style, whatever the parent says for it (`INHERITED_ATTRS_MARKER`).
   */
  private val attributes: List<Map<String, TextStyle?>>,
  private val colors: List<Map<String, Long>>,
  private val colorFallbacks: Map<String, String>,
) {
  @Transient val defaultText: TextStyle = style(listOf(listOf("TEXT")))
  @Transient
  val background: Long = defaultText.background ?: error("Scheme $name has no TEXT background")
  @Transient
  val foreground: Long = defaultText.foreground ?: error("Scheme $name has no TEXT foreground")

  /**
   * Whether the default background is dark, as IntelliJ's `ColorUtil.isDark`: the contrast of the
   * background against black, `(luminance + 0.05) / 0.05`, is below 4.5. For example `0x1E1F22` is
   * dark and `0xFFFFFF` is not.
   */
  @Transient val isDark: Boolean = (relativeLuminance(background) + 0.05) / 0.05 < 4.5

  /** This scheme with fold placeholders as plain text (`XDebuggerEditorBase.foldNewLines`). */
  fun withPlainFolds() =
    EditorScheme(
      name,
      listOf(mapOf("FOLDED_TEXT_ATTRIBUTES" to TextStyle())) + attributes,
      colors,
      colorFallbacks,
    )

  /**
   * [keyChains]: for each key of a highlighter, the key followed by its fallbacks. The first of a
   * chain that the scheme has wins; a later chain's style lies over the earlier ones'
   * (`LayeredTextAttributes`), e.g. `XML_TAG_NAME` over `XML_TAG`.
   */
  fun style(keyChains: List<List<String>>): TextStyle =
    if (keyChains.size == 1) styleOf(keyChains[0]) ?: TextStyle()
    else
      layered.getOrPut(keyChains) {
        keyChains.mapNotNull(::styleOf).reduceOrNull(TextStyle::under) ?: TextStyle()
      }

  /** The merged styles of [style], as every highlight asks: a large XML file has few pairs. */
  @Transient private val layered = ConcurrentHashMap<List<List<String>>, TextStyle>()

  /**
   * `EditorColorsSchemeImpl.getAttributes`; the parent's own lookup only when nothing is found.
   * Also for the keys of an embedded regular expression (deviation D142).
   */
  private fun styleOf(keyChain: List<String>): TextStyle? =
    attributes.indices.firstNotNullOfOrNull { level ->
      val schemes = attributes.subList(level, attributes.size)
      keyChain.firstNotNullOfOrNull { key -> schemes.firstOrNull { key in it }?.get(key) }
    }

  /** A scheme color such as `CARET_ROW_COLOR`; follows color-key fallbacks too. */
  fun color(key: String): Long? {
    var current: String? = key
    while (current != null) {
      for (level in colors) level[current]?.let {
        return it
      }
      current = colorFallbacks[current]
    }
    return null
  }

  companion object {
    /** WCAG relative luminance of an ARGB colour, as IntelliJ's `ColorUtil.getLuminance`. */
    internal fun relativeLuminance(argb: Long): Double {
      fun linear(shift: Int): Double {
        val value = ((argb shr shift) and 0xFF) / 255.0
        return if (value <= 0.03928) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
      }
      return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
    }

    /**
     * Parents of the bundled schemes, their `parent_scheme` in `intellij.platform.resources.jar`
     * (`themes/islands/IslandSchemeDark.xml`, `themes/expUI/expUI_darkScheme.xml`,
     * `expUI_lightScheme.xml`, `themes/islands/highContrastScheme.xml`); Darcula and Default have
     * none. ponytail: hard-coded; the protocol doesn't send a scheme's parent.
     */
    private val PARENTS =
      mapOf(
        "Islands Dark" to "Darcula",
        "Islands Light" to "Default",
        "Dark" to "Darcula",
        "Light" to "Default",
        "High contrast" to "Darcula",
      )

    fun resolve(name: String, schemes: Map<String, ColorsSchemeModel>): EditorScheme? {
      val chain = generateSequence(name) { PARENTS[it] }.map(schemes::get).toList()
      if (chain.any { it == null }) return null
      val models = chain.filterNotNull()
      return EditorScheme(
        name,
        attributes =
          models.map { scheme ->
            scheme.attributes
              .filter { it.isInherited || it.attributes != null }
              .associate { entry ->
                entry.textAttributesKey.externalName to
                  entry.attributes?.takeUnless { entry.isInherited }?.toStyle()
              }
          },
        colors =
          models.map { scheme ->
            scheme.colors
              .filter { !it.isInherited }
              .mapNotNull { entry ->
                entry.color?.toArgb()?.let { entry.colorKey.externalName to it }
              }
              .toMap()
          },
        colorFallbacks =
          models
            .flatMap { it.colors }
            .mapNotNull { entry ->
              (entry.colorKey as? IdeaColorKey)?.fallback?.let {
                entry.colorKey.externalName to it.externalName
              }
            }
            .toMap(),
      )
    }

    /**
     * The scheme [name] with its parents' entries, as JetBrains Client sends its own to the
     * backend: an entry of the scheme goes before its parent's, also one that only says "as the
     * fallback key", which isn't sent. Null until the backend has sent them all.
     */
    fun toModel(
      name: String,
      schemes: Map<String, ColorsSchemeModel>,
    ): RemoteControlEditorColorScheme? {
      val names = generateSequence(name) { PARENTS[it] }.toList()
      val chain = names.map { schemes[it] ?: return null }
      return RemoteControlEditorColorScheme(
        name,
        isDark = "Darcula" in names,
        chain
          .flatMap { it.attributes }
          .filter { it.isInherited || it.attributes != null }
          .distinctBy { it.textAttributesKey.externalName }
          .filter { !it.isInherited }
          .map { TextAttributesPair(it.textAttributesKey.externalName, it.attributes!!) },
        chain
          .flatMap { it.colors }
          .filter { !it.isInherited }
          .distinctBy { it.colorKey.externalName },
        FontsRelatedOptionsModel(editorFont.toModel(), consoleFont.toModel()),
        emptyList(),
      )
    }

    internal fun EditorFont.toModel() =
      FontPreferencesModel(
        listOf(family ?: DEFAULT_FONT_FAMILY),
        listOf(family ?: DEFAULT_FONT_FAMILY),
        listOf(FontFamily2Size(family ?: DEFAULT_FONT_FAMILY, size)),
        null,
        null,
        false,
        lineSpacing,
      )

    /** IntelliJ's default editor font (`FontPreferences.DEFAULT_FONT_NAME`), the bundled one. */
    internal const val DEFAULT_FONT_FAMILY = "JetBrains Mono"

    /**
     * The key followed by its fallbacks, for later resolution against whichever scheme is current.
     */
    fun keyChain(key: TextAttributesKeyModel): List<String> =
      generateSequence(key) { (it as? IdeaTextAttributesKey)?.fallback }
        .map { it.externalName }
        .toList()

    /** [dark]: which half of a `DualColor` to use; null leaves such colours out. */
    fun IdeaTextAttributes.toStyle(dark: Boolean? = null) =
      TextStyle(
        foreground = foregroundColor?.toArgb(dark),
        background = backgroundColor?.toArgb(dark),
        fontType = fontType,
        // An effect without a color is not drawn in IntelliJ.
        effect = effectColor?.let { TextEffect.valueOf(effectType.name) },
        effectColor = effectColor?.toArgb(dark),
        errorStripeColor = errorStripeColor?.toArgb(dark),
      )

    /**
     * A `DualColor` is a `JBColor` on the backend (light and dark values); JetBrains Client picks
     * the half for the current theme, here [dark] says which.
     */
    fun AbstractColor.toArgb(dark: Boolean? = null): Long? =
      when (this) {
        is DualColor ->
          when (dark) {
            true -> darkColor.toArgb()
            false -> lightColor.toArgb()
            null -> null
          }
        is RgbaColor ->
          (alpha.toLong() shl 24) or
            (red.toLong() shl 16) or
            (green.toLong() shl 8) or
            blue.toLong()
        is RgbColor ->
          (0xFFL shl 24) or (red.toLong() shl 16) or (green.toLong() shl 8) or blue.toLong()
        else -> null
      }
  }
}
