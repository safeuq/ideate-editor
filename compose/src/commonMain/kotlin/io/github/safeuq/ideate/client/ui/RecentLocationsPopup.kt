package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.lastActive
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.ShownPlace
import io.github.safeuq.ideate.client.session.SwitcherPopupState
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorFont
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlin.math.roundToInt

/**
 * IntelliJ's `RecentLocationsAction.showPopup` in the middle of the window: the places with the
 * code around them. Sizes and colours in docs/plans/recent-files.md.
 */
@Composable
internal fun RecentLocationsPopup(
  host: RecentLocationsHost,
  scheme: EditorScheme,
  iconPath: (path: String) -> String,
  isFingerPress: () -> Boolean,
) {
  if (!host.isOpen) return
  val stored = SwitcherPopupState.locationsSize
  val size = stored?.let { DpSize(it.width.dp, it.height.dp) } ?: LocationsLook.size
  val frame =
    PopupFrame(
      pinned = false,
      titleHeight = LocationsLook.titleHeight.withLargerText(),
      minimum = LocationsLook.minimum,
      size = size,
      movable = true,
      onResized = {
        SwitcherPopupState.locationsResized(
          SwitcherPopupState.Size(it.width.value.roundToInt(), it.height.value.roundToInt()),
        )
      },
    )
  AppPopup(CenteredInWindow, onDismissRequest = host::close, frame = frame) {
    RecentLocationsContent(
      host,
      scheme,
      iconPath,
      isFingerPress,
      if (LocalPopupHost.current.framesPopups) Modifier.fillMaxSize()
      else Modifier.padding(16.dp).size(LocationsLook.size),
    )
  }
}

@Composable
internal fun RecentLocationsContent(
  host: RecentLocationsHost,
  scheme: EditorScheme,
  iconPath: (path: String) -> String,
  isFingerPress: () -> Boolean,
  modifier: Modifier = Modifier.size(LocationsLook.size),
) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
  val search = remember { PopupSpeedSearch(focus::requestFocus) }
  val list = rememberLazyListState()
  val places = host.places
  val index = host.index
  LaunchedEffect(index, places) { list.show(index) }
  val now = remember(host.isLoaded) { System.currentTimeMillis() }
  Box(
    modifier
      .popupContainer(LocationsLook.radius)
      .clip(RoundedCornerShape(LocationsLook.radius))
      .onPreviewKeyEvent { event ->
        search.onKey(event, host.search, clear = { host.search("") }) ||
          host.onKey(event, page = (list.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1))
      }
      .focusRequester(focus)
      .focusable(),
  ) {
    Column(Modifier.fillMaxSize()) {
      LocationsHeader(host, places.size, search)
      Box(
        Modifier.fillMaxWidth().weight(1f).background(Color(scheme.background)).semantics {
          contentDescription = title(host.onlyEdited)
        },
      ) {
        if (places.isEmpty() && host.isLoaded)
          BasicText(
            IdeateBundle.message("recent.locations.empty"),
            Modifier.align(BiasAlignment(0f, -1f / 3)),
            style = LocalClientFonts.current.label(Islands.textSecondary),
          )
        LazyColumn(Modifier.fillMaxSize().padding(vertical = 4.dp), list) {
          itemsIndexed(places, key = { _, place -> place.id }) { row, place ->
            if (row > 0)
              Box(
                Modifier.fillMaxWidth()
                  .height(1.dp)
                  .background(
                    scheme.paint("METHOD_SEPARATORS_COLOR")
                      ?: Islands.color("Group.separatorColor"),
                  ),
              )
            Column(
              Modifier.fillMaxWidth()
                .pointerInput(place.id) {
                  detectTapGestures(
                    onPress = {
                      if (!tryAwaitRelease()) return@detectTapGestures
                      host.select(place)
                      // A finger has no double click.
                      if (isFingerPress()) host.navigate()
                    },
                    onDoubleTap = { host.navigate() },
                  )
                }
                .semantics { selected = row == index },
            ) {
              PlaceHead(host, place, iconPath(place.path), lastActive(place.time, now))
              PlaceCode(host, place, scheme, isSelected = row == index)
            }
          }
        }
      }
    }
    PopupSpeedSearchField(
      search,
      host.search,
      hasMatch = places.isNotEmpty(),
      onText = { if (!it.startsWith(' ')) host.search(it) },
      onEnter = host::navigate,
    )
  }
}

private fun title(onlyEdited: Boolean) =
  if (onlyEdited) IdeateBundle.message("recent.locations.edited")
  else IdeateBundle.message("recent.locations.title")

