package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.jetbrains.rd.ide.model.BeHintDisplayFlags
import io.github.safeuq.ideate.client.session.BackendBalloon
import io.github.safeuq.ideate.client.session.BackendHint
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.PopupFragment
import io.github.safeuq.ideate.client.session.PopupHintLabel
import io.github.safeuq.ideate.client.session.PopupHtml
import io.github.safeuq.ideate.client.session.PopupLabel
import io.github.safeuq.ideate.client.session.PopupLux
import io.github.safeuq.ideate.client.session.PopupToolbar
import io.github.safeuq.ideate.client.ui.BalloonPointer
import io.github.safeuq.ideate.client.ui.BalloonPopup
import io.github.safeuq.ideate.client.ui.BalloonPosition
import io.github.safeuq.ideate.client.ui.CaretBalloon
import io.github.safeuq.ideate.client.ui.ClosesForNewWindow
import io.github.safeuq.ideate.client.ui.EditorTextLook
import io.github.safeuq.ideate.client.ui.InformationHint
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.ToolWindowToolbar
import io.github.safeuq.ideate.client.ui.balloonText
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.htmlText
import io.github.safeuq.ideate.client.ui.component.tooltipBox
import io.github.safeuq.ideate.client.ui.dialogBalloon
import io.github.safeuq.ideate.client.ui.lux.LuxScale
import io.github.safeuq.ideate.client.ui.lux.resolveLuxColor
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import kotlinx.coroutines.delay

/** The backend's hints of the editor window [dock] that stand at no caret. */
@Composable
internal fun BackendHints(session: ClientSession, dock: Int?, modifier: Modifier) {
  val hints by session.backendHints.collectAsState()
  val shown = hints.filter { it.path == null && it.dock == dock }
  if (shown.isEmpty()) return
  Box(modifier) {
    for (hint in shown) key(hint.id) {
      val anchor = checkNotNull(hint.anchor) { "Hint ${hint.id} without a place" }
      val corner =
        with(LocalDensity.current) { IntOffset(anchor.x.dp.roundToPx(), anchor.y.dp.roundToPx()) }
      BackendHintView(hint, corner, 0, above = false, session)
    }
  }
}

/** [hint] at the editor's caret; it goes as `LocalHintManager`'s listeners close it. */
internal fun caretHint(hint: BackendHint, session: ClientSession): CaretBalloon {
  fun hideBy(vararg reasons: BeHintDisplayFlags) {
    if (hint.goesWith(*reasons)) session.hideHint(hint)
  }
  val takesEscape =
    hint.goesWith(BeHintDisplayFlags.HideByEscape, BeHintDisplayFlags.HideByAnyKey) &&
      !hint.goesWith(BeHintDisplayFlags.DontConsumeEscape)
  return CaretBalloon(
    onKey = { hideBy(BeHintDisplayFlags.HideByAnyKey) },
    onEscape = { session.hideHint(hint) }.takeIf { takesEscape },
    onChange = { reason ->
      if (reason == BeHintDisplayFlags.HideByCaretMove)
        hideBy(reason, BeHintDisplayFlags.HideByAnyKey)
      else hideBy(reason)
    },
    gutterLine = hint.gutterLine,
    gutterOffset = hint.gutterOffset,
  ) { tip, lineHeight, look ->
    val y = if (hint.isAbove) tip.y else tip.y + lineHeight
    // A gutter hint's toolbar stands at the offset, the empty edge around it outside.
    val edge = if (hint.gutterLine == null) 0 else with(LocalDensity.current) { 1.dp.roundToPx() }
    BackendHintView(hint, IntOffset(tip.x - edge, y), lineHeight, hint.isAbove, session, look)
  }
}

