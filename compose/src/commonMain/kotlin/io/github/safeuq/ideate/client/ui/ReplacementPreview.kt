package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/**
 * What the current match in [text] would become, or null for no balloon
 * (`LivePreview.showReplacementPreview`): only with the replace row and Regex on, a search that is
 * up to date and a replacement that is well formed and not the replace field's text as it stands.
 */
internal fun replacementPreview(find: FindBarState, text: String): String? {
  val match = find.current ?: return null
  if (!find.open || !find.replaceOpen || !find.options.regex) return null
  if (find.searched != find.options || find.resultIn != text) return null
  if ((find.result as? FindResult.Matches)?.ranges?.contains(match) != true) return null
  val replacement =
    replacementFor(text, match, find.options, find.replacement, find.preserveCase)
      as? Replacement.Text ?: return null
  return replacement.value.takeIf { it != find.replacement }
}

/** What [match] would become, for the balloon in a preview ([replacementInPreview]). */
data class PreviewedReplacement(
  val match: IntRange,
  val text: String,
  val isAbove: Boolean,
)

/**
 * The balloon of Replace in Files' preview, or null for none (`UsagePreviewPanel.highlight`): only
 * with Regex on, one chosen match and a well-formed replacement. It is above the match in the
 * file's last two lines (`showBalloon`).
 */
internal fun replacementInPreview(
  text: String,
  rows: List<FindInFilesRow>,
  query: FindInFilesQuery,
): PreviewedReplacement? {
  val row = rows.singleOrNull() ?: return null
  if (!query.showsReplacement) return null
  val change = replacementInFile(text, row, query) as? FileReplacement.Change ?: return null
  val end = row.navigationOffset + row.length
  return PreviewedReplacement(
    row.navigationOffset until end,
    change.newText,
    isAbove = text.indexOf('\n', end).let { it < 0 || text.indexOf('\n', it + 1) < 0 },
  )
}

/**
 * `FindInProjectUtil.setupViewPresentation`: the preview knows a replacement only with Regex on.
 */
internal val FindInFilesQuery.showsReplacement
  get() = replacement != null && regex

/** `UsagePreviewPanel.createPreviewHtml`: at most 500 characters, a tab as 4 spaces. */
internal fun previewText(replacement: String) =
  (if (replacement.length > MAX_PREVIEW) replacement.take(MAX_PREVIEW - 1) + "…" else replacement)
    .replace("\t", "    ")

private const val MAX_PREVIEW = 500

/**
 * The balloon with [replacement] (`UsagePreviewPanel.createPreviewBalloon`), its pointer's tip at
 * [tip], the middle of the match's last line's bottom. Sizes measured in JetBrains Client
 * (feature-parity-plan.md, issue 586).
 */
@Composable
internal fun ReplacementPreview(
  replacement: String,
  tip: IntOffset,
  editorStyle: TextStyle,
  isAbove: Boolean = false,
) {
  val pointer = remember { BalloonPointer() }
  AppPopup(BalloonPosition(tip, pointer, isAbove), focusable = false) {
    val color = Color(if (LafManager.currentTheme.isDark) 0xFFC8C8C8 else 0xFFF0F0F0)
    val balloon =
      Modifier.dialogBalloon(
          GRAPHITE,
          GRAPHITE,
          pointerAtBottom = pointer.atBottom,
          pointerLength = 10.dp,
          pointerWidth = 14.dp,
          arc = 4.dp,
          pointerX = pointer.x,
        )
        .padding(5.dp)
    if (replacement.isEmpty())
      BasicText(
        "<" + IdeateBundle.message("live.preview.empty.string") + ">",
        balloon,
        style = LocalClientFonts.current.uiWrappedText(color = color),
      )
    else
      BasicText(
        previewText(replacement),
        balloon.padding(vertical = 6.dp),
        style =
          editorStyle.copy(
            color = color,
            // Swing's line box: 18 high for the 13 high editor font.
            lineHeight = editorStyle.fontSize * (18f / 13),
            lineHeightStyle =
              LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None),
          ),
      )
  }
}

/** `IdeTooltipManager.GRAPHITE_COLOR`. */
private val GRAPHITE = Color(100, 100, 100, 230)

/** Where [BalloonPosition] put the pointer: [x] in the balloon in px, null for its middle. */
internal class BalloonPointer {
  var x by mutableStateOf<Float?>(null)
  var atBottom by mutableStateOf(false)
}

/**
 * `Balloon.Position.below`: the balloon centred under [tip]; with no room there it is above it, and
 * at the window's side it moves in while its pointer stays at [tip]. [isAbove]: above it at once,
 * or [lineHeight] px lower and below it with no room there.
 */
internal data class BalloonPosition(
  val tip: IntOffset,
  val pointer: BalloonPointer,
  val isAbove: Boolean,
  val lineHeight: Int = 0,
) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val x = anchorBounds.left + tip.x
    val y = anchorBounds.top + tip.y
    val above =
      (isAbove || y + popupContentSize.height > windowSize.height) && y >= popupContentSize.height
    val place =
      windowSize.keep(
        x - popupContentSize.width / 2,
        if (above) y - popupContentSize.height else y + lineHeight,
        popupContentSize,
      )
    pointer.x = (x - place.x).toFloat()
    pointer.atBottom = above
    return place
  }
}
