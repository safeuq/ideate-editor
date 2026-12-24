package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A project on its host, e.g. `/work/alpha` on `ssh:me@build.example`. */
@Serializable data class HostProject(val address: String, val path: String)

/**
 * A notification group the user turned off, e.g. `Compiler`, with the [title] to list it by.
 * [project]: only there; null: everywhere.
 */
@Serializable
data class DoNotAskGroup(val id: String, val title: String, val project: HostProject? = null)

/**
 * The groups turned off with "Don't Show Again": IntelliJ's `DoNotAskAppManagerImpl` and
 * `DoNotAskProjectManagerImpl` in one list, since Ideate has no folder in the project. A group in
 * it gets neither a balloon nor an entry in the Notifications tool window
 * (`Notification.canShowFor`).
 *
 * Saved as `do-not-ask-notifications.json` in Ideate's own folder; the backend isn't told
 * (docs/deviations.md, D76).
 */
object DoNotAskNotifications {
  /** Where the list goes after each change. Set once at startup. */
  var storage: StoredText? = null

  /** By the group's id, as `DoNotAskConfigurableUi` lists them. */
  var groups: List<DoNotAskGroup> = emptyList()
    @Synchronized get
    private set

  /** [text] is what [storage] had. A damaged one turns nothing off: better one too many shows. */
  @Synchronized
  fun loadState(text: String?) {
    groups =
      text
        ?.let { runCatching { Json.decodeFromString<List<DoNotAskGroup>>(it) }.getOrNull() }
        .orEmpty()
  }

  @Synchronized
  fun markDoNotAsk(group: DoNotAskGroup) {
    if (groups.none { it.id == group.id && it.project == group.project }) replace(groups + group)
  }

  /** The user turned [cleared] on again. */
  @Synchronized fun clearDoNotAsk(cleared: Set<DoNotAskGroup>) = replace(groups - cleared)

  @Synchronized
  fun isDoNotAsk(id: String, project: HostProject?): Boolean = groups.any {
    it.id == id && (it.project == null || it.project == project)
  }

  private fun replace(all: List<DoNotAskGroup>) {
    groups = all.sortedBy { it.id }
    storage?.write(Json.encodeToString(groups))
  }
}
