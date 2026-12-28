package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.FullValuePopupState
import io.github.safeuq.ideate.client.session.VisualizedText
import io.github.safeuq.ideate.client.session.jsonColours
import io.github.safeuq.ideate.client.session.visualizedTexts
import io.github.safeuq.ideate.client.session.xmlColours
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.DocksWhereKeyboardCloses
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.RoomLimit
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorFont
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * The whole text of a value, behind its "View" link (`VisualizedTextPopupUtil.showValuePopup`), in
 * an editor's look: half of the window's width and height until the user changes the size, its
 * right edge at the click, [at] in the layout this is called in; on a phone the whole width.
 */
@Composable
internal fun FullValuePopup(
  text: Flow<FullText>,
  at: Offset,
  scheme: EditorScheme?,
  close: () -> Unit,
) {
  val shown by text.collectAsState(null)
  val density = LocalDensity.current
  val window =
    with(density) {
      LocalWindowInfo.current.containerSize.let { DpSize(it.width.toDp(), it.height.toDp()) }
    }
  val phone = minOf(window.width, window.height) < PHONE_SMALLEST_SIDE
  val first = DpSize(if (phone) window.width else window.width / 2, window.height / 2)
  val stored = FullValuePopupState.size
  val raw =
    remember(shown) { listOf(VisualizedText(VisualizedText.Kind.RAW, fullTextShown(shown))) }
  // The text itself shows until the other tabs are worked out.
  val tabs by
    produceState(raw, raw) {
      value = raw
      val full = shown ?: return@produceState
      if (!full.failed) value = withContext(Dispatchers.Default) { visualizedTexts(full.text) }
    }
  DocksWhereKeyboardCloses {
    LocalValuePopupPlace.current(BesidePoint(at, with(density) { GAP.roundToPx() })) { place, around
      ->
      AppPopup(
        place,
        onDismissRequest = close,
        frame =
          PopupFrame(
            pinned = false,
            titleHeight = TABBED_PANE_TAB_HEIGHT,
            minimum = LEAST_SIZE,
            size = stored?.let { DpSize(it.width.dp, it.height.dp) } ?: first,
            // WindowMoveListener is on the tabs; a drag in the text selects.
            movable = tabs.size > 1,
            onResized = {
              FullValuePopupState.resized(
                FullValuePopupState.Size(it.width.value.roundToInt(), it.height.value.roundToInt()),
              )
            },
          ),
        docks = true,
      ) {
        // The desktop's frame gives the size; half the window less the gap always has room.
        val isFramed = LocalPopupHost.current.framesPopups
        val background = scheme?.let { Color(it.background) } ?: Islands.popupBackground
        around {
          Box(
            if (isFramed)
              Modifier.fillMaxSize()
                .background(background)
                .border(1.dp, Islands.popupBorder)
                .padding(1.dp)
            else Modifier.valuePopupFrame(DpSize(first.width, first.height - GAP), background),
          ) {
            if (shown?.failed == true) FullTextView(shown, scheme) else ValueTabs(tabs, scheme)
          }
        }
      }
    }
  }
}

/** `VisualizedTextPanel`: a tab for each way to show the text, no tabs when there is only one. */
@Composable
private fun ValueTabs(tabs: List<VisualizedText>, scheme: EditorScheme?) {
  val selected = FullValuePopupState.selected(tabs)
  Column {
    if (tabs.size > 1)
      Row(Modifier.fillMaxWidth().background(Islands.popupBackground)) {
        for (tab in tabs) {
          TabbedPaneHeaderTab(tab.kind.title(), tab == selected) {
            FullValuePopupState.select(tabs, tab)
          }
        }
      }
    // Each tab has its own scroll position.
    key(selected.kind) {
      if (selected.kind == VisualizedText.Kind.HTML) HtmlPage(selected.text, scheme)
      else
        FullTextView(
          selected.text,
          scheme?.let { Color(it.foreground) } ?: Islands.text,
          scheme?.color("INDENT_GUIDE")?.let(::Color),
          remember(selected, scheme) { scheme?.let { colours(selected, it) }.orEmpty() },
        )
    }
  }
}

private fun VisualizedText.Kind.title() =
  when (this) {
    VisualizedText.Kind.HTML -> IdeateBundle.message("debug.text.html")
    VisualizedText.Kind.XML -> IdeateBundle.message("debug.text.xml")
    VisualizedText.Kind.JSON -> IdeateBundle.message("debug.text.json")
    VisualizedText.Kind.JWT -> IdeateBundle.message("debug.text.jwt")
    VisualizedText.Kind.URL -> IdeateBundle.message("debug.text.url")
    VisualizedText.Kind.RAW -> IdeateBundle.message("debug.text.raw")
  }

