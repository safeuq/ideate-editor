package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.PictureFile
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.editorFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The project's files a preview shows and opens; the preview itself never reaches further (D80).
 */
internal class PreviewFiles(
  val project: String,
  val readPicture: (path: String, onRead: (PictureFile) -> Unit) -> Unit,
  val open: (path: String) -> Unit,
)

/**
 * The preview of the Markdown [text] of [file]: `MarkdownComposePanel` with the sizes of
 * `JcefLikeMarkdownStyling`, painted by Quick Documentation's texts and tables.
 *
 * shortcut: a link to a heading ("#usage") does nothing; scroll there with push 4 of 739.
 */
@Composable
internal fun MarkdownView(
  text: String,
  file: String,
  scheme: EditorScheme,
  files: PreviewFiles,
  modifier: Modifier = Modifier,
) {
  val pictureText = IdeateBundle.message("documentation.picture")
  var blocks by remember(file) { mutableStateOf(emptyList<DocBlock>()) }
  LaunchedEffect(text, file) {
    blocks =
      withContext(Dispatchers.Default) { markdownBlocks(text, file, files.project, pictureText) }
  }
  val browser = LocalUriHandler.current
  val look =
    markdownText(scheme) { address ->
      if (isWebAddress(address)) runCatching { browser.openUri(address) }
      else projectFile(address, file, files.project)?.let(files.open)
    }
  Box(modifier.fillMaxSize().background(Color(scheme.background))) {
    SelectionContainer {
      Column(
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = (look.fontSize * 2).dp, vertical = BLOCK_SPACE),
      ) {
        MarkdownBlocks(blocks, look, files)
      }
    }
  }
}

internal fun isWebAddress(address: String): Boolean =
  address.startsWith("http://", ignoreCase = true) ||
    address.startsWith("https://", ignoreCase = true)

private data class MarkdownText(
  val fontSize: Float,
  val texts: DocumentationText,
  val codeBackground: Color,
  val rule: Color,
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
        underlinesLinks = true,
        styles =
          mapOf(
            TextKind.PARAGRAPH to text,
            TextKind.BARE to text,
            TextKind.HEADING_1 to heading(2.2f, 1.4f),
            TextKind.HEADING_2 to heading(1.8f, 1.2f),
            TextKind.HEADING_3 to heading(1.3f, 1f),
            TextKind.HEADING_4 to heading(1f, 1.4f),
            TextKind.HEADING_5 to heading(1f, 1.4f),
            TextKind.HEADING_6 to heading(1f, 1.4f, Islands.color("Component.infoForeground")),
          ),
      ),
    codeBackground = code,
    rule = Islands.color("Group.separatorColor"),
  )
}

/** [depth]: how many lists are around these blocks. */
@Composable
private fun MarkdownBlocks(
  blocks: List<DocBlock>,
  look: MarkdownText,
  files: PreviewFiles,
  depth: Int = 0,
) {
  blocks.forEachIndexed { index, block ->
    val space = if (index == 0) 0.dp else spaceAbove(blocks[index - 1], block, look.fontSize)
    Box(Modifier.padding(top = space)) { MarkdownBlock(block, look, files, depth) }
  }
}

/** The space between blocks and, on top of it, a heading's own. */
private fun spaceAbove(before: DocBlock, block: DocBlock, fontSize: Float): Dp =
  when (block) {
    is DocBlock.Item -> if (before is DocBlock.Item && !before.isLoose()) 4.dp else BLOCK_SPACE
    is DocBlock.Text ->
      BLOCK_SPACE +
        when (block.kind) {
          TextKind.HEADING_1 -> fontSize * 2.2f * 1.6f
          TextKind.HEADING_2 -> fontSize * 1.8f * 1.6f
          TextKind.HEADING_3 -> fontSize * 1.3f * 1.6f
          TextKind.HEADING_4,
          TextKind.HEADING_5,
          TextKind.HEADING_6 -> fontSize
          else -> 0f
        }.dp
    else -> BLOCK_SPACE
  }

/** Empty lines between a list's rows make a paragraph of each. */
private fun DocBlock.Item.isLoose() =
  (blocks.firstOrNull() as? DocBlock.Text)?.kind == TextKind.PARAGRAPH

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
          .background(look.codeBackground)
          .horizontalScroll(rememberScrollState())
          .padding(16.dp),
      ) {
        BasicText(
          block.text,
          style =
            look.texts.label.copy(
              fontFamily = look.texts.code.fontFamily,
              fontSize = (look.fontSize * 0.9f).sp,
            ),
          softWrap = false,
        )
      }
    is DocBlock.Rule -> Box(Modifier.fillMaxWidth().height(2.dp).background(look.rule))
    is DocBlock.Item ->
      Row(Modifier.padding(start = 6.dp)) {
        val marker = if (block.marker == "•") BULLETS[depth.coerceAtMost(2)] else block.marker
        BasicText(
          marker,
          Modifier.widthIn(min = 16.dp),
          style = look.texts.label.copy(textAlign = TextAlign.End),
          softWrap = false,
        )
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
          block.blocks.forEachIndexed { index, inner ->
            // A list in a row belongs to its text.
            val space =
              when {
                index == 0 -> 0.dp
                inner is DocBlock.Item && !block.isLoose() -> 4.dp
                else -> spaceAbove(block.blocks[index - 1], inner, look.fontSize)
              }
            Box(Modifier.padding(top = space)) { MarkdownBlock(inner, look, files, depth + 1) }
          }
        }
      }
    is DocBlock.Quote -> {
      val line = look.texts.link.copy(alpha = 0.4f)
      val inner = remember(look) { look.copy(texts = look.texts.inColor(QUOTE_TEXT)) }
      Column(
        Modifier.drawBehind { drawRect(line, size = Size(2.dp.toPx(), size.height)) }
          .padding(horizontal = 16.dp, vertical = 8.dp),
      ) {
        MarkdownBlocks(block.blocks, inner, files, depth)
      }
    }
    is DocBlock.Table ->
      TableView(block, look.texts, side = 0.dp) { MarkdownBlocks(it, look, files, depth) }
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
        withContext(Dispatchers.Default) { runCatching { decoder.decode(it) }.getOrNull() }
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
private val QUOTE_TEXT = Color(0xFF656D76)
