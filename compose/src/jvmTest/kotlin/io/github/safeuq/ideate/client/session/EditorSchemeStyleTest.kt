package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeEntry
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeModel
import com.jetbrains.ide.model.highlighterRegistration.IdeaEffectType
import com.jetbrains.ide.model.highlighterRegistration.IdeaTextAttributes
import com.jetbrains.ide.model.highlighterRegistration.IdeaTextAttributesKey
import com.jetbrains.rd.ide.model.RgbColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class EditorSchemeStyleTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 1, background = 2),
          "XML_TAG" to TextStyle(foreground = 3, background = 4, fontType = 1),
          "DEFAULT_KEYWORD" to TextStyle(foreground = 5, fontType = 2),
        ),
      ),
      emptyList(),
      emptyMap(),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/989
   *
   * A tag's name has its own colour over the tag's, and keeps what it has no value for.
   */
  @Test
  fun aLaterKeyLiesOverTheEarlierOnes() {
    fun merged() =
      scheme.style(listOf(listOf("XML_TAG"), listOf("XML_TAG_NAME", "DEFAULT_KEYWORD")))
    assertEquals(TextStyle(foreground = 5, background = 4, fontType = 3), merged())
    assertSame(merged(), merged(), "Every highlight asks: merged once")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/989
   *
   * Within a key's own chain the first one the scheme has still wins alone; keys the scheme doesn't
   * have change nothing.
   */
  @Test
  fun withinAChainTheFirstKeyWins() {
    assertEquals(
      TextStyle(foreground = 3, background = 4, fontType = 1),
      scheme.style(listOf(listOf("XML_TAG", "DEFAULT_KEYWORD"), listOf("UNKNOWN"))),
    )
    assertEquals(TextStyle(), scheme.style(listOf(listOf("UNKNOWN"))))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1118
   *
   * "Light" says a static final field looks like its fallback key; its parent "Default" has bold
   * italic for it, which counts only when no key of the chain has a style. The backend doesn't get
   * the parent's style either.
   */
  @Test
  fun anInheritedEntryGoesBeforeTheParentsStyle() {
    fun entry(key: String, fontType: Int?) =
      ColorsSchemeEntry(
        IdeaTextAttributesKey(null, key),
        fontType == null,
        fontType?.let { IdeaTextAttributes(null, null, null, null, IdeaEffectType.BOXED, it) },
      )
    val text =
      ColorsSchemeEntry(
        IdeaTextAttributesKey(null, "TEXT"),
        false,
        IdeaTextAttributes(
          RgbColor(0, 0, 0),
          RgbColor(255, 255, 255),
          null,
          null,
          IdeaEffectType.BOXED,
          0,
        ),
      )
    val schemes =
      mapOf(
        "Light" to
          ColorsSchemeModel(
            "Light",
            listOf(entry("STATIC_FINAL_FIELD", null), entry("DEFAULT_STATIC_FIELD", 2)),
            emptyList(),
          ),
        "Default" to
          ColorsSchemeModel("Default", listOf(text, entry("STATIC_FINAL_FIELD", 3)), emptyList()),
      )
    val light = EditorScheme.resolve("Light", schemes)!!
    fun fontType(vararg chain: String) = light.style(listOf(chain.toList())).fontType
    assertEquals(2, fontType("STATIC_FINAL_FIELD", "DEFAULT_STATIC_FIELD"))
    assertEquals(3, fontType("STATIC_FINAL_FIELD", "UNKNOWN"), "nothing else has a style")
    assertEquals(
      listOf("DEFAULT_STATIC_FIELD", "TEXT"),
      EditorScheme.toModel("Light", schemes)!!.textAttributesPairs.map { it.key },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1118
   *
   * Entries of the bundled schemes as the backend sends them. The first four inherit in the scheme
   * and have an older style in its parent; the console and the diff key have styles of their own.
   */
  @Test
  fun keysOfTheBundledSchemesLookAsInIntellij() {
    fun entry(key: String, foreground: Int?, background: Int? = null, fontType: Int = 0) =
      ColorsSchemeEntry(
        IdeaTextAttributesKey(null, key),
        false,
        IdeaTextAttributes(
          foreground?.let(::rgb),
          background?.let(::rgb),
          null,
          null,
          IdeaEffectType.BOXED,
          fontType,
        ),
      )
    fun inherited(key: String) = ColorsSchemeEntry(IdeaTextAttributesKey(null, key), true, null)
    val schemes =
      listOf(
          ColorsSchemeModel(
            "Default",
            listOf(
              entry("INSTANCE_FIELD_ATTRIBUTES", 0x660e7a, fontType = 1),
              entry("STATIC_FINAL_FIELD_ATTRIBUTES", 0x660e7a, fontType = 3),
              entry("ANNOTATION_NAME_ATTRIBUTES", 0x808000),
              entry("CONSOLE_ERROR_OUTPUT", 0x7f0000),
              entry("DIFF_MODIFIED", null, 0xcad9fa),
            ),
            emptyList(),
          ),
          ColorsSchemeModel(
            "Light",
            listOf(
              entry("TEXT", 0x080808, 0xffffff),
              inherited("INSTANCE_FIELD_ATTRIBUTES"),
              inherited("STATIC_FINAL_FIELD_ATTRIBUTES"),
              inherited("STATIC_FIELD_ATTRIBUTES"),
              inherited("ANNOTATION_NAME_ATTRIBUTES"),
              entry("DEFAULT_INSTANCE_FIELD", 0x871094),
              entry("DEFAULT_STATIC_FIELD", 0x871094, fontType = 2),
              entry("DEFAULT_METADATA", 0x9e880d),
              entry("DIFF_MODIFIED", null, 0xc2d8f2),
            ),
            emptyList(),
          ),
          ColorsSchemeModel(
            "Darcula",
            listOf(
              entry("TEXT", 0xa9b7c6, 0x2b2b2b),
              entry("HTML_ATTRIBUTE_VALUE", 0xa5c261),
              entry("DEFAULT_STRING", 0x6a8759),
              entry("CONSOLE_ERROR_OUTPUT", 0xff6b68),
              entry("DIFF_MODIFIED", null, 0x385570),
            ),
            emptyList(),
          ),
          ColorsSchemeModel(
            "Islands Dark",
            listOf(
              entry("TEXT", 0xbcbec4, 0x191a1c),
              inherited("HTML_ATTRIBUTE_VALUE"),
              entry("DEFAULT_STRING", 0x6aab73),
              entry("CONSOLE_ERROR_OUTPUT", 0xf75464),
            ),
            emptyList(),
          ),
        )
        .associateBy { it.name }
    fun style(scheme: String, vararg chain: String) =
      EditorScheme.resolve(scheme, schemes)!!.style(listOf(chain.toList())).let {
        Triple(it.foreground?.rgb(), it.background?.rgb(), it.fontType)
      }
    assertEquals(
      Triple(0x871094, null, 0),
      style("Light", "INSTANCE_FIELD_ATTRIBUTES", "DEFAULT_INSTANCE_FIELD"),
    )
    assertEquals(
      Triple(0x871094, null, 2),
      style(
        "Light",
        "STATIC_FINAL_FIELD_ATTRIBUTES",
        "STATIC_FIELD_ATTRIBUTES",
        "DEFAULT_STATIC_FIELD",
      ),
    )
    assertEquals(
      Triple(0x9e880d, null, 0),
      style("Light", "ANNOTATION_NAME_ATTRIBUTES", "DEFAULT_METADATA"),
    )
    assertEquals(
      Triple(0x6aab73, null, 0),
      style("Islands Dark", "HTML_ATTRIBUTE_VALUE", "DEFAULT_STRING"),
    )
    assertEquals(Triple(0x7f0000, null, 0), style("Light", "CONSOLE_ERROR_OUTPUT"))
    assertEquals(Triple(0xf75464, null, 0), style("Islands Dark", "CONSOLE_ERROR_OUTPUT"))
    assertEquals(Triple(null, 0xc2d8f2, 0), style("Light", "DIFF_MODIFIED"))
    assertEquals(Triple(null, 0x385570, 0), style("Islands Dark", "DIFF_MODIFIED"))
  }

  private fun rgb(value: Int) = RgbColor(value shr 16, value shr 8 and 0xff, value and 0xff)

  private fun Long.rgb() = (this and 0xffffff).toInt()
}
