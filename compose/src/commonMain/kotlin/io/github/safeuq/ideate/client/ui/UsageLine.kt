package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.TextChunk
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * The line of a found usage, for Find in Files and Search Everywhere's Text tab: [chunks] in the
 * colours the backend sent, the match (the bold chunk) not bold but, when [marked], on IntelliJ's
 * search match. On a [selected] row everything else has the selection's text colour
 * (`FindPopupPanel.UsageTableCellRenderer`, `TextSearchListAgnosticRenderer`).
 */
@Composable
internal fun UsageLineText(
  chunks: List<TextChunk>,
  selected: Boolean,
  marked: Boolean,
  modifier: Modifier = Modifier,
) {
  val label =
    remember(chunks, selected, marked, LafManager.currentTheme) {
      usageLine(chunks, selected, marked)
    }
  var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
  BasicText(
    label,
    style = LocalClientFonts.current.label(if (selected) selectedText else Islands.text),
    maxLines = 1,
    softWrap = false,
    onTextLayout = { laidOut = it },
    modifier =
      modifier.drawBehind {
        laidOut?.let { drawSearchMatches(it, label, Islands.int("List.rowHeight", 24).dp) }
      },
  )
}

private fun usageLine(
  chunks: List<TextChunk>,
  selected: Boolean,
  marked: Boolean,
): AnnotatedString = buildAnnotatedString {
  for (chunk in chunks) {
    // `getFontStyle() == Font.BOLD`: bold and italic is the code's own style.
    val match = chunk.bold && !chunk.italic
    val start = length
    withStyle(
      SpanStyle(
        color =
          when {
            match && marked -> Islands.searchMatchText
            selected -> Color.Unspecified
            else -> chunk.foreground?.color() ?: Color.Unspecified
          },
        fontWeight = if (chunk.bold && !match) FontWeight.Bold else null,
        fontStyle = if (chunk.italic) FontStyle.Italic else null,
      ),
    ) {
      append(chunk.text)
    }
    if (match && marked) addStringAnnotation(SEARCH_MATCH, "", start, length)
  }
}

/**
 * The file and the line's number behind a usage, e.g. `Main.java 12`; the file is paler when the
 * row above has the same one (`REPEATED_FILE_ATTRIBUTES`).
 */
@Composable
internal fun UsageFileText(
  file: String,
  line: String,
  repeated: Boolean,
  selected: Boolean,
  modifier: Modifier = Modifier,
) {
  val color = if (selected) selectedText else Islands.textSecondary
  BasicText(
    buildAnnotatedString {
      val pale = if (repeated && !selected) color.copy(alpha = 0.5f) else Color.Unspecified
      withStyle(SpanStyle(color = pale)) { append(file) }
      append(" $line")
    },
    style = LocalClientFonts.current.label(color),
    maxLines = 1,
    softWrap = false,
    modifier = modifier,
  )
}

private val selectedText
  get() = Islands.color("List.selectionForeground") { Islands.text }
