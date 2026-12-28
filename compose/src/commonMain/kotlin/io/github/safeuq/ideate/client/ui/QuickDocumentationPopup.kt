package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.DocumentationFontSize
import io.github.safeuq.ideate.client.session.DocumentationOptions
import io.github.safeuq.ideate.client.session.DocumentationPage
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.QuickDocumentation
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.Menu
import io.github.safeuq.ideate.client.ui.component.Slider
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.keymap.isKeyOf
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorFont
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** `DocumentationHtmlUtil` and the measured sizes, docs/plans/quick-documentation.md. */
internal object DocumentationLook {
  val minimumWidth = 300.dp
  val preferredWidth = 500.dp
  val maximumWidth = 900.dp
  val maximumHeight = 500.dp
  /** The scrollbar's room, also without a scrollbar. */
  val scrollbar = 14.dp
  val side = 20.dp
  val ruleSide = 18.dp
  val radius = 8.dp

  /** `getPreferredContentWidth`: 300 up to 200 characters, 500 from 1000. */
  fun contentWidth(textLength: Int): Dp =
    minimumWidth + (preferredWidth - minimumWidth) * ((textLength - 200).coerceIn(0, 800) / 800f)
}

/**
 * IntelliJ's Quick Documentation popup (`DocumentationPopupUI`, F1), at the caret as the editor's
 * other caret popups. [change] is Back and Forward, [openLink] gets a clicked link's address,
 * [openWindow] moves the page into the tool window.
 */
@Composable
internal fun QuickDocumentationPopup(
  documentation: QuickDocumentation,
  scheme: EditorScheme?,
  change: ((QuickDocumentation) -> QuickDocumentation) -> Unit,
  openLink: (String) -> Unit,
  options: DocumentationOptions,
  setOptions: (DocumentationOptions) -> Unit,
  openWindow: () -> Unit,
) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
  PopupPage(
    documentation,
    scheme,
    change,
    openLink,
    options,
    setOptions,
    openWindow,
    Modifier.popupContainer(DocumentationLook.radius),
    Islands.popupBackground,
    focus,
  )
}

/**
 * The page of the symbol under the mouse, in the editor's hover popup; it doesn't take the focus.
 * [isJoint]: below the problems at the same place (`DocumentationPopupUI.jointHover`).
 */
@Composable
internal fun HoverDocumentation(
  documentation: QuickDocumentation,
  isJoint: Boolean,
  scheme: EditorScheme?,
  change: ((QuickDocumentation) -> QuickDocumentation) -> Unit,
  openLink: (String) -> Unit,
  options: DocumentationOptions,
  setOptions: (DocumentationOptions) -> Unit,
  openWindow: () -> Unit,
) {
  val background =
    if (isJoint) Islands.color("ToolTip.Actions.background") { Islands.tooltipBackground }
    else Islands.popupBackground
  val line = Islands.color("Tooltip.separatorColor")
  PopupPage(
    documentation,
    scheme,
    change,
    openLink,
    options,
    setOptions,
    openWindow,
    if (!isJoint) Modifier.popupContainer(DocumentationLook.radius)
    else
      Modifier.fillMaxWidth().background(background).drawBehind {
        drawRect(line, size = size.copy(height = 1.dp.toPx()))
      },
    background,
  )
}

@Composable
private fun PopupPage(
  documentation: QuickDocumentation,
  scheme: EditorScheme?,
  change: ((QuickDocumentation) -> QuickDocumentation) -> Unit,
  openLink: (String) -> Unit,
  options: DocumentationOptions,
  setOptions: (DocumentationOptions) -> Unit,
  openWindow: () -> Unit,
  modifier: Modifier,
  background: Color,
  focus: FocusRequester = remember { FocusRequester() },
) {
  DocumentationPane(
    documentation,
    change,
    options,
    setOptions,
    onSameKey = openWindow,
    modifier,
    focus,
  ) { scroll ->
    val page = documentation.page
    val blocks = pageBlocks(page)
    val look = documentationText(scheme, openLink, background)
    // A link's page may make the popup wider, never narrower; another font size may
    // (`resizePopup` in popup.kt).
    val widest =
      remember(options.fontSize) {
        object {
          var width = 0.dp
        }
      }
    val width = maxOf(widest.width, pageWidth(blocks, look, options.fontSize))
    if (page != null) widest.width = width
    PageView(
      page,
      blocks,
      look,
      options.fontSize,
      Modifier.heightIn(max = DocumentationLook.maximumHeight)
        .then(if (LocalDock.current != null) Modifier.fillMaxWidth() else Modifier.width(width))
        .verticalScroll(scroll),
    )
    MoreButton(
      documentation,
      change,
      options,
      setOptions,
      openWindow,
      background,
      Modifier.align(Alignment.BottomEnd),
    )
  }
}

