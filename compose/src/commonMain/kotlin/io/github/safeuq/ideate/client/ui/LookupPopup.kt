package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.session.matchedIndices
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editor
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.medium

/**
 * IntelliJ's completion popup: rows of icon, item text with the typed letters in blue, grey tail,
 * grey type on the right; grouped items ("Commands") under a header; a tip in the footer. Colours
 * from ManyIslandsDark.theme.json (`Popup.*`, `CompletionPopup.*`), sizes measured on the real
 * client (docs/intellij-look.md, "Completion popup").
 */
@Composable
internal fun LookupPopup(lookup: Lookup, onChoose: (String) -> Unit) {
  val fonts = LocalClientFonts.current
  val icons = LocalIcons.current
  val density = LocalDensity.current
  val measurer = rememberTextMeasurer()
  val itemStyle = fonts.editor(Lookups.foreground)
  val footerStyle = fonts.medium(Lookups.secondary)
  val headerStyle = fonts.label(Lookups.secondary).copy(fontWeight = FontWeight.SemiBold)

  // Docked, the first entry is at the bottom, nearest to the thumb (D100).
  val isInverted = LocalDock.current != null
  // One entry per row; a group's first item gets a separator and the group's header before it.
  // Upside down the separator is still before it, and the header comes after the group's last item.
  val entries =
    remember(lookup.items, isInverted) {
      buildList {
        lookup.items.forEachIndexed { index, item ->
          val group = item.group
          if (group != null && group != lookup.items.getOrNull(index - 1)?.group) {
            add(if (isInverted) Entry.Separator else Entry.Header(group))
          }
          add(Entry.Item(index, item))
          if (isInverted && group != null && group != lookup.items.getOrNull(index + 1)?.group)
            add(Entry.Header(group))
        }
      }
    }
  val width =
    remember(lookup.items, lookup.advertisement, itemStyle, measurer) {
      with(density) {
        val rows =
          lookup.items
            .maxOf { item ->
              measurer.measure(item.itemText + item.tail, itemStyle).size.width +
                measurer.measure(item.typeText, itemStyle).size.width
            }
            .toDp() + Lookups.textInset + Lookups.typeGap + Lookups.rightPadding
        val footer =
          lookup.advertisement?.let {
            measurer.measure(it, footerStyle).size.width.toDp() +
              Lookups.footerInset +
              Lookups.footerRightInset
          } ?: 0.dp
        maxOf(rows, footer).coerceIn(Lookups.minWidth, Lookups.maxWidth)
      }
    }
  val listState = rememberLazyListState()
  LaunchedEffect(lookup.selected, entries) {
    val target = entries.indexOfFirst { it is Entry.Item && it.index == lookup.selected }
    val visible = listState.layoutInfo.visibleItemsInfo
    if (
      target >= 0 &&
        visible.isNotEmpty() &&
        (target < visible.first().index || target > visible.last().index)
    ) {
      listState.scrollToItem(
        if (target < visible.first().index) target
        else (target - visible.size + 2).coerceAtLeast(0),
      )
    }
  }
  Column(
    (if (isInverted) Modifier.fillMaxWidth() else Modifier.width(width))
      .popupContainer(Lookups.radius)
      .padding(top = Lookups.verticalPadding),
  ) {
    LazyColumn(
      state = listState,
      reverseLayout = isInverted,
      modifier =
        // Docked, a small screen can have less room than all rows need.
        (if (isInverted) Modifier.weight(1f, fill = false) else Modifier)
          .fillMaxWidth()
          .heightIn(max = Lookups.rowHeight * Lookups.maxRows),
    ) {
      items(entries.size) { position ->
        when (val entry = entries[position]) {
          is Entry.Separator -> GroupSeparator()
          is Entry.Header ->
            Column {
              if (!isInverted) GroupSeparator()
              GroupHeader(entry.name, headerStyle)
            }
          is Entry.Item ->
            LookupRow(
              entry.item,
              lookup.prefix,
              entry.index == lookup.selected,
              lookup.focused,
              itemStyle,
              icons,
              onChoose,
            )
        }
      }
    }
    if (lookup.advertisement != null) {
      BasicText(
        lookup.advertisement,
        style = footerStyle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
          Modifier.padding(
            start = Lookups.footerInset,
            end = Lookups.footerRightInset,
            top = Lookups.footerVerticalPadding,
            bottom = Lookups.footerVerticalPadding,
          ),
      )
    } else {
      Spacer(Modifier.height(Lookups.verticalPadding))
    }
  }
}

private sealed interface Entry {
  data object Separator : Entry

  class Header(val name: String) : Entry

  class Item(val index: Int, val item: LookupItem) : Entry
}

