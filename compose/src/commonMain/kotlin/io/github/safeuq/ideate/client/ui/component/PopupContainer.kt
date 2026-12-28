package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.theme.Islands

/**
 * The frame every IntelliJ popup has (`AbstractPopup` with its `PopupBorder`), Jewel's
 * `PopupContainer`: `Popup.background` filled, a 1 px `Popup.borderColor` line, rounded by
 * [radius]. Menus use 8 (`PopupMenu.borderCornerRadius`), the completion popup 6 (arc 12), e.g.
 * `Modifier.width(240.dp).popupContainer(8.dp)`. Docked ([LocalDock]) it is a [dockedFrame].
 */
@Composable
fun Modifier.popupContainer(radius: Dp): Modifier {
  LocalDock.current?.let {
    return dockedFrame(it, Islands.popupBackground, Islands.popupBorder)
  }
  val shape = RoundedCornerShape(radius)
  return background(Islands.popupBackground, shape).border(1.dp, Islands.popupBorder, shape)
}

/**
 * A docked popup's or dialog's frame: square, with a 1 px [line] along the upper edge only, or
 * along the lower one too when it is below a line of the code. The [background] goes on under the
 * navigation bar, the content ends above it.
 */
@Composable
internal fun Modifier.dockedFrame(dock: Dock, background: Color, line: Color): Modifier {
  val bottomBar = with(LocalDensity.current) { dock.bottomBar.toDp() }
  return background(background)
    .drawWithContent {
      drawContent()
      val edge = Size(size.width, 1.dp.toPx())
      drawRect(line, size = edge)
      if (!dock.isAtBottom) drawRect(line, Offset(0f, size.height - edge.height), edge)
    }
    .padding(bottom = bottomBar)
}
