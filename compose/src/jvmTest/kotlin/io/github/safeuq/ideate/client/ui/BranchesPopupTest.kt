package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.BranchOption
import io.github.safeuq.ideate.client.session.ConnectionWidgetLook
import io.github.safeuq.ideate.client.session.GitMenus
import io.github.safeuq.ideate.client.session.GitRef
import io.github.safeuq.ideate.client.session.GitRefKind
import io.github.safeuq.ideate.client.session.GitRepository
import io.github.safeuq.ideate.client.session.GitState
import io.github.safeuq.ideate.client.session.GitWidgetLook
import io.github.safeuq.ideate.client.session.RunSelector
import io.github.safeuq.ideate.client.session.SwitcherPopupState
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject

/** Bug: https://github.com/safeuq/ideate-editor/issues/1104 */
@OptIn(ExperimentalTestApi::class)
class BranchesPopupTest {
  private val main = GitRef(GitRefKind.LOCAL, "main")
  private val repository =
    GitRepository(
      JsonObject(emptyMap()),
      "/work/gamma",
      current = main,
      local = listOf("fix-a", "feature/two", "feature/one", "main", "feature/deep/three"),
      remote = listOf("origin/main", "origin/feature/remote-only"),
      tags = listOf("v1.0", "release/2.0"),
      tracked = mapOf("main" to "origin/main"),
      favorites = setOf(main),
    )
  private val ran = mutableListOf<String>()
  private val actions =
    listOf(
      listOf(
        MenuItem("Update Project…", "⌘T", id = "Vcs.UpdateProject") { ran += "update" },
        MenuItem("Push…", "⇧⌘K", enabled = false, id = "Vcs.Push") { ran += "push" },
      ),
      listOf(MenuItem("New Branch…", null, id = "Git.New.Branch") { ran += "new" }),
    )

  private fun tree() = BranchTree(repository).apply { onActions(actions) }

  private fun BranchTree.texts() = rows.map { row ->
    when (row) {
      is BranchRow.Action -> row.text
      is BranchRow.Separator -> "-"
      is BranchRow.Group ->
        (row.path.lastOrNull() ?: row.kind.name) + if (row.isOpen) " v" else " >"
      is BranchRow.Ref -> row.text
    }
  }

  @Test
  fun theCurrentBranchIsFirstAndSelected() {
    val tree = tree()
    assertEquals(
      listOf("Update Project…", "Push…", "-", "New Branch…", "-", "LOCAL v", "main") +
        listOf("feature >", "fix-a", "REMOTE >", "TAG >"),
      tree.texts(),
    )
    assertEquals(GitRefKind.LOCAL to main, tree.selected)
    // Five action rows, three sections and one more.
    assertEquals(9, tree.rowsAtStart)
  }

  @Test
  fun aCurrentTagLeavesTheFirstRowSelected() {
    val tag = repository.copy(current = GitRef(GitRefKind.TAG, "v1.0"))
    val tree = BranchTree(tag).apply { onActions(actions) }
    assertEquals(listOf("LOCAL >", "REMOTE >", "TAG >"), tree.texts().takeLast(3))
    assertEquals(tree.rows.first().key, tree.selected)
  }

  @Test
  fun aFolderWithOneFolderOpensThatToo() {
    val tree = tree()
    tree.toggle(
      tree.rows.first { it is BranchRow.Group && it.kind == GitRefKind.REMOTE } as BranchRow.Group,
    )
    assertEquals(
      listOf("REMOTE v", "origin v", "feature >", "main", "TAG >"),
      tree.texts().dropWhile { it != "REMOTE v" },
    )
    // Opened again: the sections and their folders are as they were.
    assertEquals(
      tree.texts(),
      BranchTree(repository, tree.openGroups).apply { onActions(actions) }.texts(),
    )
  }

  @Test
  fun aSearchFindsActionsAndBranches() {
    val tree = tree()
    tree.search("one")
    assertEquals(
      listOf("LOCAL v", "feature v", "one"),
      tree.texts(),
    )
    assertEquals(GitRefKind.LOCAL to GitRef(GitRefKind.LOCAL, "feature/one"), tree.selected)
    assertEquals(listOf(0..2), tree.matchedRanges("one"))
    tree.search("push")
    assertEquals(listOf("Push…"), tree.texts())
    tree.search("nothing like it")
    assertTrue(tree.rows.isEmpty())
  }

  @Test
  fun theArrowsGoRoundAndThroughFolders() {
    val tree = tree()
    tree.move(1)
    assertEquals(GitRefKind.LOCAL to listOf("feature"), tree.selected)
    assertTrue(tree.openSelected())
    tree.move(1)
    tree.closeSelected()
    assertEquals(GitRefKind.LOCAL to listOf("feature"), tree.selected)
    tree.moveBy(-100)
    tree.move(-1)
    assertEquals(GitRefKind.TAG to emptyList<String>(), tree.selected)
  }

