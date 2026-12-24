package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager.FACTORY_DEFAULT_LAYOUT_NAME
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SubMenu

/**
 * IntelliJ's `LayoutsGroup`, Window | Layouts: Default, a submenu for each named layout
 * (`CustomLayoutsActionGroup`) and Save Current Layout as New…. Its actions are the frontend's, so
 * the backend sends none of them; `ToolWindowLayoutActions` runs them.
 */
internal object LayoutsMenu {
  const val ID = "LayoutsGroup"
  const val RESTORE_FACTORY_DEFAULT = "RestoreFactoryDefaultLayout"
  const val RESTORE = "RestoreDefaultLayout"
  const val STORE = "StoreDefaultLayout"
  const val STORE_NEW = "StoreNewLayout"

  /** The entries of a named layout have no id in IntelliJ: these with the name after them. */
  const val APPLY = "ideate.layout.apply:"
  const val RENAME = "ideate.layout.rename:"
  const val DELETE = "ideate.layout.delete:"

  fun menu(enabled: Boolean, run: (actionId: String) -> Unit): SubMenu {
    val active = ToolWindowDefaultLayoutManager.state.activeLayoutName
    fun item(label: String, id: String, enabled: Boolean = true) =
      MenuItem(label, ActionMenus.shortcutText(id), enabled) { run(id) }
    fun named(name: String): SubMenu {
      val first =
        if (name == active)
          listOf(
            item(IdeateBundle.message("action.CustomLayoutActionsGroup.Restore.text"), RESTORE),
            item(IdeateBundle.message("action.CustomLayoutActionsGroup.Save.text"), STORE),
          )
        else
          listOf(
            item(IdeateBundle.message("action.CustomLayoutActionsGroup.Apply.text"), APPLY + name),
          )
      return SubMenu(
        name,
        first +
          listOf(
            item(
              IdeateBundle.message("action.CustomLayoutActionsGroup.Rename.text"),
              RENAME + name,
            ),
            MenuSeparator,
            item(
              IdeateBundle.message("action.CustomLayoutActionsGroup.Delete.text"),
              DELETE + name,
              enabled = name != active,
            ),
          ),
        checked = name == active,
      )
    }
    val default =
      item(
          IdeateBundle.message("action.RestoreFactoryDefaultLayout.text"),
          RESTORE_FACTORY_DEFAULT,
        )
        .copy(checked = active == FACTORY_DEFAULT_LAYOUT_NAME)
    return SubMenu(
      IdeateBundle.message("group.LayoutsGroup.MainMenu.text"),
      listOf(default, MenuSeparator) +
        ToolWindowDefaultLayoutManager.layoutNames.map(::named) +
        listOf(
          MenuSeparator,
          item(IdeateBundle.message("action.StoreNewLayout.text"), STORE_NEW),
        ),
      enabled,
      id = ID,
    )
  }

  /** For Find Action, which has the four with an id. */
  fun clientActions(): List<ClientAction> {
    val group = IdeateBundle.message("group.LayoutsGroup.text")
    return listOf(
      ClientAction(
        RESTORE_FACTORY_DEFAULT,
        IdeateBundle.message("action.RestoreFactoryDefaultLayout.text"),
        null,
        group,
      ),
      ClientAction(RESTORE, IdeateBundle.message("action.RestoreDefaultLayout.text"), null, group),
      ClientAction(
        STORE,
        IdeateBundle.message("action.StoreDefaultLayout.text"),
        null,
        group,
        enabled =
          ToolWindowDefaultLayoutManager.state.activeLayoutName != FACTORY_DEFAULT_LAYOUT_NAME,
      ),
      ClientAction(STORE_NEW, IdeateBundle.message("action.StoreNewLayout.text"), null, group),
    )
  }
}
