package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Bug: https://github.com/safeuq/ideate-editor/issues/1104 */
class GitBranchesTest {
  private var syncs = 0
  private var state = GitState()
  private val branches = GitBranches({ syncs++ }) { state = it }

  @Test
  fun theButtonShowsTheBranchAndItsCommits() {
    branches.onWidget(ON_MAIN)
    val look = state.widget!!
    assertEquals("main", look.text)
    assertEquals("Git Branch: main<br/>", look.tooltip)
    assertEquals(listOf(true, false), listOf(look.incoming, look.outgoing))
    assertEquals(GitWidgetLook.Opens.BRANCHES, look.opens)
    branches.onWidget(json("""{"type":"git.DoNotShow"}"""))
    assertNull(state.widget)
  }

  /** `GitWidgetPlaceholder`: the last branch stays while the backend has no text. */
  @Test
  fun withoutARepositoryTheButtonMakesOne() {
    branches.onWidget(json("""{"type":"git.NoVcs","trustedProject":true}"""))
    assertEquals("Version Control", state.widget?.text)
    assertNull(state.widget?.iconPath)
    assertEquals(GitWidgetLook.Opens.CREATE_REPOSITORY, state.widget?.opens)
    branches.onWidget(json("""{"type":"git.NoVcs","trustedProject":false}"""))
    assertEquals(GitWidgetLook.Opens.TRUST_PROJECT, state.widget?.opens)
    branches.onWidget(ON_MAIN)
    branches.onWidget(json("""{"type":"git.GitRepositoriesNotLoaded"}"""))
    assertEquals("main", state.widget?.text)
  }

  @Test
  fun aRepositoryIsReadAndFollowed() {
    branches.onRepositories(json("""{"type":"git.ReloadState","repositories":[$REPOSITORY]}"""))
    val repository = state.repository!!
    assertEquals("/work/gamma", repository.rootPath)
    assertEquals(GitRef(GitRefKind.LOCAL, "main"), repository.current)
    assertEquals(listOf("main", "feature/one"), repository.local)
    assertEquals(listOf("origin/main"), repository.remote)
    assertEquals(mapOf("main" to "origin/main"), repository.tracked)
    assertEquals(setOf(GitRef(GitRefKind.LOCAL, "main")), repository.favorites)

    branches.onRepositories(
      json("""{"type":"git.TagsLoaded","repositoryId":$ID,"tags":["v1.0"]}"""),
    )
    assertEquals(listOf("v1.0"), state.repository?.tags)
    branches.onRepositories(
      json(
        """{"type":"git.RepositoryStateUpdated","repositoryId":$ID,"newState":
          {"currentRef":{"type":"git.Tag","tag":"v1.0"},"localBranches":["main"],"tags":["v1.0"]}}""",
      ),
    )
    assertEquals(GitRef(GitRefKind.TAG, "v1.0"), state.repository?.current)
    assertEquals(setOf(GitRef(GitRefKind.LOCAL, "main")), state.repository?.favorites)
    branches.onRepositories(json("""{"type":"git.RepositoryDeleted","repositoryId":$ID}"""))
    assertNull(state.repository)
  }

  @Test
  fun anUnknownRepositoryIsAskedFor() {
    branches.onRepositories(json("""{"type":"git.RepositoriesSync","repositories":[]}"""))
    assertEquals(0, syncs)
    branches.onRepositories(json("""{"type":"git.RepositoriesSync","repositories":[$ID]}"""))
    branches.onRepositories(json("""{"type":"git.TagsLoaded","repositoryId":$ID,"tags":[]}"""))
    assertEquals(2, syncs)
  }

  @Test
  fun commitsAreCountedByBranch() {
    branches.onIncomingOutgoing(
      json("""{"incoming":[$ID,{"main":0}],"outgoing":[$ID,{"main":3}]}"""),
    )
    assertEquals(mapOf(json(ID) to mapOf("main" to 0)), state.incoming)
    assertEquals(mapOf(json(ID) to mapOf("main" to 3)), state.outgoing)
  }

  /** The values as IntelliJ 2026.3 sends them. */
  @Test
  fun anOptionIsOnUnlessTheBackendSaysOff() {
    assertTrue(BranchOption.entries.all { it.isOn(null) })
    assertFalse(BranchOption.TAGS.isOn("false"))
    val grouping = BranchOption.BY_DIRECTORY
    assertFalse(grouping.isOn("""{"branch-grouping":[]}"""))
    assertTrue(grouping.isOn("""{"branch-grouping":["directory","repository"]}"""))
    assertTrue(grouping.isOn("""{"favorite-branches":{}}"""), "only the favourites changed")
  }

  private companion object {
    const val ID = """{"projectId":{"id":"1"},"rootPath":"/work/gamma"}"""
    val ON_MAIN =
      json(
        """{"type":"git.OnRepository","repository":$ID,"presentationData":{"icon":null,"text":"main",
          "description":"Git Branch: main<br/>","syncStatus":{"incoming":true,"outgoing":false}}}""",
      )
    const val ORIGIN_MAIN =
      """{"nameForRemoteOperations":"main","remote":{"name":"origin","urls":["u"]}}"""
    const val REPOSITORY =
      """{"repositoryId":$ID,"shortName":"gamma","state":{"currentRef":{"type":"git.LocalBranch",
        "branch":"main"},"localBranches":["main","feature/one"],"remoteBranches":[$ORIGIN_MAIN],
        "tags":[],"recentBranches":[],"trackingInfo":{"main":$ORIGIN_MAIN}},
        "favoriteRefs":{"localBranches":["main"],"remoteBranches":[],"tags":[]}}"""

    fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject
  }
}
