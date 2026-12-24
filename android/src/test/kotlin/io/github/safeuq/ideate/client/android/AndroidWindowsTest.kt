package io.github.safeuq.ideate.client.android

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import io.github.safeuq.ideate.client.connect.AndroidWindow
import io.github.safeuq.ideate.client.connect.OpenedAs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AndroidWindowsTest {
  private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/452
   *
   * MainActivity is not singleTask: a launcher tap delivered to a singleTask root finished the
   * editor window above it and ended the session. One connections window per process is kept in
   * onCreate instead ([secondConnectionsWindowHandsOverAndFinishes]).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/559
   *
   * It is singleTop: with the default mode, a join link sent while the window was in front only
   * brought it to the front, and the link was dropped.
   */
  @Test
  fun mainActivityIsSingleTopNotSingleTask() {
    val info =
      context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
    assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, info.launchMode)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/452
   *
   * While a connections window lives (issue 364's one controller per process), a second one, here
   * `am start … --es joinLink` over the editor, hands its intent to the first and closes at once,
   * so the link connects instead of being dropped.
   */
  @Test
  fun secondConnectionsWindowHandsOverAndFinishes() {
    val received = mutableListOf<Intent>()
    IdeateProcess.connections = { intent -> received += intent }
    try {
      val linkIntent =
        Intent(context, MainActivity::class.java).putExtra("joinLink", "tcp://127.0.0.1:5990")
      val activity = Robolectric.buildActivity(MainActivity::class.java, linkIntent).create().get()
      assertTrue(activity.isFinishing)
      assertEquals(listOf("tcp://127.0.0.1:5990"), received.map { it.getStringExtra("joinLink") })
    } finally {
      IdeateProcess.connections = null
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/85
   *
   * The launcher icon over a task started another way closes the extra connections window at once.
   */
  @Test
  fun launcherIntentOverAnotherTaskRootFinishes() {
    val launcherIntent =
      Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
    val controller = Robolectric.buildActivity(MainActivity::class.java, launcherIntent)
    shadowOf(controller.get()).setIsTaskRoot(false)
    controller.create()
    assertTrue(controller.get().isFinishing)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/50
   *
   * The editor window is a task of its own (a second window) when the connections window is in a
   * window, and sits on top in the same task otherwise.
   */
  @Test
  fun editorOpensInItsOwnTaskOnlyInMultiWindow() = runBlocking {
    val from = Robolectric.buildActivity(Activity::class.java).setup().get()
    val ownTask = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK

    EditorActivity.start(from, OpenedAs("link:127.0.0.1:5990", null))
    val sameTask = shadowOf(from).nextStartedActivity
    assertEquals(EditorActivity::class.java.name, sameTask.component?.className)
    assertEquals(0, sameTask.flags and ownTask)

    shadowOf(from).setInMultiWindowMode(true)
    EditorActivity.start(from, OpenedAs("link:127.0.0.1:5990", null))
    assertEquals(ownTask, shadowOf(from).nextStartedActivity.flags and ownTask)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/654
   *
   * A free window is recognised without a caption bar inset; a split screen, full screen and a
   * turned tablet are no windows.
   */
  @Test
  fun onlyAFreeWindowIsADesktopWindow() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    fun window(mode: Int, multiWindow: Boolean): AndroidWindow? {
      shadowOf(activity).setInMultiWindowMode(multiWindow)
      val configuration = activity.resources.configuration
      val window = Configuration::class.java.getField("windowConfiguration").get(configuration)
      window.javaClass.getMethod("setWindowingMode", Int::class.java).invoke(window, mode)
      return activity.desktopWindow()
    }
    // WindowConfiguration: WINDOWING_MODE_FULLSCREEN 1, _FREEFORM 5, _MULTI_WINDOW 6 (a split).
    assertNotNull(window(5, multiWindow = true))
    assertNull(window(6, multiWindow = true))
    assertNull(window(1, multiWindow = false))
    activity.resources.configuration.orientation = Configuration.ORIENTATION_LANDSCAPE
    assertNull(window(1, multiWindow = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/36
   *
   * The app draws behind transparent system bars, with no navigation bar scrim, into the cutout.
   */
  @Test
  fun systemBarsAreTransparent() {
    // No controller in the process: EditorActivity sends the user to MainActivity right after its
    // window is set up, so nothing else runs.
    IdeateProcess.controller = null
    val window = Robolectric.buildActivity(EditorActivity::class.java).create().get().window
    assertEquals(Color.TRANSPARENT, window.statusBarColor)
    assertEquals(Color.TRANSPARENT, window.navigationBarColor)
    assertFalse(window.isNavigationBarContrastEnforced)
    assertEquals(
      WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS,
      window.attributes.layoutInDisplayCutoutMode,
    )
  }
}
