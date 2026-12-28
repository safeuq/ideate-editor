package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorTab
import io.github.safeuq.ideate.client.session.PictureFile
import io.github.safeuq.ideate.client.session.PreviewKind
import io.github.safeuq.ideate.client.session.PreviewLayout
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TabPreview
import io.github.safeuq.ideate.client.session.editorIn
import io.github.safeuq.ideate.client.session.previewOf
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.SplitSide
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlinx.coroutines.delay

/**
 * `TextEditorWithPreview`: the text [editor] of [tab] and, for a file that has one, its preview. A
 * file without a preview goes through here too, so that the editor stays the same one when the tab
 * changes.
 */
@Composable
internal fun TextEditorWithPreviewView(
  tab: EditorTab,
  state: SessionState,
  session: ClientSession,
  places: EditorPlaces,
  isNarrow: Boolean,
  /** The soft keyboard leaves no room for both: only the text is seen. */
  isCrowded: Boolean,
  /** The preview has it when it is alone: the keys must not reach a text nobody sees. */
  focus: FocusRequester,
  editor: @Composable () -> Unit,
) {
  val preview = state.previewOf(tab)
  val layout = preview?.layout(isNarrow) ?: PreviewLayout.EDITOR
  // `TextEditorWithPreview.setLayout`: the focus goes to what is shown now.
  val shownFirst = remember(tab) { layout }
  LaunchedEffect(tab, layout) { if (layout != shownFirst) focus.requestFocus() }
  val proportion = state.previewDefaults.proportion
  val firstProportion = remember { proportion }
  LaunchedEffect(proportion) {
    if (proportion == firstProportion) return@LaunchedEffect
    // Written once the drag rests.
    delay(300)
    session.savePreviewDefaults()
  }
  SplitPane(
    stacked = isNarrow || preview?.isStacked == true,
    proportion,
    session::movePreviewDivider,
    Modifier.fillMaxSize(),
    gap = 1.dp,
    gapColor =
      state.scheme?.color("PREVIEW_BORDER_COLOR")?.let { Color(it) }
        ?: Islands.color("Panel.background"),
    only =
      when {
        layout == PreviewLayout.PREVIEW -> SplitSide.SECOND
        layout == PreviewLayout.EDITOR || isCrowded -> SplitSide.FIRST
        else -> null
      },
    first = { if (layout != PreviewLayout.PREVIEW) editor() },
    second = {
      if (layout != PreviewLayout.EDITOR)
        key(tab) {
          FilePreview(
            tab,
            state,
            session,
            places,
            if (layout == PreviewLayout.PREVIEW) Modifier.focusRequester(focus).focusable()
            else Modifier,
          )
        }
    },
  )
}

@Composable
private fun FilePreview(
  tab: EditorTab,
  state: SessionState,
  session: ClientSession,
  places: EditorPlaces,
  modifier: Modifier,
) {
  val file = state.editorIn(tab.window, tab.path) ?: return
  val scheme = state.scheme ?: return
  when (PreviewKind.of(tab.path)) {
    PreviewKind.MARKDOWN ->
      MarkdownView(
        file.text,
        tab.path,
        scheme,
        remember(session, state.project.shownProject) {
          PreviewFiles(state.project.shownProject.orEmpty(), session::readPreviewPicture) {
            path,
            fragment ->
            if (fragment.isNullOrEmpty()) session.open(path)
            else {
              if (PreviewKind.of(path) == PreviewKind.MARKDOWN)
                places.of(path).headingToShow = fragment
              session.openAtFragment(path, fragment)
            }
          }
        },
        file.highlights,
        modifier,
        places.of(tab.path)::topOffset,
        places.of(tab.path).headingToShow,
        { places.of(tab.path).headingToShow = null },
      )
    PreviewKind.SVG ->
      PictureView(PictureFile.Svg(file.text), scheme, places.ofPicture(tab.path), modifier)
    null -> {}
  }
}

/** `ChangePreviewLayoutAction`: the three layouts, at the right end of the tab row. */
@Composable
internal fun PreviewLayoutSwitch(
  preview: TabPreview,
  isNarrow: Boolean,
  modifier: Modifier = Modifier,
  onChoose: (PreviewLayout) -> Unit,
) {
  Row(modifier) {
    for (layout in PreviewLayout.entries) {
      val (icon, name) =
        when (layout) {
          PreviewLayout.EDITOR ->
            "expui/general/editorOnly.svg" to IdeateBundle.message("preview.editor.only")
          PreviewLayout.EDITOR_AND_PREVIEW ->
            (if (isNarrow || preview.isStacked) "expui/general/editorPreviewVertical.svg"
            else "expui/general/editorPreview.svg") to
              IdeateBundle.message("preview.editor.and.preview")
          PreviewLayout.PREVIEW ->
            "expui/general/previewOnly.svg" to IdeateBundle.message("preview.only")
        }
      HelpTooltip(name, TooltipAlignment.BOTTOM) {
        IconButton(
          icon,
          name,
          onClick = { onChoose(layout) },
          modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
          size = 22.dp,
          selected = layout == preview.layout(isNarrow),
        )
      }
    }
  }
}
