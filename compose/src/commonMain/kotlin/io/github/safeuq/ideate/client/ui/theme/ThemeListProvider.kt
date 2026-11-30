package io.github.safeuq.ideate.client.ui.theme

/**
 * IntelliJ's `ThemeListProvider` (`ThemeListProviderImpl`): the themes Theme ▾ and Settings list.
 *
 * With the New UI on, JetBrains Client 263.7307.200 lists, in this order: Islands Dark, Islands
 * Light, Islands Darcula, High Contrast, Dark, Light, Light with Light Header, Darcula, then themes
 * from plugins (which Ideate leaves out). The five after the Islands ones draw IntelliJ's
 * non-Islands layout ([UiTheme.isIslands]).
 */
object ThemeListProvider {
  /** `getShownThemes()`, its groups flattened. */
  fun getShownThemes(): List<UiTheme> =
    listOf(
      ISLANDS_DARK,
      ISLANDS_LIGHT,
      ISLANDS_DARCULA,
      HIGH_CONTRAST,
      DARK,
      LIGHT,
      LIGHT_WITH_LIGHT_HEADER,
      DARCULA,
    )
}
