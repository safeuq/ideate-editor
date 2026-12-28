package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What JetBrains Client keeps of Search Everywhere on its own side, for the whole app:
 * - [disabledProviders]: the All tab's unticked providers, `SearchEverywhereConfiguration`
 *   (`filteredOutFileTypeNames`, the client's cache file), e.g. `["TextSearchContributor"]`.
 * - [recentFileMasks]: the Text tab's used masks, oldest first, `FindSettings.recentFileMasks` (the
 *   client's `find.xml`), e.g. `["*.css", …, "*.java", "*.kt"]`. Null until the first one is kept;
 *   `LangFindSettingsImpl.noStateLoaded` fills it with the language masks then.
 * - [pinFindInPath]: Find in Files' popup stays open (`UISettings.pinFindInPath`).
 * - [findOptions]: how a project's first Find in Files starts (`FindSettings`, the client's
 *   `find.xml`).
 *
 * Saved as `search-everywhere.json` after each change.
 */
object SearchSettings {
  /** Where [getState] goes after each change. Set once at startup. */
  var storage: StoredText? = null

  @Serializable
  private data class State(
    val disabledProviders: List<String> = emptyList(),
    val recentFileMasks: List<String>? = null,
    val pinFindInPath: Boolean = false,
    val findOptions: FindOptions = FindOptions(),
  )

  /**
   * What `FindUIHelper.updateFindSettings` keeps for the whole app and
   * `FindSettingsBase.initModelBySetings` gives a project's first search. The filter isn't among
   * them: IntelliJ always saves Anywhere.
   */
  @Serializable
  data class FindOptions(
    val matchCase: Boolean = false,
    val words: Boolean = false,
    val regex: Boolean = false,
    /** There is a file mask; its text is the last of [recentFileMasks]. */
    val masked: Boolean = false,
    /** Open results in new tab (`FindSettings.isShowResultsInSeparateView`). */
    val newTab: Boolean = false,
  )

  private var state by mutableStateOf(State())
  private val json = Json { ignoreUnknownKeys = true }

  val disabledProviders: List<String>
    @Synchronized get() = state.disabledProviders

  @Synchronized
  fun disabledProviders(ids: List<String>) {
    state = state.copy(disabledProviders = ids)
    storage?.write(getState())
  }

  val pinFindInPath: Boolean
    @Synchronized get() = state.pinFindInPath

  @Synchronized
  fun togglePinFindInPath() {
    state = state.copy(pinFindInPath = !state.pinFindInPath)
    storage?.write(getState())
  }

  val findOptions: FindOptions
    @Synchronized get() = state.findOptions

  @Synchronized
  fun findOptions(options: FindOptions) {
    if (options == state.findOptions) return
    state = state.copy(findOptions = options)
    storage?.write(getState())
  }

  val recentFileMasks: List<String>?
    @Synchronized get() = state.recentFileMasks

  /**
   * `FindSettings.setFileMask` (`addRecentStringToList`): [mask] moves to the end, the oldest go
   * past [MAX_RECENT]. The first time, the list starts as [defaults] would show it (the language
   * masks, the first one shown last added).
   */
  @Synchronized
  fun addRecentFileMask(mask: String, defaults: List<String>) {
    val masks = (state.recentFileMasks ?: defaults.reversed()).toMutableList()
    masks.remove(mask)
    masks.add(mask)
    while (masks.size > MAX_RECENT) masks.removeAt(0)
    state = state.copy(recentFileMasks = masks)
    storage?.write(getState())
  }

  /** `FindInProjectSettingsBase.MAX_RECENT_SIZE`. */
  private const val MAX_RECENT = 300

  @Synchronized
  fun loadState(text: String?) {
    state = text?.let { runCatching { json.decodeFromString<State>(it) }.getOrNull() } ?: State()
  }

  @Synchronized fun getState(): String = json.encodeToString(State.serializer(), state)
}