/**
 * The Documentation tool window's page (`DocumentationToolWindowUI`). [caret] is the selected file
 * and its caret: 300 ms after it moved, [onCaretMoved] asks for the page there
 * (`DocumentationToolWindowUpdater.requestAutoUpdate`). A hidden window isn't composed, so it
 * doesn't follow, as there (`hideNotify`).
 */
@Composable
internal fun DocumentationToolWindow(
  documentation: QuickDocumentation?,
  scheme: EditorScheme?,
  caret: Any?,
  onCaretMoved: () -> Unit,
  change: ((QuickDocumentation) -> QuickDocumentation) -> Unit,
  openLink: (String) -> Unit,
  options: DocumentationOptions,
  setOptions: (DocumentationOptions) -> Unit,
) {
  val follow by rememberUpdatedState(onCaretMoved)
  var followed by remember { mutableStateOf(caret) }
  LaunchedEffect(caret) {
    if (caret == followed) return@LaunchedEffect
    delay(CARET_WAIT_MS)
    followed = caret
    follow()
  }
  if (documentation == null) return
  DocumentationPane(
    documentation,
    change,
    options,
    setOptions,
    onSameKey = {},
    Modifier.fillMaxSize(),
  ) { scroll ->
    val background = Islands.color("ToolWindow.background")
    BoxWithConstraints(Modifier.background(background)) {
      PageView(
        documentation.page,
        pageBlocks(documentation.page),
        documentationText(scheme, openLink, background),
        options.fontSize,
        // The location is at the window's lower edge also under a short page.
        Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = maxHeight),
      )
    }
  }
}

private const val CARET_WAIT_MS = 300L

/** The window's only tab. JetBrains Client names it so for every symbol. */
internal fun documentationTab(close: () -> Unit) =
  HeaderTabList(
    listOf("* " + IdeateBundle.message("toolwindow.stripe.documentation.v2")),
    selected = 0,
    listOf(true),
    onClose = { _, _ -> close() },
  ) {}

/** `DocumentationToolWindowManager`'s `setAdditionalGearActions`, then `CloseAllAction`. */
internal fun documentationGearMenu(
  options: DocumentationOptions,
  setOptions: (DocumentationOptions) -> Unit,
  adjustFontSize: (Offset?) -> Unit,
  close: () -> Unit,
): List<MenuEntry> =
  listOf(
    popupFirstItem(options, setOptions),
    onHoverItem(options, setOptions),
    MenuItem(
      IdeateBundle.message("action.Documentation.ToggleAutoUpdate.text"),
      checked = options.autoUpdate,
    ) {
      setOptions(options.copy(autoUpdate = !options.autoUpdate))
    },
    MenuItem(IdeateBundle.message("documentation.font.size"), onClickAt = adjustFontSize),
    MenuSeparator,
    MenuItem(IdeateBundle.message("documentation.close.all"), onClick = close),
  )

private fun popupFirstItem(
  options: DocumentationOptions,
  setOptions: (DocumentationOptions) -> Unit,
) =
  MenuItem(
    IdeateBundle.message("action.Documentation.ToggleShowInPopup.text"),
    checked = options.popupFirst,
  ) {
    setOptions(options.copy(popupFirst = !options.popupFirst))
  }

/** `ToggleShowDocsOnHoverAction`. */
private fun onHoverItem(
  options: DocumentationOptions,
  setOptions: (DocumentationOptions) -> Unit,
) =
  MenuItem(IdeateBundle.message("documentation.on.mouse.move"), checked = options.onHover) {
    setOptions(options.copy(onHover = !options.onHover))
  }

/** `navigationActions()`: Back and Forward, in the popup's menu and the window's header. */
internal fun historyItems(
  documentation: QuickDocumentation?,
  change: ((QuickDocumentation) -> QuickDocumentation) -> Unit,
): List<MenuItem> =
  listOf(
    MenuItem(
      IdeateBundle.message("documentation.back"),
      ActionMenus.shortcutText(BACK_ACTION),
      documentation?.canGoBack == true,
      "expui/general/left.svg",
    ) {
      change { it.back() }
    },
    MenuItem(
      IdeateBundle.message("documentation.forward"),
      ActionMenus.shortcutText(FORWARD_ACTION),
      documentation?.canGoForward == true,
      "expui/general/right.svg",
    ) {
      change { it.forward() }
    },
  )

