package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorShown
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The left gutter's width in px for a side of [lineCount] lines: the right side's, mirrored. */
@Composable
internal fun diffGutterWidth(lineCount: Int): Float {
  val density = LocalDensity.current
  val measurer = rememberTextMeasurer()
  val style = lineNumberStyle()
  return remember(lineCount, density, style, editorShown) {
    with(density) {
      val numbers =
        measurer.measure("9".repeat(lineCount.toString().length), style).size.width.toFloat()
      val numberWidth =
        lineNumberColumnWidth(editorShown.lineNumbers, maxOf(14.dp.toPx(), ceil(numbers)))
      gutterRight(
          numbersEdge() + numberWidth + Islands.gutterGap.toPx(),
          0,
          editorShown.gutterIcons,
          editorShown.foldingOutline,
          isConsole = false,
          isEmbedded = false,
          gutterGapPx = 0f,
          pixelsPerDp = density.density,
        )
        .gutterWidth
    }
  }
}

/** From the divider to the numbers. */
private fun Density.numbersEdge() = (Islands.gutterEmptyAnnotationArea + Islands.gutterGap).toPx()

@Composable
private fun lineNumberStyle(): TextStyle {
  val family = LocalClientFonts.current.editor
  val size = lineNumberFontSize(fontFor(isConsole = false))
  return remember(family, size) { TextStyle(fontFamily = family, fontSize = size.sp) }
}

/**
 * The gutter of a side-by-side diff's left side, between its text and the divider: IntelliJ's own
 * gutter mirrored (`EditorGutterComponentImpl.isMirrored`, for an editor with its scroll bar on the
 * left), so the numbers are next to the divider and the border line next to the text. The text is
 * an [EditorView] with `isMirrored`; both show the rows of [listState].
 */
