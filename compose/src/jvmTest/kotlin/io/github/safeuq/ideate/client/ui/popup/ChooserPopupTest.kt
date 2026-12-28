package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performMultiModalInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import com.jetbrains.ide.model.uiautomation.BeBackendContextMenu
import com.jetbrains.ide.model.uiautomation.BeChangeOwnerSize
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeShowBorders
import com.jetbrains.ide.model.uiautomation.BeTextBox
import com.jetbrains.ide.model.uiautomation.BeTextBoxSettings
import com.jetbrains.ide.model.uiautomation.BeTreeConfiguration
import com.jetbrains.ide.model.uiautomation.BeTreeGrid
import com.jetbrains.ide.model.uiautomation.BeTreeGridLine
import com.jetbrains.ide.model.uiautomation.BeTreeSelection
import com.jetbrains.ide.model.uiautomation.ChildOffsetSize
import com.jetbrains.ide.model.uiautomation.DoubleClickBehavior
import com.jetbrains.ide.model.uiautomation.UpdateSourceTrigger
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.diffGrid
import io.github.safeuq.ideate.client.testing.showBackendPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A chooser popup of the backend, e.g. Go To > Test's "Choose Test for Square". */
@OptIn(ExperimentalTestApi::class)
class ChooserPopupTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/878
   *
   * A click on a row chooses it, as Enter does.
   */
  @Test
  fun aClickChoosesTheRow() {
    assertEquals(Outcome(listOf(SECOND), SECOND), after { row().performMouseInput { click() } })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/878
   *
   * A double click chooses once, not twice.
   */
  @Test
  fun aDoubleClickChoosesOnce() {
    val outcome = after { row().performMouseInput { doubleClick() } }
    assertEquals(Outcome(listOf(SECOND), SECOND), outcome)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/878
   *
   * A finger's tap chooses too.
   */
  @Test
  fun aTapChoosesTheRow() {
    assertEquals(Outcome(listOf(SECOND), SECOND), after { row().performTouchInput { click() } })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/878
   *
   * Enter chooses the selected row, as before.
   */
  @Test
  fun enterChoosesTheSelectedRow() {
    val outcome = after { onRoot().performKeyInput { pressKey(Key.Enter) } }
    assertEquals(Outcome(listOf(FIRST), FIRST), outcome)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/878
   *
   * With Shift held a click only selects.
   */
  @Test
  fun aShiftClickOnlySelects() {
    val outcome = after {
      row().performMultiModalInput { key { withKeyDown(Key.ShiftLeft) { mouse { click() } } } }
    }
    assertEquals(Outcome(emptyList(), SECOND), outcome)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/878
   *
   * A press on one row that ends on another, or on a text above the list, chooses nothing.
   */
  @Test
  fun aDragToAnotherRowChoosesNothing() {
    val outcome =
      after(above = BeLabel(false).also { it.text.set(TITLE) }) {
        row().performMouseInput {
          moveTo(center)
          press()
          moveBy(Offset(0f, -height.toFloat()))
          release()
        }
        onNodeWithText(TITLE).performMouseInput { click(Offset(20f, 6f)) }
      }
    assertEquals(Outcome(emptyList(), FIRST), outcome)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/878
   *
   * A list that allows several selected rows, as Go To > Test's, chooses on a plain click too.
   */
  @Test
  fun aClickInAListOfSeveralChoicesChooses() {
    val outcome = after(BeTreeSelection.Multi) { row().performMouseInput { click() } }
    assertEquals(Outcome(listOf(SECOND), SECOND), outcome)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/878
   *
   * The kinds under a name field (New > Java Class) are only selected by a click.
   */
  @Test
  fun aListUnderANameFieldOnlySelects() {
    val name = BeTextBox(BeTextBoxSettings(UpdateSourceTrigger.TextChanged))
    val outcome = after(above = name) { row().performMouseInput { click() } }
    assertEquals(Outcome(emptyList(), SECOND), outcome)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/976
   *
   * The title is in the middle, and the list follows it at once, after the title's own 10.
   */
  @Test
  fun theTitleIsInTheMiddle() {
    after(title = TITLE) {
      val title = onNodeWithText(TITLE, useUnmergedTree = true).getUnclippedBoundsInRoot()
      val row = onNodeWithText(FIRST).getUnclippedBoundsInRoot()
      assertEquals(300f, ((title.left + title.right) / 2).value, 1f)
      assertEquals(10f, (row.top - title.bottom).value, 1f)
    }
  }

  /** The selected row at each choice the backend got, and the row selected at the end. */
  private data class Outcome(val chosen: List<String>, val selected: String?)

  private fun ComposeUiTest.row() = onNodeWithText(SECOND)

  private fun after(
    selection: BeTreeSelection = BeTreeSelection.Single,
    above: BeControl? = null,
    title: String? = null,
    act: ComposeUiTest.() -> Unit,
  ): Outcome {
    val lines =
      listOf(FIRST, SECOND).map { text ->
        BeTreeGridLine(listOf(BeLabel(false).also { it.text.set(text) }))
      }
    fun selected() =
      listOf(FIRST, SECOND).zip(lines).singleOrNull { it.second.isSelected.value }?.first
    val chosen = CopyOnWriteArrayList<String>()
    val session = fakeBackend.run {
      lateinit var shown: BeAbstractPopup
      backend { protocol -> protocol.addSolution(1, "/work/alpha") }
      settle()
      val opened = session("/work/alpha")
      settle()
      backend { protocol ->
        val root = BeTreeGridLine(emptyList()).also { it.children.addAll(lines) }
        lines.first().isSelected.set(true)
        val grid = BeTreeGrid(root, configuration(selection))
        val content = if (above == null) grid else diffGrid(above, grid)
        val project = protocol.addSolution(7, "/work/project7").projectId
        shown =
          protocol.showBackendPopup(7, project, content, null, closeOnEnter = true, title = title)
        shown.accept.advise(Lifetime.Eternal) { chosen += selected().toString() }
      }
      settle()
      backend { shown.loaded.fire(Unit) }
      settle()
      opened
    }
    showUi(
      600,
      400,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          BackendPopups(state.backendPopups, session)
        }
      },
    ) {
      waitUntil { session.state.value.backendPopups.size == 1 }
      waitForIdle()
      act()
      waitForIdle()
      fakeBackend.settle()
    }
    lateinit var outcome: Outcome
    fakeBackend.backend { outcome = Outcome(chosen.toList(), selected()) }
    fakeBackend.settle()
    return outcome
  }

  private fun configuration(selection: BeTreeSelection) =
    BeTreeConfiguration(
      emptyList(),
      selection,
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
    )

  private companion object {
    const val TITLE = "Choose Test for Square"
    const val FIRST = "SquareTest"
    const val SECOND = "Create New Test…"
  }
}
