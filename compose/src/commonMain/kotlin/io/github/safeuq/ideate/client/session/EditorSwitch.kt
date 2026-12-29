package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.theme.editorShown

/**
 * The switches of View | Active Editor that change one editor only
 * (`EditorToggleDecorationAction`). An editor follows the settings ([EditorShown]) until the user
 * switches it; nothing is saved.
 */
enum class EditorSwitch(
  val actionId: String,
  private val isOn: (EditorShown) -> Boolean,
  private val turned: EditorShown.(on: Boolean) -> EditorShown,
) {
  WHITESPACES(
    "EditorToggleShowWhitespaces",
    { it.whitespaces.shown },
    { copy(whitespaces = whitespaces.copy(shown = it)) },
  ),
  LINE_NUMBERS("EditorToggleShowLineNumbers", { it.lineNumbers }, { copy(lineNumbers = it) }),
  GUTTER_ICONS("EditorToggleShowGutterIcons", { it.gutterIcons }, { copy(gutterIcons = it) }),
  INDENT_GUIDES("EditorToggleShowIndentLines", { it.indentGuides }, { copy(indentGuides = it) });

  /** Whether it is on in an editor with these [choices]. */
  fun isOn(choices: Map<EditorSwitch, Boolean>): Boolean = choices[this] ?: isOn(editorShown)

  /** What editors show with it [on] in all of them. */
  fun everywhere(on: Boolean): EditorShown = editorShown.turned(on)

  /** Whether it is on in the shown editor; false without one. */
  fun isOn(state: SessionState): Boolean = state.shownTextFile?.let { isOn(it.switches) } == true

  companion object {
    fun of(actionId: String?): EditorSwitch? = entries.firstOrNull { it.actionId == actionId }

    /** What an editor with these [choices] shows. */
    fun shown(choices: Map<EditorSwitch, Boolean>): EditorShown =
      choices.entries.fold(editorShown) { shown, (switch, on) -> switch.turned(shown, on) }
  }
}