/** [hint] at [corner]: `HintManagerImpl.doShowInGivenLocation` without a pointer. */
@Composable
private fun BackendHintView(
  hint: BackendHint,
  corner: IntOffset,
  lineHeight: Int,
  above: Boolean,
  session: ClientSession,
  /** The editor's it belongs to; null for one outside. */
  look: EditorTextLook? = null,
) {
  if (hint.timeout > 0)
    LaunchedEffect(hint) {
      delay(hint.timeout.toLong())
      session.hideHint(hint)
    }
  val hideByAnyKey = {
    if (hint.goesWith(BeHintDisplayFlags.HideByAnyKey)) session.hideHint(hint)
  }
  // `LocalHintManager` hides it before any action, so before one that opens a window.
  ClosesForNewWindow(hideByAnyKey)
  AppPopup(
    PopupPlacement(corner, lineHeight, above, window = look?.window),
    onDismissRequest = hideByAnyKey,
    focusable = false,
  ) {
    val fragment = hint.items.firstNotNullOfOrNull { it as? PopupFragment }
    val toolbar = hint.items.firstNotNullOfOrNull { it as? PopupToolbar }
    if (fragment != null && look != null) {
      EditorFragmentHint(fragment, toolbar, look, session)
      return@AppPopup
    }
    // Without a report, e.g. while one test's coverage is shown: the whole toolbar alone.
    if (toolbar != null && look != null) {
      ToolWindowToolbar(
        toolbar.entries,
        Modifier.padding(1.dp).background(Color(look.scheme.background)),
        overflow = false,
        buttonSize = DpSize(26.dp, 24.dp),
        linksShown = true,
      )
      return@AppPopup
    }
    for (item in hint.items) when (item) {
      is PopupHintLabel -> {
        val background = resolveLuxColor(item.background) ?: Islands.tooltipBackground
        InformationHint(
          remember(item) { htmlText(item.html) },
          background = background,
          icon = item.icon?.let(LocalIcons.current::painter),
        )
      }
      is PopupLabel -> InformationHint(AnnotatedString(item.text))
      is PopupHtml -> Box(Modifier.hintBox()) { PopupHtmlText(item, session) }
      is PopupLux -> Box(Modifier.hintBox()) { LuxScale { LuxSurface(item, session) } }
      else -> Unit
    }
  }
}

/**
 * A text of the backend's under its [toolbar], e.g. a line's coverage
 * (`CoverageLineMarkerRenderer`, `EditorFragmentComponent`), as measured in
 * docs/plans/coverage-marks.md. The text sets the width; a button that doesn't fit goes behind the
 * toolbar's arrow. In a window too narrow for the text it wraps, in a too low one it scrolls.
 */
@Composable
private fun EditorFragmentHint(
  fragment: PopupFragment,
  toolbar: PopupToolbar?,
  look: EditorTextLook,
  session: ClientSession,
) {
  val state by session.state.collectAsState()
  val text = state.embeddedEditors[fragment.key]?.text ?: return
  // One line at least; the end line isn't shown itself.
  val lines =
    text.lines().drop(fragment.startLine).take(maxOf(1, fragment.endLine - fragment.startLine))
  val scheme = look.scheme
  val lineHeight = with(LocalDensity.current) { look.lineHeight.toSp() }
  val style =
    look.textStyle.copy(
      color = Color(scheme.foreground),
      lineHeight = lineHeight,
      lineHeightStyle =
        LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None),
    )
  val space = rememberTextMeasurer().measure(" ", style, softWrap = false).size.width
  val report: @Composable () -> Unit = {
    BasicText(
      lines.joinToString("\n"),
      Modifier.padding(start = 8.dp, top = 5.dp, end = 8.dp, bottom = 4.dp)
        .background(Color(scheme.color("CARET_ROW_COLOR") ?: scheme.background))
        .border(1.dp, scheme.color("SELECTED_TEARLINE_COLOR")?.let(::Color) ?: Islands.popupBorder)
        .padding(3.dp)
        .verticalScroll(rememberScrollState())
        .padding(end = with(LocalDensity.current) { space.toDp() }),
      style = style,
    )
  }
  val buttons: @Composable () -> Unit = {
    ToolWindowToolbar(
      toolbar?.entries.orEmpty(),
      buttonSize = DpSize(26.dp, 24.dp),
      linksShown = true,
    )
  }
  Layout(listOf(buttons, report), Modifier.padding(1.dp).background(Color(scheme.background))) {
    (buttonMeasurables, reportMeasurables),
    constraints ->
    val top = if (toolbar == null) 0 else 39.dp.roundToPx()
    val room = constraints.copy(minWidth = 0, minHeight = 0).offset(vertical = -top)
    val reportPlaceable = reportMeasurables.single().measure(room)
    val width = reportPlaceable.width
    val row = buttonMeasurables.map { it.measure(Constraints.fixedWidth(width)) }
    layout(width, top + reportPlaceable.height) {
      row.forEach { it.place(0, 0) }
      reportPlaceable.place(0, top)
    }
  }
}

