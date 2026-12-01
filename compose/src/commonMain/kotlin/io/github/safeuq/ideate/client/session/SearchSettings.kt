package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What JetBrains Client keeps of Search Everywhere on its own side, for the whole app:
 * - [disabledProviders]: the All tab's unticked providers, `SearchEverywhereConfiguration`
 *   (`filteredOutFileTypeNames`, the client's cache file), e.g. `["TextSearchContributor"]`.
 *
 * Saved as `search-everywhere.json` after each change.
 */
object SearchSettings {
  /** Where [getState] goes after each change. Set once at startup. */
  var storage: StoredText? = null

  @Serializable private data class State(val disabledProviders: List<String> = emptyList())

  private var state = State()
  private val json = Json { ignoreUnknownKeys = true }

  val disabledProviders: List<String>
    @Synchronized get() = state.disabledProviders

  @Synchronized
  fun disabledProviders(ids: List<String>) {
    state = state.copy(disabledProviders = ids)
    storage?.write(getState())
  }

  @Synchronized
  fun loadState(text: String?) {
    state = text?.let { runCatching { json.decodeFromString<State>(it) }.getOrNull() } ?: State()
  }

  @Synchronized fun getState(): String = json.encodeToString(State.serializer(), state)
}
