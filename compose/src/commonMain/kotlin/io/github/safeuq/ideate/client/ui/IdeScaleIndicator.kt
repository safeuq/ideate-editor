package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlinx.coroutines.delay

/**
 * The new zoom at the bottom of a project's window, after Zoom In, Zoom Out and Reset but not after
 * the list (`IdeScaleIndicatorManager`, `IdeScaleIndicator`): "Zoom to 125%" and the way back. It
 * goes after 4 s, or once the pointer has left it.
 */
@Composable
internal fun IdeScaleIndicator() {
  val step = IdeScale.indicated
  // A window opened later doesn't show the last step again.
  var closed by remember { mutableIntStateOf(step) }
  if (closed == step) return
  val hover = remember { MutableInteractionSource() }
  val hovered by rememberUpdatedState(hover.collectIsHoveredAsState().value)
  LaunchedEffect(step) {
    delay(4_000)
    while (hovered) delay(1_000)
    closed = step
  }
  // IntelliJ doesn't zoom this distance.
  Box(Modifier.fillMaxSize().padding(bottom = 50.dp / IdeScale.factor), Alignment.BottomCenter) {
    Row(
      Modifier.testTag("ide-scale-indicator")
        .semantics { liveRegion = LiveRegionMode.Polite }
        .hoverable(hover)
        .dialogBalloon(
          Islands.color("Panel.background"),
          Islands.color("Editor.Toolbar.borderColor"),
          pointerLength = 0.dp,
          pointerWidth = 0.dp,
          arc = 3.dp,
        )
        .padding(6.dp),
      Arrangement.spacedBy(18.dp),
    ) {
      BasicText(
        IdeateBundle.message("ide.scale.indicator.current.scale.format", IdeScale.percent),
        style = LocalClientFonts.current.label(Islands.text),
      )
      if (IdeScale.isOn("ResetIdeScaleAction"))
        Link(
          IdeateBundle.message("ide.scale.indicator.reset.scale.format", IdeScale.DEFAULT),
          { IdeScale.perform("ResetIdeScaleAction") },
          // The editor keeps the keys (`setRequestFocus(false)`).
          Modifier.focusProperties { canFocus = false },
        )
    }
  }
}
