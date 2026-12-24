package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The size of Recent Files and of a Switcher that stays open, in dp, under IntelliJ's
 * `dimensionServiceKey`. Saved as `switcher-popup.json`, e.g.
 * `{"SwitcherDM":{"width":600,"height":539}}`.
 */
object SwitcherPopupState {
  /** Where the state goes after each change. Set once at startup. */
  var storage: StoredText? = null

  @Serializable data class Size(val width: Int, val height: Int)

  @Serializable
  private data class State(
    @SerialName("SwitcherDM") val size: Size? = null,
    @SerialName("recent.locations.popup") val locations: Size? = null,
  )

  private val json = Json { ignoreUnknownKeys = true }

  /** Null until the popup was resized once. */
  var size by mutableStateOf<Size?>(null)
    private set

  /** The same of Recent Locations. */
  var locationsSize by mutableStateOf<Size?>(null)
    private set

  fun resized(changed: Size) {
    size = changed
    save()
  }

  fun locationsResized(changed: Size) {
    locationsSize = changed
    save()
  }

  private fun save() {
    storage?.write(json.encodeToString(State.serializer(), State(size, locationsSize)))
  }

  // A file that can't be read only costs the size.
  fun loadState(text: String?) {
    val state = text?.let { runCatching { json.decodeFromString<State>(it) }.getOrNull() }
    size = state?.size
    locationsSize = state?.locations
  }
}
