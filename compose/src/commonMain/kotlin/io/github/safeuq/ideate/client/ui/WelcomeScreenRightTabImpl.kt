package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/** IntelliJ's `FeatureButtonModel`: one button of the welcome project's empty editor area. */
internal data class FeatureButtonModel(
  val text: String,
  val iconPath: String,
  val featureKey: String,
)

/**
 * The feature JetBrains Client runs itself (`IdeaTerminalFeatureFrontend`): the Terminal window.
 */
internal const val TERMINAL_FEATURE_KEY = "terminal.toolwindow"

/** `IdeaWelcomeRightTabContentProvider.getFeatureButtonModels`, with the New UI icons. */
internal val IDEA_FEATURE_BUTTONS =
  listOf(
    FeatureButtonModel("New Markdown File", "expui/fileTypes/markdown.svg", "New.Markdown.File"),
    FeatureButtonModel("Open File", "expui/general/open.svg", "Open.File"),
    FeatureButtonModel("Open Terminal", "expui/fileTypes/shell.svg", TERMINAL_FEATURE_KEY),
  )

/** Gap between drawn buttons: the grid's cell gap 10 plus the buttons' border insets 3 + 3. */
private val FEATURE_GAP = 16.dp

/**
 * `WelcomeScreenRightTabImpl.createFeatureGrid`: the buttons in one row, wrapping when the window
 * is narrow (IntelliJ counts `getButtonsPerRow` instead).
 */
@Composable
internal fun FeatureGrid(
  models: List<FeatureButtonModel>,
  onClick: (FeatureButtonModel) -> Unit,
) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(FEATURE_GAP, Alignment.CenterHorizontally),
    verticalArrangement = Arrangement.spacedBy(FEATURE_GAP),
  ) {
    for (model in models) DisclosureButton(model.text, model.iconPath) { onClick(model) }
  }
}

/**
 * IntelliJ's `DisclosureButton` (`DarculaDisclosureButtonUI`) without the arrow, as the welcome
 * grid uses it: the fill, with the hover or pressed overlay drawn over it.
 */
@Composable
internal fun DisclosureButton(text: String, iconPath: String, onClick: () -> Unit) {
  val interactionSource = remember { MutableInteractionSource() }
  val hovered by interactionSource.collectIsHoveredAsState()
  val pressed by interactionSource.collectIsPressedAsState()
  val shape = RoundedCornerShape(8.dp)
  val overlay =
    when {
      pressed -> Islands.color("DisclosureButton.pressedOverlay")
      hovered -> Islands.color("DisclosureButton.hoverOverlay")
      else -> Color.Transparent
    }
  Row(
    Modifier.height(48.dp)
      .widthIn(min = 72.dp)
      .background(Islands.color("DisclosureButton.defaultBackground"), shape)
      .background(overlay, shape)
      .clickable(interactionSource, indication = null, role = Role.Button, onClick = onClick)
      .padding(start = 14.dp, end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    LocalIcons.current.painter(iconPath)?.let { Image(it, null, Modifier.size(16.dp)) }
    Spacer(Modifier.size(12.dp))
    BasicText(text, style = LocalClientFonts.current.label(Islands.text), maxLines = 1)
  }
}

/** Space under the footer and between the grid and the footer (`WelcomeScreenRightTabImpl`). */
private val FOOTER_GAP = 16.dp

/** `ComboBoxInfoPanelAction`'s `JBUI.Borders.emptyRight(16)` after every combo but the last. */
private val FOOTER_ITEM_GAP = 16.dp

/**
 * IntelliJ's `WelcomeScreenRightTabImpl`: the welcome project's empty editor area, the feature grid
 * centred in the height above the footer and the footer 16 above the bottom, both centred
 * horizontally. As its layout manager: `topY = max(0, (height - footerHeight - 16 - gridHeight) /
 * 2)`, `bottomY = max(height - footerHeight - 16, topY + gridHeight + 16)`.
 */
@Composable
internal fun WelcomeScreenRightTab(
  models: List<FeatureButtonModel>,
  modifier: Modifier = Modifier,
  onFeatureClick: (FeatureButtonModel) -> Unit,
) {
  Layout(
    content = {
      FeatureGrid(models, onFeatureClick)
      Footer()
    },
    modifier = modifier,
  ) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val grid = measurables[0].measure(loose)
    val footer = measurables[1].measure(loose)
    val width = constraints.maxWidth
    val height =
      if (constraints.maxHeight == Constraints.Infinity)
        grid.height + footer.height + 3 * FOOTER_GAP.roundToPx()
      else constraints.maxHeight
    val gap = FOOTER_GAP.roundToPx()
    val topY = maxOf(0, (height - footer.height - gap - grid.height) / 2)
    val bottomY = maxOf(height - footer.height - gap, topY + grid.height + gap)
    layout(width, height) {
      grid.place((width - grid.width) / 2, topY)
      footer.place((width - footer.width) / 2, bottomY)
    }
  }
}