@Composable
internal fun DiffGutter(
  listState: LazyListState,
  visual: VisualLines,
  lineStarts: IntArray,
  /** The side's highlights; the changed blocks are painted here too. */
  highlights: List<Highlight>,
  foldRegions: List<FoldRegion>,
  caretLine: Int,
  separators: FoldSeparators,
  setFoldsExpanded: (Map<Long, Boolean>) -> Unit,
  scheme: EditorScheme,
  /** [diffGutterWidth]. */
  width: Float,
) {
  val measurer = rememberTextMeasurer(cacheSize = 256)
  val numberStyle = lineNumberStyle()
  val density = LocalDensity.current
  val foldIcon = LocalIcons.current.painter("expui/gutter/fold.svg")
  var isHovered by remember { mutableStateOf(false) }
  val blocks = remember(highlights) { highlights.filter { it.wholeLines } }
  val anchors =
    remember(foldRegions, visual, editorShown.foldingOutline) {
      foldAnchorsShown(editorShown.foldingOutline, foldRegions, lineStarts::lineOf)
    }
  val currentAnchors by rememberUpdatedState(anchors)
  val currentVisual by rememberUpdatedState(visual)
  val currentSeparators by rememberUpdatedState(separators)
  val currentSetFoldsExpanded by rememberUpdatedState(setFoldsExpanded)

  fun rowAt(y: Float): VisualLines.Row? =
    listState.layoutInfo.visibleItemsInfo
      .firstOrNull {
        y >= it.offset && y < it.offset + it.size && it.index < currentVisual.rowCount
      }
      ?.let { currentVisual.row(it.index) }

  fun separatorAt(y: Float) = rowAt(y)?.pieces?.firstNotNullOfOrNull { it.region }

  Canvas(
    Modifier.width(with(density) { width.toDp() })
      .fillMaxHeight()
      .clipToBounds()
      .pointerHoverIcon(
        if (separators.isAnyHovered()) PointerIcon.Hand else PointerIcon.Default,
      )
      .pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent()
            isHovered = event.type != PointerEventType.Exit
            currentSeparators.hover(
              if (isHovered) separatorAt(event.changes.first().position.y)?.id else null,
            )
          }
        }
      }
      .pointerInput(Unit) {
        detectTapGestures { position ->
          val separator = separatorAt(position.y)
          if (separator != null) {
            currentSeparators.hover(null)
            currentSeparators.expand(separator.id)
          } else if (position.x < FOLDING_AREA_FROM_RIGHT.dp.toPx())
            rowAt(position.y)
              ?.let { currentAnchors[it.firstLine] }
              ?.let { currentSetFoldsExpanded(mapOf(it.id to !it.expanded)) }
        }
      },
  ) {
    val items = listState.layoutInfo.visibleItemsInfo
    val first = items.firstOrNull() ?: return@Canvas
    val lineHeight = first.size.toFloat()
    fun top(line: Int) =
      DiffGeometry.lineY(
        DiffFolds.rowOfLine(visual, line),
        first.index,
        first.offset.toFloat(),
        lineHeight,
      )
    val border = GUTTER_BORDER_FROM_RIGHT.dp.toPx()
    for (block in blocks) {
      val background = Color(block.style.background ?: continue)
      if (block.emptyBlock) {
        val y = if (block.start == 0) top(0) + 1.dp.toPx() else top(lineStarts.lineOf(block.start))
        drawRect(background, Offset(0f, y - 1.dp.toPx()), Size(size.width, 2.dp.toPx()))
        continue
      }
      val blockTop = top(lineStarts.lineOf(block.start))
      val height = top(lineStarts.lineOf(block.end)) + lineHeight - blockTop
      if (blockTop > size.height || blockTop + height < 0) continue
      drawRect(background, Offset(0f, blockTop), Size(border, height))
      drawGutterBlock(
        block,
        Offset(border, blockTop),
        Size(size.width - border, height),
        hasTop = true,
        hasBottom = true,
      )
    }
    scheme.color("INDENT_GUIDE")?.let {
      drawRect(Color(it), Offset(border - 1.dp.toPx(), 0f), Size(1.dp.toPx(), size.height))
    }
    val font = fontFor(isConsole = false)
    val baseline =
      (EditorLineMetrics.of(font.size, font.lineSpacing).baseline * density.density)
        .roundToInt()
        .toFloat()
    val numbersRight = size.width - numbersEdge()
    for (item in items) {
      if (item.index >= visual.rowCount) continue
      val row = visual.row(item.index)
      translate(top = item.offset.toFloat()) {
        val separator = row.pieces.firstNotNullOfOrNull { it.region }
        if (separator != null) {
          drawSeparatorWave(separators.isHovered(separator), lineHeight, scheme)
          return@translate
        }
        if (editorShown.lineNumbers) {
          val key =
            if (caretLine == row.firstLine) "LINE_NUMBER_ON_CARET_ROW_COLOR"
            else "LINE_NUMBERS_COLOR"
          val number = measurer.measure((row.firstLine + 1).toString(), numberStyle)
          drawText(
            number,
            color = scheme.color(key)?.let { Color(it) } ?: Color.Gray,
            topLeft =
              Offset(numbersRight - number.size.width, textTop(baseline, number.firstBaseline)),
          )
        }
        if (
          anchors[row.firstLine] != null &&
            foldIconsShown(isHovered, editorShown.foldingOutlineOnlyOnHover)
        )
          foldIcon?.let { painter ->
            val iconSize = FOLD_ICON_SIZE.dp.toPx()
            translate(
              FOLDING_AREA_FROM_RIGHT.dp.toPx() - iconSize,
              (lineHeight - iconSize) / 2,
            ) {
              with(painter) { draw(Size(iconSize, iconSize)) }
            }
          }
      }
    }
  }
}

/**
 * A changed block in a gutter (`DiffLineMarkerRenderer.drawMarker`): its fill, and for a change
 * that isn't included a 1 dp line inside its top and bottom.
 */
internal fun DrawScope.drawGutterBlock(
  block: Highlight,
  topLeft: Offset,
  size: Size,
  hasTop: Boolean,
  hasBottom: Boolean,
) {
  block.gutterBackground?.let { drawRect(Color(it), topLeft, size) }
  val border = Color(block.gutterBorder ?: return)
  val line = Size(size.width, 1.dp.toPx())
  if (hasTop) drawRect(border, topLeft, line)
  if (hasBottom) drawRect(border, topLeft + Offset(0f, size.height - line.height), line)
}
