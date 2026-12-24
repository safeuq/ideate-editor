package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.PictureFile
import io.github.safeuq.ideate.client.session.PreviewKind
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.editorFont
import java.net.URLDecoder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The project's files a preview shows and opens; the preview itself never reaches further (D80).
 */
internal class PreviewFiles(
  val project: String,
  val readPicture: (path: String, onRead: (PictureFile) -> Unit) -> Unit,
  /** [fragment] is what the link has after its `#`, as [anchorIn] gives it; null without one. */
  val open: (path: String, fragment: String?) -> Unit,
)

/**
 * The preview of the Markdown [text] of [file]: `MarkdownComposePanel` with the sizes of the
 * browser's `default.css`, painted by Quick Documentation's texts and tables.
 *
 * It scrolls along with the editor, not the other way round (`MarkdownPreviewFileEditor
 * .followEditor`), and a link to a heading shows that one.
 */
@Composable
internal fun MarkdownView(
  text: String,
  file: String,
  scheme: EditorScheme,
  files: PreviewFiles,
  /** The editor's, for the colours of the code in fences. */
  highlights: List<Highlight>,
  modifier: Modifier = Modifier,
  /** The place in the text at the editor's top edge; null as long as there is none. */
  editorTop: () -> Float? = { null },
  /** The heading a link in another file led to; [onHeadingShown] once the page is there. */
  heading: String? = null,
  onHeadingShown: () -> Unit = {},
) {
  val pictureText = IdeateBundle.message("documentation.picture")
  var page by remember(file) { mutableStateOf<MarkdownPage?>(null) }
  LaunchedEffect(text, file) {
    if (page != null) delay(PREVIEW_DELAY_MS)
    page =
      withContext(Dispatchers.Default) {
        MarkdownPage(
          text,
          markdownBlocks(text, file, files.project, pictureText),
          headingAnchors(text),
        )
      }
  }
  val scroll = remember(file) { ScrollState(0) }
  val places = remember(file) { BlockPlaces() }
  val top by rememberUpdatedState(editorTop)
  if (page != null) LaunchedEffect(file) { follow(scroll, places) { top() } }
  val scope = rememberCoroutineScope()
  suspend fun showHeading(name: String) {
    val y = page?.anchors?.get(name)?.let(places::yOf) ?: return
    // `scrollIntoViewIfNeeded`: in the middle, and only when it is out of view.
    if (y.toInt() !in scroll.value until scroll.value + scroll.viewportSize)
      scroll.scrollTo(y.toInt() - scroll.viewportSize / 2)
  }
  if (page != null && heading != null)
    LaunchedEffect(heading) {
      // The page has its places after its first frame.
      withFrameMillis {}
      showHeading(heading)
      onHeadingShown()
    }
  // While the text is ahead of the page, its colours are for other places.
  val colours = remember(file) { arrayOf(emptyList<Highlight>()) }
  if (page?.text == text) colours[0] = highlights
  val browser = LocalUriHandler.current
  val look =
    markdownText(scheme) { address ->
      if (address.startsWith("#")) scope.launch { showHeading(anchorIn(address)) }
      else if (isWebAddress(address)) runCatching { browser.openUri(address) }
      else
        projectFile(address, file, files.project)?.let { path ->
          files.open(
            path,
            address.indexOf('#').takeIf { it >= 0 }?.let { anchorIn(address.drop(it)) },
          )
        }
    }
  Box(modifier.fillMaxSize().background(Color(scheme.background))) {
    SelectionContainer {
      Column(
        Modifier.fillMaxWidth()
          .verticalScroll(scroll)
          .padding(horizontal = (look.fontSize * 2).dp)
          .padding(bottom = BLOCK_SPACE),
      ) {
        val blocks = page?.blocks.orEmpty()
        places.show(blocks)
        MarkdownBlocks(blocks, look.copy(colours = colours[0]), files, places = places)
      }
    }
  }
}

internal fun isWebAddress(address: String): Boolean =
  address.startsWith("http://", ignoreCase = true) ||
    address.startsWith("https://", ignoreCase = true)

