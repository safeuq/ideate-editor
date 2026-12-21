package io.github.safeuq.ideate.client.session.terminal

import io.github.safeuq.ideate.client.IdeateBundle

/**
 * The text of a terminal tab (IntelliJ's `TerminalTitle.buildTitle`): the name the user gave it,
 * else the title the running program set (`vim build.gradle.kts`), else the default the backend
 * sent, else "Local". A program's title is cut in the middle to [MAX_APPLICATION_TITLE] characters.
 *
 * | userDefined | application            | default  | tab                    |
 * |-------------|------------------------|----------|------------------------|
 * | null        | null                   | null     | `Local`                |
 * | null        | null                   | `Remote` | `Remote`               |
 * | null        | `vim build.gradle.kts` | `Remote` | `vim build.gradle.kts` |
 * | `Server`    | `vim …`                | `Remote` | `Server`               |
 */
internal fun terminalTabTitle(userDefined: String?, application: String?, default: String?) =
  userDefined
    ?: application?.let(::trimMiddle)
    ?: default
    ?: IdeateBundle.message("terminal.tab.local")

private const val MAX_APPLICATION_TITLE = 30

/**
 * `TerminalTitle.shortenApplicationTitle`'s `StringUtil.trimMiddle(title, 30)`: the end keeps
 * `30 >> 1` = 15 characters, the start the 14 left after `…`
 * (`StringUtil.shortenTextWithEllipsis`).
 */
private fun trimMiddle(title: String): String {
  if (title.length <= MAX_APPLICATION_TITLE) return title
  val keep = MAX_APPLICATION_TITLE - 1
  return title.take(keep / 2) + "…" + title.takeLast(keep - keep / 2)
}

/**
 * `TerminalTitleUtils.createDefaultTabName`'s `UniqueNameGenerator.generateUniqueName(name, "", "",
 * " (", ")", …)`: [name] when no tab has it, else the first of `name (2)`, `name (3)`, … that no
 * tab in [taken] has. With `Remote` and `Remote (2)` open, the next is `Remote (3)`.
 */
internal fun uniqueTabName(name: String, taken: Collection<String>): String =
  if (name !in taken) name
  else generateSequence(2) { it + 1 }.map { "$name ($it)" }.first { it !in taken }
