package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.Size
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARCULA
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARK
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_LIGHT
import io.github.safeuq.ideate.client.ui.theme.LafManager
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IconJarTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/113
   *
   * Light check box is recoloured by element id, fill and stroke from the two keys.
   */
  @Test
  fun `light check box is recoloured by element id, fill and stroke from the two keys`() {
    val svg = IconJar.extra("laf/checkBox.svg", ISLANDS_LIGHT)!!
    assertTrue("""fill="#FFFFFF" stroke="#A8ADBD"""" in svg, svg)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/113
   *
   * An id of one key sets only the attributes the element has.
   */
  @Test
  fun `an id of one key sets only the attributes the element has`() {
    val svg = IconJar.extra("laf/checkBoxSelectedFocused.svg", ISLANDS_LIGHT)!!
    assertTrue(
      """<rect id="Checkbox.Focus.Wide" x="2" y="2" width="20" height="20" rx="4.5" stroke="#3574F0"""" in
        svg,
      svg,
    )
    assertTrue("""stroke="#FFFFFF" stroke-width="2" stroke-linecap""" in svg, svg)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/113
   *
   * Dark keeps the dark check box as drawn.
   */
  @Test
  fun `dark keeps the dark check box as drawn`() {
    val svg = IconJar.extra("laf/checkBox.svg", ISLANDS_DARK)!!
    assertTrue("""fill="#2B2D30" stroke="#5A5D63"""" in svg, svg)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/113
   *
   * Dark takes the dark file through the palette, light the plain file.
   */
  @Test
  fun `dark takes the _dark file through the palette, light the plain file`() {
    assertTrue("#C3C5CB" in IconJar.extra("/markdown/link.svg", ISLANDS_DARK)!!)
    assertTrue("#6C707E" in IconJar.extra("/markdown/link.svg", ISLANDS_LIGHT)!!)
    assertEquals(null, IconJar.extra("missing.svg", ISLANDS_LIGHT))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Every theme the Theme menu lists has a palette for the laf icons.
   */
  @Test
  fun `every theme Theme menu lists has an icon palette`() {
    for (theme in LafManager.themes) {
      assertTrue(IconJar.extra("laf/checkBox.svg", theme) != null, theme.id)
    }
    val svg = IconJar.extra("laf/checkBox.svg", ISLANDS_DARCULA)!!
    assertTrue("""fill="#363738" stroke="#6B6B6B"""" in svg, svg)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/350
   *
   * Layered path keeps one layer as is.
   */
  @Test
  fun `layeredPathKeepsOneLayerAsIs`() {
    assertEquals("a.svg", IconJar.layeredPath(listOf("a.svg")))
    assertEquals("layered/a.svg|b.svg", IconJar.layeredPath(listOf("a.svg", "b.svg")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/350
   *
   * Layered SVG stacks every layer.
   */
  @Test
  fun `layeredSvgStacksEveryLayer`() {
    val jar = iconJar()
    val classPath = "expui/nodes/class.svg"
    val markPath = "expui/nodes/runnableMark.svg"
    val stacked = checkNotNull(jar.svg("layered/$classPath|$markPath", ISLANDS_DARK))
    for (layer in listOf(classPath, markPath)) {
      val body = withoutProlog(checkNotNull(jar.svg(layer, ISLANDS_DARK)) { "$layer has no svg" })
      assertTrue(body in stacked, "$layer is missing from the stacked svg")
    }
    val classRoot = rootTag(checkNotNull(jar.svg(classPath, ISLANDS_DARK)))
    val stackedRoot = rootTag(stacked)
    assertEquals(attribute(classRoot, "width"), attribute(stackedRoot, "width"))
    assertEquals(attribute(classRoot, "height"), attribute(stackedRoot, "height"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/350
   *
   * Layered SVG skips a layer it cannot resolve.
   */
  @Test
  fun `layeredSvgSkipsALayerItCannotResolve`() {
    val jar = iconJar()
    val classPath = "expui/nodes/class.svg"
    val stacked =
      checkNotNull(jar.svg("layered/$classPath|expui/nodes/noSuchIcon.svg", ISLANDS_DARK))
    val body =
      withoutProlog(checkNotNull(jar.svg(classPath, ISLANDS_DARK)) { "$classPath has no svg" })
    assertTrue(body in stacked, stacked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * Every IntelliJ icon the connections window names is there: a missing one draws nothing and says
   * nothing.
   */
  @Test
  fun theConnectionsWindowsIconsAreThere() = assertIconsAreThere("connect", "expui/general/vcs.svg")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/690
   *
   * The same for the merge window; its reset icon has its size in the name.
   */
  @Test
  fun theMergeWindowsIconsAreThere() =
    assertIconsAreThere("ui/MergeToolbar.kt", "expui/diff/applyNotConflicts.svg")

  /** Every icon that the sources in [folderOrFile] name, one of them [known], is in the jar. */
  private fun assertIconsAreThere(folderOrFile: String, known: String) {
    val jar = iconJar()
    val sources = File("src/commonMain/kotlin/io/github/safeuq/ideate/client", folderOrFile)
    check(sources.exists()) { "No sources in ${sources.absolutePath}" }
    val paths =
      sources
        .walk()
        .filter { it.isFile }
        .flatMap { file ->
          Regex(""""(expui/[\w/@]+\.svg)"""").findAll(file.readText()).map { it.groupValues[1] }
        }
        .toSet()
    assertTrue(known in paths, "$paths")
    val missing = paths.filter { path ->
      LafManager.themes.any { (jar.svg(path, it) ?: IconJar.extra(path, it)) == null }
    }
    assertEquals(emptyList(), missing)
  }

  /** The icons jar of the JetBrains Client libraries the tests run against. */
  private fun iconJar(): IconJar {
    val clientLib =
      checkNotNull(System.getProperty("jetbrainsClientLib")) { "No jetbrainsClientLib property" }
    return IconJar(File(clientLib, "intellij.platform.icons.jar"))
  }

  private fun rootTag(svg: String): String =
    Regex("""<svg\b[^>]*>""").find(svg)?.value ?: error("No root svg tag in: $svg")

  private fun attribute(svgTag: String, name: String): String? =
    Regex("""\s$name="([^"]*)"""").find(svgTag)?.groupValues?.get(1)

  private fun withoutProlog(svg: String) = svg.replace(Regex("""<\?xml[^>]*\?>"""), "")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/518
   *
   * The IDE's icon in the connection widget's popup comes as a PNG; a broken one shows nothing.
   *
   * In a window: without one Compose has nothing to read pictures with, and the test failed when no
   * other test had opened one before it (issue 728).
   */
  @Test
  fun `a picture the backend sent is painted from its bytes`() {
    val png = ByteArrayOutputStream()
    val picture = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
    ImageIO.write(picture, "png", png)

    showUi(32, 32, {}) {
      val painter = IconJar.image(IconJar.rememberImage(518_001, png.toByteArray()))
      assertEquals(Size(32f, 32f), painter?.intrinsicSize)
      assertEquals(null, IconJar.image(IconJar.rememberImage(518_002, byteArrayOf(1, 2, 3))))
      assertEquals(null, IconJar.image("expui/nodes/folder.svg"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * An icon in one stroke colour: the light file's strokes in that colour, its backgrounds clear
   * and any other colour as drawn. A `_stroke` file goes first, and only its white changes.
   */
  @Test
  fun `a plugin's icon can be drawn in one stroke colour`() {
    val jar = iconJar()
    fun send(path: String, body: String) =
      IconJar.remember(path, mapOf(path to "<svg>$body</svg>".toByteArray()))
    send(
      "plugin252/window.svg",
      """<path fill="#EBECF0" stroke="#6C707E"/><path fill="#123456"/>""",
    )
    send("plugin252/both.svg", """<path fill="#6C707E"/>""")
    send("plugin252/both_stroke.svg", """<path fill="white" stroke="#6C707E"/>""")

    val window = """<path fill="none" stroke="#FFFFFF"/><path fill="#123456"/>"""
    assertEquals("<svg>$window</svg>", jar.svg("stroke/FFFFFF/plugin252/window.svg", ISLANDS_DARK))
    assertEquals(
      """<svg><path fill="#112233" stroke="#6C707E"/></svg>""",
      jar.svg("stroke/112233/plugin252/both.svg", ISLANDS_DARK),
    )
    assertEquals(null, jar.svg("stroke/FFFFFF/plugin252/missing.svg", ISLANDS_DARK))
  }
}
