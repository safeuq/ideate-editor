package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What JetBrains Client keeps about the connection widget's popup, for the whole app and under the
 * same keys: whether it is pinned (`PopupSettingsKt.isDetached`) and its size in dp
 * (`setDimensionServiceKey`). JetBrains Client stores the popup's place too, but always opens it
 * under the widget, so the place isn't kept here. Saved as `connection-popup.json` after each
 * change, e.g.
 * `{"gtw_bcc_isDetached":true,"BackendControlCenterPopup":{"width":640,"height":500}}`.
 */
object ConnectionPopupState {
  /** Where [getState] goes after each change. Set once at startup. */
  var storage: StoredText? = null

  @Serializable data class Size(val width: Int, val height: Int)

  @Serializable
  private data class State(
    @SerialName("gtw_bcc_isDetached") val isDetached: Boolean = false,
    @SerialName("BackendControlCenterPopup") val size: Size? = null,
  )

  private var state by mutableStateOf(State())
  private val json = Json { ignoreUnknownKeys = true }

  val isDetached: Boolean
    get() = state.isDetached

  /** Null until the popup was resized once. */
  val size: Size?
    get() = state.size

  fun toggleDetached() = change(state.copy(isDetached = !state.isDetached))

  fun resized(size: Size) = change(state.copy(size = size))

  private fun change(changed: State) {
    state = changed
    storage?.write(getState())
  }

  // A file that can't be read only costs the size and the pin.
  fun loadState(text: String?) {
    state = text?.let { runCatching { json.decodeFromString<State>(it) }.getOrNull() } ?: State()
  }

  fun getState(): String = json.encodeToString(State.serializer(), state)
}
