package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.FullValue
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.session.WatchPlace
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.DocksWhereKeyboardCloses
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.dockedFrame
import io.github.safeuq.ideate.client.ui.component.ownsClipboard
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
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
  /** The line the value shows behind. */
  place: WatchPlace,
  session: ClientSession,
  position: PopupPositionProvider,
  close: () -> Unit,
) {
  val tab = state.debug.selectedTab
  val variables = tab?.pause?.variables
  val opened = remember(value) { variables?.rows?.get(value) }
  val frame = remember(value) { variables?.frame }
  val tree = remember(value) { opened?.let { session.debugValueTree(tab?.id.orEmpty(), it) } }
  if (tab == null || opened == null || tree == null || variables?.frame != frame) {
    LaunchedEffect(Unit) { close() }
    return
  }
  ValuePopup(
    tab,
    tree,
    state,
    session,
    position,
    close,
    isInlineWatch = opened.watch?.place != null,
    inlineWatch = { row ->
      val watch = opened.watch?.takeIf { it.place != null }
      if (watch != null) session.editInlineWatch(tab.id, watch)
      else session.addAsInlineWatch(tab.id, row ?: opened, opened, place)
      close()
    },
  )
}

/** The popup of [tree]'s value in the current frame of [tab]. */
@Composable
internal fun ValuePopup(
  tab: DebugTab,
  tree: ValueTree,
  state: SessionState,
  session: ClientSession,
  position: PopupPositionProvider,
  close: () -> Unit,
  isInlineWatch: Boolean = false,
  inlineWatch: ((row: DebugValue?) -> Unit)? = null,
) {
  val shown by tree.variables.collectAsState()
  val root = shown.rows.getValue(DebugVariables.ROOT)
  val text =
    remember(tree, root.fullValue, root.plainText) {
      root.plainText?.let { start ->
        root.fullValue?.let(session::fullDebugValue) ?: flowOf(FullText(start))
      }
    }
  // The dialog with the error takes the popup's place, as in IntelliJ.
  if (state.debug.valueError != null) LaunchedEffect(Unit) { close() }
  val changes =
    remember(tree, tab, state) {
      ValueChanges(
        edit = { session.editDebugValue(tab.id, it, tree) },
        finish = { session.finishWatch(tab.id, it, tree) },
        cancel = { session.cancelWatch(tab.id, tree) },
        setText = { session.setDebugText(tab.id, tree, it) },
        createRenderer = {
          session.createRenderer(tab.id, it, tree)
          close()
        },
        isInlineWatch,
        inlineWatch,
        Pins(state.debug.pinned, session::togglePinned),
      ) { row, at, width, onClosed ->
        RowField(row, at, tab, state, session, width, tree, onClosed)
      }
    }
  InlineValuePopup(tree, text, state.scheme, session::fullDebugValue, position, close, changes)
}

/** Set Value in the popup. */
internal class ValueChanges(
  val edit: (row: Int) -> Unit = {},
  val finish: (row: Int) -> Unit = {},
  val cancel: () -> Unit = {},
  val setText: (String) -> Unit = {},
  val createRenderer: (row: Int) -> Unit = {},
  private val isInlineWatch: Boolean = false,
  /** Gets the tree's selected row, if any; null for a popup without the link. */
  private val inlineWatch: ((row: DebugValue?) -> Unit)? = {},
  val pins: Pins = Pins(),
  /** The field in a row, at a place of the tree, which is so wide. */
  val field:
    @Composable
    (row: DebugValue, at: Offset, treeWidth: Dp, onClosed: () -> Unit) -> Unit =
    { _, _, _, _ ->
    },
) {
  /** `XDebuggerTreeInlayPopup.AddInlineWatch` and `EditInlineWatch`. */
  fun watchLink(row: DebugValue?): BarLink? {
    if (inlineWatch == null) return null
    val text =
      if (isInlineWatch) IdeateBundle.message("debug.inline.watch.edit")
      else IdeateBundle.message("debug.inline.watch.add.as")
    return BarLink(text, null) { inlineWatch(row) }
  }
}

