package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intellij.psi.codeStyle.MinusculeMatcher
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.session.UsageRow
import io.github.safeuq.ideate.client.session.UsagesPopup
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editor
import io.github.safeuq.ideate.client.ui.theme.medium
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/**
 * IntelliJ's Show Usages popup: the target and the usage count on top, a row per usage (line
 * number, the line with the usage in bold, file name), the scope below. A click or Enter goes to
 * the usage; typing goes to the next row with the text (`ShowUsagesTable.MySpeedSearch`).
 */
@Composable
internal fun UsagesPopupView(popup: UsagesPopup, search: TreeSpeedSearch, actions: EditorActions) {
  val fonts = LocalClientFonts.current
  val textStyle = fonts.editor(Usages.foreground)
  val secondaryStyle = fonts.editor(Usages.secondary)
  val headerStyle = fonts.medium(Usages.foreground)
  val listState = rememberLazyListState()
  LaunchedEffect(popup.selected) {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (visible.isNotEmpty() && popup.selected !in visible.first().index..visible.last().index) {
      listState.scrollToItem(popup.selected)
    }
  }
  // Right below its line on a small screen (D100).
  val isFullWidth = LocalDock.current != null
  val nodes = remember(popup.rows) { popup.rows.mapIndexed(::searchedNode) }
  SideEffect {
    search.rows = nodes
    search.selectedId = popup.selected
    search.select = { actions.selectUsage(it.id) }
  }
  DisposableEffect(search) { onDispose(search::close) }
  val matcher = remember(search.text) { search.matcher() }
  Column(
    (if (isFullWidth) Modifier.fillMaxWidth() else Modifier.width(Usages.width)).popupContainer(
      Usages.radius,
    ),
  ) {
    Row(
      Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicText(
        popup.title,
        style = headerStyle.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.width(12.dp))
      BasicText(
        when {
          !popup.complete -> "${popup.rows.size} usages, searching…"
          popup.rows.size == 1 -> "1 usage"
          else -> "${popup.rows.size} usages"
        },
        style = headerStyle.copy(color = Usages.secondary),
        maxLines = 1,
      )
    }
    if (popup.complete && popup.rows.isEmpty()) {
      BasicText(
        IdeateBundle.message("usages.none.found", popup.scope),
        style = fonts.uiWrappedText(uiFontSize - 1, color = Usages.secondary),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      )
    }
    Box(if (isFullWidth) Modifier.weight(1f, fill = false) else Modifier) {
      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().heightIn(max = Usages.rowHeight * Usages.maxRows),
      ) {
        items(popup.rows.size) { position ->
          UsageRowView(
            popup.rows[position],
            position == popup.selected,
            matcher,
            textStyle,
            secondaryStyle,
            actions.chooseUsage,
          )
        }
      }
      TreeSpeedSearchField(
        search,
        hasMatch =
          remember(nodes, matcher) { matcher == null || nodes.any { search.matches(it, matcher) } },
        onEnter = {},
      )
    }
    BasicText(
      popup.scope,
      style = headerStyle.copy(color = Usages.secondary),
      maxLines = 1,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
    )
  }
}

/** `MySpeedSearch.getElementText`: the file's name and the line, without its number. */
private fun searchedNode(position: Int, row: UsageRow) =
  TreeNode(
    position,
    null,
    listOf(TextFragment(row.fileName, 0, null), TextFragment(row.text, 0, null)),
    emptyList(),
    hasChildren = false,
    isDirectory = false,
    path = null,
    position,
  )

@Composable
private fun UsageRowView(
  row: UsageRow,
  selected: Boolean,
  matcher: MinusculeMatcher?,
  textStyle: TextStyle,
  secondaryStyle: TextStyle,
  onChoose: (Int) -> Unit,
) {
  Row(
    Modifier.fillMaxWidth()
      .height(Usages.rowHeight)
      .padding(horizontal = 3.dp)
      .background(
        if (selected) Islands.selectionBackground else Color.Transparent,
        RoundedCornerShape(4.dp),
      )
      .clickable { onChoose(row.index) }
      .padding(horizontal = 9.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicText(
      if (row.line > 0) "${row.line}" else "",
      style = secondaryStyle.copy(textAlign = TextAlign.End),
      modifier = Modifier.width(32.dp),
    )
    Spacer(Modifier.width(10.dp))
    MarkedText(row.text, matcher, textStyle, Modifier.weight(1f), row.matchStart until row.matchEnd)
    Spacer(Modifier.width(16.dp))
    MarkedText(row.fileName, matcher, secondaryStyle)
  }
}

/** [text] with [bold] in bold and what was typed marked (`SpeedSearchUtil`). */
@Composable
private fun MarkedText(
  text: String,
  matcher: MinusculeMatcher?,
  style: TextStyle,
  modifier: Modifier = Modifier,
  bold: IntRange = IntRange.EMPTY,
) {
  val label = buildAnnotatedString {
    append(text)
    if (!bold.isEmpty())
      addStyle(SpanStyle(fontWeight = FontWeight.Bold), bold.first, bold.last + 1)
    for (found in matcher?.match(text).orEmpty()) {
      addStyle(SpanStyle(Islands.searchMatchText), found.startOffset, found.endOffset)
      addStringAnnotation(SEARCH_MATCH, "", found.startOffset, found.endOffset)
    }
  }
  var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
  BasicText(
    label,
    style = style,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    onTextLayout = { laidOut = it },
    modifier =
      modifier.drawBehind {
        laidOut?.let { drawSearchMatches(it, label, Usages.rowHeight) }
      },
  )
}

private object Usages {
  val foreground
    get() = Islands.color("CompletionPopup.foreground")

  val secondary
    get() = Islands.textSecondary

  /**
   * `ShowUsagesTable.getRowHeight`: `List.rowHeight` + `Popup.Selection.innerInsets` 0 top/bottom.
   */
  val rowHeight
    get() = Islands.int("List.rowHeight", 24).dp

  val maxRows = 15
  val radius = 6.dp
  val width = 600.dp
}
