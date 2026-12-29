package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** What a session knows of Git: the header's branch button and the branches its popup lists. */
data class GitState(
  /** Null: no button. */
  val widget: GitWidgetLook? = null,
  val repositories: List<GitRepository> = emptyList(),
  /** Commits to pull, by [GitRepository.id] and local branch; 0: some, but not fetched yet. */
  val incoming: Map<JsonObject, Map<String, Int>> = emptyMap(),
  /** Commits to push, by the same. */
  val outgoing: Map<JsonObject, Map<String, Int>> = emptyMap(),
  val switchedOff: Set<BranchOption> = emptySet(),
) {
  /** `createPopup`: the repository of the button, else the first. */
  val repository: GitRepository?
    get() = repositories.firstOrNull { it.id == widget?.repositoryId } ?: repositories.firstOrNull()
}

/** What the gear of the branches popup switches (`Git.Branches.Popup.Settings`); on at first. */
enum class BranchOption(
  /** Its name in the backend's `GitVcsOptions`. */
  val setting: String,
) {
  ACTIONS_IN_SEARCH("FILTER_BY_ACTION_IN_POPUP"),
  BY_DIRECTORY("branchSettings"),
  RECENT("SHOW_RECENT_BRANCHES"),
  TAGS("SHOW_TAGS");

  /** [json]: the setting's value, null for IntelliJ's default. */
  internal fun isOn(json: String?): Boolean =
    when {
      json == null -> true
      this != BY_DIRECTORY -> json == "true"
      // `DvcsBranchSettings`, e.g. `{"branch-grouping":[]}`; what is at its default isn't there.
      else ->
        (Json.parseToJsonElement(json) as? JsonObject)?.get("branch-grouping")?.let {
          "\"directory\"" in it.toString()
        } ?: true
    }
}

/** The branch button of the main toolbar (`GitToolbarWidgetAction`). */
data class GitWidgetLook(
  val text: String,
  val iconPath: String? = VCS_ICON,
  /** HTML, e.g. `Git Branch: main<br/>1 incoming and 1 outgoing commits<br/>`. */
  val tooltip: String? = null,
  val incoming: Boolean = false,
  val outgoing: Boolean = false,
  /** What a click opens. */
  val opens: Opens = Opens.BRANCHES,
  val repositoryId: JsonObject? = null,
) {
  enum class Opens {
    BRANCHES,
    /** The project has no version control. */
    CREATE_REPOSITORY,
    /** The same, and the project isn't trusted. */
    TRUST_PROJECT,
  }
}

/** `AllIcons.General.Vcs`. */
private const val VCS_ICON = "expui/general/vcs.svg"

/** The sections of the branch tree, in its order; a [GitRef] is never [RECENT]. */
enum class GitRefKind {
  RECENT,
  LOCAL,
  REMOTE,
  TAG,
}

/** A branch or a tag: `main`, `origin/main`, `v1.0`. */
data class GitRef(val kind: GitRefKind, val name: String)

/** `GitRepositoryDto`, as far as the branch tree needs it. */
data class GitRepository(
  /** `RepositoryId`, as it came. */
  val id: JsonObject,
  val rootPath: String,
  /** Null while a commit is checked out. */
  val current: GitRef? = null,
  val local: List<String> = emptyList(),
  val remote: List<String> = emptyList(),
  val tags: List<String> = emptyList(),
  /** Checked out before, the last one first. */
  val recent: List<String> = emptyList(),
  /** The remote branch of a local one: `main` to `origin/main`. */
  val tracked: Map<String, String> = emptyMap(),
  val favorites: Set<GitRef> = emptySet(),
  /** `GitRemote` of each remote branch, for the actions on it. */
  val remotes: Map<String, JsonObject> = emptyMap(),
)

/**
 * IntelliJ's `GitRepositoriesHolder`, `GitInOutStateHolder` and `GitWidgetStateHolder`: the
 * backend's events make the [GitState] that [publish] gets. On the rd thread. [sync] asks for all
 * repositories again.
 */
