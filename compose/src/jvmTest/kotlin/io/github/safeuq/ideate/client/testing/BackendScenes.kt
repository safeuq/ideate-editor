package io.github.safeuq.ideate.client.testing

import com.jetbrains.codeWithMe.model.BeControlConfigurableComponentContent
import com.jetbrains.codeWithMe.model.ConfigurableComponent
import com.jetbrains.codeWithMe.model.ConfigurableGroupInfo
import com.jetbrains.codeWithMe.model.ConfigurableInfo
import com.jetbrains.codeWithMe.model.RemoteSettingsSession
import com.jetbrains.codeWithMe.model.RemoteSettingsSessionKey
import com.jetbrains.codeWithMe.model.remoteSettingsModel
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.RdCodeWithMeProject
import com.jetbrains.rd.ide.model.RdOpenSolution
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.solutionModel
import com.jetbrains.rd.util.lifetime.Lifetime
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What the backend does, one function per step a test needs; added only when a test needs one
 * (docs/plans/protocol-replay-tests.md). Each runs on the backend's scheduler, inside
 * [FakeBackend.backend].
 */

/** Opens a project at [hostPath], e.g. "/work/alpha", as the solution under [key]. */
internal fun IProtocol.addSolution(key: Int, hostPath: String): Solution {
  val name = hostPath.trimEnd('/').substringAfterLast('/')
  val solution =
    Solution(
      RdProjectId("p-$name"),
      RdOpenSolution(
        RdCodeWithMeProject(name, "user", "kernel-$name", hostPath, hostPath),
        false,
      ),
      emptyList(),
    )
  solutionModel.solutions[key] = solution
  return solution
}

/**
 * A few of the backend's real Settings pages for [projectId] (ids, names, parents and weights from
 * docs/plans/settings-host-pages.tsv), built as SettingsTreeTest builds them: System Settings with
 * HTTP Proxy under it in Appearance & Behavior, Breadcrumbs under the client's Editor page, and
 * Plugins at the top (row 157).
 */
internal fun settingsPages(projectId: RdProjectId): List<ConfigurableInfo> {
  fun page(id: String, parentId: String, name: String, weight: Int = 0) =
    ConfigurableInfo(id, parentId, name, "", emptyList(), weight, false, projectId, "Wrapper")
  return listOf(
    page("preferences.general", "appearance", "System Settings", 120),
    page("http.proxy", "preferences.general", "HTTP Proxy"),
    page("editor.breadcrumbs", "preferences.editor", "Breadcrumbs"),
    page("preferences.pluginManager", "root", "Plugins", 55),
  )
}

/** The groups [settingsPages] needs: Appearance & Behavior and Editor. */
internal fun settingsGroups(): List<ConfigurableGroupInfo> =
  listOf(
    ConfigurableGroupInfo("appearance", "null", 70, "Appearance & Behavior", ""),
    ConfigurableGroupInfo("editor", "null", 60, "Editor", ""),
  )

/**
 * Opens the project's Settings session: a `RemoteSettingsSession` with [pages] and [groups] under
 * the project's key. The backend makes it by itself within a second of the client connecting, not
 * when the Settings window opens (docs/plans/settings-and-project-structure.md, addendum 13:19
 * IST).
 */
internal fun IProtocol.addSettingsSession(
  projectId: RdProjectId,
  pages: List<ConfigurableInfo> = settingsPages(projectId),
  groups: List<ConfigurableGroupInfo> = settingsGroups(),
): RemoteSettingsSession {
  val session = RemoteSettingsSession(pages, groups)
  remoteSettingsModel.remoteSettingsSessions[RemoteSettingsSessionKey(projectId)] = session
  return session
}

/**
 * The backend's side of a Settings [session], made with [answerSettings] inside
 * [FakeBackend.backend]. It answers every new `contentComponent` a page gets, and keeps what it saw
 * in order in [seen], e.g. `["model added http.proxy", "content asked http.proxy", "page apply
 * http.proxy", "session apply"]`. The entries:
 * - `model added <id>`, `model removed <id>`: the page's `ConfigurableModel` in
 *   `configurablesModels`
 * - `content asked <id>`, `content released <id>`: its `contentComponent` set, or set to null
 * - `checkIsModified <id>`, `page apply <id>`, `page reset <id>`: the page's signals
 * - `session show`, `session apply`, `session cancel`: the session's signals
 */
internal class SettingsBackend(private val session: RemoteSettingsSession) {
  val seen: MutableList<String> = CopyOnWriteArrayList()

  /**
   * Sets page [id]'s `isModified`, as the backend does when its form changes. Call in `backend`.
   */
  fun setModified(id: String, modified: Boolean) {
    val model = requireNotNull(session.configurablesModels[id]) { "No page model for $id yet" }
    model.isModified.set(modified)
  }
}

/**
 * Makes the [SettingsBackend] of this session; [content] is each page's answer, by default a label
 * with the page's id, e.g. `BeLabel` "http.proxy" (the Lux panel stays out, row 157).
 */
internal fun RemoteSettingsSession.answerSettings(
  lifetime: Lifetime,
  content: (id: String) -> BeControl = { id -> BeLabel(false).also { it.text.set(id) } },
): SettingsBackend {
  val backend = SettingsBackend(this)
  val seen = backend.seen
  show.advise(lifetime) { seen += "session show" }
  apply.advise(lifetime) { seen += "session apply" }
  cancel.advise(lifetime) { seen += "session cancel" }
  configurablesModels.view(lifetime) { pageLifetime, id, model ->
    seen += "model added $id"
    pageLifetime.onTermination { seen += "model removed $id" }
    fun answer(component: ConfigurableComponent?) {
      if (component == null) {
        seen += "content released $id"
        return
      }
      seen += "content asked $id"
      component.content.set(BeControlConfigurableComponentContent(content(id)))
    }
    // A model can arrive with its component set already; later ones come as changes.
    model.contentComponent.value?.let(::answer)
    model.contentComponent.change.advise(pageLifetime, ::answer)
    model.checkIsModified.advise(pageLifetime) { seen += "checkIsModified $id" }
    model.apply.advise(pageLifetime) { seen += "page apply $id" }
    model.reset.advise(pageLifetime) { seen += "page reset $id" }
  }
  return backend
}
