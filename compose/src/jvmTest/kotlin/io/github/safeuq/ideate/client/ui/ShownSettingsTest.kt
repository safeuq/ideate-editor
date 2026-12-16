package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.IndentGuide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/416
   *
   * Sticky lines follow their setting.
   */
  @Test
  fun stickyLinesFollowTheirSetting() {
    val lineHeight = 20f
    val editorHeight = 800f
    val scrollY = 12 * lineHeight
    // Shown with limit 5: all three scopes pin (as
    // StickyLinesTest.pinsTheEnclosingScopesOuterFirst).
    assertEquals(
      3,
      stickyPanelShown(
          true,
          scopes,
          scrollY,
          EditorCoordinateMapper(20, 1000),
          editorHeight,
          limit = 5,
        )
        .lines
        .size,
    )
    // Shown with limit 1: one line pins.
    assertEquals(
      1,
      stickyPanelShown(
          true,
          scopes,
          scrollY,
          EditorCoordinateMapper(20, 1000),
          editorHeight,
          limit = 1,
        )
        .lines
        .size,
    )
    // Not shown: the empty panel, whatever the scopes.
    assertEquals(
      StickyPanel.EMPTY,
      stickyPanelShown(
        false,
        scopes,
        scrollY,
        EditorCoordinateMapper(20, 1000),
        editorHeight,
        limit = 5,
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/416
   *
   * Fold anchors follow their setting.
   */
  @Test
  fun foldAnchorsFollowTheirSetting() {
    // A region over lines 0..9 (lineOf: offset / 10): an anchor on line 0.
    val region = FoldRegion(1, 0, 100, "{...}", expanded = false)
    val regions = listOf(region)
    val lineOf = { offset: Int -> offset / 10 }
    assertEquals(mapOf(0 to region), foldAnchorsShown(true, regions, lineOf))
    assertEquals(emptyMap<Int, FoldRegion>(), foldAnchorsShown(false, regions, lineOf))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/416
   *
   * Gutter icons follow their setting.
   */
  @Test
  fun gutterIconsFollowTheirSetting() {
    val icon = GutterIcon(40, listOf("run.svg"), id = 17)
    val icons = listOf(icon)
    val rowOf = { offset: Int -> offset / 10 }
    // Shown: the icon's row (4) has it.
    assertEquals(mapOf(4 to icons), gutterIconsShown(true, icons, rowOf))
    assertEquals(emptyMap<Int, List<GutterIcon>>(), gutterIconsShown(false, icons, rowOf))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/417
   *
   * Line number column width follows its setting.
   */
  @Test
  fun lineNumberColumnWidthFollowsItsSetting() {
    val numberWidth = 42f
    // Shown: the measured width passes through; off: the column is 0 wide.
    assertEquals(42f, lineNumberColumnWidth(true, numberWidth))
    assertEquals(0f, lineNumberColumnWidth(false, numberWidth))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/417
   *
   * Indent guides follow their setting.
   */
  @Test
  fun indentGuidesFollowTheirSetting() {
    val guide = IndentGuide(1, 2, 10)
    // The guides-by-line block: shown returns its map, off an empty one.
    val byLine = mapOf(3 to mutableListOf(guide))
    assertEquals(
      byLine,
      indentGuidesShown(true, HashMap<Int, MutableList<IndentGuide>>()) { byLine },
    )
    assertEquals(
      emptyMap<Int, MutableList<IndentGuide>>(),
      indentGuidesShown(false, HashMap<Int, MutableList<IndentGuide>>()) { byLine },
    )
    // The caret-guide block: shown returns the guide, off null.
    val caretGuide: IndentGuide? = indentGuidesShown(true, null) { guide }
    assertEquals(guide, caretGuide)
    val offGuide: IndentGuide? = indentGuidesShown(false, null) { guide }
    assertNull(offGuide)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/417
   *
   * Caret blinking follows its setting.
   */
  @Test
  fun caretBlinkingFollowsItsSetting() {
    // Blinking off: the caret stays on whatever its state (EditorSettingsExternalizable.java:80).
    assertEquals(true, caretOnAfter(false, false))
    assertEquals(true, caretOnAfter(false, true))
    // Blinking on: it toggles every periodMillis.
    assertEquals(false, caretOnAfter(true, true))
    assertEquals(true, caretOnAfter(true, false))
  }
}
