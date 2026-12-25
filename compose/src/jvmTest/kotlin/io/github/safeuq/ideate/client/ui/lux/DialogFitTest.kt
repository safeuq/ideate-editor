package io.github.safeuq.ideate.client.ui.lux

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/40
 *
 * A wide backend dialog shrinks to fit the screen but never below the readable 0.75.
 */
class DialogFitTest {
  @Test
  fun keepsDialogsThatFitWhole() {
    assertEquals(1f, dialogFit(395f, 358))
  }

  @Test
  fun shrinksSlightlyWiderDialogsToFit() {
    assertEquals(395f / 440, dialogFit(395f, 440))
  }

  @Test
  fun neverShrinksBelowReadable() {
    assertEquals(LEAST_FIT, dialogFit(395f, 1920))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/814
   *
   * Go to Line in a window 413 dp wide lost its OK button at 150 %: a zoomed dialog shrinks until
   * its text is as small as without the zoom, not less.
   */
  @Test
  fun aZoomedDialogShrinksFurther() {
    val room = 413 / 1.5f - 16
    assertEquals(room / 350, dialogFit(room, 350, leastFit(1.5f)))
    assertEquals(LEAST_FIT, dialogFit(200f, 1920, leastFit(0.7f)))
  }

  @Test
  fun keepsUnsizedDialogsWhole() {
    assertEquals(1f, dialogFit(395f, 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/887
   *
   * A dialog that would be cut off even at the least scale gets the window's width; any other keeps
   * the width it asks for.
   */
  @Test
  fun onlyADialogThatWouldBeCutOffIsNarrowed() {
    assertEquals(397, DialogWidths(397f, LEAST_FIT).widthFor(555))
    assertEquals(344, DialogWidths(344f, LEAST_FIT).widthFor(555))
    assertEquals(440, DialogWidths(397f, LEAST_FIT).widthFor(440))
    assertEquals(555, DialogWidths(1384f, LEAST_FIT).widthFor(555))
  }
}
