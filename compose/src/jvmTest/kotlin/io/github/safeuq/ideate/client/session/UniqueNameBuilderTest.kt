package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tabs of files with the same name show their folder.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/991
 */
class UniqueNameBuilderTest {
  private fun names(vararg paths: String) = uniqueNames(paths.toSet(), "/work/demo").values.toList()

  @Test
  fun sameNamesShowTheirFolder() =
    assertEquals(
      listOf("a/pom.xml", "b/pom.xml", "pom.xml"),
      names(
        "/work/demo/a/pom.xml",
        "/work/demo/b/pom.xml",
        "/work/demo/pom.xml",
        "/work/demo/X.kt",
      ),
    )

  /** `testShortenNamesUnique` in IntelliJ's own test. */
  @Test
  fun threeFilesOfOneName() =
    assertEquals(
      listOf(
        "pycharm/download/index.html",
        "fabrique/download/index.html",
        "pycharm/documentation/index.html",
      ),
      names(
        "/idea/pycharm/download/index.html",
        "/idea/fabrique/download/index.html",
        "/idea/pycharm/documentation/index.html",
      ),
    )

  @Test
  fun aSharedFolderIsLeftOut() =
    assertEquals(
      listOf("a/…/Main.java", "b/…/Main.java"),
      names("/work/demo/a/src/main/Main.java", "/work/demo/b/src/main/Main.java"),
    )

  /** `testShortenNamesUnique4` in IntelliJ's own test: folders that say nothing are one `…`. */
  @Test
  fun deepFolders() =
    assertEquals(
      listOf(
        "foo1/…/baz1/…/quux1/…/index.html",
        "baar/baz2/…/quux2/…/index.html",
        "foo2/…/baz1/…/quux1/…/index.html",
        "bar/baz2/…/quux2/…/index.html",
        "foo1/bar/…/quux1/…/index.html",
        "foo2/…/quux2/…/index.html",
      ),
      names(
        "foo1/bar/baar/baz1/qux/quux1/quuux/index.html",
        "foo2/bar/baar/baz2/qux/quux2/quuux/index.html",
        "foo2/bar/baar/baz1/qux/quux1/quuux/index.html",
        "foo2/bar/baz2/qux/quux2/quuux/index.html",
        "foo1/bar/qux/quux1/quuux/index.html",
        "foo2/qux/quux2/quuux/index.html",
      ),
    )

  @Test
  fun aFileOutsideTheProject() =
    assertEquals(
      listOf("a/pom.xml", "other/pom.xml"),
      names("/work/demo/a/pom.xml", "/home/me/other/pom.xml"),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1000
   *
   * A restored library tab was called `document-938` until the backend told its path. Now it has no
   * name till then; a file really called so keeps its own.
   */
  @Test
  fun aFileWithoutItsPathShowsNoInternalName() {
    val paths = listOf("document-938", "/work/demo/document-938")
    val state = SessionState(editors = paths.map { EditorFile(it, "", emptyList(), emptyList()) })
    assertEquals(listOf("", "document-938"), state.tabTitles().values.toList())
  }

  @Test
  fun titlesAndUnnamedFilesStay() {
    fun file(path: String, title: String? = null) =
      EditorFile(path, "", emptyList(), emptyList(), title = title)
    val state =
      SessionState(
        project = ProjectState(shownProject = "/work/demo"),
        editors = listOf(file("/work/demo/a/X.kt"), file("diff/X.kt", "Diff"), file("document-8")),
        awaited = setOf("/work/demo/b/X.kt"),
      )
    assertEquals(
      mapOf("/work/demo/a/X.kt" to "a/X.kt", "/work/demo/b/X.kt" to "b/X.kt"),
      state.uniqueTabNames(),
    )
  }
}
