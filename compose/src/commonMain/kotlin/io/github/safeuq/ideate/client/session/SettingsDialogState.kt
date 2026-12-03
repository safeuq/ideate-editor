package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What IntelliJ's SettingsEditor keeps in `PropertiesComponent` across Settings windows, under the
 * same keys: the last selected page (`settings.editor.selected.configurable`, SettingsEditor.java
 * line 97, saved on every selection, line 229) and the tree's share of the width
 * (`settings.editor.splitter.proportion`, line 98, saved when the window closes, line 564). Saved
 * as `settings-dialog.json` after each change, e.g.
 * `{"settings.editor.selected.configurable":"preferences.general","settings.editor.splitter.proportion":0.2}`.
 */
object SettingsDialogState {
  /** Where [getState] goes after each change. Set once at startup. */
  var storage: StoredText? = null

  /** `SPLITTER_PROPORTION_DEFAULT_VALUE`, SettingsEditor.java line 99. */
  const val DEFAULT_PROPORTION = 0.2f

  @Serializable
  private data class State(
    @SerialName("settings.editor.selected.configurable") val selectedConfigurable: String? = null,
    @SerialName("settings.editor.splitter.proportion") val splitterProportion: Float? = null,
  )

  private var state = State()
  private val json = Json { ignoreUnknownKeys = true }

  val selectedConfigurable: String?
    @Synchronized get() = state.selectedConfigurable

  @Synchronized
  fun selectedConfigurable(id: String) {
    state = state.copy(selectedConfigurable = id)
    storage?.write(getState())
  }

  val splitterProportion: Float
    @Synchronized get() = state.splitterProportion ?: DEFAULT_PROPORTION

  @Synchronized
  fun splitterProportion(proportion: Float) {
    state = state.copy(splitterProportion = proportion)
    storage?.write(getState())
  }

  @Synchronized
  fun loadState(text: String?) {
    state = text?.let { runCatching { json.decodeFromString<State>(it) }.getOrNull() } ?: State()
  }

  @Synchronized fun getState(): String = json.encodeToString(State.serializer(), state)
}