/** The keys, the scroll place of each page and the font size's slider, for popups and window. */
@Composable
private fun DocumentationPane(
  documentation: QuickDocumentation,
  change: ((QuickDocumentation) -> QuickDocumentation) -> Unit,
  options: DocumentationOptions,
  setOptions: (DocumentationOptions) -> Unit,
  onSameKey: () -> Unit,
  modifier: Modifier,
  focus: FocusRequester = remember { FocusRequester() },
  content: @Composable BoxScope.(ScrollState) -> Unit,
) {
  val scope = rememberCoroutineScope()
  // Back shows a page where it was left (`DocumentationUI.uiSnapshot`).
  val scrolls = remember { mutableMapOf<DocumentationPage?, ScrollState>() }
  scrolls.keys.retainAll(documentation.pages.toSet<DocumentationPage?>() + null)
  val scroll = scrolls.getOrPut(documentation.page) { ScrollState(0) }
  val line = with(LocalDensity.current) { TEXT_LINE.sp.toPx() }
  val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
  Box(
    modifier
      .onGloballyPositioned { place[0] = it }
      .onPreviewKeyEvent { event ->
        event.type == KeyEventType.KeyDown &&
          onKey(event, change, onSameKey) { scope.launch { scroll.scrollBy(it(scroll, line)) } }
      }
      .focusRequester(focus)
      .focusable(),
  ) {
    content(scroll)
    if (documentation.isSizing)
      AppPopup(
        sliderPosition(documentation.sizingAt, place[0]),
        onDismissRequest = { change { it.copy(isSizing = false) } },
      ) {
        FontSizePanel(options.fontSize) { setOptions(options.copy(fontSize = it)) }
      }
  }
}

internal fun QuickDocumentation.withSlider(at: Offset?) =
  copy(isSizing = true, sizingAt = at?.let { it.x to it.y })

/**
 * With its middle at [at] on the screen, inside the window; without a place, in [pane]'s middle.
 */
private fun sliderPosition(
  at: Pair<Float, Float>?,
  pane: LayoutCoordinates?,
): PopupPositionProvider {
  if (at == null || pane == null) return CenteredInWindow
  val inPane = pane.screenToLocal(Offset(at.first, at.second))
  if (!inPane.isValid()) return CenteredInWindow
  return object : PopupPositionProvider {
    override fun calculatePosition(
      anchorBounds: IntRect,
      windowSize: IntSize,
      layoutDirection: LayoutDirection,
      popupContentSize: IntSize,
    ) =
      windowSize.keep(
        anchorBounds.left + inPane.x.roundToInt() - popupContentSize.width / 2,
        anchorBounds.top + inPane.y.roundToInt() - popupContentSize.height / 2,
        popupContentSize,
      )
  }
}

/** `showFontSizePopup`: the slider of Adjust Font Size…, 270 × 33. */
@Composable
private fun FontSizePanel(
  size: DocumentationFontSize,
  setSize: (DocumentationFontSize) -> Unit,
) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
  Row(
    Modifier.background(Islands.color("Panel.background"))
      .border(1.dp, Islands.popupBorder)
      .padding(horizontal = 4.dp, vertical = 1.dp),
    Arrangement.spacedBy(3.dp),
    Alignment.CenterVertically,
  ) {
    BasicText(
      IdeateBundle.message("documentation.font.size.label"),
      style = LocalClientFonts.current.label(),
    )
    Slider(
      size.ordinal,
      DocumentationFontSize.entries.lastIndex,
      { setSize(DocumentationFontSize.entries[it]) },
      Modifier.focusRequester(focus),
    )
  }
}

/** `DocumentationScrollPane.keyboardActions`, Back and Forward, and F1 once more. */
private fun onKey(
  event: KeyEvent,
  change: ((QuickDocumentation) -> QuickDocumentation) -> Unit,
  onSameKey: () -> Unit,
  scrollBy: ((ScrollState, line: Float) -> Float) -> Unit,
): Boolean {
  when {
    event.isKeyOf(QUICK_DOCUMENTATION_ACTION) -> onSameKey()
    event.isKeyOf(BACK_ACTION) -> change { it.back() }
    event.isKeyOf(FORWARD_ACTION) -> change { it.forward() }
    event.key == Key.DirectionUp -> scrollBy { _, line -> -line }
    event.key == Key.DirectionDown -> scrollBy { _, line -> line }
    event.key == Key.PageUp -> scrollBy { scroll, _ -> -scroll.viewportSize.toFloat() }
    event.key == Key.PageDown -> scrollBy { scroll, _ -> scroll.viewportSize.toFloat() }
    event.key == Key.MoveHome -> scrollBy { scroll, _ -> -scroll.value.toFloat() }
    event.key == Key.MoveEnd -> scrollBy { scroll, _ -> (scroll.maxValue - scroll.value).toFloat() }
    else -> return false
  }
  return true
}

