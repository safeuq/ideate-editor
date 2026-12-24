package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The places of Recent Locations.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/724
 */
class RecentPlacesTest {
  private val places = RecentPlaces()
  private val open = mutableMapOf<String, EditorFile>()

  private fun file(path: String, text: String) =
    EditorFile(path, text, emptyList(), emptyList()).also { open[path] = it }

  private fun numbered(path: String = "/a.txt", lines: Int = 30) =
    file(path, (1..lines).joinToString("\n") { "line $it" })

  private fun EditorFile.at(line: Int) = text.split("\n").take(line - 1).sumOf { it.length + 1 }

  private fun shown(onlyEdited: Boolean = false) = places.shown(onlyEdited) { open[it] }

  /** Each place's own line. */
  private fun lines(onlyEdited: Boolean = false) =
    shown(onlyEdited).map {
      it.text.text.split("\n")[it.text.placeLine]
    }

  @Test
  fun theNewestIsFirstAndANearOneTakesTheLastOnesRow() {
    val file = numbered()
    for (line in listOf(1, 10, 13, 17)) places.left(file, file.at(line))
    assertEquals(listOf("line 17", "line 13", "line 1"), lines())
  }

  @Test
  fun aLineIsListedOnceAndAtMost25AreShown() {
    val file = numbered(lines = 200)
    for (line in listOf(5, 20, 5)) places.left(file, file.at(line))
    assertEquals(listOf("line 5", "line 20"), lines())
    for (line in 30..190 step 5) places.left(file, file.at(line))
    assertEquals(25, lines().size)
    assertEquals("line 190", lines().first())
  }

  @Test
  fun changedPlacesAreAListOfTheirOwn() {
    val file = numbered()
    places.left(file, file.at(2))
    places.changed(file, file.at(20))
    assertEquals(listOf("line 2"), lines())
    assertEquals(listOf("line 20"), lines(onlyEdited = true))
  }

  @Test
  fun aPlaceMovesWithTheText() {
    val file = numbered()
    places.left(file, file.at(10))
    file("/a.txt", "new\n" + file.text)
    places.textChanged("/a.txt", listOf(EditSession.TextEdit(0, 0, 4)))
    assertEquals(listOf("line 10"), lines())
    assertEquals(8, shown().single().text.firstLine)
  }

  @Test
  fun aClosedFileKeepsTheLinesShown() {
    val file = numbered()
    places.left(file, file.at(10))
    places.closed(file)
    open.clear()
    assertEquals("line 8\nline 9\nline 10\nline 11\nline 12", shown().single().text.text)
  }

  @Test
  fun aMoveToAnotherLineAndAnotherTabLeaveAPlace() {
    val first = numbered("/a.txt").copy(caret = 0).also { open["/a.txt"] = it }
    numbered("/b.txt")
    places.moves(first, 4)
    assertEquals(emptyList(), lines())
    places.moves(first, first.at(9))
    assertEquals(listOf("line 1"), lines())
    places.tabShown("/a.txt") { open[it] }
    open["/a.txt"] = first.copy(caret = first.at(12))
    places.tabShown("/b.txt") { open[it] }
    assertEquals(listOf("line 12", "line 1"), lines())
    places.closed(open.getValue("/b.txt"))
    assertEquals(listOf("/b.txt", "/a.txt", "/a.txt"), shown().map { it.path })
  }

  @Test
  fun aDeletedFilesPlacesGo() {
    for (path in listOf("/p/a.txt", "/p/b.txt", "/pp/c.txt")) numbered(path).let {
      places.left(it, 0)
      places.closed(it)
    }
    open.clear()
    places.deleted("/p/a.txt")
    assertEquals(listOf("/pp/c.txt", "/p/b.txt"), shown().map { it.path })
  }

  @Test
  fun removingARowRemovesItsLineFromBothLists() {
    val file = numbered()
    for (line in listOf(5, 20, 5)) places.left(file, file.at(line))
    places.changed(file, file.at(5))
    places.remove(shown().first()) { open[it] }
    assertEquals(listOf("line 20"), lines())
    assertEquals(emptyList(), lines(onlyEdited = true))
  }

  @Test
  fun theLinesAtTheFilesEndsAreIntelliJsWithoutBlankOnesAround() {
    val file = numbered(lines = 9)
    assertEquals(0 to 0, RecentPlaces.textAt(file, 0).let { it.firstLine to it.placeLine })
    assertEquals(5, RecentPlaces.textAt(file, 0).text.lines().size)
    assertEquals(5 to 3, RecentPlaces.textAt(file, file.at(9)).let { it.firstLine to it.placeLine })
    val blank = file("/b.txt", "a\n\n  \nb\n\nc\nd")
    assertEquals(PlaceText(3, 0, "b\n\nc"), RecentPlaces.textAt(blank, blank.at(4)))
    assertEquals("", RecentPlaces.textAt(file("/c.txt", ""), 0).text)
  }

  /** As IntelliJ's `calcItemHighlights`, which takes no warnings: unused code isn't grey. */
  @Test
  fun aProblemsColourIsLeftOut() {
    val style = TextStyle(foreground = 0xFF00FF00)
    val unused = HighlightInfo("WARNING", 300, null, null, null, null, false, false)
    val file =
      file("/a.txt", "one two")
        .copy(
          highlights = listOf(Highlight(1, 0, 3, 0, style), Highlight(2, 4, 7, 0, style, unused)),
        )
    assertEquals(listOf(1L), RecentPlaces.textAt(file, 0).highlights.map { it.id })
  }

  @Test
  fun coloursAreThoseOfTheLinesShownAndALongLineIsCut() {
    val style = TextStyle(foreground = 0xFF00FF00)
    val text = "a\nb\nc\nd\n" + "x".repeat(1500) + "\nf\ng"
    val file =
      file("/a.txt", text)
        .copy(highlights = listOf(Highlight(1, 0, 1, 0, style), Highlight(2, 8, 1400, 0, style)))
    val shown = RecentPlaces.textAt(file, 8)
    assertEquals("c\nd\n" + "x".repeat(1000) + "\nf\ng", shown.text)
    assertEquals(listOf(4 to 1004), shown.highlights.map { it.start to it.end })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/804
   *
   * The places of a renamed file stay, under its new path.
   */
  @Test
  fun aRenamedFilesPlacesStay() {
    val file = numbered()
    places.left(file, file.at(10))
    places.renamed("/a.txt", "/b.txt")
    open["/b.txt"] = open.remove("/a.txt")!!.copy(path = "/b.txt")
    assertEquals(listOf("/b.txt"), shown().map { it.path })
  }
}
