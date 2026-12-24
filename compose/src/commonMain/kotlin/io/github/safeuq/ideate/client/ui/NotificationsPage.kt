package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.DoNotAskGroup

/**
 * Settings | Appearance & Behavior | Notifications: the list of `DoNotAskConfigurableUi`, the
 * groups turned off with "Don't Show Again". Removing one turns it on again. The rest of IntelliJ's
 * page is issue 750. [groups] are those left, saved by OK or Apply.
 */
@Composable
internal fun NotificationsPage(groups: List<DoNotAskGroup>, onRemove: (DoNotAskGroup) -> Unit) {
  var selected by remember { mutableStateOf<DoNotAskGroup?>(null) }
  AddEditDeleteListPanel(
    IdeateBundle.message("notifications.configurable.do.not.ask.title"),
    IdeateBundle.message("notifications.configurable.do.not.ask.empty"),
    groups,
    ::doNotAskText,
    selected,
    { selected = it },
    onRemove,
  )
}

/**
 * E.g. "Compiler", or "Compiler (alpha, me@build.example)" for one project. IntelliJ writes "This
 * Project", but Ideate's list has those of every project.
 */
internal fun doNotAskText(group: DoNotAskGroup): String {
  val project = group.project ?: return group.title
  val host = project.address.substringAfter(':')
  return "${group.title} (${project.path.trimEnd('/').substringAfterLast('/')}, $host)"
}
