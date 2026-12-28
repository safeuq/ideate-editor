package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeEntry
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeModel
import com.jetbrains.ide.model.highlighterRegistration.DefaultRegistryModel
import com.jetbrains.ide.model.highlighterRegistration.IdeaEffectType
import com.jetbrains.ide.model.highlighterRegistration.IdeaTextAttributes
import com.jetbrains.ide.model.highlighterRegistration.IdeaTextAttributesKey
import com.jetbrains.ide.model.highlighterRegistration.highlighterRegistrationHostModel
import com.jetbrains.ide.model.uiautomation.BeBackendIdeAction
import com.jetbrains.ide.model.uiautomation.BeContextIdTimestampModel
import com.jetbrains.ide.model.uiautomation.BeDock
import com.jetbrains.ide.model.uiautomation.BeEditorFragment
import com.jetbrains.ide.model.uiautomation.BeEditorImpl
import com.jetbrains.ide.model.uiautomation.BeIdeToolbar
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeLink
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.BeUserAction
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.AsyncActionUpdateRequest
import com.jetbrains.rd.ide.model.BeHint
import com.jetbrains.rd.ide.model.BeHintDisplayFlags
import com.jetbrains.rd.ide.model.BeHintSettings
import com.jetbrains.rd.ide.model.BeHintType
import com.jetbrains.rd.ide.model.BePopupPositionEditorGutterContext
import com.jetbrains.rd.ide.model.EditorTimestampModel
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RgbColor
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addGutterFill
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.diffGrid
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.recordLineMarkerClicks
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.LocalBackHandler
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.EnumSet
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The hint of a line's coverage (`CoverageLineMarkerRenderer`). */
@OptIn(ExperimentalTestApi::class)
class CoverageHintTest {
  private val fakeBackend = FakeBackend()
  private val clicks = mutableListOf<Long>()
  private val hidden = mutableListOf<Int>()
  private val asked = CopyOnWriteArrayList<AsyncActionUpdateRequest>()
  private val text = "class A {\n  int a;\n}\n"
  private val report = "Partially Covered\nCovered 2/4 branches"
  /** Those enabled now, as Android's dispatcher keeps them: the last one gets Back. */
  private val backHandlers = mutableListOf<() -> Unit>()
  private lateinit var session: ClientSession
  private lateinit var project: RdProjectId
  private lateinit var document: RdDocumentId

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun withCoverage(width: Int, height: Int, test: ComposeUiTest.() -> Unit) {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.uIAutomationInteractionModel
      protocol.answerToolbarGroups(
        mapOf("coverage" to listOf("Previous", "Next", "Show Bytecode", "HideCoverage")),
        asked,
        withoutText = setOf("HideCoverage"),
      )
      // `HideCoverageInfoAction.createCustomComponent`: a link with the text.
      protocol.asyncActionsModel.getComponent.set { request ->
        check(request.actionId == "HideCoverage") { "no component of ${request.actionId}" }
        fun none() = BeLabel(false).apply { text.set("") }
        BeLink(none(), "Hide coverage", none(), BeUserAction(), false, false)
      }
      project = protocol.addSolution(1, "/home/demo").projectId
      document =
        protocol.openDocument(
          project,
          "/home/demo/A.java",
          text,
          withCaret = true,
          withMarkup = true,
        )
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.sendEditorSchemes()
      val covered =
        ColorsSchemeEntry(
          IdeaTextAttributesKey(fallback = null, externalName = "COVERED"),
          false,
          IdeaTextAttributes(
            foregroundColor = null,
            backgroundColor = RgbColor(0, 0xFF, 0),
            effectColor = null,
            errorStripeColor = null,
            effectType = IdeaEffectType.BOXED,
            fontType = 0,
          ),
        )
      val registry = protocol.highlighterRegistrationHostModel.registry.valueOrNull
      (registry as DefaultRegistryModel)
        .colorsScheme
        .fire(ColorsSchemeModel("Islands Dark", listOf(covered), emptyList()))
      protocol.addGutterFill(document, text, 7, text.indexOf("  int"), "COVERED")
      protocol.recordLineMarkerClicks(document, clicks)
    }
    fakeBackend.settle()
    showUi(
      width,
      height,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalBackHandler provides
            { enabled, onBack ->
              DisposableEffect(enabled, onBack) {
                if (enabled) backHandlers += onBack
                onDispose { backHandlers -= onBack }
              }
            },
        ) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
      test,
    )
  }

  /** Line 2's hint, as the backend sends it after the click. */
  private fun showReport(id: Int, report: String? = this.report) {
    fakeBackend.backend { protocol ->
      val documents = protocol.documentsOperationModel.documents
      val shown =
        protocol.openDocument(
          project,
          "report$id",
          report.orEmpty(),
          TextControlLocation.Unknown,
          controlName = "report$id",
        )
      val group =
        ActionModel(
          PresentationModel(0x3, "coverage", null, null, emptyList(), false),
          emptyList(),
          OwnerAccessRequirementsModel(),
          ActionBehaviourSpecificationModel.BackendOnly,
          false,
          false,
          false,
          "coverage",
        )
      val toolbar = BeIdeToolbar(BeDock.TOP, BeBackendIdeAction(group, false))
      toolbar.place.set("CoverageHintToolbar")
      toolbar.dataId.set(72)
      val editor = BeEditorImpl(checkNotNull(documents[shown]).textControls.keys.single())
      val flags =
        EnumSet.of(
          BeHintDisplayFlags.HideByAnyKey,
          BeHintDisplayFlags.HideByTextChange,
          BeHintDisplayFlags.HideByOtherHint,
          BeHintDisplayFlags.HideByScrolling,
        )
      val hint =
        BeHint(
          if (report == null) diffGrid(toolbar)
          else diffGrid(toolbar, BeEditorFragment(editor, 0, 2, false, false)),
          BeHintSettings(BeHintType.INFORMATIONAL, flags, 0),
        )
      val control = checkNotNull(documents[document]).textControls.keys.single()
      hint.context.set(BePopupPositionEditorGutterContext(1, 8, control, BePosition.BOTTOM))
      hint.onHidden.advise(Lifetime.Eternal) { hidden += id }
      protocol.uIAutomationInteractionModel.hintCollection.valueOrNull?.hints?.set(id, hint)
    }
    fakeBackend.settle()
  }

  /** The session's news are drawn: they come from a thread the test's clock doesn't know. */
  private fun ComposeUiTest.settle() {
    waitForIdle()
    fakeBackend.settle()
    waitForIdle()
  }

  private fun ComposeUiTest.root() = onAllNodes(isRoot()).onFirst()

  private fun ComposeUiTest.count(shown: String): Int {
    settle()
    // A button that doesn't fit is there, but not placed.
    val nodes = onAllNodesWithText(shown)
    return nodes.fetchSemanticsNodes().indices.count { nodes[it].isDisplayed() }
  }

  /** The mark's left, top, right and bottom: its colour is nowhere else. */
  private fun ComposeUiTest.mark(): List<Int> {
    // The session publishes marks after a short delay.
    fakeBackend.settleAfter(session, ClientSession.MARKUP_DELAY_MS)
    settle()
    val pixels = root().captureToImage().toPixelMap()
    val found =
      (0 until pixels.height).flatMap { y ->
        (0 until pixels.width).filter { x -> pixels[x, y] == Color.Green }.map { it to y }
      }
    assertTrue(found.isNotEmpty(), "no mark")
    return listOf(
      found.minOf { it.first },
      found.minOf { it.second },
      found.maxOf { it.first } + 1,
      found.maxOf { it.second } + 1,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/990
   *
   * A click on the mark goes to the backend, a finger's too; one beside it doesn't. The hint stands
   * under the mark's line: its text 1 right of the mark's left edge (19 from the gutter's) and 48
   * under the line. The toolbar is as wide as the text's box: Next fits, Hide coverage is behind
   * the arrow. Its text comes from the action's own component, and a click on it closes the hint.
   */
  @Test
  fun aClickOnTheMarkShowsTheReportUnderTheLine() =
    withCoverage(1000, 700) {
      val (left, top, right, bottom) = mark()
      val middle = (top + bottom) / 2f
      root().performMouseInput { click(Offset(left + 4f, middle)) }
      root().performTouchInput { click(Offset(left + 4f, middle)) }
      root().performMouseInput { click(Offset(left - 6f, middle)) }
      root().performMouseInput { click(Offset(right + 40f, middle)) }
      root().performMouseInput { click(Offset(left + 4f, middle + bottom - top)) }
      waitForIdle()
      fakeBackend.settle()
      assertEquals(listOf(7L, 7L), clicks)

      showReport(1)
      assertEquals(1, count(report))
      val place = onNodeWithText(report).fetchSemanticsNode().positionInWindow
      assertEquals(left + 1, place.x.roundToInt())
      assertEquals(bottom + 45 + 3, place.y.roundToInt())
      val height = onNodeWithText(report).fetchSemanticsNode().size.height
      assertEquals(2 * (bottom - top), height, "two of the editor's lines")
      assertEquals(listOf(1, 0), listOf(count("Next"), count("Hide coverage")))
      onNodeWithContentDescription(IdeateBundle.message("toolwindow.show.hidden.actions"))
        .performClick()
      assertEquals(1, count("Hide coverage"))
      // The other one is the toolbar's, which has no room for it.
      val links = onAllNodesWithText("Hide coverage")
      val shown = links.fetchSemanticsNodes().indices.single { links[it].isDisplayed() }
      links[shown].performClick()
      settle()
      assertEquals(listOf(1), hidden)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/990
   *
   * Shift leaves the hint open, an arrow key closes it, and the next hint takes its place.
   */
  @Test
  fun theHintGoesWithAKeyAndAnotherHint() =
    withCoverage(1000, 700) {
      // The editor has to stand before the click, else it gets no focus.
      settle()
      root().performMouseInput { click(Offset(600f, 400f)) }
      showReport(1)
      root().performKeyInput { pressKey(Key.ShiftLeft) }
      assertEquals(1, count(report))
      showReport(2)
      assertEquals(1, count(report))
      assertEquals(listOf(1), hidden)
      root().performKeyInput { pressKey(Key.DirectionRight) }
      fakeBackend.settle()
      assertEquals(0, count(report))
      assertEquals(listOf(1, 2), hidden)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1075
   *
   * Android sends Back as a key and then calls the handler. The key leaves the hint open, so that
   * the handler closes it and Back stops there.
   */
  @Test
  fun backClosesTheHintAndNothingElse() =
    withCoverage(393, 700) {
      settle()
      root().performMouseInput { click(Offset(300f, 400f)) }
      showReport(1)
      root().performKeyInput { pressKey(Key.Back) }
      fakeBackend.settle()
      waitForIdle()
      assertEquals(emptyList(), hidden)
      runOnIdle { backHandlers.last()() }
      fakeBackend.settle()
      waitForIdle()
      assertEquals(listOf(1), hidden)
      assertEquals(emptyList(), backHandlers)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1015
   *
   * Another file opens and closes. This file's marks still answer a click.
   */
  @Test
  fun theMarkAnswersAfterAnotherFileClosed() =
    withCoverage(1000, 700) {
      fakeBackend.backend { protocol ->
        val other =
          protocol.openDocument(project, "/home/demo/B.java", "class B {}\n", withMarkup = true)
        protocol.scheduler.queue { protocol.documentsOperationModel.documents.remove(other) }
      }
      fakeBackend.settle()
      val (left, top, _, bottom) = mark()
      root().performMouseInput { click(Offset(left + 4f, (top + bottom) / 2f)) }
      settle()
      assertEquals(listOf(7L), clicks)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/990
   *
   * The toolbar's target is the editor. The backend runs nothing for the toolbar itself, which it
   * never shows ("target component is not showing").
   */
  @Test
  fun theButtonsRunForTheEditor() =
    withCoverage(1000, 700) {
      showReport(1)
      val context = asked.last { it.actionId == "coverage" }.timestampSetModel.models
      assertEquals(emptyList(), context.filterIsInstance<BeContextIdTimestampModel>())
      assertEquals(1, context.filterIsInstance<EditorTimestampModel>().size)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/990
   *
   * In a window narrower than the report the text wraps and stays inside.
   */
  @Test
  fun aNarrowWindowWrapsTheReport() =
    withCoverage(200, 700) {
      val report = "Covered 2/4 branches of a condition"
      showReport(1, report)
      settle()
      val node = onNodeWithText(report).fetchSemanticsNode()
      assertTrue(node.positionInWindow.x >= 0)
      assertTrue(node.positionInWindow.x + node.size.width <= 200)
      val (_, top, _, bottom) = mark()
      assertTrue(node.size.height >= 2 * (bottom - top), "wrapped")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/990
   *
   * While one test's coverage is shown the backend sends no report: the toolbar stands alone.
   */
  @Test
  fun withoutAReportTheWholeToolbarShows() =
    withCoverage(1000, 700) {
      showReport(1, report = null)
      assertEquals(listOf(1, 1), listOf(count("Previous"), count("Hide coverage")))
    }
}
