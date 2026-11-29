package io.github.safeuq.ideate.client.ui.theme

/**
 * IntelliJ's `ThemeListProvider` (`ThemeListProviderImpl`): the themes Theme ▾ and Settings list.
 *
 * With the New UI on, JetBrains Client 263.7307.200 lists, in this order: Islands Dark, Islands
 * Light, Islands Darcula, High Contrast, Dark, Light, Light with Light Header, Darcula, then themes
 * from plugins (which Ideate leaves out). Ideate has the three Islands themes; the five others need
 * IntelliJ's non-Islands layout and join in phase B (docs/plans/welcome-theme-keymap.md).
 */
object ThemeListProvider {
  /** `getShownThemes()`, its groups flattened. */
  fun getShownThemes(): List<UiTheme> = listOf(ISLANDS_DARK, ISLANDS_LIGHT, ISLANDS_DARCULA)
}
