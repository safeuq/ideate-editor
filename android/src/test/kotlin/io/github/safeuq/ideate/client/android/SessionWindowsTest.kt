package io.github.safeuq.ideate.client.android

import android.app.Activity
import android.content.Intent
import io.github.safeuq.ideate.client.connect.ConnectController
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

/**
 * The session belongs to the windows that use it: the connections window closed on a tablet left
 * the open project's window dead.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/794
 */
@RunWith(RobolectricTestRunner::class)
class SessionWindowsTest {
  private val projects = mutableListOf<Activity>()
  private val connectionsWindows = mutableListOf<ActivityController<MainActivity>>()

  /** The process is the other tests' too. */
  @After
  fun closeAll() {
    projects.forEach { it.closed() }
    connectionsWindows.filterNot { it.get().isDestroyed }.forEach { it.closed() }
    IdeateProcess.controller?.close()
    IdeateProcess.controller = null
  }

  private fun connectionsWindow(intent: Intent? = null): ActivityController<MainActivity> =
    Robolectric.buildActivity(MainActivity::class.java, intent)
      .create()
      .start()
      .also(connectionsWindows::add)

  /** A project's window, as far as [IdeateProcess] knows it. */
  private fun projectWindow(): Activity =
    Robolectric.buildActivity(EditorActivity::class.java)
      .get()
      .also(IdeateProcess::opened)
      .also(projects::add)

  /** The user closes the window. */
  private fun ActivityController<MainActivity>.closed() {
    get().finish()
    stop().destroy()
  }

  private fun Activity.closed() {
    finish()
    IdeateProcess.destroyed(this)
  }

  /** [ConnectController.close] ends the sessions and cancels the scope they run in. */
  private val ConnectController.isOpen: Boolean
    get() {
      val scope = ConnectController::class.java.getDeclaredField("main")
      scope.isAccessible = true
      return (scope.get(this) as CoroutineScope).isActive
    }

  @Test
  fun theProjectsWindowKeepsTheSession() {
    val connections = connectionsWindow()
    val controller = assertNotNull(IdeateProcess.controller)
    val project = projectWindow()
    connections.closed()
    assertTrue(controller.isOpen)
    assertSame(controller, IdeateProcess.controller)
    assertNull(IdeateProcess.connections)

    // Opened again it has the same connections, and closed again it still ends nothing.
    val again = connectionsWindow()
    assertSame(controller, IdeateProcess.controller)
    assertTrue(IdeateProcess.editorIsOpen)
    again.closed()
    assertTrue(controller.isOpen)

    project.closed()
    assertFalse(controller.isOpen)
    assertNull(IdeateProcess.controller)
  }

  @Test
  fun aSecondProjectsWindowKeepsItToo() {
    val connections = connectionsWindow()
    val controller = assertNotNull(IdeateProcess.controller)
    val projects = listOf(projectWindow(), projectWindow())
    connections.closed()
    projects.first().closed()
    assertTrue(controller.isOpen)
    projects.last().closed()
    assertFalse(controller.isOpen)
  }

  /** With no project open the connections window is the last one, and the next starts afresh. */
  @Test
  fun theConnectionsWindowAloneEndsIt() {
    val connections = connectionsWindow()
    val controller = assertNotNull(IdeateProcess.controller)
    connections.closed()
    assertFalse(controller.isOpen)
    connectionsWindow()
    assertNotSame(controller, IdeateProcess.controller)
  }

  /** Its join link was connected once: not again over the session it comes back to. */
  @Test
  fun aWindowThatComesBackDoesNotConnectAgain() {
    val link = Intent().putExtra("joinLink", "not a join link")
    val connections = connectionsWindow(link)
    val controller = assertNotNull(IdeateProcess.controller)
    assertNotNull(controller.screenState().message)
    controller.actions.dismissMessage()
    connections.recreate()
    assertSame(controller, IdeateProcess.controller)
    assertNull(controller.screenState().message)
  }

  /** A new font size, or Android short of memory: the only window goes and comes back. */
  @Test
  fun aWindowThatComesBackFindsItsSession() {
    val connections = connectionsWindow()
    val controller = assertNotNull(IdeateProcess.controller)
    val before = connections.get()
    connections.recreate()
    assertNotSame(before, connections.get())
    assertSame(controller, IdeateProcess.controller)
    connections.stop().destroy()
    assertTrue(controller.isOpen)
    val back = connectionsWindow()
    assertSame(controller, IdeateProcess.controller)

    val project = projectWindow()
    back.closed()
    IdeateProcess.destroyed(project)
    assertTrue(controller.isOpen)
  }
}
