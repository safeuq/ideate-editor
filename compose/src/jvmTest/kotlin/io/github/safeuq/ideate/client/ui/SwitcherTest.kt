package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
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
import com.jetbrains.rd.ide.model.RdFileIdNew
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.RecentFile
import io.github.safeuq.ideate.client.session.RecentFileKind
import io.github.safeuq.ideate.client.session.RecentFileLists
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The keys of Recent Files (⌘E) and the Switcher (⌃Tab).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/676
 */
@OptIn(ExperimentalTestApi::class)
class SwitcherTest {
  private val done = mutableListOf<String>()
  private var lists =
    RecentFileLists(
      mapOf(
        RecentFileKind.RECENTLY_OPENED to files("Shown", "Previous", "Older"),
        RecentFileKind.RECENTLY_OPENED_UNPINNED to files("Shown", "Previous", "Older"),
        RecentFileKind.RECENTLY_EDITED to files("Older"),
      ),
      selectedId = "Shown".hashCode(),
    )
  private val actions =
    object : SwitcherActions {
      override fun lists() = this@SwitcherTest.lists

      override fun windows() = listOf(ToolWindow.TERMINAL, ToolWindow.PROJECT)

      override fun opened() = Unit

      override fun open(file: RecentFile, inRightSplit: Boolean) {
        done += "open ${file.name}" + if (inRightSplit) " right" else ""
      }

      override fun openInNewWindow(file: RecentFile) {
        done += "open ${file.name} in a window"
      }

      override fun close(kind: RecentFileKind, file: RecentFile) {
        done += "close ${file.name} $kind"
      }

      override fun open(window: ToolWindow) {
        done += "show ${window.id}"
      }

      override fun hide(window: ToolWindow) {
        done += "hide ${window.id}"
      }

      override fun openLocations(onlyEdited: Boolean) {
        done += "locations $onlyEdited"
      }

      override fun goToFile(text: String) {
        done += "find $text"
      }
    }
  private val host = SwitcherHost(actions)

  private fun files(vararg names: String) = names.map {
    RecentFile(RdFileIdNew(it.hashCode(), 0, 0), it, statusText = "~/$it")
  }

  @BeforeTest
  fun useMacKeys() =
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")

