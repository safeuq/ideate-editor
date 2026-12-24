package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeButton
import com.jetbrains.ide.model.uiautomation.BeButtonStyle
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeControlWithConstraints
import com.jetbrains.ide.model.uiautomation.BeEmptyAction
import com.jetbrains.ide.model.uiautomation.BeGridBagLayoutPanel
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.BeDiffContentPanel
import com.jetbrains.rd.ide.model.BeSideBySideDiffViewer
import com.jetbrains.rd.ide.model.ControlTimestampModel
import com.jetbrains.rd.ide.model.DiffExtensionData
import com.jetbrains.rd.ide.model.EditorComponentId
import com.jetbrains.rd.ide.model.EditorTimestampModel
import com.jetbrains.rd.ide.model.ImageIconModel
import com.jetbrains.rd.ide.model.ImageIconModelId
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.session.GutterIcons
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addGutterIcon
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addTextControl
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.diffGrid
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showDiffTab
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.sideBySideViewer
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The icons in a diff's gutters: the arrow that copies a change, and the commit's tick boxes. */
@OptIn(ExperimentalTestApi::class)
class DiffIconsTest {
  private val fakeBackend = FakeBackend()
  private val project = RdProjectId("p-demo")
  private val calls = CopyOnWriteArrayList<RdCallActionRequest>()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun side(name: String, documentId: RdDocumentId, index: Int) =
    KernelAwareTextControlId(name, documentId, index, TextControlLocation.Diff, "c", project)

  private fun pane(vararg title: BeControl) =
    BeDiffContentPanel(
      title =
        BeGridBagLayoutPanel().apply { items.set(title.map { BeControlWithConstraints("", it) }) },
      content = BeLabel(false),
      topBreadcrumbs = BeLabel(false),
      bottomBreadcrumbs = BeLabel(false),
    )

  private fun label(value: String) = BeLabel(false).apply { text.set(value) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/650
   *
   * The arrow is in the left side's gutter, the tick box in the right one's. One click runs one
   * action, by mouse and by finger. The second half of a double click runs none: the next change's
   * arrow can be there by then. The tick box in the title takes a click, too.
   */
  @Test
  fun `a click on a gutter icon runs its action once`() {
    val text = "class A {\n  int a;\n}\n"
    val tick =
      BeButton(
        BeEmptyAction(),
        BeLabel(false).apply {
          icon.set(
            ImageIconModel(
              ImageIconModelId(1, "expui/diff/gutterCheckBox.svg", "", ""),
              16,
              16,
              0,
              null,
            ),
          )
        },
        BeButtonStyle.ICON,
      )
    var tickClicks = 0
    lateinit var left: RdDocumentId
    lateinit var right: RdDocumentId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.addSolution(1, "/home/demo")
      fun open(name: String) =
        protocol.openDocument(
          project,
          "/home/demo/$name.java",
          text,
          kind = TextControlLocation.Diff,
          controlName = name,
          withMarkup = true,
        )
      left = open("left")
      right = open("right")
      protocol.recordActionCalls(calls)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.showDiffTab(
        RdFileEditorCompositeId(RdFileIdOld("diff", "d"), "c", 5, project),
        diffGrid(
          BeSideBySideDiffViewer(
            diffGrid(pane(label("The left side")), pane(tick, label("The right side"))),
            side("left", left, 24),
            ActionReferenceModel("Diff.Left"),
            side("right", right, 24),
            ActionReferenceModel("Diff.Right"),
            DiffExtensionData("", emptyList(), emptyList()),
          ),
        ),
      )
      tick.action.click.advise(protocol.lifetime) { tickClicks++ }
      protocol.addGutterIcon(left, text, id = 7, start = 10, icon = "expui/diff/arrowRight.svg")
      protocol.addGutterIcon(
        right,
        text,
        id = 8,
        start = 10,
        icon = "expui/diff/gutterCheckBox.svg",
      )
    }
    fakeBackend.settle()
    var doubleClickMillis by mutableStateOf(60_000L)
    showUi(
      1200,
      800,
      {
        val platform = LocalViewConfiguration.current
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalViewConfiguration provides
            object : ViewConfiguration by platform {
              override val doubleTapTimeoutMillis
                get() = doubleClickMillis
            },
        ) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      // The session publishes highlighters once per 32 ms, on a timer that settle() doesn't see
      // (issue 759): no icon is there to click before that.
      waitUntil(timeoutMillis = 5_000) { session.state.value.diffIcons.size == 2 }
      waitForIdle()
      fun ran(): List<String> {
        waitForIdle()
        fakeBackend.settle()
        return calls.map { it.actionId }.also { calls.clear() }
      }
      fun at(x: Dp, y: Dp) = with(density) { Offset(x.toPx(), y.toPx()) }
      val title = boundsOfText("The right side")
      // The title's text starts after the icons' column, which ends 47 from the pane's edge.
      val paneLeft = title.left - 47.dp
      val arrow = at(paneLeft - 24.dp - 27.dp, title.top + 60.dp)
      val box = at(paneLeft + 27.dp, title.top + 60.dp)
      onRoot().performMouseInput {
        click(arrow)
        click(arrow)
      }
      assertEquals(listOf(GutterIcons.gutterActionId("LEFT_CLICK", 7)), ran(), "a double click")
      doubleClickMillis = 0
      waitForIdle()
      onRoot().performMouseInput { click(box) }
      assertEquals(listOf(GutterIcons.gutterActionId("LEFT_CLICK", 8)), ran(), "the tick box")
      onRoot().performTouchInput { click(arrow) }
      assertEquals(listOf(GutterIcons.gutterActionId("LEFT_CLICK", 7)), ran(), "a finger")
      onRoot().performMouseInput {
        click(at(paneLeft + 27.dp, title.top + 14.dp))
      }
      ran()
      assertEquals(1, tickClicks, "the title's tick box")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/650
   *
   * The file is open in a tab, whose session has the text; its caret isn't the side's. The backend
   * refused a request with it, so the side's action names the side and no caret.
   */
  @Test
  fun `an icon in a side of an open file names that side`() {
    lateinit var documentId: RdDocumentId
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      documentId = protocol.openDocument(project, "/home/demo/Main.java", "class A {}\n")
      protocol.recordActionCalls(calls)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.addTextControl(documentId, project, "right", TextControlLocation.Diff)
      protocol.showDiffTab(
        RdFileEditorCompositeId(RdFileIdOld("diff", "d"), "c", 5, project),
        diffGrid(sideBySideViewer(side("left", documentId, 26), side("right", documentId, 25))),
      )
    }
    fakeBackend.settle()
    session.diffGutterAction("kernel:right", "tick", IntOffset(1, 1))
    fakeBackend.settle()
    val context = calls.single().timestampSetModel.models
    assertEquals(emptyList(), context.filterIsInstance<EditorTimestampModel>())
    assertEquals(
      listOf("right"),
      context.filterIsInstance<ControlTimestampModel>().map {
        ((it.controlId as EditorComponentId).textControlId as KernelAwareTextControlId)
          .kernelEditorId
      },
    )
  }
}