@Composable
private fun pageBlocks(page: DocumentationPage?): List<DocBlock> =
  remember(page) {
    when {
      page == null -> message(IdeateBundle.message("documentation.fetching"))
      else ->
        documentationBlocks(page.html, IdeateBundle.message("documentation.picture")).ifEmpty {
          message(IdeateBundle.message("documentation.not.found"))
        }
    }
  }

@Composable
private fun PageView(
  page: DocumentationPage?,
  blocks: List<DocBlock>,
  look: DocumentationText,
  fontSize: DocumentationFontSize,
  modifier: Modifier,
) {
  Column(modifier, Arrangement.SpaceBetween) {
    CompositionLocalProvider(LocalDensity provides pageDensity(fontSize)) {
      SelectionContainer {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) { Blocks(blocks, look) }
      }
    }
    if (page?.locationText != null) Location(page) else Box(Modifier.height(10.dp))
  }
}

/** Larger or smaller texts with the same spaces around them. */
@Composable
private fun pageDensity(fontSize: DocumentationFontSize): Density {
  val density = LocalDensity.current
  if (fontSize.scale == 1f) return density
  return Density(density.density, density.fontScale * fontSize.scale)
}

/**
 * [html] of a debugged program or a preview in the page's look: nothing is loaded or run (D73).
 * [isPlain]: as a text pane without the page's style sheet, so with no space around a paragraph and
 * none at the sides.
 */
@Composable
internal fun HtmlPage(html: String, scheme: EditorScheme?, isPlain: Boolean = false) {
  val blocks =
    remember(html, isPlain) {
      val page = documentationBlocks(html, IdeateBundle.message("documentation.picture"))
      if (!isPlain) page
      else
        page.map {
          if (it is DocBlock.Text && it.kind == TextKind.PARAGRAPH) it.copy(kind = TextKind.BARE)
          else it
        }
    }
  val page = documentationText(scheme, openLink = {})
  val look =
    if (isPlain) page.copy(styles = mapOf(TextKind.BARE to page.label.withLine(PLAIN_LINE)))
    else page
  SelectionContainer {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
      Blocks(blocks, look, if (isPlain) 0.dp else DocumentationLook.side)
    }
  }
}

private fun message(text: String) = listOf(DocBlock.Text(listOf(DocRun(text)), TextKind.PARAGRAPH))

/** `getPackedSize`: wide enough for the signature and the code blocks, 900 at most. */
@Composable
private fun pageWidth(
  blocks: List<DocBlock>,
  look: DocumentationText,
  fontSize: DocumentationFontSize,
): Dp {
  val measurer = rememberTextMeasurer()
  val density = pageDensity(fontSize)
  return remember(blocks, look, density) {
    val signature =
      blocks
        .filterIsInstance<DocBlock.Text>()
        .filter { it.kind == TextKind.DEFINITION }
        .maxOfOrNull { block ->
          val text = annotated(block, look, hasBoxes = false)
          val icons =
            text.getStringAnnotations(ICON, 0, text.length).map {
              AnnotatedString.Range(iconSize, it.start, it.end)
            }
          measurer
            .measure(
              text,
              look.style(block.kind),
              softWrap = false,
              placeholders = icons,
              density = density,
            )
            .size
            .width
        } ?: 0
    val wanted = with(density) { signature.toDp() } + DocumentationLook.side * 2
    maxOf(DocumentationLook.contentWidth(blocks.textLength()), wanted)
      .coerceAtMost(DocumentationLook.maximumWidth) + DocumentationLook.scrollbar
  }
}