@Composable
private fun LocationsHeader(host: RecentLocationsHost, count: Int, search: PopupSpeedSearch) {
  val fonts = LocalClientFonts.current
  PopupTitleRow(
    search,
    PaddingValues(horizontal = 8.dp),
    Modifier.fillMaxWidth()
      .height(LocationsLook.titleHeight.withLargerText())
      .background(Islands.color("Popup.Header.activeBackground")),
    options = {
      CheckboxRow(
        IdeateBundle.message("switcher.only.edited"),
        host.onlyEdited,
        Modifier.focusProperties { canFocus = false },
      ) {
        host.toggleEdited()
      }
    },
    shortcut = {
      SwitcherHost.shortcutText(ClientSession.RECENT_LOCATIONS)?.let {
        BasicText(
          it,
          style = fonts.label(Islands.color("Component.infoForeground")),
          maxLines = 1,
        )
      }
    },
  ) {
    BasicText(
      buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(title(host.onlyEdited)) }
        if (host.isLoaded)
          withStyle(SpanStyle(Islands.color("Component.infoForeground"))) { append("  ($count)") }
      },
      style = fonts.label(),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PlaceHead(
  host: RecentLocationsHost,
  place: ShownPlace,
  iconPath: String,
  time: String,
) {
  val fonts = LocalClientFonts.current
  val grey = Islands.color("Component.infoForeground")
  Row(
    Modifier.fillMaxWidth()
      .height(LocationsLook.headHeight.withLargerText())
      .padding(start = 8.dp, top = 3.dp, end = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    LocalIcons.current.painter(iconPath)?.let { Image(it, null, Modifier.size(16.dp)) }
    Spacer(Modifier.width(6.dp))
    MatchedText(
      place.name,
      "",
      host::matchedRanges,
      fonts.label().copy(fontWeight = FontWeight.Bold, fontSize = (uiFontSize - 1).sp),
      false,
      Modifier.weight(1f),
    )
    BasicText(time, style = fonts.label(grey).copy(fontSize = (uiFontSize - 2).sp), maxLines = 1)
  }
}

@Composable
private fun PlaceCode(
  host: RecentLocationsHost,
  place: ShownPlace,
  scheme: EditorScheme,
  isSelected: Boolean,
) {
  val style = editorTextStyle(Color(scheme.foreground))
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val text = place.text
  val charWidth =
    remember(style, density) { measurer.measure("0".repeat(100), style).size.width / 100f }
  val rows =
    remember(text, style, density) {
      val lines = DocumentLines.of(text.text)
      lines.starts.indices.map { line ->
        val styled = styledLine(lines.text(line), lines.starts[line], text.highlights)
        measurer.measureRow(styled, style, charWidth, text.tabSize, density)
      }
    }
  val numbers =
    remember(text, style, density) {
      rows.indices.map { line ->
        val key =
          if (line == text.placeLine) "LINE_NUMBER_ON_CARET_ROW_COLOR" else "LINE_NUMBERS_COLOR"
        val number = (text.firstLine + line + 1).toString()
        measurer.measure(
          number,
          style.copy(
            color = scheme.paint(key) ?: style.color,
            fontSize = lineNumberFontSize(editorFont).sp,
          ),
        )
      }
    }
  val matches = remember(text, host.search) { host.matchedRanges(text.text) }
  val matchColor = scheme.paint("SELECTION_BACKGROUND") ?: Islands.selectionBackground
  val lineHeight = with(density) { style.lineHeight.toDp() }
  Box(
    Modifier.fillMaxWidth()
      .background(
        if (isSelected) scheme.paint("RECENT_LOCATIONS_SELECTION") ?: Color.Transparent
        else Color.Transparent,
      )
      .semantics { contentDescription = text.text }
      .height(lineHeight * rows.size + LocationsLook.codeBottom)
      .clip(RoundedCornerShape(0.dp))
      .drawBehind {
        val height = lineHeight.toPx()
        val numbersRight = LocationsLook.codeLeft.toPx() + numbers.maxOf { it.size.width }
        val left = numbersRight + LocationsLook.numberGap.toPx()
        var start = 0
        for ((line, row) in rows.withIndex()) {
          val top = line * height
          val number = numbers[line]
          drawText(
            number,
            topLeft =
              Offset(
                numbersRight - number.size.width,
                top + row.firstBaseline - number.firstBaseline,
              ),
          )
          val length = row.layoutInput.text.length
          for (match in matches) {
            val from = maxOf(match.first - start, 0)
            val to = minOf(match.last + 1 - start, length)
            if (from >= to) continue
            val matchLeft = row.getHorizontalPosition(from, true)
            drawRect(
              matchColor,
              Offset(left + matchLeft, top),
              Size(row.getHorizontalPosition(to, true) - matchLeft, height),
            )
          }
          drawText(row, topLeft = Offset(left, top))
          start += length + 1
        }
      },
  )
}

private fun EditorScheme.paint(key: String): Color? = color(key)?.let { Color(it) }

private object LocationsLook {
  val size = DpSize(700.dp, 530.dp)
  val minimum = DpSize(600.dp, 450.dp)
  val titleHeight = 29.dp
  val headHeight = 33.dp
  val codeLeft = 4.dp
  val codeBottom = 6.dp
  val numberGap = 12.dp
  val radius = 8.dp
}
