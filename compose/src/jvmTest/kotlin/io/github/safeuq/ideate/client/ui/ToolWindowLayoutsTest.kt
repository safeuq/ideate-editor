package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import com.jetbrains.rd.ide.model.Solution
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.LayoutsMenu
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.SavedLayout
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager
import io.github.safeuq.ideate.client.session.ToolWindowDescriptor
import io.github.safeuq.ideate.client.session.ToolWindowLayoutDescriptor
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addToolWindow
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Bug: https://github.com/safeuq/ideate-editor/issues/731 — Window | Layouts on the screen. */
@OptIn(ExperimentalTestApi::class)
class ToolWindowLayoutsTest {
  private val fakeBackend = FakeBackend()
  private val windows = ToolWindowState()
  private val folder = Files.createTempDirectory("ideate").toFile()
  private val workspace = JetBrainsWorkspace(emptyList(), folder)
  private val manager = ToolWindowDefaultLayoutManager
  private lateinit var session: ClientSession
  private lateinit var solution: Solution

  @BeforeTest fun start() = manager.loadState(null)

  @AfterTest
  fun reset() {
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
    manager.loadState(null)
    folder.deleteRecursively()
  }

  private fun screen(width: Int = 1200, height: Int = 900, check: ComposeUiTest.() -> Unit) {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    fakeBackend.backend { protocol -> solution = protocol.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val text =
      object : StoredText {
        override fun read() = null

        override fun write(text: String) = Unit
      }
    session =
      fakeBackend.session("/home/demo", savedEditors = OpenEditors(text, workspace).slot("link"))
    fakeBackend.settle()
    showUi(
      width,
      height,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session, windows = windows)
        }
      },
      check,
    )
  }

  private fun ComposeUiTest.run(actionId: String) {
    runOnIdle { assertTrue(checkNotNull(KeymapDispatcher.windowActions).perform(actionId)) }
    waitForIdle()
  }

  private fun ComposeUiTest.name(text: String) =
    onNode(hasSetTextAction()).performTextReplacement(text).also { waitForIdle() }

  private fun open() = windows.open.entries.associate { it.value.id to it.key }

  private fun descriptor(id: String, anchor: String, split: Boolean = false) =
    ToolWindowDescriptor(
      id,
      anchor = ToolWindowDescriptor.Anchor.valueOf(anchor),
      isSplit = split,
      isVisible = true,
      weight = 0.4f,
    )

  private fun save(
    name: String,
    vararg windows: ToolWindowDescriptor,
  ) =
    manager.setLayout(
      name,
      ToolWindowLayoutDescriptor(windows.toList()),
    )

  /** Saved, changed, ⇧F12; then Default, which closes every window. */
  @Test
  fun saveChangeAndRestore() = screen {
    windows.open(ToolWindow.STRUCTURE)
    waitForIdle()
    run(LayoutsMenu.STORE_NEW)
    name("x".repeat(51))
    onNodeWithText("The maximum allowed length is 50 characters").assertIsDisplayed()
    name("Custom")
    onNodeWithText("Save").performClick()
    onNodeWithText("A layout with this name already exists").assertIsDisplayed()
    assertEquals(listOf("Custom"), manager.layoutNames)
    name("Two windows")
    onNodeWithText("Save").performClick()
    waitForIdle()
    assertEquals("Two windows", manager.state.activeLayoutName)

    windows.close(ToolWindow.PROJECT)
    waitForIdle()
    onRoot().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.F12) } }
    waitForIdle()
    assertEquals(mapOf("Project" to Place.LEFT_TOP, "Structure" to Place.LEFT_BOTTOM), open())

    run(LayoutsMenu.RESTORE_FACTORY_DEFAULT)
    assertEquals(emptyMap(), open())
    run(LayoutsMenu.APPLY + "Two windows")
    assertEquals(setOf("Project", "Structure"), open().keys)
    run(LayoutsMenu.DELETE + "Custom")
    onNodeWithText("Delete layout \"Custom\"?").assertIsDisplayed()
    onNode(hasText("Delete") and hasClickAction()).performClick()
    waitForIdle()
    assertEquals(listOf("Two windows"), manager.layoutNames)
  }

  /** A window of the layout that the backend lists only later opens then. */
  @Test
  fun aLayoutChosenBeforeTheBackendHasAllItsWindows() = screen {
    save("Review", descriptor("Build", "BOTTOM"), descriptor("Project", "RIGHT"))
    run(LayoutsMenu.RESTORE)
    assertEquals(mapOf("Project" to Place.RIGHT_TOP), open())
    fakeBackend.backend { addToolWindow(solution, "Build") }
    fakeBackend.settle()
    waitForIdle()
    assertEquals(
      mapOf("Project" to Place.RIGHT_TOP, "Build" to Place.BOTTOM_LEFT),
      open(),
    )
  }

  /** Chosen while the project's own layout still waits for its windows: it counts, not that one. */
  @Test
  fun aLayoutChosenWhileTheProjectsOwnIsRestored() {
    save("Review", descriptor("Project", "RIGHT"))
    workspace.saveLayout(
      "p-demo",
      SavedLayout(
        setOf("Project", "Build"),
        emptyMap(),
        emptyMap(),
        places = mapOf("Project" to Place.LEFT_TOP, "Build" to Place.BOTTOM_LEFT),
      ),
    )
    screen {
      runOnIdle { checkNotNull(KeymapDispatcher.windowActions).perform(LayoutsMenu.RESTORE) }
      // The project's file is read on a real thread, then the wait for Build is on this clock.
      waitUntil(timeoutMillis = 5_000) {
        mainClock.advanceTimeBy(1_000)
        open() == mapOf("Project" to Place.RIGHT_TOP)
      }
    }
  }

  @Test
  fun aLayoutWhileDisconnected() = screen {
    save("Review", descriptor("Project", "RIGHT"))
    runOnIdle { session.connection.disconnected.set(true) }
    waitForIdle()
    run(LayoutsMenu.RESTORE)
    assertEquals(mapOf("Project" to Place.RIGHT_TOP), open())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/507 */
  @Test
  fun aNewProjectStartsWithTheNamedLayout() {
    save("Review", descriptor("Structure", "RIGHT"))
    screen {
      waitUntil(timeoutMillis = 5_000) { open() == mapOf("Structure" to Place.RIGHT_TOP) }
    }
  }

  /** On a phone the page in front stays while it has an open window, else the editor shows. */
  @Test
  fun onAPhone() {
    screen(400, 900) {
      runOnIdle { KeymapDispatcher.windowActions!!.perform("ActivateProjectToolWindow") }
      waitForIdle()
      save("Review", descriptor("Project", "LEFT"))
      run(LayoutsMenu.RESTORE)
      onNodeWithText("Project").assertIsDisplayed()
      save("Right", descriptor("Project", "RIGHT"))
      run(LayoutsMenu.RESTORE)
      assertEquals(mapOf("Project" to Place.RIGHT_TOP), open())
      onNodeWithText("Project").assertIsNotDisplayed()
    }
  }
}
