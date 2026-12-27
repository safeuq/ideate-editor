package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.BeHintDisplayFlags
import io.github.safeuq.ideate.client.session.BackendBalloon
import io.github.safeuq.ideate.client.session.BackendHint
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.PopupHintLabel
import io.github.safeuq.ideate.client.session.PopupHtml
import io.github.safeuq.ideate.client.session.PopupLabel
import io.github.safeuq.ideate.client.session.PopupLux
import io.github.safeuq.ideate.client.ui.BalloonPointer
import io.github.safeuq.ideate.client.ui.BalloonPosition
import io.github.safeuq.ideate.client.ui.CaretBalloon
import io.github.safeuq.ideate.client.ui.InformationHint
import io.github.safeuq.ideate.client.ui.LocalIcons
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
  ) { tip, lineHeight ->
    val y = if (hint.isAbove) tip.y else tip.y + lineHeight
    BackendHintView(hint, IntOffset(tip.x, y), lineHeight, hint.isAbove, session)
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
) {
  if (hint.timeout > 0)
    LaunchedEffect(hint) {
      delay(hint.timeout.toLong())
      session.hideHint(hint)
    }
  AppPopup(
    PopupPlacement(corner, lineHeight, above),
    onDismissRequest = {
      if (hint.goesWith(BeHintDisplayFlags.HideByAnyKey)) session.hideHint(hint)
    },
    focusable = false,
  ) {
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
  AppPopup(
    BalloonPosition(tip, pointer, balloon.isAbove, lineHeight),
    onDismissRequest = { if (settings.hideOnClickOutside) session.hideBalloon(balloon) },
    focusable = false,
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
        )
        // BalloonPopupBuilderImpl.myContentInsets
        .padding(2.dp),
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
