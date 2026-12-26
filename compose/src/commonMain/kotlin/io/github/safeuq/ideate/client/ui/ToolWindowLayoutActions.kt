package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.LayoutsMenu
import io.github.safeuq.ideate.client.session.SavedLayout
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager.FACTORY_DEFAULT_LAYOUT_NAME
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager.MAX_NAME_LENGTH
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.InputDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind

/** Runs the actions of [LayoutsMenu], each as its class in IntelliJ's `ide/actions`. */
internal class ToolWindowLayoutActions {
  /** Puts the active layout on screen; set by the screen. */
  var show: () -> Unit = {}

  /** The layout on screen; null while the project's own isn't there yet. */
  var current: () -> SavedLayout? = { null }

  var dialog by mutableStateOf<LayoutDialog?>(null)

  /** False for another action, and for one that is disabled now. */
  fun perform(actionId: String): Boolean {
    val manager = ToolWindowDefaultLayoutManager
    when {
      actionId == LayoutsMenu.RESTORE_FACTORY_DEFAULT -> apply(FACTORY_DEFAULT_LAYOUT_NAME)
      actionId == LayoutsMenu.RESTORE -> show()
      actionId == LayoutsMenu.STORE -> {
        val name = manager.state.activeLayoutName
        return name != FACTORY_DEFAULT_LAYOUT_NAME && store(name)
      }
      actionId == LayoutsMenu.STORE_NEW -> {
        if (current() == null) return false
        dialog = LayoutDialog.New
      }
      actionId.startsWith(LayoutsMenu.APPLY) -> apply(actionId.removePrefix(LayoutsMenu.APPLY))
      actionId.startsWith(LayoutsMenu.RENAME) ->
        dialog = LayoutDialog.Rename(actionId.removePrefix(LayoutsMenu.RENAME))
      actionId.startsWith(LayoutsMenu.DELETE) ->
        dialog = LayoutDialog.Delete(actionId.removePrefix(LayoutsMenu.DELETE))
      else -> return false
    }
    return true
  }

  private fun apply(name: String) {
    ToolWindowDefaultLayoutManager.activate(name)
    show()
  }

  /** `StoreNamedLayoutAction`. */
  fun store(name: String): Boolean {
    val layout = current() ?: return false
    ToolWindowDefaultLayoutManager.setLayout(
      name,
      ToolWindowDefaultLayoutManager.descriptorOf(layout),
    )
    return true
  }
}

internal sealed interface LayoutDialog {
  data object New : LayoutDialog

  data class Rename(val name: String) : LayoutDialog

  data class Delete(val name: String) : LayoutDialog
}

@Composable
internal fun ToolWindowLayoutDialogs(actions: ToolWindowLayoutActions) {
  val close = { actions.dialog = null }
  when (val dialog = actions.dialog) {
    null -> Unit
    LayoutDialog.New ->
      LayoutNameInputDialog(
        IdeateBundle.message("dialog.new.window.layout.title"),
        IdeateBundle.message("dialog.new.window.layout.prompt"),
        IdeateBundle.message("button.save"),
        "",
        close,
      ) {
        actions.store(it)
      }
    is LayoutDialog.Rename ->
      LayoutNameInputDialog(
        IdeateBundle.message("dialog.rename.window.layout.title"),
        IdeateBundle.message("dialog.rename.window.layout.prompt"),
        IdeateBundle.message("button.rename"),
        dialog.name,
        close,
      ) {
        ToolWindowDefaultLayoutManager.renameLayout(dialog.name, it)
      }
    is LayoutDialog.Delete ->
      MessageDialog(
        IdeateBundle.message("title.delete"),
        IdeateBundle.message("dialog.delete.window.layout.prompt", dialog.name),
        MessageKind.QUESTION,
        listOf(
          DialogAction(IdeateBundle.message("button.delete")) {
            close()
            ToolWindowDefaultLayoutManager.deleteLayout(dialog.name)
          },
          DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true, onClick = close),
        ),
        onCancel = close,
      )
  }
}

/** `LayoutNameInputDialog` with its `LayoutNameValidator`. */
@Composable
private fun LayoutNameInputDialog(
  title: String,
  message: String,
  okText: String,
  initial: String,
  close: () -> Unit,
  onEntered: (String) -> Unit,
) =
  InputDialog(
    title,
    message,
    onCancel = close,
    initial = initial,
    okText = okText,
    problem = { name ->
      if (name.length <= MAX_NAME_LENGTH) null
      else IdeateBundle.message("dialog.layout.name.too.long", MAX_NAME_LENGTH)
    },
    refused = { name ->
      if (name !in ToolWindowDefaultLayoutManager.layoutNames) null
      else IdeateBundle.message("dialog.layout.already.exists")
    },
  ) {
    close()
    onEntered(it)
  }
