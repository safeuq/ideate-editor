package io.github.safeuq.ideate.client.android

import com.intellij.diff.util.Side
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.StateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The merge of three texts with the classes the APK has (docs/plans/merge-window.md). */
@RunWith(RobolectricTestRunner::class)
class MergeModelClassesTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/690
   *
   * The diff jar needs classes of IntelliJ's util jar, which Ideate has only in parts: one left out
   * would end the merge, or only its magic wand, with a NoClassDefFoundError.
   */
  @Test
  fun aMergeAndItsMagicWandFindAllTheirClasses() {
    val type = Class.forName("io.github.safeuq.ideate.client.session.MergeModel")
    val text = String::class.java
    val model =
      type
        .getConstructor(text, text, text, Boolean::class.javaPrimitiveType)
        .newInstance(
          "int a = 10; int b = 2;\nx",
          "int a = 1; int b = 2;\nx",
          "int a = 1; int b = 20;",
          false,
        )
    fun result(): Any? {
      val state = (type.getMethod("getState").invoke(model) as StateFlow<*>).value!!
      return state.javaClass.getMethod("getText").invoke(state)
    }
    type.getMethod("resolveAll").invoke(model)
    assertEquals("int a = 10; int b = 20;", result())
    type.getMethod("acceptAll", Side::class.java).invoke(model, Side.LEFT)
    assertEquals("int a = 10; int b = 2;\nx", result())
  }
}
