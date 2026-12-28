package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.GutterIcons
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.htmlText
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorShown
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

/** A diff side's gutter in px, for the parts outside its [EditorView]. */
internal data class DiffGutterSize(
  /** The icons' column, from the gutter's outer edge (`getIconAreaOffset`). */
  val iconAreaLeft: Float,
  val iconsAreaWidthDp: Int,
  val width: Float,
  val scale: GutterScale,
)

/**
 * The gutter of a side with up to [maxIcons] icons on a line. [largestNumbers] has the largest
 * number of each number column: one, or the Unified viewer's two.
 */
@Composable
internal fun diffGutterSize(largestNumbers: List<Int>, maxIcons: Int): DiffGutterSize {
  val density = LocalDensity.current
  val measurer = rememberTextMeasurer()
  val style = lineNumberStyle()
  val scale = GutterScale.of(fontFor(isConsole = false))
  return remember(largestNumbers, maxIcons, density, style, scale, editorShown) {
    with(density) {
      val columns = largestNumbers.map { largest ->
        lineNumberColumnWidth(
          editorShown.lineNumbers,
          numberColumnWidth(largest, measurer, style, scale),
        )
      }
      val gap = Islands.gutterGap.toPx()
      val iconAreaLeft =
        numbersEdge() +
          if (editorShown.lineNumbers) columns.sumOf { (it + gap).toDouble() }.toFloat()
          else columns.first() + gap
      val right =
        gutterRight(
          iconAreaLeft,
          maxIcons,
          editorShown.gutterIcons,
          editorShown.foldingOutline,
          isConsole = false,
          isEmbedded = false,
          gutterGapPx = 0f,
          pixelsPerDp = density.density,
          scale = scale,
        )
      DiffGutterSize(iconAreaLeft, right.iconsAreaWidthDp, right.gutterWidth, scale)
    }
  }
}

/** From the divider to the numbers. */
private fun Density.numbersEdge() = (Islands.gutterEmptyAnnotationArea + Islands.gutterGap).toPx()

