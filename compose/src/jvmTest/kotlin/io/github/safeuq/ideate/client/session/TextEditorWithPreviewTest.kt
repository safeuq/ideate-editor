package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.session.PreviewLayout.EDITOR
import io.github.safeuq.ideate.client.session.PreviewLayout.EDITOR_AND_PREVIEW
import io.github.safeuq.ideate.client.session.PreviewLayout.PREVIEW
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Which layout a tab with a preview has. */
class TextEditorWithPreviewTest {
  private val one = EditorTab(0, "/p/one.md")
  private val two = EditorTab(0, "/p/two.md")
  private val picture = EditorTab(0, "/p/circle.svg")

  private val open =
    SessionState(
      splitters =
        EditorsSplitters(
          windows = mapOf(0 to EditorWindow(0, listOf(one.path, two.path, picture.path), one.path)),
        ),
    )

  private fun SessionState.layouts(isNarrow: Boolean = false) =
    listOf(one, two, picture).map { previewOf(it)?.layout(isNarrow) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A wide window starts with both, a phone with the text; a file without a preview has none.
   */
  @Test
  fun startsWithBothOrTheText() {
    assertEquals(List(3) { EDITOR_AND_PREVIEW }, open.layouts())
    assertEquals(List(3) { EDITOR }, open.layouts(isNarrow = true))
    assertNull(open.previewOf(EditorTab(0, "/p/Main.java")))
    assertNull(open.previewOf(EditorTab(0, "/p/svg")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A choice is this tab's; the open ones keep theirs and the next file of its kind starts with it.
   * The other width isn't touched.
   */
  @Test
  fun aChoiceIsThisTabsAndTheNextOnes() {
    val chosen = open.withPreviewLayout(one, PREVIEW, isNarrow = false)
    assertEquals(listOf(PREVIEW, EDITOR_AND_PREVIEW, EDITOR_AND_PREVIEW), chosen.layouts())
    assertEquals(List(3) { EDITOR }, chosen.layouts(isNarrow = true))
    assertEquals(PREVIEW, chosen.previewOf(EditorTab(0, "/p/three.md"))?.wide)
    assertEquals(EDITOR_AND_PREVIEW, chosen.previewOf(EditorTab(0, "/p/b.svg"))?.wide)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * The button of both, when it is on, turns the split of this tab only; not in a narrow window.
   */
  @Test
  fun aSecondClickTurnsTheSplit() {
    val turned = open.withPreviewLayout(one, EDITOR_AND_PREVIEW, isNarrow = false)
    assertEquals(true, turned.previewOf(one)?.isStacked)
    assertEquals(false, turned.previewOf(EditorTab(0, "/p/three.md"))?.isStacked)
    val back = turned.withPreviewLayout(one, EDITOR_AND_PREVIEW, isNarrow = false)
    assertEquals(false, back.previewOf(one)?.isStacked)
    val narrow =
      open
        .withPreviewLayout(one, EDITOR_AND_PREVIEW, isNarrow = true)
        .withPreviewLayout(one, EDITOR_AND_PREVIEW, isNarrow = true)
    assertEquals(false, narrow.previewOf(one)?.isStacked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A split takes the layout along, and a closed tab leaves nothing behind.
   */
  @Test
  fun layoutsFollowTheWindows() {
    val layouts = open.withPreviewLayout(one, PREVIEW, isNarrow = false).previewLayouts
    val split = open.splitters.split(0, one.path, stacked = false)
    val other = split.orderedWindows.last { one.path in it.paths }.id
    val followed = layouts.following(split)
    assertEquals(PREVIEW, followed[one]?.wide)
    assertEquals(PREVIEW, followed[EditorTab(other, one.path)]?.wide)
    assertEquals(emptyMap(), layouts.following(EditorsSplitters()))
  }
}