/** The location under the page (`DocumentationUI.locationLabel`), e.g. the module. */
@Composable
private fun Location(page: DocumentationPage) {
  Row(
    Modifier.padding(start = DocumentationLook.side, top = 6.dp, end = 32.dp, bottom = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    for (path in page.locationIcons) {
      LocalIcons.current.painter(path)?.let { Image(it, null, Modifier.size(16.dp)) }
    }
    BasicText(
      page.locationText.orEmpty(),
      style = LocalClientFonts.current.label(),
      maxLines = 1,
      overflow = TextOverflow.MiddleEllipsis,
    )
  }
}

/** `MoreActionGroup` in the corner. */
@Composable
private fun MoreButton(
  documentation: QuickDocumentation,
  change: ((QuickDocumentation) -> QuickDocumentation) -> Unit,
  options: DocumentationOptions,
  setOptions: (DocumentationOptions) -> Unit,
  openWindow: () -> Unit,
  background: Color,
  modifier: Modifier,
) {
  var isMenuOpen by remember { mutableStateOf(false) }
  Box(
    modifier
      .padding(end = 2.dp, bottom = 2.dp)
      .background(background)
      .padding(start = 2.dp, top = 2.dp, end = 6.dp, bottom = 11.dp)
      .focusProperties { canFocus = false },
  ) {
    IconButton(
      "expui/general/moreVertical.svg",
      IdeateBundle.message("documentation.more"),
      onClick = { isMenuOpen = true },
      size = 22.dp,
    )
    if (isMenuOpen)
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { isMenuOpen = false }) {
        Menu(
          {
            listOf(
              MenuItem(
                IdeateBundle.message("action.Documentation.OpenInToolWindow.text"),
                ActionMenus.shortcutText(QUICK_DOCUMENTATION_ACTION),
                onClick = openWindow,
              ),
              popupFirstItem(options, setOptions),
              onHoverItem(options, setOptions),
              MenuItem(
                IdeateBundle.message("documentation.font.size"),
                onClickAt = { at -> change { it.withSlider(at) } },
              ),
              MenuSeparator,
            ) + historyItems(documentation, change)
          },
          close = { isMenuOpen = false },
        )
      }
  }
}

/** The page's texts: colours and fonts, read once for all blocks. */
internal data class DocumentationText(
  val label: TextStyle,
  val signature: TextStyle,
  /** In the text and in blocks, in the editor's text colour. */
  val code: TextStyle,
  val grey: Color,
  val link: Color,
  val inlineCode: Color,
  val block: Color,
  val blockBorder: Color,
  val openLink: (String) -> Unit,
  /** In place of the page's own. */
  val styles: Map<TextKind, TextStyle> = emptyMap(),
  val align: TextAlign = TextAlign.Unspecified,
) {
  fun style(kind: TextKind): TextStyle = styleOf(kind).copy(textAlign = align)

  private fun styleOf(kind: TextKind): TextStyle =
    styles[kind]
      ?: when (kind) {
        TextKind.DEFINITION -> signature.withLine(CODE_LINE)
        TextKind.SECTION_TITLE -> label.copy(color = grey).withLine(TEXT_LINE)
        TextKind.EDGE,
        TextKind.PARAGRAPH,
        TextKind.ROW -> label.withLine(TEXT_LINE)
        TextKind.BARE -> label.withLine(BARE_LINE)
        // `h1` is 8 larger than the text, … `h6` 1.
        TextKind.HEADING_1 -> heading(8)
        TextKind.HEADING_2 -> heading(6)
        TextKind.HEADING_3 -> heading(4)
        TextKind.HEADING_4 -> heading(3)
        TextKind.HEADING_5 -> heading(2)
        TextKind.HEADING_6 -> heading(1)
      }

  private fun heading(larger: Int) =
    label.copy(fontSize = (uiFontSize + larger).sp, fontWeight = FontWeight.Bold)
}

private fun TextStyle.withLine(height: Int) =
  copy(
    lineHeight = height.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
  )

@Composable
internal fun documentationText(
  scheme: EditorScheme?,
  openLink: (String) -> Unit,
  background: Color = Islands.popupBackground,
): DocumentationText {
  val fonts = LocalClientFonts.current
  val label = fonts.label()
  fun mixed(color: Color, percent: Int) =
    color.copy(alpha = percent / 100f).compositeOver(background)
  return DocumentationText(
    label = label,
    signature = label.copy(fontFamily = fonts.family(editorFont)),
    code =
      label.copy(
        color = scheme?.let { Color(it.foreground) } ?: label.color,
        fontFamily = fonts.family(editorFont),
      ),
    grey = Islands.color("ToolTip.grayedForeground"),
    link = Islands.link,
    // `ControlColorStyleBuilder`: the theme's colour at its opacity over the popup's.
    inlineCode =
      mixed(
        Islands.color("Code.Inline.backgroundColor"),
        Islands.int("Code.Inline.backgroundOpacity", 10),
      ),
    block =
      mixed(
        Islands.color("Code.Block.backgroundColor") {
          scheme?.let { Color(it.background) } ?: background
        },
        Islands.int("Code.Block.backgroundOpacity", 100),
      ),
    blockBorder = Islands.color("Code.Block.borderColor"),
    openLink = openLink,
  )
}

