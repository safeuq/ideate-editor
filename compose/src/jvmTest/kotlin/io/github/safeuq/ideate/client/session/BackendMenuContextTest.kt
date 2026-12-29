package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeContextIdTimestampModel
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.BeTab
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.framework.impl.RdTask
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionIdAndPresentationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.BeActionMenu
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.GroupIdAndChildrenModel
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.asyncActionsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addToolWindow
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.SubMenu
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The context a menu the backend opens itself ([ClientSession] showBackendMenu) sends. */
class BackendMenuContextTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/181
   *
   * A menu the backend opens in a Lux panel of a tool window (the Git window's branches tree) asks
   * with the panel's `BeneluxView` dataId and the point, so New Branch from 'master'… gets a
   * branch.
   */
  @Test
  fun aMenuInAToolWindowPanelSendsThePanelsContext() {
    val contextIds = CopyOnWriteArrayList<Int>()
    fakeBackend.backend { protocol ->
      protocol.asyncActionsModel.expandGroup.set { request ->
        request.timestampSetModel.models.filterIsInstance<BeContextIdTimestampModel>().forEach {
          contextIds += it.contextId
        }
        error("only the request is checked")
      }
      val git = addToolWindow(protocol.addSolution(1, "/home/demo"), "Version Control")
      protocol.addLuxPanel(5)
      val view = BeneluxView(5).apply { dataId.set(42) }
      git.content.tabs.add(BeTab(BeLabel(false), view, false))
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.setBackendToolWindowsShown(setOf("Version Control"))
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.uIAutomationInteractionModel.contextMenu.set(
        BeActionMenu(
          ActionReferenceModel("Git.Branches.Popup"),
          AsyncActionGroupExpandResponse(
            emptyList(),
            listOf(GroupIdAndChildrenModel("Git.Branches.Popup", listOf(group("Git.Branch.New")))),
            emptyList(),
          ),
          "GitBranchesTree",
          BePopupPositionDirectTransferContext(5, 30, 40, BePosition.BOTTOM),
        ),
      )
    }
    fakeBackend.settle()
    assertEquals(listOf(42), contextIds)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/856
   *
   * Bookmarks was greyed out in the Project tree's menu: without the tool window in the context the
   * backend finds nothing to bookmark (`AnActionEvent.contextBookmark`).
   */
  @Test
  fun theProjectTreesMenuSendsItsToolWindow() {
    val sent = CopyOnWriteArrayList<String>()
    lateinit var projectId: RdProjectId
    fakeBackend.backend { protocol ->
      projectId = protocol.addSolution(1, "/home/demo").projectId
      protocol.asyncActionsModel.expandGroup.set { request ->
        if (request.actionId == "ProjectViewPopupMenu") sent += "${request.timestampSetModel}"
        error("only the request is checked")
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.projectMenu(7)
    fakeBackend.settle()
    val context = ClientSession.toolWindowContext(projectId, "Project", listOf(7), null)
    assertEquals(listOf("$context"), sent)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1135
   *
   * Below the rows and with no row selected, the backend answered for the project's folder, Delete
   * included.
   */
  @Test
  fun theProjectTreesMenuNeedsASelectedRow() {
    val asked = CopyOnWriteArrayList<String>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.asyncActionsModel.expandGroup.set { request ->
        asked += request.actionId
        error("only the request is checked")
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.projectMenu(null)
    fakeBackend.settle()
    assertEquals(emptyList(), asked.filter { it == "ProjectViewPopupMenu" })
    assertEquals(emptyList(), session.state.value.contextMenu?.entries)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/758
   *
   * macOS shows the menu as last published, so the client's own rows follow the state without a new
   * answer from the backend: it gives one here, before a file is open, and none after that.
   */
  @Test
  fun theMenusOwnRowsFollowTheState() {
    var answered = false
    lateinit var projectId: RdProjectId
    val open = PresentationModel(0x3, "Class…", null, null, emptyList(), false)
    val answer =
      AsyncActionGroupExpandResponse(
        listOf(ActionIdAndPresentationModel("GotoClass", open)),
        listOf(
          GroupIdAndChildrenModel("MainMenu", listOf(group("Navigate", flags = 0x13))),
          GroupIdAndChildrenModel(
            "Navigate",
            listOf(
              ActionModel(
                open,
                emptyList(),
                OwnerAccessRequirementsModel(),
                ActionBehaviourSpecificationModel.BackendOnly,
                false,
                false,
                false,
                "GotoClass",
              ),
            ),
          ),
        ),
        emptyList(),
      )
    fakeBackend.backend { protocol ->
      projectId = protocol.addSolution(1, "/home/demo").projectId
      protocol.asyncActionsModel.expandGroup.set { _, request ->
        RdTask<AsyncActionGroupExpandResponse?>().also {
          if (request.actionId == "MainMenu" && !answered) {
            answered = true
            it.set(answer)
          }
        }
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun isOn(): Boolean {
      val menu = session.state.value.mainMenu.single { it.label == "Navigate" }
      return menu.entries.filterIsInstance<MenuItem>().single { it.label == "Line:Column…" }.enabled
    }
    session.refreshMainMenu()
    fakeBackend.settle()
    assertEquals(false, isOn())
    fakeBackend.backend { protocol ->
      protocol.openDocument(projectId, "/home/demo/A.java", "class A {}\n")
    }
    val end = System.nanoTime() + 5_000_000_000
    while (!isOn() && System.nanoTime() < end) fakeBackend.settle()
    assertEquals(true, isOn())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/776
   *
   * The backend's answer for a group can leave an item's state out: Throw Exception looked live
   * without a paused program. Such an item is asked for by its id.
   */
  @Test
  fun anItemTheAnswerHasNoStateForIsAskedFor() {
    fun state(flags: Int) = PresentationModel(flags, "Throw Exception", null, null, null, false)
    val asked = CopyOnWriteArrayList<String>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.asyncActionsModel.expandGroup.set { request -> withoutState(request.actionId) }
      protocol.asyncActionsModel.update.set { request ->
        asked += request.actionId
        state(0x2)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    asked.clear()
    session.refreshMainMenu()
    fakeBackend.settle()
    val run = session.state.value.mainMenu.single { it.label == "Run" }
    val item = run.entries.filterIsInstance<MenuItem>().single { it.label == "Throw Exception" }
    assertEquals(false, item.enabled)
    assertEquals(listOf("Debugger.ThrowException"), asked.distinct())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1061
   *
   * Vulnerable Dependencies opens nothing over a remote backend, so the main menu greys it as the
   * context menus do, though the backend sends it enabled.
   */
  @Test
  fun theMainMenuGreysTheActionsWhoseResultIsNotShown() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.asyncActionsModel.expandGroup.set { request ->
        withoutState(request.actionId, "PCAnalyzeVulnerableDependencies")
      }
      protocol.asyncActionsModel.update.set { _ ->
        PresentationModel(0x3, "Throw Exception", null, null, null, false)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.refreshMainMenu()
    fakeBackend.settle()
    val run = session.state.value.mainMenu.single { it.label == "Run" }
    val item = run.entries.filterIsInstance<MenuItem>().single { it.label == "Throw Exception" }
    assertEquals(false, item.enabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/776
   *
   * A context menu opens without waiting for the states asked for by id; its row turns grey when
   * the answer comes.
   */
  @Test
  fun aContextMenuDoesNotWaitForTheStatesAskedForById() {
    val state = RdTask<PresentationModel?>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.asyncActionsModel.expandGroup.set { request -> withoutState(request.actionId) }
      protocol.asyncActionsModel.update.set { _, _ -> state }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun isOn() =
      session.state.value.contextMenu
        ?.entries
        ?.filterIsInstance<SubMenu>()
        ?.single { it.label == "Run" }
        ?.entries
        ?.filterIsInstance<MenuItem>()
        ?.single()
        ?.enabled
    session.runConfigurationsMenu()
    fakeBackend.settle()
    assertEquals(true, isOn())
    fakeBackend.backend {
      state.set(PresentationModel(0x2, "Throw Exception", null, null, null, false))
    }
    fakeBackend.settle()
    assertEquals(false, isOn())
  }

  /** [groupId] with the group Run, whose one item Throw Exception comes without a state. */
  private fun withoutState(groupId: String, actionId: String = "Debugger.ThrowException") =
    AsyncActionGroupExpandResponse(
      emptyList(),
      listOf(
        GroupIdAndChildrenModel(
          groupId.removePrefix("composite:"),
          listOf(group("Run", flags = 0x13)),
        ),
        GroupIdAndChildrenModel(
          "Run",
          listOf(
            ActionModel(
              PresentationModel(0x3, "Throw Exception", null, null, null, false),
              emptyList(),
              OwnerAccessRequirementsModel(),
              ActionBehaviourSpecificationModel.BackendOnly,
              false,
              false,
              false,
              actionId,
            ),
          ),
        ),
      ),
      emptyList(),
    )

  private fun group(id: String, flags: Int = 0x882) =
    GroupModel(
      false,
      PresentationModel(flags, id, null, null, emptyList(), false),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )
}