/**
 * `WelcomeScreenRightTabImpl.createFooter`: one toolbar row of the footer models' combos. Ideate
 * leaves out Plugins (no client plugins), so the row is Theme ▾ then Keymap ▾
 * (docs/plans/welcome-theme-keymap.md).
 */
@Composable
private fun Footer() {
  val themeModel = remember { WelcomeScreenRightTabComboBoxModel.ThemeModel() }
  val keymapModel = remember { WelcomeScreenRightTabComboBoxModel.KeymapModel() }
  val items: List<@Composable (Modifier) -> Unit> =
    listOf(
      { itemModifier ->
        ComboBoxInfoPanelAction(
          IdeateBundle.message("welcome.theme"),
          WelcomeScreenRightTabComboBoxModel.ThemeModel.getIcon(),
          themeModel,
          itemModifier,
        )
      },
      { itemModifier ->
        ComboBoxInfoPanelAction(
          IdeateBundle.message("welcome.keymap"),
          WelcomeScreenRightTabComboBoxModel.KeymapModel.ICON,
          keymapModel,
          itemModifier,
        )
      },
    )
  Row(verticalAlignment = Alignment.CenterVertically) {
    items.forEachIndexed { index, item ->
      item(if (index < items.lastIndex) Modifier.padding(end = FOOTER_ITEM_GAP) else Modifier)
    }
  }
}

/**
 * IntelliJ's `ComboBoxInfoPanelAction`, an `ExpandableComboAction` drawn as a `ToolbarComboButton`
 * ([ToolbarDropdown]): the icon, [prefix] plus the current item's name, the chevron. A click opens
 * `createPopup()`'s list (`BaseListPopupStep` with speed search, the current item selected) under
 * the combo, or above it when there is no room below (`showUnderneathOf`).
 */
@Composable
internal fun ComboBoxInfoPanelAction(
  prefix: String,
  iconPath: String,
  model: WelcomeScreenRightTabComboBoxModel<*>,
  modifier: Modifier = Modifier,
) {
  val icons = LocalIcons.current
  var open by remember { mutableStateOf(false) }
  Box(modifier) {
    ToolbarDropdown(Modifier, height = null, selected = open, onClick = { open = true }) {
      icons.painter(iconPath)?.let { Image(it, null, Modifier.size(16.dp)) }
      Spacer(Modifier.size(6.dp))
      BasicText(
        prefix + model.itemNames().getOrElse(model.currentItemIndex()) { "" },
        style = LocalClientFonts.current.label(Islands.text),
        maxLines = 1,
      )
      // ToolbarComboButton's BEFORE_CHEVRON_GAP.
      Spacer(Modifier.size(2.dp))
      icons.painter("expui/general/chevronDown.svg")?.let { Image(it, null, Modifier.size(16.dp)) }
    }
    if (open) {
      val list = remember {
        PopupList(
            model.itemNames().map { name -> PopupRow(null, name) },
            listPopup = true,
            searchEnabled = true,
          )
          .also { it.selected = model.currentItemIndex() }
      }
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { open = false }) {
        ClientListPopupView(
          list,
          onChoose = { row ->
            val index = list.rows.indexOf(row)
            if (index != model.currentItemIndex()) model.setByIndex(index, row.text)
            open = false
          },
          onCancel = { open = false },
        )
      }
    }
  }
}
