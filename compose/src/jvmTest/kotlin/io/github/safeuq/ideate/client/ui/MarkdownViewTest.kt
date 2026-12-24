package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.PictureFile
import io.github.safeuq.ideate.client.session.TextStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a Markdown preview shows, loads and opens. */
@OptIn(ExperimentalTestApi::class)
class MarkdownViewTest {
  private val read = mutableListOf<String>()
  private val opened = mutableListOf<String>()
  private val browsed = mutableListOf<String>()

  private fun ComposeUiTest.show(
    text: String,
    picture: PictureFile = PictureFile.Unreadable,
    highlights: List<Highlight> = emptyList(),
  ) {
    val files =
      PreviewFiles(
        "/work/demo",
        { path, onRead ->
          read += path
          onRead(picture)
        },
        opened::add,
      )
    val browser =
      object : UriHandler {
        override fun openUri(uri: String) {
          browsed += uri
        }
      }
    setContent {
      CompositionLocalProvider(
        LocalUriHandler provides browser,
        LocalPictureDecoder provides
          PictureDecoder { data ->
            check(data.size == 1) { "broken" }
            DecodedPicture(ImageBitmap(40, 20), 40, 20, "PNG")
          },
      ) {
        MarkdownView(text, "/work/demo/docs/notes.md", SCHEME, files, highlights)
      }
    }
  }

  /** The Markdown is read and the pictures are decoded off the UI thread. */
  private fun ComposeUiTest.shown(node: SemanticsMatcher): SemanticsNodeInteraction {
    waitUntil(timeoutMillis = 5_000) { onAllNodes(node).fetchSemanticsNodes().isNotEmpty() }
    return onNode(node)
  }

  private fun ComposeUiTest.shownText(text: String) = shown(hasText(text))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * Links open http(s) in the browser and the project's files in Ideate; any other does nothing.
   */
  @Test
  fun linksOpenOnlyTheWebAndTheProject() = runComposeUiTest {
    show(
      "[web](https://example.org/a)\n\n[file](../src/Main.java)\n\n" +
        "[outside](../../secret.txt)\n\n[other](file:///etc/hosts)\n",
    )
    for (link in listOf("web", "file", "outside", "other")) shownText(link).performFirstLinkClick()
    assertEquals(listOf("https://example.org/a"), browsed)
    assertEquals(listOf("/work/demo/src/Main.java"), opened)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A picture of the project shows in its own size; one from the web isn't asked for.
   */
  @Test
  fun aPictureOfTheProjectShows() = runComposeUiTest {
    show("![logo](logo.png)\n\n![web](https://example.org/b.png)\n", loaded(1))
    val bounds = shown(hasContentDescription("logo")).getUnclippedBoundsInRoot()
    assertEquals(40f to 20f, bounds.width.value to bounds.height.value)
    shownText("web").assertExists()
    assertEquals(listOf("/work/demo/docs/logo.png"), read)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A picture that can't be decoded shows its text.
   */
  @Test
  fun aBrokenPictureShowsItsText() = runComposeUiTest {
    show("![logo](logo.png)\n", loaded(2))
    shownText("logo").assertExists()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A heading's letters are 2.2 times the text's, also after the runs' own looks.
   */
  @Test
  fun aHeadingIsLarger() = runComposeUiTest {
    show("# Title\n\ntext\n")
    assertEquals(2.2f, letterSize("Title") / letterSize("text"), 0.01f)
  }

  private fun ComposeUiTest.letterSize(text: String): Float {
    val layouts = mutableListOf<TextLayoutResult>()
    shownText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
      it(layouts)
    }
    val input = layouts.single().layoutInput
    val run = input.text.spanStyles.map { it.item.fontSize }.lastOrNull { it.isSp }
    return (run ?: input.style.fontSize).value
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * The code in a fence has the editor's colours, which are placed by the file's offsets.
   */
  @Test
  fun codeHasTheEditorsColours() = runComposeUiTest {
    val text = "text\n\n```java\nint a;\n```\n"
    val start = text.indexOf("int")
    val style = TextStyle(foreground = 0xFF112233)
    show(text, highlights = listOf(Highlight(1, start, start + 3, 0, style)))
    val layouts = mutableListOf<TextLayoutResult>()
    shownText("int a;").performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
      it(layouts)
    }
    val colours = layouts.single().layoutInput.text.spanStyles
    assertEquals(
      listOf(Triple(0, 3, Color(0xFF112233))),
      colours.map { Triple(it.start, it.end, it.item.color) },
    )
  }

  private fun loaded(size: Int) = PictureFile.Loaded(ByteArray(size))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A table has `default.css`'s cells: 13 beside a text, and 1 for the line between two.
   */
  @Test
  fun aTableHasRoomForItsLines() = runComposeUiTest {
    show("| a | b |\n|---|---|\n| c | d |\n")
    val first = shownText("a").getUnclippedBoundsInRoot()
    val second = shownText("b").getUnclippedBoundsInRoot()
    val below = shownText("c").getUnclippedBoundsInRoot()
    val widest = maxOf(first.width, below.width)
    assertEquals(27f, (second.left - first.left - widest).value, 0.6f)
    assertEquals(13f, (below.top - first.bottom).value, 0.6f)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * `--:` and `:-:` count, and a heading without a side is in the middle.
   */
  @Test
  fun aColumnHasTheSideOfItsLine() = runComposeUiTest {
    show(
      "| wide heading 1 | wide heading 2 | wide heading 3 |\n|---|:-:|--:|\n| a | b | c |\n| wide text over all | x | y |\n",
    )
    fun bounds(text: String) = shownText(text).getUnclippedBoundsInRoot()
    val first = bounds("wide text over all")
    assertEquals(first.left.value, bounds("a").left.value, 0.6f)
    val heading = bounds("wide heading 1")
    assertEquals((first.left + first.right).value, (heading.left + heading.right).value, 1.1f)
    val middle = bounds("wide heading 2")
    val short = bounds("b")
    assertEquals((middle.left + middle.right).value, (short.left + short.right).value, 1.1f)
    assertEquals(bounds("wide heading 3").right.value, bounds("c").right.value, 0.6f)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * The lines stand out 3:1 from the background, also when the theme's separator hardly does.
   */
  @Test
  fun theLinesHaveContrast() {
    val background = Color(0xFF191A1C)
    val line = withContrast(Color(0xFF393B40), background)
    assertTrue((line.luminance() + 0.05f) / (background.luminance() + 0.05f) >= 3f)
    assertEquals(Color.Black, withContrast(Color.Black, Color.White))
  }

  private companion object {
    val SCHEME =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
        listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
        emptyMap(),
      )
  }
}
