package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.StoredFolder
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.naturalCompare
import io.github.safeuq.ideate.client.ui.IS_MAC
import java.util.concurrent.CopyOnWriteArrayList

/**
 * One keymap, IntelliJ's `KeymapImpl` with only what Ideate needs: its [name] and the name of the
 * keymap it extends ([parentName], the file's `parent="…"`, e.g. "Emacs" → "$default").
 *
 * A keymap that came with Ideate (`DefaultKeymapImpl`) has its file under `keymaps/`
 * ([resourcePath]). One the user made has [own] instead: the actions that differ from the parent.
 * It never changes; an edit gives a new [Keymap] ([withShortcut]) for [KeymapManager.applyChange].
 */
class Keymap
private constructor(
  val name: String,
  val parentName: String?,
  val resourcePath: String?,
  internal val own: Map<String, List<KeymapShortcut>>?,
) {
  constructor(
    name: String,
    parentName: String?,
    resourcePath: String,
  ) : this(name, parentName, resourcePath, null)

  internal constructor(
    name: String,
    parentName: String?,
    own: Map<String, List<KeymapShortcut>>,
  ) : this(name, parentName, null, own)

  /** `Keymap.canModify`: only the user's own. */
  val canModify: Boolean
    get() = own != null

  /** `DefaultKeymap.getKeymapPresentableName`, e.g. "Eclipse (Mac OS X)" → "Eclipse (macOS)". */
  fun presentableName(isMac: Boolean = IS_MAC): String =
    if (canModify) name
    else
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
    if (own != null) KeymapXml.write(KeymapXml.Content(name, parentName, own)).encodeToByteArray()
    else if (name == DEFAULT_IDEA_KEYMAP) ByteArray(0)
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
 * user's own from the `keymaps` folder, and the active one, saved as `keymap.xml`. Snapshot state
 * like `LafManager`; code outside Compose registers a listener, as with `KeymapManagerListener`.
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

  private val NAME = Regex("""<keymap\s[^>]*\bname="([^"]*)"""")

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
    if (isMac == IS_MAC) bundledKeymaps + userKeymaps else loadKeymaps(isMac)

  private fun loadKeymaps(isMac: Boolean): List<Keymap> =
    BUNDLED_NAMES.filterNot { isBundledKeymapHidden(it, isMac) }.map(::loadBundledKeymap)

  private val bundledKeymaps: List<Keymap> by lazy { loadKeymaps(IS_MAC) }

  /** The user's own keymaps. */
  @Volatile private var userKeymaps: List<Keymap> = emptyList()

  /** The file name of each keymap in [userKeymaps], by its name. */
  private val fileNames = mutableMapOf<String, String>()

  /** The parent named in each file that [loadUserKeymaps] couldn't read, by the keymap's name. */
  private var unreadable: Map<String, String?> = emptyMap()

  /** Where the user's own keymaps are kept, IntelliJ's `keymaps` folder. Set once at startup. */
  var folder: StoredFolder? = null

  internal fun loadBundledKeymap(name: String): Keymap {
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

  fun findKeymap(name: String): Keymap? = allKeymaps().firstOrNull { it.name == name }

  /** The keymap [keymap] extends, failing when it names one Ideate doesn't have. */
  fun parentOf(keymap: Keymap): Keymap? =
    keymap.parentName?.let { parentName ->
      checkNotNull(findKeymap(parentName)) { "No parent keymap $parentName for ${keymap.name}" }
    }

  /** `KeymapUtil.isEmacsKeymap`: the active keymap is Emacs or extends it. */
  fun isEmacsKeymap(): Boolean =
    generateSequence(activeKeymap, ::parentOf).any { it.name.equals("Emacs", ignoreCase = true) }

  private fun defaultKeymap(): Keymap =
    checkNotNull(findKeymap(defaultKeymapName())) { "No default keymap ${defaultKeymapName()}" }

  var activeKeymap: Keymap by mutableStateOf(defaultKeymap())
    @JvmName("changeActiveKeymap") private set

  /** Where [getState] goes after each change: `keymap.xml`. Set once at startup. */
  var storage: StoredText? = null

  private val listeners = CopyOnWriteArrayList<(Keymap) -> Unit>()

  fun setActiveKeymap(keymap: Keymap) {
    if (keymap != activeKeymap) makeActive(keymap)
  }

  /** Calls [listener] after each keymap change until the returned function is called. */
  fun addListener(listener: (Keymap) -> Unit): () -> Unit {
    listeners += listener
    return { listeners -= listener }
  }

  /**
   * Reads the user's keymaps from [folder], before [loadState]. A file that can't be read, or whose
   * keymap or parent can't be used, is left as it is and logged, as `schemeLoader` does.
   */
  fun loadUserKeymaps() {
    val folder = checkNotNull(folder) { "KeymapManager.folder is not set" }
    val loaded = mutableListOf<Keymap>()
    val failed = mutableMapOf<String, String?>()
    fileNames.clear()
    for (fileName in folder.names()) {
      var text = ""
      try {
        text = folder.read(fileName)
        val content = KeymapXml.read(text, "$fileName.xml")
        check((bundledKeymaps + loaded).none { it.name == content.name }) {
          "another keymap is named ${content.name}"
        }
        check(bundledKeymaps.any { it.name == content.parentName }) {
          "no parent keymap ${content.parentName}"
        }
        loaded += Keymap(content.name, content.parentName, content.actions)
        fileNames[content.name] = fileName
      } catch (loadFailure: Exception) {
        log("Keymap $fileName.xml can't be used: ${loadFailure.message}")
        failed[NAME.find(text)?.groupValues?.get(1) ?: fileName] =
          PARENT.find(text)?.groupValues?.get(1)
      }
    }
    userKeymaps = loaded
    unreadable = failed
  }

  /** Tests only: as a start with an empty [folder]. */
  internal fun forgetUserKeymaps() {
    userKeymaps = emptyList()
    fileNames.clear()
    unreadable = emptyMap()
  }

  /**
   * `KeymapSchemeManager.getMutableKeymap`: [keymap] itself when the user made it, else a new child
   * of it, "macOS copy" and then "macOS copy 1" (`new.keymap.name`, `new.indexed.keymap.name`).
   * [isTaken] tells which names are in use. Nothing is kept until [applyKeymaps].
   */
  fun mutableKeymap(
    keymap: Keymap,
    isTaken: (String) -> Boolean = { isNameTaken(it, allKeymaps()) },
  ): Keymap {
    if (keymap.canModify) return keymap
    val base = keymap.presentableName()
    val name =
      generateSequence(0) { it + 1 }
        .map { number ->
          if (number == 0) IdeateBundle.message("new.keymap.name", base)
          else IdeateBundle.message("new.indexed.keymap.name", base, number)
        }
        .first { !isTaken(it) }
    return Keymap(name, keymap.name, emptyMap())
  }

  /** `KeymapScheme.contains`, for [keymaps] and the files that couldn't be read. */
  internal fun isNameTaken(name: String, keymaps: List<Keymap>): Boolean =
    name in unreadable || keymaps.any { it.name == name || it.presentableName() == name }

  /** [applyKeymaps] for one keymap, which becomes active. */
  fun applyChange(changed: Keymap) = applyKeymaps(listOf(changed), changed)

  /**
   * `KeymapSchemeManager.apply`: saves [changed], some of the user's keymaps, makes [active] active
   * and then deletes those named in [removed]. The listeners always hear of it, once, also when it
   * was active before: `setKeymaps` calls `fireActiveKeymapChanged` either way, and that is what
   * sends an edit to the backend.
   */
  fun applyKeymaps(
    changed: List<Keymap>,
    active: Keymap,
    removed: Collection<String> = emptyList(),
  ) {
    check(active.name !in removed) { "${active.name} is to be deleted and can't become active" }
    for (name in removed) check(userKeymaps.any { it.name == name }) {
      "$name isn't one of the user's keymaps"
    }
    for (keymap in changed) check(keymap.canModify) {
      "${keymap.name} came with Ideate and can't be changed"
    }
    for (keymap in changed) {
      folder?.let { folder ->
        val fileName =
          fileNames.getOrPut(keymap.name) { StoredFolder.fileNameFor(keymap.name, folder.names()) }
        folder.write(fileName, keymap.xmlText().decodeToString())
      }
      userKeymaps = userKeymaps.filterNot { it.name == keymap.name } + keymap
    }
    userKeymaps = userKeymaps.filterNot { it.name in removed }
    makeActive(active)
    // Last: a renamed keymap has its new file by now, and keymap.xml no longer names the old one.
    for (name in removed) fileNames.remove(name)?.let { folder?.delete(it) }
  }

  private fun makeActive(keymap: Keymap) {
    activeKeymap = keymap
    storage?.write(getState())
    listeners.forEach { listener -> listener(keymap) }
  }

  /**
   * `KeymapManagerImpl.loadState` from `keymap.xml`'s text. A missing or blank name gives the
   * default keymap, as `getActiveKeymapName` does; so does a name Ideate doesn't have, where
   * IntelliJ's scheme manager keeps its current (default) keymap. When the active keymap's file
   * can't be read but still names its parent, that one is used.
   */
  fun loadState(xml: String?) {
    val name = xml?.let { ACTIVE_KEYMAP.find(it)?.groupValues?.get(1) }?.let(KeymapXml::unescape)
    if (name.isNullOrBlank()) {
      activeKeymap = defaultKeymap()
      return
    }
    activeKeymap =
      findKeymap(name)
        ?: (unreadable[name]?.let(::findKeymap) ?: defaultKeymap()).also {
          log("Keymap $name can't be used, using ${it.name}")
        }
  }

  /** `KeymapManagerImpl.getState` as the whole `keymap.xml`; the default keymap writes nothing. */
  fun getState(): String = buildString {
    append("<application>\n  <component name=\"KeymapManager\">\n")
    if (activeKeymap.name != defaultKeymapName()) {
      append("    <active_keymap name=\"")
        .append(KeymapXml.escape(activeKeymap.name))
        .append("\" />\n")
    }
    append("  </component>\n</application>\n")
  }

  /**
   * The Keymap ▾ list, `KeymapModel.items`: `getKeymaps(KeymapSchemeManager.FILTER)` (no name
   * starting with `$`, no `$default` on a Mac) sorted by `keymapComparator`: `compareByName` (the
   * default keymap first, then by presentable name), and the user's own right after their parent.
   */
  fun popupKeymaps(
    isMac: Boolean = IS_MAC,
    all: List<Keymap> = allKeymaps(isMac),
  ): List<Keymap> {
    val defaultName = defaultKeymapName(isMac)
    val byName =
      compareBy<Keymap> { it.name != defaultName }
        .thenComparator { first, second ->
          naturalCompare(first.presentableName(isMac), second.presentableName(isMac))
        }
    fun group(keymap: Keymap) =
      if (keymap.canModify) all.first { it.name == keymap.parentName } else keymap
    return all
      .filter { !it.presentableName(isMac).startsWith('$') }
      .filter { !isMac || it.name != Keymap.DEFAULT_IDEA_KEYMAP }
      .sortedWith(compareBy(byName, ::group).thenBy { it.canModify }.then(byName))
  }

  /** Where a keymap that can't be used is written; System.out, which the app's log file takes. */
  internal var log: (String) -> Unit = ::println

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
