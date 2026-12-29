package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.RecentFileKind
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TabPlacement
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.editorIn
import io.github.safeuq.ideate.client.session.tabTitles
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.shortenTextWithEllipsis
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands

/** The open file in the main toolbar while the editor has no tabs, see [FilenameWidget]. */
class FilenameWidgetLook(
  val name: String,
  val iconPath: String?,
  /** The file's status colour; null: the toolbar's own. */
  val color: Color?,
  /** The other files' rows, each with its own `onChoose`. */
  val otherFiles: () -> List<PopupRow>,
  val onClose: () -> Unit,
  /** The file's path. */
  val tooltip: AnnotatedString? = null,
)

/** `FilenameToolbarWidgetAction.update`: only without tabs, and with a file to name. */
internal fun filenameWidget(
  state: SessionState,
  session: ClientSession,
  /** A file was chosen: the editor comes to the front. */
  onChosen: () -> Unit,
): FilenameWidgetLook? {
  if (state.splitters.options.placement != TabPlacement.NONE) return null
  val window = state.splitters.currentWindow
  val path = window.selected ?: return null
  val editor = state.editorIn(window.id, path) ?: return null
  val recent = state.recentFiles.byKind[RecentFileKind.RECENTLY_OPENED].orEmpty()
  val selectedId = state.recentFiles.selectedId
  return FilenameWidgetLook(
    shortenTextWithEllipsis(state.tabTitles()[path] ?: editor.name, 60, 30),
    fileIconPath(state, path),
    recent.find { it.id == selectedId }?.foreground?.color(),
    otherFiles = {
      recent
        .filter { it.id != selectedId }
        .map { file ->
          val color = file.foreground?.color()?.toArgb()?.toLong()?.and(0xFFFFFFFF)
          PopupRow(
            file.iconPath,
            file.name,
            fragments = listOfNotNull(color?.let { TextFragment(file.name, 0, it) }),
            onChoose = {
              session.openRecentFile(file)
              onChosen()
            },
          )
        }
    },
    onClose = { session.closeEditor(path, window.id) },
    tooltip = fileTooltipText(path, path == window.preview),
  )
}

/**
 * `FilenameToolbarWidgetAction`: the open file's icon and name in the middle of a [CompressingRow];
 * a click lists the files opened before, the last one first. The middle button or Shift+click
 * closes the file.
 */
@Composable
internal fun FilenameWidget(look: FilenameWidgetLook, style: TextStyle, control: Modifier) {
  val density = LocalDensity.current
  val measurer = rememberTextMeasurer()
  val icons = LocalIcons.current
  val nameStyle = look.color?.let { style.copy(color = it) } ?: style
  var open by remember { mutableStateOf<List<PopupRow>?>(null) }
  Box(
    Modifier.compressible(
      measurer,
      look.name,
      nameStyle,
      maxWidth = with(density) { NAME_WIDTH.roundToPx() },
    ),
  ) {
    ToolbarDropdown(
      control.onCloseClick { look.onClose() },
      onClick = { open = look.otherFiles().ifEmpty { null } },
      selected = open != null,
      tooltip = look.tooltip,
    ) { hover ->
      val icon = look.iconPath?.let(icons::painter)
      icon?.let {
        Image(it, null, Modifier.padding(end = 6.dp).size(16.dp))
      }
      CompressibleText(
        look.name,
        nameStyle,
        hover,
        hasIcon = icon != null,
        hasTooltip = look.tooltip == null,
      )
      icons.painter("expui/general/chevronDown.svg")?.let {
        Image(it, null, Modifier.padding(start = 2.dp).size(16.dp))
      }
    }
    open?.let { rows ->
      val list = remember(rows) { PopupList(rows, listPopup = true) }
      val height = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { open = null }) {
        ClientListPopupView(
          list,
          onChoose = { row ->
            open = null
            row.onChoose?.invoke()
          },
          onCancel = { open = null },
          // `JList.visibleRowCount`, and never more than there is room for under the toolbar.
          maximumRows = ((height - Islands.toolbarHeight - 24.dp) / 24.dp).toInt().coerceIn(1, 20),
        )
      }
    }
  }
}

/** `FilenameToolbarWidgetAction`'s widest button is 350: this is the name's part of it. */
private val NAME_WIDTH = 294.dp
