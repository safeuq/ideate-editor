package io.github.safeuq.ideate.client.session

import androidx.compose.ui.unit.IntRect
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.ComponentId
import com.jetbrains.ide.model.uiautomation.DialogResult
import com.jetbrains.ide.model.uiautomation.UIElementId
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BeComponentAnchor
import com.jetbrains.rd.ide.model.BeListPopupLine
import com.jetbrains.rd.ide.model.BePopupPositionComponentContext
import com.jetbrains.rd.ide.model.BePopupPositionScreenPointContext
import com.jetbrains.rd.ide.model.BePopupRelativePoint
import com.jetbrains.rd.ide.model.CustomWidgetModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RectangleModel
import com.jetbrains.rd.ide.model.WizardPopupContent
import com.jetbrains.rd.ide.model.statusBarModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.showBackendListPopup
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.SubMenu
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * A choice in a list popup of the backend's ([BackendPopups]), e.g. New ▾ on the welcome project.
 */
class BackendListPopupTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /** The run widget's ⋮. */
  private val moreButton = IntRect(285, 5, 315, 35)

  /** What the backend answered for a ⋮ at 1090..1124: a point far outside the button. */
  private fun atTheButton() = BePopupPositionScreenPointContext(2165, 41)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1035
   *
   * In an HTML file the rows of Alt+Enter's list are plain `BeListPopupLine`s. The backend sends
   * the list while the action runs; a list that comes without it has no intentions.
   */
  @Test
  fun everyRowOfTheListAltEnterAskedForIsAnIntention() {
    lateinit var newMenu: BeAbstractPopup
    lateinit var project: RdProjectId
    fakeBackend.backend { protocol ->
      project = protocol.addSolution(1, "/home/demo").projectId
      protocol.recordActionCalls(CopyOnWriteArrayList())
      newMenu = protocol.showBackendListPopup(7, project, "New", "File")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { newMenu.loaded.fire(Unit) }
    fakeBackend.settle()
    session.runToolbarAction("ShowIntentionActions")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.showBackendListPopup(8, project, "", "Remove tag").loaded.fire(Unit)
    }
    fakeBackend.settle()
    val rows = session.state.value.backendPopups.flatMap { (it.items.single() as PopupList).rows }
    assertEquals(
      mapOf("File" to false, "Remove tag" to true),
      rows.associate { it.text to it.isIntention },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/69
   *
   * A chosen row fires its signal and leaves the result to the backend; once the backend closes the
   * popup, the client removes it from `activePopups`, which is when the backend runs the action.
   */
  @Test
  fun aChoiceRunsOnceTheBackendClosesThePopup() {
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      popup = protocol.showBackendListPopup(7, project, "New", "File", "Markdown File")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val chosen = mutableListOf<Int>()
    fakeBackend.backend {
      val lines = (popup.content as WizardPopupContent).step.items
      lines.forEachIndexed { index, line ->
        (line as BeListPopupLine).signal.advise(Lifetime.Eternal) { chosen += index }
      }
      popup.loaded.fire(Unit)
    }
    fakeBackend.settle()
    val list = session.state.value.backendPopups.single().items.single() as PopupList
    session.popupSelect(list, list.rows.single { it.text == "Markdown File" })
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      assertEquals(listOf(1), chosen)
      assertNotEquals(DialogResult.OK, popup.result.valueOrNull, "the backend sets the result")
      assertTrue(7 in protocol.uIAutomationInteractionModel.activePopups)
      popup.result.set(DialogResult.CLOSE)
    }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      assertFalse(7 in protocol.uIAutomationInteractionModel.activePopups, "the action runs now")
    }
    assertEquals(emptyList(), session.state.value.backendPopups)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/967
   *
   * Related Symbol's list comes with "Loading…" in every row. When the names are there the backend
   * clears the list and sends every row again; the selected place stays, and a choice is the new
   * row's.
   */
  @Test
  fun rowsTheBackendSendsAgainReplaceTheOldOnes() {
    lateinit var popup: BeAbstractPopup
    val chosen = CopyOnWriteArrayList<String>()
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      popup = protocol.showBackendListPopup(7, project, "Choose Target", "Loading…", "Loading…")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { popup.loaded.fire(Unit) }
    fakeBackend.settle()
    val list = session.state.value.backendPopups.single().items.single() as PopupList
    list.move(1)
    fakeBackend.backend {
      val items = (popup.content as WizardPopupContent).step.items
      items.clear()
      for (name in listOf("ShapeTest", "ShapeSidesTest")) {
        val line = BeListPopupLine(false, listOf(BeLabel(false).also { it.text.set(name) }))
        items.add(line)
        line.signal.advise(Lifetime.Eternal) { chosen += name }
      }
    }
    fakeBackend.settle()
    val deadline = System.nanoTime() + 5_000_000_000
    while (list.rows.any { it.text == "Loading…" } && System.nanoTime() < deadline) Thread.sleep(5)
    assertEquals(listOf("ShapeTest", "ShapeSidesTest"), list.rows.map { it.text })
    assertEquals(1, list.selected)
    session.popupSelect(list, list.rows[list.selected])
    fakeBackend.settle()
    assertEquals(listOf("ShapeSidesTest"), chosen.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/518
   *
   * On a phone held upright the run widget's ⋮ popup ends with a row of the client's own (Backend
   * Status Details). Only the popup the backend places at the click gets it; a choice closes the
   * popup and sends the backend no choice.
   */
  @Test
  fun thePopupOfAToolbarButtonEndsWithTheClientsRow() {
    lateinit var other: BeAbstractPopup
    lateinit var more: BeAbstractPopup
    lateinit var next: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      other = protocol.showBackendListPopup(7, project, "Other", "First")
      more = protocol.showBackendListPopup(8, project, "", "Edit…", position = atTheButton())
      next = protocol.showBackendListPopup(9, project, "", "Second", position = atTheButton())
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    var opened = 0
    session.runToolbarAction(
      MORE_RUN_ACTIONS,
      moreButton,
      clientRow = PopupRow(null, "Backend Status Details") { opened++ },
    )
    fakeBackend.settle()
    fakeBackend.backend { listOf(other, more, next).forEach { it.loaded.fire(Unit) } }
    fakeBackend.settle()
    fun lists() = session.state.value.backendPopups.map { it.items.single() as PopupList }
    assertEquals(
      listOf(listOf("First"), listOf("Edit…", "Backend Status Details"), listOf("Second")),
      lists().map { list -> list.rows.map { it.text } },
    )
    fakeBackend.backend { next.result.set(DialogResult.CLOSE) }
    fakeBackend.settle()
    val list = lists().last()
    session.popupSelect(list, list.rows.last())
    fakeBackend.settle()
    assertEquals(1, opened)
    assertEquals(listOf(listOf("First")), lists().map { each -> each.rows.map { it.text } })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/592
   *
   * An empty menu is IntelliJ's one row "Nothing here". Beside the client's own row that is wrong;
   * without one it stays.
   */
  @Test
  fun anEmptyMenuWithTheClientsRowHasNoFiller() {
    lateinit var popups: List<BeAbstractPopup>
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      popups =
        (8..9).map {
          protocol.showBackendListPopup(it, project, "", "Nothing here", position = atTheButton())
        }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.runToolbarAction(
      MORE_RUN_ACTIONS,
      moreButton,
      clientRow = PopupRow(null, "Backend Status Details") {},
    )
    fakeBackend.settle()
    fakeBackend.backend { popups.forEach { it.loaded.fire(Unit) } }
    fakeBackend.settle()
    assertEquals(
      listOf(listOf("Backend Status Details"), listOf("Nothing here")),
      session.state.value.backendPopups.map { popup ->
        (popup.items.single() as PopupList).rows.map { it.text }
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/544
   *
   * The backend's popup takes a while (5 s after a connect). A second click on its button in that
   * time closes it as soon as it comes and asks for no other; a third one keeps it.
   */
  @Test
  fun aSecondClickBeforeThePopupComesClosesIt() {
    for (clicks in 1..3) FakeBackend().use { backend ->
      lateinit var popup: BeAbstractPopup
      val calls = CopyOnWriteArrayList<RdCallActionRequest>()
      backend.backend { protocol ->
        val project = protocol.addSolution(1, "/home/demo").projectId
        protocol.recordActionCalls(calls)
        popup = protocol.showBackendListPopup(8, project, "", "Edit…", position = atTheButton())
      }
      backend.settle()
      val session = backend.session("/home/demo")
      backend.settle()
      repeat(clicks) { session.runToolbarAction(MORE_RUN_ACTIONS, moreButton) }
      backend.settle()
      assertEquals(1, calls.size, "$clicks clicks asked for ${calls.size} popups")
      backend.backend { popup.loaded.fire(Unit) }
      backend.settle()
      val stays = clicks != 2
      assertEquals(
        listOfNotNull(moreButton.takeIf { stays }),
        session.state.value.backendPopups.map { it.button },
        "after $clicks clicks",
      )
      backend.backend { protocol ->
        assertEquals(stays, 8 in protocol.uIAutomationInteractionModel.activePopups)
      }
      // The popup has come, so the next click asks again.
      session.runToolbarAction(MORE_RUN_ACTIONS, moreButton)
      backend.settle()
      assertEquals(2, calls.size)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/572
   *
   * The status bar's popups belong to their widget too, whichever button was clicked before: LF's
   * used to go to the project widget and came back on the second click. A widget that may open no
   * popup, as Position (its dialog), gets every click.
   */
  @Test
  fun aStatusBarPopupBelongsToItsWidget() {
    val project = IntRect(199, 5, 304, 35)
    val lineSeparator = IntRect(1000, 771, 1031, 800)
    fun ownedBy(id: ComponentId) =
      BePopupPositionComponentContext(
        BePopupRelativePoint(
          id,
          BeComponentAnchor.TOP_LEFT,
          BeComponentAnchor.TOP_LEFT,
          null,
          null,
        ),
        BePosition.DEFAULT,
      )
    val lineSeparatorClicks = CopyOnWriteArrayList<RectangleModel>()
    val positionClicks = CopyOnWriteArrayList<RectangleModel>()
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      for ((id, clicks) in
        listOf("LineSeparator" to lineSeparatorClicks, "Position" to positionClicks)) {
        val widget = CustomWidgetModel(BeLabel(false).also { it.text.set(id) }, "ANY")
        solution.statusBarModel.id2Widgets[id] = widget
        widget.click.advise(Lifetime.Eternal) { clicks += it }
      }
      popup =
        protocol.showBackendListPopup(
          9,
          solution.projectId,
          "Line Separator",
          "CRLF",
          position = ownedBy(UIElementId("LineSeparator")),
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.projectWidgetClicked(project)
    repeat(2) { session.clickStatusWidget("Position", IntRect(960, 771, 1000, 800)) }
    repeat(3) { session.clickStatusWidget("LineSeparator", lineSeparator) }
    fakeBackend.settle()
    assertEquals(2, positionClicks.size)
    assertEquals(1, lineSeparatorClicks.size, "clicked again before the popup came")
    fakeBackend.backend { popup.loaded.fire(Unit) }
    fakeBackend.settle()
    val shown = session.state.value.backendPopups.single()
    assertEquals(lineSeparator to true, shown.button to shown.aboveButton)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/677
   *
   * Navigate | Line:Column… (and ⌘L) opens the dialog that a click on the status bar's Position
   * opens. The row was greyed and the key did nothing. Without an open file it stays greyed.
   */
  @Test
  fun goToLineClicksThePosition() {
    val clicks = CopyOnWriteArrayList<RectangleModel>()
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      val position = CustomWidgetModel(BeLabel(false).also { it.text.set("1:1") }, "ANY")
      solution.statusBarModel.id2Widgets["Position"] = position
      position.click.advise(Lifetime.Eternal) { clicks += it }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val row =
      session
        .withClientRows(listOf(SubMenu("Navigate", listOf(MenuItem("Text…")))))
        .single { it.label == "Navigate" }
        .entries
        .filterIsInstance<MenuItem>()
        .single { it.label == "Line:Column…" }
    assertEquals(false, row.enabled)
    row.onClick()
    assertEquals(ClientSession.GOTO_LINE, session.state.value.chosenAction)
    session.goToLine()
    fakeBackend.settle()
    assertEquals(1, clicks.size)
  }
}
