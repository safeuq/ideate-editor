package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LuxPaneRepaintTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/70
   *
   * A pane panel at a new size starts on a new bitmap and asks the backend for a whole frame; the
   * backend sends only what changed, so after a reconnect the welcome panel stayed blank.
   */
  @Test
  fun aNewPanelSizeAsksForAWholeFrame() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val panel = LuxDialog(1, false, false, true, "", 300, 200)
    val repaints = AtomicInteger()
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          LuxPaneView(
            panel,
            session.state.value,
            onResize = { _, _, _, _ -> },
            onRepaint = { repaints.incrementAndGet() },
            send = {},
            session = session,
            modifier = Modifier.size(300.dp, 200.dp),
          )
        }
      },
    ) {
      assertEquals(1, repaints.get())
      panel.width = 360
      waitForIdle()
      assertEquals(2, repaints.get())
    }
  }
}
