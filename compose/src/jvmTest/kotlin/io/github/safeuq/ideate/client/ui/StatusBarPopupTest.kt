package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.UIElementId
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BeComponentAnchor
import com.jetbrains.rd.ide.model.BePopupPositionComponentContext
import com.jetbrains.rd.ide.model.BePopupRelativePoint
import com.jetbrains.rd.ide.model.CustomWidgetModel
import com.jetbrains.rd.ide.model.statusBarModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendListPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.ZoomedWindow
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** The lists the backend opens for the status bar's widgets. */
@OptIn(ExperimentalTestApi::class)
class StatusBarPopupTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/832
   *
   * The Line Separator list opened in the window's top left corner, not over its widget
   * (`EditorBasedStatusBarPopup.showPopup`), in an Ideate started with hot reload: the window's
   * first child had no size, so `boundsInWindow` cut every widget's place down to nothing.
   */
  @Test
  fun aListOpensOverItsWidget() {
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      val widget = CustomWidgetModel(BeLabel(false).also { it.text.set("LF") }, "ANY")
      solution.statusBarModel.id2Widgets["LineSeparator"] = widget
      widget.click.advise(Lifetime.Eternal) {
        val corner = BeComponentAnchor.TOP_LEFT
        val point = BePopupRelativePoint(UIElementId("LineSeparator"), corner, corner, null, null)
        popup =
          protocol.showBackendListPopup(
            9,
            solution.projectId,
            "Line Separator",
            "CRLF",
            position = BePopupPositionComponentContext(point, BePosition.DEFAULT),
          )
        popup.loaded.fire(Unit)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    showUi(
      800,
      400,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          FirstChildSized {
            ZoomedWindow {
              Box(Modifier.fillMaxSize()) {
                Box(Modifier.align(Alignment.BottomStart)) {
                  StatusBar(state, session, "", false, narrow = false, windowFocused = true)
                }
                BackendOverlays(state, session, Modifier.fillMaxSize())
              }
            }
          }
        }
      },
    ) {
      onNodeWithText("LF").performClick()
      waitForIdle()
      fakeBackend.settle()
      waitUntil { session.state.value.backendPopups.isNotEmpty() }
      waitForIdle()
      val widget = onNodeWithText("LF").getBoundsInRoot()
      val list = onNodeWithText("CRLF").getBoundsInRoot()
      assertTrue(list.bottom < widget.top && widget.top - list.bottom < 30.dp, "$list over $widget")
      assertTrue(list.left > 600.dp, "$list at $widget")
    }
  }
}

/** As large as its first child, like the layout hot reload puts around a window's content. */
@Composable
private fun FirstChildSized(content: @Composable () -> Unit) =
  Layout(content) { measurables, constraints ->
    val placeables = measurables.map { it.measure(constraints) }
    layout(placeables.first().width, placeables.first().height) {
      placeables.forEach { it.place(0, 0) }
    }
  }
