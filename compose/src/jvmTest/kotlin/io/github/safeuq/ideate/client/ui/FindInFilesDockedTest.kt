package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.CreationSide
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.util.lifetime.Lifetime
import fleet.rpc.RemoteApi
import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.client.proxy.ServiceProxy
import fleet.rpc.core.InstanceId
import fleet.util.UID
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.FindInFilesOpen
import io.github.safeuq.ideate.client.session.virtualFileIdJson
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.resetDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.uncutByDock
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.asFlow
import kotlinx.serialization.json.Json

/** Find in Files docked at the lower edge of a small screen. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class FindInFilesDockedTest {
  private val fakeBackend = FakeBackend()
  private var size by mutableStateOf(PHONE)
  private var keyboard by mutableStateOf(336)
  private var opened by mutableStateOf(FindInFilesOpen("match", false))
  private var isOpen by mutableStateOf(true)
  private var matches = 3
  private var fileId = """{"serializedValue":"a"}"""
  private var hasPreview = false
  private lateinit var session: ClientSession
  private var tabs by mutableStateOf<ClosedRange<Dp>?>(null)

  private val services =
    object : ServiceProxy {
      override fun <A : RemoteApi<*>> proxy(
        remoteApiDescriptor: RemoteApiDescriptor<A>,
        route: UID,
        instanceId: InstanceId,
      ): A = remoteApiDescriptor.clientStub { method, _ ->
        if (method != "findByModel") awaitCancellation()
        List(matches, ::match).asFlow()
      }
    }

  private fun match(index: Int) =
    Json.parseToJsonElement(
      """{"presentation":[{"text":"${index + 1}"},{"text":"match$index"}],"line":$index,
        "navigationOffset":${index * 10},"length":5,"fileId":$fileId,
        "presentablePath":"src/One.java","shortenPresentablePath":"One.java",
        "mergedOffsets":[${index * 10}]}""",
    )

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun find(screen: DpSize = DpSize(1000.dp, 1000.dp), check: ComposeUiTest.() -> Unit) {
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      if (hasPreview) protocol.answerPreview(project)
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", services = services)
    fakeBackend.settle()
    if (hasPreview) {
      fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
      fakeBackend.settle()
    }
    val scheme = session.state.value.scheme
    showUi(
      screen.width.value.toInt(),
      screen.height.value.toInt(),
      {
        val insets =
          object : PlatformWindowInsets {
            override val ime = PlatformInsets(bottom = keyboard)
          }
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalPlatformWindowInsets provides insets,
        ) {
          ResizableWindow(size) {
            Box(Modifier.fillMaxSize()) {
              tabs?.let {
                Box(
                  Modifier.padding(top = it.start)
                    .size(400.dp, it.endInclusive - it.start)
                    .uncutByDock(),
                )
              }
              if (isOpen)
                FindInFilesPopup(opened, session, scheme, TOP, size.height - keyboard.dp) {}
            }
          }
        }
      },
      check,
    )
  }

  /** The matches' file has a text, so the popup's preview is an editor. */
  private fun IProtocol.answerPreview(project: RdProjectId) {
    expectEditorSchemes()
    answerFileOpen(project, "/home/demo/src/One.java", 7, 1, 100)
    vfsModel.getContent.set { _ -> PREVIEWED.encodeToByteArray() }
    documentsOperationModel.documents.view(Lifetime.Eternal) { _, id, document ->
      if (document.creationSide == CreationSide.Frontend) resetDocument(id, PREVIEWED)
    }
  }

  /** The matches arrive one by one: until number [last] is shown. */
  private fun ComposeUiTest.waitForMatches(last: Int = 0) = waitFor("match$last")

  private fun ComposeUiTest.waitFor(text: String) {
    try {
      waitUntil(timeoutMillis = 10_000) {
        onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
      }
    } catch (timeout: ComposeTimeoutException) {
      // https://github.com/safeuq/ideate-editor/issues/920: happens rarely and never alone
      val shown =
        onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { node ->
          "${node.config.getOrNull(SemanticsProperties.Text)} at ${node.boundsInRoot}"
        }
      throw AssertionError("No \"$text\" after 10 s, shown: ${shown.joinToString("\n")}", timeout)
    }
    waitForIdle()
  }

  private fun ComposeUiTest.field() = onAllNodes(hasSetTextAction()).onFirst()

  private fun ComposeUiTest.focusedPart(): DpRect {
    waitForIdle()
    return onNode(isFocused()).getBoundsInRoot()
  }

  /** The popup's node is as big as the window, so this is where it draws. */
  private fun ComposeUiTest.popupRows(): ClosedRange<Dp> {
    waitForIdle()
    val pixels = onNode(isPopup()).captureToImage().toPixelMap()
    val rows =
      (0 until pixels.height).filter { y -> pixels[PHONE.width.value.toInt() / 2, y].alpha == 1f }
    return rows.first().dp..rows.last().dp + 1.dp
  }

  private fun assertDownwards(vararg parts: Pair<String, DpRect>) =
    parts.toList().zipWithNext { (above, first), (below, second) ->
      assertTrue(first.bottom <= second.top, "$above $first above $below $second")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * From top to bottom: the title, the results with the first match lowest, the search field, the
   * scope, the buttons, down to the keyboard. It is as wide as the window and as high as its parts.
   */
  @Test
  fun dockedTheResultsAreOverTheField() = find {
    waitForMatches(2)
    val lowest = boundsOfText("match0")
    assertDownwards(
      "title" to boundsOfText("Find in Files"),
      "match2" to boundsOfText("match2"),
      "match1" to boundsOfText("match1"),
      "match0" to lowest,
      "field" to field().getBoundsInRoot(),
      "scope" to boundsOfText("In Project"),
      "buttons" to boundsOfText("Open in Find Window"),
    )
    assertEquals(ROW, lowest.top - boundsOfText("match1").top)
    val whole = popupRows()
    assertEquals(KEYBOARD_TOP, whole.endInclusive)
    assertTrue(boundsOfText("Find in Files").top - whole.start < 16.dp, "$whole")
    assertTrue(boundsOfText("match2").top - boundsOfText("Find in Files").bottom < 24.dp)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1122
   *
   * The search field had no list of earlier searches. It has one, under the docked field or over it
   * but never on it, and a search joins it whatever closes the popup
   * (`FindPopupPanel.saveSettings`).
   */
  @Test
  fun dockedTheEarlierSearchesLeaveTheFieldFree() {
    recentSearches.items.clear()
    keyboard = 0
    find {
      waitForMatches()
      field().performTextReplacement("matc")
      waitForIdle()
      isOpen = false
      waitForIdle()
      assertEquals(listOf("matc"), recentSearches.items.toList())
      isOpen = true
      waitForMatches()
      val button = onNodeWithContentDescription("Recent searches", useUnmergedTree = true)
      button.performClick()
      waitForIdle()
      assertTrue(field().getBoundsInRoot().bottom <= boundsOfText("matc").top)
      onNodeWithText("matc").performClick()
      waitForIdle()
      for (number in 1..9) recentSearches.add("earlier $number")
      button.performClick()
      waitForIdle()
      assertTrue(boundsOfText("earlier 1").bottom <= field().getBoundsInRoot().top)
      onNodeWithText("earlier 1").performClick()
      waitForIdle()
      field().assertTextContains("earlier 1")
    }
    recentSearches.items.clear()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Many results end under the main toolbar, and the field is where it is with none.
   */
  @Test
  fun dockedTheFieldStaysAtItsPlace() {
    matches = 0
    find {
      waitFor("Nothing found")
      val place = field().getBoundsInRoot()
      matches = 90
      opened = FindInFilesOpen("matc", false, asked = 1)
      waitForMatches(5)
      assertEquals(place, field().getBoundsInRoot())
      assertEquals(Islands.toolbarHeight, popupRows().start)
      onNodeWithText("match5").assertIsDisplayed()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A narrow window has no room for the number of files, which was cut off.
   */
  @Test
  fun aNarrowWindowCountsOnlyTheMatches() = find {
    waitForMatches()
    waitFor("3 matches")
    size = DpSize(600.dp, 915.dp)
    waitFor("3 matches in 1 file")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * With no text there is one line between the title and the field, not two with a gap.
   */
  @Test
  fun dockedWithoutATextThereIsOneLine() {
    opened = FindInFilesOpen("", false)
    find {
      val x = PHONE.width.value.toInt() / 2
      val from = boundsOfText("Find in Files").bottom.value.toInt()
      val to = field().getBoundsInRoot().top.value.toInt()
      val pixels = onNode(isPopup()).captureToImage().toPixelMap()
      assertEquals(1, (from until to).count { y -> pixels[x, y] == Islands.popupBorder })
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Up goes to the match above, the next one, and Down back.
   */
  @Test
  fun theArrowsFollowWhatIsSeen() = find {
    waitForMatches()
    keyboard = 0
    waitForIdle()
    field().performClick()
    field().performKeyInput { repeat(2) { pressKey(Key.DirectionUp) } }
    waitForIdle()
    assertEquals(2, selectedRow())
    field().performKeyInput { pressKey(Key.DirectionDown) }
    waitForIdle()
    assertEquals(1, selectedRow())
  }

  /** The match whose row has the selection's colour. */
  private fun ComposeUiTest.selectedRow(): Int {
    val pixels = onNode(isPopup()).captureToImage().toPixelMap()
    return (0 until matches).single { index ->
      val row = boundsOfText("match$index")
      pixels[14, ((row.top + row.bottom) / 2).value.toInt()] == Islands.selectionBackground
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Without the keyboard the preview is between the title and the results.
   */
  @Test
  fun dockedThePreviewIsOverTheResults() {
    keyboard = 0
    find {
      waitForMatches(2)
      waitFor("This file can't be shown")
      assertDownwards(
        "title" to boundsOfText("Find in Files"),
        "preview" to boundsOfText("This file can't be shown"),
        "match2" to boundsOfText("match2"),
        "match0" to boundsOfText("match0"),
        "field" to field().getBoundsInRoot(),
      )
      assertEquals(PHONE.height, popupRows().endInclusive)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1070
   *
   * A tap in the preview opens the soft keyboard, and the popup then had no room for its preview:
   * without a view to type in the keyboard closed again. Now the preview is there instead of the
   * results until the search field is tapped.
   */
  @Test
  fun aKeyboardForThePreviewLeavesIt() {
    keyboard = 0
    hasPreview = true
    fileId = virtualFileIdJson(RdFileIdNew(7, 7, 0)).toString()
    find {
      waitForMatches(2)
      waitUntil(timeoutMillis = 10_000) {
        fakeBackend.settle()
        session.state.value.embeddedEditors.values.any { it.text == PREVIEWED }
      }
      waitForIdle()
      val title = boundsOfText("src")
      onNode(isPopup()).performMouseInput {
        click(Offset(206.dp.toPx(), title.bottom.toPx() + 40.dp.toPx()))
      }
      val clicked = focusedPart()
      assertTrue(clicked.top >= title.bottom && clicked.bottom - clicked.top >= 100.dp, "$clicked")
      keyboard = 336
      waitForIdle()
      assertTrue(onAllNodes(hasText("match0")).fetchSemanticsNodes().isEmpty())
      val editor = focusedPart()
      assertTrue(editor.bottom - editor.top >= 100.dp, "$editor")
      assertTrue(editor.top >= boundsOfText("src").bottom, "$editor")
      assertTrue(popupRows().start >= TOP, "${popupRows()}")
      assertEquals(KEYBOARD_TOP, popupRows().endInclusive)
      // Android's Back closes the keyboard: there is room for both again.
      keyboard = 0
      waitForMatches()
      boundsOfText("src")
      keyboard = 336
      waitForIdle()
      field().performClick()
      waitForMatches()
      field().assertIsFocused()
      assertTrue(onAllNodes(hasText("src")).fetchSemanticsNodes().isEmpty())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The popup's edge would cut the editor's tabs: the results are that much lower, so it ends at
   * the tabs' lower edge. The first match and the field stay where they are.
   */
  @Test
  fun dockedItEndsAtTheTabsItWouldCut() {
    keyboard = 0
    matches = 90
    find {
      waitForMatches()
      waitFor("This file can't be shown")
      val top = popupRows().start
      val first = boundsOfText("match0")
      val field = field().getBoundsInRoot()
      tabs = top - 30.dp..top + 6.dp
      assertEquals(top + 6.dp, popupRows().start)
      assertEquals(first, boundsOfText("match0"))
      assertEquals(field, field().getBoundsInRoot())
      // Only touched, not cut.
      tabs = top - 36.dp..top
      assertEquals(top, popupRows().start)
      tabs = top..top + 36.dp
      assertEquals(top, popupRows().start)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The buttons of Replace in Files take two lines on a phone, with a gap between them; at 700 dp
   * there is one line.
   */
  @Test
  fun theButtonLinesDontTouch() {
    opened = FindInFilesOpen("match", true)
    find {
      waitForMatches()
      fun button(name: String) = onNodeWithText(name).getBoundsInRoot()
      val upper = button("Open in Find Window")
      assertEquals(5.dp, button("Replace All").top - upper.bottom)
      size = DpSize(700.dp, 915.dp)
      waitForIdle()
      assertEquals(button("Open in Find Window").top, button("Replace All").top)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/943
   *
   * On a tablet the soft keyboard leaves a low window. The list took 60% of it whatever the fields
   * needed, so the buttons were under the keyboard.
   */
  @Test
  fun inALowWindowTheButtonsAreSeen() {
    size = DpSize(900.dp, 430.dp)
    keyboard = 0
    matches = 40
    opened = FindInFilesOpen("match", true)
    find {
      waitForMatches()
      val button = boundsOfText("Replace All")
      // The test's popups are placed in a higher window, so this is the popup's height.
      val height = button.bottom - boundsOfText("Replace in Files").top
      assertTrue(height in 200.dp..size.height - TOP, "$height")
      assertDownwards("match0" to boundsOfText("match0"), "button" to button)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A window of 700 dp and a sideways phone keep the popup of before: title, field, scope, results,
   * buttons. Turning an upright phone keeps the field's text and focus.
   */
  @Test
  fun elsewhereNothingChanges() = find {
    waitForMatches(1)
    field().performClick()
    for (window in listOf(DpSize(700.dp, 915.dp), DpSize(916.dp, 412.dp))) {
      keyboard = 0
      size = window
      waitForIdle()
      assertDownwards(
        "title" to boundsOfText("Find in Files"),
        "field" to field().getBoundsInRoot(),
        "scope" to boundsOfText("In Project"),
        "match0" to boundsOfText("match0"),
        "match1" to boundsOfText("match1"),
        "buttons" to boundsOfText("Open in Find Window"),
      )
      field().assertIsFocused()
    }
    size = PHONE
    waitForIdle()
    assertTrue(boundsOfText("match0").top > boundsOfText("match1").top)
    field().assertIsFocused()
  }

  private companion object {
    val PHONE = DpSize(412.dp, 915.dp)
    val KEYBOARD_TOP = 579.dp
    val TOP = 46.dp
    const val PREVIEWED = "match0 match1 match2\n"
    val ROW = 22.dp // List.rowHeight in the tests' density
  }
}
