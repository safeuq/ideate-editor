package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.connect.StoredText

/**
 * IntelliJ's `AbbreviationManagerImpl`: short texts that find an action in Search Everywhere, e.g.
 * `rc` for Reformat Code. Not part of a keymap: a change is saved at once (`abbrevs.xml`), without
 * the Settings window's Apply. The platform registers some itself, all for internal actions, which
 * Ideate doesn't have.
 */
object AbbreviationManager {
  /** Where [getState] goes after each change. Set once at startup. */
  var storage: StoredText? = null

  /** Every action's abbreviations in the order they were added; no action with an empty set. */
  private var byAction: Map<String, Set<String>> by mutableStateOf(emptyMap())

  fun abbreviationsOf(actionId: String): Set<String> = byAction[actionId].orEmpty()

  /** `findActions`: the actions with exactly this abbreviation, upper and lower case as typed. */
  fun findActions(abbreviation: String): Set<String> =
    byAction.filterValues { abbreviation in it }.keys

  fun register(abbreviation: String, actionId: String) =
    change(actionId, abbreviationsOf(actionId) + abbreviation)

  fun remove(abbreviation: String, actionId: String) =
    change(actionId, abbreviationsOf(actionId) - abbreviation)

  private fun change(actionId: String, abbreviations: Set<String>) {
    byAction =
      if (abbreviations.isEmpty()) byAction - actionId else byAction + (actionId to abbreviations)
    storage?.write(getState())
  }

  fun loadState(xml: String?) {
    byAction =
      ACTION.findAll(xml.orEmpty()).associate { action ->
        KeymapXml.unescape(action.groupValues[1]) to
          ABBREVIATION.findAll(action.groupValues[2]).mapTo(LinkedHashSet()) {
            KeymapXml.unescape(it.groupValues[1])
          }
      }
  }

  fun getState(): String = buildString {
    append("<application>\n  <component name=\"AbbreviationManager\">\n    <abbreviations>\n")
    for ((actionId, abbreviations) in byAction) {
      append("      <action id=\"").append(KeymapXml.escape(actionId)).append("\">\n")
      for (abbreviation in abbreviations) {
        append("        <abbreviation name=\"")
          .append(KeymapXml.escape(abbreviation))
          .append("\" />\n")
      }
      append("      </action>\n")
    }
    append("    </abbreviations>\n  </component>\n</application>\n")
  }

  private val ACTION = Regex("""<action id="([^"]*)">(.*?)</action>""", RegexOption.DOT_MATCHES_ALL)
  private val ABBREVIATION = Regex("""<abbreviation name="([^"]*)" />""")
}