internal class GitBranches(
  private val sync: () -> Unit,
  private val publish: (GitState) -> Unit,
) {
  private var state = GitState()

  /** `GitWidgetPlaceholder`: shown while the backend has no text. */
  private var lastText: String? = null

  /** `GitWidgetState`. */
  fun onWidget(widget: JsonObject) {
    val look =
      when (widget.type()) {
        "OnRepository" -> {
          val presentation = widget.child("presentationData")
          val status = presentation?.child("syncStatus")
          val text = presentation?.text("text").orEmpty()
          lastText = text
          GitWidgetLook(
            text,
            iconPath(presentation?.get("icon")) ?: VCS_ICON,
            presentation?.text("description"),
            incoming = status?.flag("incoming") == true,
            outgoing = status?.flag("outgoing") == true,
            repositoryId = widget.child("repository"),
          )
        }
        "GitRepositoriesNotLoaded" ->
          GitWidgetLook(lastText ?: IdeateBundle.message("git.widget.not.loaded"))
        "NoVcs" ->
          GitWidgetLook(
            lastText ?: IdeateBundle.message("git.widget.no.repository"),
            VCS_ICON.takeIf { lastText != null },
            IdeateBundle.message("git.widget.no.repository.tooltip"),
            opens =
              if (widget.flag("trustedProject")) GitWidgetLook.Opens.CREATE_REPOSITORY
              else GitWidgetLook.Opens.TRUST_PROJECT,
          )
        else -> null
      }
    change(state.copy(widget = look))
  }

  /** `GitInOutProjectState`. */
  fun onIncomingOutgoing(counts: JsonObject) =
    change(
      state.copy(incoming = counts(counts["incoming"]), outgoing = counts(counts["outgoing"])),
    )

  /** `GitRepositoryEvent`. */
  fun onRepositories(event: JsonObject) {
    when (event.type()) {
      "ReloadState" -> repositories(event.objects("repositories").mapNotNull(::repository))
      "RepositoriesSync" ->
        if (event.objects("repositories").toSet() != state.repositories.map { it.id }.toSet())
          sync()
      "RepositoryCreated" ->
        event.child("repository")?.let(::repository)?.let { created ->
          repositories(state.repositories.filterNot { it.id == created.id } + created)
        }
      "RepositoryDeleted" -> {
        val deleted = event.child("repositoryId")
        repositories(state.repositories.filterNot { it.id == deleted })
      }
      "RepositoryStateUpdated" -> one(event) { event.child("newState")?.let(it::withState) ?: it }
      "FavoriteRefsUpdated" -> one(event) { it.copy(favorites = favorites(event["favoriteRefs"])) }
      "TagsLoaded" -> one(event) { it.copy(tags = event.names("tags")) }
      "TagsHidden" -> repositories(state.repositories.map { it.copy(tags = emptyList()) })
    }
  }

  private fun one(event: JsonObject, change: (GitRepository) -> GitRepository) {
    val id = event.child("repositoryId")
    if (state.repositories.none { it.id == id }) return sync()
    repositories(state.repositories.map { if (it.id == id) change(it) else it })
  }

  private fun repositories(repositories: List<GitRepository>) =
    change(state.copy(repositories = repositories))

  private fun change(changed: GitState) {
    if (changed == state) return
    state = changed
    publish(changed)
  }

  private fun repository(dto: JsonObject): GitRepository? {
    val id = dto.child("repositoryId") ?: return null
    val repository =
      GitRepository(
        id,
        id.text("rootPath").orEmpty(),
        favorites = favorites(dto["favoriteRefs"]),
      )
    return dto.child("state")?.let(repository::withState) ?: repository
  }

  private fun favorites(refs: JsonElement?): Set<GitRef> {
    val names = refs as? JsonObject ?: return emptySet()
    return listOf(
        GitRefKind.LOCAL to "localBranches",
        GitRefKind.REMOTE to "remoteBranches",
        GitRefKind.TAG to "tags",
      )
      .flatMap { (kind, key) -> names.names(key).map { GitRef(kind, it) } }
      .toSet()
  }

  /** A map with objects for keys is a list on the wire: key, value, key, value. */
  private fun counts(pairs: JsonElement?): Map<JsonObject, Map<String, Int>> =
    (pairs as? JsonArray)
      .orEmpty()
      .chunked(2)
      .mapNotNull { pair ->
        val id = pair[0] as? JsonObject ?: return@mapNotNull null
        val branches = pair.getOrNull(1) as? JsonObject ?: return@mapNotNull null
        id to branches.mapValues { (it.value as? JsonPrimitive)?.intOrNull ?: 0 }
      }
      .toMap()
}

/** `GitRepositoryStateDto`. */
private fun GitRepository.withState(state: JsonObject): GitRepository {
  val remotes = state.objects("remoteBranches").associateBy(::remoteName)
  val current = state.child("currentRef")
  return copy(
    current =
      current?.text("branch")?.let { GitRef(GitRefKind.LOCAL, it) }
        ?: current?.text("tag")?.let { GitRef(GitRefKind.TAG, it) },
    local = state.names("localBranches"),
    remote = remotes.keys.toList(),
    tags = state.names("tags"),
    recent = state.names("recentBranches"),
    tracked =
      state
        .child("trackingInfo")
        .orEmpty()
        .mapNotNull { (branch, remote) ->
          (remote as? JsonObject)?.let { branch to remoteName(it) }
        }
        .toMap(),
    remotes = remotes.mapNotNull { (name, dto) -> dto.child("remote")?.let { name to it } }.toMap(),
  )
}

/** `GitStandardRemoteBranch.getName`, e.g. `origin/main`. */
private fun remoteName(branch: JsonObject): String =
  "${branch.child("remote")?.text("name")}/${branch.text("nameForRemoteOperations")}"

private fun JsonObject.type(): String? = text("type")?.substringAfterLast('.')

private fun JsonObject.child(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.text(key: String): String? =
  (this[key] as? JsonPrimitive)?.takeIf { it != JsonNull }?.contentOrNull

private fun JsonObject.flag(key: String): Boolean =
  (this[key] as? JsonPrimitive)?.booleanOrNull == true

private fun JsonObject.objects(key: String): List<JsonObject> =
  (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

private fun JsonObject.names(key: String): List<String> =
  (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
