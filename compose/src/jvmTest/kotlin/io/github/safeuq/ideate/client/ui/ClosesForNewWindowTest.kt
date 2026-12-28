package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.popups.RdScreenPositionPopupWindowContext
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdMergeableUsage
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdShowUsagesSession
import com.jetbrains.rd.ide.model.RdUsageList
import com.jetbrains.rd.ide.model.RdUsagePosition
import com.jetbrains.rd.ide.model.RdUsageTargetList
import com.jetbrains.rd.ide.model.findUsagesHost
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.QuickValue
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.ValueStyle
import io.github.safeuq.ideate.client.session.ValueText
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showLuxPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** An editor's popup without the keyboard closes when a window that takes it opens. */
@OptIn(ExperimentalTestApi::class)
class ClosesForNewWindowTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1013
   *
   * The usages popup stayed open behind Search Everywhere. A tooltip leaves it open.
   */
  @Test
  fun searchEverywhereClosesTheUsages() =
    FakeBackend().use { fake ->
      val path = "/work/alpha/File.java"
      lateinit var project: RdProjectId
      lateinit var composite: RdFileEditorCompositeId
      fake.backend { protocol ->
        protocol.expectEditorSchemes()
        val solution = protocol.addSolution(1, "/work/alpha")
        solution.isLoaded.set(true)
        project = solution.projectId
        composite = protocol.answerFileOpen(project, path, 1, 1)
      }
      fake.settle()
      val session = fake.session("/work/alpha", initialFile = path)
      fake.settle()
      fake.backend { protocol ->
        protocol.sendEditorSchemes()
        protocol.openDocument(
          project,
          path,
          "text",
          fileId = RdFileIdNew(1, 1, 0),
          withCaret = true,
        )
        protocol.setCompositeEditor(composite, 1)
      }
      fake.settle()
      showUi(
        1200,
        900,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            ClientScreen(session.state.collectAsState().value, session)
          }
        },
      ) {
        fun settle() {
          waitForIdle()
          fake.settle()
          waitForIdle()
        }
        fake.backend { protocol ->
          val usages = RdUsageList("list", Unit)
          protocol.solutionFor(project).findUsagesHost.sessions[1] =
            RdShowUsagesSession(
              null,
              RdScreenPositionPopupWindowContext(100, 100),
              "Project Files",
              100,
              "Method total()",
              usages,
              RdUsageTargetList("targets", emptyList()),
              false,
            )
          usages.items.add(listOf(usage(1), usage(2)))
        }
        settle()
        assertNotNull(session.state.value.usages)
        onAllNodesWithText("Method total()", substring = true).onFirst().assertExists()

        fake.backend { it.showLuxPopup(9, LxSize(60, 30)) }
        settle()
        assertNotNull(session.state.value.usages, "a tooltip closed them")

        fake.client { session.searchEverywhere!!.open(SearchTab.FILES) }
        settle()
        assertNotNull(session.state.value.search)
        assertNull(session.state.value.usages)
      }
    }

  private fun usage(index: Int) =
    RdMergeableUsage(
      RdUsagePosition(index, 0, 0, 5, 0, 5, ""),
      index,
      "total();",
      true,
      false,
      0,
      5,
      RdDocumentIdWithFileId(RdFileIdNew(1, 1, 0)),
      null,
      emptyList(),
      null,
      false,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1014
   *
   * The value under the mouse stayed over a dialog. It goes, and doesn't come back after the
   * dialog; nor does one open that the mouse was still waiting for.
   */
  @Test
  fun aDialogClosesTheValueUnderTheMouse() = values { owners ->
    restOnTheValue()
    onNodeWithText("42").assertExists()
    runOnIdle { owners.settle(dialog, emptyList()) }
    waitForIdle()
    onNodeWithText("42").assertDoesNotExist()
    runOnIdle { owners.settle(SessionState(), emptyList()) }
    mainClock.advanceTimeBy(VALUE_TIP_DELAY_MS + 100)
    waitForIdle()
    onNodeWithText("42").assertDoesNotExist()

    onNodeWithTag("editor").performMouseInput { moveTo(Offset(300f, 100f)) }
    mainClock.advanceTimeBy(HOVER_HIDE_DELAY_MS + 100)
    onNodeWithTag("editor").performMouseInput { moveTo(onTheValue) }
    mainClock.advanceTimeBy(VALUE_TIP_DELAY_MS / 2)
    runOnIdle { owners.settle(dialog, emptyList()) }
    mainClock.advanceTimeBy(VALUE_TIP_DELAY_MS + 100)
    waitForIdle()
    onNodeWithText("42").assertDoesNotExist()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1014
   *
   * A value the user opened has the keyboard itself and closes by its own rules, so the window it
   * opens, e.g. an error of Set Value, leaves it open.
   */
  @Test
  fun aDialogLeavesAnOpenedValue() = values { owners ->
    restOnTheValue()
    onNodeWithTag("quickValue").performClick()
    waitForIdle()
    onNodeWithText("opened 0..4").assertExists()
    runOnIdle { owners.settle(dialog, emptyList()) }
    waitForIdle()
    onNodeWithText("opened 0..4").assertExists()
  }

  private val dialog = SessionState(cannotFindFile = "File.java")

  /** On `total` in the first line, right of the gutter. */
  private var onTheValue = Offset.Zero

  private fun ComposeUiTest.restOnTheValue() {
    val editor = onNodeWithTag("editor")
    for (x in 0 until 400 step 2) {
      onTheValue = Offset(x + 2f, 10f)
      editor.performMouseInput { moveTo(onTheValue) }
      mainClock.advanceTimeBy(VALUE_TIP_DELAY_MS + 100)
      waitForIdle()
      if (asked) return
    }
    error("no value was asked for")
  }

  private var asked = false

  private fun values(check: ComposeUiTest.(PopupOwners) -> Unit) {
    val owners = PopupOwners()
    val file = EditorFile("/A.java", "total;\nb;\n", emptyList(), emptyList(), editable = true)
    val row =
      DebugValue(
        0,
        null,
        DebugValue.Place.VALUE,
        "total",
        listOf(ValueText("total = ", ValueStyle.PLAIN), ValueText("42", ValueStyle.NUMBER)),
        container = JsonPrimitive("value"),
        hasChildren = true,
      )
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalPopupOwners provides owners,
        ) {
          EditorView(
            file,
            EditorScheme(
              "Test",
              listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
              emptyList(),
              emptyMap(),
            ),
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            inlineValues =
              rememberInlineValueLinks(
                file.path,
                emptyMap(),
                askQuick = { offset, _, onAnswer ->
                  asked = true
                  val tree = ValueTree(DebugVariables.ofValue(JsonNull, row)) { _, _ -> }
                  onAnswer(if (offset < 6) QuickValue(0..4, tree, flowOf(row)) else null)
                },
                quickPopup = { value, _, _ -> BasicText("opened ${value.range}") },
              ) { _, _, _, _ ->
              },
          )
        }
      },
    ) {
      check(owners)
    }
  }
}
