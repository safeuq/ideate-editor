package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileIdOld
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Row 149: a saved JDK class tab is looked up by its URL, which the backend can find. */
class ReopenLibraryTabTest {
  private val jdk = "/jdk/25.0.5!/java.base/java/lang/String.class"

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/301
   *
   * A library tab is found by its URL.
   */
  @Test
  fun aLibraryTabIsFoundByItsUrl() {
    val params = findFileParams(jdk, vfsUrl("jrt", jdk))
    assertNull(params.path)
    val id = params.id as RdFileIdOld
    assertEquals("jrt" to jdk, id.protocol to id.path)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/301
   *
   * A local tab is found by its path.
   */
  @Test
  fun aLocalTabIsFoundByItsPath() {
    val params = findFileParams("/p/Main.java", vfsUrl("file", "/p/Main.java"))
    assertEquals("/p/Main.java", params.path)
    assertNull(params.id)
  }
}