@Composable
private fun Blocks(
  blocks: List<DocBlock>,
  look: DocumentationText,
  side: Dp = DocumentationLook.side,
) {
  for (block in blocks) Block(block, look, side)
}

@Composable
private fun Block(block: DocBlock, look: DocumentationText, side: Dp) {
  when (block) {
    is DocBlock.Text ->
      TextView(block, look, Modifier.padding(horizontal = side).spaceOf(block.kind))
    is DocBlock.Code ->
      Box(
        Modifier.padding(start = side, end = side, top = 5.dp, bottom = 4.dp)
          .fillMaxWidth()
          .background(look.block, codeShape)
          .border(1.dp, look.blockBorder, codeShape)
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 13.dp),
      ) {
        BasicText(block.text, style = look.code.withLine(20), softWrap = false)
      }
    is DocBlock.Rule -> {
      val ruleSide = if (side == 0.dp) 0.dp else DocumentationLook.ruleSide
      Box(
        Modifier.padding(horizontal = ruleSide)
          .padding(top = 5.dp, bottom = 5.dp)
          .fillMaxWidth()
          .height(1.dp)
          .background(Islands.color("ToolTip.separatorColor")),
      )
    }
    is DocBlock.Item ->
      Row(Modifier.padding(horizontal = side).padding(top = 4.dp, bottom = 2.dp)) {
        BasicText(
          block.marker,
          Modifier.width(18.dp),
          style = look.style(TextKind.ROW),
          softWrap = false,
        )
        Column(Modifier.weight(1f)) { Blocks(block.blocks, look, side = 0.dp) }
      }
    is DocBlock.Quote -> {
      val grey = look.grey
      Column(
        Modifier.padding(horizontal = side, vertical = 4.dp)
          .drawBehind { drawRect(grey, size = Size(2.dp.toPx(), size.height)) }
          .padding(start = 12.dp),
      ) {
        Blocks(block.blocks, look, side = 0.dp)
      }
    }
    is DocBlock.Table -> TableView(block, look, side)
    is DocBlock.Picture -> BasicText(block.text, style = look.label.copy(color = look.grey))
  }
}

private fun Modifier.spaceOf(kind: TextKind) =
  when (kind) {
    TextKind.EDGE,
    TextKind.DEFINITION -> padding(vertical = 4.dp)
    TextKind.PARAGRAPH -> padding(top = 6.dp, bottom = 4.dp)
    TextKind.BARE,
    TextKind.ROW,
    TextKind.SECTION_TITLE -> this
    // `h1, …, h6 { margin: 4px 0 0 0; padding: 6px 0 4px 0 }`
    else -> padding(top = 10.dp, bottom = 4.dp)
  }

/** `td { padding: 6px 10px 4px 0 }` of `JBHtmlPaneStyleSheetRulesProvider`. */
private val dataCellSpace = PaddingValues(top = 6.dp, end = 10.dp, bottom = 4.dp)
/** That style sheet has none for a `th`: Swing's own. */
private val headingCellSpace = PaddingValues(3.dp)
/** Swing's `cellspacing` between two cells; the table's edge is twice that away. */
private val CELL_SPACING = 2.dp

/**
 * The first column of a page's sections is as wide as its widest title; another table's columns
 * share the width by what they would take on one line.
 */
