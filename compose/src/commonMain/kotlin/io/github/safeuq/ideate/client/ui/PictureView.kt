package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.rememberScrollable2DState
import androidx.compose.foundation.gestures.scrollable2D
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.intellij.openapi.util.text.StringUtilRt
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.MAX_PREVIEW_BYTES
import io.github.safeuq.ideate.client.session.PictureFile
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import kotlin.math.ceil
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * A picture ready to paint: [width] and [height] are the file's, [image] can have fewer pixels
 * ([pictureSample]). [format] is e.g. "PNG".
 */
class DecodedPicture(
  val image: ImageBitmap,
  val width: Int,
  val height: Int,
  val format: String,
) {
  fun hasSizeOf(other: DecodedPicture?) = other?.width == width && other.height == height
}

fun interface PictureDecoder {
  fun decode(data: ByteArray): DecodedPicture?

  /** The SVG [text], drawn at [svgScale]. Nothing it names is loaded, only what is in it. */
  fun decodeSvg(text: String): DecodedPicture? = null
}

/**
 * How many pixels per unit an SVG of this size is drawn with, so that it is sharp when zoomed.
 *
 * shortcut: up to 2048 pixels a side, blurred beyond; draw only the part in view if that matters.
 */
fun svgScale(width: Float, height: Float): Float = minOf(2048 / maxOf(width, height), 32f)

/**
 * Every how many pixels to read, a power of two, so that a phone's memory holds the picture: 1 up
 * to 16 million pixels (64 MB) and 8192 a side, e.g. 4 for 12000 x 9000.
 */
fun pictureSample(width: Int, height: Int): Int =
  generateSequence(1) { it * 2 }
    .first {
      width / it <= 8192 &&
        height / it <= 8192 &&
        (width / it).toLong() * (height / it) <= 16_000_000
    }

/** The bits of a pixel, e.g. 32 for a PNG with transparency; null when it isn't a PNG. */
// shortcut: only a PNG says it at a fixed place; read a JPEG's frame header if its depth matters.
internal fun pngDepth(data: ByteArray): Int? {
  if (data.size < 26 || data.decodeToString(1, 4) != "PNG") return null
  // The header chunk's bit depth, then its colour type: grey, RGB, palette, grey or RGB with alpha.
  val channels = mapOf(0 to 1, 2 to 3, 3 to 1, 4 to 2, 6 to 4)[data[25].toInt()] ?: return null
  return data[24] * channels
}

/**
 * How a picture is shown, for as long as its tab is open: `ImageEditorUI.ImageZoomModelImpl`. All
 * sizes are in dp; at a zoom of 1 a pixel of the picture is 1 dp.
 */
internal class PicturePlace {
  var chessboard by mutableStateOf(false)
  var grid by mutableStateOf(false)

  var zoom by mutableFloatStateOf(0f)
    private set

  /** How far the picture is scrolled. */
  var scroll by mutableStateOf(Offset.Zero)
    private set

  private var picture = Size.Zero
  private var view = Size.Zero

  /** The user zoomed: a new size of the view then doesn't fit the picture again. */
  private var isZoomChanged = false

  fun show(width: Int, height: Int) {
    picture = Size(width.toFloat(), height.toFloat())
    if (!isZoomChanged) fit() else moveTo(scroll)
  }

  fun resize(size: Size) {
    view = size
    if (!isZoomChanged) fit() else moveTo(scroll)
  }

  /**
   * `ZoomOptions.getSmartZoomFactor`: a small picture larger, one too large for the view smaller.
   */
  fun fit() {
    if (picture.isEmpty() || view.isEmpty()) return
    val room = Size(view.width - 2 * INSET, view.height - 2 * INSET)
    zoomTo(
      when {
        picture.width < SMALL && picture.height < SMALL ->
          ceil((SMALL / picture.width + SMALL / picture.height) / 2)
        room.width <= 0 || room.height <= 0 -> 1f
        else -> minOf(room.width / picture.width, room.height / picture.height, 1f)
      },
    )
    isZoomChanged = false
  }

