package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.QuickChangeLookAndFeel
import io.github.safeuq.ideate.client.ui.theme.UiTheme

/**
 * IntelliJ's `WelcomeScreenRightTabComboBoxModel`: the items of one welcome footer combo, the
 * current one, and the name each shows, e.g. Theme ▾'s "Islands Dark".
 */
internal abstract class WelcomeScreenRightTabComboBoxModel<T> {
  abstract val items: List<T>

  abstract var currentItem: T

  abstract fun T.toName(): String

  fun itemNames(): List<String> = items.map { it.toName() }

  fun currentItemIndex(): Int = items.indexOf(currentItem)

  /** Makes item [index] current, only when its name is still [itemName] (the list may change). */
  fun setByIndex(index: Int, itemName: String) {
    val item = items[index]
    if (item.toName() == itemName) currentItem = item
  }

  /** `ThemeModel`: [LafManager]'s themes; choosing one switches to it as Settings does. */
  class ThemeModel : WelcomeScreenRightTabComboBoxModel<UiTheme>() {
    override val items: List<UiTheme>
      get() = LafManager.themes

    override var currentItem: UiTheme
      get() = LafManager.currentTheme
      set(value) {
        if (value != LafManager.currentTheme) QuickChangeLookAndFeel.switchLafAndUpdateUI(value)
      }

    override fun UiTheme.toName(): String = name

    companion object {
      /**
       * `AllIcons.MeetNewUi.LightTheme` while the theme is bright (`JBColor.isBright()`), else
       * `DarkTheme`.
       */
      fun getIcon(theme: UiTheme = LafManager.currentTheme): String =
        if (theme.isDark) "expui/meetNewUi/darkTheme.svg" else "expui/meetNewUi/lightTheme.svg"
    }
  }
}
