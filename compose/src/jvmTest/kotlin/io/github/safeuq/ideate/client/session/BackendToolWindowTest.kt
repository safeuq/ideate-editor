package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeTab
import com.jetbrains.ide.model.uiautomation.BeTabbedControl
import com.jetbrains.ide.model.uiautomation.BeToolWindow
import com.jetbrains.ide.model.uiautomation.BeToolWindowState
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addToolWindow
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The backend's tool windows ([BackendToolWindowViews]) shown and hidden from either side. */
class BackendToolWindowTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/105
   *
   * Closing the last tab of Build makes the backend hide the window (IntelliJ's
   * `ToolWindowContentUi.contentRemoved`); the window on screen collapses too.
   */
  @Test
  fun theBackendHidingAShownWindowHidesIt() {
    lateinit var build: BeToolWindow
    fakeBackend.backend { protocol ->
      build = addToolWindow(protocol.addSolution(1, "/home/demo"), "Build")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.setBackendToolWindowsShown(setOf("Build"))
    fakeBackend.settle()
    fakeBackend.backend { build.state.set(BeToolWindowState.Hidden) }
    fakeBackend.settle()
    val request = session.state.value.toolWindowsState.showRequest
    assertEquals("Build" to false, request?.let { it.windowId to it.show }, "request $request")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/787
   *
   * Of the tabs A to D, B can't be closed. The selected tab stays when others are closed; when it
   * goes itself, the one before it follows (`ContentManagerImpl.doRemoveContent`). Close Other Tabs
   * names the tab to select.
   */
  @Test
  fun closingTabsSelectsAsIntelliJDoes() {
    lateinit var find: BeToolWindow
    fakeBackend.backend { protocol ->
      find = addToolWindow(protocol.addSolution(1, "/home/demo"), "Find")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun close(indices: List<Int>, shown: Int, selected: Int? = null): String {
      fakeBackend.backend {
        find.content.tabs.clear()
        for (name in "ABCD") {
          val label = BeLabel(false).also { it.text.value = "$name" }
          find.content.tabs.add(BeTab(label, BeLabel(false), name != 'B'))
        }
        find.content.selectedIndex.set(shown)
      }
      fakeBackend.settle()
      session.closeBackendTabs("Find", indices, selected)
      fakeBackend.settle()
      lateinit var left: String
      fakeBackend.backend {
        val names = find.content.tabs.map { it.tabName.text.value }
        left = names.joinToString("") + " " + names[find.content.selectedIndex.valueOrNull!!]
      }
      fakeBackend.settle()
      return left
    }
    assertEquals("BCD D", close(listOf(0), shown = 3))
    assertEquals("ABD D", close(listOf(2), shown = 3))
    assertEquals("ABC C", close(listOf(3), shown = 3))
    assertEquals("BCD B", close(listOf(0), shown = 0))
    assertEquals("B B", close(listOf(0, 2, 3), shown = 3))
    assertEquals("BC C", close(listOf(0, 3), shown = 3, selected = 2))
    assertEquals("ABCD A", close(listOf(1), shown = 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/802
   *
   * The pin reaches the backend, and what shows is the backend's value: a pin it sets, or takes
   * back, shows too. After a new search a pinned tab stays beside the new one
   * (`UsageViewContentManagerImpl.addContent`); one that isn't pinned is replaced. A pinned tab can
   * be closed.
   */
  @Test
  fun aTabsPinIsTheBackends() {
    lateinit var find: BeToolWindow
    fakeBackend.backend { protocol ->
      find = addToolWindow(protocol.addSolution(1, "/home/demo"), "Find")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun backend(change: BeTabbedControl.() -> Unit) {
      fakeBackend.backend { find.content.change() }
      fakeBackend.settle()
    }
    fun search(name: String) = backend {
      val shown = selectedIndex.valueOrNull ?: 0
      if (tabs.getOrNull(shown)?.isPinned?.valueOrNull == false) tabs.removeAt(shown)
      tabs.add(BeTab(BeLabel(false).also { it.text.value = name }, BeLabel(false), true))
      tabs.last().isPinned.set(false)
      selectedIndex.set(tabs.size - 1)
    }
    fun shown() =
      session.state.value.toolWindowsState.backendViews.getValue("Find").let { view ->
        view.tabs.zip(view.pinned) { name, pinned -> if (pinned) "$name pinned" else name }
      }
    backend { tabs.clear() }
    session.setBackendToolWindowsShown(setOf("Find"))
    fakeBackend.settle()
    search("A")
    search("B")
    assertEquals(listOf("B"), shown())
    session.pinBackendTab("Find", 0, true)
    fakeBackend.settle()
    assertEquals(listOf("B pinned"), shown())
    backend { assertEquals(true, tabs[0].isPinned.valueOrNull) }
    search("C")
    assertEquals(listOf("B pinned", "C"), shown())
    backend {
      tabs[0].isPinned.set(false)
      tabs[1].isPinned.set(true)
    }
    assertEquals(listOf("B", "C pinned"), shown())
    session.closeBackendTabs("Find", listOf(1), null)
    fakeBackend.settle()
    assertEquals(listOf("B"), shown())
  }
}
