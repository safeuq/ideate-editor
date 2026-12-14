package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.BackendDaemonStateEnum
import com.jetbrains.rd.ide.model.HeavyProcessTypeModel
import kotlin.test.Test
import kotlin.test.assertEquals

/** The corner counter's texts and hover popup, as JetBrains Client's TrafficLightRenderer. */
class CounterStatusTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Daemon states map as frontend traffic light renderer.
   */
  @Test
  fun daemonStatesMapAsFrontendTrafficLightRenderer() {
    fun analysis(state: BackendDaemonStateEnum?) = daemonStatus(state, null, null).analysis
    // The client counts IN_PROGRESS_GLOBAL as finished and INVALIDATED as running.
    assertEquals(AnalysisState.FINISHED, analysis(BackendDaemonStateEnum.IN_PROGRESS_GLOBAL))
    assertEquals(AnalysisState.RUNNING, analysis(BackendDaemonStateEnum.INVALIDATED))
    assertEquals(AnalysisState.RUNNING, analysis(BackendDaemonStateEnum.IN_PROGRESS_LOCAL))
    assertEquals(AnalysisState.FINISHED, analysis(BackendDaemonStateEnum.UP_TO_DATE))
    assertEquals(AnalysisState.OFF, analysis(BackendDaemonStateEnum.UNSUPPORTED))
    assertEquals(DaemonStatus(), daemonStatus(null, "x", null))
    assertEquals(
      DaemonStatus(AnalysisState.PAUSED, "Code analysis suspended", "Indexing…"),
      daemonStatus(BackendDaemonStateEnum.SUSPENDED, null, HeavyProcessTypeModel.INDEXING),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Text status replaces the icon without items.
   */
  @Test
  fun textStatusReplacesTheIconWithoutItems() {
    assertEquals("Analyzing…", ProblemsView.textStatus(DaemonStatus(AnalysisState.RUNNING, "")))
    assertEquals("Paused…", ProblemsView.textStatus(DaemonStatus()))
    assertEquals("Syncing…", ProblemsView.textStatus(DaemonStatus(heavyProcess = "Syncing…")))
    assertEquals("OFF", ProblemsView.textStatus(DaemonStatus(AnalysisState.OFF, "")))
    assertEquals(null, ProblemsView.textStatus(DaemonStatus(AnalysisState.FINISHED, "")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Count message fills the choice template.
   */
  @Test
  fun countMessageFillsTheChoiceTemplate() {
    val template = "{0, choice, 1#{0} error|2#{0} errors}"
    assertEquals("1 error", ProblemsView.countMessage(template, 1))
    assertEquals("7 errors", ProblemsView.countMessage(template, 7))
    assertEquals("3 typos", ProblemsView.countMessage("{0} typos", 3))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Popup lines follow traffic light popup.
   */
  @Test
  fun popupLinesFollowTrafficLightPopup() {
    val items =
      listOf(
        StatusItem("E", emptyList(), 2, "2 errors"),
        StatusItem("W", emptyList(), 1, "1 warning"),
      )
    assertEquals(
      listOf("2 errors, 1 warning"),
      ProblemsView.popupLines(items, DaemonStatus(AnalysisState.FINISHED, "")),
    )
    assertEquals(
      listOf("Performing code analysis", "2 errors, 1 warning found so far"),
      ProblemsView.popupLines(items, DaemonStatus(AnalysisState.RUNNING, "")),
    )
    assertEquals(
      listOf("No problems found"),
      ProblemsView.popupLines(emptyList(), DaemonStatus(AnalysisState.FINISHED, "")),
    )
    assertEquals(
      listOf("Code analysis has been suspended", "Loading solution components"),
      ProblemsView.popupLines(emptyList(), DaemonStatus()),
    )
  }
}
