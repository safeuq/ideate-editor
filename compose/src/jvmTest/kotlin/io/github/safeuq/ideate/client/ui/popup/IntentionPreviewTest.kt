package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.jetbrains.ide.model.popups.RdCustomDiffPreviewInfo
import com.jetbrains.ide.model.popups.RdDefaultPopupWindowContext
import com.jetbrains.ide.model.popups.RdHtmlPreviewInfo
import com.jetbrains.ide.model.popups.RdIntentionPreviewInfo
import com.jetbrains.ide.model.popups.RdPopupMenuItemKind
import com.jetbrains.ide.model.popups.RdPopupMenuItemPriority
import com.jetbrains.ide.model.popups.RdPopupMenuModel
import com.jetbrains.ide.model.popups.RdPopupMenuModelItem
import com.jetbrains.ide.model.popups.RdPopupMenuModelItems
import com.jetbrains.rd.framework.impl.RdTask
import com.jetbrains.rd.ide.model.BeListPopupLine
import com.jetbrains.rd.ide.model.DiffMarkerType
import com.jetbrains.rd.ide.model.EffectStyle
import com.jetbrains.rd.ide.model.FontStyle
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RichAttributedStringModel
import com.jetbrains.rd.ide.model.RichAttributedTextModel
import com.jetbrains.rd.ide.model.WizardPopupContent
import com.jetbrains.rd.ide.model.altEnterModel
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.BackendPopup
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.CodePiece
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.IntentionPreview
import io.github.safeuq.ideate.client.session.IntentionPreviews
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.showBackendListPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.CodeSnippet
import io.github.safeuq.ideate.client.ui.CodeSnippetLook
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.editorTextStyle
import io.github.safeuq.ideate.client.ui.rememberCodeRows
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a row of Alt+Enter's list would do, beside the list. */
@OptIn(ExperimentalTestApi::class)
class IntentionPreviewTest {
  private val fakeBackend = FakeBackend()
  private val asked = CopyOnWriteArrayList<Int>()
  private val chosen = CopyOnWriteArrayList<String>()
  private val answers = mutableMapOf<Int, RdTask<RdIntentionPreviewInfo?>>()
  private var stored: String? = null
  private val choices =
    object : StoredText {
      override fun read() = stored

      override fun write(text: String) {
        stored = text
      }
    }

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun name(text: String) =
    RichAttributedTextModel(
      listOf(
        RichAttributedStringModel(
          null,
          text,
          null,
          null,
          null,
          EffectStyle.None,
          FontStyle.Regular,
        ),
      ),
    )

  private fun item(id: Int, text: String) =
    RdPopupMenuModelItem(
      id,
      null,
      null,
      name(text),
      null,
      null,
      null,
      null,
      false,
      true,
      false,
      false,
      false,
      emptyList(),
      RdPopupMenuItemKind.Intention,
      RdPopupMenuItemPriority.NORMAL,
      null,
      null,
    )

  private fun session(): ClientSession {
    fakeBackend.backend { protocol ->
      protocol.recordActionCalls(CopyOnWriteArrayList())
      protocol.addSolution(1, "/home/demo")
      protocol.openDocument(PROJECT, PATH, "class A {}\n", withCaret = true)
      protocol.documentsOperationModel.documents.values
        .single()
        .textControls
        .values
        .single()
        .altEnterModel
        .altEnterPopup
        .set { _, _ ->
          val menu =
            RdPopupMenuModel(emptyList(), RdDefaultPopupWindowContext(), null, false, false)
          menu.items.set(RdPopupMenuModelItems(ROWS.mapIndexed { id, row -> item(id, row) }, 0, 1))
          menu.previewItem.set { _, id ->
            asked += id
            answers.getOrPut(id) { RdTask() }
          }
          RdTask.fromResult(menu)
        }
    }
    fakeBackend.settle()
    val workspace =
      JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate-preview").toFile())
    return fakeBackend
      .session(
        "/home/demo",
        savedEditors = OpenEditors(choices, workspace, uiChoices = choices).slot("link"),
      )
      .also { fakeBackend.settle() }
  }

