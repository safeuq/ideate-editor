package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.PrivateText
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager.FACTORY_DEFAULT
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.Place
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.ToolWindow
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bug: https://github.com/safeuq/ideate-editor/issues/731 — the named tool window layouts. */
class ToolWindowDefaultLayoutManagerTest {
  private val manager = ToolWindowDefaultLayoutManager
  private val folder: File = Files.createTempDirectory("ideate").toFile()
  private val stored =
    object : StoredText {
      var text: String? = null

      override fun read() = text

      override fun write(text: String) {
        this.text = text
      }
    }

  @BeforeTest
  fun start() {
    manager.loadState(null)
    manager.storage = stored
  }

  @AfterTest
  fun reset() {
    manager.storage = null
    manager.loadState(null)
    folder.deleteRecursively()
  }

  private fun layout(vararg windows: ToolWindowDescriptor) =
    ToolWindowLayoutDescriptor(windows.toList())

  /** A folder as `IntelliJIdea2026.3` with [json] in its window.layouts.xml. */
  private fun productFolder(json: String): File {
    val file = File(folder, "options/window.layouts.xml")
    file.parentFile.mkdirs()
    file.writeText(
      """<application><component name="ToolWindowLayout"><![CDATA[$json]]></component></application>""",
    )
    return file
  }

  private val review =
    """{"activeLayoutName": "Review", "layouts": {
       "Custom": {"v2": [{"id": "Project", "order": 0, "contentUiType": "COMBO", "weight": 0.25}]},
       "Review": {"v2": [
         {"id": "Commit", "anchor": "RIGHT", "isVisible": true, "weight": 0.4, "newField": 1},
         {"id": "Run", "anchor": "BOTTOM", "isSplit": true, "type": "FLOATING",
          "floatingBounds": [1, 2, 3, 4]}],
         "unifiedWeights": {"left": 0.2, "right": 0.3}}}}"""

  /** IntelliJ's file counts until the first change, which copies all of it; it stays untouched. */
  @Test
  fun theFirstChangeCopiesIntelliJsLayouts() {
    val file = productFolder(review)
    val before = file.readText()
    val workspace = JetBrainsWorkspace(listOf(folder), folder)
    manager.loadState(null, workspace::toolWindowLayouts)
    assertEquals("Review", manager.state.activeLayoutName)
    assertEquals(listOf("Custom", "Review"), manager.layoutNames)
    assertNull(stored.text)

    manager.renameLayout("Custom", "Mine")
    assertEquals(before, file.readText())
    file.writeText(before.replace("Review", "Later"))
    manager.loadState(stored.text, workspace::toolWindowLayouts)
    assertEquals(listOf("Mine", "Review"), manager.layoutNames)
    assertEquals("FLOATING", manager.activeLayout.v2.last().type)
  }

  /** No file, or one that can't be read: the standard layout, and nothing is written. */
  @Test
  fun anUnreadableFileGivesTheStandardLayout() {
    productFolder("{\"layouts\": 7}")
    for (roots in listOf(listOf(folder), emptyList())) {
      manager.loadState("{ broken", JetBrainsWorkspace(roots, folder)::toolWindowLayouts)
      assertEquals(FACTORY_DEFAULT, manager.activeLayout)
      assertEquals(listOf("Custom"), manager.layoutNames)
    }
    assertNull(stored.text)
  }

  /** A write that fails leaves the layouts of the last one. */
  @Test
  fun aFailedWriteKeepsTheOldFile() {
    val file = File(folder, "tool-window-layouts.json")
    manager.storage = PrivateText(file)
    manager.setLayout("Review", layout(ToolWindowDescriptor("Commit")))
    val before = file.readText()
    // In the way of the text that is written beside the file first.
    File(folder, "tool-window-layouts.json.new/x").mkdirs()
    manager.setLayout("Second", layout(ToolWindowDescriptor("Run")))
    assertEquals(before, file.readText())
    manager.loadState(file.readText())
    assertEquals(listOf("Custom", "Review"), manager.layoutNames)
  }

  @Test
  fun savingMakesALayoutTheActiveOneWhichCannotBeDeleted() {
    manager.setLayout("Review", layout(ToolWindowDescriptor("Commit")))
    assertEquals("Review", manager.state.activeLayoutName)
    assertFailsWith<IllegalArgumentException> { manager.deleteLayout("Review") }
    manager.renameLayout("Review", "Reading")
    assertEquals("Reading", manager.state.activeLayoutName)
    manager.deleteLayout("Custom")
    assertEquals(listOf("Reading"), manager.layoutNames)
  }

