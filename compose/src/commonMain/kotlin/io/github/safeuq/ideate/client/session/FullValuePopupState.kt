package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the popup with a value's whole text keeps: its size in dp
 * (`DebuggerUIUtil.FULL_VALUE_POPUP_DIMENSION_KEY`) and the tab chosen last for each set of tabs
 * (`VisualizedTextPanel.SELECTED_TAB_KEY_PREFIX`). Saved as `full-value-popup.json` after each
 * change, e.g. `{"XDebugger.FullValuePopup":{"width":700,"height":500},"tabs":{"JSON#RAW":"RAW"}}`.
 */
object FullValuePopupState {
  /** Where the state goes after each change. Set once at startup. */
  var storage: StoredText? = null

  @Serializable data class Size(val width: Int, val height: Int)

  @Serializable
  private data class State(
    @SerialName("XDebugger.FullValuePopup") val size: Size? = null,
    val tabs: Map<String, String> = emptyMap(),
  )

  private var state by mutableStateOf(State())
  private val json = Json { ignoreUnknownKeys = true }

  /** Null until the popup was resized once. */
  val size: Size?
    get() = state.size

  fun resized(size: Size) = change(state.copy(size = size))

  /** The one of [tabs] to show: the first until the user chose another one. */
  fun selected(tabs: List<VisualizedText>): VisualizedText =
    tabs.find { it.kind.name == state.tabs[key(tabs)] } ?: tabs.first()

  fun select(tabs: List<VisualizedText>, tab: VisualizedText) =
    change(state.copy(tabs = state.tabs + (key(tabs) to tab.kind.name)))

  private fun key(tabs: List<VisualizedText>) = tabs.map { it.kind.name }.sorted().joinToString("#")

  private fun change(changed: State) {
    state = changed
    storage?.write(json.encodeToString(State.serializer(), changed))
  }

  // A file that can't be read only costs the size and the tabs.
  fun loadState(text: String?) {
    state = text?.let { runCatching { json.decodeFromString<State>(it) }.getOrNull() } ?: State()
  }
}
