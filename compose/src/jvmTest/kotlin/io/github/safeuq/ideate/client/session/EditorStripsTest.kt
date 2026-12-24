package io.github.safeuq.ideate.client.session

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TopBottomComponentUpdate
import com.jetbrains.rd.ide.model.TopBottomComponentUpdateType
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.EditorPlaces
import io.github.safeuq.ideate.client.ui.EditorStrips
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/752
 *
 * The notes the backend shows over a file's text, e.g. "Project JDK is not defined": one painted
 * panel for each editor.
 */
@OptIn(ExperimentalTestApi::class)
class EditorStripsTest {
  private val fakeBackend = FakeBackend()
  private val projectId = RdProjectId("p-alpha")
  /** What each panel got, e.g. "21 Pressed". */
  private val received = CopyOnWriteArrayList<String>()
  /** Where the clicks were: in the panel, and in the window. */
  private val clickedAt = CopyOnWriteArrayList<Pair<Int, Int>>()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun composite(file: Int, index: Int) =
    RdFileEditorCompositeId(RdFileIdNew(file, file, 0), "c", index, projectId)

  private fun session(): ClientSession {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    return fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
  }

  /** The backend opens file [file] with the composite [index] and a strip painted as [luxId]. */
  private fun openWithStrip(
    file: Int,
    index: Int,
    luxId: Int,
    top: Boolean = true,
    window: (IProtocol, LxPanel) -> Unit = { _, _ -> },
  ) {
    fakeBackend.backend { protocol ->
      // The path of the file; the last call answers for all.
      protocol.answerFileOpen(projectId, path(file), file, index)
      val compositeId = composite(file, index)
      protocol.addComposite(compositeId.fileId, compositeId)
      protocol.openDocument(
        projectId,
        path(file),
        "class A {}",
        fileId = RdFileIdNew(file, file, 0),
      )
      protocol.setCompositeEditor(compositeId, index)
      val panel = protocol.addLuxPanel(luxId)
      panel.preferredSize.set(LxSize(716, 39))
      window(protocol, panel)
      panel.events.advise(Lifetime.Eternal) { event ->
        (event as? LxMouseEvent)?.let {
          received += "$luxId ${it.type}"
          if (it.type == LxMouseEventType.Clicked) clickedAt += it.x to it.xAbs
        }
      }
    }
    fakeBackend.settle()
    update(file, index, TopBottomComponentUpdateType.ADD, luxId, top)
  }

  private fun update(
    file: Int,
    index: Int,
    type: TopBottomComponentUpdateType,
    luxId: Int,
    top: Boolean = true,
  ) {
    fakeBackend.backend { protocol ->
      protocol
        .solutionFor(projectId)
        .fileEditorsModel
        .backendDeferredComposites[composite(file, index)]!!
        .model
        .valueOrNull!!
        .editors
        .single()
        .model
        .topBottomComponentsUpdates
        .set(arrayOf(TopBottomComponentUpdate(type, "strip-$file", BeneluxView(luxId), top)))
    }
    fakeBackend.settle()
  }

  private fun ClientSession.strips(file: Int) =
    state.value.editorStrips[path(file)].orEmpty().map { it.panel.id }

  @Test
  fun aClickGoesToTheStripOfItsOwnFile() {
    val session = session()
    openWithStrip(7, index = 1, luxId = 21)
    openWithStrip(8, index = 2, luxId = 22, top = false)
    assertEquals(listOf(21) to listOf(22), session.strips(7) to session.strips(8))
    val (over, under) = listOf(7, 8).map { session.state.value.editorStrips[path(it)]!!.single() }
    assertEquals(listOf(true, false), listOf(over.top, under.top))
    assertEquals(39, over.panel.preferredHeight)
    session.editorStripEvent(
      22,
      LxMouseEvent(LxMouseEventType.Pressed, 20, 10, 20, 10, 1, false, 1, false, 0),
    )
    fakeBackend.settle()
    assertEquals(listOf("22 Pressed"), received)
  }

  /** The backend's own height, e.g. 78 when a second note joins the first in the same panel. */
  @Test
  fun aStripFollowsTheHeightItAsksFor() {
    val session = session()
    openWithStrip(7, index = 1, luxId = 21)
    fakeBackend.backend { protocol ->
      protocol.addLuxPanel(22).preferredSize.set(LxSize(347, 78))
    }
    fakeBackend.settle()
    // The same component again, with another panel: it takes the first one's place.
    update(7, 1, TopBottomComponentUpdateType.ADD, 22)
    assertEquals(listOf(22), session.strips(7))
    assertEquals(78, session.state.value.editorStrips[path(7)]!!.single().panel.preferredHeight)
  }

  @Test
  fun aStripTheBackendTakesAwayIsGone() {
    val session = session()
    openWithStrip(7, index = 1, luxId = 21)
    assertEquals(listOf(21), session.strips(7))
    update(7, 1, TopBottomComponentUpdateType.REMOVE, 21)
    assertEquals(emptyList(), session.strips(7))
  }

  /** After a reconnect the backend makes a new composite, sometimes before the old one goes. */
  @Test
  fun aNewCompositeOfTheFileLeavesNoStripTwice() {
    val session = session()
    openWithStrip(7, index = 1, luxId = 21)
    openWithStrip(7, index = 5, luxId = 25)
    assertEquals(listOf(25), session.strips(7))
    fun close(index: Int) {
      fakeBackend.backend { protocol ->
        protocol
          .solutionFor(projectId)
          .fileEditorsModel
          .backendDeferredComposites
          .remove(composite(7, index))
      }
      fakeBackend.settle()
    }
    close(1)
    assertEquals(listOf(25), session.strips(7))
    close(5)
    assertEquals(emptyMap(), session.state.value.editorStrips)
  }

