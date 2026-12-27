package io.github.safeuq.ideate.client.android

import android.graphics.Insets
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsets.Type
import androidx.activity.ComponentActivity
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/943
 *
 * In a tablet's desktop mode only the popup's window hears of the soft keyboard, so the main window
 * kept its height and the popup's buttons were under the keyboard.
 */
@RunWith(RobolectricTestRunner::class)
class PopupKeyboardTest {
  private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
  private val content = activity.findViewById<ViewGroup>(android.R.id.content)
  private val keyboard = PopupKeyboard(activity)
  private val popup = Any()
  private var told = -1

  init {
    val child = View(activity)
    child.setOnApplyWindowInsetsListener { _, insets ->
      told = insets.getInsets(Type.ime()).bottom
      insets
    }
    content.addView(child)
  }

  /** What the main window's content is told when Android gives the keyboard [ime] px. */
  private fun toldWith(ime: Int): Int {
    content.dispatchApplyWindowInsets(
      WindowInsets.Builder()
        .setInsets(Type.ime(), Insets.of(0, 0, 0, ime))
        .setVisible(Type.ime(), ime > 0)
        .build(),
    )
    return told
  }

  @Test
  fun theMainWindowHearsOfThePopupsKeyboard() {
    assertEquals(0, toldWith(0))
    keyboard.open(popup, 624)
    assertEquals(624, toldWith(0))
    keyboard.open(popup, 474)
    assertEquals(474, toldWith(0), "another height")
    keyboard.close(popup)
    assertEquals(0, toldWith(0))
  }

  @Test
  fun whatAndroidTellsTheMainWindowComesFirst() {
    keyboard.open(popup, 624)
    assertEquals(736, toldWith(736))
  }

  @Test
  fun aWindowAboveTheKeyboardIsNotCovered() {
    keyboard.open(popup, 0)
    assertEquals(0, toldWith(0))
  }

  @Test
  fun thePopupBeforeDoesNotCloseTheNextOnes() {
    keyboard.open(popup, 624)
    val next = Any()
    keyboard.open(next, 624)
    keyboard.close(popup)
    assertEquals(624, toldWith(0))
    keyboard.close(next)
    assertEquals(0, toldWith(0))
  }
}
