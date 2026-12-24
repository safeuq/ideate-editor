package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ui.IconJar
import java.nio.file.Path

/** IntelliJ's `RecentProjectIconHelper`: a project's own icon, from its `.idea` folder. */
internal object RecentProjectIconHelper {
  /**
   * `getCustomIconFileInfo`: the icon files of [project] as [IconJar] paths, in the order to try
   * them. IntelliJ takes the first that exists; with all of them a broken one gives way to the
   * next. Blocking.
   */
  fun getCustomIcons(project: Path, isDark: Boolean): List<String> {
    val lookup =
      if (isDark) listOf("icon_dark.svg", "icon_dark.png", "icon.svg", "icon.png")
      else listOf("icon.svg", "icon.png")
    return lookup.mapNotNull { name ->
      readSmallFile(project.resolve(".idea").resolve(name))?.let {
        IconJar.rememberProjectIcon(it, isSvg = name.endsWith(".svg"))
      }
    }
  }
}
