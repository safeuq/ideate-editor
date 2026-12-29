package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.RecentFile
import io.github.safeuq.ideate.client.session.RecentFileLists
import io.github.safeuq.ideate.client.session.SwitcherPopupState
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * IntelliJ's `Switcher.SwitcherPanel` in the middle of the window: Recent Files or the Switcher.
 * Only one that stays open can be moved and resized. Sizes in docs/plans/recent-files.md.
 */
@Composable
internal fun SwitcherPopup(host: SwitcherHost, lists: RecentFileLists) {
  val model = host.model ?: return
  LaunchedEffect(model, lists) { model.onLists(lists) }
  val size = preferredSize(model)
  val stored = SwitcherPopupState.size
  val frame =
    if (!model.isPinned) null
    else
      PopupFrame(
        pinned = false,
        titleHeight = SwitcherLook.titleHeight.withLargerText(),
        minimum = SwitcherLook.minimum,
        size = stored?.let { DpSize(it.width.dp, it.height.dp) } ?: size,
        movable = true,
        onResized = {
          SwitcherPopupState.resized(
            SwitcherPopupState.Size(it.width.value.roundToInt(), it.height.value.roundToInt()),
          )
        },
      )
  AppPopup(CenteredInWindow, onDismissRequest = host::close, frame = frame) {
    // The desktop's frame gives the size; without one it's the preferred, less in a small window.
    val isFramed = frame != null && LocalPopupHost.current.framesPopups
    SwitcherContent(
      host,
      model,
      when {
        isFramed -> Modifier.fillMaxSize()
        LocalPopupHost.current.framesPopups -> Modifier.size(size)
        else -> Modifier.padding(16.dp).size(size)
      },
    )
  }
}

/** The lists' own size when the popup opens, at least `JBUI.DialogSizes.medium()`. */
@Composable
private fun preferredSize(model: SwitcherModel): DpSize {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val style = LocalClientFonts.current.label()
  val row = SwitcherLook.rowHeight.withLargerText()
  val title = SwitcherLook.titleHeight.withLargerText()
  val path = SwitcherLook.pathHeight.withLargerText()
  return remember(model, density, style) {
    val widest =
      model.files.maxOfOrNull { file ->
        measurer.measure("${file.name} ${file.pathText}", style, maxLines = 1).size.width
      } ?: 0
    val files = with(density) { widest.toDp() } + 45.dp
    val rows = maxOf(model.files.size, model.windows.size)
    DpSize(
      maxOf(SwitcherLook.size.width, SwitcherLook.windowsWidth(model) + files),
      maxOf(SwitcherLook.size.height, title + row * rows + 5.dp + path),
    )
  }
}

@Composable
internal fun SwitcherContent(
  host: SwitcherHost,
  model: SwitcherModel,
  modifier: Modifier = Modifier.size(SwitcherLook.size),
) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(model) { runCatching { focus.requestFocus() } }
  val search = remember(model) { PopupSpeedSearch(focus::requestFocus) }
  val filesState = rememberLazyListState()
  val windowsState = rememberLazyListState()
  val selectedState = if (model.isInFiles) filesState else windowsState
  LaunchedEffect(model.index, model.isInFiles) { selectedState.show(model.index) }
  val files = model.files
  val windows = model.windows
  Box(
    modifier
      .popupContainer(SwitcherLook.radius)
      .clip(RoundedCornerShape(SwitcherLook.radius))
      .onPreviewKeyEvent { event ->
        search.onKey(event, model.search, clear = { model.search("") }) ||
          host.onKey(
            event,
            page = (selectedState.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1),
          )
      }
      .focusRequester(focus)
      .focusable(),
  ) {
    Column(Modifier.fillMaxSize()) {
      Header(model, search)
      Row(Modifier.fillMaxWidth().weight(1f)) {
        SwitcherList(
          windows,
          IdeateBundle.message("switcher.tool.windows"),
          windowsState,
          emptyText =
            if (model.search.isNotEmpty() && files.isEmpty()) ""
            else IdeateBundle.message("switcher.tool.windows.empty"),
          Modifier.width(SwitcherLook.windowsWidth(model)),
        ) { index, window ->
          if (window.isRecentLocations)
            Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
          WindowRow(
            model,
            window,
            isSelected = !model.isInFiles && index == model.index,
          ) {
            model.select(inFiles = false, index)
            host.navigate()
          }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Islands.color("Popup.separatorColor")))
        SwitcherList(
          files,
          IdeateBundle.message("switcher.files"),
          filesState,
          emptyText =
            if (model.search.isNotEmpty() && windows.isEmpty())
              IdeateBundle.message("switcher.search.in.project")
            else IdeateBundle.message("switcher.files.empty"),
          Modifier.weight(1f),
        ) { index, file ->
          FileRow(model, file, isSelected = model.isInFiles && index == model.index) { inRightSplit
            ->
            model.select(inFiles = true, index)
            host.navigate(inRightSplit)
          }
        }
      }
      PathLine(model)
    }
    PopupSpeedSearchField(
      search,
      model.search,
      hasMatch = files.isNotEmpty() || windows.isNotEmpty(),
      onText = { if (startsSearch(it)) model.search(it) },
      onEnter = { host.navigate() },
    )
  }
}

