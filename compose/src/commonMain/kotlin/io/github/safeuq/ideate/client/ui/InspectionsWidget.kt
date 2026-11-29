package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.AnalysisState
import io.github.safeuq.ideate.client.session.StatusItem
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.IconButtonLook
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * IntelliJ's `TrafficLightButton` with its `NavigationGroup` (EditorMarkupModelImpl.kt): the
 * problem counts at the editor's corner.
 */
@Composable
internal fun InspectionsWidget(
  items: List<StatusItem>,
  analysis: AnalysisState,
  onToggleProblemsView: () -> Unit,
  runAction: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val pressed by interaction.collectIsPressedAsState()
  val background =
    when {
      pressed -> IconButtonLook.pressedBackground
      hovered -> IconButtonLook.hoverBackground
      else -> Color.Transparent
    }
  val icons = LocalIcons.current
  Row(
    modifier.padding(InspectionsWidgetLook.toolbarPadding),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      Modifier.heightIn(min = InspectionsWidgetLook.buttonMinHeight)
        .background(background, IconButtonLook.shape)
        .hoverable(interaction)
        .clickable(
          interactionSource = interaction,
          indication = null,
          onClick = onToggleProblemsView,
        )
        .semantics { contentDescription = "Inspections" },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (items.isNotEmpty()) {
        Row(
          Modifier.padding(
              start = InspectionsWidgetLook.startPadding,
              end = InspectionsWidgetLook.endPadding,
            )
            .alpha(
              if (analysis == AnalysisState.RUNNING) InspectionsWidgetLook.runningAlpha else 1f,
            ),
          horizontalArrangement = Arrangement.spacedBy(InspectionsWidgetLook.itemGap),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val countStyle =
            LocalClientFonts.current.label(Islands.iconTextForeground).let {
              it.copy(fontSize = (Islands.UI_FONT_SIZE - 2).sp)
            }
          for (item in items) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              item.iconPaths.firstOrNull()?.let(icons::painter)?.let { icon ->
                Image(
                  icon,
                  contentDescription = null,
                  modifier = Modifier.size(InspectionsWidgetLook.iconSize),
                )
              }
              BasicText(
                item.count.toString(),
                Modifier.padding(start = InspectionsWidgetLook.iconTextGap),
                style = countStyle,
              )
            }
          }
        }
      } else {
        // ponytail: icon only; IntelliJ adds the text "Analyzing…", "Paused", "Off" next to these
        // three
        val iconPath =
          when (analysis) {
            AnalysisState.FINISHED -> "expui/general/inspections/inspectionsOK.svg"
            AnalysisState.RUNNING -> "expui/general/inspections/inspectionsEye.svg"
            AnalysisState.PAUSED -> "expui/general/inspections/inspectionsPause.svg"
            AnalysisState.OFF -> "expui/general/inspections/inspectionsTrafficOff.svg"
          }
        icons.painter(iconPath)?.let { icon ->
          Image(
            icon,
            contentDescription = null,
            modifier =
              Modifier.padding(InspectionsWidgetLook.emptyPadding)
                .size(InspectionsWidgetLook.iconSize),
          )
        }
      }
    }
    if (items.isNotEmpty()) {
      IconButton(
        "expui/general/chevronUp.svg",
        "Previous Highlighted Error",
        { runAction("GotoPreviousError") },
        size = InspectionsWidgetLook.arrowSize,
        width = InspectionsWidgetLook.previousWidth,
        iconSize = InspectionsWidgetLook.arrowIconSize,
      )
      IconButton(
        "expui/general/chevronDown.svg",
        "Next Highlighted Error",
        { runAction("GotoNextError") },
        size = InspectionsWidgetLook.arrowSize,
        width = InspectionsWidgetLook.nextWidth,
        iconSize = InspectionsWidgetLook.arrowIconSize,
      )
    }
  }
}

/** Sizes in dp, measured on the real JetBrains Client and read from IntelliJ's sources. */
private object InspectionsWidgetLook {
  val toolbarPadding = 2.dp // the toolbar's JBUI.Borders.empty(2)
  val buttonMinHeight = 22.dp // statusIconSize 18 + insets 2 + 2 (TrafficLightButton)
  val startPadding = 7.dp // insets left 2 + LEFT_RIGHT_INDENT 5 (EditorMarkupModelImpl)
  val endPadding = 5.dp // LEFT_RIGHT_INDENT 5 (EditorMarkupModelImpl)
  val itemGap = 6.dp // INTER_GROUP_OFFSET (EditorMarkupModelImpl)
  val iconSize =
    14.dp // measured: an item is 22 wide on the real JetBrains Client (icon, 1, one digit)
  val iconTextGap = 1.dp // iconTextGap (EditorMarkupModelImpl)
  val emptyPadding = 2.dp // the single status icon's insets
  const val runningAlpha = 0.5f // translucent while the analysis runs
  val arrowSize = 22.dp // ActionToolbar.DEFAULT_MINIMUM_BUTTON_SIZE (NavigationGroup)
  val previousWidth = 21.dp // measured on the real JetBrains Client
  val nextWidth = 20.dp // measured on the real JetBrains Client
  val arrowIconSize = 16.dp
}