  @AfterTest
  fun reset() {
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /** The window's root and the popup in it, as the screen has them. */
  private fun ComposeUiTest.show() {
    setContent {
      CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
        ScreenWithSwitcher(host)
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.press(keys: List<Key>) {
    onNode(isRoot()).performKeyInput { keys.forEach { pressKey(it) } }
    waitForIdle()
  }

  private fun selected() =
    host.model?.let { it.selectedFile?.name ?: it.selectedWindow?.window?.id }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * The previous file is selected, not the shown one; Enter opens it.
   */
  @Test
  fun recentFilesStartsAtThePreviousFile() = runComposeUiTest {
    show()
    onNode(isRoot()).performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.E) } }
    waitForIdle()
    assertEquals(listOf("Shown", "Previous", "Older"), host.model?.files?.map { it.name })
    assertEquals("Previous", selected())
    onNodeWithText("~/Previous").assertExists()
    press(listOf(Key.Enter))
    assertEquals(listOf("open Previous"), done)
    assertNull(host.model)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * Without the shown file on top (a terminal is selected) the first row is the previous file.
   */
  @Test
  fun theFirstFileIsSelectedWhenItIsNotShown() {
    lists = lists.copy(selectedId = null)
    host.perform(ClientSession.RECENT_FILES)
    assertEquals("Shown", selected())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/676 */
  @Test
  fun controlTabTwiceAndLetGoOpensTheSecondFile() = runComposeUiTest {
    show()
    onNode(isRoot()).performKeyInput {
      keyDown(Key.CtrlLeft)
      pressKey(Key.Tab)
    }
    waitForIdle()
    assertEquals("Previous", selected())
    onNode(isRoot()).performKeyInput { pressKey(Key.Tab) }
    waitForIdle()
    assertEquals("Older", selected())
    onNode(isRoot()).performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
    waitForIdle()
    assertEquals("Previous", selected())
    // Past the last file comes the first tool window.
    onNode(isRoot()).performKeyInput {
      pressKey(Key.Tab)
      pressKey(Key.Tab)
    }
    waitForIdle()
    assertEquals("Project", selected())
    assertEquals(emptyList(), done)
    onNode(isRoot()).performKeyInput { keyUp(Key.CtrlLeft) }
    waitForIdle()
    assertEquals(listOf("show Project"), done)
    assertNull(host.model)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * Let go before the backend's files are there, the popup only closes: the tool window selected
   * meanwhile is nobody's choice.
   */
  @Test
  fun lettingGoBeforeTheFilesAreThereOpensNothing() = runComposeUiTest {
    lists = RecentFileLists()
    show()
    onNode(isRoot()).performKeyInput {
      keyDown(Key.CtrlLeft)
      pressKey(Key.Tab)
    }
    waitForIdle()
    assertEquals("Project", selected())
    onNode(isRoot()).performKeyInput { keyUp(Key.CtrlLeft) }
    waitForIdle()
    assertEquals(emptyList(), done)
    assertNull(host.model)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/676 */
  @Test
  fun filesThatComeLaterAreShownAndSelected() {
    val full = lists
    lists = RecentFileLists()
    host.perform(ClientSession.RECENT_FILES)
    val model = assertNotNull(host.model)
    model.onLists(full)
    assertEquals("Previous", selected())
    // An open popup keeps its order; the backend's answers only fill in the rows.
    val opened = full.files(RecentFileKind.RECENTLY_OPENED)
    val changed = opened.reversed().map { it.copy(statusText = "new") }
    model.onLists(full.copy(byKind = mapOf(RecentFileKind.RECENTLY_OPENED to changed)))
    assertEquals(opened.map { it.copy(statusText = "new") }, model.files)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * From the menu no key is held: the Switcher stays, and a letter goes to a tool window.
   */
  @Test
  fun openedFromTheMenuTheSwitcherStays() = runComposeUiTest {
    show()
    host.noKeys()
    host.perform(ClientSession.SWITCHER)
    waitForIdle()
    press(listOf(Key.CtrlLeft))
    assertEquals(true, host.model?.isPinned)
    press(listOf(Key.One))
    assertEquals(listOf("show Project"), done)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/676 */
  @Test
  fun theKeyAgainFlipsShowEditedOnly() = runComposeUiTest {
    show()
    repeat(2) {
      onNode(isRoot()).performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.E) } }
      waitForIdle()
    }
    onNodeWithText("Show edited only").assertIsOn()
    assertEquals(listOf("Older"), host.model?.files?.map { it.name })
    onNodeWithText("Show edited only").performClick()
    waitForIdle()
    assertEquals(3, host.model?.files?.size)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/676 */
  @Test
  fun deleteClosesTheFileAndKeepsThePopup() = runComposeUiTest {
    show()
    host.perform(ClientSession.RECENT_FILES)
    waitForIdle()
    press(listOf(Key.Delete))
    assertEquals(listOf("close Previous RECENTLY_OPENED"), done)
    assertEquals("Older", selected())
    press(listOf(Key.DirectionLeft, Key.Backspace))
    assertEquals("hide Terminal", done.last())
    assertEquals(3, host.model?.windows?.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/724
   *
   * The tool windows' last row opens Recent Locations, with the box as it is here. The Switcher
   * that lasts as long as its key has no such row.
   */
  @Test
  fun theLastRowOpensRecentLocations() = runComposeUiTest {
    show()
    host.perform(ClientSession.RECENT_FILES)
    waitForIdle()
    onNodeWithText("Recent Locations").assertExists()
    host.perform(ClientSession.RECENT_FILES)
    waitForIdle()
    press(listOf(Key.DirectionLeft, Key.MoveEnd, Key.Delete))
    onNodeWithText("Recently Edited Locations").assertExists()
    assertEquals("RecentLocations", selected())
    press(listOf(Key.Enter))
    assertEquals(listOf("locations true"), done)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/676
   *
   * Typing searches both lists; Escape ends the search first; Enter without a match is Go to File.
   */
  @Test
  fun typingSearchesBothLists() = runComposeUiTest {
    show()
    host.perform(ClientSession.RECENT_FILES)
    waitForIdle()
    press(listOf(Key.O, Key.L))
    assertEquals("Older", selected())
    press(listOf(Key.Escape))
    assertEquals(3, host.model?.files?.size)
    press(listOf(Key.T, Key.E, Key.R, Key.M))
    assertEquals("Terminal", selected())
    press(listOf(Key.X))
    onNodeWithText("Press 'Enter' to search in Project").assertExists()
    press(listOf(Key.Enter))
    assertEquals(listOf("find termx"), done)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * ⇧Enter opens the file in the right split, as a click on the row's split icon and an Alt+click.
   */
  @Test
  fun aFileOpensInTheRightSplit() = runComposeUiTest {
    show()
    host.perform(ClientSession.RECENT_FILES)
    waitForIdle()
    onNode(isRoot()).performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
    waitForIdle()
    assertNull(host.model)
    assertEquals(listOf("open Previous right"), done)
    host.perform(ClientSession.RECENT_FILES)
    waitForIdle()
    onNodeWithContentDescription("Open in Right Split").performMouseInput { click() }
    waitForIdle()
    assertEquals("open Previous right", done.last())
    assertEquals(2, done.size)
    host.perform(ClientSession.RECENT_FILES)
    waitForIdle()
    onNode(isRoot()).performKeyInput { keyDown(Key.AltLeft) }
    onNodeWithText("Older", substring = true).performMouseInput { click() }
    onNode(isRoot()).performKeyInput { keyUp(Key.AltLeft) }
    waitForIdle()
    assertEquals(listOf("open Older right"), done.drop(2))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/676 */
  @Test
  fun aLongFolderIsCutAtItsStart() {
    assertEquals("~/demo/src", cutAtStart("~/demo/src") { it.length <= 10 })
    assertEquals("...ect/src", cutAtStart("~/demo/project/src") { it.length <= 10 })
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/676 */
  @Test
  fun aToolWindowsKeyIsItsShortcutsDigitOrALetterOfItsTitle() {
    fun window(title: String) = ToolWindow(title, title, null, Place.LEFT_TOP)
    val rows =
      switcherWindows(
        listOf(window("Terminal"), window("Todo"), window("Project"), window("Two")),
        digitOf = { '1'.takeIf { _ -> it.title == "Project" } },
        shortcutOf = { null },
      )
    assertEquals(
      listOf("0" to "Todo", "1" to "Project", "2" to "Two", "T" to "Terminal"),
      rows.map { it.mnemonic to it.window.title },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/949
   *
   * Without a hardware keyboard: the button opens a field, whose Backspace never closes a file.
   */
  @Test
  fun theSearchButtonOpensAFieldForTheSoftKeyboard() = runComposeUiTest {
    host.perform(ClientSession.RECENT_FILES)
    show()
    onNode(hasSetTextAction()).assertDoesNotExist()
    onNodeWithContentDescription("Search").performClick()
    waitForIdle()
    onNode(hasSetTextAction()).performTextInput(" ")
    assertEquals("", host.model?.search)
    onNode(hasSetTextAction()).performTextInput("Ol")
    waitForIdle()
    assertEquals(listOf("Older"), host.model?.files?.map { it.name })
    press(listOf(Key.Backspace, Key.Backspace, Key.Backspace, Key.Delete))
    assertEquals("", host.model?.search)
    assertEquals(emptyList(), done)
    onNode(hasSetTextAction()).performTextInput("Ol")
    press(listOf(Key.Escape))
    onNode(hasSetTextAction()).assertDoesNotExist()
    assertEquals("", host.model?.search)
    // The list has the keyboard again.
    press(listOf(Key.O, Key.L))
    assertEquals("ol", host.model?.search)
    onNodeWithContentDescription("Search").performClick()
    waitForIdle()
    onNode(hasSetTextAction()).performImeAction()
    waitForIdle()
    assertEquals(listOf("open Older"), done)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/949 */
  @Test
  fun theSwitcherHasNoSearchButton() = runComposeUiTest {
    host.perform(ClientSession.SWITCHER)
    show()
    onNodeWithContentDescription("Search").assertDoesNotExist()
  }
}