  @Test
  fun theOptionsChangeTheRows() {
    val withRecent = repository.copy(recent = listOf("main", "feature/one"))
    val tree = BranchTree(withRecent).apply { onActions(actions) }
    fun sections() = tree.texts().drop(5)
    assertEquals(
      listOf("RECENT v", "main", "feature v", "one", "LOCAL >", "REMOTE >", "TAG >"),
      sections(),
    )
    tree.onOptions(setOf(BranchOption.RECENT, BranchOption.TAGS))
    assertEquals(listOf("LOCAL v", "main", "feature >", "fix-a", "REMOTE >"), sections())
    assertEquals(GitRefKind.LOCAL to main, tree.selected)
    // The local branches open the popup, so it is as high as they need.
    assertEquals(7 + 3 + 1, tree.rowsAtStart)

    tree.onOptions(setOf(BranchOption.RECENT, BranchOption.BY_DIRECTORY))
    assertEquals(
      listOf("LOCAL v", "main", "feature/deep/three", "feature/one", "feature/two", "fix-a") +
        listOf("REMOTE >", "TAG >"),
      sections(),
    )
    tree.search("one")
    assertEquals(listOf("LOCAL v", "feature/one"), tree.texts())
    tree.search("push")
    assertEquals(listOf("Push…"), tree.texts())
    tree.onOptions(setOf(BranchOption.ACTIONS_IN_SEARCH))
    assertTrue(tree.rows.isEmpty())
    tree.search("")
    assertEquals("Update Project…", tree.texts().first(), "only a search leaves them out")
  }

