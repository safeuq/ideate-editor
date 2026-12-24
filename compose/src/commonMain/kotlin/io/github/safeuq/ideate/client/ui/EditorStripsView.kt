package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorStrip
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.lux.luxDensity
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.math.ceil

/**
 * What the backend paints over or under a file's text, each as high as it asks for
 * (`EditorComposite`'s top and bottom components). IntelliJ cuts a note's text where the window is
 * too narrow for it. In the phone's layout ([scrollsSideways]) the strip keeps the width it wants
 * and scrolls instead (D79), e.g. 716 wide in a window of 411: it starts at the text, and a swipe
 * to the left shows the links.
 */
@Composable
internal fun EditorStrips(
  strips: List<EditorStrip>,
  state: SessionState,
  session: ClientSession,
  scrollsSideways: Boolean,
  places: EditorPlaces,
) {
  for ((_, panel) in strips) key(panel.id) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val wanted = luxSize(panel.preferredWidth)
      val scrolls = scrollsSideways && wanted > maxWidth
      val scroll = rememberScrollState()
      val row = remember { TabRowScroll().also { it.scroll = scroll } }
      if (scrolls)
        DisposableEffect(row) {
          places.strips += row
          onDispose { places.strips -= row }
        }
      LuxPaneView(
        panel,
        state,
        onResize = { x, y, width, height ->
          session.resizeEditorStrip(panel.id, x, y, width, height)
        },
        onRepaint = { session.repaintEditorStrip(panel.id) },
        send = { event -> session.editorStripEvent(panel.id, event) },
        session = session,
        modifier =
          (if (scrolls)
              Modifier.fillMaxWidth()
                .onGloballyPositioned { row.bounds = it.boundsInRoot() }
                .thinScrollBar(scroll)
                .horizontalScroll(scroll)
                .width(wanted)
            else Modifier.fillMaxWidth())
            .height(luxSize(panel.preferredHeight)),
      )
    }
  }
}

/** [units] backend pixels, up to the next whole pixel: `paneArea` rounds down, 716 stays 716. */
@Composable
private fun luxSize(units: Int): Dp =
  with(LocalDensity.current) { ceil(units * luxDensity(this).density).toDp() }

/**
 * IntelliJ's thin scroll bar (`ThinScrollBarUI`: 3 high, no track) over the content's bottom edge.
 * It always shows, and in the color of a hovered thumb, as a finger never hovers.
 */
private fun Modifier.thinScrollBar(scroll: ScrollState): Modifier = drawWithContent {
  drawContent()
  val contentWidth = size.width + scroll.maxValue
  val height = 3.dp.toPx()
  drawRect(
    Islands.color("ScrollBar.Transparent.hoverThumbColor"),
    topLeft = Offset(size.width * scroll.value / contentWidth, size.height - height),
    size = Size(size.width * size.width / contentWidth, height),
  )
}