/**
 * Shows a popup with a value, given its place and what to put around its content. An editor puts it
 * right below the value's line on a small screen ([LinePlacement]). As it is where the value has no
 * line, as in the Debug window.
 */
internal val LocalValuePopupPlace =
  compositionLocalOf<
    @Composable
    (
      elsewhere: PopupPositionProvider,
      popup:
        @Composable
        (
          position: PopupPositionProvider,
          around: @Composable (content: @Composable () -> Unit) -> Unit,
        ) -> Unit,
    ) -> Unit,
  > {
    { elsewhere, popup -> popup(elsewhere) { it() } }
  }

/**
 * The frame of a popup with a value, [size] big; docked as wide as the window. The tree and the
 * text keep their order there (deviation D100).
 */
@Composable
internal fun Modifier.valuePopupFrame(size: DpSize, background: Color): Modifier =
  LocalDock.current?.let {
    fillMaxWidth().dockedFrame(it, background, Islands.popupBorder).height(size.height)
  } ?: size(size).background(background).border(1.dp, Islands.popupBorder).padding(1.dp)

/** With [text], the value's whole text, "Show as object" leads to [tree]. */
@Composable
internal fun InlineValuePopup(
  tree: ValueTree,
  text: Flow<FullText>?,
  scheme: EditorScheme?,
  fullText: (FullValue) -> Flow<FullText>,
  position: PopupPositionProvider,
  close: () -> Unit,
  changes: ValueChanges = ValueChanges(),
) {
  var asObject by remember(tree) { mutableStateOf(text == null) }
  // shortcut: the window stands for the screen the sizes are parts of; when users with a small
  // window on a big screen miss the room.
  val window =
    with(LocalDensity.current) {
      LocalWindowInfo.current.containerSize.let { DpSize(it.width.toDp(), it.height.toDp()) }
    }
  DocksWhereKeyboardCloses {
    LocalValuePopupPlace.current(position) { place, around ->
      AppPopup(place, onDismissRequest = close, docks = true) {
        around {
          if (text == null || asObject) ValueTreeView(tree, window, scheme, fullText, changes)
          else ValueTextView(tree, text, window, scheme, changes) { asObject = true }
        }
      }
    }
  }
}

