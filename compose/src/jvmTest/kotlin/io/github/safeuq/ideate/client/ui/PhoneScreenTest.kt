package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.jetbrains.codeWithMe.model.RdFileSnapshot
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxWindow
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import io.github.safeuq.ideate.client.session.BackendToolWindow
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DEBUG_WINDOW
import io.github.safeuq.ideate.client.session.DebugFrame
import io.github.safeuq.ideate.client.session.DebugPause
import io.github.safeuq.ideate.client.session.DebugState
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.DebugView
import io.github.safeuq.ideate.client.session.ExecutionPoint
import io.github.safeuq.ideate.client.session.FocusedPane
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.session.ShowRequest
import io.github.safeuq.ideate.client.session.SmartStep
import io.github.safeuq.ideate.client.session.SmartStepTarget
import io.github.safeuq.ideate.client.session.StructureNode
import io.github.safeuq.ideate.client.session.StructureTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.withDebug
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerBreadcrumbs
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.javaFile
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showLuxPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupHost
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.WindowLayerPopupHost
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive

/**
 * [ClientScreen] on a phone held upright (411 × 800 dp) over a fake-backend session: the editor
 * page at rest, its island, tab row and footer.
 */
class PhoneScreenTest {
  private val fakeBackend = FakeBackend()

  @AfterTest
  fun closeBackend() {
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
    // A find bar opens with the last search of this run, also in another test.
    lastFindOptions = FindOptions("")
  }

  private companion object {
    /** A docked list with one entry: lower than the bars under the editor. */
  }

