package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What `FileStructurePopup` keeps, under the same keys: its size in dp (`dimensionServiceKey`) and
 * "Narrow down on typing". Saved as `file-structure-popup.json` after each change, e.g.
 * `{"StructurePopup":{"width":600,"height":539},"FileStructurePopup.narrowDown":false}`.
 */
object FileStructurePopupState {
  /** Where the state goes after each change. Set once at startup. */
  var storage: StoredText? = null

  @Serializable data class Size(val width: Int, val height: Int)

  @Serializable
  private data class State(
    @SerialName("StructurePopup") val size: Size? = null,
    @SerialName("FileStructurePopup.narrowDown") val isNarrowDown: Boolean = true,
  )

  private var state by mutableStateOf(State())
  private val json = Json { ignoreUnknownKeys = true }

  /** Null until the popup was resized once. */
  val size: Size?
    get() = state.size

  val isNarrowDown: Boolean
    get() = state.isNarrowDown

  fun resized(size: Size) = change(state.copy(size = size))

  fun setNarrowDown(isNarrowDown: Boolean) = change(state.copy(isNarrowDown = isNarrowDown))

  private fun change(changed: State) {
    state = changed
    storage?.write(json.encodeToString(State.serializer(), changed))
  }

  // A file that can't be read only costs the size and the choice.
  fun loadState(text: String?) {
    state = text?.let { runCatching { json.decodeFromString<State>(it) }.getOrNull() } ?: State()
  }
}
