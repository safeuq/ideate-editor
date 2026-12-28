package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.BackendToolWindow
import io.github.safeuq.ideate.client.session.SavedLayout
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which of the backend's tool windows get a bar button, in which place, and which go under ⋯. */
class ToolWindowButtonsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/31
   *
   * The New UI default layout's bar buttons: sides and split from the backend, the client's own
   * Terminal at the bottom, unavailable windows and stragglers under ⋯.
   */
  @Test
  fun followsTheNewUiDefaultLayout() {
    val buttons =
      toolWindowButtons(
        listOf(
          BackendToolWindow("Coverage", "Coverage", null, "RIGHT"),
          BackendToolWindow("Problems View", "Problems", null, "BOTTOM"),
          BackendToolWindow("Commit", "Commit", null, "LEFT", available = false),
          BackendToolWindow("Version Control", "Version Control", null, "BOTTOM"),
          BackendToolWindow("Pull Requests", "Pull Requests", null, "LEFT", onStripe = true),
          BackendToolWindow("Structure", "Structure", null, "LEFT", split = true),
          BackendToolWindow("Database", "Database", null, "RIGHT"),
          BackendToolWindow("Bookmarks", "Bookmarks", null, "LEFT"),
        ),
      )
    assertEquals(
      mapOf(
        Place.LEFT_TOP to listOf("Project", "Pull Requests"),
        Place.LEFT_BOTTOM to listOf("Structure"),
        // Terminal is the client's own window: always there, after the backend's bottom windows.
        Place.BOTTOM_LEFT to listOf("Version Control", "Problems View", "Terminal"),
        Place.RIGHT_TOP to listOf("Notifications", "Database"),
      ),
      buttons.byPlace.mapValues { (_, group) -> group.map { it.id } },
    )
    assertEquals(listOf("Bookmarks", "Coverage"), buttons.more.map { it.id })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * A saved layout moves and orders the buttons.
   */
  @Test
  fun aSavedLayoutMovesAndOrdersTheButtons() {
    val backend =
      listOf(
        BackendToolWindow("Commit", "Commit", null, "LEFT"),
        BackendToolWindow("Structure", "Structure", null, "LEFT", split = true),
        BackendToolWindow("Database", "Database", null, "RIGHT"),
      )
    // JetBrains Client's file: Structure moved to the right's second group, Commit before Project.
    val saved =
      SavedLayout(
        visible = emptySet(),
        unifiedWeights = emptyMap(),
        sideWeights = emptyMap(),
        places = mapOf("Structure" to Place.RIGHT_BOTTOM, "Commit" to Place.LEFT_TOP),
        orders = mapOf("Commit" to 0, "Project" to 1),
      )
    fun ids(buttons: ToolWindowButtons) =
      buttons.byPlace.mapValues { (_, group) -> group.map { it.id } }
    assertEquals(
      mapOf(
        Place.LEFT_TOP to listOf("Commit", "Project"),
        Place.BOTTOM_LEFT to listOf("Terminal"),
        Place.RIGHT_TOP to listOf("Notifications", "Database"),
        Place.RIGHT_BOTTOM to listOf("Structure"),
      ),
      ids(toolWindowButtons(backend, saved)),
    )
    // No saved layout: as before.
    assertEquals(
      mapOf(
        Place.LEFT_TOP to listOf("Project", "Commit"),
        Place.LEFT_BOTTOM to listOf("Structure"),
        Place.BOTTOM_LEFT to listOf("Terminal"),
        Place.RIGHT_TOP to listOf("Notifications", "Database"),
      ),
      ids(toolWindowButtons(backend)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * A moved window goes in front of the given one or last, as `DesktopLayout.setAnchor`: the others
   * of that side go up by one, also Learn, which has no button.
   */
  @Test
  fun aMovedWindowTakesItsPlaceInTheOrder() {
    val backend =
      listOf(
        BackendToolWindow("Commit", "Commit", null, "LEFT"),
        BackendToolWindow("Structure", "Structure", null, "LEFT", split = true),
        BackendToolWindow("Database", "Database", null, "RIGHT"),
      )
    val saved =
      SavedLayout(
        visible = emptySet(),
        unifiedWeights = emptyMap(),
        sideWeights = emptyMap(),
        places =
          mapOf(
            "Project" to Place.LEFT_TOP,
            "Learn" to Place.LEFT_TOP,
            "Commit" to Place.LEFT_TOP,
            "Structure" to Place.LEFT_BOTTOM,
          ),
        orders = mapOf("Project" to 0, "Learn" to 1, "Commit" to 2, "Structure" to 3),
        hiddenButtons = setOf("Learn"),
      )
    val buttons = toolWindowButtons(backend, saved)
    fun window(id: String) = buttons.byPlace.values.flatten().first { it.id == id }
    fun ids(layout: SavedLayout, place: Place) =
      toolWindowButtons(backend, layout).byPlace[place].orEmpty().map { it.id }

    val reordered = saved.moved(buttons, window("Commit"), Place.LEFT_TOP, window("Project"))
    assertEquals(
      mapOf("Commit" to 0, "Project" to 1, "Learn" to 2, "Structure" to 3),
      reordered.orders,
    )
    assertEquals(listOf("Commit", "Project"), ids(reordered, Place.LEFT_TOP))

    // To the other side: Database has no order yet, so both get one.
    val across = saved.moved(buttons, window("Commit"), Place.RIGHT_TOP, window("Database"))
    assertEquals(listOf("Notifications", "Commit", "Database"), ids(across, Place.RIGHT_TOP))
    assertEquals(listOf("Project"), ids(across, Place.LEFT_TOP))

    // Move To: last of its half.
    val last = saved.moved(buttons, window("Project"), Place.LEFT_BOTTOM)
    assertEquals(listOf("Structure", "Project"), ids(last, Place.LEFT_BOTTOM))
    // Without a file.
    val bare = toolWindowButtons(backend)
    val none: SavedLayout? = null
    assertEquals(
      listOf("Commit", "Project"),
      ids(none.moved(bare, window("Commit"), Place.LEFT_TOP, window("Project")), Place.LEFT_TOP),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/35
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/102
   *
   * Each screen layout keeps its own rule of which windows stay open; switching layouts does not
   * disturb the others.
   */
  @Test
  fun eachLayoutKeepsItsOwnRule() {
    val database = ToolWindow("Database", "Database", null, Place.RIGHT_TOP)
    val terminal = ToolWindow("Terminal", "Terminal", null, Place.BOTTOM_LEFT)
    fun ids(state: ToolWindowState) = Place.entries.mapNotNull { state.open[it]?.id }

    // Desktop: both side panes and the bottom area stay open together.
    val wide = ToolWindowState()
    wide.open(ToolWindow.STRUCTURE)
    wide.open(terminal)
    assertEquals(listOf("Project", "Structure", "Terminal"), ids(wide))
    wide.open(database)
    assertEquals(listOf("Project", "Structure", "Terminal", "Database"), ids(wide))

    // Phone sideways: the others stay open; the screen shows one of them.
    val compact = ToolWindowState()
    compact.open(terminal)
    assertEquals(listOf("Project", "Terminal"), ids(compact))

    // Phone upright: everything stays, a rotation too.
    val portrait = ToolWindowState()
    portrait.open(ToolWindow.STRUCTURE)
    portrait.open(database)
    assertEquals(listOf("Project", "Structure", "Database"), ids(portrait))

    // An emptied side opens its last windows again.
    portrait.close(ToolWindow.PROJECT)
    portrait.close(ToolWindow.STRUCTURE)
    assertEquals(listOf("Database"), ids(portrait))
    assertEquals(true, portrait.reopen(Side.LEFT))
    assertEquals(listOf("Project", "Structure", "Database"), ids(portrait))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * A window is open at one place only, whatever place the copy says that an action got: moved back
   * to left top after a restart, Project was open twice.
   */
  @Test
  fun aWindowIsOpenAtOnePlaceOnly() {
    val restored = ToolWindow("Project", "Project", null, Place.LEFT_BOTTOM)
    val state = ToolWindowState()
    state.open(restored)
    assertEquals(mapOf("LEFT_BOTTOM" to "Project"), state.saved())
    // ToolWindow.PROJECT says left top.
    assertEquals(true, state.isOpen(ToolWindow.PROJECT))
    state.open(ToolWindow.PROJECT)
    assertEquals(mapOf("LEFT_TOP" to "Project"), state.saved())
    state.close(restored)
    assertEquals(emptyMap(), state.saved())
    // A swipe back opens it once.
    state.reopen(Side.LEFT)
    assertEquals(mapOf("LEFT_TOP" to "Project"), state.saved())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * A hidden button goes under more and alisted one on the bar.
   */
  @Test
  fun aHiddenButtonGoesUnderMoreAndAListedOneOnTheBar() {
    val backend =
      listOf(
        BackendToolWindow("Database", "Database", null, "RIGHT"),
        BackendToolWindow("Learn", "Learn", null, "LEFT"),
      )
    // Database's button hidden in JetBrains Client; Learn listed with no order (-1), so on the bar.
    val saved =
      SavedLayout(
        visible = emptySet(),
        unifiedWeights = emptyMap(),
        sideWeights = emptyMap(),
        places = mapOf("Database" to Place.RIGHT_TOP, "Learn" to Place.LEFT_TOP),
        hiddenButtons = setOf("Database"),
      )
    val buttons = toolWindowButtons(backend, saved)
    assertEquals(listOf("Database"), buttons.more.map { it.id })
    assertEquals(listOf("Project", "Learn"), buttons.byPlace[Place.LEFT_TOP]?.map { it.id })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/468
   *
   * A window shown from ⋯ keeps a bar button from then on, also one whose button was hidden
   * (ToolWindowManagerImpl.showToolWindowImpl: `isShowStripeButton = true`).
   */
  @Test
  fun aShownWindowGetsItsButtonForGood() {
    val backend =
      listOf(
        BackendToolWindow("Bookmarks", "Bookmarks", null, "LEFT"),
        BackendToolWindow("Database", "Database", null, "RIGHT"),
      )
    val bookmarks = toolWindowButtons(backend).more.single { it.id == "Bookmarks" }
    val shown = (null as SavedLayout?).shown(bookmarks)
    assertEquals(
      listOf("Project", "Bookmarks"),
      toolWindowButtons(backend, shown).byPlace[Place.LEFT_TOP]?.map { it.id },
    )
    assertEquals(emptyList(), toolWindowButtons(backend, shown).more.map { it.id })
    val hidden =
      SavedLayout(
        emptySet(),
        emptyMap(),
        emptyMap(),
        places = mapOf("Database" to Place.RIGHT_TOP),
        hiddenButtons = setOf("Database"),
      )
    val database = toolWindowButtons(backend, hidden).more.single { it.id == "Database" }
    assertEquals(
      listOf("Notifications", "Database"),
      toolWindowButtons(backend, hidden.shown(database)).byPlace[Place.RIGHT_TOP]?.map { it.id },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/483
   *
   * Remove from Sidebar moves the window's button under ⋯, also when the layout was read with that
   * window open (`ToolWindowManagerImpl.hideToolWindow`, `removeFromStripe`); showing the window
   * brings the button back.
   */
  @Test
  fun aWindowRemovedFromTheSidebarGoesUnderMore() {
    val read =
      SavedLayout(
        setOf("Project"),
        emptyMap(),
        emptyMap(),
        places = mapOf("Project" to Place.LEFT_TOP),
      )
    val removed = read.removedFromSidebar(ToolWindow.PROJECT)
    val buttons = toolWindowButtons(emptyList(), removed)
    assertEquals(listOf("Project"), buttons.more.map { it.id })
    assertEquals(null, buttons.byPlace[Place.LEFT_TOP])

    val back = toolWindowButtons(emptyList(), removed.shown(ToolWindow.PROJECT))
    assertEquals(listOf("Project"), back.byPlace[Place.LEFT_TOP]?.map { it.id })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/483
   *
   * The ⋮ menu of a window ends with a separator and Remove from Sidebar, after Resize
   * (`ToolWindowImpl.GearActionGroup.getChildren`).
   */
  @Test
  fun theWindowMenuEndsWithRemoveFromSidebar() {
    var removed = 0
    val menu =
      windowMenu(
        Place.LEFT_TOP,
        maximized = false,
        onMove = {},
        onStretch = {},
        onMaximize = {},
        onRemove = { removed++ },
      )
    assertEquals(
      listOf("View Mode", "Move To", "Resize"),
      menu.take(3).map { (it as SubMenu).label },
    )
    assertEquals(MenuSeparator, menu[3])
    val last = menu.last() as MenuItem
    assertEquals("Remove from Sidebar", last.label)
    last.onClick()
    assertEquals(1, removed)
    assertEquals(5, menu.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/482
   *
   * A window that has had two tabs has Group Tabs before View Mode, checked while its tabs are one
   * drop-down (`ToggleContentUiTypeAction`); Project's are by default, Run's aren't.
   */
  @Test
  fun aWindowWithTabsCanGroupThem() {
    var layout: SavedLayout? = null
    val run = ToolWindow("Run", "Run", null, Place.BOTTOM_LEFT)
    fun menu() =
      windowMenu(
        run.place,
        maximized = false,
        onMove = {},
        onStretch = {},
        onMaximize = {},
        onRemove = {},
        grouped = layout.groupsTabs(run.id),
        onGroup = { layout = layout.groupingTabs(run, it) },
      )
    val item = menu().first() as MenuItem
    assertEquals("Group Tabs" to false, item.label to item.checked)
    item.onClick()
    val checked = menu().first() as MenuItem
    assertEquals(true, checked.checked)
    checked.onClick()
    assertEquals(false, layout.groupsTabs("Run"))
    assertEquals(true, layout.groupsTabs("Project"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/469
   *
   * ⋯ closes the left stripe's top part, after Structure's group when it has buttons
   * (ToolWindowToolbar.initMoreButton adds it to the top stripe's parent).
   */
  @Test
  fun moreGoesAfterTheWholeTopOfTheLeftStripe() {
    val backend =
      listOf(
        BackendToolWindow("Structure", "Structure", null, "LEFT", split = true),
        BackendToolWindow("Bookmarks", "Bookmarks", null, "LEFT"),
      )
    assertEquals(Place.LEFT_BOTTOM, toolWindowButtons(backend).morePlace())
    // Structure's button hidden: LEFT_BOTTOM is empty, so ⋯ follows Project.
    val hidden =
      SavedLayout(
        emptySet(),
        emptyMap(),
        emptyMap(),
        places = mapOf("Structure" to Place.LEFT_BOTTOM),
        hiddenButtons = setOf("Structure"),
      )
    assertEquals(Place.LEFT_TOP, toolWindowButtons(backend, hidden).morePlace())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1096
   *
   * The windows with a digit first, then by id; one that isn't available yet is grey.
   */
  @Test
  fun viewToolWindowsListsThemAll() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    try {
      val windows =
        listOf(
          BackendToolWindow("Problems View", "Problems", null, "BOTTOM"),
          BackendToolWindow("Database", "Database", null, "RIGHT"),
          BackendToolWindow("Commit", "Commit", null, "LEFT", available = false),
          BackendToolWindow("Structure", "Structure", null, "LEFT", split = true),
        )
      val chosen = mutableListOf<String>()
      val rows = toolWindowsMenu(toolWindowButtons(windows).all, windows) { chosen += it }
      assertEquals(
        listOf(
          "Commit ⌘0 (off)",
          "Project ⌘1",
          "Problems ⌘6",
          "Structure ⌘7",
          "Database",
          "Notifications",
          "Terminal ⌥F12",
        ),
        rows.map {
          listOfNotNull(it.label, it.shortcut, "(off)".takeUnless { _ -> it.enabled })
            .joinToString(" ")
        },
      )
      rows[2].onClick()
      assertEquals(listOf("ActivateProblemsViewToolWindow"), chosen)
    } finally {
      KeymapManager.loadState(null)
    }
  }
}
