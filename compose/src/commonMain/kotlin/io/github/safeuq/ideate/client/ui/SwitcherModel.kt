package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.psi.codeStyle.MinusculeMatcher
import com.intellij.psi.codeStyle.NameUtil
import com.intellij.util.text.NameUtilCore
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.RecentFile
import io.github.safeuq.ideate.client.session.RecentFileKind
import io.github.safeuq.ideate.client.session.RecentFileLists
import io.github.safeuq.ideate.client.session.naturalCompare

/** `SwitcherToolWindow`; [shortcut] only where the popup stays open ([SwitcherModel.isPinned]). */
internal data class SwitcherWindow(
  val window: ToolWindow,
  val mnemonic: String?,
  val shortcut: String?,
) {
  /** The last row, which opens that popup and is no window (`SwitcherRecentLocations`). */
  val isRecentLocations
    get() = window.id == ClientSession.RECENT_LOCATIONS
}

/** What Enter, a click or letting go of Ctrl chose. */
internal sealed interface SwitcherChoice {
  data class File(val file: RecentFile) : SwitcherChoice

  data class Window(val window: ToolWindow) : SwitcherChoice

  /** Nothing in the lists has the typed text: Go to File looks for it. */
  data class Search(val text: String) : SwitcherChoice
}

/**
 * The lists and the selection of IntelliJ's `Switcher.SwitcherPanel`: Recent Files
 * ([isRecentFiles], with "Show edited only" and a search) or the Switcher. [isPinned] is false
 * while the popup lasts only as long as Ctrl is held. The files are those of the moment it opened;
 * the backend's later answers only fill in their rows, or an empty list. On the UI thread.
 */