private class MarkdownPage(
  val text: String,
  val blocks: List<DocBlock>,
  /** [headingAnchors] */
  val anchors: Map<String, Int>,
)

/** "#Getting%20started" as [headingAnchors] has it. */
private fun anchorIn(address: String): String {
  val name = address.drop(1).lowercase()
  return runCatching { URLDecoder.decode(name.replace("+", "%2B"), "UTF-8") }.getOrDefault(name)
}

/** Where the page's blocks are, in px from its top. */
internal class BlockPlaces {
  private var blocks: List<DocBlock> = emptyList()
  private var places: Array<ClosedFloatingPointRange<Float>?> = emptyArray()

  fun show(blocks: List<DocBlock>) {
    if (this.blocks === blocks) return
    this.blocks = blocks
    places = places.copyOf(blocks.size)
  }

  fun placed(index: Int, top: Float, height: Int) {
    if (index < places.size) places[index] = top..top + height
  }

  /**
   * `ScrollSync.js`' `sourceOffsetToY`: between the ends of the blocks around it, as far as
   * [offset] is between them in the text.
   *
   * shortcut: only the page's own blocks and list rows count, not the rows of a table or the parts
   * of a list's row, so a long one of them is passed evenly.
   */
  fun yOf(offset: Float): Float {
    var startOffset = 0f
    var startY = 0f
    blocks.forEachIndexed { index, block ->
      val source = block.source ?: return@forEachIndexed
      val place = places.getOrNull(index) ?: return@forEachIndexed
      if (offset < source.first)
        return between(offset, startOffset, startY, source.first.toFloat(), place.start)
      if (offset <= source.last)
        return between(
          offset,
          source.first.toFloat(),
          place.start,
          source.last.toFloat(),
          place.endInclusive,
        )
      startOffset = source.last.toFloat()
      startY = place.endInclusive
    }
    return startY
  }

  fun yOf(offset: Int): Float = yOf(offset.toFloat())

  private fun between(offset: Float, from: Float, fromY: Float, to: Float, toY: Float): Float =
    if (to <= from) fromY else fromY + (offset - from) / (to - from) * maxOf(toY - fromY, 0f)
}

/**
 * `ScrollSync.js`' `followFrame`: a share of the way at each frame, until it is there or the user
 * scrolls the preview.
 */
private suspend fun follow(scroll: ScrollState, places: BlockPlaces, editorTop: () -> Float?) {
  snapshotFlow(editorTop).filterNotNull().collect {
    var y = scroll.value.toFloat()
    var applied = scroll.value
    var lastFrame = withFrameMillis { it }
    while (true) {
      val now = withFrameMillis { it }
      // The newest place: the editor goes on scrolling meanwhile.
      val target = places.yOf(editorTop() ?: return@collect).coerceIn(0f, scroll.maxValue.toFloat())
      if (scroll.value != applied) return@collect
      y += (target - y) * (1 - exp(-(now - lastFrame).coerceIn(0, 100) / FOLLOW_TIME_MS))
      lastFrame = now
      val isDone = abs(target - y) < 0.5f
      scroll.scrollTo((if (isDone) target else y).roundToInt())
      applied = scroll.value
      if (isDone) return@collect
    }
  }
}

private const val FOLLOW_TIME_MS = 40f

private data class MarkdownText(
  val fontSize: Float,
  val texts: DocumentationText,
  val codeBackground: Color,
  val rule: Color,
  val colours: List<Highlight> = emptyList(),
)

