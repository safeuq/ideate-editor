package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [nextSideWeights]: "Remember size for each tool window" on, the plan's Commit/Project example.
 */
class NextSideWeightsTest {
  private val commitOnLeft = mapOf(Side.LEFT to listOf("Commit"))
  private val projectOnLeft = mapOf(Side.LEFT to listOf("Project"))

  @Test
  fun aDragIsRecordedForTheWindowShown() {
    val (weights, windowWeights) =
      nextSideWeights(
        commitOnLeft,
        commitOnLeft,
        PaneWeights(left = 0.33f),
        PaneWeights(left = 0.4f),
        emptyMap(),
      )
    assertEquals(0.4f, weights.left)
    assertEquals(mapOf("Commit" to 0.4f), windowWeights)
  }

  @Test
  fun aSwitchTakesTheNewWindowsWidthAndRecordsNothing() {
    val saved = mapOf("Commit" to 0.4f, "Project" to 0.2f)
    val (weights, windowWeights) =
      nextSideWeights(
        commitOnLeft,
        projectOnLeft,
        PaneWeights(left = 0.4f),
        PaneWeights(left = 0.4f),
        saved,
      )
    assertEquals(0.2f, weights.left)
    assertEquals(saved, windowWeights)
    // Back to Commit: 0.4 again.
    assertEquals(
      0.4f,
      nextSideWeights(projectOnLeft, commitOnLeft, weights, weights, saved).first.left,
    )
  }

  @Test
  fun aWindowWithNoSavedWidthTakesIntelliJsDefault() {
    val (weights, windowWeights) =
      nextSideWeights(
        commitOnLeft,
        projectOnLeft,
        PaneWeights(left = 0.4f),
        PaneWeights(left = 0.4f),
        mapOf("Commit" to 0.4f),
      )
    assertEquals(0.33f, weights.left)
    assertEquals(mapOf("Commit" to 0.4f), windowWeights)
  }

  @Test
  fun aDragOnASplitSideIsRecordedForBothWindows() {
    val both = mapOf(Side.LEFT to listOf("Project", "Structure"))
    val before = PaneWeights(left = 0.3f)
    val after = PaneWeights(left = 0.45f)
    val (_, recorded) =
      nextSideWeights(both, both, before, after, mapOf("Project" to 0.3f, "Structure" to 0.2f))
    assertEquals(mapOf("Project" to 0.45f, "Structure" to 0.45f), recorded)
  }
}
