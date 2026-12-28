package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.dockedFrame
import io.github.safeuq.ideate.client.ui.theme.Islands

/** A change popup button: its icon (new UI), its name and whether it can be pressed. */
internal class ChangePopupButton(
  val iconPath: String,
  val name: String,
  val enabled: Boolean,
  val onClick: () -> Unit,
)

/**
 * IntelliJ's `LineStatusMarkerPopupPanel` as JetBrains Client builds it
 * (`FrontendVcsGutterMarkRenderer.showHintAt`): the toolbar at the top left, in its own border
 * (open at the bottom when the editor block follows) with insets 3, 8, 3, 10 (new UI); under it the
 * old text in a plain editor-like block (a 1 border, 2 inside, `CHANGED_LINES_POPUP` background).
 * An added range has no old text, so the popup is the toolbar alone. Docked ([LocalDock]) it has a
 * [dockedFrame] instead of the borders, and a long text scrolls.
 */
@Composable
internal fun ChangeMarkerPopup(
  buttons: List<ChangePopupButton>,
  rows: List<String>,
  scheme: EditorScheme,
  textStyle: TextStyle,
  lineHeight: Float,
) {
  val density = LocalDensity.current
  val border = Islands.color("VersionControl.MarkerPopup.borderColor")
  val toolbarBackground = Islands.color("VersionControl.MarkerPopup.Toolbar.background")
  val editorBackground =
    Color(
      scheme.color("CHANGED_LINES_POPUP") ?: scheme.color("CARET_ROW_COLOR") ?: scheme.background,
    )
  val hasEditor = rows.isNotEmpty()
  val dock = LocalDock.current
  val lastBackground = if (hasEditor) editorBackground else toolbarBackground
  Column(if (dock == null) Modifier else Modifier.dockedFrame(dock, lastBackground, border)) {
    Row(
      Modifier.then(if (dock == null) Modifier else Modifier.fillMaxWidth())
        .background(toolbarBackground)
        .drawBehind {
          if (dock != null) return@drawBehind
          // customLine(border, 1, 1, isEditorVisible ? 0 : 1, 1): no bottom line over the editor.
          val stroke = 1.dp.toPx()
          drawRect(border, size = size.copy(height = stroke))
          drawRect(border, size = size.copy(width = stroke))
          drawRect(border, Offset(size.width - stroke, 0f), size.copy(width = stroke))
          if (!hasEditor)
            drawRect(border, Offset(0f, size.height - stroke), size.copy(height = stroke))
        }
        .padding(start = 9.dp, top = 4.dp, end = 11.dp, bottom = if (hasEditor) 3.dp else 4.dp)
        // The toolbar component's own empty border (3, 0).
        .padding(vertical = 3.dp),
    ) {
      buttons.forEach { button ->
        IconButton(button.iconPath, button.name, button.onClick, enabled = button.enabled)
      }
    }
    if (hasEditor) {
      Column(
        if (dock == null)
          Modifier.widthIn(min = 1.dp)
            .border(1.dp, border)
            .background(editorBackground)
            .padding(1.dp + 2.dp)
        else
          Modifier.fillMaxWidth()
            .topLine(border)
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .padding(1.dp + 2.dp),
      ) {
        val rowHeight = with(density) { lineHeight.toDp() }
        rows.forEach { row ->
          BasicText(
            row,
            Modifier.height(rowHeight),
            style = textStyle.copy(color = Color(scheme.foreground)),
            softWrap = false,
          )
        }
      }
    }
  }
}

private fun Modifier.topLine(color: Color) = drawWithContent {
  drawContent()
  drawRect(color, size = size.copy(height = 1.dp.toPx()))
}

/**
 * The editor block's left inset (1 border + 2), so the old text lines up with the editor's text.
 */
internal val CHANGE_POPUP_TEXT_INSET = 3.dp