@Composable
private fun lineNumberStyle(): TextStyle {
  val family = LocalClientFonts.current.family(fontFor(isConsole = false))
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
  gutter: DiffGutterSize,
  /** The side's icons, e.g. the arrows that copy a change to the other side. */
  icons: List<GutterIcon>,
  iconActions: DiffIconActions,
  /** A click on an icon, at this place in the window. */
  clickIcon: (GutterIcon, IntOffset) -> Unit,
) {
  val measurer = rememberTextMeasurer(cacheSize = 256)
  val numberStyle = lineNumberStyle()
  val density = LocalDensity.current
  val foldIcon = LocalIcons.current.painter("expui/gutter/fold.svg")
  val iconPainters = LocalIcons.current
  val iconsByRow =
    remember(icons, visual, editorShown.gutterIcons) {
      gutterIconsShown(editorShown.gutterIcons, icons) { visual.visualRowOf(it) }
    }
  val currentIconsByRow by rememberUpdatedState(iconsByRow)
  val currentGutter by rememberUpdatedState(gutter)
  val currentClickIcon by rememberUpdatedState(clickIcon)
  var origin by remember { mutableStateOf(Offset.Zero) }
  // The icon under the mouse, and where its tooltip goes.
  var hoveredIcon by remember { mutableStateOf<Pair<GutterIcon, IntOffset>?>(null) }
  var tooltip by remember { mutableStateOf<String?>(null) }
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

  fun itemAt(y: Float) =
    listState.layoutInfo.visibleItemsInfo.firstOrNull {
      y >= it.offset && y < it.offset + it.size && it.index < currentVisual.rowCount
    }

  fun rowAt(y: Float): VisualLines.Row? = itemAt(y)?.let { currentVisual.row(it.index) }

  /** Each icon's left edge in px: `EditorGutterComponentImpl`'s place for it, mirrored. */
  fun iconLefts(shown: List<GutterIcon>): List<Float> =
    GutterIcons.iconLefts(
        // The numbers are not under these icons' column here, so none is in them.
        shown.map { it.alignment },
        currentGutter.scale.iconWidth,
        GUTTER_ICON_GAP,
        currentGutter.iconsAreaWidthDp,
        lineNumbersRight = null,
      )
      .map {
        currentGutter.width -
          currentGutter.iconAreaLeft -
          (it + currentGutter.scale.iconWidth) * density.density
      }

  fun iconAt(position: Offset): Pair<GutterIcon, IntOffset>? {
    val item = itemAt(position.y) ?: return null
    val shown = currentIconsByRow[item.index] ?: return null
    val lefts = iconLefts(shown)
    val iconSize = currentGutter.scale.iconWidth * density.density
    val index =
      lefts.indices.firstOrNull { position.x >= lefts[it] && position.x <= lefts[it] + iconSize }
        ?: return null
    return shown[index] to
      IntOffset((lefts[index] + iconSize + 4 * density.density).roundToInt(), item.offset)
  }

  LaunchedEffect(hoveredIcon?.first?.id) {
    tooltip = null
    val icon = hoveredIcon?.first ?: return@LaunchedEffect
    iconActions.hover(icon, true)
    try {
      delay(TOOLTIP_DELAY_MS)
      iconActions.tooltip(icon) { text -> if (hoveredIcon?.first?.id == icon.id) tooltip = text }
      awaitCancellation()
    } finally {
      iconActions.hover(icon, false)
    }
  }

  fun separatorAt(y: Float) = rowAt(y)?.pieces?.firstNotNullOfOrNull { it.region }

  Box(Modifier.fillMaxHeight().onGloballyPositioned { origin = it.positionInWindow() }) {
    hoveredIcon
      ?.takeIf { tooltip != null }
      ?.let { (_, place) ->
        val rowHeight = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
        AppPopup(PopupPlacement(place, rowHeight), focusable = false) {
          StripeMarksTooltip(listOf(htmlText(tooltip.orEmpty())))
        }
      }
    fun Density.clickIconAt(position: Offset): Boolean {
      val icon = iconAt(position)?.first ?: return false
      tooltip = null
      currentClickIcon(
        icon,
        ((origin + position) / density.density).let {
          IntOffset(it.x.roundToInt(), it.y.roundToInt())
        },
      )
      return true
    }
    Canvas(
      Modifier.width(with(density) { gutter.width.toDp() })
        .fillMaxHeight()
        .clipToBounds()
        // EditorGutterColor.getEditorGutterBackgroundColor: behind it is the panel's.
        .background(Color(scheme.background))
        .pointerHoverIcon(
          if (separators.isAnyHovered() || hoveredIcon?.first?.let(GutterIcons::showsHand) == true)
            PointerIcon.Hand
          else PointerIcon.Default,
        )
        .pointerInput(Unit) {
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent()
              isHovered = event.type != PointerEventType.Exit
              // Ctrl-click on a Mac: a right click for Compose, but EditorGutterComponentImpl's
              // mouseReleased runs the icon's action.
              if (
                IS_MAC &&
                  event.type == PointerEventType.Press &&
                  event.buttons.isSecondaryPressed &&
                  event.keyboardModifiers.isCtrlPressed
              )
                clickIconAt(event.changes.first().position)
              // A finger's press is no hover: it would leave a tooltip behind.
              val pointer = event.changes.first()
              hoveredIcon =
                if (isHovered && pointer.type == PointerType.Mouse) iconAt(pointer.position)
                else null
              currentSeparators.hover(
                if (isHovered) separatorAt(event.changes.first().position.y)?.id else null,
              )
            }
          }
        }
        .pointerInput(Unit) {
          detectTapGestures { position ->
            val separator = separatorAt(position.y)
            if (clickIconAt(position)) return@detectTapGestures
            if (separator != null) {
              currentSeparators.hover(null)
              currentSeparators.expand(separator.id)
            } else if (position.x < currentGutter.scale.foldingFromRight.dp.toPx())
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
          val y =
            if (block.start == 0) top(0) + 1.dp.toPx() else top(lineStarts.lineOf(block.start))
          if (block.dottedBorder) drawDottedBlock(block, 0f, y, 0f)
          drawRect(background, Offset(0f, y - 1.dp.toPx()), Size(size.width, 2.dp.toPx()))
          continue
        }
        val blockTop = top(lineStarts.lineOf(block.start))
        val height = top(lineStarts.lineOf(block.end)) + lineHeight - blockTop
        if (blockTop > size.height || blockTop + height < 0) continue
        drawRect(background, Offset(0f, blockTop), Size(border, height))
        if (block.dottedBorder) {
          drawDottedBlock(block, 0f, blockTop, height)
          continue
        }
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
      val baseline = (EditorLineMetrics.of(font).baseline * density.density).roundToInt().toFloat()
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
              topLeft = Offset(numbersRight - number.size.width, textTop(baseline, number, font)),
            )
          }
          iconsByRow[item.index]?.let { shown ->
            val lefts = iconLefts(shown)
            val iconSize = gutter.scale.iconSize.dp.toPx()
            shown.forEachIndexed { index, icon ->
              val painter = iconPainters.painter(icon.iconPaths.first()) ?: return@forEachIndexed
              translate(lefts[index], gutter.scale.iconTop.dp.toPx()) {
                with(painter) { draw(Size(iconSize, iconSize)) }
              }
            }
          }
          if (
            anchors[row.firstLine] != null &&
              foldIconsShown(isHovered, editorShown.foldingOutlineOnlyOnHover)
          )
            foldIcon?.let { painter ->
              val iconSize = gutter.scale.foldIconSize.dp.toPx()
              translate(
                gutter.scale.foldingFromRight.dp.toPx() - iconSize,
                gutter.scale.foldIconTop.dp.toPx(),
              ) {
                with(painter) { draw(Size(iconSize, iconSize)) }
              }
            }
        }
      }
    }
  }
}

