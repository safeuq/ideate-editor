package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.jetbrains.codeWithMe.model.NavBarElementModel
import com.jetbrains.codeWithMe.model.navigationBarModel
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/746
 *
 * Jump to Navigation Bar (⌥Home, macOS keymap) and the breadcrumbs' keys, in the real screen with
 * `demo › src › Main.java` in the bar.
 */
@OptIn(ExperimentalTestApi::class)
class NavigationBarKeysTest {
  private val fakeBackend = FakeBackend()
  private lateinit var session: ClientSession
  private val opened = CopyOnWriteArrayList<String>()

  /** Children by name, in the backend's order. A name with a dot is a file. */
  private val tree =
    mapOf(
      "demo" to listOf("docs", "src", "empty"),
      "src" to listOf("Test.java", "Main.java", "com"),
      "com" to listOf("example"),
      "example" to listOf("A.java", "B.java"),
      "docs" to listOf("only.md"),
      "only.md" to emptyList(),
    )
  private val names = (tree.keys + tree.values.flatten()).distinct()

  private fun element(name: String) =
    NavBarElementModel(
      names.indexOf(name).toLong(),
      name,
      null,
      "." !in name,
      false,
      "." in name,
      true,
      "/$name",
      "/$name",
    )

  @AfterTest
  fun reset() {
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  private fun screen(
    width: Int = 1200,
    open: ComposeUiTest.() -> Unit = { press(Key.MoveHome, listOf(Key.AltLeft)) },
    check: ComposeUiTest.() -> Unit,
  ) {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    lateinit var solution: Solution
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      solution = protocol.addSolution(1, "/home/demo")
      val bar = solution.navigationBarModel
      bar.getNavBarElements.set { _ -> listOf("Main.java", "src", "demo").map(::element) }
      bar.getChildren.set { id -> tree[names[id.toInt()]].orEmpty().map(::element) }
      bar.navigate.advise(Lifetime.Eternal) { opened += names[it.nodeId.toInt()] }
      protocol.openDocument(solution.projectId, "/home/demo/Main.java", "class A {}\n")
      protocol.answerToolbarGroups(EDITOR_MENU)
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.sendEditorSchemes()
      // Asks for the crumbs now, not when the caret's timer ends.
      solution.navigationBarModel.updateNavBar.fire(Unit)
    }
    fakeBackend.settle()
    showUi(
      width,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session, windows = ToolWindowState())
        }
      },
    ) {
      open()
      check()
    }
  }

  /** In the list when one is open: it is the last root. */
  private fun ComposeUiTest.press(key: Key, modifiers: List<Key> = emptyList()) {
    onAllNodes(isRoot()).onLast().performKeyInput {
      withKeysDown(modifiers) { pressKey(key) }
    }
    waitForIdle()
    fakeBackend.settle()
    waitForIdle()
  }

  private val bar
    get() = session.state.value.crumbBar

  private fun shown() = bar?.let { bar ->
    bar.crumbs[bar.selected].text to bar.items?.map { it.text }
  }

  /** Folders first, then by name, as JetBrains Client sorts them. */
  private val demoList = listOf("docs", "empty", "src")
  private val srcList = listOf("com", "Main.java", "Test.java")

  @Test
  fun theFilesFolderOpensWithTheFileSelected() = screen {
    assertEquals("src" to srcList, shown())
    press(Key.Enter)
    assertEquals(listOf("Main.java"), opened)
    assertNull(bar)
  }

  @Test
  fun leftAndRightMoveTheListRoundTheCrumbs() = screen {
    press(Key.DirectionLeft)
    assertEquals("demo" to demoList, shown())
    // `src`, the next crumb, is selected in the list.
    assertEquals(2, bar?.selectedItem)
    press(Key.DirectionLeft)
    assertEquals("Main.java" to null, shown())
    // Without a list only the selection moves; Down opens the list.
    press(Key.DirectionRight)
    assertEquals("demo" to null, shown())
    press(Key.DirectionDown)
    assertEquals("demo" to demoList, shown())
    press(Key.MoveEnd)
    assertEquals("Main.java" to null, shown())
  }

  @Test
  fun aFolderJoinsTheBarAndSingleFoldersAreSkipped() = screen {
    press(Key.DirectionUp)
    press(Key.Enter)
    assertEquals("example" to tree["example"], shown())
    assertEquals(listOf("demo", "src", "com", "example"), bar?.crumbs?.map { it.text })
    assertEquals(emptyList(), opened)
  }

  /** The folder's only child is a file: it isn't opened, the list shows the folder's file. */
  @Test
  fun aFoldersOnlyFileIsListedNotOpened() = screen {
    press(Key.DirectionLeft)
    press(Key.DirectionUp)
    press(Key.DirectionUp)
    press(Key.Enter)
    assertEquals("docs" to listOf("only.md"), shown())
    assertEquals(emptyList(), opened)
  }

  @Test
  fun anItemWithoutChildrenOpens() = screen {
    press(Key.DirectionLeft)
    press(Key.DirectionUp)
    press(Key.Enter)
    assertEquals(listOf("empty"), opened)
  }

  /** The first Escape closes the list, the second gives the editor the keyboard. */
  @Test
  fun escapeClosesTheListAndThenLeavesTheBar() = screen {
    press(Key.Escape)
    assertEquals("src" to null, shown())
    press(Key.Escape)
    assertNull(bar)
    assertEquals(
      listOf("demo", "src", "Main.java"),
      session.state.value.shownBreadcrumbs.map { it.text },
    )
  }

  private fun fromEditorMenu(width: Int) =
    screen(
      width,
      open = {
        session.editorMenu()
        fakeBackend.settle()
        val rows = checkNotNull(session.state.value.contextMenu?.entries).map { it as MenuItem }
        assertEquals(listOf("Navigation Bar", "GotoDeclaration"), rows.map { it.label })
        rows.first().onClick()
        fakeBackend.settle()
        waitForIdle()
      },
    ) {
      assertEquals("src" to srcList, shown())
      onNodeWithText("Test.java").assertIsDisplayed()
      press(Key.Enter)
      assertEquals(listOf("Main.java"), opened)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1156
   *
   * The editor's menu has Navigation Bar as the first row of Go To, as JetBrains Client.
   */
  @Test fun theEditorsMenuOpensTheBar() = fromEditorMenu(1200)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1156
   *
   * On a phone held upright the bar is below the editor.
   */
  @Test fun theEditorsMenuOpensTheBarOnAPhone() = fromEditorMenu(411)

  /** The list is over the crumb even when there is room under it (a short list on a big screen). */
  @Test
  fun aShortListIsOverItsCrumbToo() {
    val crumb = IntRect(100, 900, 140, 921)
    val place =
      DropDownPosition(beside = false, above = true)
        .calculatePosition(crumb, IntSize(1400, 1200), LayoutDirection.Ltr, IntSize(102, 31))
    assertEquals(IntOffset(100, 869), place)
  }

  private companion object {
    val EDITOR_MENU =
      mapOf(
        "EditorPopupMenu" to listOf("EditorPopupMenu.GoTo"),
        "EditorPopupMenu.GoTo" to listOf("GotoDeclaration"),
      )
  }
}