internal suspend fun LazyListState.show(index: Int) {
  if (index < 0) return
  // A list that opens: only its first layout tells whether the row is in sight already.
  val rows = snapshotFlow { layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }
  val row = rows.firstOrNull { it.index == index }
  val isWhole =
    row != null && row.offset >= 0 && row.offset + row.size <= layoutInfo.viewportEndOffset
  if (isWhole) return
  if (index <= rows.first().index) scrollToItem(index)
  else {
    val height = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
    scrollToItem(index, rows.first().size - height)
  }
}

@Composable
private fun Header(model: SwitcherModel, search: PopupSpeedSearch) {
  val fonts = LocalClientFonts.current
  Column(
    Modifier.fillMaxWidth()
      .height(SwitcherLook.titleHeight.withLargerText())
      .background(Islands.color("ComplexPopup.Header.background")),
  ) {
    PopupTitleRow(
      search,
      PaddingValues(start = 20.dp, end = 15.dp),
      Modifier.fillMaxWidth().weight(1f),
      hasSearch = model.isRecentFiles,
      options = {
        if (model.isRecentFiles)
          CheckboxRow(
            IdeateBundle.message("switcher.only.edited"),
            model.onlyEdited,
            Modifier.focusProperties { canFocus = false },
          ) {
            model.toggleEdited()
          }
      },
      shortcut = {
        SwitcherHost.shortcutText("SwitcherRecentEditedChangedToggleCheckBox")
          ?.takeIf { model.isRecentFiles }
          ?.let { BasicText(it, style = fonts.label(Islands.textSecondary), maxLines = 1) }
      },
    ) {
      BasicText(
        if (model.isRecentFiles) IdeateBundle.message("switcher.recent.files")
        else IdeateBundle.message("switcher.title"),
        style = fonts.label().copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))
  }
}

@Composable
private fun <T> SwitcherList(
  rows: List<T>,
  name: String,
  state: LazyListState,
  emptyText: String,
  modifier: Modifier,
  row: @Composable (index: Int, item: T) -> Unit,
) =
  Box(modifier.fillMaxHeight().semantics { contentDescription = name }) {
    if (rows.isEmpty())
      BasicText(
        emptyText,
        Modifier.align(BiasAlignment(0f, -1f / 3)).padding(horizontal = 10.dp),
        style = LocalClientFonts.current.label(Islands.textSecondary),
      )
    LazyColumn(Modifier.fillMaxSize().padding(top = 5.dp), state) {
      itemsIndexed(rows) { index, item -> row(index, item) }
    }
  }

@Composable
private fun WindowRow(
  model: SwitcherModel,
  row: SwitcherWindow,
  isSelected: Boolean,
  onClick: () -> Unit,
) =
  SwitcherRow(isSelected, background = null, onClick) {
    val style = LocalClientFonts.current.label()
    if (!model.isRecentFiles)
      BasicText(
        row.mnemonic.orEmpty(),
        Modifier.padding(end = 4.dp).width(12.dp.withLargerText()),
        style =
          style.copy(
            color = if (isSelected) Islands.text else Islands.color("Component.infoForeground"),
          ),
        maxLines = 1,
      )
    if (!row.isRecentLocations) RowIcon(row.window.icon)
    MatchedText(row.window.title, "", model::matchedRanges, style, false, Modifier.weight(1f))
    row.shortcut?.let {
      BasicText(it, Modifier.padding(start = 4.dp), style.copy(Islands.textSecondary), maxLines = 1)
    }
  }

