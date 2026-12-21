package io.github.safeuq.ideate.client.ui.terminal

import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import kotlin.test.Test
import kotlin.test.assertEquals

/** The terminal's right-click menu and its scrolling items, as IntelliJ's reworked terminal. */
class TerminalContextMenuTest {
  private fun shown(entries: List<Any>) = entries.map {
    if (it == MenuSeparator) "-" else (it as MenuItem).label
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The items and separators of `Terminal.ReworkedTerminalContextMenu`, in its order, with
   * IntelliJ's texts ("Clear Terminal", not "Clear Buffer").
   */
  @Test
  fun theMenuIsTerminalReworkedTerminalContextMenu() {
    val ran = mutableListOf<String>()
    val menu = terminalContextMenu(hasSelection = true, alternate = false) { ran += it }
    assertEquals(
      listOf(
        "Find",
        "New Tab",
        "Close Tab",
        "-",
        "Copy",
        "Paste",
        "Select All",
        "-",
        "Clear Terminal",
        "Page Up",
        "Page Down",
        "-",
        "Line Up",
        "Line Down",
      ),
      shown(menu),
    )
    (menu[1] as MenuItem).onClick()
    assertEquals(listOf("Terminal.NewTab"), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Copy is off without a selection; the four scrolling items are off in the alternate screen.
   */
  @Test
  fun itemsAreOffAsTheirUpdateSays() {
    val off = { menu: List<Any> ->
      menu.filterIsInstance<MenuItem>().filterNot { it.enabled }.map { it.label }
    }
    assertEquals(listOf("Copy"), off(terminalContextMenu(false, false) {}))
    assertEquals(
      listOf("Page Up", "Page Down", "Line Up", "Line Down"),
      off(terminalContextMenu(true, true) {}),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Line Up and Down move one line from the line at the top, snapping to line tops; the first line
   * shows the top inset and the last top line the bottom (`scrollByLines`).
   */
  @Test
  fun lineStepsSnapToLineTops() {
    // 6 px top inset, 20 px lines, 1000 px of scroll: the last top line is 49.
    assertEquals(86f, terminalTopAfterLines(top = 70f, lines = 1, 6f, 20f, 1000f))
    assertEquals(46f, terminalTopAfterLines(top = 70f, lines = -1, 6f, 20f, 1000f))
    assertEquals(0f, terminalTopAfterLines(top = 30f, lines = -1, 6f, 20f, 1000f))
    assertEquals(1000f, terminalTopAfterLines(top = 966f, lines = 1, 6f, 20f, 1000f))
    // A page is the whole lines that fit: 205 px of 20 px lines is 10.
    assertEquals(10, terminalPageLines(205f, 20f))
    assertEquals(1, terminalPageLines(5f, 20f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * On a backend link the menu waits for `Terminal.HyperlinkContextMenu`'s items and shows them
   * last, after a separator; off a link, or when the backend has none, it is the terminal's own.
   */
  @Test
  fun aBackendLinksItemsComeLastAfterASeparator() {
    val local = listOf(MenuItem("Find"))
    val link = listOf(MenuItem("Open in Browser"))
    assertEquals(local, withLinkMenu(local, onLink = false, linkEntries = null))
    assertEquals(null, withLinkMenu(local, onLink = true, linkEntries = null))
    assertEquals(local, withLinkMenu(local, onLink = true, linkEntries = emptyList()))
    assertEquals(
      listOf("Find", "-", "Open in Browser"),
      shown(withLinkMenu(local, onLink = true, linkEntries = link)!!),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The Terminal's ⋮ menu starts with `Terminal.ToolWindowActions`' Settings, then a separator
   * before IntelliJ's items for every window; Settings opens the Terminal settings page.
   */
  @Test
  fun theGearMenuStartsWithTheTerminalSettings() {
    var opened = 0
    val menu = terminalGearMenu { opened++ }
    assertEquals(listOf("Settings", "-"), shown(menu))
    (menu.first() as MenuItem).onClick()
    assertEquals(1, opened)
  }
}
