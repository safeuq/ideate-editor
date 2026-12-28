package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.BackendPopup
import io.github.safeuq.ideate.client.session.CodePiece
import io.github.safeuq.ideate.client.session.DiffMarks
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.IntentionPreview
import io.github.safeuq.ideate.client.ui.CodeSnippet
import io.github.safeuq.ideate.client.ui.CodeSnippetLook
import io.github.safeuq.ideate.client.ui.HtmlPage
import io.github.safeuq.ideate.client.ui.besideLookup
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.editorTextStyle
import io.github.safeuq.ideate.client.ui.rememberCodeRows
import io.github.safeuq.ideate.client.ui.rememberLineNumbers
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.uiFontSize

/**
 * What the selected row of Alt+Enter's list would do, beside the list this is called in
 * (`IntentionPreviewPopupUpdateProcessor`): right of it, else left, else nowhere, so it never
 * covers the list. The keyboard stays with the list; a click here only closes both ([onClick]).
 */
@Composable
internal fun IntentionPreviewBox(
  popup: BackendPopup,
  scheme: EditorScheme?,
  onClick: () -> Unit,
) {
  val click by rememberUpdatedState(onClick)
  val previews = popup.previews ?: return
  // An open submenu stands where the preview would.
  if (!previews.isOn || popup.submenu != null) return
  val preview = previews.shown ?: return
  val gap = with(LocalDensity.current) { GAP.roundToPx() }
  val place = remember(gap) { BesideList(gap) }
  AppPopup(place, focusable = false) {
    // Known from the first, empty, layout on.
    val (list, area) = place.bounds ?: return@AppPopup
    val density = LocalDensity.current
    fun widthFor(wanted: Dp): Dp? =
      with(density) { besideLookup(list, area.width, wanted.roundToPx(), gap).second.toDp() }
        .takeIf { it >= LEAST_WIDTH }
    // Not at the press, so that a finger can scroll a long preview.
    Box(Modifier.pointerInput(Unit) { detectTapGestures { click() } }) {
      when (preview) {
        is IntentionPreview.Code -> {
          if (scheme == null) return@AppPopup
          val lineHeight = editorTextStyle(Color.Unspecified).lineHeight
          val lines = with(density) { ((area.height - list.top) / lineHeight.toPx()).toInt() - 1 }
          val pieces = remember(preview, lines) { preview.shorten(lines.coerceAtLeast(2)) }
          CodePreview(pieces, scheme, ::widthFor)
        }
        is IntentionPreview.Html -> TextPreview(preview.html, scheme, ::widthFor)
        IntentionPreview.Loading ->
          TextPreview(IdeateBundle.message("intention.preview.loading"), scheme, ::widthFor)
        IntentionPreview.NoPreview ->
          TextPreview(IdeateBundle.message("intention.preview.none"), scheme, ::widthFor)
      }
    }
  }
}

/** `IntentionPreviewComponent.createHtmlPanel`. */
@Composable
private fun TextPreview(html: String, scheme: EditorScheme?, widthFor: (Dp) -> Dp?) {
  val side = 10.dp
  val width = widthFor(LEAST_WIDTH * (uiFontSize.coerceAtMost(24f) / 12f) + side * 2) ?: return
  Box(
    Modifier.width(width).popupContainer(RADIUS).padding(horizontal = side, vertical = 6.dp),
  ) {
    HtmlPage(html, scheme, isPlain = true)
  }
}

/** `IntentionPreviewEditorsPanel`: the changed places, a line between two. */
@Composable
private fun CodePreview(pieces: List<CodePiece>, scheme: EditorScheme, widthFor: (Dp) -> Dp?) {
  val style = editorTextStyle(Color(scheme.foreground))
  val density = LocalDensity.current
  val highlights =
    remember(pieces, scheme) { pieces.map { DiffMarks.toHighlights(it.highlights, scheme) } }
  val numbers = pieces.map { piece ->
    if (piece.firstLine == null) emptyList()
    else
      rememberLineNumbers(piece.firstLine, piece.length, style) {
        scheme.color("LINE_NUMBERS_COLOR")?.let { Color(it) }
      }
  }
  val numbersWidth = numbers.maxOf { each -> each.maxOfOrNull { it.size.width } ?: 0 }
  fun leftOf(index: Int): Dp =
    if (numbers[index].isEmpty()) 0.dp
    else with(density) { CodeSnippetLook.left + numbersWidth.toDp() + CodeSnippetLook.numberGap }
  val wanted =
    pieces.indices.maxOf { index ->
      val rows = rememberCodeRows(pieces[index].text, highlights[index], style)
      leftOf(index) + with(density) { rows.maxOf { it.size.width }.toDp() }
    }
  val width = widthFor(maxOf(wanted + SIDE * 2, LEAST_WIDTH)) ?: return
  val separator =
    scheme.color("METHOD_SEPARATORS_COLOR")?.let { Color(it) }
      ?: Islands.color("Group.separatorColor")
  Column(
    Modifier.width(width)
      .popupContainer(RADIUS)
      .clip(RoundedCornerShape(RADIUS))
      .background(Color(scheme.background)),
  ) {
    pieces.forEachIndexed { index, piece ->
      if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(separator))
      val wrapAt = with(density) { (width - SIDE * 2 - leftOf(index)).roundToPx() }
      Piece(piece, highlights[index], style, wrapAt, numbers[index], numbersWidth)
    }
  }
}

@Composable
private fun Piece(
  piece: CodePiece,
  highlights: List<Highlight>,
  style: TextStyle,
  wrapAt: Int,
  numbers: List<TextLayoutResult>,
  numbersWidth: Int,
) {
  val marks =
    remember(highlights) {
      highlights.mapNotNull { each ->
        each.style.background?.let { (each.start until each.end) to Color(it) }
      }
    }
  Box(
    Modifier.heightIn(max = MOST_HEIGHT)
      .verticalScroll(rememberScrollState())
      .padding(horizontal = SIDE),
  ) {
    CodeSnippet(
      rememberCodeRows(piece.text, highlights, style, wrapAt = wrapAt),
      numbers,
      marks,
      style,
      Modifier.fillMaxWidth().semantics { contentDescription = piece.text },
      numbersWidth,
    )
  }
}

/** Beside what the popup is called in, their upper edges in line. */
private class BesideList(private val gap: Int) : PopupPositionProvider {
  /** The list, and the area popups are kept in: the window, or the screen on the desktop. */
  var bounds by mutableStateOf<Pair<IntRect, IntSize>?>(null)
    private set

  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    bounds = anchorBounds to windowSize
    val (x) = besideLookup(anchorBounds, windowSize.width, popupContentSize.width, gap)
    return windowSize.keep(x, anchorBounds.top, popupContentSize)
  }
}

/** `PositionAdjuster.DEFAULT_GAP`. */
private val GAP = 5.dp
/** `IntentionPreviewPopupUpdateProcessor.MIN_WIDTH`; narrower, there is none. */
private val LEAST_WIDTH = 300.dp
/** Its `MAX_HEIGHT`, of one piece. */
private val MOST_HEIGHT = 300.dp
/** As the list's. */
private val RADIUS = 8.dp
/** Left and right of the code. */
private val SIDE = 10.dp
