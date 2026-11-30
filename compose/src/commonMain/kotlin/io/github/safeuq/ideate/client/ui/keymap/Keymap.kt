package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.ui.IS_MAC
import java.util.concurrent.CopyOnWriteArrayList

/**
 * One bundled keymap, IntelliJ's `KeymapImpl` (`DefaultKeymapImpl`) with only what Ideate needs:
 * its [name], the name of the keymap it extends ([parentName], the file's `parent="…"`, e.g.
 * "Emacs" → "$default"), and its file under `keymaps/` ([resourcePath]).
 */
class Keymap(val name: String, val parentName: String?, val resourcePath: String) {
  /** `DefaultKeymap.getKeymapPresentableName`, e.g. "Eclipse (Mac OS X)" → "Eclipse (macOS)". */
  fun presentableName(isMac: Boolean = IS_MAC): String =
    when (name) {
      MAC_OS_X_10_5_PLUS_KEYMAP -> "macOS"
      DEFAULT_IDEA_KEYMAP -> "Windows"
      GNOME_KEYMAP -> "GNOME"
      KDE_KEYMAP -> "KDE"
      X_WINDOW_KEYMAP -> "XWin"
      MAC_OS_X_KEYMAP -> "IntelliJ IDEA Classic" + if (isMac) "" else " (macOS)"
      "NetBeans 6.5" -> "NetBeans"
      else -> {
        val shortName = name.removeSuffix(" (Mac OS X)").removeSuffix(" OSX")
        if (shortName == name) name else "$shortName (macOS)"
      }
    }

  /**
   * The bytes JetBrains Client sends as `RemoteControlKeymap.xmlText`: the file, or nothing for
   * `$default`, as `convertKeymapToModel` sends it.
   */
  fun xmlText(): ByteArray =
    if (name == DEFAULT_IDEA_KEYMAP) ByteArray(0)
    else
      checkNotNull(Keymap::class.java.classLoader.getResourceAsStream(resourcePath)) {
          "Missing resource $resourcePath"
        }
        .use { it.readBytes() }

  override fun toString() = name

  companion object {
    const val DEFAULT_IDEA_KEYMAP = "\$default"
    const val MAC_OS_X_KEYMAP = "Mac OS X"
    const val MAC_OS_X_10_5_PLUS_KEYMAP = "Mac OS X 10.5+"
    const val X_WINDOW_KEYMAP = "Default for XWin"
    const val GNOME_KEYMAP = "Default for GNOME"
    const val KDE_KEYMAP = "Default for KDE"
  }
}

/**
 * IntelliJ's `KeymapManagerImpl` with `DefaultKeymap`: the bundled keymaps for this system, the
 * active one, saved as `keymap.xml`. Snapshot state like `LafManager`; code outside Compose
 * registers a listener, as with `KeymapManagerListener`.
 */
object KeymapManager {
  /** The files in `resources/keymaps/`, from JetBrains Client 263.7307.200. */
  private val BUNDLED_NAMES =
    listOf(
      Keymap.DEFAULT_IDEA_KEYMAP,
      Keymap.GNOME_KEYMAP,
      Keymap.KDE_KEYMAP,
      Keymap.X_WINDOW_KEYMAP,
      "Eclipse",
      "Eclipse (Mac OS X)",
      "Emacs",
      Keymap.MAC_OS_X_KEYMAP,
      Keymap.MAC_OS_X_10_5_PLUS_KEYMAP,
      "macOS System Shortcuts",
      "NetBeans 6.5",
      "Sublime Text",
      "Sublime Text (Mac OS X)",
      "Visual Studio",
      "Visual Studio OSX",
    )

  private val LINUX_KEYMAPS = setOf(Keymap.X_WINDOW_KEYMAP, Keymap.GNOME_KEYMAP, Keymap.KDE_KEYMAP)

