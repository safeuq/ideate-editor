package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdProjectId
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertNull
import kotlinx.serialization.json.Json

/**
 * Row 146: a shortcut pressed in the Commit window's changes list or the Project tree runs in that
 * view's context, as its right-click menu does, not the project's alone; e.g. ⌘D (Show Diff) on the
 * selected changed file.
 */
class ToolWindowContextTest {
  private val project = RdProjectId("project")
  private val selection = """[{"path":"src/demo/Main.java"}]"""

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/304
   *
   * The commit list sends its selection.
   */
  @Test
  fun theCommitListSendsItsSelection() {
    val context =
      ClientSession.toolWindowContext(project, "Commit", listOf(7), selection).toString()
    assertContains(context, "VcsTransferableDataKeys.CHANGES_VIEW_SELECTION")
    assertContains(context, "src/demo/Main.java")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/304
   *
   * The project tree sends its selected row.
   */
  @Test
  fun theProjectTreeSendsItsSelectedRow() {
    val context =
      ClientSession.toolWindowContext(project, "Project", listOf(7), selection).toString()
    assertContains(context, "ProjectPane")
    assertContains(context, "7")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/304
   *
   * Any other window has no context of its own.
   */
  @Test
  fun anyOtherWindowHasNoContextOfItsOwn() {
    assertNull(ClientSession.toolWindowContext(project, "Structure", listOf(7), selection))
    assertNull(ClientSession.toolWindowContext(project, null, listOf(7), selection))
    // No changes list yet: the project's context, as before.
    assertNull(ClientSession.toolWindowContext(project, "Commit", listOf(7), null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A terminal link's menu sends the links session and the link under the data keys
   * `HyperlinkContextMenuActionGroup` reads (`TerminalHyperlinkDataKeys`), in their JSON forms.
   */
  @Test
  fun aTerminalLinksMenuSendsTheSessionAndTheLink() {
    val context =
      ClientSession.terminalLinkContext(project, Json.parseToJsonElement("""{"id":3}"""), 12)
        .toString()
    assertContains(context, "TerminalHyperlinksSessionId")
    assertContains(context, """{"id":3}""")
    assertContains(context, "TerminalHyperlinkId")
    assertContains(context, """{"value":12}""")
  }
}