  @Test
  fun theGearSwitchesTheOptions() {
    val switched = mutableListOf<Pair<BranchOption, Boolean>>()
    val menus = GitMenus({}, { null }, { null }) { option, on -> switched += option to on }
    val git = GitState(switchedOff = setOf(BranchOption.TAGS, BranchOption.ACTIONS_IN_SEARCH))
    try {
      popup(tree(), git, menus) {
        onNodeWithText("Search for branches").assertIsDisplayed()
        fun choose(text: String) {
          onNodeWithContentDescription("Settings").performClick()
          onNodeWithText(text).performClick()
          onNodeWithText("Show Tags").assertDoesNotExist()
        }
        assertTrue(switched.isEmpty(), "nothing is set by opening it")
        onNodeWithContentDescription("Settings").performClick()
        val rows =
          listOf("Show Actions in Search Results", "Group by Directory", "Show Recent Branches") +
            listOf("Show Tags", "Restore Popup Size")
        val tops = rows.map { onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
        onNodeWithText("Restore Popup Size").performClick()
        assertEquals(null, SwitcherPopupState.branchesSize)
        // Grey: the menu is still there.
        onNodeWithText("Show Tags").performClick()
        choose("Group by Directory")
        assertEquals(
          listOf(BranchOption.TAGS to true, BranchOption.BY_DIRECTORY to false),
          switched.toList(),
        )
        assertTrue(ran.isEmpty(), "the popup stays open: $ran")

        SwitcherPopupState.branchesResized(SwitcherPopupState.Size(500, 600))
        choose("Restore Popup Size")
        assertEquals(null, SwitcherPopupState.branchesSize)
      }
    } finally {
      SwitcherPopupState.branchesResized(null)
    }
  }

  private fun popup(
    tree: BranchTree,
    git: GitState = GitState(),
    menus: GitMenus = GitMenus({}, { null }, { null }),
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      375,
      353,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          BranchesContent(
            git,
            tree,
            repository,
            menus,
            close = { ran += "close" },
            Modifier.size(375.dp, 353.dp),
          )
        }
      },
      check,
    )

  @Test
  fun thePopupLooksLikeIntelliJs() {
    val id = repository.id
    val git =
      GitState(
        repositories = listOf(repository),
        incoming = mapOf(id to mapOf("main" to 1)),
        outgoing = mapOf(id to mapOf("main" to 120)),
      )
    popup(tree(), git) {
      onNodeWithText("99+", useUnmergedTree = true).assertIsDisplayed()
      onNodeWithText("origin/main", useUnmergedTree = true).assertIsDisplayed()
      // Measured in JetBrains Client: the first row's text starts at 44, the rows are 24 high.
      val first =
        onNodeWithText("Update Project…", useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertEquals(44f, first.left.value, 0.5f)
      assertEquals(
        83f,
        onNodeWithText("main", useUnmergedTree = true).getUnclippedBoundsInRoot().left.value,
        0.5f,
      )
      val second = onNodeWithText("Push…", useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertEquals(24f, (second.top - first.top).value, 0.5f)
      // The shortcut ends 20 before the edge, the tracked branch 32 before it.
      val shortcut = onNodeWithText("⌘T", useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertEquals(355f, shortcut.right.value, 0.5f)
      val tracked = onNodeWithText("origin/main", useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertEquals(343f, tracked.right.value, 1f)
      assertScreenshot("branches-popup")
    }
  }

  /** Long names get shorter: the arrow (its 16 end 16 before the edge) and the counts stay. */
  @Test
  fun aLongNameLeavesRoomForTheArrow() {
    val name = "a-branch-with-a-name-that-is-longer-than-the-whole-popup-is-wide"
    val long = repository.copy(local = listOf("main", name), tracked = mapOf(name to "origin/main"))
    val git = GitState(repositories = listOf(long), outgoing = mapOf(long.id to mapOf(name to 7)))
    popup(BranchTree(long).apply { onActions(actions) }, git) {
      val count = onNodeWithText("7", useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertTrue(count.right <= 343.dp, "the count ends at ${count.right}")
      assertTrue(count.left > 300.dp, "the count starts at ${count.left}")
    }
  }

  /** More rows than fit, and the selected one is in sight: nothing scrolls. */
  @Test
  fun aLongListOpensAtItsTop() {
    val branches = (1..30).map { "branch-$it" } + "main"
    val tree = BranchTree(repository.copy(local = branches)).apply { onActions(actions) }
    popup(tree) { onNodeWithText("Update Project…").assertIsDisplayed() }
  }

  @Test
  fun typingSearchesAndEscapeGoesBackFirst() {
    val tree = tree()
    popup(tree) {
      onRoot().performKeyInput {
        pressKey(Key.O)
        pressKey(Key.N)
      }
      waitForIdle()
      assertEquals("on", tree.search)
      onRoot().performKeyInput { pressKey(Key.Backspace) }
      waitForIdle()
      assertEquals("o", tree.search)
      onRoot().performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals("", tree.search)
      assertTrue(ran.isEmpty())
      onRoot().performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals(listOf("close"), ran)
    }
  }

  @Test
  fun anActionClosesThePopupFirst() {
    popup(tree()) {
      onNodeWithText("New Branch…").performClick()
      waitForIdle()
      assertEquals(listOf("close", "new"), ran)
      ran.clear()
      onNodeWithText("Push…").performClick()
      waitForIdle()
      assertEquals(listOf("close"), ran)
    }
  }

  /**
   * D141: the gear goes, the branch gets shorter, the branch goes; the names stay whole so long.
   */
  @Test
  fun aLongBranchGetsShorterAndThenLeavesTheHeader() {
    val steps = (1000 downTo 320 step 10).map { header(it, "a-long-branch-name") }.distinct()
    assertEquals(listOf("branch gear", "branch", "shorter branch", ""), steps)
  }

  /** Four letters can't get shorter. */
  @Test
  fun aShortBranchLeavesTheHeaderWhole() {
    val steps = (1000 downTo 320 step 10).map { header(it, "main") }.distinct()
    assertEquals(listOf("branch gear", "branch", ""), steps)
  }

  /** What the header shows of [branch] and the gear at [width]. */
  private fun header(width: Int, branch: String): String {
    var shown = ""
    showUi(
      width,
      60,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          MainToolbar(
            "gamma",
            null,
            true,
            connection = ConnectionWidgetLook(null, "127.0.0.1"),
            runSelector = RunSelector("Current File"),
            onSearch = {},
            settings = { emptyList() },
            git = GitState(widget = GitWidgetLook(branch, tooltip = "x")),
            gitMenus = GitMenus({}, { null }, { null }),
          )
        }
      },
    ) {
      fun isCut(text: String): Boolean {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, useUnmergedTree = true)
          .fetchSemanticsNode()
          .config[SemanticsActions.GetTextLayoutResult]
          .action
          ?.invoke(layouts)
        return layouts.single().hasVisualOverflow
      }
      fun SemanticsMatcher.isShown() =
        onAllNodes(this, useUnmergedTree = true).fetchSemanticsNodes().any {
          it.layoutInfo.isPlaced
        }
      if (hasText(branch).isShown()) {
        shown = if (isCut(branch)) "shorter branch" else "branch"
        for (name in listOf("127.0.0.1", "gamma", "Current File")) assertFalse(
          isCut(name),
          "$name at $width",
        )
      }
      if (hasContentDescription(GEAR).isShown()) shown += " gear"
      val search = onNodeWithContentDescription("Search Everywhere").getUnclippedBoundsInRoot()
      assertTrue(search.right <= width.dp, "search at $width")
    }
    return shown
  }

  private companion object {
    const val GEAR = "IDE and Project Settings"
  }
}
