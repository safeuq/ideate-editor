package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.SearchBackend
import io.github.safeuq.ideate.client.session.SearchEverywhere
import io.github.safeuq.ideate.client.session.SearchPopup
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.session.TargetRow
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Job
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Search Everywhere docked at the lower edge of a small screen: its parts turned round. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SearchEverywhereDockedTest {
  private var size by mutableStateOf(PHONE)
  private var keyboard by mutableStateOf(336)
  private var popup by mutableStateOf<SearchPopup?>(results(3))

  private object NoBackend : SearchBackend {
    override fun search(
      providerIds: List<String>,
      isAllTab: Boolean,
      filter: JsonObject,
      query: String,
      onItem: (JsonObject) -> Unit,
      onProvider: (providerId: String, ended: Boolean) -> Unit,
      onEnd: () -> Unit,
    ) = Job()

    override fun choose(
      item: JsonObject,
      modifiers: Int,
      query: String,
      isAllTab: Boolean,
      onDone: (Boolean) -> Unit,
    ) = Job()

    override fun availableProviderIds(onResult: (JsonElement?) -> Unit) = Job()

    override fun endSession() = Unit
  }

  private val search = SearchEverywhere(NoBackend, log = {}) { change -> popup = change(popup) }

  private fun results(count: Int, tab: SearchTab = SearchTab.FILES) =
    SearchPopup(
      tab,
      query = "row",
      rows =
        List(count) {
          TargetRow("$it", null, "row$it", emptyList(), null, null, null, emptyMap(), emptyMap())
        },
    )

  private fun search(screen: DpSize = DpSize(1000.dp, 1000.dp), check: ComposeUiTest.() -> Unit) =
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
              popup?.let {
                SearchEverywherePopup(it, search, 46.dp, 500.dp, {}, SearchHistory())
              }
            }
          }
        }
      },
      check,
    )

  private fun ComposeUiTest.field() = onNode(hasSetTextAction())

  private fun ComposeUiTest.fieldTop(): Dp {
    waitForIdle()
    return field().getBoundsInRoot().top
  }

  /** The popup's node is as big as the window, so this is where it draws. */
  private fun ComposeUiTest.popupBounds(): DpRect {
    waitForIdle()
    val pixels = onNode(isPopup()).captureToImage().toPixelMap()
    val columns =
      (0 until pixels.width).filter { x ->
        (0 until pixels.height).any { y -> pixels[x, y].alpha == 1f }
      }
    val rows = (0 until pixels.height).filter { y -> columns.any { x -> pixels[x, y].alpha == 1f } }
    return DpRect(
      columns.first().dp,
      rows.first().dp,
      columns.last().dp + 1.dp,
      rows.last().dp + 1.dp,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * From the keyboard upwards: the tabs, the search field, then the results with the closest one
   * lowest. The popup is as wide as the window and as high as these parts.
   */
  @Test
  fun dockedThePartsGoUpwards() = search {
    waitForIdle()
    val names = listOf("Files", "row0", "row1", "row2").map { boundsOfText(it) }
    val field = field().getBoundsInRoot()
    assertTrue(names[0].bottom <= KEYBOARD_TOP && names[0].bottom > KEYBOARD_TOP - 20.dp, "tabs")
    assertTrue(field.bottom <= names[0].top, "field $field over the tabs ${names[0]}")
    assertTrue(names[1].bottom <= field.top, "closest match ${names[1]} over the field $field")
    assertEquals(ROW, names[1].top - names[2].top)
    assertEquals(ROW, names[2].top - names[3].top)
    val whole = popupBounds()
    assertEquals(0.dp to 412.dp, whole.left to whole.right)
    assertEquals(KEYBOARD_TOP, whole.bottom)
    assertTrue(names[3].top - whole.top < 16.dp, "no gap over ${names[3]} in $whole")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The search field stays at its place with many, few and no results, and over the results there
   * is no empty room. Many results end under the main toolbar.
   */
  @Test
  fun dockedTheFieldStaysAtItsPlace() = search {
    val place = fieldTop()
    val threeRows = popupBounds().top
    popup = results(1)
    assertEquals(place, fieldTop())
    assertEquals(threeRows + ROW * 2, popupBounds().top)
    popup = results(100)
    assertEquals(place, fieldTop())
    assertEquals(Islands.toolbarHeight, popupBounds().top)
    popup = results(0)
    assertEquals(place, fieldTop())
    val nothing = boundsOfText("Nothing found.")
    assertTrue(nothing.bottom <= place && nothing.top - popupBounds().top in 0.dp..16.dp)
    popup = results(0).copy(query = "")
    assertEquals(place, fieldTop())
    assertTrue(place - popupBounds().top < 16.dp)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * On a high phone too: 600 dp, the most the results take elsewhere, would leave a strip free.
   */
  @Test
  fun dockedManyResultsReachTheToolbarOnAHighPhone() {
    size = DpSize(393.dp, 990.dp)
    keyboard = 0
    popup = results(100)
    search { assertEquals(Islands.toolbarHeight, popupBounds().top) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/903
   *
   * The All tab's check box has a short text in a narrow window, so "Symbols" shows in full.
   */
  @Test
  fun aNarrowWindowHasAShortCheckBox() {
    popup = results(3, SearchTab.entries.first { it.isAllTab })
    search {
      waitForIdle()
      val symbols = onNodeWithText("Symbols", useUnmergedTree = true)
      val whole = symbols.getUnclippedBoundsInRoot()
      assertEquals(whole.right - whole.left, symbols.getBoundsInRoot().let { it.right - it.left })
      assertTrue(whole.right <= boundsOfText("Non-project").left, "$whole")
      size = DpSize(600.dp, 915.dp)
      waitForIdle()
      boundsOfText("Include non-project items")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The Actions tab's line about the selected action stays the lowest part, under the tabs.
   */
  @Test
  fun dockedTheFooterIsLowest() {
    keyboard = 0
    popup = results(2, SearchTab.ACTIONS)
    search {
      waitForIdle()
      val tabs = boundsOfText("Actions")
      assertTrue(popupBounds().bottom - tabs.bottom > 20.dp, "the footer is under $tabs")
      assertTrue(field().getBoundsInRoot().bottom <= tabs.top)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The arrows go the way the rows are seen: docked, Up selects the next, less close result.
   */
  @Test
  fun theArrowsFollowWhatIsSeen() = search {
    field().performClick()
    waitForIdle()
    field().performKeyInput { pressKey(Key.DirectionUp) }
    waitForIdle()
    assertEquals(1, popup?.selected)
    field().performKeyInput { pressKey(Key.DirectionDown) }
    waitForIdle()
    assertEquals(0, popup?.selected)
    size = WIDE
    waitForIdle()
    field().performKeyInput { pressKey(Key.DirectionDown) }
    waitForIdle()
    assertEquals(1, popup?.selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A wide window and a phone on its side have the popup as before: 700 dp at most, 8 from the
   * sides, tabs, field, results, footer.
   */
  @Test
  fun elsewhereNothingChanges() {
    for (window in listOf(WIDE, DpSize(916.dp, 412.dp))) {
      size = window
      keyboard = 0
      search(window) {
        waitForIdle()
        val whole = popupBounds()
        val left = (window.width - 700.dp) / 2 + 8.dp
        assertEquals(left to window.width - left, whole.left to whole.right)
        val tabs = boundsOfText("Files")
        val field = field().getBoundsInRoot()
        val first = boundsOfText("row0")
        assertTrue(tabs.top - whole.top in 0.dp..20.dp, "tabs $tabs highest in $whole")
        assertTrue(tabs.bottom <= field.top && field.bottom <= first.top)
        assertEquals(ROW, boundsOfText("row1").top - first.top)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A closer match can come after the first ones. Until the user moves, it is the selected row, so
   * it must be in view too; the list stayed at the row that was first before.
   */
  @Test
  fun aCloserMatchThatComesLaterIsInView() {
    for (window in listOf(PHONE, WIDE)) {
      size = window
      popup = results(40)
      search(window) {
        waitForIdle()
        val first = boundsOfText("row0")
        val late =
          TargetRow("late", null, "late", emptyList(), null, null, null, emptyMap(), emptyMap())
        popup = popup?.let { it.copy(rows = listOf(late) + it.rows) }
        waitForIdle()
        assertEquals(first.top, boundsOfText("late").top, "$window")
        onNodeWithText("row0").assertIsDisplayed()
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Turning the phone puts the open popup at its usual place and back, and the search field keeps
   * the focus.
   */
  @Test
  fun turningThePhoneKeepsTheField() = search {
    val docked = fieldTop()
    field().performClick()
    field().assertIsFocused()
    size = DpSize(915.dp, 412.dp)
    keyboard = 0
    waitForIdle()
    field().assertIsFocused()
    assertTrue(boundsOfText("Files").top < fieldTop())
    size = PHONE
    keyboard = 336
    assertEquals(docked, fieldTop())
    field().assertIsFocused()
  }

  private companion object {
    val PHONE = DpSize(412.dp, 915.dp)
    val WIDE = DpSize(700.dp, 915.dp)
    val KEYBOARD_TOP = 579.dp
    val ROW = 22.dp // List.rowHeight in the tests' density
  }
}
