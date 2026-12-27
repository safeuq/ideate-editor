package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import com.intellij.psi.codeStyle.AllOccurrencesMatcher
import com.intellij.psi.codeStyle.NameUtil
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.ShownPlace
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf

/** What the popup does outside itself. */
internal interface RecentLocationsActions {
  /** [found] can be called again, without the places of files that are gone. */
  fun places(onlyEdited: Boolean, found: (List<ShownPlace>) -> Unit)

  fun open(place: ShownPlace)

  fun remove(place: ShownPlace)
}

/** The Recent Locations popup and its keys (`RecentLocationsAction`). */
internal class RecentLocationsHost(private val actions: RecentLocationsActions) {
  var isOpen by mutableStateOf(false)
    private set

  var onlyEdited by mutableStateOf(false)
    private set

  var search by mutableStateOf("")
    private set

  /** Null until they are known. */
  private var all by mutableStateOf<List<ShownPlace>?>(null)

  private var selectedId by mutableStateOf<Int?>(null)

  private var request = 0

  val isLoaded
    get() = all != null

  val places: List<ShownPlace>
    get() =
      all.orEmpty().filter {
        search.isEmpty() || matchedRanges("${it.name} ${it.text.text}").isNotEmpty()
      }

  /** The selected row; the first one when the selected place is gone. -1: none. */
  val index: Int
    get() = places.let { shown ->
      shown.indexOfFirst { it.id == selectedId }.coerceAtLeast(if (shown.isEmpty()) -1 else 0)
    }

  /** ⇧⌘E opens the popup, and again flips "Show edited only". */
  fun perform(actionId: String): Boolean {
    if (actionId != ClientSession.RECENT_LOCATIONS) return false
    if (isOpen) toggleEdited() else show(onlyEdited = false)
    return true
  }

  fun show(onlyEdited: Boolean) {
    this.onlyEdited = onlyEdited
    search = ""
    load()
    isOpen = true
  }

  fun toggleEdited() {
    onlyEdited = !onlyEdited
    load()
  }

  private fun load() {
    val asked = ++request
    all = null
    selectedId = null
    actions.places(onlyEdited) { if (asked == request) all = it }
  }

  fun close() {
    request++
    isOpen = false
    all = null
  }

  fun search(text: String) {
    search = text
  }

  fun select(place: ShownPlace) {
    selectedId = place.id
  }

  fun navigate() {
    val place = places.getOrNull(index) ?: return
    close()
    actions.open(place)
  }

  private fun remove() {
    val shown = places
    val removed = index
    val place = shown.getOrNull(removed) ?: return
    selectedId = (shown.getOrNull(removed + 1) ?: shown.getOrNull(removed - 1))?.id
    all = all?.minus(place)
    actions.remove(place)
  }

  private fun moveTo(row: Int) {
    places.getOrNull(row)?.let(::select)
  }

  /** `ListWithFilter`'s speed search, which marks every match and not only the first. */
  fun matchedRanges(text: String): List<IntRange> {
    if (search.isEmpty()) return emptyList()
    val matcher =
      try {
        AllOccurrencesMatcher.create("*$search", NameUtil.MatchingCaseSensitivity.NONE, "")
      } catch (_: IllegalArgumentException) {
        return emptyList()
      }
    return matcher.match(text).orEmpty().map { it.startOffset until it.endOffset }
  }

  /** A key in the popup; [page] is how many rows it shows. */
  fun onKey(event: KeyEvent, page: Int): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (keyStrokeOf(event)?.let(KeymapShortcuts::actionIdsFor).orEmpty().any(::perform)) return true
    val size = places.size
    when (event.key) {
      Key.Enter,
      Key.NumPadEnter -> navigate()
      Key.Escape -> if (search.isEmpty()) close() else search = ""
      Key.Backspace,
      Key.Delete -> if (search.isEmpty()) remove() else search = search.dropLast(1)
      Key.DirectionUp -> if (size > 0) moveTo((index - 1).mod(size))
      Key.DirectionDown -> if (size > 0) moveTo((index + 1).mod(size))
      Key.PageUp -> moveTo((index - page).coerceAtLeast(0))
      Key.PageDown -> moveTo((index + page).coerceAtMost(size - 1))
      Key.MoveHome -> moveTo(0)
      Key.MoveEnd -> moveTo(size - 1)
      // Else Compose would move the focus out of the list.
      Key.Tab -> Unit
      else -> {
        val typed = event.utf16CodePoint
        if (typed < ' '.code || typed == 127 || typed == 0xFFFF) return false
        if (event.isCtrlPressed || event.isMetaPressed) return false
        // As in the Switcher, a search doesn't start with a space.
        if (search.isEmpty() && typed == ' '.code) return false
        search += typed.toChar()
      }
    }
    return true
  }
}
