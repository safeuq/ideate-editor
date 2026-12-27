package io.github.safeuq.ideate.client.ui.component

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.SubMenu
import kotlin.test.Test
import kotlin.test.assertTrue

class MenuIconTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/886
   *
   * A submenu's row has the icon the backend sends, as an item's row (`ActionMenu.updateIcon`):
   * Open in Browser's globe.
   */
  @Test
  fun aSubmenusRowShowsItsIcon() {
    val globe = "expui/nodes/ppWeb.svg"
    val menu = SubMenu("Open in Browser", emptyList(), iconPath = globe)
    for (cascade in listOf(true, false)) {
      val drawn = mutableListOf<String>()
      val icons = IconProvider { path ->
        drawn += path
        ColorPainter(Color.Red)
      }
      showUi(
        400,
        300,
        {
          CompositionLocalProvider(LocalIcons provides icons) {
            Menu({ listOf(menu) }, cascade = cascade, close = {})
          }
        },
      ) {
        assertTrue(globe in drawn, "cascade = $cascade: $drawn")
      }
    }
  }
}