internal class SwitcherModel(
  val isRecentFiles: Boolean,
  val isPinned: Boolean,
  private val allWindows: List<SwitcherWindow>,
  private var lists: RecentFileLists,
  onlyEdited: Boolean = false,
) {
  var onlyEdited by mutableStateOf(onlyEdited)
    private set

  var search by mutableStateOf("")
    private set

  /** Whether the selection is in the files, else in the tool windows. */
  var isInFiles by mutableStateOf(true)
    private set

  /** The selected row of its list; -1: none. */
  var index by mutableStateOf(-1)
    private set

  private var allFiles by mutableStateOf(lists.files(kind))

  /** The user moved the selection, so it isn't only where the popup starts. */
  private var isMoved = false

  init {
    start()
  }

  val kind: RecentFileKind
    get() =
      when {
        !isPinned -> RecentFileKind.RECENTLY_OPENED_UNPINNED
        onlyEdited -> RecentFileKind.RECENTLY_EDITED
        else -> RecentFileKind.RECENTLY_OPENED
      }

  val files: List<RecentFile>
    get() = allFiles.filter { matches(textOf(it)) }

  val windows: List<SwitcherWindow>
    get() = (allWindows + listOfNotNull(recentLocations)).filter { matches(it.window.title) }

  private val recentLocations: SwitcherWindow?
    get() {
      if (!isPinned || allWindows.isEmpty()) return null
      val title =
        if (onlyEdited) IdeateBundle.message("recent.locations.edited")
        else IdeateBundle.message("recent.locations.title")
      val id = ClientSession.RECENT_LOCATIONS
      return SwitcherWindow(
        ToolWindow(id, title, null, Place.LEFT_TOP),
        mnemonic = null,
        if (onlyEdited) null else SwitcherHost.shortcutText(id),
      )
    }

  val selectedFile: RecentFile?
    get() = if (isInFiles) files.getOrNull(index) else null

  val selectedWindow: SwitcherWindow?
    get() = if (isInFiles) null else windows.getOrNull(index)

  private val size: Int
    get() = if (isInFiles) files.size else windows.size

  /** The previous file: the second row when the first is the selected editor's. */
  private fun start() {
    val shown = files
    isInFiles = shown.isNotEmpty() || windows.isEmpty()
    index =
      when {
        shown.isNotEmpty() -> if (shown.size > 1 && shown.first().id == lists.selectedId) 1 else 0
        windows.isNotEmpty() -> 0
        else -> -1
      }
  }

  /** The backend's lists changed while the popup is open. */
  fun onLists(changed: RecentFileLists) {
    lists = changed
    val now = changed.files(kind)
    if (allFiles.isEmpty()) {
      allFiles = now
      if (!isMoved && now.isNotEmpty()) start()
    } else {
      val byId = now.associateBy { it.id }
      allFiles = allFiles.map { byId[it.id] ?: it }
    }
  }

  /** `go`: Ctrl+Tab again; past a list's end into the other one. */
  fun go(forward: Boolean) {
    isMoved = true
    var next = if (forward) index + 1 else index - 1
    if (next !in 0 until size) {
      if (files.isNotEmpty() && windows.isNotEmpty()) isInFiles = !isInFiles
      next = if (forward) 0 else size - 1
    }
    index = if (size == 0) -1 else next
  }

  /** Up and Down, round the list's ends (`UISettings.cycleScrolling`). */
  fun move(step: Int) {
    isMoved = true
    if (size > 0) index = (index + step).mod(size)
  }

  /** Page Up, Page Down, Home and End: stops at the ends. */
  fun moveTo(row: Int) {
    isMoved = true
    if (size > 0) index = row.coerceIn(0, size - 1)
  }

  /** `SwitcherListFocusAction`: Left goes to the tool windows, Right to the files. */
  fun switchList(toFiles: Boolean) {
    if (toFiles == isInFiles || (if (toFiles) files else windows).isEmpty()) return
    isMoved = true
    isInFiles = toFiles
    index = index.coerceIn(0, size - 1)
  }

  fun select(inFiles: Boolean, row: Int) {
    isMoved = true
    isInFiles = inFiles
    index = row
  }

  /** "Show edited only"; the Switcher has no such box. */
  fun toggleEdited() {
    if (!isRecentFiles) return
    onlyEdited = !onlyEdited
    allFiles = lists.files(kind)
    if (search.isEmpty()) start() else selectBestMatch()
  }

  /** `SwitcherSpeedSearch`: both lists keep only what matches [text]. */
  fun search(text: String) {
    if (!isRecentFiles || text == search) return
    isMoved = true
    val file = selectedFile
    val window = selectedWindow
    search = text
    if (text.isNotEmpty()) return selectBestMatch()
    // The rows come back; the selection stays on its own.
    index = if (isInFiles) files.indexOfFirst { it.id == file?.id } else windows.indexOf(window)
    if (index < 0) {
      isInFiles = files.isNotEmpty()
      index = if (size == 0) -1 else 0
    }
  }

  private fun selectBestMatch() {
    val matcher = matcher()
    fun best(texts: List<String>): Pair<Int, Int>? =
      texts.indices
        .map { it to (matcher?.matchingDegree(texts[it]) ?: 0) }
        .maxByOrNull { it.second }
    val inFiles = best(files.map(::textOf))
    val inWindows = best(windows.map { it.window.title })
    val own = if (isInFiles) inFiles else inWindows
    val other = if (isInFiles) inWindows else inFiles
    // `findElement`: the other list only when the focused one has no match.
    if (own == null && other != null) isInFiles = !isInFiles
    index = (own ?: other)?.first ?: -1
  }

  /** A row's tab or window was closed: the file goes, the next one is selected. */
  fun remove(file: RecentFile) {
    val removed = files.indexOfFirst { it.id == file.id }
    if (removed < 0) return
    isMoved = true
    allFiles = allFiles.filterNot { it.id == file.id }
    if (files.isEmpty()) start() else if (isInFiles) index = removed.coerceIn(0, files.size - 1)
  }

  /** `navigate`; null when there is nothing to go to. */
  fun choice(): SwitcherChoice? =
    selectedFile?.let(SwitcherChoice::File)
      ?: selectedWindow?.let { SwitcherChoice.Window(it.window) }
      ?: search.takeIf { it.isNotEmpty() }?.let(SwitcherChoice::Search)

  /**
   * Ctrl was let go. Nothing when the backend's files haven't come yet: the first tool window is
   * selected then, which nobody chose.
   */
  fun choiceOnRelease(): SwitcherChoice? = if (allFiles.isEmpty() && !isMoved) null else choice()

  /** The parts of [text] that match what was typed. */
  fun matchedRanges(text: String): List<IntRange> =
    if (search.isEmpty()) emptyList()
    else matcher()?.match(text).orEmpty().map { it.startOffset until it.endOffset }

  private fun textOf(file: RecentFile) = "${file.name} ${file.pathText}"

  private fun matches(text: String): Boolean = search.isEmpty() || matcher()?.match(text) != null

  /** `SpeedSearchComparator(false, true)`'s matcher; null for a pattern it can't read. */
  private fun matcher(): MinusculeMatcher? {
    val (text, made) = lastMatcher
    if (text == search) return made
    val matcher =
      try {
        NameUtil.buildMatcher("*" + NameUtilCore.nameToWordList(search).joinToString("*")).build()
      } catch (_: IllegalArgumentException) {
        null
      }
    lastMatcher = search to matcher
    return matcher
  }

  private var lastMatcher: Pair<String, MinusculeMatcher?> = "" to null
}

/**
 * `collectToolWindows`: sorted by mnemonic, then by title. The mnemonic is the digit of the
 * window's shortcut ([digitOf], ⌘1 is `1`), else its title's first free capital letter, else the
 * first free digit or letter.
 */
internal fun switcherWindows(
  windows: List<ToolWindow>,
  digitOf: (ToolWindow) -> Char?,
  shortcutOf: (ToolWindow) -> String?,
): List<SwitcherWindow> {
  val taken = mutableMapOf<String, ToolWindow>()
  for (window in windows) digitOf(window)?.let { taken.putIfAbsent(it.toString(), window) }
  val free = (('0'..'9') + ('A'..'Z')).map { it.toString() }
  for (window in windows.filter { digitOf(it) == null }) {
    val mnemonic =
      window.title.filter { it.isUpperCase() }.map { it.toString() }.firstOrNull { it !in taken }
        ?: free.firstOrNull { it !in taken }
        ?: continue
    taken[mnemonic] = window
  }
  val mnemonics = taken.entries.associate { (mnemonic, window) -> window to mnemonic }
  return windows
    .map { SwitcherWindow(it, mnemonics[it], shortcutOf(it)) }
    .sortedWith(
      compareBy<SwitcherWindow, String?>(nullsLast()) { it.mnemonic }
        .then { first, second -> naturalCompare(first.window.title, second.window.title) },
    )
}
