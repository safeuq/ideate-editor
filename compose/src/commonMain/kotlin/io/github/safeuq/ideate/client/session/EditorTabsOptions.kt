package io.github.safeuq.ideate.client.session

import kotlinx.serialization.Serializable

/** `UISettingsState.editorTabLimit`. */
internal const val DEFAULT_TAB_LIMIT = 30

/** `intTextField(1..max(10, ide.max.editor.tabs))` of the page. */
internal val TAB_LIMITS = 1..100

/** The tab that is selected when the selected one closes. */
enum class TabAfterClosing {
  LEFT,
  RIGHT,
  LAST_USED,
}

enum class CloseButtonPosition {
  LEFT,
  RIGHT,
  NONE,
}

/** Where the tabs are, with IntelliJ's [number] (`SwingConstants`, `UISettings.TABS_NONE`). */
enum class TabPlacement(internal val number: Int) {
  TOP(1),
  BOTTOM(3),
  /** No tabs: the main toolbar names the file, with the other ones behind it. */
  NONE(0);

  companion object {
    /** IntelliJ's left and right, which Ideate doesn't have, are the top too. */
    internal fun of(number: String?): TabPlacement =
      entries.find { it.number.toString() == number } ?: TOP
  }
}

/**
 * Settings | Editor | General | Editor Tabs, with IntelliJ's defaults (`UISettingsState`). Each
 * option is the user's choice in Ideate, until then the value in the client's `ui.lnf.xml`, else
 * the default (docs/deviations.md D118).
 */
@Serializable
data class EditorTabsOptions(
  val showsFileIcon: Boolean = true,
  val showsExtension: Boolean = true,
  val showsDirectory: Boolean = true,
  val showsTooltip: Boolean = true,
  val closeButton: CloseButtonPosition = CloseButtonPosition.RIGHT,
  val sortsAlphabetically: Boolean = false,
  /** Dragging a tab leaves [sortsAlphabetically] on; it isn't on the page, as in IntelliJ. */
  val alwaysSorts: Boolean = false,
  val opensAtTheEnd: Boolean = false,
  val opensPreviews: Boolean = false,
  val limit: Int = DEFAULT_TAB_LIMIT,
  val afterClosing: TabAfterClosing = TabAfterClosing.LEFT,
  /** The pinned tabs in a row of their own above the others. */
  val separatesPinned: Boolean = false,
  /** Tabs that don't fit are squeezed into the row; off, the row scrolls. */
  val squeezes: Boolean = false,
  val placement: TabPlacement = TabPlacement.TOP,
) {
  /** By the names Ideate keeps them under; the two that IntelliJ has as a pair are one here. */
  private fun values(): Map<String, String> =
    mapOf(
      FILE_ICON to showsFileIcon.toString(),
      EXTENSION to showsExtension.toString(),
      DIRECTORY to showsDirectory.toString(),
      TOOLTIPS to showsTooltip.toString(),
      CLOSE_BUTTON to closeButton.name,
      SORT to sortsAlphabetically.toString(),
      ALWAYS_SORT to alwaysSorts.toString(),
      AT_THE_END to opensAtTheEnd.toString(),
      PREVIEW_TAB to opensPreviews.toString(),
      LIMIT to limit.toString(),
      AFTER_CLOSING to afterClosing.name,
      SEPARATE_PINNED to separatesPinned.toString(),
      SCROLLS_TABS to (!squeezes).toString(),
      TAB_PLACEMENT to placement.number.toString(),
    )

  /**
   * What the user changed since [before]: only that is kept, the rest follows the file. So a file's
   * tabs at the left, shown at the top here, stay what they are for IntelliJ.
   */
  fun changedSince(before: EditorTabsOptions): Map<String, String> =
    values().filter { (name, value) -> before.values()[name] != value }

  /** `EditorTabsConfigurable.resetAlwaysKeepSorted`. */
  fun withSorting(on: Boolean): EditorTabsOptions =
    copy(sortsAlphabetically = on, alwaysSorts = alwaysSorts && on)

  companion object {
    private const val FILE_ICON = "SHOW_FILE_ICONS_IN_TABS"
    private const val EXTENSION = "editorTabs.extension"
    private const val DIRECTORY = "SHOW_DIRECTORY_FOR_NON_UNIQUE_FILENAMES"
    private const val TOOLTIPS = "SHOW_TABS_TOOLTIPS"
    private const val CLOSE_BUTTON = "editorTabs.closeButton"
    private const val SORT = "SORT_TABS_ALPHABETICALLY"
    private const val ALWAYS_SORT = "KEEP_TABS_ALPHABETICALLY_SORTED"
    private const val AT_THE_END = "OPEN_TABS_AT_THE_END"
    private const val LIMIT = "EDITOR_TAB_LIMIT"
    private const val AFTER_CLOSING = "editorTabs.afterClosing"

    /** From Ideate's [chosen] values and the options [inFile] of the `UISettings` component. */
    fun of(chosen: Map<String, String>, inFile: Map<String, String>): EditorTabsOptions {
      val defaults = EditorTabsOptions()
      fun flag(name: String, default: Boolean) =
        (chosen[name] ?: inFile[name])?.toBooleanStrictOrNull() ?: default
      return EditorTabsOptions(
        flag(FILE_ICON, defaults.showsFileIcon),
        chosen[EXTENSION]?.toBooleanStrictOrNull()
          ?: (inFile["HIDE_KNOWN_EXTENSION_IN_TABS"] != "true"),
        flag(DIRECTORY, defaults.showsDirectory),
        flag(TOOLTIPS, defaults.showsTooltip),
        CloseButtonPosition.entries.find { it.name == chosen[CLOSE_BUTTON] }
          ?: when {
            inFile["SHOW_CLOSE_BUTTON"] == "false" -> CloseButtonPosition.NONE
            inFile["CLOSE_TAB_BUTTON_ON_THE_RIGHT"] == "false" -> CloseButtonPosition.LEFT
            else -> defaults.closeButton
          },
        flag(SORT, defaults.sortsAlphabetically),
        flag(ALWAYS_SORT, defaults.alwaysSorts),
        flag(AT_THE_END, defaults.opensAtTheEnd),
        flag(PREVIEW_TAB, defaults.opensPreviews),
        (chosen[LIMIT] ?: inFile[LIMIT])?.toIntOrNull()?.coerceAtLeast(1) ?: defaults.limit,
        TabAfterClosing.entries.find { it.name == chosen[AFTER_CLOSING] }
          ?: when {
            inFile["ACTIVATE_MRU_EDITOR_ON_CLOSE"] == "true" -> TabAfterClosing.LAST_USED
            inFile["ACTIVATE_RIGHT_EDITOR_ON_CLOSE"] == "true" -> TabAfterClosing.RIGHT
            else -> defaults.afterClosing
          },
        flag(SEPARATE_PINNED, defaults.separatesPinned),
        !flag(SCROLLS_TABS, !defaults.squeezes),
        TabPlacement.of(chosen[TAB_PLACEMENT] ?: inFile[TAB_PLACEMENT]),
      )
    }
  }
}
