package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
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
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorFont
import kotlinx.coroutines.flow.Flow

/**
 * The whole text of a value, behind its "View" link (`VisualizedTextPopupUtil.showValuePopup`), in
 * an editor's look: half of the window's width and height, its right edge at the click, [at] in the
 * layout this is called in; on a phone the whole width.
 *
 * shortcut: always the plain text, without the tabs JetBrains Client has for JSON, XML and HTML,
 * and the size can't be changed; when users ask for them.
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
  AppPopup(BesidePoint(at, with(density) { 5.dp.roundToPx() }), onDismissRequest = close) {
    Box(
      Modifier.size(if (phone) window.width else window.width / 2, window.height / 2)
        .background(scheme?.let { Color(it.background) } ?: Islands.popupBackground)
        .border(1.dp, Islands.popupBorder)
        .padding(1.dp),
    ) {
      FullTextView(shown, scheme)
    }
  }
}

/** What stands for [full], also while it is null. */
internal fun fullTextShown(full: FullText?) =
  when {
    full == null -> IdeateBundle.message("debug.evaluating")
    full.failed -> IdeateBundle.message("debug.error.occurred", full.text)
    else -> full.text
  }

@Composable
internal fun FullTextView(full: FullText?, scheme: EditorScheme?) =
  FullTextView(
    fullTextShown(full),
    when {
      full?.failed == true -> Islands.color("Debugger.Variables.errorMessageForeground")
      else -> scheme?.let { Color(it.foreground) } ?: Islands.text
    },
    scheme?.color("INDENT_GUIDE")?.let(::Color),
  )

/** [text] as an editor without line numbers draws it, wrapped, to select and copy from. */
@Composable
private fun FullTextView(text: String, color: Color, gutterLine: Color?) {
  // One text of a million characters would be laid out at once; only the pieces in sight are.
  val pieces = remember(text) { text.lines().flatMap { it.chunked(PIECE).ifEmpty { listOf("") } } }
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
        .padding(start = FULL_TEXT_GUTTER),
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

private const val PIECE = 2_000

/** The strip an editor without line numbers keeps at the left, its line 3 before the text. */
internal val FULL_TEXT_GUTTER = 24.dp

/** As `ScreenUtil.fitToScreenVertical`: left of [point] and [gap] below it, else above it. */
internal class BesidePoint(private val point: Offset, private val gap: Int) :
  PopupPositionProvider {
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