  /** `isKnownMacOSKeymap`, the names Ideate bundles. */
  private val MAC_KEYMAPS =
    setOf(
      Keymap.MAC_OS_X_KEYMAP,
      Keymap.MAC_OS_X_10_5_PLUS_KEYMAP,
      "macOS System Shortcuts",
      "Eclipse (Mac OS X)",
      "Sublime Text (Mac OS X)",
      "Visual Studio OSX",
    )

  private val PARENT = Regex("""<keymap\s[^>]*\bparent="([^"]*)"""")

  /**
   * `DefaultKeymap.isBundledKeymapHidden`: the Linux keymaps on a Mac, the macOS keymaps elsewhere.
   * Ideate runs on macOS, Linux and Android, never Windows.
   */
  fun isBundledKeymapHidden(name: String, isMac: Boolean = IS_MAC): Boolean =
    if (isMac) name in LINUX_KEYMAPS else name in MAC_KEYMAPS

  /**
   * The keymaps `DefaultKeymap` loads on this system, read once; hidden files are never read.
   * Another system's list ([isMac] not this one's, for tests) is read on each call.
   */
  fun allKeymaps(isMac: Boolean = IS_MAC): List<Keymap> =
    if (isMac == IS_MAC) keymaps else loadKeymaps(isMac)

  private fun loadKeymaps(isMac: Boolean): List<Keymap> =
    BUNDLED_NAMES.filterNot { isBundledKeymapHidden(it, isMac) }.map(::loadKeymap)

  private val keymaps: List<Keymap> by lazy { loadKeymaps(IS_MAC) }

  private fun loadKeymap(name: String): Keymap {
    val path = "keymaps/$name.xml"
    val header =
      checkNotNull(KeymapManager::class.java.classLoader.getResourceAsStream(path)) {
          "Missing resource $path"
        }
        .bufferedReader()
        .use { reader -> generateSequence(reader::readLine).take(3).joinToString(" ") }
    return Keymap(name, PARENT.find(header)?.groupValues?.get(1), path)
  }

  /**
   * `DefaultKeymap.defaultKeymapName`: "Mac OS X 10.5+" on a Mac; on Linux GNOME or KDE by
   * [UnixDesktop]; otherwise, Android included, "Default for XWin".
   */
  fun defaultKeymapName(
    isMac: Boolean = IS_MAC,
    desktop: UnixDesktop? = UnixDesktop.CURRENT,
  ): String =
    when {
      isMac -> Keymap.MAC_OS_X_10_5_PLUS_KEYMAP
      desktop == UnixDesktop.GNOME -> Keymap.GNOME_KEYMAP
      desktop == UnixDesktop.KDE -> Keymap.KDE_KEYMAP
      else -> Keymap.X_WINDOW_KEYMAP
    }

  fun findKeymap(name: String): Keymap? = keymaps.firstOrNull { it.name == name }

  /** The keymap [keymap] extends, failing when it names one Ideate doesn't have. */
  fun parentOf(keymap: Keymap): Keymap? =
    keymap.parentName?.let { parentName ->
      checkNotNull(findKeymap(parentName)) { "No parent keymap $parentName for ${keymap.name}" }
    }

  private fun defaultKeymap(): Keymap =
    checkNotNull(findKeymap(defaultKeymapName())) { "No default keymap ${defaultKeymapName()}" }

  var activeKeymap: Keymap by mutableStateOf(defaultKeymap())
    @JvmName("changeActiveKeymap") private set

  /** Where [getState] goes after each change: `keymap.xml`. Set once at startup. */
  var storage: StoredText? = null

  private val listeners = CopyOnWriteArrayList<(Keymap) -> Unit>()

  fun setActiveKeymap(keymap: Keymap) {
    if (keymap == activeKeymap) return
    activeKeymap = keymap
    storage?.write(getState())
    listeners.forEach { listener -> listener(keymap) }
  }

  /** Calls [listener] after each keymap change until the returned function is called. */
  fun addListener(listener: (Keymap) -> Unit): () -> Unit {
    listeners += listener
    return { listeners -= listener }
  }

  /**
   * `KeymapManagerImpl.loadState` from `keymap.xml`'s text. A missing or blank name gives the
   * default keymap, as `getActiveKeymapName` does; so does a name Ideate doesn't have, where
   * IntelliJ's scheme manager keeps its current (default) keymap.
   */
  fun loadState(xml: String?) {
    val name = xml?.let { ACTIVE_KEYMAP.find(it)?.groupValues?.get(1) }
    activeKeymap = name?.takeIf { it.isNotBlank() }?.let(::findKeymap) ?: defaultKeymap()
  }

  /** `KeymapManagerImpl.getState` as the whole `keymap.xml`; the default keymap writes nothing. */
  fun getState(): String = buildString {
    append("<application>\n  <component name=\"KeymapManager\">\n")
    if (activeKeymap.name != defaultKeymapName()) {
      append("    <active_keymap name=\"").append(activeKeymap.name).append("\" />\n")
    }
    append("  </component>\n</application>\n")
  }

  /**
   * The Keymap ▾ list, `KeymapModel.items`: `getKeymaps(KeymapSchemeManager.FILTER)` (no name
   * starting with `$`, no `$default` on a Mac) sorted by `keymapComparator`, which for bundled
   * keymaps is `compareByName`: the default keymap first, then by presentable name.
   */
  fun popupKeymaps(isMac: Boolean = IS_MAC): List<Keymap> {
    val defaultName = defaultKeymapName(isMac)
    // ponytail: NaturalComparator as case-insensitive order, no bundled name has digits in it.
    val byName =
      compareBy<Keymap> { it.name != defaultName }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.presentableName(isMac) }
        .thenBy { it.presentableName(isMac) }
    return allKeymaps(isMac)
      .filter { !it.presentableName(isMac).startsWith('$') }
      .filter { !isMac || it.name != Keymap.DEFAULT_IDEA_KEYMAP }
      .sortedWith(byName)
  }

