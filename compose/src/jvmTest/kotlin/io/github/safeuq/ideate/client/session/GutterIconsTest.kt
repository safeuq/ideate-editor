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
}
