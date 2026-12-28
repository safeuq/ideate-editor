package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ui.IconJar

/** IntelliJ's `RecentProjectIconHelper`: a project's own icon, from its `.idea` folder. */
internal object RecentProjectIconHelper {
  /**
   * `getCustomIconFileInfo`: a project's icon files as [IconJar] paths, in the order to try them.
   * IntelliJ takes the first that exists; with all of them a broken one gives way to the next.
   * [read] gives the bytes of a file in `.idea`, e.g. `icon.svg`, or null.
   */
  fun getCustomIcons(isDark: Boolean, read: (name: String) -> ByteArray?): List<String> {
    val lookup =
      if (isDark) listOf("icon_dark.svg", "icon_dark.png", "icon.svg", "icon.png")
      else listOf("icon.svg", "icon.png")
    return lookup.mapNotNull { name ->
      read(name)?.let {
        IconJar.rememberProjectIcon(it, isSvg = name.endsWith(".svg"))
      }
    }
  }
}