@Composable
private fun markdownText(scheme: EditorScheme, openLink: (String) -> Unit): MarkdownText {
  val page = documentationText(scheme, openLink)
  // `JcefLikeMarkdownStyling` starts from the editor's font size, not the UI's.
  val size = editorFont.size
  val text =
    page.label.copy(
      color = Color(scheme.foreground),
      fontSize = size.sp,
      lineHeight = (size * 1.6f).sp,
      lineHeightStyle =
        LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
  fun heading(scale: Float, line: Float, color: Color = text.color) =
    text.copy(
      color = color,
      fontSize = (size * scale).sp,
      lineHeight = (size * scale * line).sp,
      fontWeight = FontWeight.Bold,
    )
  val background = Color(scheme.background)
  // `PreviewStyleScheme.fenceBackgroundColor`.
  val code =
    Color(212, 222, 231, if (LafManager.currentTheme.isDark) 25 else 63).compositeOver(background)
  return MarkdownText(
    fontSize = size,
    texts =
      page.copy(
        label = text,
        inlineCode = code,
        styles =
          mapOf(
            TextKind.PARAGRAPH to text,
            TextKind.BARE to text,
            TextKind.ROW to text,
            TextKind.HEADING_1 to heading(2.2f, 1.4f),
            TextKind.HEADING_2 to heading(1.8f, 1.2f),
            TextKind.HEADING_3 to heading(1.3f, 1f),
            TextKind.HEADING_4 to heading(1f, 1.4f),
            TextKind.HEADING_5 to heading(1f, 1.4f),
            TextKind.HEADING_6 to heading(1f, 1.4f, Islands.color("Component.infoForeground")),
          ),
      ),
    codeBackground = code,
    rule = withContrast(Islands.color("Group.separatorColor"), background),
  )
}

/** [depth]: how many lists are around these blocks. */
@Composable
private fun MarkdownBlocks(
  blocks: List<DocBlock>,
  look: MarkdownText,
  files: PreviewFiles,
  depth: Int = 0,
  /** Gets the place of each block, of the page itself. */
  places: BlockPlaces? = null,
) {
  blocks.forEachIndexed { index, block ->
    val space = spaceAbove(blocks.getOrNull(index - 1), block, look.fontSize)
    val placed =
      if (places == null) Modifier
      else Modifier.onPlaced { places.placed(index, it.positionInParent().y, it.size.height) }
    Box(Modifier.padding(top = space).then(placed)) { MarkdownBlock(block, look, files, depth) }
  }
}

/**
 * The margins of `default.css`, where the larger of two meeting ones counts; [before] is null at
 * the start.
 */
private fun spaceAbove(before: DocBlock?, block: DocBlock, fontSize: Float): Dp =
  when {
    block is DocBlock.Item && before is DocBlock.Item -> 0.dp
    block is DocBlock.Text && before == null && block.kind in listOf(TextKind.BARE, TextKind.ROW) ->
      0.dp
    block is DocBlock.Text -> {
      val em = fontSize * (HEADING_SCALES[block.kind] ?: 0f)
      // `padding-top: 0.6em` of the three large headings.
      val padding = if (block.kind in LARGE_HEADINGS) em * 0.6f else 0f
      maxOf(BLOCK_SPACE, em.dp) + padding.dp
    }
    else -> BLOCK_SPACE
  }

@Composable
private fun MarkdownBlock(
  block: DocBlock,
  look: MarkdownText,
  files: PreviewFiles,
  depth: Int,
) {
  when (block) {
    is DocBlock.Text -> TextView(block, look.texts, Modifier)
    is DocBlock.Code ->
      Box(
        Modifier.fillMaxWidth()
          .background(look.codeBackground, RoundedCornerShape(3.dp))
          .horizontalScroll(rememberScrollState())
          .padding(16.dp),
      ) {
        BasicText(
          remember(block, look.colours) {
            val inCode = look.colours.filter { it.info == null }
            block.start?.let { styledLine(block.text, it, inCode) } ?: AnnotatedString(block.text)
          },
          style =
            look.texts.label.copy(
              fontFamily = look.texts.code.fontFamily,
              fontSize = (look.fontSize * 0.85f).sp,
              lineHeight = (look.fontSize * 0.85f * 1.45f).sp,
            ),
          softWrap = false,
        )
      }
    is DocBlock.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(look.rule))
    is DocBlock.Item ->
      Row(Modifier.padding(start = 6.dp)) {
        val marker = if (block.marker == "•") BULLETS[depth.coerceAtMost(2)] else block.marker
        BasicText(
          marker,
          Modifier.widthIn(min = (look.fontSize * 2 - 10).dp),
          style = look.texts.label.copy(textAlign = TextAlign.End),
          softWrap = false,
        )
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
          block.blocks.forEachIndexed { index, inner ->
            // `li > p` and a list in a row have no margins.
            val space =
              if (index == 0 || inner is DocBlock.Item || inner is DocBlock.Text) 0.dp
              else BLOCK_SPACE
            Box(Modifier.padding(top = space)) { MarkdownBlock(inner, look, files, depth + 1) }
          }
        }
      }
    is DocBlock.Quote -> {
      val line = look.texts.link.copy(alpha = 0.4f)
      Column(
        Modifier.fillMaxWidth()
          .background(look.codeBackground, RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
          .drawBehind { drawRect(line, size = Size(2.dp.toPx(), size.height)) }
          .padding(start = 18.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
      ) {
        block.blocks.forEachIndexed { index, inner ->
          val space =
            if (index == 0) 0.dp else spaceAbove(block.blocks[index - 1], inner, look.fontSize)
          Box(Modifier.padding(top = space)) { MarkdownBlock(inner, look, files, depth) }
        }
      }
    }
    is DocBlock.Table ->
      TableView(block, look.texts, side = 0.dp, grid = look.rule) {
        MarkdownBlocks(
          it.blocks,
          look.copy(texts = look.texts.copy(align = it.align)),
          files,
          depth,
        )
      }
    is DocBlock.Picture -> MarkdownPicture(block, look, files)
  }
}

/**
 * A picture in its own size, smaller when there is less room; its text until and unless it loads.
 */
@Composable
private fun MarkdownPicture(block: DocBlock.Picture, look: MarkdownText, files: PreviewFiles) {
  val decoder = LocalPictureDecoder.current
  val file by
    produceState<PictureFile>(PictureFile.Loading, block.path) {
      value = PictureFile.Loading
      files.readPicture(block.path) { value = it }
    }
  val picture by
    produceState<DecodedPicture?>(null, file) {
      val data = (file as? PictureFile.Loaded)?.data
      value = data?.let {
        withContext(Dispatchers.Default) {
          runCatching {
            if (PreviewKind.of(block.path) == PreviewKind.SVG)
              decoder.decodeSvg(it.decodeToString())
            else decoder.decode(it)
          }
            .getOrNull()
        }
      }
    }
  val shown = picture
  if (shown == null) BasicText(block.text, style = look.texts.label.copy(color = look.texts.grey))
  else
    Image(
      shown.image,
      block.text,
      Modifier.widthIn(max = shown.width.dp).fillMaxWidth(),
      contentScale = ContentScale.FillWidth,
    )
}

private val BLOCK_SPACE = 16.dp
private val BULLETS = listOf("•", "◦", "▪")
private val HEADING_SCALES =
  mapOf(
    TextKind.HEADING_1 to 2.2f,
    TextKind.HEADING_2 to 1.8f,
    TextKind.HEADING_3 to 1.3f,
    TextKind.HEADING_4 to 1f,
    TextKind.HEADING_5 to 1f,
    TextKind.HEADING_6 to 1f,
  )
private val LARGE_HEADINGS = setOf(TextKind.HEADING_1, TextKind.HEADING_2, TextKind.HEADING_3)

/**
 * `PreviewStyleScheme.ensureContrast`: [color] in steps of 1.1 away from [background], up to 3:1.
 */
internal fun withContrast(color: Color, background: Color): Color {
  val ground = background.luminance()
  val isLighter = color.luminance() >= ground
  fun isEnough(it: Color): Boolean {
    val own = it.luminance()
    return (maxOf(own, ground) + 0.05f) / (minOf(own, ground) + 0.05f) >= 3f
  }
  // 1.1 to the 30th is 17: black or white is reached long before.
  return (0..30)
    .asSequence()
    .map { step ->
      val factor = if (isLighter) 1.1f.pow(step) else 1.1f.pow(-step)
      // `ColorUtil.hackBrightness`: the brightness of HSB alone, at most 1.
      val largest = maxOf(color.red, color.green, color.blue)
      val scale = if (largest == 0f) 1f else minOf(factor, 1f / largest)
      Color(color.red * scale, color.green * scale, color.blue * scale)
    }
    .let { steps -> steps.firstOrNull(::isEnough) ?: steps.last() }
}
