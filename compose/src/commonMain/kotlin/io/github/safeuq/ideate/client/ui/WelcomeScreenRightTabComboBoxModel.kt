package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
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

  /**
   * `KeymapModel`: [KeymapManager.popupKeymaps]; choosing one makes it active. The two IntelliJ
   * keymaps get the client's names, the rest their presentable names.
   */
  class KeymapModel : WelcomeScreenRightTabComboBoxModel<Keymap>() {
    override val items: List<Keymap>
      get() = KeymapManager.popupKeymaps()

    override var currentItem: Keymap
      get() = KeymapManager.activeKeymap
      set(value) = KeymapManager.setActiveKeymap(value)

    override fun Keymap.toName(): String =
      when (name) {
        Keymap.MAC_OS_X_10_5_PLUS_KEYMAP -> IdeateBundle.message("welcome.keymap.intellij.macos")
        Keymap.DEFAULT_IDEA_KEYMAP -> IdeateBundle.message("welcome.keymap.intellij.windows")
        else -> presentableName()
      }

    companion object {
      /** `AllIcons.General.Keyboard`. */
      const val ICON = "expui/general/keyboard.svg"
    }
  }
}