  /**
   * A phone 411 wide and a strip that wants 716 (D79): it is painted 716 wide and starts at the
   * text. A swipe scrolls it and is no click; after that a tap reaches the link on the right.
   */
  @Test
  fun aTooWideStripScrollsInThePhoneLayout() {
    val session = session()
    openWithStrip(7, index = 1, luxId = 21)
    val places = EditorPlaces()
    showStrip(session, scrollsSideways = true, places) {
      fakeBackend.settle()
      waitForIdle()
      val strip = session.state.value.editorStrips[path(7)]!!.single().panel
      assertEquals(716 to 39, strip.width to strip.height)
      val finger = Offset(300f, 20f)
      onNode(isRoot()).performTouchInput { click(finger) }
      fakeBackend.settle()
      assertEquals(listOf(300 to 300), clickedAt.toList(), "it starts at the text")
      assertTrue(places.stripScrollsAt(finger, -10f), "the swipe is the strip's")
      assertFalse(places.stripScrollsAt(finger, 10f), "at its start the page swiper gets it")
      assertFalse(places.stripScrollsAt(Offset(300f, 100f), -10f), "not below the strip")

      onNode(isRoot()).performTouchInput { swipe(Offset(400f, 20f), Offset(10f, 20f), 200) }
      waitForIdle()
      fakeBackend.settle()
      assertEquals(1, clickedAt.size, "a swipe is no click")
      assertFalse(places.stripScrollsAt(finger, -10f), "at its end")
      onNode(isRoot()).performTouchInput { click(finger) }
      fakeBackend.settle()
      // 305 of 716 are left of the window now.
      assertEquals(605 to 300, clickedAt.last())
    }
    assertEquals(0, places.strips.size, "gone with its strip")
  }

  /**
   * With a mouse the links are reached by a sideways wheel, which is also what the desktop makes of
   * Shift and the wheel. The backend gets no wheel event for it.
   */
  @Test
  fun aSidewaysWheelScrollsATooWideStrip() {
    val session = session()
    openWithStrip(7, index = 1, luxId = 21)
    val places = EditorPlaces()
    showStrip(session, scrollsSideways = true, places) {
      fakeBackend.settle()
      waitForIdle()
      val pointer = Offset(300f, 20f)
      onNode(isRoot()).performMouseInput {
        moveTo(pointer)
        scroll(50f, ScrollWheel.Horizontal)
      }
      waitForIdle()
      assertFalse(places.stripScrollsAt(pointer, -10f), "at its end")
      assertTrue(places.stripScrollsAt(pointer, 10f), "and back")
    }
  }

  /** Desktop and tablet: as wide as the window, where the backend cuts the text as in IntelliJ. */
  @Test
  fun aTooWideStripTakesTheWindowsWidthElsewhere() {
    val session = session()
    openWithStrip(7, index = 1, luxId = 21)
    val places = EditorPlaces()
    showStrip(session, scrollsSideways = false, places) {
      fakeBackend.settle()
      assertEquals(411, session.state.value.editorStrips[path(7)]!!.single().panel.width)
      assertEquals(0, places.strips.size)
    }
  }

  /**
   * Two notes, 81 high, in a backend window that is still 39 high: a window that is moved or shown
   * asks for the size it has then (`LuxWindowPeer`). It gets a new size after the message
   * (`LuxPanelAdapter.receiveSize`).
   */
  @Test
  fun aStripKeepsTheHeightItAsksFor() {
    val session = session()
    val shown = CopyOnWriteArrayList<Boolean>()
    val placedAt = CopyOnWriteArrayList<LxPoint>()
    openWithStrip(7, index = 1, luxId = 21) { protocol, panel ->
      var windowSize = LxSize(716, 39)
      fun askForWindowSize() {
        if (windowSize != panel.size.valueOrNull) panel.preferredSize.set(windowSize)
      }
      panel.preferredSize.set(LxSize(716, 81))
      panel.requestRepaint.set { _ -> }
      panel.size.advise(Lifetime.Eternal) { protocol.scheduler.queue { windowSize = it } }
      panel.position.advise(Lifetime.Eternal) {
        placedAt += it
        askForWindowSize()
      }
      panel.visible.advise(Lifetime.Eternal) {
        shown += it
        askForWindowSize()
      }
    }
    showStrip(session, scrollsSideways = false, EditorPlaces()) {
      repeat(3) {
        waitForIdle()
        fakeBackend.settle()
      }
      val panel = session.state.value.editorStrips[path(7)]!!.single().panel
      assertEquals(81 to 81, panel.preferredHeight to panel.height)
      assertEquals(listOf(true), shown.toList())
      assertEquals(1, placedAt.size, "the backend knows where the strip is, for its popups")
    }
  }

  private fun showStrip(
    session: ClientSession,
    scrollsSideways: Boolean,
    places: EditorPlaces,
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      411,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state by session.state.collectAsState()
          Column {
            EditorStrips(
              state.editorStrips[path(7)].orEmpty(),
              state,
              session,
              scrollsSideways,
              places,
            )
          }
        }
      },
      check = check,
    )

  private fun path(file: Int) = "/demo/File$file.java"
}
