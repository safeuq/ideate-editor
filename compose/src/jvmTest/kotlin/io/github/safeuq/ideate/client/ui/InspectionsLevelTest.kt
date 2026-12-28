package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import com.jetbrains.rd.ide.model.BackendDaemonStateEnum
import com.jetbrains.rd.ide.model.HighlightingSettingsModel
import com.jetbrains.rd.ide.model.HighlightingSettingsState
import com.jetbrains.rd.ide.model.MarkupDocumentExtension
import com.jetbrains.rd.ide.model.RdDaemonModel
import com.jetbrains.rd.ide.model.RdMarkupKey
import com.jetbrains.rd.ide.model.RdMarkupModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.AnalysisState
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DaemonStatus
import io.github.safeuq.ideate.client.session.InspectionsLevel
import io.github.safeuq.ideate.client.session.StatusItem
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * "Highlight: All Problems" in the popup of the problem counter.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/1072
 */
@OptIn(ExperimentalTestApi::class)
class InspectionsLevelTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun close() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1072
   *
   * The popup stays while its list is open, also with the pointer off it, and the choice is sent.
   */
  @Test
  fun theLinkOffersTheLevels() {
    val chosen = mutableListOf<InspectionsLevel>()
    val daemon = DaemonStatus(AnalysisState.FINISHED, "", level = InspectionsLevel.ALL)
    showUi(600, 300, { InspectionsWidget("/p/A.java", emptyList(), daemon, {}, {}, chosen::add) }) {
      val counter = onNodeWithContentDescription(IdeateBundle.message("inspections.widget"))
      counter.performMouseInput { moveTo(center) }
      mainClock.advanceTimeBy(1_000)
      onNodeWithText("Highlight: All Problems").performClick()
      mainClock.advanceTimeBy(1_000)
      onNodeWithText("Essential").assertExists()
      onNodeWithText("None").assertExists()
      onNodeWithText("Syntax").performClick()
      assertEquals(listOf(InspectionsLevel.SYNTAX), chosen)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1072
   *
   * A file at None says OFF in the corner, also with problems from before; the link is still there.
   */
  @Test
  fun aFileAtNoneSaysOff() {
    val daemon = DaemonStatus(AnalysisState.OFF, "", level = InspectionsLevel.NONE)
    val old = StatusItem("WARNING", emptyList(), 2, "2 warnings")
    showUi(600, 300, { InspectionsWidget("/p/A.java", listOf(old), daemon, {}, {}, {}) }) {
      onNodeWithText(IdeateBundle.message("problems.counter.off")).assertExists()
      onNodeWithText("2").assertDoesNotExist()
      val counter = onNodeWithContentDescription(IdeateBundle.message("inspections.widget"))
      counter.performMouseInput { moveTo(center) }
      mainClock.advanceTimeBy(1_000)
      onNodeWithText("Highlight: None").assertExists()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1072
   *
   * As JetBrains Client: the document's setting and `stateChanged` both carry the level, and the
   * same level again is not sent. The level shown is the one of the document's setting.
   */
  @Test
  fun aChosenLevelGoesToTheBackend() {
    lateinit var daemon: RdDaemonModel
    val sent = mutableListOf<HighlightingSettingsState>()
    lateinit var openIt: () -> Unit
    fakeBackend.backend { protocol ->
      val projectId = protocol.addSolution(1, "/home/demo").projectId
      openIt = {
        val markups = MarkupDocumentExtension()
        protocol.openDocument(
          projectId,
          "/home/demo/A.java",
          "class A {}",
          extensions = listOf(markups),
        )
        markups.markups.view(Lifetime.Eternal) { _, key, markup ->
          if (key != RdMarkupKey(projectId)) return@view
          daemon = (markup as RdMarkupModel).daemon
          daemon.stateChanged.advise(Lifetime.Eternal) { sent += it }
          daemon.state.set(BackendDaemonStateEnum.UP_TO_DATE)
          daemon.settings.set(HighlightingSettingsModel(HighlightingSettingsState.FULL))
        }
      }
    }
    fakeBackend.settle()
    val session: ClientSession = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { openIt() }
    fakeBackend.settleAfter(session, 100)
    fun editor() = session.state.value.editors.single()
    assertEquals(InspectionsLevel.ALL, editor().daemon.level)

    repeat(2) {
      fakeBackend.client { session.setInspectionsLevel(editor().path, InspectionsLevel.SYNTAX) }
      fakeBackend.settleAfter(session, 100)
    }
    assertEquals(listOf(HighlightingSettingsState.SYNTAX_ONLY), sent)
    assertEquals(HighlightingSettingsState.SYNTAX_ONLY, daemon.settings.valueOrNull?.state)
    assertEquals(InspectionsLevel.SYNTAX, editor().daemon.level)
  }
}