private fun colours(shown: VisualizedText, scheme: EditorScheme) =
  when {
    shown.text.length > MOST_COLOURED -> emptyList()
    shown.kind == VisualizedText.Kind.XML -> xmlColours(shown.text)
    shown.kind == VisualizedText.Kind.JSON || shown.kind == VisualizedText.Kind.JWT ->
      jsonColours(shown.text)
    else -> emptyList()
  }.map { part ->
    val style = scheme.style(listOf(part.keys))
    AnnotatedString.Range(
      SpanStyle(
        color = style.foreground?.let(::Color) ?: Color.Unspecified,
        fontWeight = FontWeight.Bold.takeIf { style.isBold },
        fontStyle = FontStyle.Italic.takeIf { style.isItalic },
      ),
      part.start,
      part.end,
    )
  }

/** What stands for [full], also while it is null. */
internal fun fullTextShown(full: FullText?) =
  when {
    full == null -> IdeateBundle.message("debug.evaluating")
    full.failed -> IdeateBundle.message("debug.error.occurred", full.text)
    else -> full.text
  }

/** [gutter] is the strip before the text; one of [TEXT_FIELD_GUTTER] has no line. */
@Composable
internal fun FullTextView(
  full: FullText?,
  scheme: EditorScheme?,
  gutter: Dp = FULL_TEXT_GUTTER,
) =
  FullTextView(
    fullTextShown(full),
    when {
      full?.failed == true -> Islands.color("Debugger.Variables.errorMessageForeground")
      else -> scheme?.let { Color(it.foreground) } ?: Islands.text
    },
    scheme?.color("INDENT_GUIDE")?.takeIf { gutter == FULL_TEXT_GUTTER }?.let(::Color),
    gutter = gutter,
  )

/** [text] as an editor without line numbers draws it, wrapped, to select and copy from. */
@Composable
private fun FullTextView(
  text: String,
  color: Color,
  gutterLine: Color?,
  colours: List<AnnotatedString.Range<SpanStyle>> = emptyList(),
  gutter: Dp = FULL_TEXT_GUTTER,
) {
  // One text of a million characters would be laid out at once; only the pieces in sight are.
  val pieces =
    remember(text, colours) {
      val parts = text.lineRanges()
      if (colours.isEmpty()) parts.map { AnnotatedString(text.substring(it)) }
      else
        AnnotatedString(text, colours).let { whole ->
          parts.map { whole.subSequence(it.first, it.last + 1) }
        }
    }
  val style = editorTextStyle(color)
  SelectionContainer {
    LazyColumn(
      Modifier.fillMaxSize()
        .drawBehind {
          gutterLine?.let {
            drawRect(
              it,
              Offset((FULL_TEXT_GUTTER - 3.dp).toPx(), 0f),
              Size(1.dp.toPx(), size.height),
            )
          }
        }
        .padding(start = gutter),
    ) {
      items(pieces) { BasicText(it, style = style) }
    }
  }
}

/** Text in the editor's font, each line as high as an editor's, e.g. 22 for size 13. */
@Composable
internal fun editorTextStyle(color: Color) =
  TextStyle(
    color,
    editorFont.size.sp,
    fontFamily = LocalClientFonts.current.editor,
    lineHeight = EditorLineMetrics.of(editorFont.size, editorFont.lineSpacing).lineHeight.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
  )

/** The lines, a long one in pieces of [PIECE]; an empty line is an empty range. */
private fun String.lineRanges(): List<IntRange> = buildList {
  var start = 0
  while (true) {
    val end = indexOf('\n', start).let { if (it < 0) length else it }
    val shownEnd = if (end > start && this@lineRanges[end - 1] == '\r') end - 1 else end
    if (shownEnd == start) add(start until start)
    else
      for (piece in start until shownEnd step PIECE) add(piece until minOf(piece + PIECE, shownEnd))
    if (end == length) break
    start = end + 1
  }
}

private const val PIECE = 2_000

/** `DebuggerUIUtil.FORMATTED_TEXT_MAX_LENGTH`: a longer text has no colours. */
private const val MOST_COLOURED = 100_000

/** Between the click and the popup. */
private val GAP = 5.dp

private val LEAST_SIZE = DpSize(200.dp, 100.dp)

/** The strip an editor without line numbers keeps at the left, its line 3 before the text. */
internal val FULL_TEXT_GUTTER = 24.dp

/** An `EditorTextField` of several lines has no line, markers or folding there; not measured. */
internal val TEXT_FIELD_GUTTER = 3.dp

/** As `ScreenUtil.fitToScreenVertical`: left of [point] and [gap] below it, else above it. */
internal class BesidePoint(private val point: Offset, private val gap: Int) :
  PopupPositionProvider, RoomLimit {
  override fun mostHeight(anchorBounds: IntRect, windowSize: IntSize): Int {
    val y = anchorBounds.top + point.round().y
    return maxOf(y, windowSize.height - y) - gap
  }

  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val (x, y) = anchorBounds.topLeft + point.round()
    val below = y + gap
    val fits = below + popupContentSize.height <= windowSize.height
    return windowSize.keep(
      x - popupContentSize.width,
      if (fits) below else y - gap - popupContentSize.height,
      popupContentSize,
    )
  }
}
