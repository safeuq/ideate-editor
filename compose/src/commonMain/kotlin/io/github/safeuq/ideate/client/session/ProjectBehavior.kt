package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.MenuItem

/**
 * The options of Project's ⋮ > Behavior, which the client carries out (`ProjectViewImpl.Action`,
 * `ActionRemoteBehaviorSpecification.Frontend`); the backend keeps them. [option]: the name in
 * `ProjectViewState`. Each is off by default. Enable Preview Tab isn't one of them, see
 * [EditorTabsOptions.opensPreviews].
 */
enum class ProjectBehavior(internal val option: String) {
  OPEN_FILES_WITH_SINGLE_CLICK("autoscrollToSource"),
  OPEN_DIRECTORIES_WITH_SINGLE_CLICK("openDirectoriesWithSingleClick"),
  ALWAYS_SELECT_OPENED_FILE("autoscrollFromSource"),
}

/**
 * The option in `ProjectViewState` that a row of Appearance or Sort By stands for, and the value it
 * has now, as JSON: `ProjectView.ShowMembers` is `showMembers`, the checked
 * `ProjectView.SortByType` is `sortKey` with `"BY_TYPE"`. Null for a row that isn't a switch or
 * isn't one of Project's.
 */
internal fun projectViewOption(row: MenuItem): Pair<String, String>? {
  val on = row.checked ?: return null
  val name = row.id?.takeIf { it.startsWith(PROJECT_VIEW_ACTION) } ?: return null
  val option = name.removePrefix(PROJECT_VIEW_ACTION)
  val sortKey = SORT_KEYS[option] ?: return option.replaceFirstChar(Char::lowercase) to "$on"
  return if (on) "sortKey" to "\"$sortKey\"" else null
}

private const val PROJECT_VIEW_ACTION = "ProjectView."

/** `NodeSortKey`. */
private val SORT_KEYS =
  mapOf(
    "SortByName" to "BY_NAME",
    "SortByType" to "BY_TYPE",
    "SortByTimeDescending" to "BY_TIME_DESCENDING",
    "SortByTimeAscending" to "BY_TIME_ASCENDING",
  )