/** `XDebuggerTextPopup`; the sizes are its `resizePopup`'s. */
@Composable
private fun ValueTextView(
  tree: ValueTree,
  text: Flow<FullText>,
  window: DpSize,
  scheme: EditorScheme?,
  changes: ValueChanges,
  showAsObject: () -> Unit,
) {
  val variables by tree.variables.collectAsState()
  LaunchedEffect(tree) { tree.load() }
  val value = variables.rows.getValue(DebugVariables.ROOT)
  val sent by text.collectAsState(null)
  /** What was set, until the value is asked for again. */
  var set by remember(value.container) { mutableStateOf<FullText?>(null) }
  val full = set ?: sent
  var edited by remember { mutableStateOf<TextFieldValue?>(null) }
  val canSet = full?.failed == false && value.textExpression("") != null
  val bar =
    edited?.let { field ->
      listOf(
        BarLink(IdeateBundle.message("debug.set.text"), shortcut("⌃⏎", "Ctrl+Enter")) {
          edited = null
          set = FullText(field.text)
          changes.setText(field.text)
        },
        BarLink(IdeateBundle.message("debug.set.cancel"), ESCAPE) { edited = null },
      )
    }
      ?: listOfNotNull(
        BarLink(IdeateBundle.message("debug.show.as.object"), null, showAsObject),
        BarLink(IdeateBundle.message("debug.set.value.link"), "F2") {
            edited = full?.text?.let { TextFieldValue(it, TextRange(it.length)) }
          }
          .takeIf { canSet },
        changes.watchLink(null),
      )
  val barWidth = barWidth(bar)
  val style = editorTextStyle(Color.Unspecified)
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val size =
    remember(full, window, style, density, barWidth) {
      with(density) {
        // More than the highest popup shows isn't measured.
        val start = fullTextShown(full).lineSequence().take(MOST_LINES).map { it.take(MOST_WIDTH) }
        val lines = start.joinToString("\n")
        val inset = FULL_TEXT_GUTTER + 2.dp
        val widest = measurer.measure(lines, style, softWrap = false).size.width.toDp() + inset
        val width =
          (maxOf(widest, barWidth) + 30.dp)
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
  val focus = remember { FocusRequester() }
  LaunchedEffect(edited == null) { focus.requestFocus() }
  val foreground = scheme?.let { Color(it.foreground) } ?: Islands.text
  Column(
    Modifier.valuePopupFrame(
        size,
        scheme?.let { Color(it.background) } ?: Islands.popupBackground,
      )
      .onPreviewKeyEvent { event ->
        val link =
          when {
            edited == null -> bar.firstOrNull { it.shortcut == "F2" && event.isPlain(Key.F2) }
            event.isPlain(Key.Escape) -> bar[1]
            event.key == Key.Enter && event.isCtrlPressed -> bar[0]
            else -> null
          }
        if (event.type == KeyEventType.KeyDown) link?.action?.invoke()
        link != null
      },
  ) {
    Box(Modifier.fillMaxWidth().weight(1f)) {
      when (val field = edited) {
        null -> Box(Modifier.focusRequester(focus).focusable()) { FullTextView(full, scheme) }
        else ->
          BasicTextField(
            field,
            { edited = it },
            Modifier.fillMaxSize()
              .ownsClipboard(field) { edited = it }
              .verticalScroll(rememberScrollState())
              .padding(start = FULL_TEXT_GUTTER)
              .testTag("valueText")
              .focusRequester(focus),
            textStyle = editorTextStyle(foreground),
            cursorBrush = SolidColor(foreground),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
          )
      }
    }
    Bar(bar)
  }
}

private fun KeyEvent.isPlain(key: Key) =
  this.key == key && !isShiftPressed && !isAltPressed && !isCtrlPressed && !isMetaPressed

/** An action of the bar below, with its keys. */
internal class BarLink(val text: String, val shortcut: String?, val action: () -> Unit)

/**
 * `XDebuggerPopupPanel.createCustomToolbarComponent`: 10 before a link, 4 behind it, and its keys
 * with 4 and 12 around them. It is there without links too, so that the popup keeps its height.
 */
@Composable
private fun Bar(links: List<BarLink>) =
  Row(
    Modifier.fillMaxWidth()
      .height(BAR_HEIGHT)
      .background(Islands.color("ToolTip.Actions.background"))
      .padding(top = 5.dp),
  ) {
    val style = LocalClientFonts.current.label()
    val keys = style.copy(color = Islands.color("ToolTip.Actions.infoForeground"))
    for (link in links) {
      Link(link.text, link.action, Modifier.padding(start = 10.dp, end = 4.dp))
      link.shortcut?.let { BasicText(it, Modifier.padding(start = 4.dp, end = 12.dp), keys) }
    }
  }

@Composable
private fun barWidth(links: List<BarLink>): Dp {
  val measurer = rememberTextMeasurer()
  val style = LocalClientFonts.current.label()
  val texts = links.map { it.text to it.shortcut }
  val density = LocalDensity.current
  return remember(texts, style, density) {
    fun width(text: String) = with(density) { measurer.measure(text, style).size.width.toDp() }
    texts
      .map { (text, shortcut) ->
        width(text) + 14.dp + (shortcut?.let { width(it) + 16.dp } ?: 0.dp)
      }
      .fold(0.dp, Dp::plus)
  }
}

/**
 * `XDebuggerTreePopup`; the sizes are its `updateDebugPopupBounds`': it grows with the rows and
 * doesn't get smaller.
 */
@Composable
private fun ValueTreeView(
  tree: ValueTree,
  window: DpSize,
  scheme: EditorScheme?,
  fullText: (FullValue) -> Flow<FullText>,
  changes: ValueChanges,
) {
  LaunchedEffect(tree) { tree.load() }
  val variables by tree.variables.collectAsState()
  val pinned = changes.pins.members
  val shown = remember(variables, scheme, pinned) { variables.asTree(scheme, pinned) }
  val scroll = remember { SidewaysScroll() }
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val scope = rememberCoroutineScope()
  var origin by remember { mutableStateOf(Offset.Zero) }
  var reading by remember { mutableStateOf<Pair<Flow<FullText>, Offset>?>(null) }
  val contentWidth = with(LocalDensity.current) { scroll.contentWidth.toDp() }
  val rows = remember(shown) { shown.visibleRows().size }
  val selected = variables.selected?.let(variables.rows::get)
  val editing = variables.editing?.takeIf { it in variables.rows }
  /** The edited row's middle, and where its field starts. */
  var editedAt by remember(editing) { mutableStateOf<Offset?>(null) }
  val bar =
    when {
      editing != null ->
        listOf(
          BarLink(IdeateBundle.message("debug.set.text"), shortcut("⏎", "Enter")) {
            changes.finish(editing)
            focus.requestFocus()
          },
          BarLink(IdeateBundle.message("debug.set.cancel"), ESCAPE) {
            changes.cancel()
            focus.requestFocus()
          },
        )
      selected?.canBeModified == true ->
        listOf(
          BarLink(IdeateBundle.message("debug.set.value.link"), "F2") { changes.edit(selected.id) },
        )
      else -> emptyList()
    } +
      listOfNotNull(
        selected
          ?.takeIf { it.isJava }
          ?.let {
            BarLink(IdeateBundle.message("debug.create.renderer"), null) {
              changes.createRenderer(it.id)
            }
          },
        changes.watchLink(selected),
      )
  val density = LocalDensity.current
  val width =
    largestOf(maxOf(contentWidth, barWidth(bar)) + 30.dp).coerceAtMost(mostWidthIn(window))
  val height =
    largestOf(Islands.treeTopInset + Islands.treeRowHeight * rows + 30.dp + BAR_HEIGHT)
      .coerceAtMost(window.height / 2)
  Column(
    Modifier.valuePopupFrame(DpSize(width, height), Islands.popupBackground),
  ) {
    BoxWithConstraints(
      Modifier.fillMaxWidth().weight(1f).onGloballyPositioned { origin = it.positionInWindow() },
    ) {
      ProjectTreeView(
        shown,
        onToggle = { tree.toggle(it.id) },
        onSelect = { tree.select(it.id) },
        onOpen = { tree.more(it.id) },
        Modifier.fillMaxSize().focusRequester(focus).onPreviewKeyEvent { event ->
          val edits = editing == null && selected?.canBeModified == true && event.isPlain(Key.F2)
          if (edits && event.type == KeyEventType.KeyDown) changes.edit(selected!!.id)
          edits
        },
        scroll,
        placedRow = editing ?: shown.selected,
        onIcon = { changes.pins.toggle(variables, it.id) },
        onRowPlaced =
          editing?.let {
            { row, rendererX ->
              val top = row.positionInWindow() - origin
              editedAt = Offset(with(density) { rendererX.toPx() }, top.y + row.size.height / 2)
            }
          },
        onTrailingLink = { node, place ->
          variables.rows[node.id]?.fullValue?.let { value ->
            if (value.popup) reading = fullText(value) to place.center - origin
            else scope.launch { fullText(value).collect {} }
          }
        },
      )
      val at = editedAt
      if (editing != null && at != null)
        changes.field(variables.rows.getValue(editing), at, maxWidth) { focus.requestFocus() }
      reading?.let { (text, at) -> FullValuePopup(text, at, scheme) { reading = null } }
    }
    Bar(bar)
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

private val ESCAPE = shortcut("⎋", "Escape")

/** The lines, and characters of one, that a popup of 650 × 400 can show at the smallest font. */
private const val MOST_LINES = 60
private const val MOST_WIDTH = 2_000
