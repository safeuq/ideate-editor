package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.session.ParameterInfoState
import io.github.safeuq.ideate.client.session.SignatureRow
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.isDockingWindow
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.component.tooltipBox
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editor

/**
 * IntelliJ's Parameter Info hint (`ParameterInfoComponent`): one row per signature in the editor
 * font, rows 2/10 dp padded with a 1 dp line under each but the last, the current parameter bold,
 * the matched overload on a rounded `currentOverloadBackground` (3 dp in from top and bottom). Long
 * signatures wrap at the window's width, as on a 393 dp phone.
 */
@Composable
internal fun ParameterInfoPopup(info: ParameterInfoState) {
  Column(
    Modifier.width(IntrinsicSize.Max)
      .tooltipBox(Islands.parameterInfoBackground, Islands.parameterInfoBorder)
      .verticalScroll(rememberScrollState()),
  ) {
    info.rows.forEachIndexed { index, row ->
      val last = index == info.rows.lastIndex
      val separator = Islands.parameterInfoSeparator
      val overload = Islands.parameterInfoCurrentOverload
      val highlighted = index == info.matched && info.rows.size > 1
      Box(
        Modifier.fillMaxWidth()
          .drawBehind {
            if (highlighted) {
              val inset = 3.dp.toPx()
              drawRoundRect(
                overload,
                Offset(0f, inset),
                Size(size.width, size.height - 2 * inset),
                CornerRadius(4.dp.toPx()),
              )
            }
            if (!last) {
              val line = 1.dp.toPx()
              drawRect(separator, Offset(0f, size.height - line), Size(size.width, line))
            }
          }
          .padding(horizontal = 10.dp, vertical = 2.dp),
      ) {
        BasicText(signatureText(row), style = LocalClientFonts.current.editor(rowColor(row)))
      }
    }
  }
}

@Composable
private fun rowColor(row: SignatureRow) =
  if (row.disabled) Islands.parameterInfoDisabled else Islands.parameterInfoForeground

@Composable
private fun signatureText(row: SignatureRow): AnnotatedString {
  val current =
    SpanStyle(color = Islands.parameterInfoCurrentParameter, fontWeight = FontWeight.Bold)
  return buildAnnotatedString {
    append(row.text)
    if (row.deprecated)
      addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), 0, row.text.length)
    row.bold?.let { bold ->
      if (!row.disabled) addStyle(current, bold.first, bold.last + 1)
    }
  }
}

/**
 * The hint's place at the line whose top left is [line]: over it if it fits, else under it. While
 * the completion [list] is open it goes beside that ([BesideList]).
 */
@Composable
internal fun parameterInfoPlace(
  line: IntOffset,
  lineHeight: Int,
  window: IntRange,
  list: LookupPlace?,
): PopupPositionProvider {
  if (list == null) return PopupPlacement(line, lineHeight, above = true, window = window)
  return with(LocalDensity.current) {
    BesideList(
      line,
      lineHeight,
      window,
      // On a small screen the list fills what is under the line.
      list.bounds?.first?.takeUnless { isDockingWindow() },
      list.isAbove,
      roomUnder = 50.dp.roundToPx(),
      roomAbove = 70.dp.roundToPx(),
      gap = 10.dp.roundToPx(),
    )
  }
}

/**
 * `ParameterInfoController.chooseBestHintPosition` with an open [list]: on the line's other side if
 * the [window] leaves some room there, else on the far side of the list, or over the line if that
 * doesn't fit the screen.
 */
internal class BesideList(
  private val line: IntOffset,
  private val lineHeight: Int,
  /** The window's top and bottom, px from the parent's top. */
  private val window: IntRange,
  /** The list's bounds; null when nothing fits under it. */
  private val list: IntRect?,
  private val isListAbove: Boolean,
  private val roomUnder: Int,
  private val roomAbove: Int,
  private val gap: Int,
) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val height = popupContentSize.height
    val over = anchorBounds.topLeft + line - IntOffset(0, height)
    val under = anchorBounds.topLeft + line + IntOffset(0, lineHeight)
    val place =
      if (list != null && isListAbove) {
        val fits =
          under.y + height + roomUnder < anchorBounds.top + window.last &&
            !list.overlaps(IntRect(under, popupContentSize))
        if (fits) under else IntOffset(list.left, list.top - gap - height)
      } else {
        val fits = over.y - roomAbove >= anchorBounds.top + window.first
        val underList = list?.let { IntOffset(it.left, it.bottom + gap) }
        if (fits || underList == null || underList.y + height > windowSize.height) over
        else underList
      }
    return windowSize.keep(place.x, place.y, popupContentSize)
  }
}
