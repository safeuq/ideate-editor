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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ParameterInfoState
import io.github.safeuq.ideate.client.session.SignatureRow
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
