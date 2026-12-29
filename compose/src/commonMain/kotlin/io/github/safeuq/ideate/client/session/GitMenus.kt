package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.GitAffectedRepositoriesTimestampModel
import com.jetbrains.rd.ide.model.GitRemoteModel
import com.jetbrains.rd.ide.model.GitSelectedReferenceTimestampModel
import com.jetbrains.rd.ide.model.GitSelectedRepositoryTimestampModel
import com.jetbrains.rd.ide.model.ProjectTimestampModel
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuHeading
import io.github.safeuq.ideate.client.ui.MenuItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * The backend's actions of the branches popup (`GitBranchesPopupActions`), each in the context of
 * the popup's repository. The answers come on the rd thread; without an answer there is none.
 */
class GitMenus
internal constructor(
  private val onRd: (() -> Unit) -> Unit,
  private val projectId: () -> RdProjectId?,
  private val menus: () -> ActionMenus?,
  /** A row of the popup's gear was chosen. */
  val setOption: (BranchOption, on: Boolean) -> Unit = { _, _ -> },
) {
  /** The groups above the branches: Update Project…, New Branch… */
  fun actions(repository: GitRepository, onGroups: (List<List<MenuEntry>>) -> Unit) = ask {
    val groups = arrayOfNulls<List<MenuEntry>>(TOP_LEVEL_GROUPS.size)
    TOP_LEVEL_GROUPS.forEachIndexed { index, group ->
      expand(group, MAIN_PLACE, context(it, repository)) { entries ->
        groups[index] = entries
        if (null !in groups) onGroups(groups.filterNotNull())
      }
    }
  }

  /** What can be done with [ref]: Checkout, New Branch from…, Merge… */
  fun ofRef(repository: GitRepository, ref: GitRef, onEntries: (List<MenuEntry>) -> Unit) = ask {
    expand("Git.Branch", NESTED_PLACE, context(it, repository, ref), result = onEntries)
  }

  /** `GitBranchesPopupFetchAction`; [done]: the backend has taken it, or it can't run now. */
  fun fetch(repository: GitRepository, done: () -> Unit) = ask {
    runAction(FETCH, MAIN_PLACE, context(it, repository), done = done, disabled = done)
  }

  /** Whether a fetch runs, e.g. one of [fetch]. */
  fun isFetching(repository: GitRepository, onAnswer: (Boolean) -> Unit) = ask { project ->
    updateAll(listOf(FETCH), MAIN_PLACE, context(project, repository)) { presentations ->
      // shortcut: told by the English text, compare the icon when a backend has another language.
      val text = presentations[FETCH]?.let(ActionMenus::label)
      onAnswer(text == IdeateBundle.message("git.branches.fetching"))
    }
  }

  /** The button's popup in a project without version control. */
  fun setUp(opens: GitWidgetLook.Opens, onEntries: (List<MenuEntry>) -> Unit) = ask {
    val context = ActionTimestampSetModel(listOf(ProjectTimestampModel(it)))
    if (opens == GitWidgetLook.Opens.CREATE_REPOSITORY)
      expand("Vcs.ToolbarWidget.CreateRepository", WIDGET_PLACE, context, result = onEntries)
    else
      onEntries(
        listOf(
          MenuHeading(IdeateBundle.message("git.widget.not.trusted")),
          MenuItem(IdeateBundle.message("git.widget.trust.project")) {
            ask { runAction("ShowTrustProjectDialog", WIDGET_PLACE, context) }
          },
        ),
      )
  }

  private fun ask(block: ActionMenus.(RdProjectId) -> Unit) = onRd {
    val project = projectId() ?: return@onRd
    menus()?.block(project)
  }

  private fun context(project: RdProjectId, repository: GitRepository, ref: GitRef? = null) =
    ActionTimestampSetModel(
      listOfNotNull(
        ProjectTimestampModel(project),
        GitSelectedRepositoryTimestampModel(repository.rootPath, project),
        GitAffectedRepositoriesTimestampModel(listOf(repository.rootPath), project),
        ref?.let { GitSelectedReferenceTimestampModel(fullName(it), remoteOf(repository, it)) },
      ),
    )

  private fun fullName(ref: GitRef): String =
    when (ref.kind) {
      GitRefKind.RECENT,
      GitRefKind.LOCAL -> "refs/heads/"
      GitRefKind.REMOTE -> "refs/remotes/"
      GitRefKind.TAG -> "refs/tags/"
    } + ref.name

  private fun remoteOf(repository: GitRepository, ref: GitRef): GitRemoteModel? {
    if (ref.kind != GitRefKind.REMOTE) return null
    val remote = repository.remotes[ref.name] ?: return null
    fun texts(key: String) =
      (remote[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
    return GitRemoteModel(
      (remote["name"] as? JsonPrimitive)?.content.orEmpty(),
      texts("urls"),
      texts("pushUrls"),
      texts("fetchRefSpecs"),
      texts("pushRefSpecs"),
    )
  }

  private companion object {
    val TOP_LEVEL_GROUPS = listOf("Git.Experimental.Branch.Popup.Actions", "Git.Branches.List")
    const val FETCH = "Git.Branches.Popup.Fetch"
    const val MAIN_PLACE = "popup@GitBranchesPopup.TopLevel.Branch.Actions"
    const val NESTED_PLACE = "popup@GitBranchesPopup.SingleRepo.Branch.Actions"
    const val WIDGET_PLACE = "popup@Vcs.Toolbar.Widget"
  }
}