@Composable
internal fun TableView(
  table: DocBlock.Table,
  look: DocumentationText,
  side: Dp,
  grid: Color? = null,
  cell: @Composable (DocCell) -> Unit = {
    val styles = look.styles + (TextKind.BARE to look.label)
    Blocks(it.blocks, look.copy(align = it.align, styles = styles), side = 0.dp)
  },
) {
  val isPlain = grid == null && !table.isSections
  val columns = table.rows.maxOf { it.size }
  // Where the grid's lines are, from the last layout: across, then down.
  var lines by remember { mutableStateOf(emptyList<Int>() to emptyList<Int>()) }
  Layout(
    {
      for (row in table.rows) {
        for (column in 0 until columns) {
          val shown = row.getOrNull(column)
          val space =
            if (!isPlain) Modifier
            else Modifier.padding(if (shown?.isHeading == true) headingCellSpace else dataCellSpace)
          Column(space) { shown?.let { cell(it) } }
        }
      }
    },
    if (isPlain)
      Modifier.padding(horizontal = side)
        .padding(start = CELL_SPACING * 2, top = CELL_SPACING * 2, end = CELL_SPACING * 2)
        .padding(bottom = CELL_SPACING)
    else if (grid == null) Modifier.padding(horizontal = side).padding(top = 2.dp, bottom = 3.dp)
    else
      Modifier.padding(horizontal = side).drawBehind {
        val (across, down) = lines
        if (across.isEmpty()) return@drawBehind
        val line = 1.dp.roundToPx().toFloat()
        for (y in across) drawRect(grid, Offset(0f, y.toFloat()), Size(down.last() + line, line))
        for (x in down) drawRect(grid, Offset(x.toFloat(), 0f), Size(line, across.last() + line))
      },
  ) { cells, constraints ->
    // `th, td { padding: 6px 13px; border: 1px solid }`, neighbours sharing a line.
    val line = if (grid == null) 0 else 1.dp.roundToPx()
    val padding = if (grid == null) 0 else 13.dp.roundToPx()
    val gap =
      if (grid != null) line + 2 * padding else (if (isPlain) CELL_SPACING else 5.dp).roundToPx()
    val edge = if (grid == null) 0 else gap + line
    val wanted =
      (0 until columns).map { column ->
        cells.indices
          .filter { it % columns == column }
          .maxOf { cells[it].maxIntrinsicWidth(Constraints.Infinity) }
          .coerceAtLeast(1)
      }
    // Asked for its widest width it has no limit: every column on one line.
    val width =
      if (constraints.hasBoundedWidth) constraints.maxWidth
      else wanted.sum() + gap * (columns - 1) + edge
    val room = (width - gap * (columns - 1) - edge).coerceAtLeast(columns)
    val widths =
      when {
        !constraints.hasBoundedWidth -> wanted
        table.isSections && columns == 2 ->
          wanted[0].coerceAtMost(room / 2).let { listOf(it, room - it) }
        wanted.sum() <= room -> wanted
        else -> wanted.map { (it.toLong() * room / wanted.sum()).toInt().coerceAtLeast(1) }
      }
    val placeables = cells.mapIndexed { index, cell ->
      cell.measure(Constraints(maxWidth = widths[index % columns]))
    }
    val rows = placeables.chunked(columns)
    val top = if (isPlain) 0 else 6.dp.roundToPx() + line
    val bottom = (if (isPlain) CELL_SPACING else if (grid == null) 4.dp else 6.dp).roundToPx()
    val heights = rows.map { row -> row.maxOf { it.height } + top + bottom }
    if (grid != null)
      lines = heights.runningFold(0, Int::plus) to widths.map { it + gap }.runningFold(0, Int::plus)
    layout(width, heights.sum() + line) {
      var y = 0
      rows.forEachIndexed { index, row ->
        var x = line + padding
        row.forEachIndexed { column, cell ->
          val align = table.rows[index].getOrNull(column)?.align
          val free = widths[column] - cell.width
          val left =
            if (align == TextAlign.End) free else if (align == TextAlign.Center) free / 2 else 0
          cell.place(x + left, y + top)
          x += widths[column] + gap
        }
        y += heights[index]
      }
    }
  }
}

private val iconSize = Placeholder(16.sp, 16.sp, PlaceholderVerticalAlign.Center)

private val codeShape = RoundedCornerShape(5.dp)