  fun actualSize() {
    zoomTo(1f)
    isZoomChanged = false
  }

  val canZoomIn
    get() = zoom < LARGEST_ZOOM

  val canZoomOut
    get() = zoom > smallestZoom()

  /** Steps of 2 above the actual size and of 1.5 below, with [at] staying where it is. */
  fun zoomIn(at: Offset = middle()) =
    zoomByUser(if (zoom >= 1) zoom * 2 else minOf(zoom * 1.5f, 1f), at)

  fun zoomOut(at: Offset = middle()) =
    zoomByUser(if (zoom > 1) maxOf(zoom / 2, 1f) else zoom / 1.5f, at)

  /** Two fingers (`Magnificator`). */
  fun magnify(scale: Float, at: Offset) = zoomByUser(zoom * scale, at)

  /** Scrolls by [delta] and gives how much of it had room. */
  fun scrollBy(delta: Offset): Offset {
    val before = scroll
    moveTo(scroll + delta)
    return scroll - before
  }

  /** Where the picture's corner is in the view: in the middle of the room it leaves free. */
  fun corner(): Offset {
    val size = canvas()
    fun along(view: Float, canvas: Float, scroll: Float) =
      if (canvas < view) (view - canvas) / 2 + INSET else INSET - scroll
    return Offset(
      along(view.width, size.width, scroll.x),
      along(view.height, size.height, scroll.y),
    )
  }

  private fun canvas() = Size(picture.width * zoom + 2 * INSET, picture.height * zoom + 2 * INSET)

  private fun middle() = Offset(view.width / 2, view.height / 2)

  private fun smallestZoom() =
    if (picture.isEmpty()) SMALLEST_ZOOM else maxOf(1 / picture.width, SMALLEST_ZOOM)

  private fun zoomByUser(factor: Float, at: Offset) {
    // The zoom that fits a huge picture can already be below the smallest one.
    zoomTo(factor.coerceIn(minOf(smallestZoom(), zoom), LARGEST_ZOOM), at)
    isZoomChanged = true
  }

  private fun zoomTo(factor: Float, at: Offset = middle()) {
    val pixel = if (zoom == 0f) Offset.Zero else (at - corner()) / zoom
    zoom = factor
    moveTo(pixel * factor - at + Offset(INSET, INSET))
  }

  private fun moveTo(wanted: Offset) {
    val size = canvas()
    scroll =
      Offset(
        wanted.x.coerceIn(0f, maxOf(0f, size.width - view.width)),
        wanted.y.coerceIn(0f, maxOf(0f, size.height - view.height)),
      )
  }

  private companion object {
    /** `ImageComponent.IMAGE_INSETS`. */
    const val INSET = 2f

    /** `ZoomOptions.DEFAULT_PREFFERED_SIZE`. */
    const val SMALL = 128f
    const val LARGEST_ZOOM = 32f
    val SMALLEST_ZOOM = (1 / 1.5f).pow(8)
  }
}

