package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.AnalysisState
import io.github.safeuq.ideate.client.session.DaemonStatus
import io.github.safeuq.ideate.client.session.StatusItem
import kotlin.test.Test
import kotlin.test.assertEquals

/** Bug: https://github.com/safeuq/ideate-editor/issues/657 */
class InspectionsIconTest {
  private val warning = StatusItem("WARNING", listOf("warning.svg"), 2, "2 warnings")

  @Test
  fun theMostSevereProblemsIconComesFirst() {
    val error = StatusItem("ERROR", listOf("error.svg"), 1, "1 error")
    val running = DaemonStatus(AnalysisState.RUNNING, "")
    assertEquals("error.svg", statusIconPath(listOf(error, warning), running))
  }

  @Test
  fun withoutAProblemItIsTheAnalysisState() {
    fun icon(state: AnalysisState, items: List<StatusItem> = emptyList()) =
      statusIconPath(items, DaemonStatus(state, "")).substringAfterLast('/')
    assertEquals("inspectionsOK.svg", icon(AnalysisState.FINISHED))
    assertEquals("inspectionsEye.svg", icon(AnalysisState.RUNNING))
    assertEquals("inspectionsPause.svg", icon(AnalysisState.PAUSED))
    // Old problems don't count when the analysis is off.
    assertEquals("inspectionsTrafficOff.svg", icon(AnalysisState.OFF, listOf(warning)))
  }
}