  private fun ClientSession.openList(id: Int = 8): BackendPopup {
    runToolbarAction("ShowIntentionActions")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      val popup = protocol.showBackendListPopup(id, PROJECT, "", *ROWS.toTypedArray())
      (popup.content as WizardPopupContent).step.items.forEachIndexed { index, line ->
        (line as BeListPopupLine).signal.advise(Lifetime.Eternal) { chosen += ROWS[index] }
      }
      popup.loaded.fire(Unit)
    }
    fakeBackend.settle()
    return state.value.backendPopups.last()
  }

  private fun BackendPopup.list() = items.single() as PopupList

  private fun ClientSession.select(popup: BackendPopup, row: Int) {
    popup.list().selected = row
    previewIntention(popup, popup.list(), popup.list().rows[row])
  }

  private fun rest(session: ClientSession) = fakeBackend.settleAfter(session, 200)

  private fun answer(id: Int, preview: RdIntentionPreviewInfo?) {
    fakeBackend.backend { answers.getValue(id).set(preview) }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1018
   *
   * Only the row the selection rests on is asked for; an answer that comes after the selection has
   * gone on is not shown, and a row without a preview has no box.
   */
  @Test
  fun onlyTheSelectedRowHasAPreview() {
    val session = session()
    val popup = session.openList()
    val previews = assertNotNull(popup.previews)
    session.select(popup, 0)
    session.select(popup, 1)
    rest(session)
    assertEquals(listOf(1), asked.toList(), "a row the arrow keys only passed")
    assertEquals(IntentionPreview.Loading, previews.shown)
    session.select(popup, 2)
    rest(session)
    answer(1, RdHtmlPreviewInfo("late"))
    assertEquals(IntentionPreview.Loading, previews.shown, "an answer for the row before")
    answer(2, RdHtmlPreviewInfo("Third"))
    assertEquals(IntentionPreview.Html("Third"), previews.shown)
    session.select(popup, 0)
    rest(session)
    answer(0, null)
    assertNull(previews.shown)
    session.select(popup, 2)
    fakeBackend.settle()
    assertEquals(IntentionPreview.Html("Third"), previews.shown, "asked once only")
    assertEquals(listOf(1, 2, 0), asked.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1018
   *
   * F1 hides the preview, also in the lists opened later, where nothing is asked then.
   */
  @Test
  fun hiddenPreviewsStayHidden() {
    val session = session()
    val popup = session.openList()
    session.toggleIntentionPreview(popup)
    fakeBackend.settle()
    val next = session.openList(id = 9)
    assertEquals(false, assertNotNull(next.previews).isOn)
    session.select(next, 0)
    rest(session)
    assertEquals(emptyList(), asked.toList())
    session.toggleIntentionPreview(next)
    rest(session)
    assertEquals(listOf(0), asked.toList())
    answer(0, null)
    assertEquals(IntentionPreview.NoPreview, next.previews?.shown, "why there is none, once")
  }

  private fun ComposeUiTest.boundsOf(matcher: SemanticsMatcher) =
    onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().map {
      Rect(it.positionInWindow, it.size.toSize())
    }

  /** The list's row and the preview's box, in a window as wide as [width], the list at [left]. */
  private fun places(width: Int, left: Int) {
    val session = session()
    session.openList()
    showUi(
      width,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state by session.state.collectAsState()
          Box(Modifier.offset(left.dp, 20.dp)) {
            CaretBackendPopups(state.backendPopups, session, scheme = SCHEME)
          }
        }
      },
    ) {
      rest(session)
      answer(0, RdCustomDiffPreviewInfo("int a = 1;", "int b = 1;", null, true))
      waitForIdle()
      val row = boundsOf(hasText(ROWS[0])).single()
      assertTrue(row.width > 0 && row.left >= left, "the list: $row")
      val code =
        SemanticsMatcher("the code") { node ->
          node.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("int b = 1;")
        }
      val box = boundsOf(code).singleOrNull()
      when {
        width < 600 -> assertNull(box, "no room beside the list")
        left < 300 ->
          assertTrue(assertNotNull(box).left > row.right, "right of the list: $box, $row")
        else -> assertTrue(assertNotNull(box).right < row.left, "left of the list: $box, $row")
      }
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1018 */
  @Test fun thePreviewIsRightOfTheList() = places(width = 1000, left = 10)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1018 */
  @Test fun atTheRightEdgeThePreviewIsLeftOfTheList() = places(width = 1000, left = 700)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1018 */
  @Test fun aNarrowWindowHasNoPreview() = places(width = 412, left = 10)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1018
   *
   * A click on the preview closes the list, as in IntelliJ. It chooses no row and doesn't reach the
   * editor behind it.
   */
  @Test
  fun aClickOnThePreviewOnlyClosesTheList() {
    val session = session()
    session.openList()
    var editorClicks = 0
    showUi(
      1000,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state by session.state.collectAsState()
          Box(Modifier.fillMaxSize().testTag("editor").clickable { editorClicks++ }) {
            if (state.backendPopups.isNotEmpty())
              AppPopup(PopupPlacement(IntOffset(10, 20), 0), onDismissRequest = {}) {
                CaretBackendPopups(state.backendPopups, session, scheme = SCHEME)
              }
          }
        }
      },
    ) {
      rest(session)
      answer(0, RdHtmlPreviewInfo("What it does"))
      waitForIdle()
      assertEquals(1, session.state.value.backendPopups.size)
      onNode(hasText("What it does"), useUnmergedTree = true).performClick()
      waitForIdle()
      fakeBackend.settle()
      waitForIdle()
      assertEquals(emptyList(), session.state.value.backendPopups.toList())
      assertEquals(emptyList(), chosen.toList())
      assertEquals(0, editorClicks)
      onNodeWithTag("editor").performClick()
      waitForIdle()
      assertEquals(1, editorClicks, "the editor takes clicks again")
    }
  }

  private fun marks(piece: CodePiece) =
    piece.highlights.mapNotNull { each ->
      each.diffMark?.let { it.type to piece.text.substring(each.start, each.end) }
    }

  private fun pieces(old: String, new: String, numbers: Boolean = true) =
    (IntentionPreviews.previewOf(RdCustomDiffPreviewInfo(old, new, null, numbers), PATH)
        as IntentionPreview.Code?)
      ?.pieces
      .orEmpty()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1018
   *
   * The changed places as IntelliJ cuts them: the new lines without their indent and with the
   * changed words marked, or the old ones where something only goes.
   */
  @Test
  fun onlyTheChangedLinesAreShown() {
    val changed = pieces("{\n  int a = 1;\n}", "{\n  int b = 1;\n}").single()
    assertEquals("int b = 1;", changed.text)
    assertEquals(1, changed.firstLine)
    assertEquals(listOf(DiffMarkerType.MODIFIED to "b"), marks(changed))

    val gone = pieces("a\n  gone();\nb", "a\nb", numbers = false).single()
    assertEquals("gone();", gone.text)
    assertNull(gone.firstLine)
    assertEquals(listOf(DiffMarkerType.DELETED to "gone();"), marks(gone))

    val shorter = pieces("return a * 2;", "return a;").single()
    assertEquals("return a * 2;", shorter.text)
    assertEquals(DiffMarkerType.DELETED, marks(shorter).first().first)

    val added = pieces("f();", "f(x);").single()
    assertEquals(listOf(DiffMarkerType.INSERTED to "x"), marks(added))

    val lines = pieces("a\nb", "a\nnew1\nnew2\nb").single()
    assertEquals("new1\nnew2", lines.text)
    assertEquals(emptyList(), marks(lines))

    assertEquals(1, pieces("a\nx\nb", "c\nx\nd").size, "one line between")
    assertEquals(2, pieces("a\nx\ny\nb", "c\nx\ny\nd").size, "two lines between")
    assertEquals(emptyList(), pieces("same", "same"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1018
   *
   * Text that goes with its line's end is marked up to the right edge, as in the editor; an empty
   * line too, and the last line only as far as the text goes.
   */
  @Test
  fun aMarkOverALinesEndGoesOnToTheEdge() =
    showUi(
      200,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val style = editorTextStyle(Color.White)
          CodeSnippet(
            rememberCodeRows("a\n\nb", emptyList(), style),
            numbers = emptyList(),
            marks = listOf(0 until 4 to Color.Red),
            style,
            Modifier.width(200.dp).testTag("code"),
          )
        }
      },
    ) {
      val pixels = onNodeWithTag("code").captureToImage().toPixelMap()
      val line = (pixels.height - with(density) { CodeSnippetLook.bottom.roundToPx() }) / 3
      val marked = (0..2).map { pixels[pixels.width - 3, line * it + line / 2] == Color.Red }
      assertEquals(listOf(true, true, false), marked)
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1018 */
  @Test
  fun aLongPreviewEndsWithDots() {
    fun piece(vararg lines: String) =
      CodePiece(lines.joinToString("\n"), 0, lines.size, emptyList())
    val code = IntentionPreview.Code(listOf(piece("a", "b"), piece("c", "d", "e")))
    assertEquals(listOf("a\nb", "c\nd\ne"), code.shorten(5).map { it.text })
    assertEquals(listOf("a\nb", "c\nd", "..."), code.shorten(4).map { it.text })
  }

  private companion object {
    val PROJECT = RdProjectId("p-demo")
    const val PATH = "/home/demo/A.java"
    val ROWS = listOf("Rename", "Remove", "Annotate")
    val SCHEME =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(emptyMap()),
        emptyMap(),
      )
  }
}
