package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeBackendContextMenu
import com.jetbrains.ide.model.uiautomation.BeChangeOwnerSize
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeControlSizeCustom
import com.jetbrains.ide.model.uiautomation.BeControlSizePredefined
import com.jetbrains.ide.model.uiautomation.BeControlSizeType
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeShowBorders
import com.jetbrains.ide.model.uiautomation.BeSize
import com.jetbrains.ide.model.uiautomation.BeTextBox
import com.jetbrains.ide.model.uiautomation.BeTextBoxSettings
import com.jetbrains.ide.model.uiautomation.BeTreeConfiguration
import com.jetbrains.ide.model.uiautomation.BeTreeGrid
import com.jetbrains.ide.model.uiautomation.BeTreeGridLine
import com.jetbrains.ide.model.uiautomation.BeTreeSelection
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.ide.model.uiautomation.ChildOffsetSize
import com.jetbrains.ide.model.uiautomation.DoubleClickBehavior
import com.jetbrains.ide.model.uiautomation.UpdateSourceTrigger
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxSize
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.diffGrid
import io.github.safeuq.ideate.client.testing.showBackendPopup
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** What Ideate shows of a popup the backend sends as a `BeControl` tree ([BackendPopups]). */
class BackendPopupContentTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /** The items of a popup holding [content], once the backend fired its `loaded`. */
  private fun itemsOf(
    content: (com.jetbrains.rd.framework.IProtocol) -> BeControl,
  ): List<PopupItem> {
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      popup = protocol.showBackendPopup(7, project, content(protocol), null)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { popup.loaded.fire(Unit) }
    fakeBackend.settle()
    return session.state.value.backendPopups.single().items
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/25
   *
   * New ▸ File's popup shows its name field and the backend's "already exists" hint (a Lux panel).
   */
  @Test
  fun aNamePopupShowsItsFieldAndItsHint() {
    val items = itemsOf { protocol ->
      protocol.addLuxPanel(9)
      diffGrid(BeTextBox(BeTextBoxSettings(UpdateSourceTrigger.TextChanged)), BeneluxView(9))
    }
    assertEquals(
      listOf("PopupTextField", "PopupLux"),
      items.map { it::class.simpleName },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/686
   *
   * The popup with a narrow toolbar's hidden buttons first asks for 70, then the backend makes it
   * 434 wide (`ActionToolbarImpl.adjustContainerWindowSize`). It keeps that size until the backend
   * asks for the panel's own size again.
   */
  @Test
  fun aPaintedPopupTakesTheSizeTheBackendGivesIt() {
    lateinit var popup: BeAbstractPopup
    lateinit var panel: LxPanel
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      panel = protocol.addLuxPanel(9)
      popup = protocol.showBackendPopup(7, project, BeneluxView(9), null, focused = false)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun widthAfter(change: () -> Unit): Int {
      fakeBackend.backend { change() }
      fakeBackend.settle()
      return (session.state.value.backendPopups.single().items.single() as PopupLux).surface.width
    }
    val content = BeSize(BeControlSizeType.FIT_TO_CONTENT, 1)
    val widths =
      listOf(
        widthAfter {
          panel.preferredSize.set(LxSize(70, 34))
          popup.loaded.fire(Unit)
        },
        widthAfter { popup.resize.fire(BeControlSizeCustom(434, 34)) },
        widthAfter { panel.preferredSize.set(LxSize(80, 34)) },
        widthAfter { popup.resize.fire(BeControlSizePredefined(content, content)) },
      )
    assertEquals(listOf(70, 434, 434, 80), widths)
    assertEquals(80, panel.size.valueOrNull?.width, "the panel is told its size")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/28
   *
   * New ▸ Java Class shows the kinds (a `BeTreeGrid`) under the name field, one row each.
   */
  @Test
  fun theJavaClassKindsShowAsAList() {
    val items = itemsOf {
      val kinds = BeTreeGridLine(emptyList())
      for (kind in listOf("Class", "Interface")) {
        kinds.children.add(BeTreeGridLine(listOf(BeLabel(false).apply { text.set(kind) })))
      }
      diffGrid(BeTextBox(BeTextBoxSettings(UpdateSourceTrigger.TextChanged)), treeOf(kinds))
    }
    val list = items.filterIsInstance<PopupList>().single()
    assertEquals(listOf("Class", "Interface"), list.rows.map { it.text })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/967
   *
   * The rows of a chooser popup (Go To > Implementation) also come again once their names are
   * there; the row the backend selects is found among the new ones.
   */
  @Test
  fun aChoosersRowsComeAgain() {
    val root = BeTreeGridLine(emptyList())
    fun line(name: String) = BeTreeGridLine(listOf(BeLabel(false).apply { text.set(name) }))
    val items = itemsOf {
      repeat(2) { root.children.add(line("Loading…")) }
      treeOf(root)
    }
    val list = items.filterIsInstance<PopupList>().single()
    fakeBackend.backend {
      root.children.clear()
      root.children.add(line("Circle"))
      root.children.add(line("Square").also { it.isSelected.set(true) })
    }
    fakeBackend.settle()
    val deadline = System.nanoTime() + 5_000_000_000
    while (list.selected != 1 && System.nanoTime() < deadline) Thread.sleep(5)
    assertEquals(listOf("Circle", "Square"), list.rows.map { it.text })
    assertEquals(1, list.selected)
  }

  private fun treeOf(root: BeTreeGridLine) =
    BeTreeGrid(
      root,
      BeTreeConfiguration(
        emptyList(),
        BeTreeSelection.Single,
        false,
        ChildOffsetSize.DEFAULT,
        false,
        false,
        BeShowBorders.All,
        false,
        BeBackendContextMenu(""),
        false,
        DoubleClickBehavior.DEFAULT_IDE,
        0,
        BeChangeOwnerSize.NONE,
      ),
    )
}
