package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GutterIconsTest {
  private val runIcon =
    GutterIcon(0, listOf("run.svg"), id = 17, hasLeftAction = true, hasPopupGroup = true)

  @Test
  fun actionIdIsTheClientsGutterRendererActionId() {
    assertEquals(
      "editor:LINE_MARKERS_AREA:gi=17:kd=LEFT_CLICK",
      GutterIcons.gutterActionId(GutterIcons.LEFT_CLICK, 17),
    )
  }

  @Test
  fun leftClickRunsTheLeftActionElseShowsThePopupGroup() {
    assertEquals(
      "editor:LINE_MARKERS_AREA:gi=17:kd=LEFT_CLICK",
      GutterIcons.gutterClickAction(runIcon, rightButton = false),
    )
    // The run marker: no click action, only a popup group (live, vcs-demo Main.java line 3).
    assertEquals(
      "editor:LINE_MARKERS_AREA:gi=17:kd=POPUP_GROUP",
      GutterIcons.gutterClickAction(runIcon.copy(hasLeftAction = false), rightButton = false),
    )
    assertNull(
      GutterIcons.gutterClickAction(
        runIcon.copy(hasLeftAction = false, hasPopupGroup = false),
        rightButton = false,
      ),
    )
  }

  @Test
  fun rightClickRunsTheRightActionElseShowsThePopupGroup() {
    assertEquals(
      "editor:LINE_MARKERS_AREA:gi=17:kd=RIGHT_CLICK",
      GutterIcons.gutterClickAction(runIcon.copy(hasRightAction = true), rightButton = true),
    )
    assertEquals(
      "editor:LINE_MARKERS_AREA:gi=17:kd=POPUP_GROUP",
      GutterIcons.gutterClickAction(runIcon, rightButton = true),
    )
    assertNull(
      GutterIcons.gutterClickAction(runIcon.copy(hasPopupGroup = false), rightButton = true),
    )
  }

  @Test
  fun iconsOfALineGoByKindWeightThenBackendPriorityFromItsEnd() {
    val error = GutterIcon(0, emptyList(), id = 1, kindWeight = GutterIcons.kindWeight("ErrorFix"))
    val gutterLate = GutterIcon(0, emptyList(), id = 2, kindWeight = -5, priority = listOf(0, 9))
    val gutterEarly = GutterIcon(0, emptyList(), id = 3, kindWeight = -5, priority = listOf(9, 1))
    assertEquals(
      listOf(3L, 2L, 1L),
      GutterIcons.ordered(listOf(error, gutterLate, gutterEarly)).map { it.id },
    )
  }

  @Test
  fun iconsAreaWidensForTwoIconsLikeIntelliJ() {
    assertEquals(17, GutterIcons.iconsAreaWidth(1, 14, 3))
    assertEquals(33, GutterIcons.iconsAreaWidth(2, 14, 3))
  }

  @Test
  fun leftIconsStartTwoInAndFollowEachOther() {
    assertEquals(listOf(2), GutterIcons.iconLefts(listOf("LEFT"), 14, 3, 17, -4))
    assertEquals(listOf(2, 19), GutterIcons.iconLefts(listOf("LEFT", "LEFT"), 14, 3, 33, -4))
  }

  @Test
  fun rightCenterAndLineNumbersIconsAreLaidOutAsProcessIconsRowForY() {
    // RIGHT from the area's right edge: 33 - 14.
    assertEquals(listOf(2, 19), GutterIcons.iconLefts(listOf("LEFT", "RIGHT"), 14, 3, 33, -4))
    // One CENTER icon in 17: leftSize 2, rightSize 1, (17 - 2 - 1 - 14) / 2 = 0 → x 2.
    assertEquals(listOf(2), GutterIcons.iconLefts(listOf("CENTER"), 14, 3, 17, -4))
    // CENTER between a LEFT and a RIGHT in a 60 dp area: leftSize 19, rightSize 60 - 43 + 1 = 18,
    // 19 + (60 - 19 - 18 - 14) / 2 = 23.
    assertEquals(
      listOf(2, 46, 23),
      GutterIcons.iconLefts(listOf("LEFT", "RIGHT", "CENTER"), 14, 3, 60, -4),
    )
    // LINE_NUMBERS: right-aligned in the numbers column, which ends 4 dp before the icons area.
    assertEquals(listOf(-18), GutterIcons.iconLefts(listOf("LINE_NUMBERS"), 14, 3, 17, -4))
    // No line numbers shown: LEFT.
    assertEquals(listOf(2), GutterIcons.iconLefts(listOf("LINE_NUMBERS"), 14, 3, 17, null))
  }

  @Test
  fun aHitIsTheIconNotTheGapAfterIt() {
    val lefts = listOf(2, 19)
    assertEquals(0, GutterIcons.iconIndexAt(lefts, 14, 2f))
    assertEquals(0, GutterIcons.iconIndexAt(lefts, 14, 16f))
    assertNull(GutterIcons.iconIndexAt(lefts, 14, 17.5f))
    assertNull(GutterIcons.iconIndexAt(lefts, 14, 1f))
    assertEquals(1, GutterIcons.iconIndexAt(lefts, 14, 19f))
  }

  @Test
  fun middleClickRunsTheMiddleActionOnly() {
    assertEquals(
      "editor:LINE_MARKERS_AREA:gi=17:kd=MIDDLE_CLICK",
      GutterIcons.middleClickAction(runIcon.copy(hasMiddleAction = true)),
    )
    assertNull(GutterIcons.middleClickAction(runIcon))
  }

  @Test
  fun theHandShowsAsInIntelliJ() {
    val navigation = GutterIcon(0, listOf("implemented.svg"), id = 5, isNavigatable = true)
    assertEquals(true, GutterIcons.showsHand(navigation))
    assertEquals(false, GutterIcons.showsHand(navigation.copy(isNavigatable = false)))
    // A click action alone: the arrow, unless the icon sits in the line numbers.
    assertEquals(false, GutterIcons.showsHand(runIcon))
    assertEquals(true, GutterIcons.showsHand(runIcon.copy(alignment = GutterIcons.LINE_NUMBERS)))
  }

  @Test
  fun aClickedIconsTooltipStaysHiddenUntilThePointerLeavesIt() {
    assertEquals(17L, GutterIcons.tooltipHiddenAfterMove(17L, 17L))
    assertNull(GutterIcons.tooltipHiddenAfterMove(17L, null))
    assertNull(GutterIcons.tooltipHiddenAfterMove(17L, 5L))
    assertNull(GutterIcons.tooltipHiddenAfterMove(null, 17L))
  }

  @Test
  fun rightClickOpensTheMenuOfItsArea() {
    val runIcon = GutterIcon(0, emptyList(), id = 1, hasPopupGroup = true)
    val withRight = GutterIcon(0, emptyList(), id = 2, hasRightAction = true, hasPopupGroup = true)
    val bare = GutterIcon(0, emptyList(), id = 3)
    assertEquals(GutterIcons.RightClick.ICON_ACTION, GutterIcons.rightClickMenu(withRight, true))
    assertEquals(GutterIcons.RightClick.ICON_MENU, GutterIcons.rightClickMenu(runIcon, true))
    assertEquals(GutterIcons.RightClick.NOTHING, GutterIcons.rightClickMenu(bare, true))
    assertEquals(GutterIcons.RightClick.GUTTER_MENU, GutterIcons.rightClickMenu(null, true))
    assertEquals(GutterIcons.RightClick.EDITOR_MENU, GutterIcons.rightClickMenu(null, false))
  }

  @Test
  fun lineNumbersSelectWholeLines() {
    // "a\nbb\nccc": lines start at 0, 2, 5; length 8.
    val starts = listOf(0, 2, 5)
    assertEquals(2 to 5, GutterIcons.lineNumberSelection(1, 1, starts, 8))
    assertEquals(0 to 8, GutterIcons.lineNumberSelection(0, 2, starts, 8))
    assertEquals(8 to 2, GutterIcons.lineNumberSelection(2, 1, starts, 8))
    assertEquals(5 to 8, GutterIcons.lineNumberSelection(2, 2, starts, 8))
  }
}

class PointAnchorTest {
  @Test
  fun aPopupAtTheMouseGoesToTheLastClick() {
    val click = com.jetbrains.rd.ide.model.LxPoint(437.0, 115.0)
    assertEquals(
      click,
      pointAnchor(com.jetbrains.rd.ide.model.BePopupPositionMousePositionContext(), click),
    )
    assertNull(pointAnchor(null, click))
  }
}