/** What the icons of a diff's gutters and the tick box over them do. */
internal class DiffIconActions(
  /** Runs an icon's backend action in the side with this key ([ClientSession.diffGutterAction]). */
  val run: (key: String, actionId: String, point: IntOffset) -> Unit = { _, _, _ -> },
  /** The mouse came onto an icon, or left it ([ClientSession.gutterHover]). */
  val hover: (GutterIcon, Boolean) -> Unit = { _, _ -> },
  val tooltip: (GutterIcon, (String?) -> Unit) -> Unit = { _, found -> found(null) },
  /** A click on the tick box over the side with this key ([ClientSession.clickDiffTick]). */
  val clickTick: (key: String) -> Unit = {},
)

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

/**
 * The border of a merge's change that is done, from [left] to the right edge
 * (`DiffDrawUtil.drawChunkBorderLine`, dotted): 2 dp thick, around the first pixel of its first
 * line and at the end of its last. One without lines, of [height] 0, has a line of 3 dp at [top].
 */
internal fun DrawScope.drawDottedBlock(
  block: Highlight,
  left: Float,
  top: Float,
  height: Float,
  hasTop: Boolean = true,
  hasBottom: Boolean = true,
) {
  val color = Color(block.gutterBorder ?: return)
  val dp = 1.dp.toPx()
  if (height == 0f) return drawDottedLine(color, left, top - 2 * dp, 3 * dp)
  if (hasTop) drawDottedLine(color, left, top - dp, 2 * dp)
  if (hasBottom) drawDottedLine(color, left, top + height - 2 * dp, 2 * dp)
}

/**
 * `UIUtil.drawBoringDottedLine`: 2 dp of [color], 2 dp free, counted from the canvas' left edge.
 */
private fun DrawScope.drawDottedLine(color: Color, left: Float, top: Float, thickness: Float) {
  val dot = 2.dp.toPx()
  var x = ceil(left / (2 * dot)) * 2 * dot
  while (x < size.width) {
    drawRect(color, Offset(x, top), Size(dot, thickness))
    x += 2 * dot
  }
}