/** A picture's tab: `ImageEditorUI`, the bar of `Images.EditorToolbar` above the picture. */
@Composable
internal fun PictureView(
  file: PictureFile,
  scheme: EditorScheme,
  place: PicturePlace,
  modifier: Modifier = Modifier,
) {
  val decoder = LocalPictureDecoder.current
  // The last picture stays while the text of an SVG changes.
  var picture by remember(place) { mutableStateOf<DecodedPicture?>(null) }
  var isBroken by remember(place) { mutableStateOf(false) }
  LaunchedEffect(place, file) {
    if (file is PictureFile.Svg && (picture != null || isBroken)) delay(PREVIEW_DELAY_MS)
    val decode: () -> DecodedPicture? =
      when (file) {
        is PictureFile.Loaded -> ({ decoder.decode(file.data) })
        is PictureFile.Svg -> ({ decoder.decodeSvg(file.text) })
        else -> return@LaunchedEffect
      }
    // Off the UI thread. A broken picture or one with no memory left for it is only not shown.
    val decoded = withContext(Dispatchers.Default) { runCatching(decode).getOrNull() }
    // Half-typed XML: the last good picture stays.
    if (decoded == null && picture != null && file is PictureFile.Svg) return@LaunchedEffect
    decoded?.let { if (!it.hasSizeOf(picture)) place.show(it.width, it.height) }
    picture = decoded
    isBroken = decoded == null
  }
  val background = scheme.color("PREVIEW_BACKGROUND") ?: scheme.background
  Column(modifier.fillMaxWidth().background(Color(background)).focusable()) {
    PictureBar(
      place,
      picture,
      remember(file) {
        when (file) {
          is PictureFile.Loaded -> file.data
          is PictureFile.Svg -> file.text.encodeToByteArray()
          else -> null
        }
      },
    )
    val problem =
      when {
        file is PictureFile.TooLarge ->
          IdeateBundle.message(
            "picture.too.large",
            StringUtilRt.formatFileSize(file.length),
            StringUtilRt.formatFileSize(MAX_PREVIEW_BYTES),
          )
        file is PictureFile.Svg && isBroken -> IdeateBundle.message("picture.svg.not.drawn")
        file is PictureFile.Unreadable || isBroken -> IdeateBundle.message("picture.not.loaded")
        else -> null
      }
    val shown = picture
    if (problem != null)
      Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        BasicText(problem, style = LocalClientFonts.current.uiWrappedText())
      }
    else if (shown != null) PictureCanvas(shown, place)
  }
}

@Composable
private fun PictureBar(place: PicturePlace, picture: DecodedPicture?, data: ByteArray?) {
  @Composable
  fun Action(
    icon: String,
    text: String,
    selected: Boolean = false,
    enabled: Boolean = picture != null,
    onClick: () -> Unit,
  ) =
    HelpTooltip(text, TooltipAlignment.BOTTOM, Modifier.padding(horizontal = 2.dp)) {
      IconButton(icon, text, onClick, size = 22.dp, selected = selected, enabled = enabled)
    }
  Row(
    Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Action(
      "org/intellij/images/icons/expui/chessboard.svg",
      IdeateBundle.message("picture.chessboard"),
      selected = place.chessboard,
    ) {
      place.chessboard = !place.chessboard
    }
    Action(
      "expui/image/grid.svg",
      IdeateBundle.message("picture.grid"),
      selected = place.grid,
    ) {
      place.grid = !place.grid
    }
    Box(
      Modifier.padding(horizontal = 3.dp).size(1.dp, 16.dp).background(Islands.toolbarSeparator),
    )
    Action(
      "expui/image/zoomIn.svg",
      IdeateBundle.message("picture.zoom.in"),
      enabled = picture != null && place.canZoomIn,
    ) {
      place.zoomIn()
    }
    Action(
      "expui/image/zoomOut.svg",
      IdeateBundle.message("picture.zoom.out"),
      enabled = picture != null && place.canZoomOut,
    ) {
      place.zoomOut()
    }
    Action("expui/image/actualZoom.svg", IdeateBundle.message("picture.actual.size")) {
      place.actualSize()
    }
    Action("expui/image/fitContent.svg", IdeateBundle.message("picture.fit")) { place.fit() }
    if (picture != null && data != null)
      BasicText(
        pictureInfo(picture, data),
        Modifier.weight(1f).padding(start = 8.dp, end = 2.dp),
        style = LocalClientFonts.current.label().copy(textAlign = TextAlign.End),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
  }
}

/** e.g. "64x64 PNG (32-bit color) 117 B". */
internal fun pictureInfo(picture: DecodedPicture, data: ByteArray): String {
  val width = picture.width.toString()
  val height = picture.height.toString()
  val format = picture.format.uppercase()
  val size = StringUtilRt.formatFileSize(data.size.toLong())
  val depth = pngDepth(data)
  return if (depth == null) IdeateBundle.message("picture.info", width, height, format, size)
  else IdeateBundle.message("picture.info.color", width, height, format, depth, size)
}

@Composable
private fun PictureCanvas(picture: DecodedPicture, place: PicturePlace) {
  val density = LocalDensity.current.density
  val chessboard = remember(density) { chessboard((5 * density).toInt().coerceAtLeast(1)) }
  Canvas(
    Modifier.fillMaxSize()
      .clipToBounds()
      .onSizeChanged { place.resize(Size(it.width / density, it.height / density)) }
      // Before the scrolling sees them: two fingers, and the wheel with Ctrl.
      .pointerInput(place) {
        awaitEachGesture {
          awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
          do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } > 1) {
              val at = event.calculateCentroid()
              if (at != Offset.Unspecified) place.magnify(event.calculateZoom(), at / density)
              event.changes.forEach { it.consume() }
            }
          } while (event.changes.any { it.pressed })
        }
      }
      .pointerInput(place) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type != PointerEventType.Scroll || !event.keyboardModifiers.isCtrlPressed)
              continue
            val change = event.changes.first()
            if (change.scrollDelta.y > 0) place.zoomOut(change.position / density)
            else if (change.scrollDelta.y < 0) place.zoomIn(change.position / density)
            change.consume()
          }
        }
      }
      .scrollable2D(
        rememberScrollable2DState { place.scrollBy(-it / density) * -density },
      ),
  ) {
    val zoom = place.zoom * density
    val size = IntSize(ceil(picture.width * zoom).toInt(), ceil(picture.height * zoom).toInt())
    val corner = place.corner() * density
    translate(corner.x, corner.y) {
      if (place.chessboard)
        drawRect(chessboard, size = Size(size.width.toFloat(), size.height.toFloat()))
      drawImage(
        picture.image,
        dstSize = size,
        // Larger than it is, each pixel stays a square.
        filterQuality =
          if (size.width > picture.image.width && size.height > picture.image.height)
            if (picture.format == SVG_FORMAT) FilterQuality.Medium else FilterQuality.None
          else FilterQuality.Medium,
      )
      if (place.grid && place.zoom >= GRID_FROM_ZOOM) drawGrid(picture, zoom, corner)
    }
  }
}

