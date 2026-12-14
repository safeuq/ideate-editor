package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackendPopupsSpeedSearchTest {

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/371
   *
   * Speed search matcher gc matches get count.
   */
  @Test
  fun speedSearchMatcherGcMatchesGetCount() {
    val matcher = speedSearchMatcher("gc")!!
    assertTrue(matcher.matches("getCount"), "gc should match getCount")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/371
   *
   * Speed search matcher bet matches beta and beta case.
   */
  @Test
  fun speedSearchMatcherBetMatchesBetaAndBetaCase() {
    val matcher = speedSearchMatcher("bet")!!
    assertTrue(matcher.matches("beta"), "bet should match beta")
    assertTrue(matcher.matches("Beta"), "bet should match Beta (ignore case)")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/371
   *
   * Speed search matcher xyz does not match beta.
   */
  @Test
  fun speedSearchMatcherXyzDoesNotMatchBeta() {
    val matcher = speedSearchMatcher("xyz")!!
    assertFalse(matcher.matches("beta"), "xyz should not match beta")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/371
   *
   * Speed search matcher bstar finds beta.
   */
  @Test
  fun speedSearchMatcherBStarFindsBeta() {
    val matcher = speedSearchMatcher("b*a")!!
    assertTrue(matcher.matches("beta"), "b*a should match beta")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/371
   *
   * Popup filters get type when type gc.
   */
  @Test
  fun popupFiltersGetTypeWhenTypeGc() {
    val popup =
      PopupList(
        rows =
          listOf(
            PopupRow(null, "getCount"),
            PopupRow(null, "setValue"),
            PopupRow(null, "getString"),
          ),
      )
    popup.type("gc")
    assertTrue(popup.shows(popup.rows[0]), "getCount should show")
    assertFalse(popup.shows(popup.rows[1]), "setValue should not show")
    assertFalse(popup.shows(popup.rows[2]), "getString should not show")
    assertEquals(0, popup.selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/371
   *
   * Popup empty filter shows all.
   */
  @Test
  fun popupEmptyFilterShowsAll() {
    val popup =
      PopupList(
        rows =
          listOf(
            PopupRow(null, "getCount"),
            PopupRow(null, "setValue"),
          ),
      )
    popup.type("")
    assertTrue(popup.shows(popup.rows[0]))
    assertTrue(popup.shows(popup.rows[1]))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/371
   *
   * Popup shows details text too.
   */
  @Test
  fun popupShowsDetailsTextToo() {
    val popup =
      PopupList(
        rows =
          listOf(
            PopupRow(
              null,
              "beta",
              details =
                listOf(
                  RowDetail("/project/beta-old", null),
                ),
            ),
            PopupRow(null, "alpha"),
          ),
      )
    popup.type("beta")
    assertTrue(popup.shows(popup.rows[0]), "beta text matches")
    assertEquals(0, popup.selected)
  }
}
