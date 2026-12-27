package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.PlaceText
import io.github.safeuq.ideate.client.session.ShownPlace
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The Recent Locations popup (⇧⌘E).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/724
 */
@OptIn(ExperimentalTestApi::class)
class RecentLocationsPopupTest {
  private val done = mutableListOf<String>()
  private var isFinger = false
  private val visited =
    listOf(place(1, "One.kt", "fun getLine()"), place(2, "Two.kt", "val x"), place(3, "Three.kt"))
  private val host =
    RecentLocationsHost(
      object : RecentLocationsActions {
        override fun places(onlyEdited: Boolean, found: (List<ShownPlace>) -> Unit) =
          found(if (onlyEdited) visited.takeLast(1) else visited)

        override fun open(place: ShownPlace) {
          done += "open ${place.name}"
        }

        override fun remove(place: ShownPlace) {
          done += "remove ${place.name}"
        }
      },
    )

  private fun place(id: Int, name: String, text: String = "text") =
    ShownPlace(id, "/p/$name", 0, PlaceText(0, 0, text), 0)

  @BeforeTest
  fun useMacKeys() =
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")

  @AfterTest fun reset() = KeymapManager.loadState(null)

  private fun ComposeUiTest.show() {
    val text = TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22)
    val scheme = EditorScheme("Dark", listOf(mapOf("TEXT" to text)), emptyList(), emptyMap())
    host.perform(ClientSession.RECENT_LOCATIONS)
    setContent {
      CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
        if (host.isOpen) RecentLocationsContent(host, scheme, { "" }, { isFinger })
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.press(keys: List<Key>) {
    onNode(isRoot()).performKeyInput { keys.forEach { pressKey(it) } }
    waitForIdle()
  }

  private fun selected() = host.places.getOrNull(host.index)?.name

  @Test
  fun enterGoesToTheSelectedPlaceAndTheArrowsGoRound() = runComposeUiTest {
    show()
    onNodeWithText("Recent Locations  (3)").assertExists()
    assertEquals("One.kt", selected())
    press(listOf(Key.DirectionUp))
    assertEquals("Three.kt", selected())
    press(listOf(Key.DirectionDown, Key.DirectionDown, Key.Enter))
    assertEquals(listOf("open Two.kt"), done)
    assertFalse(host.isOpen)
  }

  @Test
  fun theKeyAgainFlipsShowEditedOnly() = runComposeUiTest {
    show()
    onNode(isRoot()).performKeyInput {
      withKeyDown(Key.MetaLeft) { withKeyDown(Key.ShiftLeft) { pressKey(Key.E) } }
    }
    waitForIdle()
    onNodeWithText("Recently Edited Locations  (1)").assertExists()
    onNodeWithText("Show edited only").performClick()
    waitForIdle()
    assertEquals(3, host.places.size)
  }

  @Test
  fun deleteRemovesThePlaceAndSelectsTheNext() = runComposeUiTest {
    show()
    press(listOf(Key.DirectionDown, Key.Delete))
    assertEquals("Three.kt", selected())
    press(listOf(Key.Backspace))
    assertEquals("One.kt", selected())
    assertEquals(listOf("remove Two.kt", "remove Three.kt"), done)
    press(listOf(Key.Delete))
    onNodeWithText("No recent locations found").assertExists()
  }

  @Test
  fun typingSearchesTheNamesAndTheCode() = runComposeUiTest {
    show()
    press(listOf(Key.T))
    assertEquals(listOf("One.kt", "Two.kt", "Three.kt"), host.places.map { it.name })
    press(listOf(Key.W))
    assertEquals("Two.kt", selected())
    press(listOf(Key.Backspace, Key.Backspace, Key.G, Key.L))
    assertEquals(listOf("One.kt"), host.places.map { it.name })
    assertEquals(listOf(4..4, 7..7), host.matchedRanges("fun getLine()"))
    press(listOf(Key.Escape))
    assertEquals(3, host.places.size)
    press(listOf(Key.Escape))
    assertFalse(host.isOpen)
  }

  @Test
  fun aClickSelectsADoubleClickOrATapOpens() = runComposeUiTest {
    show()
    onNodeWithText("Two.kt").performClick()
    waitForIdle()
    assertEquals("Two.kt", selected())
    assertEquals(emptyList(), done)
    onNodeWithText("Three.kt").performMouseInput { doubleClick() }
    waitForIdle()
    assertEquals(listOf("open Three.kt"), done)
    isFinger = true
    host.perform(ClientSession.RECENT_LOCATIONS)
    waitForIdle()
    onNodeWithText("One.kt").performClick()
    waitForIdle()
    assertEquals("open One.kt", done.last())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/949 */
  @Test
  fun theSearchButtonOpensAFieldForTheSoftKeyboard() = runComposeUiTest {
    show()
    onNodeWithContentDescription("Search").performClick()
    waitForIdle()
    press(listOf(Key.Backspace))
    assertEquals(emptyList(), done)
    onNode(hasSetTextAction()).performTextInput("Two")
    waitForIdle()
    assertEquals(listOf("Two.kt"), host.places.map { it.name })
    onNode(hasSetTextAction()).performImeAction()
    waitForIdle()
    assertEquals(listOf("open Two.kt"), done)
  }
}