const val SVG_FORMAT = "SVG"

/** `ImageFileEditorProvider`: a preview follows its text once the typing rests for this long. */
internal const val PREVIEW_DELAY_MS = 500L

/** `GridOptions.DEFAULT_LINE_ZOOM_FACTOR`. */
private const val GRID_FROM_ZOOM = 3

/** A line between the picture's pixels, only those in the view. */
private fun DrawScope.drawGrid(picture: DecodedPicture, zoom: Float, corner: Offset) {
  val width = picture.width * zoom
  val height = picture.height * zoom
  fun inView(pixels: Int, start: Float, view: Float) =
    maxOf(1, (-start / zoom).toInt())..minOf(pixels - 1, ((view - start) / zoom).toInt())
  for (column in inView(picture.width, corner.x, size.width)) drawLine(
    Color.DarkGray,
    Offset(column * zoom, 0f),
    Offset(column * zoom, height),
  )
  for (row in inView(picture.height, corner.y, size.height)) drawLine(
    Color.DarkGray,
    Offset(0f, row * zoom),
    Offset(width, row * zoom),
  )
}

/** `ImageComponentUI.paintChessboard`: white and light grey cells of [cell] px. */
private fun chessboard(cell: Int): ShaderBrush {
  val pattern = ImageBitmap(2 * cell, 2 * cell)
  val canvas = Canvas(pattern)
  val edge = cell.toFloat()
  canvas.drawRect(0f, 0f, 2 * edge, 2 * edge, Paint().apply { color = Color.White })
  val grey = Paint().apply { color = Color(0xFFC0C0C0) }
  canvas.drawRect(0f, edge, edge, 2 * edge, grey)
  canvas.drawRect(edge, 0f, 2 * edge, edge, grey)
  return ShaderBrush(ImageShader(pattern, TileMode.Repeated, TileMode.Repeated))
}
