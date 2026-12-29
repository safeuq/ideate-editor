package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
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
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.jetbrains.codeWithMe.model.RdProjectScope
import com.jetbrains.codeWithMe.model.TabsColorInfo
import com.jetbrains.codeWithMe.model.editorTabsModel
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeColorEntry
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeModel
import com.jetbrains.ide.model.highlighterRegistration.DefaultRegistryModel
import com.jetbrains.ide.model.highlighterRegistration.highlighterRegistrationHostModel
import com.jetbrains.rd.ide.model.AsyncActionUpdateRequest
import com.jetbrains.rd.ide.model.FileEditorTimestampModel
import com.jetbrains.rd.ide.model.IdeaColorKey
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RgbColor
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.VirtualFileTimestampModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.solutionModel
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.CloseButtonPosition
import io.github.safeuq.ideate.client.session.DockPlace
import io.github.safeuq.ideate.client.session.DropSide
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorTab
import io.github.safeuq.ideate.client.session.EditorTabActions
import io.github.safeuq.ideate.client.session.EditorTabsOptions
import io.github.safeuq.ideate.client.session.FileStructureElement
import io.github.safeuq.ideate.client.session.FileStructureRow
import io.github.safeuq.ideate.client.session.FileStructureState
import io.github.safeuq.ideate.client.session.FindInFilesOpen
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.RecentFile
import io.github.safeuq.ideate.client.session.RecentFileKind
import io.github.safeuq.ideate.client.session.RecentFileLists
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SettingsTree
import io.github.safeuq.ideate.client.session.SplitActions
import io.github.safeuq.ideate.client.session.SplitTree
import io.github.safeuq.ideate.client.session.StatusWidget
import io.github.safeuq.ideate.client.session.TabDrop
import io.github.safeuq.ideate.client.session.TabPlacement
import io.github.safeuq.ideate.client.session.ToolWindowFocus
import io.github.safeuq.ideate.client.session.editorIn
import io.github.safeuq.ideate.client.session.terminal.terminalEditorPath
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.differentPixels
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.openSecondEditor
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.DARK
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARK
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The editor area's windows on screen (docs/plans/editor-splits.md), macOS keymap. */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class EditorSplitsTest {
  private val fakeBackend = FakeBackend()
  private lateinit var session: ClientSession
  private val windows = ToolWindowState()
  private val one = "/home/demo/One.java"
  private var two = "/home/demo/Two.java"

  @AfterTest
  fun reset() {
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /** The soft keyboard's height in dp; 0: closed. */
  private var keyboard by mutableStateOf(0)

  /** The window's size, sideways at first. */
  private var size by mutableStateOf(DpSize.Zero)
  private val upright = DpSize(500.dp, 700.dp)

  private var findInFiles by mutableStateOf<FindInFilesOpen?>(null)
  private var fileStructure by mutableStateOf<FileStructureState?>(null)

  /** How often the soft keyboard was told to close. */
  private var keyboardHides = 0
  /** The soft keyboard floats: it is open and takes no room. */
  private var floatingKeyboard = false
  private val softwareKeyboard =
    object : SoftwareKeyboardController {
      override fun show() = Unit

      override fun hide() {
        keyboardHides++
      }
    }

  /** Null: no docks, as on Android. */
  private var dockTitle: String? = null
  private var closeDock: () -> Unit = {}

  private var dockWidth = DOCK_WIDTH

  /** A dock is a part of the test's window, [dockWidth] wide, right of the main one. */
  private val dockWindow =
    object : EditorDockHost {
      @Composable
      override fun Window(
        title: String,
        place: WindowBounds?,
        onPlaced: (() -> DockPlace) -> Unit,
        onClose: () -> Unit,
        content: @Composable () -> Unit,
      ) {
        SideEffect {
          dockTitle = title
          closeDock = onClose
          dockPlace = place
        }
        Box(Modifier.offset(x = size.width).size(dockWidth.dp, size.height)) { content() }
      }

      override fun placeAround(pointer: Offset, size: Size) =
        DockPlace(WindowBounds(pointer.x.toInt(), pointer.y.toInt(), size.width.toInt(), 1), null)
    }
  private var dockPlace: WindowBounds? = null

  /** The status bar's text instead of the last log line, which has a time in it. */
  private var statusText: String? = null

  /** One.java and Two.java open in one window, Two.java selected. */
  private fun screen(
    width: Int = 1200,
    height: Int = 700,
    withDocks: Boolean = false,
    advancedSettings: String? = null,
    check: ComposeUiTest.() -> Unit,
  ) {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    lateinit var project: RdProjectId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.answerToolbarGroups(menuGroups, askedMenus)
      val solution = protocol.addSolution(1, "/home/demo")
      project = solution.projectId
      // The settings are read once the project is loaded.
      if (advancedSettings != null) solution.isLoaded.set(true)
    }
    fakeBackend.settle()
    val folder = Files.createTempDirectory("ideate").toFile()
    if (advancedSettings != null)
      folder
        .resolve("options/advancedSettings.xml")
        .apply { parentFile.mkdirs() }
        .writeText(
          """<application><component name="AdvancedSettings"><option name="settings"><map>$advancedSettings</map></option></component></application>""",
        )
    val workspace = JetBrainsWorkspace(emptyList(), folder)
    val editors = OpenEditors(MemoryText(), workspace, opensWindows = withDocks)
    session = fakeBackend.session("/home/demo", savedEditors = editors.slot("link"))
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    openFile(project, one, 6)
    openFile(project, two, 7)
    size = DpSize(width.dp, height.dp)
    showUi(
      if (withDocks) width + dockWidth else width,
      height,
      {
        val insets =
          object : PlatformWindowInsets {
            override val ime = PlatformInsets(bottom = keyboard)
          }
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalPlatformWindowInsets provides insets,
          LocalSoftwareKeyboardController provides softwareKeyboard,
          LocalSoftKeyboardOpen provides { floatingKeyboard || keyboard > 0 },
          LocalEditorDock provides dockWindow.takeIf { withDocks },
        ) {
          val state =
            session.state
              .collectAsState()
              .value
              .copy(
                connectionState = session.state.value.connectionState.copy(failure = statusText),
                findInFiles = findInFiles,
                fileStructure = fileStructure,
                recentFiles = recentFiles,
              )
              .let { if (mainMenu.isEmpty()) it else it.copy(mainMenu = mainMenu) }
          // The dock is drawn beside the root's content, which must be wide enough for clicks
          // there.
          if (withDocks) Spacer(Modifier.fillMaxSize())
          ResizableWindow(size) {
            // The activity's own padding (EditorActivity).
            Box(Modifier.padding(bottom = keyboard.dp)) {
              ClientScreen(state, session, windows = windows)
            }
          }
        }
      },
      check,
    )
  }

  /** The backend's menus: the ids of a group's items, which are also their texts. */
  private var menuGroups = emptyMap<String, List<String>>()
  private val askedMenus = CopyOnWriteArrayList<AsyncActionUpdateRequest>()

  /** Empty: the backend's, which has none here. */
  private var mainMenu by mutableStateOf<List<SubMenu>>(emptyList())

  private val recentFiles =
    RecentFileLists(
      mapOf(
        RecentFileKind.RECENTLY_OPENED to
          listOf(
            RecentFile(RdFileIdNew(7, 7, 0), "Two.java"),
            RecentFile(RdFileIdNew(6, 6, 0), "One.java"),
          ),
      ),
      selectedId = 7,
    )

  private val secondEditors = mutableMapOf<RdFileId, () -> SuccessfulRequestComposite>()
  private val ids = mutableMapOf<String, Int>()
  private var asked = 0

  private fun openFile(project: RdProjectId, path: String, id: Int) {
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { composite = it.answerFileOpen(project, path, id, 24, known = ids) }
    session.open(path)
    fakeBackend.settle()
    val lines = (1..60).joinToString("\n") { "// line $it" }
    val text = "class ${path.substringAfterLast('/').substringBefore('.')} {}\n$lines\n"
    fakeBackend.backend { protocol ->
      val fileId = RdFileIdNew(id, id, 0)
      val documentId = protocol.openDocument(project, path, text, fileId = fileId, withCaret = true)
      protocol.setCompositeEditor(composite, 24)
      // The backend's answer when a file is asked for once more, for another window or reopened.
      secondEditors[fileId] = {
        val editor = 25 + 100 * id + asked++
        val second = RdFileEditorCompositeId(fileId, "c", editor, project)
        protocol.addComposite(fileId, second)
        protocol.openSecondEditor(project, documentId, text, editor)
        protocol.setCompositeEditor(second, editor)
        SuccessfulRequestComposite(second)
      }
      protocol.solutionFor(project).fileEditorsModel.requestComposite.set { query ->
        secondEditors.getValue(query.fileId)()
      }
    }
    fakeBackend.settle()
  }

  private fun splitters() = session.state.value.splitters

  /** The windows' tabs, the selected ones with a star, the current window in brackets. */
  private fun shown() =
    splitters().orderedWindows.joinToString(" | ") { window ->
      window.paths
        .joinToString(" ") {
          (if (it == window.selected) "*" else "") + it.substringAfterLast('/').dropLast(5)
        }
        .let { if (window.id == splitters().currentId) "($it)" else it }
    }

  private fun ComposeUiTest.settle() {
    waitForIdle()
    fakeBackend.settle()
    waitForIdle()
  }

  private fun ComposeUiTest.run(action: SplitActions) {
    assertTrue(session.runSplitAction(action.id), "$action is off")
    settle()
  }

  private fun ComposeUiTest.press(key: Key, modifiers: List<Key> = emptyList()) {
    onAllNodes(isRoot()).onLast().performKeyInput { withKeysDown(modifiers) { pressKey(key) } }
    settle()
  }

  /** At a share of the screen's width; Project takes the first third. */
  private fun ComposeUiTest.clickEditor(share: Float) {
    onAllNodes(isRoot()).onLast().performMouseInput {
      click(Offset(width * share, height * 0.5f))
    }
    settle()
  }

  private fun ComposeUiTest.type(letter: Key) = press(letter)

  private fun textOf(path: String) = session.state.value.editors.first { it.path == path }.text

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Split and Move Right puts the file in a window beside the first one, with the keyboard in it. A
   * press in the other window makes that one current, and the keyboard goes there.
   */
  @Test
  fun aPressInAWindowMakesItCurrent() = screen {
    clickEditor(0.5f)
    run(SplitActions.MOVE_RIGHT)
    assertEquals("*One | (*Two)", shown())
    type(Key.X)
    assertTrue('x' in textOf(two), "the new window has the keyboard")
    clickEditor(0.5f)
    assertEquals("(*One) | *Two", shown())
    type(Key.Y)
    assertTrue('y' in textOf(one))
    assertFalse('y' in textOf(two))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1125
   *
   * A right click in the other window is a press like any other: its own menu, its own caret and
   * the keyboard. It was the current window's menu, and that window's caret moved.
   */
  @Test
  fun aRightClickInAWindowMakesItCurrent() = screen {
    clickEditor(0.5f)
    run(SplitActions.MOVE_RIGHT)
    assertEquals("*One | (*Two)", shown())
    pressEditor(0.5f, MouseButton.Secondary)
    assertEquals("(*One) | *Two", shown())
    press(Key.Escape)
    type(Key.Y)
    assertTrue('y' in textOf(one))
    assertFalse('y' in textOf(two))
    pressEditor(0.9f, MouseButton.Tertiary)
    assertEquals("*One | (*Two)", shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1125
   *
   * The menu's row acts on the file that was clicked.
   */
  @Test
  fun aRightClicksMenuIsForTheWindowClicked() {
    menuGroups = mapOf("EditorPopupMenu" to listOf("RenameElement"))
    screen {
      clickEditor(0.5f)
      run(SplitActions.MOVE_RIGHT)
      pressEditor(0.5f, MouseButton.Secondary)
      val calls = mutableListOf<RdCallActionRequest>()
      fakeBackend.backend { it.recordActionCalls(calls) }
      onAllNodesWithText("RenameElement").onLast().performMouseInput { click() }
      settle()
      val models = calls.single { it.actionId == "RenameElement" }.timestampSetModel.models
      assertEquals(
        listOf(RdFileIdNew(6, 6, 0)),
        models.filterIsInstance<FileEditorTimestampModel>().map {
          it.fileEditorId.compositeId.fileId
        },
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1125
   *
   * Any button takes the keyboard from a tool window; the view doesn't go to a caret out of it.
   */
  @Test
  fun everyMouseButtonFocusesTheEditor() = screen {
    for (button in listOf(MouseButton.Secondary, MouseButton.Tertiary)) {
      clickEditor(0.5f)
      press(Key.MoveHome, listOf(Key.MetaLeft))
      val top = text()
      onAllNodes(isRoot()).onLast().performMouseInput {
        moveTo(Offset(width * 0.7f, height * 0.5f))
        scroll(10f)
      }
      clickEditor(0.15f)
      assertEquals("Project", session.activeToolWindow, "$button")
      val before = text()
      assertTrue(top != before, "$button scrolls")
      // In the gutter, where the caret stays.
      pressEditor(0.39f, button)
      assertNull(session.activeToolWindow, "$button")
      // A press outside only closes the gutter's menu.
      if (button == MouseButton.Secondary) clickEditor(0.15f)
      assertTrue(before == text(), "$button stays")
    }
  }

  /** The pixels of the first window's text and line numbers, below the middle. */
  private fun ComposeUiTest.text(): List<Int> {
    val image = onAllNodes(isRoot()).onFirst().captureToImage().toAwtImage()
    val width = image.width / 3
    val height = image.height / 5
    return image.getRGB(width, height * 3, width, height, null, 0, width).toList()
  }

  private fun ComposeUiTest.pressEditor(share: Float, button: MouseButton) {
    onAllNodes(isRoot()).onLast().performMouseInput {
      click(Offset(width * share, height * 0.5f), button)
    }
    settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * ⌥Tab goes to the next window and round to the first, ⌥⇧Tab back; the keyboard goes along.
   */
  @Test
  fun altTabGoesToTheNextWindow() = screen {
    clickEditor(0.5f)
    run(SplitActions.MOVE_RIGHT)
    press(Key.Tab, listOf(Key.AltLeft))
    assertEquals("(*One) | *Two", shown())
    type(Key.X)
    assertTrue('x' in textOf(one))
    press(Key.Tab, listOf(Key.AltLeft, Key.ShiftLeft))
    assertEquals("*One | (*Two)", shown())
    type(Key.Y)
    assertTrue('y' in textOf(two))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Split Right shows the file twice; typing in one half shows in both, and Unsplit leaves one.
   */
  @Test
  fun splitRightShowsTheFileTwice() = screen {
    clickEditor(0.5f)
    run(SplitActions.SPLIT_RIGHT)
    assertEquals("One *Two | (*Two)", shown())
    type(Key.X)
    assertEquals(1, textOf(two).count { it == 'x' })
    run(SplitActions.UNSPLIT)
    assertEquals("(One *Two)", shown().replace("*Two One", "One *Two"))
    type(Key.Y)
    assertTrue('y' in textOf(two), "the keyboard stays in the editor")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/763
   *
   * `editor.open.inactive.splitter` off: a file open in the other half opens in this one too, with
   * an editor of its own that the keyboard is in.
   */
  @Test
  fun anOpenFileOpensInThisHalfToo() =
    screen(
      advancedSettings = """<entry key="editor.open.inactive.splitter" value="false" />""",
    ) {
      clickEditor(0.5f)
      run(SplitActions.MOVE_RIGHT)
      assertEquals("*One | (*Two)", shown())
      session.selectEditor(one, requestFocus = true)
      settle()
      assertEquals("*One | (Two *One)", shown())
      assertEquals(1, asked, "one more editor for the second half")
      type(Key.X)
      assertEquals(1, textOf(one).count { it == 'x' })
      clickEditor(0.5f)
      assertEquals("(*One) | Two *One", shown())
      type(Key.Y)
      assertTrue('y' in textOf(one))
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/778
   *
   * The middle button and Shift+click close a tab, also one that isn't selected; Alt+Shift+click
   * closes the others (`EditorTabbedContainer.TabMouseListener`).
   */
  @Test
  fun aMiddleClickClosesATab() = screen {
    onAllNodesWithText("One.java").onLast().performMouseInput {
      click(center, MouseButton.Tertiary)
    }
    settle()
    assertEquals("(*Two)", shown())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/778 */
  @Test
  fun aShiftClickClosesATab() = screen {
    clickTab("One.java", listOf(Key.ShiftLeft))
    assertEquals("(*Two)", shown())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/778 */
  @Test
  fun anAltShiftClickClosesTheOtherTabs() = screen {
    clickTab("One.java", listOf(Key.AltLeft, Key.ShiftLeft))
    assertEquals("(*One)", shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/786
   *
   * ⌘W closes the tab of the window with the keyboard. A half goes away with its last tab, and the
   * keyboard goes to the other one (`EditorTabbedContainer.close`, `CloseContent`).
   */
  @Test
  fun commandWClosesTheTab() = screen {
    clickEditor(0.5f)
    run(SplitActions.SPLIT_RIGHT)
    assertEquals("One *Two | (*Two)", shown())
    press(Key.W, listOf(Key.MetaLeft))
    assertEquals("(One *Two)", shown())
    type(Key.X)
    assertTrue('x' in textOf(two), "the other half has the keyboard")
    press(Key.W, listOf(Key.MetaLeft))
    assertEquals("(*One)", shown())
    type(Key.Y)
    assertTrue('y' in textOf(one), "the next tab has the keyboard")
    press(Key.W, listOf(Key.MetaLeft))
    assertEquals("()", shown())
    press(Key.W, listOf(Key.MetaLeft))
    assertEquals("()", shown())
  }

  /** Chooses a row of Window | Editor Tabs, as the menu does. */
  private fun ComposeUiTest.choose(label: String) {
    val row = editorTabsRow(label)
    assertTrue(row != null && row.enabled, "$label is off")
    checkNotNull(row).onClick()
    settle()
  }

  private fun editorTabsRow(label: String): MenuItem? =
    editorTabs().firstOrNull {
      it.label == label
    }

  private fun editorTabs(): List<MenuItem> {
    val window = session.withClientRows(listOf(SubMenu("VCS", emptyList()))).last()
    return window.entries
      .filterIsInstance<SubMenu>()
      .first { it.label == "Editor Tabs" }
      .entries
      .filterIsInstance<MenuItem>()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/785
   *
   * Select Next and Previous Tab go round and round, and the shown tab has the keyboard.
   */
  @Test
  fun nextTabGoesRound() = screen {
    clickEditor(0.5f)
    press(Key.RightBracket, listOf(Key.MetaLeft, Key.ShiftLeft))
    assertEquals("(*One Two)", shown())
    type(Key.X)
    assertTrue('x' in textOf(one))
    choose("Select Previous Tab")
    assertEquals("(One *Two)", shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/785
   *
   * The closing rows work on the part with the focus, and say so in a split.
   */
  @Test
  fun theMenuClosesTabs() = screen {
    clickEditor(0.5f)
    assertEquals(false, editorTabsRow("Close Tabs to the Right")?.enabled)
    assertEquals(false, editorTabsRow("Close All Read-Only")?.enabled)
    choose("Close Tabs to the Left")
    assertEquals("(*Two)", shown())
    assertEquals(false, editorTabsRow("Close Other Tabs")?.enabled)
    choose("Reopen Closed Tab")
    assertEquals("(*One Two)", shown())
    choose("Close Other Tabs")
    assertEquals("(*One)", shown())
    choose("Reopen Closed Tab")
    assertEquals("(One *Two)", shown())
    run(SplitActions.SPLIT_RIGHT)
    assertEquals("One *Two | (*Two)", shown())
    choose("Close All Tabs In Group")
    assertEquals("(One *Two)", shown())
    choose("Close All Tabs")
    assertEquals("()", shown())
    choose("Reopen Closed Tab")
    choose("Reopen Closed Tab")
    assertEquals(setOf(one, two), splitters().currentWindow.paths.toSet())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/785
   *
   * With the focus in a tool window the closing rows count every part, and Next Tab is its own.
   */
  @Test
  fun aToolWindowHasItsOwnTabs() = screen {
    clickEditor(0.5f)
    run(SplitActions.SPLIT_RIGHT)
    session.toolWindowFocused(ToolWindowFocus("Project", tabs = 1))
    assertEquals(false, editorTabsRow("Select Next Tab")?.enabled)
    session.toolWindowFocused(ToolWindowFocus("Project", tabs = 2))
    assertEquals(true, editorTabsRow("Select Next Tab")?.enabled)
    assertEquals(null, editorTabsRow("Close All Tabs In Group"))
    val all = EditorTabActions.CLOSE_ALL.tabsToClose(session.state.value)
    assertEquals(listOf(one, two, two), all.map { it.path })
  }

  private fun ComposeUiTest.clickTab(name: String, keys: List<Key>) {
    val root = onAllNodes(isRoot()).onLast()
    root.performKeyInput { keys.forEach { keyDown(it) } }
    onAllNodesWithText(name).onLast().performMouseInput { click() }
    root.performKeyInput { keys.forEach { keyUp(it) } }
    settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The tab's menu has the split items where IntelliJ has them, and only those that are on.
   */
  @Test
  fun theTabsMenuHasTheItemsThatAreOn() = screen {
    fun texts(vararg names: String) = names.filter {
      onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
    }
    val all = SplitActions.entries.map { it.label }.toTypedArray()
    onAllNodesWithText("One.java").onLast().performMouseInput { rightClick() }
    settle()
    assertEquals(
      listOf("Split Right", "Split and Move Right", "Split Down", "Split and Move Down"),
      texts(*all),
    )
    onAllNodesWithText("Split and Move Down").onLast().performMouseInput { click() }
    settle()
    assertEquals("*Two | (*One)", shown())
    type(Key.X)
    assertTrue('x' in textOf(one), "the new window has the keyboard")
    onAllNodesWithText("One.java").onLast().performMouseInput { rightClick() }
    settle()
    assertEquals(
      listOf(
        "Split Right",
        "Split Down",
        "Move to Opposite Group",
        "Open in Opposite Group",
        "Change Splitter Orientation",
        "Unsplit",
      ),
      texts(*all),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * One island with a 1 dp line between the windows, each with its own tabs.
   */
  @Test
  fun threeWindowsOnOneIsland() = screen {
    statusText = "Status"
    clickEditor(0.5f)
    run(SplitActions.MOVE_RIGHT)
    run(SplitActions.SPLIT_DOWN)
    assertEquals("*One | *Two | (*Two)", shown())
    assertScreenshot("editor-splits-three")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A phone held upright has no room side by side: the right window is drawn below the left one.
   */
  @Test
  fun aPhoneDrawsTheWindowsOneAboveTheOther() =
    screen(411, 800) {
      run(SplitActions.MOVE_RIGHT)
      assertScreenshot("editor-splits-phone")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * On a phone whose soft keyboard leaves less than 300 dp, only the window being typed in shows.
   * It keeps the keyboard, and the other one comes back scrolled as it was.
   */
  @Test
  fun aPhoneShowsOnlyTheCurrentWindowOverTheKeyboard() =
    screen(411, 800) {
      fun seen() =
        listOf("One.java", "Two.java").filter { onAllNodesWithText(it).onFirst().isDisplayed() }
      run(SplitActions.MOVE_RIGHT)
      onRoot().performMouseInput {
        moveTo(Offset(200f, 250f))
        scroll(5f)
      }
      onRoot().performMouseInput { click(Offset(200f, 600f)) }
      settle()
      val before = onRoot().captureToImage().toAwtImage()
      keyboard = 250
      settle()
      assertEquals(listOf("One.java", "Two.java"), seen(), "room for two")
      keyboard = 450
      settle()
      assertEquals(listOf("Two.java"), seen())
      type(Key.X)
      assertTrue('x' in textOf(two), "the window keeps the keyboard")
      press(Key.Backspace)
      keyboard = 0
      settle()
      assertEquals(listOf("One.java", "Two.java"), seen())
      type(Key.Y)
      assertTrue('y' in textOf(two), "the window still has the keyboard")
      press(Key.Backspace)
      val after = onRoot().captureToImage().toAwtImage()
      // One.java's half; the caret blinks in the other one.
      val top = { image: BufferedImage -> image.getSubimage(0, 64, 411, 320) }
      assertEquals(0, differentPixels(top(before), top(after), tolerance = 8))
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/790
   *
   * The keyboard makes the app less tall than wide, or less than 600 dp tall. The layout changed
   * with it and the editor lost the focus.
   */
  @Test fun aPhoneTypesOverATallKeyboard() = screen(360, 800) { typesOver(keyboardHeight = 450) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/790
   *
   * A tablet held sideways went to the phone's layout, too.
   */
  @Test fun aTabletTypesOverTheKeyboard() = screen(1200, 750) { typesOver(keyboardHeight = 350) }

  private fun ComposeUiTest.typesOver(keyboardHeight: Int) {
    clickEditor(0.8f)
    settle()
    keyboard = keyboardHeight
    settle()
    type(Key.X)
    assertTrue('x' in textOf(two), "with the keyboard")
    keyboard = 0
    settle()
    type(Key.Y)
    assertTrue('y' in textOf(two), "after it")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/793
   *
   * The text had the focus, and a click on another file's tab gives it to that file's text.
   */
  @Test
  fun aClickOnATabGivesItsTextTheFocus() = screen {
    clickEditor(0.8f)
    onNodeWithText("One.java").performMouseInput { click() }
    settle()
    assertEquals("(*One Two)", shown())
    type(Key.X)
    assertTrue('x' in textOf(one))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/900
   *
   * With the keys in Project, a finger's tap on a tab gives them to that file's text too. The soft
   * keyboard stays as it was: the focus opens it, so one that was closed is told to close.
   */
  @Test
  fun aFingersTapOnATabGivesItsTextTheFocus() {
    for (isOpen in listOf(false, true)) for (name in listOf("One", "Two")) screen {
      keyboardHides = 0
      floatingKeyboard = isOpen
      clickEditor(0.2f)
      onNodeWithText("$name.java").performTouchInput { click() }
      settle()
      type(Key.X)
      assertTrue('x' in textOf(if (name == "One") one else two), "$name, open $isOpen")
      assertEquals(!isOpen, keyboardHides > 0, "$name told to close, open $isOpen")
    }
  }

  private fun ComposeUiTest.tapProjectButton() {
    val button =
      onAllNodesWithContentDescription("Project").fetchSemanticsNodes().minBy {
        it.boundsInRoot.left
      }
    onAllNodes(isRoot()).onFirst().performTouchInput { click(button.boundsInRoot.center) }
    settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1056
   *
   * A window opened by its button in the strip takes the focus. A text field in it would open the
   * soft keyboard with that: one that was closed is told to close, an open one isn't.
   */
  @Test
  fun aWindowsButtonDoesNotOpenTheKeyboard() {
    for (isOpen in listOf(false, true)) screen {
      tapProjectButton()
      clickEditor(0.8f)
      floatingKeyboard = isOpen
      keyboardHides = 0
      tapProjectButton()
      assertEquals("Project", session.activeToolWindow, "open $isOpen")
      assertEquals(!isOpen, keyboardHides > 0, "told to close, open $isOpen")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1056
   *
   * The button again, or Escape, gives the focus back to the text. The soft keyboard is then as it
   * was before the window, not as it is in the window, where it closes without a text field or
   * opens at a tap into one.
   */
  @Test
  fun theKeyboardIsAsBeforeTheWindow() {
    for (wasOpen in listOf(false, true)) for (escape in listOf(false, true)) screen {
      val case = "open $wasOpen, Escape $escape"
      tapProjectButton()
      clickEditor(0.8f)
      floatingKeyboard = wasOpen
      tapProjectButton()
      assertEquals("Project", session.activeToolWindow, case)
      floatingKeyboard = !wasOpen
      keyboardHides = 0
      if (escape) press(Key.Escape) else tapProjectButton()
      settle()
      assertNull(session.activeToolWindow, case)
      assertEquals(!wasOpen, keyboardHides > 0, "told to close, $case")
      // Each round starts with the window open; Escape leaves it open.
      if (!escape) tapProjectButton()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1056
   *
   * A tap into the text ends it: the next window that closes finds the soft keyboard as it is then.
   */
  @Test
  fun aTapIntoTheTextForgetsTheKeyboardBeforeTheWindow() = screen {
    tapProjectButton()
    clickEditor(0.8f)
    floatingKeyboard = true
    tapProjectButton()
    clickEditor(0.8f)
    floatingKeyboard = false
    press(Key.One, listOf(Key.MetaLeft))
    settle()
    assertEquals("Project", session.activeToolWindow)
    keyboardHides = 0
    press(Key.Escape)
    settle()
    assertNull(session.activeToolWindow)
    assertTrue(keyboardHides > 0, "it was closed")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/939
   *
   * With the keys in Project, a file tapped in Recent Files gets them. The soft keyboard stays as
   * it was before the popup.
   */
  @Test
  fun aFileTappedInRecentFilesGetsTheFocus() {
    for (isOpen in listOf(false, true)) screen {
      keyboardHides = 0
      floatingKeyboard = isOpen
      clickEditor(0.2f)
      press(Key.E, listOf(Key.MetaLeft))
      onAllNodesWithText("One.java").onLast().performTouchInput { click() }
      settle()
      assertEquals("(*One Two)", shown())
      type(Key.X)
      assertTrue('x' in textOf(one), "open $isOpen")
      assertEquals(!isOpen, keyboardHides > 0, "told to close, open $isOpen")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/939
   *
   * The same for an element tapped in the File Structure popup, which stays until the backend has
   * answered.
   */
  @Test
  fun anElementTappedInFileStructureGivesTheEditorTheFocus() = screen {
    press(Key.One, listOf(Key.MetaLeft))
    assertEquals("Project", session.activeToolWindow)
    val element =
      FileStructureElement(1, 0, 0, null, "chosenMethod", "", emptyList(), null, false, emptyList())
    val row =
      FileStructureRow(
        element,
        emptyList(),
        0,
        hasChildren = false,
        isExpanded = false,
        emptyList(),
      )
    fileStructure = FileStructureState(listOf(row), 1, "", false, true, emptyList())
    settle()
    onNodeWithText("chosenMethod").performTouchInput { click() }
    settle()
    fileStructure = null
    settle()
    type(Key.X)
    assertTrue('x' in textOf(two))
  }

  private fun ComposeUiTest.tab(name: String) =
    onAllNodesWithText(name).onFirst().fetchSemanticsNode().boundsInRoot

  /** The share of the editor area with both tabs: Project takes the first third. */
  private fun ComposeUiTest.editorPoint(x: Float, y: Float): Offset {
    val root = onAllNodes(isRoot()).onLast().fetchSemanticsNode().boundsInRoot
    val left = tab("One.java").left
    return Offset(left + (root.right - left) * x, root.bottom * y)
  }

  /** The mouse takes [name]'s tab through [to] and stays there. */
  private fun ComposeUiTest.dragTab(name: String, to: Offset) {
    val from = tab(name).center
    onAllNodes(isRoot()).onLast().performMouseInput {
      moveTo(from)
      press()
      moveTo(from + Offset(10f, 0f))
      moveTo((from + to) / 2f)
      moveTo(to)
    }
    waitForIdle()
  }

  private fun ComposeUiTest.letGo() {
    onAllNodes(isRoot()).onLast().performMouseInput { release() }
    settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * A tab dragged along its row changes places with its neighbour, before it is let go.
   */
  @Test
  fun aTabMovesInItsRow() = screen {
    val two = tab("Two.java")
    dragTab("One.java", two.center)
    assertTrue(tab("Two.java").left < two.left - 50, "Two.java makes room")
    assertEquals("(One *Two)", shown(), "not yet")
    letGo()
    assertEquals("(Two *One)", shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * Let go near the editor's right edge, the tab goes into a new window there, with the keyboard.
   * The half it takes is filled meanwhile, and the tab hangs at the pointer.
   */
  @Test
  fun aTabLetGoAtAnEdgeSplits() = screen {
    statusText = "Status"
    clickEditor(0.8f)
    dragTab("Two.java", editorPoint(0.93f, 0.5f))
    assertScreenshot("editor-tab-drag")
    letGo()
    assertEquals("*One | (*Two)", shown())
    type(Key.X)
    assertTrue('x' in textOf(two))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * Escape puts the tab back, and so does a release outside the editor windows.
   */
  @Test
  fun aTabGoesBackToItsPlace() = screen {
    dragTab("Two.java", editorPoint(0.93f, 0.5f))
    press(Key.Escape)
    letGo()
    assertEquals("(One *Two)", shown(), "after Escape")
    dragTab("Two.java", Offset(5f, 300f))
    letGo()
    assertEquals("(One *Two)", shown(), "over the Project window")
    // The labels overlap by 1.
    assertTrue(tab("Two.java").left >= tab("One.java").right - 1)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * The file is closed while its tab is dragged: the drag ends and nothing is left of it.
   */
  @Test
  fun aFileClosedMeanwhileEndsTheDrag() = screen {
    dragTab("Two.java", editorPoint(0.93f, 0.5f))
    session.closeEditor(two)
    settle()
    onAllNodesWithText("Two.java").assertCountEquals(0)
    letGo()
    assertEquals("(*One)", shown())
  }

  private fun ComposeUiTest.isMenuOpen() =
    onAllNodesWithText("Split and Move Right").fetchSemanticsNodes().isNotEmpty()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * A finger's long press opens the tab's menu, which stays when the finger lifts.
   */
  @Test
  fun aLongPressOnATabKeepsItsMenu() = screen {
    val from = tab("Two.java").center
    onAllNodes(isRoot()).onLast().performTouchInput {
      down(from)
      advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
      move()
    }
    waitForIdle()
    assertTrue(isMenuOpen())
    onAllNodes(isRoot()).onFirst().performTouchInput { up() }
    settle()
    assertTrue(isMenuOpen())
    assertEquals("(One *Two)", shown())
  }

  private fun ComposeUiTest.resize(newSize: DpSize) {
    size = newSize
    settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/792
   *
   * Another layout is another tree, and the editor lost the focus on the way into it.
   */
  @Test
  fun typingGoesOnInAnotherLayout() = screen {
    val sideways = size
    clickEditor(0.8f)
    type(Key.X)
    resize(upright)
    type(Key.Y)
    resize(DpSize(1200.dp, 500.dp))
    type(Key.Z)
    resize(sideways)
    type(Key.W)
    assertEquals("wxyz", textOf(two).filter { it in "wxyz" }.toSortedSet().joinToString(""))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/792
   *
   * With two windows the one typed in goes on, not the other.
   */
  @Test
  fun aSplitKeepsItsWindowInAnotherLayout() = screen {
    val sideways = size
    clickEditor(0.5f)
    run(SplitActions.MOVE_RIGHT)
    clickEditor(0.5f)
    assertEquals("(*One) | *Two", shown())
    resize(upright)
    type(Key.X)
    resize(sideways)
    type(Key.Y)
    assertEquals("(*One) | *Two", shown())
    assertTrue('x' in textOf(one), "upright")
    assertTrue('y' in textOf(one), "sideways again")
    assertFalse('x' in textOf(two) || 'y' in textOf(two))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/792
   *
   * The find bar's field has the focus again, not the text: a letter meant for the search must not
   * go into the file.
   */
  @Test
  fun theFindBarKeepsTheFocusInAnotherLayout() = screen {
    clickEditor(0.8f)
    press(Key.F, listOf(Key.MetaLeft))
    onNode(hasSetTextAction()).performClick()
    onNode(hasSetTextAction()).performTextInput("line")
    val before = textOf(two)
    resize(upright)
    onNode(hasSetTextAction()).assertIsFocused().assertTextContains("line")
    type(Key.Y)
    assertEquals(before, textOf(two))
    clickEditor(0.2f)
    resize(DpSize(1200.dp, 700.dp))
    onNode(hasSetTextAction()).assertIsNotFocused()
    type(Key.Y)
    assertTrue('y' in textOf(two), "the text had the focus")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/792 — nor from a dialog's field. */
  @Test
  fun aDialogsFieldKeepsTheFocusInAnotherLayout() = screen {
    clickEditor(0.8f)
    val before = textOf(two)
    findInFiles = FindInFilesOpen("", false)
    settle()
    onNode(hasSetTextAction()).performClick()
    resize(upright)
    onNode(hasSetTextAction()).assertIsFocused()
    type(Key.Y)
    assertEquals(before, textOf(two))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/798 — `FindPopupPanel.showUI`. */
  @Test
  fun typingReplacesFindInFilesFirstText() = screen {
    findInFiles = FindInFilesOpen("int", false)
    settle()
    onNode(hasSetTextAction()).performTextInput("er")
    onNode(hasSetTextAction()).assertTextEquals("er")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/792
   *
   * The focus opens Android's keyboard: one the user had closed is told to stay closed.
   */
  @Test
  fun aClosedKeyboardStaysClosedInAnotherLayout() = screen {
    clickEditor(0.8f)
    keyboard = 250
    settle()
    resize(upright)
    assertEquals(0, keyboardHides, "it was open")
    keyboard = 0
    settle()
    resize(DpSize(1200.dp, 700.dp))
    assertEquals(1, keyboardHides, "it was closed")
    type(Key.X)
    assertTrue('x' in textOf(two), "a real keyboard types on")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1065
   *
   * The text gets the focus back from a tool window that closes, or at Escape, and with it the soft
   * keyboard would open.
   */
  @Test
  fun aClosedKeyboardStaysClosedWhenAToolWindowGivesTheFocusBack() {
    for (isOpen in listOf(false, true)) for (escape in listOf(false, true)) screen {
      keyboardHides = 0
      floatingKeyboard = isOpen
      press(Key.One, listOf(Key.MetaLeft))
      settle()
      assertEquals("Project", session.activeToolWindow)
      if (escape) press(Key.Escape) else press(Key.One, listOf(Key.MetaLeft))
      settle()
      assertEquals(null, session.activeToolWindow)
      assertEquals(!isOpen, keyboardHides > 0, "told to close, open $isOpen, Escape $escape")
      type(Key.X)
      assertTrue('x' in textOf(two), "open $isOpen, Escape $escape")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/815
   *
   * A floating keyboard over a free window takes no room from it: it counted as closed and was told
   * to close.
   */
  @Test
  fun aFloatingKeyboardStaysOpenInAnotherLayout() = screen {
    clickEditor(0.8f)
    floatingKeyboard = true
    resize(upright)
    session.selectEditor(one)
    settle()
    assertEquals(0, keyboardHides, "it was open")
    type(Key.X)
    assertTrue('x' in textOf(one))
    floatingKeyboard = false
    resize(DpSize(1200.dp, 700.dp))
    assertEquals(1, keyboardHides, "it was closed")
  }

  /** In the middle of the main window's editor, or of the dock's. */
  private fun ComposeUiTest.clickIn(dock: Boolean) {
    onAllNodes(isRoot()).onFirst().performMouseInput {
      click(Offset(if (dock) 1200f + DOCK_WIDTH / 2 else 800f, 300f))
    }
    settle()
  }

  /** Two.java, the selected tab, in a dock too, opened by its key. */
  private fun ComposeUiTest.openDock() {
    clickIn(dock = false)
    press(Key.F4, listOf(Key.ShiftLeft))
    assertEquals("One *Two | (*Two)", shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * ⇧F4 opens the tab in a window of its own. The keyboard and the window's own actions go to the
   * one pressed last, and the X closes only that one's tab.
   */
  @Test
  fun shiftF4OpensAWindowWithTheKeyboard() =
    screen(withDocks = true) {
      openDock()
      assertEquals("/home/demo/Two.java", dockTitle)
      type(Key.X)
      assertTrue('x' in textOf(two), "the new window has the keyboard")
      clickIn(dock = false)
      assertEquals("(One *Two) | *Two", shown())
      clickIn(dock = true)
      assertEquals("One *Two | (*Two)", shown())
      runOnIdle { closeDock() }
      settle()
      assertEquals("(One *Two)", shown())
      type(Key.Y)
      assertTrue('y' in textOf(two), "the main window has the keyboard again")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * ⌘W in a dock closes its last tab and with it the window; the main one keeps its tabs.
   */
  @Test
  fun commandWClosesTheDock() =
    screen(withDocks = true) {
      openDock()
      press(Key.W, listOf(Key.MetaLeft))
      assertEquals("(One *Two)", shown())
      type(Key.X)
      assertTrue('x' in textOf(two), "the main window has the keyboard")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The selected tab has the active color only in the window the user works in. The test's windows
   * share one focus; in the app each has its own, which only a live check shows.
   */
  @Test
  fun onlyTheWindowInUseHasAnActiveTab() =
    screen(withDocks = true) {
      clickEditor(0.5f)
      val active = tabColor("Two.java")
      openDock()
      assertNotEquals(active, tabColor("Two.java"), "the main window")
      assertEquals(active, tabColor("Two.java", inDock = true), "the dock")
      clickEditor(0.5f)
      assertEquals(active, tabColor("Two.java"), "the main window again")
      assertNotEquals(active, tabColor("Two.java", inDock = true), "the dock, left")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A tab dragged to the edge of its dock splits the dock, not the main window.
   */
  @Test
  fun aTabDraggedInADockSplitsIt() =
    screen(withDocks = true) {
      openDock()
      runOnIdle { session.open(one) }
      settle()
      assertEquals("One *Two | (Two *One)", shown())
      val tab = onAllNodesWithText("One.java").fetchSemanticsNodes().map { it.boundsInRoot }
      val from = tab.first { it.left >= 1200 }.center
      onAllNodes(isRoot()).onFirst().performMouseInput {
        moveTo(from)
        press()
        moveTo(from + Offset(10f, 0f))
        moveTo(Offset(1200f + DOCK_WIDTH * 0.5f, 300f))
        moveTo(Offset(1200f + DOCK_WIDTH * 0.93f, 300f))
        release()
      }
      settle()
      assertEquals("One *Two | *Two | (*One)", shown())
    }

  private fun ComposeUiTest.dragTabTo(name: String, inDock: Boolean, to: Offset) {
    val tabs = onAllNodesWithText(name).fetchSemanticsNodes().map { it.boundsInRoot }
    val from = tabs.first { it.left >= 1200 == inDock }.center
    onAllNodes(isRoot()).onFirst().performMouseInput {
      moveTo(from)
      press()
      moveTo(from + Offset(10f, 0f))
      moveTo(to)
      release()
    }
    settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A tab dragged into another window of the system went back to its row. It goes there, and a
   * window whose last tab leaves closes.
   */
  @Test
  fun aTabGoesFromWindowToWindow() =
    screen(withDocks = true) {
      openDock()
      val inDock = Offset(1200f + DOCK_WIDTH * 0.5f, 300f)
      val inMain = Offset(800f, 300f)
      dragTabTo("One.java", inDock = false, inDock)
      assertEquals("*Two | (Two *One)", shown())
      dragTabTo("One.java", inDock = true, inMain)
      assertEquals("(Two *One) | *Two", shown())
      dragTabTo("Two.java", inDock = true, inMain)
      assertEquals("(*Two One)", shown())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/910
   *
   * The drop came while the window the tab was taken from was about to get the focus. It took it
   * all the same and became the current one again, so the two windows took the focus from each
   * other thousands of times.
   */
  @Test
  fun aTabDroppedWhileItsWindowGetsTheFocusStaysInTheOther() =
    screen(withDocks = true) {
      openDock()
      val main = splitters().currentIn(null)
      val dock = splitters().currentId
      mainClock.autoAdvance = false
      session.selectWindow(main)
      fakeBackend.settle()
      mainClock.advanceTimeByFrame()
      session.dropTab(main, one, TabDrop(dock), copy = false)
      fakeBackend.settle()
      repeat(20) {
        mainClock.advanceTimeByFrame()
        waitForIdle()
        fakeBackend.settle()
        assertEquals("*Two | (Two *One)", shown(), "frame $it")
      }
      mainClock.autoAdvance = true
      settle()
      press(Key.X)
      assertTrue("x" in textOf(one), "the dropped tab has the keys")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/951
   *
   * The dropped tab's editor asked for the focus a few frames after the old one was gone, and what
   * was typed in between was lost.
   */
  @Test
  fun lettersTypedRightAfterADropArrive() = screen {
    clickEditor(0.8f)
    mainClock.autoAdvance = false
    session.dropTab(
      splitters().currentId,
      two,
      TabDrop(splitters().currentId, side = DropSide.RIGHT),
      false,
    )
    fakeBackend.settle()
    val letters = listOf(Key.Q, Key.K, Key.X, Key.Y, Key.Z, Key.J)
    for (letter in letters) {
      onAllNodes(isRoot()).onLast().performKeyInput {
        keyDown(letter)
        keyUp(letter)
      }
      mainClock.advanceTimeByFrame()
    }
    mainClock.autoAdvance = true
    settle()
    assertEquals("*One | (*Two)", shown())
    assertEquals("jkqxyz", textOf(two).filter { it in "jkqxyz" }.toSortedSet().joinToString(""))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/948
   *
   * On a turned tablet the editor asked for the focus a few frames after the old layout was gone.
   * What was typed in between was lost, and Android closed the soft keyboard.
   */
  @Test
  fun lettersTypedWhileATabletTurnsArrive() = screen {
    clickEditor(0.5f)
    floatingKeyboard = true
    val file = session.state.value.selectedEditor!!
    for ((turned, letters) in
      listOf(
        DpSize(700.dp, 1200.dp) to listOf(Key.Q, Key.K, Key.X),
        DpSize(1200.dp, 700.dp) to listOf(Key.Y, Key.Z, Key.J),
      )) {
      mainClock.autoAdvance = false
      size = turned
      mainClock.advanceTimeByFrame()
      for (letter in letters) {
        onAllNodes(isRoot()).onLast().performKeyInput {
          keyDown(letter)
          keyUp(letter)
        }
        mainClock.advanceTimeByFrame()
      }
      mainClock.autoAdvance = true
      settle()
    }
    assertEquals("jkqxyz", textOf(file).filter { it in "jkqxyz" }.toSortedSet().joinToString(""))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/910
   *
   * The same with the session busy: the drop waits there while the first window gets the focus.
   * That focus was told to the session as if the user had gone there, after the drop.
   */
  @Test
  fun aFocusTheAppGaveDoesNotUndoAWaitingDrop() =
    screen(withDocks = true) {
      openDock()
      val main = splitters().currentIn(null)
      val dock = splitters().currentId
      mainClock.autoAdvance = false
      session.selectWindow(main)
      fakeBackend.settle()
      mainClock.advanceTimeByFrame()
      fakeBackend.whileClientIsBusy {
        session.dropTab(main, one, TabDrop(dock), copy = false)
        repeat(5) {
          mainClock.advanceTimeByFrame()
          waitForIdle()
        }
      }
      fakeBackend.settle()
      assertEquals("*Two | (Two *One)", shown())
      mainClock.autoAdvance = true
      settle()
      assertEquals("*Two | (Two *One)", shown())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/890
   *
   * A window back after a restart had an empty status bar until it got the focus: the backend tells
   * only of the main window's file. It shows its own caret's position, the tab as wide as it is.
   */
  @Test
  fun aWindowNeverUsedShowsItsCaretsPosition() {
    var dock: Int? = null
    screen(withDocks = true) {
      openDock()
      dock = splitters().activeDock
      clickIn(dock = false)
    }
    val window = splitters().currentIn(checkNotNull(dock))
    val file = checkNotNull(session.state.value.editorIn(window, two))
    val text = "class Two {\n\tint x;\n"
    fun widget(id: String, text: String) = StatusWidget(id, text, null, null)
    val state =
      session.state.value.copy(
        windowEditors =
          mapOf(
            EditorTab(window, two) to
              file.copy(
                text = text,
                caret = text.indexOf("int"),
                selectionStart = 0,
                selectionEnd = 0,
                tabSize = 4,
              ),
          ),
        statusWidgets = listOf(widget("Position", "9:9"), widget("Encoding", "UTF-8")),
      )
    lateinit var shown: SessionState
    showUi(100, 100, { shown = withOwnFile(state, dock) }) {
      assertEquals(listOf("2:5"), shown.shownStatusWidgets.map { it.text })
      assertEquals(two, shown.selectedEditor)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/890
   *
   * A click into a window and a quick one into the other: the backend's position for the first came
   * too late, and its bar kept the caret's old place. With a selection it tells its size.
   */
  @Test
  fun aWindowLeftShowsItsCaretsPosition() {
    var dock: Int? = null
    lateinit var inDock: SessionState
    screen(withDocks = true) {
      openDock()
      dock = splitters().activeDock
      inDock = session.state.value
      clickIn(dock = false)
    }
    val window = splitters().currentIn(checkNotNull(dock))
    val file = checkNotNull(session.state.value.editorIn(window, two))
    fun widget(id: String, text: String) = StatusWidget(id, text, null, null)
    val widgets = listOf(widget("Position", "9:9"), widget("Encoding", "UTF-8"))
    var state by mutableStateOf(inDock.copy(statusWidgets = widgets))
    lateinit var shown: SessionState
    showUi(100, 100, { shown = withOwnFile(state, dock) }) {
      fun leaveWith(file: EditorFile): List<String> {
        state =
          session.state.value.copy(
            windowEditors = mapOf(EditorTab(window, two) to file),
            statusWidgets = widgets,
          )
        waitForIdle()
        return shown.shownStatusWidgets.mapNotNull { it.text }
      }
      val moved = file.copy(text = "ab\ncd\nef", caret = 4, selectionStart = 0, selectionEnd = 0)
      assertEquals(listOf("2:2", "UTF-8"), leaveWith(moved))
      assertEquals(
        listOf("2:2 (4 chars, 1 line break)", "UTF-8"),
        leaveWith(moved.copy(selectionStart = 0, selectionEnd = 4)),
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A tab let go outside every editor, here over the project tree, went back to its row. It gets a
   * window of its own there, as large as the editors it left.
   */
  @Test
  fun aTabLetGoOutsideGetsAWindow() =
    screen(withDocks = true) {
      val left = editorPoint(0f, 0f).x
      dragTabTo("One.java", inDock = false, Offset(left - 60, 300f))
      assertEquals("*Two | (*One)", shown())
      val place = checkNotNull(dockPlace)
      assertEquals(listOf(left.toInt() - 60, 300), listOf(place.x, place.y))
      assertTrue(place.width in 300..1200, "as wide as the editors: ${place.width}")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A terminal dragged out had its internal path as the window's title.
   */
  @Test
  fun aTerminalsWindowHasTheNameOnItsTab() {
    val terminal =
      EditorFile(terminalEditorPath("a-1"), "", emptyList(), emptyList(), title = "Local")
    assertEquals("Local", dockTitle(terminal))
    assertEquals(
      "/home/demo/A.java",
      dockTitle(terminal.copy(path = "/home/demo/A.java", title = null)),
    )
  }

  /** The color above the name in the tab of [name]. */
  private fun ComposeUiTest.tabColor(name: String, inDock: Boolean = false): Int {
    settle()
    val labels = onAllNodesWithText(name).fetchSemanticsNodes().map { it.boundsInRoot }
    val label = labels.first { it.left >= 1200 == inDock }
    val image = onRoot().captureToImage().toAwtImage()
    return image.getRGB(label.center.x.toInt(), label.top.toInt() + 2)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A popup comes up in the window it was asked for in, once, and stays there when the other one is
   * pressed. Its window closing cancels it.
   */
  @Test
  fun aPopupBelongsToItsWindow() =
    screen(withDocks = true) {
      openDock()
      press(Key.Grave, listOf(Key.CtrlLeft))
      val title = onAllNodesWithText("Switch")
      title.assertCountEquals(1)
      assertTrue(title.onFirst().fetchSemanticsNode().boundsInRoot.left >= 1200, "in the dock")
      runOnIdle { session.selectWindow(splitters().currentIn(null)) }
      settle()
      assertTrue(title.onFirst().fetchSemanticsNode().boundsInRoot.left >= 1200, "still there")
      runOnIdle { closeDock() }
      settle()
      title.assertCountEquals(0)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * Android has no docks: the key does nothing (deviation D96).
   */
  @Test
  fun withoutDocksTheKeyDoesNothing() = screen {
    clickEditor(0.5f)
    press(Key.F4, listOf(Key.ShiftLeft))
    assertEquals("(One *Two)", shown())
  }

  private fun proportions() = splitters().root.splits().map { it.proportion }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/762
   *
   * Maximize Editor glides to the window's full share and is Normalize Splits then, in the menu
   * too.
   */
  @Test
  fun maximizeEditorAndBack() = screen {
    fun row() =
      session
        .withClientRows(
          session.state.value.mainMenu.ifEmpty { listOf(SubMenu("VCS", emptyList())) },
        )
        .flatMap { it.entries.filterIsInstance<SubMenu>() }
        .single { it.label == "Editor Tabs" }
        .entries
        .filterIsInstance<MenuItem>()
        .single { "Maximize" in it.label || "Normalize" in it.label }
        .let { it.label to it.enabled }
    assertEquals("Maximize Editor/Normalize Splits" to false, row())
    assertFalse(session.runSplitAction(SplitActions.MAXIMIZE.id))
    clickEditor(0.5f)
    run(SplitActions.MOVE_RIGHT)
    assertEquals("Maximize Editor" to true, row())
    run(SplitActions.MAXIMIZE)
    val seen = mutableSetOf<Float>()
    waitUntil(timeoutMillis = 5_000) { proportions().single().also(seen::add) == 0.1f }
    assertTrue(seen.any { it > 0.1f && it < 0.5f }, "it glides: $seen")
    assertEquals("Normalize Splits" to true, row())
    run(SplitActions.MAXIMIZE)
    waitUntil(timeoutMillis = 5_000) { proportions().single() == 0.5f }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/762
   *
   * A divider dragged while the editor still grows goes where the pointer is.
   */
  @Test
  fun aDraggedDividerEndsMaximize() = screen {
    clickEditor(0.5f)
    run(SplitActions.MOVE_RIGHT)
    run(SplitActions.MAXIMIZE)
    session.moveSplitDivider((splitters().root as SplitTree.Split).divider, 0.7f)
    Thread.sleep(500)
    assertEquals(listOf(0.7f), proportions())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/761
   *
   * Stretch Editor to Left and Right move the divider 50 dp; Top and Bottom are off without a
   * window above or below.
   */
  @Test
  fun stretchMovesTheDivider50() = screen {
    clickEditor(0.5f)
    run(SplitActions.MOVE_RIGHT)
    fun leftEdge() = onAllNodesWithText("Two.java").onLast().getBoundsInRoot().left.value
    val before = leftEdge()
    run(SplitActions.STRETCH_LEFT)
    assertEquals(before - 50, leftEdge(), 1.5f)
    run(SplitActions.STRETCH_RIGHT)
    assertEquals(before, leftEdge(), 1.5f)
    assertFalse(session.runSplitAction(SplitActions.STRETCH_TOP.id))
    assertFalse(session.runSplitAction(SplitActions.STRETCH_BOTTOM.id))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/761
   *
   * The step is 50 dp in the main window too when a narrower window of its own is open.
   */
  @Test
  fun stretchMeasuresItsOwnWindow() {
    // As narrow as a phone, where parts beside each other are drawn one above the other.
    dockWidth = 500
    screen(withDocks = true) {
      openDock()
      clickIn(dock = false)
      run(SplitActions.MOVE_RIGHT)
      assertEquals("*One | (*Two) | *Two", shown())
      fun leftEdge() =
        onAllNodesWithText("Two.java")
          .fetchSemanticsNodes()
          .map { it.boundsInRoot.left }
          .single { it < 1200 }
      val before = leftEdge()
      run(SplitActions.STRETCH_LEFT)
      assertEquals(before - 50, leftEdge(), 1.5f)
    }
  }

  private companion object {
    const val DOCK_WIDTH = 700
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/851
   *
   * Pin Tab in the tab's menu: the tab goes first and has a pin for its close button, which takes
   * the pin away and leaves the tab open. Close Other Tabs leaves it open too.
   */
  @Test
  fun aTabIsPinnedInItsMenu() = screen {
    fun pins() = onAllNodesWithContentDescription("Unpin tab")
    onAllNodesWithText("Two.java").onLast().performMouseInput { rightClick() }
    settle()
    onAllNodesWithText("Close All but Pinned").assertCountEquals(0)
    onAllNodesWithText("Pin Tab").onLast().performMouseInput { click() }
    settle()
    assertEquals("(*Two One)", shown())
    pins().assertCountEquals(1)
    onAllNodesWithText("One.java").onLast().performMouseInput { rightClick() }
    settle()
    onAllNodesWithText("Close All but Pinned").assertCountEquals(1)
    onAllNodesWithText("Close Other Tabs").onLast().performMouseInput { click() }
    settle()
    assertEquals("(Two *One)", shown())
    pins().onLast().performMouseInput { click() }
    settle()
    assertEquals("(Two *One)", shown())
    pins().assertCountEquals(0)
    assertTrue(session.runTabAction(EditorTabActions.PIN.id))
    settle()
    assertEquals(setOf(one), splitters().currentWindow.pinned)
    assertEquals(true, editorTabsRow("Unpin Tab")?.checked)
  }

  private fun entryPointRows(): List<String> =
    entryPointMenu(session.state.value, splitters().currentWindow, session).map {
      if (it is MenuItem) it.label else "-"
    }

  private fun ComposeUiTest.chooseInEntryPoint(row: String, button: Int = 0) {
    onAllNodesWithContentDescription("Recent Files, Tab Actions, and More")[button].performClick()
    settle()
    onAllNodesWithText(row).onLast().performClick()
    settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1157
   *
   * The ⋮ after the tabs: its rows as in JetBrains Client, those that are off left out. They are
   * about the window whose ⋮ it is, not the current one.
   */
  @Test
  fun theTabsEndWithTheirMenu() = screen {
    val navigation = listOf("Recent Files", "Recent Locations", "Go to File…", "-")
    val end = listOf("-", "Bookmark Open Tabs…", "-", "Configure Editor Tabs…")
    assertEquals(navigation + "Close All Tabs" + end, entryPointRows())
    run(SplitActions.SPLIT_RIGHT)
    val splitRows = listOf("Unsplit", "Change Splitter Orientation")
    assertEquals(
      navigation + "Close All Tabs In Group" + "-" + splitRows + end,
      entryPointRows(),
    )
    val (left, right) = splitters().orderedWindows.map { it.id }
    session.closeEditor(one, left)
    settle()
    assertEquals(right, splitters().currentId)
    chooseInEntryPoint("Reopen Closed Tab")
    assertEquals(left, splitters().currentId)
    assertEquals(2, splitters().currentWindow.tabs.size)
    session.selectWindow(right)
    settle()
    chooseInEntryPoint("Close All Tabs In Group")
    assertEquals(listOf(right), splitters().orderedWindows.map { it.id })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1157
   *
   * It stands 9 dp after the button for hidden tabs, also at a phone's width, and its rows open
   * Ideate's own popups.
   */
  @Test
  fun theTabsMenuIsAtTheEndOfTheRow() {
    two = "/home/demo/${"Long".repeat(30)}.java"
    screen {
      fun button() =
        onAllNodesWithContentDescription("Recent Files, Tab Actions, and More").onFirst()
      for (width in listOf(1200, 400)) {
        resize(DpSize(width.dp, 700.dp))
        val place = button().getBoundsInRoot()
        val hidden =
          onAllNodesWithContentDescription("Show Hidden Tabs").onFirst().getBoundsInRoot()
        assertEquals(22f, (place.right - place.left).value)
        // The button for hidden tabs has 4 dp of its own after it.
        assertEquals(13f, (place.left - hidden.right).value, 0.5f)
      }
      chooseInEntryPoint("Go to File…")
      assertTrue(session.state.value.search != null)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/991
   *
   * Two files of one name show their folder, also when they are open in different windows, and only
   * as long as both are open.
   */
  @Test
  fun tabsOfFilesWithTheSameNameShowTheirFolder() {
    two = "/home/demo/other/One.java"
    screen {
      fun tabs(name: String) = onAllNodesWithText(name).fetchSemanticsNodes().size
      assertEquals(1, tabs("other/One.java"))
      run(SplitActions.MOVE_RIGHT)
      assertEquals("*One | (*One)", shown())
      assertEquals(1, tabs("other/One.java"))
      session.closeEditor(one, splitters().orderedWindows.first().id)
      settle()
      assertEquals(0, tabs("other/One.java"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/992
   *
   * The mouse over a tab shows the file's path.
   */
  @Test
  fun aTabsTooltipIsItsPath() = screen {
    onNodeWithText("Two.java").performMouseInput { moveTo(center) }
    mainClock.advanceTimeBy(600)
    assertEquals(1, onAllNodesWithText(two).fetchSemanticsNodes().size)
    onNodeWithText("One.java").performMouseInput { moveTo(center) }
    mainClock.advanceTimeBy(600)
    assertEquals(0, onAllNodesWithText(two).fetchSemanticsNodes().size)
    assertEquals(1, onAllNodesWithText(one).fetchSemanticsNodes().size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * The close button is left of the name, right of it, or nowhere; a pin stays in all of them.
   */
  @Test
  fun theCloseButtonsPlace() = screen {
    fun closes() = onAllNodesWithContentDescription("Close Two.java").fetchSemanticsNodes()
    fun pins() = onAllNodesWithContentDescription("Unpin tab").fetchSemanticsNodes()
    fun name() =
      onNodeWithText("Two.java", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    fun choose(options: EditorTabsOptions) {
      session.setEditorTabsOptions(options)
      settle()
    }
    assertTrue(closes().single().boundsInRoot.left >= name().right)
    val before = name()
    choose(EditorTabsOptions(closeButton = CloseButtonPosition.LEFT))
    assertTrue(closes().single().boundsInRoot.right <= name().left)
    choose(EditorTabsOptions(closeButton = CloseButtonPosition.NONE))
    assertEquals(0, closes().size)
    session.pinTab(splitters().currentId, two, true)
    settle()
    assertEquals(1, pins().size)
    session.pinTab(splitters().currentId, two, false)
    choose(EditorTabsOptions())
    assertEquals(before.width, name().width)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1094
   *
   * The backend's rows are for the tab clicked, not the selected one, and stand where JetBrains
   * Client has them: Copy Path/Reference… under the closing rows, the others last.
   */
  @Test
  fun theTabsMenuHasTheBackendsRowsForItsFile() {
    menuGroups = mapOf("EditorTabPopupMenu" to listOf("CopyReferencePopupGroup", "RenameFile"))
    screen {
      assertEquals(two, splitters().currentWindow.selected)
      onAllNodesWithText("One.java").onLast().performMouseInput { rightClick() }
      settle()
      val rows =
        listOf(
          "Close All Tabs",
          "CopyReferencePopupGroup",
          "Split Right",
          "Configure Editor Tabs…",
          "RenameFile",
        )
      val tops = rows.map { onAllNodesWithText(it).onLast().fetchSemanticsNode().positionInRoot.y }
      assertEquals(tops.sorted(), tops)
      onAllNodesWithText("Select In…").assertCountEquals(0)
      val request = askedMenus.last { it.actionId == "EditorTabPopupMenu" }
      assertEquals("EditorTabPopup", request.place)
      val models = request.timestampSetModel.models
      val oneId = RdFileIdNew(6, 6, 0)
      assertEquals(
        listOf(oneId),
        models.filterIsInstance<VirtualFileTimestampModel>().map { it.fileId },
      )
      assertEquals(
        listOf(oneId),
        models.filterIsInstance<FileEditorTimestampModel>().map {
          it.fileEditorId.compositeId.fileId
        },
      )
      val calls = mutableListOf<RdCallActionRequest>()
      fakeBackend.backend { it.recordActionCalls(calls) }
      onAllNodesWithText("RenameFile").onLast().performMouseInput { click() }
      settle()
      val call = calls.single { it.actionId == "RenameFile" }
      assertEquals(
        listOf(oneId),
        call.timestampSetModel.models.filterIsInstance<VirtualFileTimestampModel>().map {
          it.fileId
        },
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Configure Editor Tabs… in the tab's menu opens the page.
   */
  @Test
  fun configureEditorTabsOpensThePage() = screen {
    onAllNodesWithText("Two.java").onLast().performMouseInput { rightClick() }
    settle()
    onAllNodesWithText("Configure Editor Tabs…").onLast().performMouseInput { click() }
    settle()
    assertEquals(SettingsTree.EDITOR_TABS, session.state.value.settings?.configurableId)
  }

  /** The left and right edge of [name]'s tab, also where the row cuts it off. */
  private fun ComposeUiTest.tabEdges(name: String): Pair<Float, Float> {
    val node = onAllNodesWithText(name).onFirst().fetchSemanticsNode()
    return node.positionInRoot.x to node.positionInRoot.x + node.size.width
  }

  /** The button has 4 dp before it. */
  private fun ComposeUiTest.tabRowsEnd() =
    onAllNodesWithContentDescription("Show Hidden Tabs").onFirst().getBoundsInRoot().left.value - 4

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/994
   *
   * The row scrolls until the whole selected tab shows, with the end of its frame, and back to its
   * start for the first tab.
   */
  @Test
  fun theRowScrollsToTheWholeSelectedTab() {
    two = "/home/demo/${"Long".repeat(7)}.java"
    screen {
      val start = tabEdges("One.java").first
      // Project keeps its 400 dp.
      resize(DpSize(840.dp, 700.dp))
      val end = tabEdges(two.substringAfterLast('/')).second
      assertTrue(end <= tabRowsEnd(), "the tab ends at $end, the row at ${tabRowsEnd()}")
      session.selectEditor(one)
      settle()
      assertEquals(start, tabEdges("One.java").first)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/994
   *
   * Of a tab wider than the row, the start shows.
   */
  @Test
  fun aTabWiderThanTheRowShowsItsStart() {
    two = "/home/demo/${"Long".repeat(30)}.java"
    screen {
      session.selectEditor(one)
      settle()
      val rowsStart = tabEdges("One.java").first
      session.selectEditor(two)
      settle()
      val (start, end) = tabEdges(two.substringAfterLast('/'))
      assertTrue(end > tabRowsEnd())
      assertEquals(rowsStart, start)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * A tab's label is wider than its shape with Islands and overlaps the next one by 1, as measured
   * in JetBrains Client: the space before the name is the same in both kinds of theme, only compact
   * tabs have 2 less without Islands. All rows are 40 high, compact 30.
   */
  @Test
  fun tabsAreIntelliJsLabels() {
    val density = Islands.density
    val beforeName = mutableListOf<Float>()
    try {
      for (uiDensity in listOf(UiDensity.NORMAL, UiDensity.COMPACT)) {
        for (theme in listOf(ISLANDS_DARK, DARK)) {
          Islands.density = uiDensity
          LafManager.setCurrentLookAndFeel(theme)
          assertEquals(if (uiDensity == UiDensity.COMPACT) 30.dp else 40.dp, Islands.tabRowHeight)
          screen {
            assertEquals(tabEdges("One.java").second - 1, tabEdges("Two.java").first)
            val name =
              onAllNodesWithText("One.java", useUnmergedTree = true).onFirst().fetchSemanticsNode()
            beforeName += name.positionInRoot.x - tabEdges("One.java").first
          }
        }
      }
    } finally {
      Islands.density = density
      LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
    }
    val (islands, dark, compactIslands, compactDark) = beforeName
    assertEquals(islands, dark)
    assertEquals(6f, islands - compactIslands)
    assertEquals(2f, compactIslands - compactDark)
  }

  private fun ComposeUiTest.separatePinned(isOn: Boolean) {
    session.setEditorTabsOptions(EditorTabsOptions(separatesPinned = isOn))
    settle()
  }

  private fun ComposeUiTest.pin(path: String, isPinned: Boolean = true) {
    session.pinTab(splitters().currentId, path, isPinned)
    settle()
  }

  /** How far [below] is under [above]; both are at most once on the screen. */
  private fun ComposeUiTest.rowsBetween(above: String, below: String) =
    (tab(below).top - tab(above).top) / (Islands.tabRowHeight.value + 1)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Pinned tabs get a row of their own above the others, and only while there are both; off, all
   * stay in one row.
   */
  @Test
  fun pinnedTabsHaveTheirOwnRow() = screen {
    pin(two)
    assertEquals("(*Two One)", shown())
    assertEquals(0f, rowsBetween("Two.java", "One.java"), "the option is off")
    separatePinned(true)
    assertEquals(1f, rowsBetween("Two.java", "One.java"))
    assertEquals(tab("Two.java").left, tab("One.java").left)
    pin(one)
    assertEquals(0f, rowsBetween("Two.java", "One.java"), "only pinned tabs")
    pin(one, false)
    assertEquals(1f, rowsBetween("Two.java", "One.java"))
    pin(two, false)
    assertEquals(0f, rowsBetween("Two.java", "One.java"), "none pinned")
    pin(two)
    separatePinned(false)
    assertEquals(0f, rowsBetween("Two.java", "One.java"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Each half decides for itself: two rows beside one.
   */
  @Test
  fun eachHalfHasItsOwnRows() = screen {
    separatePinned(true)
    pin(one)
    run(SplitActions.SPLIT_RIGHT)
    assertEquals("One *Two | (*Two)", shown())
    val twos = onAllNodesWithText("Two.java").fetchSemanticsNodes().map { it.boundsInRoot }
    assertEquals(tab("One.java").top, twos.maxBy { it.left }.top)
    assertEquals(
      1f,
      (twos.minBy { it.left }.top - tab("One.java").top) / (Islands.tabRowHeight.value + 1),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Dragged onto a pinned tab, a tab is pinned by the drop, not before.
   */
  @Test
  fun aTabIsPinnedByTheDropInTheUpperRow() = screen {
    separatePinned(true)
    pin(one)
    dragTab("Two.java", tab("One.java").center)
    assertEquals(setOf(one), splitters().currentWindow.pinned)
    letGo()
    assertEquals("(*Two One)", shown())
    assertEquals(setOf(one, two), splitters().currentWindow.pinned)
    assertEquals(0f, rowsBetween("One.java", "Two.java"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * A pinned tab whose name is too long for the row is cut and keeps its pin; the other tab scrolls
   * as before.
   */
  @Test
  fun aLongPinnedTabIsCut() {
    two = "/home/demo/${"Long".repeat(30)}.java"
    screen {
      pin(two)
      val name = two.substringAfterLast('/')
      val whole = tabEdges(name).run { second - first }
      separatePinned(true)
      val (start, end) = tabEdges(name)
      assertTrue(end - start < whole, "${end - start} of $whole")
      val root = onAllNodes(isRoot()).onLast().fetchSemanticsNode().boundsInRoot
      val pin = onAllNodesWithContentDescription("Unpin tab").onFirst().fetchSemanticsNode()
      assertTrue(pin.positionInRoot.x + pin.size.width <= root.right)
      assertEquals(start, tabEdges("One.java").first)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Pinned while the code is scrolled: the code moves down with its editor, as in IntelliJ, and
   * isn't scrolled.
   */
  @Test
  fun theCodeStaysScrolled() = screen {
    separatePinned(true)
    onAllNodes(isRoot()).onLast().performMouseInput {
      moveTo(Offset(width * 0.7f, height * 0.5f))
      scroll(5f)
    }
    settle()
    // The line numbers and the start of the text, [down] from the window's middle.
    fun code(down: Int): List<Int> {
      val image = onRoot().captureToImage().toAwtImage()
      val left = tab("One.java").left.toInt()
      return image.getRGB(left, 350 + down, 150, 100, null, 0, 150).toList()
    }
    val before = code(0)
    assertTrue(before.toSet().size > 2, "there is text")
    pin(one)
    assertEquals(before, code((Islands.tabRowHeight.value + 1).toInt()))
    assertNotEquals(before, code(0))
    pin(one, false)
    assertEquals(before, code(0))
  }

  /** The version control's colour for the name of the file [id], as the backend sends it. */
  private fun colourName(id: Int, key: String?) {
    fakeBackend.backend { protocol ->
      val project = protocol.solutionModel.solutions.values.single()
      val document = RdDocumentIdWithFileId(RdFileIdNew(id, id, 0))
      val colours = project.editorTabsModel.activeTabsColorInfo
      val info = colours[document] ?: TabsColorInfo(null).also { colours[document] = it }
      info.foregroundColor.set(key?.let { IdeaColorKey(null, it, null) })
    }
    fakeBackend.settle()
  }

  private fun sendStatusColours() {
    fakeBackend.backend { protocol ->
      fun colour(key: String, value: RgbColor) =
        ColorsSchemeColorEntry(IdeaColorKey(null, key, null), false, value)
      (protocol.highlighterRegistrationHostModel.registry.valueOrNull as DefaultRegistryModel)
        .colorsScheme
        .fire(
          ColorsSchemeModel(
            "Islands Dark",
            emptyList(),
            listOf(
              colour("FILESTATUS_MODIFIED", RgbColor(0x70, 0xAE, 0xFF)),
              colour("FILESTATUS_UNKNOWN", RgbColor(0xF7, 0x54, 0x64)),
            ),
          ),
        )
    }
    fakeBackend.settle()
  }

  private fun ComposeUiTest.nameColour(name: String): Color {
    val layouts = mutableListOf<TextLayoutResult>()
    onAllNodesWithText(name, useUnmergedTree = true)
      .onFirst()
      .fetchSemanticsNode()
      .config[SemanticsActions.GetTextLayoutResult]
      .action!!
      .invoke(layouts)
    return layouts.single().layoutInput.style.color
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1080
   *
   * The names in the tabs were all in the default colour. A changed file's is blue, a new one's
   * red, also in the selected tab; an unselected tab dims it. After a revert it is gone.
   */
  @Test
  fun aTabsNameHasTheColourOfItsStatus() = screen {
    sendStatusColours()
    settle()
    val plain = nameColour("Two.java")
    val plainOther = nameColour("One.java")
    colourName(7, "FILESTATUS_MODIFIED")
    settle()
    assertEquals(Color(0xFF70AEFF), nameColour("Two.java"))
    assertEquals(plainOther, nameColour("One.java"), "only its own tab")
    colourName(6, "FILESTATUS_UNKNOWN")
    settle()
    val dimmed =
      Islands.blendColorsInRgb(
        Islands.color("EditorTabs.background"),
        Color(0xFFF75464),
        Islands.editorTabUnselectedBlend,
      )
    assertEquals(dimmed, nameColour("One.java"))
    colourName(7, "FILESTATUS_NOT_CHANGED")
    settle()
    assertEquals(plain, nameColour("Two.java"), "a status without a colour")
    colourName(7, "FILESTATUS_MODIFIED")
    session.selectEditor(one)
    colourName(7, null)
    session.selectEditor(two)
    settle()
    assertEquals(plain, nameColour("Two.java"), "reverted while another tab was selected")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1080
   *
   * The colour stays with the tab while its text changes, and is there in the list of the tabs that
   * don't fit.
   */
  @Test
  fun theColourStaysWhenTheTextChanges() {
    two = "/home/demo/${"Long".repeat(30)}.java"
    screen {
      sendStatusColours()
      colourName(6, "FILESTATUS_MODIFIED")
      colourName(7, "FILESTATUS_MODIFIED")
      clickEditor(0.5f)
      type(Key.X)
      assertTrue('x' in textOf(two))
      assertEquals(Color(0xFF70AEFF), nameColour(two.substringAfterLast('/')))
      onAllNodesWithContentDescription("Show Hidden Tabs").onFirst().performClick()
      settle()
      val layouts = mutableListOf<TextLayoutResult>()
      onAllNodesWithText("One.java", useUnmergedTree = true)
        .onLast()
        .fetchSemanticsNode()
        .config[SemanticsActions.GetTextLayoutResult]
        .action!!
        .invoke(layouts)
      assertEquals(Color(0xFF70AEFF), layouts.single().layoutInput.style.color)
    }
  }

  /** The scope of the file [id], as the backend sends it for File Colors; null: in no scope. */
  private fun putInScope(id: Int, colourName: String?) {
    fakeBackend.backend { protocol ->
      val project = protocol.solutionModel.solutions.values.single()
      project.editorTabsModel.activeTabsColorInfo[RdDocumentIdWithFileId(RdFileIdNew(id, id, 0))] =
        TabsColorInfo(colourName?.let { RdProjectScope("Scope", it, null) })
    }
    fakeBackend.settle()
  }

  /** The tab's colour inside its frame, above the icon and the text. */
  private fun ComposeUiTest.tabFill(name: String): Color {
    val tab = onAllNodesWithText(name).onFirst().fetchSemanticsNode().boundsInRoot
    val picture = onRoot().captureToImage().toAwtImage()
    return Color(picture.getRGB(tab.center.x.toInt(), tab.center.y.toInt() - 9))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1086
   *
   * The tabs had no background of the file's scope (File Colors). It fills an unselected tab
   * weaker, a selected one inside its frame, there weaker without the focus.
   */
  @Test
  fun aTabHasTheColourOfItsScope() = screen {
    val yellow = Color(0xFF291F1C)
    val weak = yellow.copy(alpha = 0.4f).compositeOver(Islands.color("EditorTabs.background"))
    fun assertFill(expected: Color, name: String) {
      val actual = tabFill(name)
      val difference =
        maxOf(
          abs(expected.red - actual.red),
          abs(expected.green - actual.green),
          abs(expected.blue - actual.blue),
        )
      assertTrue(difference < 1.5f / 255, "$name: $actual instead of $expected")
    }
    clickEditor(0.5f)
    val plain = tabFill("One.java")
    val plainSelected = tabFill("Two.java")
    putInScope(6, "Yellow")
    settle()
    assertFill(weak, "One.java")
    assertFill(plainSelected, "Two.java")
    putInScope(7, "Yellow")
    settle()
    assertFill(yellow, "Two.java")
    putInScope(6, null)
    settle()
    assertFill(plain, "One.java")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1086: the same without Islands. */
  @Test
  fun aTabHasTheColourOfItsScopeWithoutIslands() {
    LafManager.setCurrentLookAndFeel(DARK)
    try {
      screen {
        putInScope(6, "Yellow")
        putInScope(7, "Yellow")
        clickEditor(0.5f)
        assertEquals(Color(0xFF3D3223), tabFill("Two.java"))
        // Measured in JetBrains Client.
        assertEquals(Color(0xFF2D2822), tabFill("One.java"))
      }
    } finally {
      LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * Squeezed, all tabs are in the row: the long name is cut, nothing scrolls, and there is no
   * button for hidden tabs. Pinned tabs may have their own row as well.
   */
  @Test
  fun tabsThatDontFitAreSqueezed() {
    two = "/home/demo/${"Long".repeat(30)}.java"
    screen {
      val name = two.substringAfterLast('/')
      fun hiddenTabs() = onAllNodesWithContentDescription("Show Hidden Tabs")
      hiddenTabs().assertCountEquals(1)
      session.setEditorTabsOptions(EditorTabsOptions(squeezes = true))
      settle()
      hiddenTabs().assertCountEquals(0)
      val end = onAllNodes(isRoot()).onLast().fetchSemanticsNode().boundsInRoot.right
      assertEquals(tabEdges("One.java").second - 1, tabEdges(name).first)
      assertTrue(tabEdges(name).second <= end, "the tab ends at ${tabEdges(name).second} of $end")
      fun nameWidth() =
        onAllNodesWithText(name, useUnmergedTree = true).onFirst().fetchSemanticsNode().size.width
      val besideTheButton = nameWidth()
      session.selectEditor(one)
      settle()
      assertTrue(nameWidth() > besideTheButton, "the button's room is the name's")
      pin(two)
      session.setEditorTabsOptions(EditorTabsOptions(squeezes = true, separatesPinned = true))
      settle()
      assertEquals(1f, rowsBetween(name, "One.java"))
      assertTrue(tabEdges(name).second <= end)
    }
  }

  private fun ComposeUiTest.withoutTabs() {
    session.setEditorTabsOptions(EditorTabsOptions(placement = TabPlacement.NONE))
    settle()
  }

  private fun ComposeUiTest.clickText(text: String) {
    onAllNodesWithText(text).onLast().performClick()
    settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * Without tabs the editor starts at the top. All files stay open: the main toolbar names the one
   * shown, and a click there lists the others.
   */
  @Test
  fun withoutTabsTheToolbarNamesTheFile() = screen {
    pin(two)
    fun editorTop() =
      onNodeWithContentDescription("Inspections").fetchSemanticsNode().boundsInRoot.top
    val top = editorTop()
    onAllNodesWithText("Two.java").assertCountEquals(1)
    withoutTabs()
    assertEquals(top - Islands.tabRowHeight.value - 1, editorTop())
    onAllNodesWithText("One.java").assertCountEquals(0)
    assertTrue(tab("Two.java").bottom <= Islands.toolbarHeight.value, "in the toolbar")
    assertEquals("(*Two One)", shown())
    clickText("Two.java")
    clickText("One.java")
    assertEquals("(Two *One)", shown())
    onAllNodesWithText("One.java").assertCountEquals(1)
    session.setEditorTabsOptions(EditorTabsOptions())
    settle()
    assertEquals(setOf(two), splitters().currentWindow.pinned)
    assertEquals(top, editorTop())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * Without a tab to close, Close Tab of the main menu closes the open file, on a phone held
   * upright too, and so does the middle button over the file's name.
   */
  @Test
  fun withoutTabsAFileCanBeClosed() {
    for (window in listOf(size, upright)) screen {
      if (window != DpSize.Zero) resize(window)
      withoutTabs()
      mainMenu = session.withClientRows(listOf(SubMenu("VCS", emptyList())))
      settle()
      onNodeWithContentDescription("Main Menu").performClick()
      settle()
      for (item in listOf("Window", "Editor Tabs", "Close Tab")) clickText(item)
      assertEquals("(*One)", shown())
    }
    screen {
      withoutTabs()
      val name = tab("Two.java").center
      onAllNodes(isRoot()).onLast().performMouseInput {
        moveTo(name)
        press(MouseButton.Tertiary)
        release(MouseButton.Tertiary)
      }
      settle()
      assertEquals("(*One)", shown())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * At the bottom the tabs are under the editor, the pinned ones in the lowest row. They work as at
   * the top, and nothing of them is lost on the way.
   */
  @Test
  fun tabsAtTheBottom() = screen {
    pin(two)
    fun editorTop() =
      onNodeWithContentDescription("Inspections").fetchSemanticsNode().boundsInRoot.top
    val top = editorTop()
    val tabTop = tab("Two.java").top
    session.setEditorTabsOptions(
      EditorTabsOptions(separatesPinned = true, placement = TabPlacement.BOTTOM),
    )
    settle()
    assertEquals(top - Islands.tabRowHeight.value - 1, editorTop())
    assertTrue(tab("One.java").top > 500, "${tab("One.java")}")
    assertEquals(1f, rowsBetween("One.java", "Two.java"))
    assertEquals("(*Two One)", shown())
    clickText("One.java")
    assertEquals("(Two *One)", shown())
    run(SplitActions.SPLIT_RIGHT)
    val inTheOther = onAllNodesWithText("One.java").onLast().getBoundsInRoot()
    assertEquals(tab("Two.java").top, inTheOther.top.value, "one row there, level with the lowest")
    session.setEditorTabsOptions(EditorTabsOptions())
    settle()
    assertEquals(setOf(two), splitters().windows.getValue(0).pinned)
    assertEquals(tabTop, tab("Two.java").top)
  }
}