@Composable
private fun FileRow(
  model: SwitcherModel,
  file: RecentFile,
  isSelected: Boolean,
  open: (inRightSplit: Boolean) -> Unit,
) =
  SwitcherRow(
    isSelected,
    file.background?.color(),
    onClick = { open(false) },
    Modifier.opensInRightSplit(clicks = 1) { open(true) },
    end = { isHovered ->
      if (isSelected || isHovered) RightSplitButton(isSelected, isHovered) { open(true) }
    },
  ) {
    RowIcon(file.iconPath)
    val foreground = file.foreground?.takeIf { !isSelected }?.color() ?: Islands.text
    MatchedText(
      file.name,
      file.pathText,
      model::matchedRanges,
      LocalClientFonts.current.label(foreground),
      file.hasProblems,
      Modifier.weight(1f),
    )
  }

@Composable
private fun SwitcherRow(
  isSelected: Boolean,
  background: Color?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  /** Over the row's right end. */
  end: @Composable (isHovered: Boolean) -> Unit = {},
  content: @Composable RowScope.() -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val isHovered by interaction.collectIsHoveredAsState()
  Box(
    modifier
      .fillMaxWidth()
      .height(SwitcherLook.rowHeight.withLargerText())
      .background(
        when {
          isSelected -> Islands.selectionBackground
          isHovered -> Islands.color("List.hoverBackground")
          else -> background ?: Color.Transparent
        },
      )
      .hoverable(interaction)
      .focusProperties { canFocus = false }
      .clickable(interaction, indication = null, onClick = onClick)
      .semantics { selected = isSelected },
    contentAlignment = Alignment.CenterEnd,
  ) {
    Row(
      Modifier.fillMaxSize().padding(horizontal = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      content = content,
    )
    end(isHovered)
  }
}

/**
 * `JBListWithOpenInRightSplit.paint`: the split icon at the right end of the selected row and of
 * the one under the mouse, half transparent there until the mouse is on the icon.
 */
@Composable
private fun RightSplitButton(isSelected: Boolean, isRowHovered: Boolean, open: () -> Unit) {
  val icon = SPLIT_ICON
  val icons = LocalIcons.current
  val painter = if (isSelected) icons.darkPainter(icon) else icons.painter(icon)
  val interaction = remember { MutableInteractionSource() }
  val isHovered by interaction.collectIsHoveredAsState()
  val title = IdeateBundle.message("editor.open.in.right.split")
  HelpTooltip(
    title,
    TooltipAlignment.BOTTOM,
    shortcut = SwitcherHost.shortcutText(OPEN_IN_RIGHT_SPLIT),
    delayMillis = 1200,
  ) {
    Box(
      Modifier.size(22.dp)
        .hoverable(interaction)
        .focusProperties { canFocus = false }
        .clickable(interaction, indication = null, onClick = open)
        .semantics { contentDescription = title },
      contentAlignment = Alignment.Center,
    ) {
      val alpha = if (isSelected || isHovered || !isRowHovered) 1f else 0.5f
      painter?.let { Image(it, null, Modifier.size(16.dp), alpha = alpha) }
    }
  }
}

/** Kept free without an icon too, so that the names stay in line. */
@Composable
private fun RowIcon(path: String?) {
  Box(Modifier.size(16.dp)) {
    path?.let { LocalIcons.current.painter(it) }?.let { Image(it, null, Modifier.size(16.dp)) }
  }
  Spacer(Modifier.width(4.dp))
}

/** `renderMainText` and the grey [path] after it, with what was typed marked in both. */
@Composable
internal fun MatchedText(
  name: String,
  path: String,
  matchedRanges: (String) -> List<IntRange>,
  style: TextStyle,
  hasProblems: Boolean,
  modifier: Modifier,
) {
  val text = if (path.isEmpty()) name else "$name $path"
  val matches = matchedRanges(text)
  val label = buildAnnotatedString {
    append(name)
    if (path.isNotEmpty()) withStyle(SpanStyle(Islands.textSecondary)) { append(" $path") }
    for (match in matches) {
      addStyle(SpanStyle(Islands.searchMatchText), match.first, match.last + 1)
      addStringAnnotation(SEARCH_MATCH, "", match.first, match.last + 1)
    }
  }
  var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
  val rowHeight = SwitcherLook.rowHeight.withLargerText()
  BasicText(
    label,
    modifier.drawBehind {
      val laidOut = layout?.takeIf { it.layoutInput.text == label } ?: return@drawBehind
      drawSearchMatches(laidOut, label, rowHeight)
      if (hasProblems)
        drawProblemWave(
          laidOut.getHorizontalPosition(name.length, true).coerceAtMost(size.width),
          laidOut.getLineBaseline(0),
        )
    },
    style = style,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    onTextLayout = { layout = it },
  )
}

/** `SimpleTextAttributes.STYLE_WAVED` in `JBColor.red`, under the name of a file with errors. */
private fun DrawScope.drawProblemWave(right: Float, baseline: Float) {
  val step = 2.dp.toPx()
  val top = baseline + 1.dp.toPx()
  val wave = Path()
  var x = 0f
  var isLow = true
  wave.moveTo(x, top + step)
  while (x + step <= right) {
    x += step
    isLow = !isLow
    wave.lineTo(x, if (isLow) top + step else top)
  }
  drawPath(wave, SwitcherLook.problem, style = Stroke(0.7.dp.toPx()))
}

/** The line under the lists: the selected file's folder, cut at its start. */
@Composable
private fun PathLine(model: SwitcherModel) {
  val file = model.selectedFile
  val window = model.selectedWindow
  val text =
    when {
      file != null -> file.statusText
      window?.isRecentLocations == true ->
        if (model.onlyEdited) IdeateBundle.message("recent.locations.open.edited")
        else IdeateBundle.message("recent.locations.open")
      window != null -> IdeateBundle.message("switcher.show.tool.window", window.window.title)
      else -> ""
    }
  val style =
    LocalClientFonts.current
      .label(Islands.color("Popup.Advertiser.foreground") { Islands.textSecondary })
      .copy(fontSize = (uiFontSize * 11.93f / 13).sp)
  val measurer = rememberTextMeasurer()
  BoxWithConstraints(
    Modifier.fillMaxWidth()
      .height(SwitcherLook.pathHeight.withLargerText())
      .background(Islands.color("Popup.Advertiser.background") { Islands.popupBackground })
      .padding(horizontal = 12.dp),
    contentAlignment = Alignment.CenterStart,
  ) {
    val shown =
      remember(text, style, constraints.maxWidth, measurer) {
        cutAtStart(text) {
          measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <=
            constraints.maxWidth
        }
      }
    BasicText(shown, style = style, maxLines = 1, softWrap = false)
  }
}

/**
 * `SwingTextTrimmer.THREE_DOTS_AT_LEFT`: the longest end of [text] that fits, e.g.
 * `...project/src`. Compose's own `TextOverflow.StartEllipsis` cuts the end on the desktop.
 */
internal fun cutAtStart(text: String, fits: (String) -> Boolean): String {
  if (fits(text)) return text
  var tooLong = text.length
  var fitting = 0
  while (tooLong - fitting > 1) {
    val middle = (tooLong + fitting) / 2
    if (fits("..." + text.takeLast(middle))) fitting = middle else tooLong = middle
  }
  return "..." + text.takeLast(fitting)
}

private object SwitcherLook {
  val size = DpSize(500.dp, 539.dp)
  val minimum = DpSize(500.dp, 180.dp)
  /** With its line. */
  val titleHeight = 42.dp
  val rowHeight = 24.dp
  val pathHeight = 31.dp
  val radius = 8.dp
  /** `JBColor.red`. */
  val problem
    get() = Color(if (LafManager.currentTheme.isDark) 0xFFFF6464 else 0xFFFF0000)

  /** Without its line at the right; the Switcher's has the mnemonics too. */
  fun windowsWidth(model: SwitcherModel): Dp = if (model.isRecentFiles) 174.dp else 186.dp
}
