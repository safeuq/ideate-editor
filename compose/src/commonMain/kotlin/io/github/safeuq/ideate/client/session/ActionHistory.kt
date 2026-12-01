package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText

/**
 * IntelliJ's `ActionHistoryManager` (lang-impl searcheverywhere/footer/SEHistoryManager.kt): the
 * ids of actions run from Search Everywhere, oldest first, saved as `action-history.xml`. The
 * Actions tab shows them for an empty query
 * (`ActionSearchEverywhereContributor.processRecentActions`).
 */
object ActionHistory {
  /** Registry `search.everywhere.recents.limit`. */
  internal const val LIMIT = 25

  /** Where [getState] goes after each change. Set once at startup. */
  var storage: StoredText? = null

  private val ids = LinkedHashSet<String>()

  @Synchronized fun ids(): List<String> = ids.toList()

  /**
   * `saveRecentAction`: a `RecentSet.add` (moved to the end) while fewer than [LIMIT] are kept; at
   * the limit IntelliJ adds and moves nothing, and so does this.
   */
  @Synchronized
  fun save(actionId: String) {
    if (ids.size >= LIMIT) return
    ids.remove(actionId)
    ids.add(actionId)
    storage?.write(getState())
  }

  @Synchronized
  fun loadState(xml: String?) {
    ids.clear()
    xml?.let { ID.findAll(it).forEach { match -> ids.add(unescape(match.groupValues[1])) } }
  }

  // ponytail: Ideate's own file in the shape `XCollection.Style.v2` writes; not read by IntelliJ.
  @Synchronized
  fun getState(): String = buildString {
    append("<application>\n  <component name=\"ActionHistoryManager\">\n    <ids>\n")
    ids.forEach { append("      <option value=\"").append(escape(it)).append("\" />\n") }
    append("    </ids>\n  </component>\n</application>\n")
  }

  private val ID = Regex("""<option value="([^"]*)" />""")

  private fun escape(text: String) =
    text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

  private fun unescape(text: String) =
    text.replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
}
