package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.BackendToolWindow
import io.github.safeuq.ideate.client.session.SavedLayout
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which of the backend's tool windows get a bar button, in which place, and which go under ⋯. */
class ToolWindowButtonsTest {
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
        Place.RIGHT_TOP to listOf("Database"),
      ),
      buttons.byPlace.mapValues { (_, group) -> group.map { it.id } },
    )
    assertEquals(listOf("Bookmarks", "Coverage"), buttons.more.map { it.id })
  }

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
        Place.RIGHT_TOP to listOf("Database"),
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
        Place.RIGHT_TOP to listOf("Database"),
      ),
      ids(toolWindowButtons(backend)),
    )
  }

  @Test
  fun eachLayoutKeepsItsOwnRule() {
    val database = ToolWindow("Database", "Database", null, Place.RIGHT_TOP)
    val terminal = ToolWindow("Terminal", "Terminal", null, Place.BOTTOM_LEFT)
    fun ids(state: ToolWindowState) = Place.entries.mapNotNull { state.open[it]?.id }

    // Desktop: both side panes and the bottom area stay open together.
    val wide = ToolWindowState()
    wide.open(ToolWindow.STRUCTURE, ScreenLayout.WIDE)
    wide.open(terminal, ScreenLayout.WIDE)
    assertEquals(listOf("Project", "Structure", "Terminal"), ids(wide))
    wide.open(database, ScreenLayout.WIDE)
    assertEquals(listOf("Project", "Structure", "Terminal", "Database"), ids(wide))
    wide.fit(ScreenLayout.WIDE)
    assertEquals(listOf("Project", "Structure", "Terminal", "Database"), ids(wide))

    // Phone sideways: one tool window.
    val compact = ToolWindowState()
    compact.open(terminal, ScreenLayout.COMPACT)
    assertEquals(listOf("Terminal"), ids(compact))

    // Phone upright: everything stays; a rotation to sideways keeps the first.
    val portrait = ToolWindowState()
    portrait.open(ToolWindow.STRUCTURE, ScreenLayout.PORTRAIT)
    portrait.open(database, ScreenLayout.PORTRAIT)
    assertEquals(listOf("Project", "Structure", "Database"), ids(portrait))
    portrait.fit(ScreenLayout.COMPACT)
    assertEquals(listOf("Project"), ids(portrait))

    // A tapped open window closes; an emptied side opens its last windows again.
    portrait.toggle(ToolWindow.PROJECT, ScreenLayout.PORTRAIT)
    assertEquals(emptyList(), ids(portrait))
    assertEquals(true, portrait.reopen(Side.LEFT))
    assertEquals(listOf("Project", "Structure"), ids(portrait))
  }

  @Test
  fun aHiddenButtonGoesUnderMoreAndAPlacedOneOnTheBar() {
    val backend =
      listOf(
        BackendToolWindow("Database", "Database", null, "RIGHT"),
        BackendToolWindow("Learn", "Learn", null, "LEFT"),
      )
    // Database's button hidden in JetBrains Client; Learn added to the bar (it has an order).
    val saved =
      SavedLayout(
        visible = emptySet(),
        unifiedWeights = emptyMap(),
        sideWeights = emptyMap(),
        orders = mapOf("Learn" to 2),
        hiddenButtons = setOf("Database"),
      )
    val buttons = toolWindowButtons(backend, saved)
    assertEquals(listOf("Database"), buttons.more.map { it.id })
    // A saved order comes before windows without one.
    assertEquals(listOf("Learn", "Project"), buttons.byPlace[Place.LEFT_TOP]?.map { it.id })
  }
}