  /** A session on "/home/demo" with [files] open, e.g. "Main.java"; [crumbs] answer breadcrumbs. */
  private fun session(
    files: List<String>,
    vararg crumbs: String,
    text: String = "class A {}\n",
  ): ClientSession {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val solution = protocol.addSolution(1, "/home/demo")
      if (crumbs.isNotEmpty()) answerBreadcrumbs(solution, *crumbs)
      // The files' ids are their places in [files], from 1.
      protocol.vfsModel.findFile.set { file ->
        (file.id as? RdFileIdNew)?.let { id ->
          RdFileSnapshot(id, javaFile("/home/demo/${files[id.backendId - 1]}"))
        }
      }
      files.forEachIndexed { index, file ->
        val fileId = RdFileIdNew(index + 1, index + 1, 0)
        protocol.openDocument(solution.projectId, "/home/demo/$file", text, fileId = fileId)
        // With a tab's editor there the client asks for the file's name.
        val compositeId = RdFileEditorCompositeId(fileId, "c", index + 1, solution.projectId)
        protocol.addComposite(fileId, compositeId)
        protocol.setCompositeEditor(compositeId, index + 1)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    return session
  }

  private fun showPhone(session: ClientSession, check: ComposeUiTest.() -> Unit) =
    showUi(
      411,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
      check,
    )

  private fun SemanticsNode.all(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.all() }

  /** The nodes that draw a rounded shape over most of the screen's width: the islands. */
  private fun ComposeUiTest.islands(): List<Pair<Rect, RoundedCornerShape>> =
    onRoot().fetchSemanticsNode().all().mapNotNull { node ->
      val shape = node.config.getOrNull(SemanticsProperties.Shape) as? RoundedCornerShape
      if (shape != null && node.boundsInRoot.width > 300) node.boundsInRoot to shape else null
    }

  /** The tab row: the sideways scroll at the top of the editor island. */
  private fun ComposeUiTest.tabRowScroll(): ScrollAxisRange =
    onRoot()
      .fetchSemanticsNode()
      .all()
      .first { node ->
        node.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null &&
          node.boundsInRoot.top < 100 &&
          node.boundsInRoot.width > 300
      }
      .config[SemanticsProperties.HorizontalScrollAxisRange]

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/37
   *
   * On a phone held upright a page at rest with one island draws it flush with the screen's sides
   * and square; the gap and rounded corners come back only while the pages move.
   */
  @Test
  fun aLoneIslandAtRestIsFlushAndSquare() {
    showPhone(session(listOf("Main.java"))) {
      waitForIdle()
      val editorIsland = islands().filter { (bounds, _) -> bounds.left in 0f..1f }
      assertTrue(
        editorIsland.any { (bounds, shape) ->
          bounds.right >= 410f && shape == RoundedCornerShape(0.dp)
        },
        "no flush square island in $editorIsland",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/57
   *
   * The editor tabs are one row that scrolls sideways, and the selected tab scrolls into view:
   * eight tabs don't fit 411 dp, and selecting the last scrolls the row to its end.
   */
  @Test
  fun theSelectedTabScrollsIntoView() {
    val session = session((1..8).map { "File$it.java" })
    showPhone(session) {
      waitForIdle()
      assertTrue(tabRowScroll().maxValue() > 0f, "the tabs fit; no scrolling to check")
      session.selectEditor(session.state.value.editors.last().path)
      fakeBackend.settle()
      waitForIdle()
      assertTrue(tabRowScroll().value() > 0f, "the row did not scroll to the selected last tab")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/79
   *
   * On a phone held upright the breadcrumbs are the editor island's footer, under the editor, not
   * in the status bar at the screen's bottom.
   */
  @Test
  fun theBreadcrumbsAreTheEditorsFooter() {
    val session = session(listOf("Main.java"), "demo", "Crumb.java")
    showPhone(session) {
      waitUntil(timeoutMillis = 5_000) { session.state.value.breadcrumbs.isNotEmpty() }
      waitForIdle()
      val island = islands().first { (bounds, _) -> bounds.left in 0f..1f }.first
      val crumb = onNodeWithText("Crumb.java").fetchSemanticsNode().boundsInRoot
      assertTrue(
        crumb.top >= island.top && crumb.bottom <= island.bottom,
        "crumb $crumb outside the editor island $island",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A low docked list cuts one of the bars under the editor. What it leaves of that bar is the
   * editor's background and takes no clicks; a bar wholly over the list stays and works. When the
   * list closes, all bars are back.
   */
  @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
  @Test
  fun nothingOfTheBarsShowsOverALowDockedList() {
    val session = session(listOf("Main.java"), "demo", "Crumb.java")
    var isListOpen by mutableStateOf(false)
    var listHeight by mutableStateOf(0)
    var keyboard by mutableStateOf(0)
    val insets =
      object : PlatformWindowInsets {
        override val ime
          get() = PlatformInsets(bottom = keyboard)
      }
    showUi(
      411,
      800,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalPlatformWindowInsets provides insets,
        ) {
          Box(Modifier.padding(bottom = keyboard.dp)) {
            ClientScreen(session.state.collectAsState().value, session)
          }
          if (isListOpen)
            AppPopup(PopupPlacement(IntOffset(40, 50), 0), focusable = false, docks = true) {
              Box(Modifier.fillMaxWidth().height(listHeight.dp).background(Color.Green))
            }
        }
      },
    ) {
      waitUntil(timeoutMillis = 5_000) { session.state.value.breadcrumbs.isNotEmpty() }
      val background = Color(checkNotNull(session.state.value.scheme).background).toArgb()
      // The focus in the editor brings Undo and Redo over the keyboard.
      onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(200f, 300f)) }
      for (height in listOf(0, 300)) {
        keyboard = height
        isListOpen = false
        waitForIdle()
        val crumb = onNodeWithText("Crumb.java").fetchSemanticsNode().boundsInRoot
        val crumbsBottom =
          islands().first { (bounds, _) -> bounds.left in 0f..1f }.first.bottom.toInt()
        // Without the editor's frame, which goes on at both sides.
        fun colours(rows: IntRange) =
          onAllNodes(isRoot()).onFirst().captureToImage().toPixelMap().let { pixels ->
            rows.map { y -> (1 until 410).map { x -> pixels[x, y].toArgb() } }
          }
        fun tapTheCrumb() {
          onAllNodes(isRoot()).onFirst().performTouchInput { click(crumb.center) }
          waitForIdle()
          fakeBackend.settle()
        }
        fun openList(top: Int) {
          listHeight = 800 - height - top
          isListOpen = true
          waitForIdle()
        }
        val bars = crumb.top.toInt() until 800 - height
        val before = colours(bars)

        // It cuts the breadcrumbs, as with two entries.
        var top = crumb.center.y.toInt()
        openList(top)
        val overTheList = colours(bars.first until top).flatten().toSet()
        assertEquals(setOf(background), overTheList, "keyboard $height")
        tapTheCrumb()
        assertNull(session.state.value.crumbBar, "keyboard $height: a tap went through")

        // It cuts the bar under the breadcrumbs, as with one entry.
        top = crumbsBottom + 6
        openList(top)
        val crumbs = bars.first until crumbsBottom - 1
        assertEquals(before.take(crumbs.count()), colours(crumbs), "keyboard $height: breadcrumbs")
        val underTheCrumbs = colours(crumbsBottom + 1 until top).flatten().toSet()
        assertEquals(setOf(background), underTheCrumbs, "keyboard $height: the bar under them")

        isListOpen = false
        waitForIdle()
        assertEquals(before, colours(bars), "keyboard $height: the bars are back")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/109
   *
   * After the last tab closes, a sideways swipe where the tab row was turns the page: the gone
   * row's scroll (here 278 of 1826 to the right) no longer takes the swipe for itself.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aSwipeAfterTheLastTabClosesTurnsThePage() {
    val session = session((1..12).map { "File$it.java" })
    showPhone(session) {
      onRoot().performTouchInput { swipe(Offset(300f, 48f), Offset(100f, 48f), 300) }
      waitForIdle()
      assertTrue(tabRowScroll().value() > 0f, "the tab row scrolled")
      session.state.value.editors.forEach { session.closeEditor(it.path) }
      fakeBackend.settle()
      waitForIdle()
      onRoot().performTouchInput { swipe(Offset(100f, 48f), Offset(350f, 48f), 300) }
      mainClock.advanceTimeBy(2_000)
      waitForIdle()
      assertTrue(
        boundsOfText("Project").let { it.right > it.left },
        "the Project page shows",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/109
   *
   * After the last tab closes, a sideways swipe where the editor was turns the page: the gone
   * editor's sideways scroll (scrolled right along a long line) no longer takes the swipe.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aSwipeAfterTheEditorClosesTurnsThePage() {
    val session = session(listOf("Wide.java"), text = "class A { ${"int a; ".repeat(60)}}\n")
    showPhone(session) {
      onRoot().performTouchInput { swipe(Offset(300f, 300f), Offset(100f, 300f), 300) }
      waitForIdle()
      session.state.value.editors.forEach { session.closeEditor(it.path) }
      fakeBackend.settle()
      waitForIdle()
      onRoot().performTouchInput { swipe(Offset(100f, 300f), Offset(350f, 300f), 300) }
      mainClock.advanceTimeBy(2_000)
      waitForIdle()
      assertTrue(
        boundsOfText("Project").let { it.right > it.left },
        "the Project page shows",
      )
    }
  }

  /** The tool window bar's button for [name]: the lowest node with that description. */
  private fun ComposeUiTest.barButton(name: String) =
    onAllNodesWithContentDescription(name).fetchSemanticsNodes().maxBy { it.boundsInRoot.top }

  /**
   * Whether the editor page shows: a text containing [name] (the tab) lies inside the 411 dp
   * screen.
   */
  private fun ComposeUiTest.editorPageShows(name: String) =
    onAllNodesWithText(name, substring = true).fetchSemanticsNodes().any { node ->
      node.boundsInRoot.let { it.left >= 0f && it.right <= 411f && it.right > it.left }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/447
   *
   * On a phone held upright, a finger tapping an open window's bar button closes it, and with the
   * last window of the left page gone the editor page shows again (docs/mobile-layout.md, "Tapping
   * it again closes it"). On the S24+ the second tap left Project open.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun tappingAnOpenWindowsButtonClosesIt() {
    val session = session(listOf("Main.java"))
    showPhone(session) {
      waitUntil(timeoutMillis = 5_000) { editorPageShows("Main.java") }
      val button = barButton("Project").boundsInRoot.center
      onRoot().performTouchInput { click(button) }
      mainClock.advanceTimeBy(2_000)
      waitForIdle()
      assertTrue(!editorPageShows("Main.java"), "the first tap opens the Project page")
      onRoot().performTouchInput { click(button) }
      mainClock.advanceTimeBy(2_000)
      waitForIdle()
      assertTrue(editorPageShows("Main.java"), "the second tap closes Project: the editor page")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1140
   *
   * Back on an upright phone goes from a tool window's page to the editor, which gets the focus:
   * the keys and the main menu are about the editor from then on, not about Project's row, which
   * nobody sees any more.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun afterBackTheMainMenuIsAboutTheEditor() {
    val session = session(listOf("Main.java"))
    fun pane() = session.state.value.toolWindowsState.focusedPane
    var back: (() -> Unit)? = null
    showUi(
      411,
      800,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalBackHandler provides { enabled, onBack -> if (enabled) back = onBack },
        ) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      waitUntil(timeoutMillis = 5_000) { editorPageShows("Main.java") }
      for ((name, itsPane) in
        listOf("Project" to FocusedPane.PROJECT, "Structure" to FocusedPane.TOOL_WINDOW)) {
        val button = barButton(name).boundsInRoot.center
        onRoot().performTouchInput { click(button) }
        waitUntil("$name has the focus, not ${pane()}", 5_000) { pane() == itsPane }
        runOnIdle { checkNotNull(back)() }
        waitUntil("the editor after $name, not ${pane()}", 5_000) { pane() == FocusedPane.EDITOR }
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1140
   *
   * With the focus last in Project, Cut in Find Action and in the main menu is about its row: the
   * backend runs it, and nothing of the editor's text is taken. With the focus in the editor the
   * menu's Copy is the editor's.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun cutIsNotTheEditorsWithTheFocusInProject() {
    val calls = CopyOnWriteArrayList<RdCallActionRequest>()
    val session = session(listOf("Main.java"), text = "one two")
    fakeBackend.backend { it.recordActionCalls(calls) }
    fun row(id: String) = MenuItem(id, id = id, onClick = { session.runFoundAction(id) })
    val edit = SubMenu("Edit", listOf(row("\$Cut"), row("\$Copy")))
    var menus: List<MenuEntry> = emptyList()
    val menuBar: @Composable (List<MenuEntry>, () -> Unit, () -> Unit) -> Unit = { shown, _, _ ->
      menus = shown
    }
    val clipboard = TestClipboard()
    fun ran() = calls.map { it.actionId }.filter { it == "\$Cut" || it == "\$Copy" }
    showUi(
      1000,
      800,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalMainMenuBar provides menuBar,
          LocalClipboardManager provides clipboard,
        ) {
          val state = session.state.collectAsState().value
          ClientScreen(state.copy(mainMenu = listOf(edit)), session)
        }
      },
    ) {
      fun choose(id: String) = runOnIdle {
        menus
          .filterIsInstance<SubMenu>()
          .first { it.label == "Edit" }
          .entries
          .filterIsInstance<MenuItem>()
          .first { it.id == id }
          .onClick()
      }
      waitForIdle()
      session.paneFocused(FocusedPane.PROJECT)
      fakeBackend.settle()
      waitForIdle()
      runOnIdle { session.chooseAction("\$Cut") }
      waitUntil("Find Action's Cut: ${ran()}", 5_000) { ran() == listOf("\$Cut") }
      choose("\$Cut")
      waitUntil("the menu's Cut: ${ran()}", 5_000) { ran() == listOf("\$Cut", "\$Cut") }
      assertNull(clipboard.copied)

      session.paneFocused(FocusedPane.EDITOR)
      fakeBackend.settle()
      waitForIdle()
      choose("\$Copy")
      fakeBackend.settle()
      waitForIdle()
      assertEquals(2, ran().size)
      assertEquals("one two", clipboard.copied?.text?.trim())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1144
   *
   * Paste and Cut chosen in Find Action are the find bar's when that had the focus before. They
   * changed the open file.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun findActionsPasteIsTheFieldsThatHadTheFocus() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    val session = session(listOf("Main.java"), text = "one two")
    val clipboard = TestClipboard()
    showUi(
      1000,
      800,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
        ) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      fun settle() {
        waitForIdle()
        fakeBackend.settle()
        waitForIdle()
      }
      fun find(actionId: String) {
        runOnIdle { checkNotNull(session.searchEverywhere).open(SearchTab.ACTIONS) }
        settle()
        checkNotNull(session.state.value.search)
        runOnIdle {
          checkNotNull(session.searchEverywhere).close()
          session.chooseAction(actionId)
        }
        settle()
      }
      fun texts() = session.state.value.editors.map { it.text }
      settle()
      onRoot().performTouchInput { click(Offset(600f, 300f)) }
      settle()
      onRoot().performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.F) } }
      settle()
      onNode(isFocused() and hasSetTextAction()).performTextInput("price")
      settle()
      val before = texts()
      clipboard.copied = AnnotatedString("sum")
      find("\$Paste")
      onNodeWithText("pricesum").assertExists()
      // Nothing is selected there: nothing is cut, not the file's line either.
      find("\$Cut")
      onNodeWithText("pricesum").assertExists()
      assertEquals("sum", clipboard.copied?.text)
      assertEquals(before, texts())
      // Escape gives the editor the focus: Copy is about the file again.
      onNode(isFocused() and hasSetTextAction()).performKeyInput { pressKey(Key.Escape) }
      settle()
      find("\$Copy")
      assertEquals("one two", clipboard.copied?.text?.trim())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1149
   *
   * Git > Branches… of the main menu: once its popup, which the backend paints, is closed, the view
   * that had the keys before has them again.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun theFocusComesBackAfterAPopupOfTheMainMenu() {
    val session = session(listOf("Main.java"), text = "one two")
    lateinit var popup: LxWindow
    val branches =
      MenuItem(
        "Branches…",
        onClick = { fakeBackend.backend { popup = it.showLuxPopup(7, LxSize(200, 100)) } },
      )
    val menu = listOf(SubMenu("Git", listOf(branches)))
    showUi(
      411,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value.copy(mainMenu = menu), session)
        }
      },
    ) {
      fun settle() {
        waitForIdle()
        fakeBackend.settle()
        waitForIdle()
      }
      fun editorHasKeys() =
        onAllNodes(isFocused()).fetchSemanticsNodes().any {
          it.boundsInRoot.height in 200f..780f
        }
      settle()
      onRoot().performTouchInput { click(Offset(200f, 300f)) }
      settle()
      assertTrue(editorHasKeys(), "before")
      onNodeWithContentDescription("Main Menu").performClick()
      settle()
      for (row in listOf("Git", "Branches…")) {
        onAllNodesWithText(row, useUnmergedTree = true).onLast().performClick()
        settle()
      }
      waitUntil(timeoutMillis = 5_000) { session.state.value.luxDialogs.size == 1 }
      settle()
      assertFalse(editorHasKeys(), "the popup has the keys")
      fakeBackend.backend { popup.visible.set(false) }
      waitUntil(timeoutMillis = 5_000) { session.state.value.luxDialogs.isEmpty() }
      settle()
      assertTrue(editorHasKeys(), "after")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/551
   *
   * A phone held sideways shows the Debug window at the side, about 265 dp wide: the variables are
   * under the frames there. Side by side, a frame read "main:…".
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun sidewaysTheVariablesAreUnderTheFrames() {
    val session = session(listOf("Main.java"))
    val frame = DebugFrame(JsonPrimitive(1), listOf(TextFragment("main:5, Main", 0, null)))
    val tab =
      DebugTab(
        "9",
        "Main",
        paused = true,
        view = DebugView.THREADS,
        pause =
          DebugPause(
            JsonPrimitive(1),
            thread = null,
            frame = frame.id,
            threadsLoading = false,
            frames = listOf(frame),
            framesLoading = false,
          ),
      )
    val debug = DebugState(listOf(tab), tab.id)
    showUi(
      891,
      411,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          ClientScreen(
            state.copy(
              debug = debug,
              toolWindowsState =
                state.toolWindowsState.copy(
                  toolWindows = state.toolWindowsState.toolWindows.withDebug(debug),
                  showRequest = ShowRequest(DEBUG_WINDOW, 1),
                ),
            ),
            session,
          )
        }
      },
    ) {
      waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText("main:5, Main").fetchSemanticsNodes().isNotEmpty()
      }
      mainClock.advanceTimeBy(2_000)
      waitForIdle()
      val row = boundsOfText("main:5, Main")
      val variables = boundsOfText("Variables are not available")
      assertTrue(variables.left < row.right, "variables at $variables, beside the frame at $row")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/359
   *
   * A double tap in the Structure window the backend paints: its focus request turns an upright
   * phone back to the editor page, as a double tap in Ideate's own trees does.
   */
  @Test
  fun `the backend's focus request shows the editor page on a phone`() {
    val session = session(listOf("Main.java"))
    var backendRequests by mutableStateOf(0)
    showUi(
      411,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(
            session.state
              .collectAsState()
              .value
              .copy(
                editorFocusRequests = backendRequests,
                toolWindowsState =
                  session.state.value.toolWindowsState.copy(
                    showRequest = ShowRequest(ToolWindow.STRUCTURE.id, 1),
                  ),
              ),
            session,
          )
        }
      },
    ) {
      waitUntil(timeoutMillis = 5_000) { !editorPageShows("Main.java") }
      backendRequests++
      waitUntil(timeoutMillis = 5_000) { editorPageShows("Main.java") }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1164
   *
   * The frame with the focus goes away when the run ends. The Debug window is the active one all
   * the same: closing it gives the focus to the editor.
   */
  @Test fun closingDebugAfterTheRunFocusesTheEditor() = debugEnds(411)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1164 */
  @Test fun closingDebugAfterTheRunFocusesTheEditorOnAWideScreen() = debugEnds(1200)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1164
   *
   * The same when it is the backend that takes the window away.
   */
  @Test
  fun aWindowTheBackendTakesAwayLeavesTheFocusToTheEditor() = debugEnds(1200, byBackend = true)

  @OptIn(ExperimentalTestApi::class)
  private fun debugEnds(width: Int, byBackend: Boolean = false) {
    val session = session(listOf("Main.java"))
    val frame = DebugFrame(JsonPrimitive(1), listOf(TextFragment("main:5, Main", 0, null)))
    val pause =
      DebugPause(
        JsonPrimitive(1),
        thread = null,
        frame = frame.id,
        threadsLoading = false,
        frames = listOf(frame),
        framesLoading = false,
      )
    val paused = DebugTab("9", "Main", paused = true, view = DebugView.THREADS, pause = pause)
    var tab by mutableStateOf<DebugTab?>(paused)
    showUi(
      width,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          val debug = DebugState(listOfNotNull(tab), tab?.id)
          ClientScreen(
            state.copy(
              debug = debug,
              toolWindowsState =
                state.toolWindowsState.copy(
                  toolWindows = state.toolWindowsState.toolWindows.withDebug(debug),
                  showRequest = ShowRequest(DEBUG_WINDOW, 1),
                ),
            ),
            session,
          )
        }
      },
    ) {
      fun focused() =
        onRoot().fetchSemanticsNode().all().filter {
          it.config.getOrNull(SemanticsProperties.Focused) == true
        }
      waitUntil("the frame", 5_000) {
        onAllNodesWithText("main:5, Main").fetchSemanticsNodes().isNotEmpty()
      }
      onNodeWithText("main:5, Main").performMouseInput { click() }
      waitUntil("the frame's focus", 5_000) { focused().isNotEmpty() }
      tab = paused.copy(paused = false, view = DebugView.CONSOLE, pause = null)
      mainClock.advanceTimeBy(1_000)
      waitForIdle()
      if (byBackend) tab = null
      else {
        val button = barButton("Debug").boundsInRoot.center
        onRoot().performMouseInput { click(button) }
      }
      waitUntil("the editor's focus", 5_000) {
        // The editor's view: higher than a button or a row, and not the whole screen, which has the
        // focus when no view has it.
        focused().any { it.boundsInRoot.height > 200 && it.boundsInRoot.height < 800 }
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1150
   *
   * Smart Step Into from the Debug window of an upright phone: the call is chosen in the editor, so
   * its page comes to the front.
   */
  @Test fun smartStepIntoShowsTheEditorOnAPhone() = smartStepShowsTheEditor(inText = true)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1150
   *
   * The popup for calls without a place in the text belongs to the editor too.
   */
  @Test fun smartStepIntosPopupShowsTheEditorOnAPhone() = smartStepShowsTheEditor(inText = false)

  private fun smartStepShowsTheEditor(inText: Boolean) {
    val session = session(listOf("Main.java"), text = "a(b())")
    val targets =
      listOf(
        SmartStepTarget(JsonPrimitive(1), "a", null, 0.takeIf { inText }, 1.takeIf { inText }),
        SmartStepTarget(JsonPrimitive(2), "b", null, 2.takeIf { inText }, 3.takeIf { inText }),
      )
    var step by mutableStateOf<SmartStep?>(null)
    showUi(
      411,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          val pause =
            DebugPause(
              JsonPrimitive(1),
              thread = null,
              frame = null,
              threadsLoading = false,
              smartStep = step,
            )
          val tab = DebugTab("9", "Main", paused = true, view = DebugView.THREADS, pause = pause)
          val point = ExecutionPoint(checkNotNull(state.selectedEditor), 0, true)
          val debug = DebugState(listOf(tab), tab.id, executionPoint = point)
          ClientScreen(
            state.copy(
              debug = debug,
              toolWindowsState =
                state.toolWindowsState.copy(
                  toolWindows = state.toolWindowsState.toolWindows.withDebug(debug),
                  showRequest = ShowRequest(DEBUG_WINDOW, 1),
                ),
            ),
            session,
          )
        }
      },
    ) {
      waitUntil(timeoutMillis = 5_000) { !editorPageShows("Main.java") }
      step = SmartStep.of(targets)
      waitUntil("the editor's page", 5_000) { editorPageShows("Main.java") }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1150
   *
   * Show Execution Point from a tool window: an upright phone shows the line (D144).
   */
  @Test fun showExecutionPointShowsTheEditorOnAPhone() = assertEquals(1, showExecutionPoint(411))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1150
   *
   * Beside the window the editor is visible: the focus stays, as in IntelliJ.
   */
  @Test
  fun showExecutionPointLeavesTheFocusOnAWideScreen() = assertEquals(0, showExecutionPoint(1200))

  /** Show Execution Point in a window [width] wide: how often the editor was asked to the front. */
  private fun showExecutionPoint(width: Int): Int {
    val session = session(listOf("Main.java"))
    val isPhone = width < 600
    showUi(
      width,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          val windows =
            state.toolWindowsState.copy(showRequest = ShowRequest(ToolWindow.STRUCTURE.id, 1))
          ClientScreen(state.copy(toolWindowsState = windows), session)
        }
      },
    ) {
      if (isPhone) waitUntil(timeoutMillis = 5_000) { !editorPageShows("Main.java") }
      waitForIdle()
      session.shownPoints.tryEmit(Unit)
      waitForIdle()
      if (isPhone) waitUntil("the page", 5_000) { editorPageShows("Main.java") }
    }
    return session.state.value.editorFocusRequests
  }

  /**
   * Double clicks a method in Structure on a wide screen; true when the editor has the focus. With
   * [byBackend] one click, then the focus request the backend sends for a window it paints. With
   * [newTab] the shown file has no editor for a moment after it, as a file opened anew.
   */
  @OptIn(ExperimentalTestApi::class)
  private fun editorFocusedAfterDoubleClick(
    finger: Boolean,
    byBackend: Boolean = false,
    newTab: Boolean = false,
  ): Boolean {
    val session = session(listOf("Main.java"), text = "class A {\n  void hello() {}\n}\n")
    val structure =
      StructureTree(
        session.state.value.selectedEditor,
        listOf(
          StructureNode(1, "Main.java", emptyList(), -1, listOf(1)),
          StructureNode(2, "hello(): void", emptyList(), 17, emptyList()),
        ),
      )
    var focused = false
    var backendRequests by mutableStateOf(0)
    var noEditor by mutableStateOf(false)
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          ClientScreen(
            state.copy(
              editors = if (noEditor) emptyList() else state.editors,
              editorFocusRequests = backendRequests,
              structure = structure,
              toolWindowsState =
                state.toolWindowsState.copy(showRequest = ShowRequest(ToolWindow.STRUCTURE.id, 1)),
            ),
            session,
          )
        }
      },
    ) {
      waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText("hello(): void").fetchSemanticsNodes().isNotEmpty()
      }
      val row = boundsOfText("hello(): void")
      fun editorHasFocus() =
        onRoot().fetchSemanticsNode().all().any {
          it.config.getOrNull(SemanticsProperties.Focused) == true &&
            it.boundsInRoot.left > row.right.value
        }
      onNodeWithText("hello(): void").performMouseInput { click() }
      mainClock.advanceTimeBy(1_000)
      waitForIdle()
      assertFalse(editorHasFocus(), "a single click leaves the focus")
      val node = onNodeWithText("hello(): void")
      when {
        byBackend -> {
          if (finger) node.performTouchInput { click() } else node.performMouseInput { click() }
          mainClock.advanceTimeBy(1_000)
          backendRequests++
          waitForIdle()
        }
        finger -> node.performTouchInput { doubleClick() }
        else -> node.performMouseInput { doubleClick() }
      }
      mainClock.advanceTimeBy(1_000)
      waitForIdle()
      if (newTab) {
        for (gone in listOf(true, false)) {
          noEditor = gone
          waitForIdle()
          mainClock.advanceTimeBy(1_000)
          waitForIdle()
          if (gone) assertFalse(editorHasFocus(), "no editor, no focus")
        }
      }
      focused = editorHasFocus()
    }
    return focused
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/359
   *
   * A double click in Structure gives the editor the focus, as in IntelliJ.
   */
  @Test
  fun `a double click in Structure gives the editor the focus`() {
    assertTrue(editorFocusedAfterDoubleClick(finger = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/359
   *
   * A finger's double tap too: a soft keyboard that was closed stays closed without holding the
   * focus back (issue 900).
   */
  @Test
  fun `a double tap by finger gives the editor the focus`() {
    assertTrue(editorFocusedAfterDoubleClick(finger = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/359
   *
   * A file opened anew has no editor at first: the focus went with the old one's and stayed away.
   */
  @Test
  fun `a file opened anew gets the focus once its editor shows`() {
    assertTrue(editorFocusedAfterDoubleClick(finger = false, newTab = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/359
   *
   * The backend's own request, for a window it paints: followed for the mouse.
   */
  @Test
  fun `the backend's focus request gives the editor the focus`() {
    assertTrue(editorFocusedAfterDoubleClick(finger = false, byBackend = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/359
   *
   * After a finger's press the backend's request is followed as well (issue 900).
   */
  @Test
  fun `the backend's focus request gives the editor the focus after a finger's press`() {
    assertTrue(editorFocusedAfterDoubleClick(finger = true, byBackend = true))
  }

  internal object DesktopPopups : PopupHost by WindowLayerPopupHost {
    override val framesPopups = true
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/861
   *
   * Go to File by keys right after the start: with no press yet, the editor takes the focus, on a
   * phone too (issue 900).
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun `before any press the backend's focus request is followed`() {
    val session = session(listOf("Main.java"))
    // The session's count, which only rises: a screen made anew does not answer the last one again.
    var backendRequests by mutableStateOf(0)
    for (isDesktop in listOf(true, false)) {
      showUi(
        1200,
        800,
        {
          CompositionLocalProvider(
            LocalClientFonts provides testFonts,
            LocalPopupHost provides if (isDesktop) DesktopPopups else WindowLayerPopupHost,
          ) {
            val state = session.state.collectAsState().value
            ClientScreen(state.copy(editorFocusRequests = backendRequests), session)
          }
        },
      ) {
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        backendRequests++
        waitForIdle()
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        // The window's root starts at 0.
        val focused =
          onRoot().fetchSemanticsNode().all().any {
            it.config.getOrNull(SemanticsProperties.Focused) == true && it.boundsInRoot.left > 0
          }
        assertTrue(focused, "desktop $isDesktop")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/732
   *
   * The buttons in a side window's header show without the focus while a finger is used, also
   * before the first press. A click with a mouse on the same screen brings IntelliJ's rule back.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun `a finger needs no focus for the header's buttons`() {
    val session = session(listOf("Main.java"))
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      fun buttonsShow(): Boolean {
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        return onAllNodesWithContentDescription("Hide").fetchSemanticsNodes().isNotEmpty()
      }
      val inEditor = Offset(800f, 300f)
      assertTrue(buttonsShow(), "before any press")
      onRoot().performMouseInput { click(inEditor) }
      assertFalse(buttonsShow(), "a mouse")
      onRoot().performTouchInput { click(inEditor) }
      assertTrue(buttonsShow(), "a finger")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1025
   *
   * With IntelliJ's setting on, the buttons show with a mouse too, without focus or hover.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun `the setting shows the header's buttons always`() {
    val session = session(listOf("Main.java"))
    var isOn by mutableStateOf(false)
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          val windows = state.toolWindowsState.copy(alwaysShowsHeaderIcons = isOn)
          ClientScreen(state.copy(toolWindowsState = windows), session)
        }
      },
    ) {
      fun hideButtons(): Int {
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        return onAllNodesWithContentDescription("Hide").fetchSemanticsNodes().size
      }
      onRoot().performMouseInput { click(Offset(800f, 300f)) }
      assertEquals(0, hideButtons())
      isOn = true
      assertEquals(1, hideButtons())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/552
   *
   * The focus goes with the editor that had it. Something on the screen has it then, as no key
   * reaches a screen without focus.
   */
  @Test
  fun `the screen has the focus when the focused editor closes`() {
    val session = session(listOf("Main.java"))
    var closed by mutableStateOf(false)
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          ClientScreen(if (closed) state.copy(editors = emptyList()) else state, session)
        }
      },
    ) {
      fun focused() =
        onRoot().fetchSemanticsNode().all().filter {
          it.config.getOrNull(SemanticsProperties.Focused) == true
        }
      waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText("Main.java", substring = true).fetchSemanticsNodes().isNotEmpty()
      }
      onRoot().performMouseInput { click(Offset(900f, 300f)) }
      waitForIdle()
      assertTrue(focused().single().boundsInRoot.left > 0f, "the editor has the focus")
      closed = true
      waitForIdle()
      mainClock.advanceTimeBy(1_000)
      waitForIdle()
      assertEquals(1, focused().size)
    }
  }

  /**
   * The backend shows a window that has no stripe button yet, e.g. Find after Open in Find Window:
   * it is under ⋯, and opens all the same.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   */
  @Test
  fun aWindowUnderMoreOpensWhenTheBackendShowsIt() {
    val find = BackendToolWindow("Find", "Find", null, "BOTTOM")
    val session = session(listOf("Main.java"))
    assertEquals(listOf("Find"), toolWindowButtons(listOf(find)).more.map { it.id })
    showUi(
      891,
      411,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          ClientScreen(
            state.copy(
              toolWindowsState =
                state.toolWindowsState.copy(
                  toolWindows = listOf(find),
                  showRequest = ShowRequest("Find", 1),
                ),
            ),
            session,
          )
        }
      },
    ) {
      waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText("Find").fetchSemanticsNodes().isNotEmpty()
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1042
   *
   * The backend hides a window whose last tab closed (Duplicates) and takes its button away at the
   * same time. The window stayed on screen, empty.
   */
  @Test
  fun aWindowThatLosesItsButtonIsHidden() {
    val duplicates = BackendToolWindow("Duplicates", "Duplicates", null, "BOTTOM")
    val session = session(listOf("Main.java"))
    var window by mutableStateOf(duplicates)
    var request by mutableStateOf(ShowRequest("Duplicates", 1))
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          ClientScreen(
            state.copy(
              toolWindowsState =
                state.toolWindowsState.copy(toolWindows = listOf(window), showRequest = request),
            ),
            session,
          )
        }
      },
    ) {
      waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText("Duplicates").fetchSemanticsNodes().isNotEmpty()
      }
      // The cross of its last tab: the press asks for the focus while the window already goes.
      mainClock.autoAdvance = false
      onAllNodesWithText("Duplicates").onFirst().performMouseInput { click() }
      window = duplicates.copy(available = false)
      request = ShowRequest("Duplicates", 2, show = false)
      mainClock.autoAdvance = true
      waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText("Duplicates").fetchSemanticsNodes().isEmpty()
      }
      waitForIdle()
      assertTrue(
        onRoot().fetchSemanticsNode().all().any {
          // The screen itself takes the focus where nothing else has it.
          it.config.getOrNull(SemanticsProperties.Focused) == true && it.boundsInRoot.left > 0
        },
        "the editor has the focus",
      )
    }
  }
}
