package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.GutterIcon
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The three "off means empty" settings of EditorView: sticky lines, fold anchors and gutter icons
 * each fall back to nothing when their setting is off (EditorSettingsExternalizable.java:88, :93;
 * EditorGutterComponentImpl.java:1262).
 */
class ShownSettingsTest {

  // The class body of StickyLinesTest's fixtures: class 2..100, method 4..30, an if 10..20; all
  // reach a scroll of 12 lines, so stickyPanel pins all three at that offset.
  private val scopes =
    listOf(StickyScope(2, 100, 41), StickyScope(4, 30, 80), StickyScope(10, 20, 200))

  @Test
  fun stickyLinesFollowTheirSetting() {
    val lineHeight = 20f
    val editorHeight = 800f
    val scrollY = 12 * lineHeight
    // Shown with limit 5: all three scopes pin (as
    // StickyLinesTest.pinsTheEnclosingScopesOuterFirst).
    assertEquals(
      3,
      stickyPanelShown(true, scopes, scrollY, lineHeight, editorHeight, limit = 5).lines.size,
    )
    // Shown with limit 1: one line pins.
    assertEquals(
      1,
      stickyPanelShown(true, scopes, scrollY, lineHeight, editorHeight, limit = 1).lines.size,
    )
    // Not shown: the empty panel, whatever the scopes.
    assertEquals(
      StickyPanel.EMPTY,
      stickyPanelShown(false, scopes, scrollY, lineHeight, editorHeight, limit = 5),
    )
  }

  @Test
  fun foldAnchorsFollowTheirSetting() {
    // A region over lines 0..9 (lineOf: offset / 10): an anchor on line 0.
    val region = FoldRegion(1, 0, 100, "{...}", expanded = false)
    val regions = listOf(region)
    val lineOf = { offset: Int -> offset / 10 }
    assertEquals(mapOf(0 to region), foldAnchorsShown(true, regions, lineOf))
    assertEquals(emptyMap<Int, FoldRegion>(), foldAnchorsShown(false, regions, lineOf))
  }

  @Test
  fun gutterIconsFollowTheirSetting() {
    val icon = GutterIcon(40, listOf("run.svg"), id = 17)
    val icons = listOf(icon)
    val rowOf = { offset: Int -> offset / 10 }
    // Shown: the icon's row (4) has it.
    assertEquals(mapOf(4 to icons), gutterIconsShown(true, icons, rowOf))
    assertEquals(emptyMap<Int, List<GutterIcon>>(), gutterIconsShown(false, icons, rowOf))
  }
}