  private val ACTIVE_KEYMAP = Regex("""<active_keymap\s[^>]*\bname="([^"]*)"""")
}

/**
 * IntelliJ's `UnixDesktopEnv`, only the two values `DefaultKeymap` asks about. [CURRENT] is found
 * as `getDesktop` does: `XDG_CURRENT_DESKTOP` against every known desktop, longest name first (so
 * "Budgie:GNOME" is Budgie, not GNOME), then `GDMSESSION` containing "gnome", then
 * `KDE_FULL_SESSION`.
 */
enum class UnixDesktop {
  GNOME,
  KDE,
  OTHER;

  companion object {
    /** `UnixDesktopEnv`'s `XDG_CURRENT_DESKTOP` names. */
    private val XDG_NAMES =
      listOf(
        "Budgie:GNOME" to OTHER,
        "X-Cinnamon" to OTHER,
        "Deepin" to OTHER,
        "GNOME" to GNOME,
        "Hyprland" to OTHER,
        "KDE" to KDE,
        "LXDE" to OTHER,
        "LXQt" to OTHER,
        "MATE" to OTHER,
        "Pantheon" to OTHER,
        "Unity" to OTHER,
        "XFCE" to OTHER,
        "i3" to OTHER,
        "sway" to OTHER,
      )

    fun find(desktop: String?, gdmSession: String?, kdeFullSession: String?): UnixDesktop? {
      if (desktop != null) {
        XDG_NAMES.sortedByDescending { (xdgName) -> xdgName.length }
          .firstOrNull { (xdgName) -> desktop.contains(xdgName) }
          ?.let { (_, value) ->
            return value
          }
      }
      if (gdmSession != null && gdmSession.contains("gnome")) return GNOME
      if (kdeFullSession != null) return KDE
      return null
    }

    val CURRENT: UnixDesktop? =
      find(
        System.getenv("XDG_CURRENT_DESKTOP"),
        System.getenv("GDMSESSION"),
        System.getenv("KDE_FULL_SESSION"),
      )
  }
}