private fun Modifier.hintBox() = tooltipBox(Islands.tooltipBackground, Islands.tooltipBackground)

/** The backend's balloons of the editor window [dock] that point at no caret. */
@Composable
internal fun BackendBalloons(session: ClientSession, dock: Int?, modifier: Modifier) {
  val balloons by session.backendBalloons.collectAsState()
  val shown = balloons.filter { it.path == null && it.dock == dock }
  if (shown.isEmpty()) return
  val window = LocalWindowInfo.current.containerSize
  Box(modifier) {
    for (balloon in shown) key(balloon.id) {
      val tip =
        with(LocalDensity.current) {
          balloon.anchor?.let { IntOffset(it.x.dp.roundToPx(), it.y.dp.roundToPx()) }
            // At no known place: the lower left corner, as JetBrains Client does.
            ?: IntOffset(50.dp.roundToPx(), window.height - 50.dp.roundToPx())
        }
      BackendBalloonView(balloon, tip, 0, session)
    }
  }
}

/**
 * [balloon] with its pointer's tip at [tip], or [lineHeight] px lower when it goes under it
 * (`BalloonImpl` with the backend's settings). It goes with a press outside it and after its time,
 * which stops while the pointer is in it; the editor closes it at a key.
 *
 * shortcut: no close button and no key outside an editor; add them when a backend balloon needs
 * them.
 */
@Composable
internal fun BackendBalloonView(
  balloon: BackendBalloon,
  tip: IntOffset,
  lineHeight: Int,
  session: ClientSession,
) {
  val settings = balloon.settings
  val pointer = remember { BalloonPointer() }
  val pointerInside = remember { MutableInteractionSource() }
  val isHovered by pointerInside.collectIsHoveredAsState()
  if (settings.fadeoutTime > 0 && !isHovered)
    LaunchedEffect(balloon) {
      delay(settings.fadeoutTime)
      session.hideBalloon(balloon)
    }
  BalloonPopup(
    BalloonPosition(tip, pointer, balloon.isAbove, lineHeight),
    onDismissRequest = { if (settings.hideOnClickOutside) session.hideBalloon(balloon) },
    focusable = false,
    pointerAtBottom = pointer::atBottom,
  ) {
    Column(
      Modifier.hoverable(pointerInside)
        .dialogBalloon(
          resolveLuxColor(settings.fillColor) ?: Color.Transparent,
          resolveLuxColor(settings.borderColor) ?: Color.Transparent,
          pointerAtBottom = pointer.atBottom,
          pointerLength = if (settings.dialogMode) 16.dp else 10.dp,
          pointerWidth = if (settings.dialogMode) 24.dp else 14.dp,
          arc = if (settings.dialogMode) 6.dp else 4.dp,
          pointerX = pointer.x,
        ),
    ) {
      settings.title?.let {
        BasicText(it, style = LocalClientFonts.current.uiWrappedText(weight = FontWeight.Bold))
      }
      for (item in balloon.items) when (item) {
        is PopupLabel -> BasicText(item.text, style = LocalClientFonts.current.uiWrappedText())
        is PopupHtml -> PopupHtmlText(item, session)
        is PopupLux -> LuxScale { LuxSurface(item, session) }
        else -> Unit
      }
    }
  }
}

@Composable
internal fun PopupHtmlText(page: PopupHtml, session: ClientSession) {
  val linkColor = Islands.link
  BasicText(
    remember(page.html, linkColor) {
      balloonText(page.html, linkColor) { session.popupLink(page, it) }
    },
    style = LocalClientFonts.current.uiWrappedText(),
  )
}