  /**
   * A window the layout doesn't list gets its standard place (Terminal); one the standard doesn't
   * list either, as Documentation, closes and loses its button.
   */
  @Test
  fun windowsTheLayoutDoesNotList() {
    manager.setLayout(
      "Review",
      layout(
        ToolWindowDescriptor(
          "Project",
          anchor = ToolWindowDescriptor.Anchor.RIGHT,
          isVisible = true,
          weight = 0.4f,
        ),
      ),
    )
    val documentation = ToolWindow("Documentation", "Documentation", null, Place.RIGHT_TOP)
    val terminal = ToolWindow("Terminal", "Terminal", null, Place.LEFT_TOP)
    val now =
      SavedLayout(
        visible = setOf("Documentation", "Terminal"),
        unifiedWeights = emptyMap(),
        sideWeights = emptyMap(),
        places = mapOf("Documentation" to Place.RIGHT_TOP, "Terminal" to Place.LEFT_TOP),
      )
    val shown = manager.layoutFor(listOf(ToolWindow.PROJECT, documentation, terminal), now)
    assertEquals(setOf("Project"), shown.visible)
    assertEquals(Place.RIGHT_TOP, shown.places["Project"])
    assertEquals(Place.BOTTOM_LEFT, shown.places["Terminal"])
    assertEquals(setOf("Documentation"), shown.hiddenButtons)
    assertEquals(0.4f, shown.unifiedWeights["right"])
  }

  /** What Ideate can't show stays when a layout is saved over. */
  @Test
  fun aFloatingWindowsBoundsStay() {
    manager.loadState(review)
    val saved =
      manager.layoutFor(emptyList(), null).copy(visible = setOf("Run"), windowWeights = emptyMap())
    val run = manager.descriptorOf(saved).v2.first { it.id == "Run" }
    assertEquals("FLOATING", run.type)
    assertEquals(listOf(1, 2, 3, 4), run.floatingBounds)
    assertTrue(run.isVisible)
    assertEquals(Place.BOTTOM_RIGHT, run.place)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/507 — a new project's first file. */
  @Test
  fun aNewProjectGetsTheActiveLayoutAndAnOldOneKeepsItsOwn() {
    val workspace = JetBrainsWorkspace(emptyList(), folder)
    val phone = SavedLayout(setOf("Project"), emptyMap(), emptyMap())
    workspace.saveLayout("old", phone)
    val old = workspace.readLayout("old")
    assertNull(manager.layoutForNewProject())

    manager.loadState(review)
    assertEquals(setOf("Commit"), manager.layoutForNewProject()?.visible)
    workspace.saveLayout("new", phone.copy(visible = emptySet()))
    val new = workspace.readLayout("new")!!
    assertEquals(setOf("Commit"), new.visible)
    assertEquals(mapOf("Commit" to Place.RIGHT_TOP, "Run" to Place.BOTTOM_RIGHT), new.places)
    assertEquals(mapOf("left" to 0.2f, "right" to 0.3f), new.unifiedWeights)
    workspace.saveLayout("old", phone)
    assertEquals(old, workspace.readLayout("old"))
  }

  /** The current layout can be restored and saved over, another one applied and deleted. */
  @Test
  fun theMenu() {
    manager.loadState(review)
    val ran = mutableListOf<String>()
    val menu = LayoutsMenu.menu(enabled = true, run = ran::add)
    fun rows(menu: SubMenu) =
      menu.entries.map {
        when (it) {
          is MenuItem -> (if (it.checked == true) "✓" else "") + it.label
          is SubMenu -> (if (it.checked) "✓" else "") + it.label
          else -> "-"
        }
      }
    assertEquals(
      listOf("Default", "-", "Custom", "✓Review", "-", "Save Current Layout as New…"),
      rows(menu),
    )
    val (custom, current) = menu.entries.filterIsInstance<SubMenu>()
    assertEquals(listOf("Apply", "Rename", "-", "Delete…"), rows(custom))
    assertEquals(listOf("Restore", "Save Changes", "Rename", "-", "Delete…"), rows(current))
    assertFalse((current.entries.last() as MenuItem).enabled)
    (custom.entries.first() as MenuItem).onClick()
    assertEquals(listOf("ideate.layout.apply:Custom"), ran)
    assertContains(LayoutsMenu.clientActions().map { it.actionId }, "RestoreDefaultLayout")
  }
}
