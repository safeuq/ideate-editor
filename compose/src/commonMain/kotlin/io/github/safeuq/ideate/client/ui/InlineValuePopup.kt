package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.FullValue
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * The popup of the value behind a line whose row is [value] (`InlineDebugRenderer.handleClick`): a
 * text as such (`InlineTextValuePopupProvider`), anything else as a tree. It closes when the
 * program goes on or another frame is chosen.
 */
@Composable
internal fun InlineValuePopup(
  state: SessionState,
  value: Int,
  session: ClientSession,
  position: PopupPositionProvider,
  close: () -> Unit,
) {
  val tab = state.debug.selectedTab
  val variables = tab?.pause?.variables
  val opened = remember(value) { variables?.rows?.get(value) }
  val frame = remember(value) { variables?.frame }
  val tree = remember(value) { opened?.let { session.debugValueTree(tab?.id.orEmpty(), it) } }
  if (opened == null || tree == null || variables?.frame != frame) {
    LaunchedEffect(Unit) { close() }
    return
  }
  val text =
    remember(value) {
      opened.plainText?.let { start ->
        opened.fullValue?.let(session::fullDebugValue) ?: flowOf(FullText(start))
      }
    }
  InlineValuePopup(tree, text, state.scheme, session::fullDebugValue, position, close)
}

/** With [text], the value's whole text, "Show as object" leads to [tree]. */
@Composable
internal fun InlineValuePopup(
  tree: ValueTree,
  text: Flow<FullText>?,
  scheme: EditorScheme?,
  fullText: (FullValue) -> Flow<FullText>,
  position: PopupPositionProvider,
  close: () -> Unit,
) {
  var asObject by remember(tree) { mutableStateOf(text == null) }
  // shortcut: the window stands for the screen the sizes are parts of; when users with a small
  // window on a big screen miss the room.
  val window =
    with(LocalDensity.current) {
      LocalWindowInfo.current.containerSize.let { DpSize(it.width.toDp(), it.height.toDp()) }
    }
  AppPopup(position, onDismissRequest = close) {
    if (text == null || asObject) ValueTreeView(tree, window, scheme, fullText)
    else ValueTextView(text, window, scheme) { asObject = true }
  }
}

/** `XDebuggerTextPopup`; the sizes are its `resizePopup`'s. */
@Composable
private fun ValueTextView(
  text: Flow<FullText>,
  window: DpSize,
  scheme: EditorScheme?,
  showAsObject: () -> Unit,
) {
  val full by text.collectAsState(null)
  val style = editorTextStyle(Color.Unspecified)
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val size =
    remember(full, window, style, density) {
      with(density) {
        // More than the highest popup shows isn't measured.
        val start = fullTextShown(full).lineSequence().take(MOST_LINES).map { it.take(MOST_WIDTH) }
        val lines = start.joinToString("\n")
        val inset = FULL_TEXT_GUTTER + 2.dp
        val widest = measurer.measure(lines, style, softWrap = false).size.width.toDp() + inset
        val width =
          (maxOf(widest, SHOW_AS_OBJECT_WIDTH) + 30.dp)
            .coerceAtMost(minOf(mostWidthIn(window), 650.dp))
            .coerceAtLeast(maxOf(window.width / 5, 170.dp))
        val room = Constraints(maxWidth = (width - inset).roundToPx())
        val lineHeight = style.lineHeight.toDp()
        // EditorSettings.getAdditionalLinesCount: 5 empty lines below the text.
        val height =
          measurer.measure(lines, style, constraints = room).size.height.toDp() + lineHeight * 5
        DpSize(
          width,
          (height + 2.dp + BAR_HEIGHT)
            .coerceAtMost(minOf(window.height / 2, 400.dp))
            .coerceAtLeast(maxOf(window.height / 7, 100.dp)),
        )
      }
    }
  Column(
    Modifier.size(size)
      .background(scheme?.let { Color(it.background) } ?: Islands.popupBackground)
      .border(1.dp, Islands.popupBorder)
      .padding(1.dp),
  ) {
    Box(Modifier.fillMaxWidth().weight(1f)) { FullTextView(full, scheme) }
    // XDebuggerPopupPanel.createCustomToolbarComponent.
    Box(
      Modifier.fillMaxWidth()
        .height(BAR_HEIGHT)
        .background(Islands.color("ToolTip.Actions.background")),
    ) {
      Link(
        IdeateBundle.message("debug.show.as.object"),
        showAsObject,
        Modifier.padding(start = 10.dp, top = 5.dp),
      )
    }
  }
}

/**
 * `XDebuggerTreePopup`; the sizes are its `updateDebugPopupBounds`': it grows with the rows and
 * doesn't get smaller. Without a bar until one of its links exists: Set Value (issue 532), Create
 * Renderer (701), Add as Inline Watch (582).
 */
@Composable
private fun ValueTreeView(
  tree: ValueTree,
  window: DpSize,
  scheme: EditorScheme?,
  fullText: (FullValue) -> Flow<FullText>,
) {
  LaunchedEffect(tree) { tree.load() }
  val variables by tree.variables.collectAsState()
  val shown = remember(variables, scheme) { variables.asTree(scheme) }
  val scroll = remember { SidewaysScroll() }
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val scope = rememberCoroutineScope()
  var origin by remember { mutableStateOf(Offset.Zero) }
  var reading by remember { mutableStateOf<Pair<Flow<FullText>, Offset>?>(null) }
  val contentWidth = with(LocalDensity.current) { scroll.contentWidth.toDp() }
  val rows = remember(shown) { shown.visibleRows().size }
  val width = largestOf(contentWidth + 30.dp).coerceAtMost(mostWidthIn(window))
  val height =
    largestOf(Islands.treeTopInset + Islands.treeRowHeight * rows + 30.dp)
      .coerceAtMost(window.height / 2)
  Box(
    Modifier.size(width, height)
      .background(Islands.popupBackground)
      .border(1.dp, Islands.popupBorder)
      .padding(1.dp)
      .onGloballyPositioned { origin = it.positionInWindow() },
  ) {
    ProjectTreeView(
      shown,
      onToggle = { tree.toggle(it.id) },
      onSelect = { tree.select(it.id) },
      onOpen = { tree.more(it.id) },
      Modifier.fillMaxSize().focusRequester(focus),
      scroll,
      onTrailingLink = { node, place ->
        variables.rows[node.id]?.fullValue?.let { value ->
          if (value.popup) reading = fullText(value) to place.center - origin
          else scope.launch { fullText(value).collect {} }
        }
      },
    )
    reading?.let { (text, at) -> FullValuePopup(text, at, scheme) { reading = null } }
  }
}

/**
 * Half the window as in IntelliJ, but all of a narrow one, where half shows hardly a value (D66).
 */
private fun mostWidthIn(window: DpSize): Dp =
  if (window.width < PHONE_SMALLEST_SIDE) window.width else window.width / 2

/** The largest [size] so far. */
@Composable
private fun largestOf(size: Dp): Dp {
  var largest by remember { mutableStateOf(size) }
  if (size > largest) largest = size
  return largest
}

private val BAR_HEIGHT = 27.dp

/** The link with its insets, 10 and 4. */
private val SHOW_AS_OBJECT_WIDTH = 110.dp

/** The lines, and characters of one, that a popup of 650 × 400 can show at the smallest font. */
private const val MOST_LINES = 60
private const val MOST_WIDTH = 2_000
