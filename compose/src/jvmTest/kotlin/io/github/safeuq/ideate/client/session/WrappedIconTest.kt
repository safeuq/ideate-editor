package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.IconWithOverlayModel
import com.jetbrains.rd.ide.model.ImageIconModel
import com.jetbrains.rd.ide.model.ImageIconModelId
import com.jetbrains.rd.ide.model.OffsetIconModel
import kotlin.test.Test
import kotlin.test.assertEquals

/** [ClientSession.iconPaths] for icons the backend wraps in something else. */
class WrappedIconTest {
  private fun image(path: String) =
    ImageIconModel(ImageIconModelId(1, path, "", ""), 16, 16, 0, null)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/51
   *
   * A tool window button's icon that the backend sends with an overlay or an offset shows the icon
   * inside, e.g. Problems with its error overlay still draws the Problems icon.
   */
  @Test
  fun aWrappedIconShowsTheIconInside() {
    val problems = image("expui/toolwindows/problems.svg")
    val overlay = IconWithOverlayModel(problems, image("expui/status/error.svg"))
    assertEquals(listOf("expui/toolwindows/problems.svg"), ClientSession.iconPaths(overlay))
    assertEquals(
      listOf("expui/toolwindows/problems.svg"),
      ClientSession.iconPaths(OffsetIconModel(2, problems)),
    )
  }
}