@Composable
private fun GroupSeparator() =
  Box(
    Modifier.fillMaxWidth()
      .padding(horizontal = Lookups.separatorInset)
      .padding(top = Lookups.separatorGap)
      .height(1.dp)
      .background(Lookups.border),
  )

@Composable
private fun GroupHeader(name: String, style: TextStyle) =
  Box(
    Modifier.fillMaxWidth().height(Lookups.rowHeight).padding(start = Lookups.footerInset),
    contentAlignment = Alignment.CenterStart,
  ) {
    BasicText(name, style = style, maxLines = 1)
  }

@Composable
private fun LookupRow(
  item: LookupItem,
  prefix: String,
  selected: Boolean,
  focused: Boolean,
  style: TextStyle,
  icons: IconProvider,
  onChoose: (String) -> Unit,
) {
  val name = remember(item, prefix) { nameText(item, prefix) }
  val selection =
    when {
      !selected -> Color.Transparent
      focused -> Lookups.selection
      else -> Lookups.selectionUnfocused
    }
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .height(Lookups.rowHeight)
        .padding(horizontal = Lookups.selectionInset)
        .background(selection, RoundedCornerShape(Lookups.selectionRadius))
        // The keys stay in the editor.
        .focusProperties { canFocus = false }
        .clickable { onChoose(item.id) }
        .padding(
          start = Lookups.iconLeft - Lookups.selectionInset,
          end = Lookups.rightPadding - Lookups.selectionInset,
        ),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(Lookups.iconSize)) {
      item.iconPath?.let(icons::painter)?.let {
        Image(it, contentDescription = null, modifier = Modifier.size(Lookups.iconSize))
      }
    }
    Spacer(Modifier.width(Lookups.iconGap))
    // As LookupCellRenderer: the name takes its width first, then the type; the tail gets the rest.
    val secondary = style.copy(color = Lookups.secondary)
    BasicText(name, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    BasicText(
      item.tail,
      style = secondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (item.typeText.isNotEmpty()) {
      Spacer(Modifier.width(Lookups.typeGap))
      BasicText(item.typeText, style = secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

private fun nameText(item: LookupItem, prefix: String): AnnotatedString {
  val matched = matchedIndices(prefix, item.itemText).orEmpty()
  return buildAnnotatedString {
    val base =
      SpanStyle(
        fontWeight = if (item.bold) FontWeight.Bold else null,
        textDecoration = if (item.strikeout) TextDecoration.LineThrough else null,
      )
    item.itemText.forEachIndexed { index, character ->
      withStyle(if (index in matched) base.merge(SpanStyle(color = Lookups.match)) else base) {
        append(character)
      }
    }
  }
}

/**
 * From the popup's left edge to where the editor puts the typed prefix. The real popup's item text
 * starts 32 dp in and sits 6.5 dp right of the prefix in the editor (measured, 2026-11-15).
 */
internal val LOOKUP_PREFIX_INSET
  get() = Lookups.textInset - 6.5.dp

/** Popup metrics (measured on JetBrains Client 263.7307.200, Islands Dark) and colours. */
private object Lookups {
  val border
    get() = Islands.popupBorder // the group separator, as the popup's border

  val foreground
    get() = Islands.color("CompletionPopup.foreground") // editor-text

  val match
    get() = Islands.color("CompletionPopup.matchForeground")

  val selection
    get() = Islands.selectionBackground // after the user moved the selection

  val selectionUnfocused
    get() = Islands.selectionInactiveBackground // autopopup, no arrow key yet

  val secondary
    get() = Islands.textSecondary // tail, type, group header, footer

  val rowHeight
    get() = Islands.int("List.rowHeight", 24).dp // JBUI.CurrentTheme.List.rowHeight()

  val maxRows = 11
  val radius = 6.dp // arc 12
  val verticalPadding = 2.dp // border to first row
  val selectionInset = 3.dp // border to selection band, both sides
  val selectionRadius = 4.dp
  val iconLeft = 11.dp // border to icon
  val iconSize = 16.dp
  val iconGap = 5.dp
  val textInset = iconLeft + iconSize + iconGap // 32: border to item text
  val rightPadding = 17.dp // type text to border
  val typeGap = 24.dp
  val separatorGap = 4.dp
  val separatorInset = 11.dp
  // CompletionPopup.Advertiser.borderInsets 6,12,6,12 (compact 2,12,2,8): top, left, bottom, right.
  val footerInset = 12.dp

  val footerRightInset
    get() = Islands.insets("CompletionPopup.Advertiser.borderInsets", listOf(6, 12, 6, 12))[3].dp

  val footerVerticalPadding
    get() = Islands.insets("CompletionPopup.Advertiser.borderInsets", listOf(6, 12, 6, 12))[0].dp

  val minWidth = 160.dp
  val maxWidth = 640.dp
}
