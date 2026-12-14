package io.github.safeuq.ideate.client.android

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AndroidWindowsTest {
  private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/364
   *
   * MainActivity is singleTask: a second connections window (with its own controller) can't open.
   */
  @Test
  fun mainActivityIsSingleTask() {
    val info =
      context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
    assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, info.launchMode)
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
  fun editorOpensInItsOwnTaskOnlyInMultiWindow() {
    val from = Robolectric.buildActivity(Activity::class.java).setup().get()
    val ownTask = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK

    EditorActivity.start(from)
    val sameTask = shadowOf(from).nextStartedActivity
    assertEquals(EditorActivity::class.java.name, sameTask.component?.className)
    assertEquals(0, sameTask.flags and ownTask)

    shadowOf(from).setInMultiWindowMode(true)
    EditorActivity.start(from)
    assertEquals(ownTask, shadowOf(from).nextStartedActivity.flags and ownTask)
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