@Composable
internal fun TextView(block: DocBlock.Text, look: DocumentationText, modifier: Modifier) {
  // `inlineCodeParentSelectors`: a box behind code in the text, not in the signature.
  val hasBoxes = block.kind != TextKind.DEFINITION && block.kind != TextKind.EDGE
  val text = remember(block, look) { annotated(block, look, hasBoxes) }
  var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
  val boxes = remember(text) { text.getStringAnnotations(CODE_BOX, 0, text.length) }
  val icons = LocalIcons.current
  val content =
    remember(text) {
      text.getStringAnnotations(ICON, 0, text.length).associate { icon ->
        icon.item to
          InlineTextContent(iconSize) {
            icons.painter(icon.item)?.let { Image(it, null, Modifier.fillMaxSize()) }
          }
      }
    }
  BasicText(
    text,
    modifier.drawBehind {
      val shown = layout ?: return@drawBehind
      if (shown.layoutInput.text != text) return@drawBehind
      for (box in boxes) {
        for (line in shown.getLineForOffset(box.start)..shown.getLineForOffset(box.end - 1)) {
          val first = maxOf(box.start, shown.getLineStart(line))
          val last = minOf(box.end, shown.getLineEnd(line, visibleEnd = true)) - 1
          if (last < first) continue
          val left = shown.getBoundingBox(first).left - CODE_SIDE.dp.toPx()
          val right = shown.getBoundingBox(last).right
          val height = CODE_BOX_HEIGHT.sp.toPx()
          val middle = (shown.getLineTop(line) + shown.getLineBottom(line)) / 2
          drawRoundRect(
            look.inlineCode,
            Offset(left, middle - height / 2),
            Size(right - left, height),
            CornerRadius(5.dp.toPx()),
          )
        }
      }
    },
    style =
      look.style(block.kind).let { style ->
        val startsWithBox = boxes.any { it.start == 0 }
        if (startsWithBox) style.copy(textIndent = TextIndent(firstLine = CODE_SIDE.sp)) else style
      },
    onTextLayout = { layout = it },
    inlineContent = content,
  )
}

private fun annotated(
  block: DocBlock.Text,
  look: DocumentationText,
  hasBoxes: Boolean,
): AnnotatedString = buildAnnotatedString {
  val runs = block.runs
  for ((index, run) in runs.withIndex()) {
    val isBox = hasBoxes && run.look.isCode && run.iconPath == null && run.text.isNotBlank()
    val nextIsBox =
      hasBoxes && !run.look.isCode && runs.getOrNull(index + 1)?.let { it.look.isCode } == true
    val style = spanStyle(run.look, look, isSmaller = hasBoxes)
    val url = run.look.link
    val append = {
      withStyle(style) {
        val path = run.iconPath
        if (path != null) {
          val start = length
          appendInlineContent(path, ICON_TEXT)
          addStringAnnotation(ICON, path, start, length)
        } else {
          val start = length
          append(run.text)
          // Room for the box's sides (`padding: 1px 4px`), without a character of its own that a
          // copy would take along.
          if (length > start && (isBox || nextIsBox))
            addStyle(SpanStyle(letterSpacing = CODE_SIDE.sp), length - 1, length)
          if (isBox) addStringAnnotation(CODE_BOX, "", start, length)
        }
      }
    }
    if (url == null) append()
    else withLink(LinkAnnotation.Clickable(url) { look.openLink(url) }) { append() }
  }
}

private fun spanStyle(run: DocLook, look: DocumentationText, isSmaller: Boolean): SpanStyle =
  SpanStyle(
    color =
      when {
        run.link != null -> look.link
        run.isGrey -> look.grey
        run.isCode && isSmaller -> look.code.color
        else -> Color.Unspecified
      },
    fontWeight = if (run.isBold) FontWeight.Bold else null,
    fontStyle = if (run.isItalic) FontStyle.Italic else null,
    fontFamily = if (run.isCode) look.code.fontFamily else null,
    // `getMonospaceFontSizeCorrection`: 96 % in the text, 100 % in the signature.
    fontSize = if (run.isCode && isSmaller) CODE_SCALE.em else TextUnit.Unspecified,
    baselineShift =
      when (run.shift) {
        1 -> BaselineShift.Superscript
        -1 -> BaselineShift.Subscript
        else -> null
      },
    textDecoration =
      TextDecoration.combine(
        listOfNotNull(
          TextDecoration.Underline.takeIf {
            run.isUnderlined
          },
          TextDecoration.LineThrough.takeIf { run.isStruck },
        ),
      ),
  )

private const val QUICK_DOCUMENTATION_ACTION = "QuickJavaDoc"
private const val BACK_ACTION = "Back"
private const val FORWARD_ACTION = "Forward"
private const val TEXT_LINE = 21

/** Text without a `<p>` has no `line-height: 125%`; measured in JetBrains Client. */
private const val BARE_LINE = 18
/** A text pane without a style sheet; measured in JetBrains Client. */
private const val PLAIN_LINE = 17
private const val CODE_LINE = 18
private const val CODE_SCALE = 0.96f
private const val CODE_SIDE = 4
private const val CODE_BOX_HEIGHT = 18
private const val CODE_BOX = "codeBox"
private const val ICON = "icon"
/** What a copy has in an icon's place. */
private const val ICON_TEXT = " "
