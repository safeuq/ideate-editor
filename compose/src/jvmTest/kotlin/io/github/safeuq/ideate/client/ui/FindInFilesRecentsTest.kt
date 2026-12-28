package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import fleet.rpc.RemoteApi
import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.client.proxy.ServiceProxy
import fleet.rpc.core.InstanceId
import fleet.util.UID
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesScope
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.FindInFilesOpen
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.SearchSettings
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** The masks and folders Find in Files keeps for the next search. */
class FindInFilesRecentsTest {
  private val fakeBackend = FakeBackend()
  private val folder = Files.createTempDirectory("find-recents").toFile()

  @AfterTest
  fun reset() {
    fakeBackend.close()
    SearchSettings.loadState(null)
    folder.deleteRecursively()
  }

  private fun ComposeUiTest.chooseDirectoryScope() {
    onNodeWithText("Directory").performClick()
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * The mask's list was fixed and the folder had none. Both now begin with the one used last, and
   * closing the popup keeps them (`FindUIHelper.updateFindSettings`).
   */
  @Test
  fun theLastMaskAndFolderComeFirstNextTime() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val text =
      object : StoredText {
        override fun read() = null

        override fun write(text: String) = Unit
      }
    val slot = OpenEditors(text, JetBrainsWorkspace(emptyList(), folder)).slot("link")
    val session = fakeBackend.session("/home/demo", savedEditors = slot)
    fakeBackend.settle()
    SearchSettings.addRecentFileMask("*.kt", listOf("*.java"))
    session.keepFindDirectory("/home/demo/a")
    session.keepFindDirectory("/home/demo/b")
    var open by mutableStateOf(true)
    showUi(
      900,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          if (open) FindInFilesPopup(FindInFilesOpen("", false), session, null, 0.dp, 800.dp) {}
        }
      },
    ) {
      onNodeWithText("*.kt").assertExists()
      chooseDirectoryScope()
      onNodeWithTag(FIND_DIRECTORY_TAG).assertTextEquals("/home/demo/b")
      // The arrow beside the field: a plain list, without a menu's check mark.
      onNodeWithTag(FIND_DIRECTORY_TAG).performTouchInput {
        click(Offset(width + 12.dp.toPx(), centerY))
      }
      onNodeWithText("/home/demo/a").performClick()
      waitForIdle()
      onNodeWithTag(FIND_DIRECTORY_TAG).assertTextEquals("/home/demo/a")
      onNodeWithTag(FIND_DIRECTORY_TAG).performTextReplacement("/home/demo/c")
      onNodeWithText("File mask", substring = true).performClick()
      onNodeWithText("*.kt").performTextReplacement("*.md")
      open = false
      waitForIdle()
      assertEquals(listOf("*.java", "*.kt", "*.md"), SearchSettings.recentFileMasks)
      assertEquals(
        listOf("/home/demo/c", "/home/demo/b", "/home/demo/a"),
        session.findDirectories(),
      )
      open = true
      waitForIdle()
      onNodeWithText("*.md").assertExists()
      chooseDirectoryScope()
      onNodeWithTag(FIND_DIRECTORY_TAG).assertTextEquals("/home/demo/c")
      // The check mark stays for the next Find in Files of this run, also another test's.
      onNodeWithText("File mask", substring = true).performClick()
      waitForIdle()
    }
  }

  private val text =
    object : StoredText {
      override fun read() = null

      override fun write(text: String) = Unit
    }

  private fun session(services: ServiceProxy? = null): ClientSession {
    val slot = OpenEditors(text, JetBrainsWorkspace(emptyList(), folder)).slot("link")
    val session =
      if (services == null) fakeBackend.session("/home/demo", savedEditors = slot)
      else fakeBackend.session("/home/demo", savedEditors = slot, services = services)
    fakeBackend.settle()
    return session
  }

  /** Shows [opened]; null closes the popup. */
  private fun popup(
    session: ClientSession,
    findBar: () -> FindBarState? = { null },
    opened: () -> FindInFilesOpen?,
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      900,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          opened()?.let { FindInFilesPopup(it, session, null, 0.dp, 800.dp, findBar) {} }
        }
      },
      check,
    )

  private fun ComposeUiTest.selected(text: String): String {
    val field = onNode(hasSetTextAction() and hasText(text)).fetchSemanticsNode()
    val range = field.config[SemanticsProperties.TextSelectionRange]
    return text.substring(range.min, range.max)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1031
   *
   * The popup opened empty each time. It has all the last one had, its text selected
   * (`FindPopupPanel.saveSettings`, `initByModel`); the editor's selection still comes first, with
   * a regex's signs escaped.
   */
  @Test
  fun theLastSearchIsThereAgain() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = session()
    var opened by mutableStateOf<FindInFilesOpen?>(FindInFilesOpen("", true))
    fun ComposeUiTest.reopen(open: FindInFilesOpen) {
      opened = null
      waitForIdle()
      opened = open
      waitForIdle()
    }
    popup(session, opened = { opened }) {
      onNode(hasSetTextAction() and hasText("Replace")).performTextReplacement("new")
      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("third")
      onNodeWithContentDescription("Regex", substring = true).performClick()
      onNodeWithContentDescription("Preserve case", substring = true, ignoreCase = true)
        .performClick()
      chooseDirectoryScope()
      onNodeWithTag(FIND_DIRECTORY_TAG).performTextReplacement("/home/demo/c")
      waitForIdle()

      reopen(FindInFilesOpen("", false))
      assertEquals("third", selected("third"))
      onNodeWithTag(FIND_DIRECTORY_TAG).assertTextEquals("/home/demo/c")
      // Find in Files has no replacement and leaves the kept one alone.
      reopen(FindInFilesOpen("", true))
      onNodeWithText("new").assertExists()

      reopen(FindInFilesOpen("a.b", false))
      assertEquals("a\\.b", selected("a\\.b"))
      // An emptied field stays empty.
      onNodeWithText("a\\.b").performKeyInput { pressKey(Key.Backspace) }
      reopen(FindInFilesOpen("", false))
      onNodeWithText("a\\.b").assertDoesNotExist()
      onNodeWithText("third").assertDoesNotExist()
      opened = null
      waitForIdle()
    }
    val kept = session.lastFindInFiles()
    assertEquals(
      FindInFilesQuery(
        "",
        regex = true,
        scope = FindInFilesScope.Directory("/home/demo/c"),
        replacement = "new",
        preserveCase = true,
      ),
      kept,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1031
   *
   * After a restart the last texts and options are there; the whole project is searched
   * (`ide.remember.last.search.scope`).
   */
  @Test
  fun theLastTextsAndOptionsComeBackAfterARestart() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    session()
      .keepFindInFiles(
        FindInFilesQuery(
          "a <\nb",
          matchCase = true,
          wholeWords = true,
          fileMask = "*.kt",
          scope = FindInFilesScope.Module("app"),
          replacement = "new",
          preserveCase = true,
        ),
        replaces = true,
        newTab = true,
      )
    SearchSettings.addRecentFileMask("*.kt", emptyList())
    SearchSettings.loadState(SearchSettings.getState())
    assertEquals(
      FindInFilesQuery(
        "a <\nb",
        matchCase = true,
        wholeWords = true,
        fileMask = "*.kt",
        replacement = "new",
      ),
      session().lastFindInFiles(),
    )
    assertTrue(SearchSettings.findOptions.newTab)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1031
   *
   * Without a selection the open find bar's text comes before the last search's
   * (`FindUtil.useFindStringFromFindInFileModel`), its replacement for Replace in Files only.
   */
  @Test
  fun theFindBarsTextComesBeforeTheLastSearch() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = session()
    session.keepFindInFiles(FindInFilesQuery("last", replacement = "old"), true, false)
    val bar = FindBarState()
    bar.options = FindOptions("in bar")
    bar.replacement = "bar's"
    var opened by mutableStateOf<FindInFilesOpen?>(FindInFilesOpen("", false))
    popup(session, { bar }, { opened }) {
      assertEquals("in bar", selected("in bar"))
      opened = FindInFilesOpen("", true, asked = 1)
      waitForIdle()
      onNodeWithText("bar's").assertExists()
      opened = FindInFilesOpen("chosen", true, asked = 2)
      waitForIdle()
      assertEquals("chosen", selected("chosen"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1031
   *
   * A scope of the backend's list has another id in each popup, so the last one is found by its
   * name (`FindModel.customScopeName`); a deleted one gives the whole project. Nothing is searched
   * before the list is there: the backend takes an unknown id for all files.
   */
  @Test
  fun theLastScopeIsFoundByItsName() {
    val scopes = Channel<JsonElement>(Channel.UNLIMITED)
    val searched = mutableListOf<String>()
    val services =
      object : ServiceProxy {
        override fun <A : RemoteApi<*>> proxy(
          remoteApiDescriptor: RemoteApiDescriptor<A>,
          route: UID,
          instanceId: InstanceId,
        ): A = remoteApiDescriptor.clientStub { method, arguments ->
          when (method) {
            "createModelAndSubscribe" -> scopes.consumeAsFlow()
            "findByModel" -> {
              searched += arguments.first().toString()
              emptyFlow<JsonElement>()
            }
            else -> awaitCancellation()
          }
        }
      }
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = session(services)
    session.keepFindInFiles(
      FindInFilesQuery("last", scope = FindInFilesScope.Custom("old_Mine", "Mine")),
      false,
      false,
    )
    popup(session, opened = { FindInFilesOpen("", false) }) {
      mainClock.advanceTimeBy(500)
      waitForIdle()
      assertEquals(emptyList(), searched)
      scopes.trySend(Json.parseToJsonElement(SCOPES))
      waitUntil(timeoutMillis = 5_000) { searched.isNotEmpty() }
      assertTrue("new_Mine" in searched.single(), searched.single())
    }
  }

  private companion object {
    const val SCOPES =
      """{"scopes": [{"scopeId": "new_All", "name": "All"}, {"scopeId": "new_Mine", "name": "Mine"}]}"""
  }
}
