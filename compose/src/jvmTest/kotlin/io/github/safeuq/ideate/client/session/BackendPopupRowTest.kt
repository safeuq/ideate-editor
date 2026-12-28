package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeAlignment
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeControlWithGridConstraints
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeGridConstraints
import com.jetbrains.ide.model.uiautomation.BeGridElement
import com.jetbrains.ide.model.uiautomation.BeGridLayoutPanel
import com.jetbrains.ide.model.uiautomation.BeHeader
import com.jetbrains.ide.model.uiautomation.BeIcon
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeMargin
import com.jetbrains.ide.model.uiautomation.BeMarginItem
import com.jetbrains.ide.model.uiautomation.BeMarginModifier
import com.jetbrains.ide.model.uiautomation.BeMarginType
import com.jetbrains.ide.model.uiautomation.BeRichText
import com.jetbrains.ide.model.uiautomation.BeSizingType
import com.jetbrains.ide.model.uiautomation.BeSpacer
import com.jetbrains.ide.model.uiautomation.BeStyleControl
import com.jetbrains.ide.model.uiautomation.BeTreeGridLine
import com.jetbrains.ide.model.uiautomation.BeUnitSize
import com.jetbrains.ide.model.uiautomation.GridOrientation
import com.jetbrains.ide.model.uiautomation.HeaderStyle
import com.jetbrains.rd.ide.model.AvatarIconModel
import com.jetbrains.rd.ide.model.DeferredIconModel
import com.jetbrains.rd.ide.model.EffectStyle
import com.jetbrains.rd.ide.model.EmptyIconModel
import com.jetbrains.rd.ide.model.FontStyle
import com.jetbrains.rd.ide.model.FullProjectAvatarIconPresentationModel
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.NamedColor
import com.jetbrains.rd.ide.model.RgbaColor
import com.jetbrains.rd.ide.model.RichStringModel
import com.jetbrains.rd.ide.model.RichTextModel
import com.jetbrains.rd.ide.model.RowIconModel
import kotlin.test.Test
import kotlin.test.assertEquals

class BackendPopupRowTest {
  private fun text(text: String, icon: IconModel? = null) =
    BeRichText(false).also {
      it.text.set(
        RichTextModel(
          listOf(RichStringModel(text, null, null, null, EffectStyle.None, FontStyle.Regular)),
        ),
      )
      it.icon.set(icon)
    }

  private fun cell(gridIndex: Int, content: BeControl): BeControlWithGridConstraints {
    val none = BeMarginItem(BeMarginType.OnePx, 0)
    val margin = BeMargin(none, none, none, none)
    return BeControlWithGridConstraints(
      BeGridConstraints(
        gridIndex,
        0,
        0,
        1,
        1,
        BeAlignment.Left,
        BeAlignment.Top,
        true,
        margin,
        margin,
        null,
      ),
      content,
    )
  }

  // A row of the project widget's popup, as a 263 backend sent it for the open project `beta`.
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/124
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/121
   *
   * A project row has its name its path below and its deferred icon.
   */
  @Test
  fun aProjectRowHasItsNameItsPathBelowAndItsDeferredIcon() {
    val panel = BeGridLayoutPanel()
    panel.items.set(
      listOf(
        cell(0, text("", DeferredIconModel(63, EmptyIconModel(20, 20)))),
        cell(2, text("beta")),
        cell(3, text("/projects/beta")),
      ),
    )
    val row = BeRow.of(BeTreeGridLine(listOf(panel))) { null }
    assertEquals("beta", row.text)
    assertEquals(listOf(RowDetail("/projects/beta", null)), row.details)
    assertEquals(63L, row.deferredIcon)
  }

  // The same row in the popup opened from the second project: the avatar comes with the row.
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/121
   *
   * A project row can carry its avatar.
   */
  @Test
  fun aProjectRowCanCarryItsAvatar() {
    val avatar =
      AvatarIconModel(20, 0.4, FullProjectAvatarIconPresentationModel("beta", "/projects/beta"))
    val panel = BeGridLayoutPanel()
    panel.items.set(listOf(cell(0, text("", avatar)), cell(2, text("beta"))))
    val row = BeRow.of(BeTreeGridLine(listOf(panel))) { null }
    assertEquals("beta", row.avatar)
    assertEquals(null, row.deferredIcon)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/973
   *
   * Go to Test's row: the module behind the text is right-aligned and has an icon of its own. Both
   * are the row's location, not its text or icon.
   */
  @Test
  fun aRightAlignedTextWithItsIconIsTheRowsLocation() {
    fun icon(id: Int) = BeIcon().also { it.icon.set(EmptyIconModel(id, id)) }
    val fit = BeUnitSize(BeSizingType.Fit, 0)
    val fill = BeUnitSize(BeSizingType.Fill, 0)
    val grid = BeGrid(GridOrientation.Horizontal, BeMarginType.None)
    grid.items.set(
      listOf(
        BeGridElement(icon(1), fit),
        BeGridElement(text("ShapeTest"), fit),
        BeGridElement(text(" ("), fit),
        BeGridElement(text("first"), fit),
        BeGridElement(text(")"), fit),
        BeGridElement(text("shapes"), fill, BeAlignment.Right),
        BeGridElement(icon(2), fit),
      ),
    )
    val row = BeRow.of(BeTreeGridLine(listOf(grid))) { (it as EmptyIconModel).width.toString() }
    assertEquals("ShapeTest (first)", row.text)
    assertEquals("1", row.icon)
    assertEquals(RowDetail("shapes", "2"), row.location)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/577
   *
   * Live Templates' + sends the number as a text of its own: it isn't part of the row's text.
   */
  @Test
  fun aNumberedRowHasItsNumberApartFromItsText() {
    fun coloured(text: String, color: String) =
      BeRichText(false).also {
        val named = NamedColor(color, RgbaColor(0, 0, 0, 255))
        it.text.set(
          RichTextModel(
            listOf(RichStringModel(text, named, null, null, EffectStyle.None, FontStyle.Regular)),
          ),
        )
      }
    val line =
      BeTreeGridLine(
        listOf(
          coloured("1", "Popup.mnemonicForeground"),
          coloured("Live Template", "List.foreground"),
        ),
      )
    val row = BeRow.of(line) { null }
    assertEquals("1" to "Live Template", row.number to row.text)
  }

  // Typing in the project widget's popup: the rows that have the text in their name or path stay.
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/124
   *
   * Typing keeps the rows that have the text and selects the first.
   */
  @Test
  fun typingKeepsTheRowsThatHaveTheTextAndSelectsTheFirst() {
    fun row(name: String, path: String?) =
      PopupRow(
        null,
        name,
        BeTreeGridLine(listOf()),
        details = listOfNotNull(path).map { RowDetail(it, null) },
      )
    val list =
      PopupList(
        listOf(row("Open…", null), row("alpha", "/work/beta-old"), row("beta", "/work/beta")),
      )
    list.type("BET")
    assertEquals(listOf("alpha", "beta"), list.rows.filter(list::shows).map { it.text })
    assertEquals(1, list.selected)
    list.move(1)
    assertEquals(2, list.selected)
    list.move(1)
    assertEquals(1, list.selected)
  }

  // A project in a git repository, as ProjectToolbarWidgetAction's renderer sends it: the branch is
  // a line of its own with the branch icon. Seen joined as "~/work/commonsmain", and the branch
  // icon as the row's icon, before the cells were read apart.
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/124
   *
   * A project row keeps its path and its branch apart and its own icon.
   */
  @Test
  fun aProjectRowKeepsItsPathAndItsBranchApartAndItsOwnIcon() {
    val branchIcon = EmptyIconModel(16, 16)
    val panel = BeGridLayoutPanel()
    panel.items.set(
      listOf(
        cell(0, text("", DeferredIconModel(63, EmptyIconModel(20, 20)))),
        cell(2, text("commons")),
        cell(3, text("~/work/commons")),
        cell(4, text("main", DeferredIconModel(64, branchIcon))),
      ),
    )
    val row = BeRow.of(BeTreeGridLine(listOf(panel))) { "branch.svg".takeIf { _ -> true } }
    assertEquals("commons", row.text)
    assertEquals(listOf("~/work/commons", "main"), row.details.map { it.text })
    assertEquals("branch.svg", row.details[1].iconPath)
    assertEquals(63L, row.deferredIcon)
  }

  // The spacing of a project's row comes with the row: 16/6/16/6 around it, 8 after the avatar's
  // cell, 2 above and below each line (ProjectToolbarWidgetAction's renderer, seen on a 263
  // backend).
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/124
   *
   * A project row brings its spacing.
   */
  @Test
  fun aProjectRowBringsItsSpacing() {
    fun margin(left: Int, top: Int, right: Int, bottom: Int) =
      BeMargin(
        BeMarginItem(BeMarginType.OnePx, left),
        BeMarginItem(BeMarginType.OnePx, top),
        BeMarginItem(BeMarginType.OnePx, right),
        BeMarginItem(BeMarginType.OnePx, bottom),
      )
    fun cell(gridIndex: Int, gaps: BeMargin, content: BeControl) =
      BeControlWithGridConstraints(
        BeGridConstraints(
          gridIndex,
          0,
          0,
          1,
          1,
          BeAlignment.Left,
          BeAlignment.Top,
          true,
          gaps,
          margin(0, 0, 0, 0),
          null,
        ),
        content,
      )
    val panel = BeGridLayoutPanel()
    panel.items.set(
      listOf(
        cell(0, margin(0, 2, 8, 2), text("", EmptyIconModel(20, 20))),
        cell(2, margin(0, 2, 0, 2), text("beta")),
        cell(3, margin(0, 2, 0, 2), text("/projects/beta")),
      ),
    )
    val styled = BeStyleControl(panel)
    styled.margin.set(BeMarginModifier(margin(16, 6, 16, 6)))
    val row = BeRow.of(BeTreeGridLine(listOf(styled))) { null }
    assertEquals(RowInsets(16, 6, 16, 6, iconGap = 10, lineGap = 2), row.insets)
  }

  /** A row as the backend sends New Scratch File's and Alt+Enter's: icon, text, keys. */
  private fun actionRow(keys: BeControl): BeTreeGridLine {
    fun styled(left: Int, right: Int, content: BeControl) =
      BeStyleControl(content).also {
        fun item(size: Int) = BeMarginItem(BeMarginType.OnePx, size)
        it.margin.set(BeMarginModifier(BeMargin(item(left), item(0), item(right), item(0))))
      }
    fun grid(vararg cells: BeControl) =
      BeGrid(GridOrientation.Horizontal, BeMarginType.None).also { grid ->
        grid.items.set(
          cells.map { BeGridElement(it, BeUnitSize(BeSizingType.Fit, 1), BeAlignment.Left) },
        )
      }
    val icon = styled(0, 4, text("", EmptyIconModel(16, 16)))
    return BeTreeGridLine(
      listOf(styled(16, 8, grid(icon, text("New Scratch File"), styled(0, 8, keys)))),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/874
   *
   * JetBrains Client draws the icon 18, the text 47 after the edge and 19 behind the keys; the
   * margins sent are 16, 4, 8 and 8.
   */
  @Test
  fun anActionsRowHasTheInsetsOfItsParts() {
    val keys = BeLabel(false).also { it.text.set("     ⇧⌘N") }
    val withKeys = BeRow.of(actionRow(keys)) { "scratch.svg" }
    assertEquals(RowInsets(left = 18, right = 19, iconGap = 13), withKeys.insets)
    assertEquals("New Scratch File" to "     ⇧⌘N", withKeys.text to withKeys.shortcut)
    val without = BeRow.of(actionRow(BeSpacer())) { "scratch.svg" }
    assertEquals(withKeys.insets to null, without.insets to without.shortcut)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/874
   *
   * Alt+Enter's list keeps the margins sent: icon at 16, text at 36.
   */
  @Test
  fun anIntentionsRowKeepsTheMarginsSent() {
    val row = BeRow.of(actionRow(BeSpacer()), isIntention = true) { "bulb.svg" }
    assertEquals(RowInsets(left = 16, right = 8, iconGap = 4), row.insets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/967
   *
   * The first row under Choose Target's heading "Tests" stands where the others do: the margin
   * around the heading (0, 3, 0, 3) is not the row's.
   */
  @Test
  fun aHeadingsMarginIsNotTheRows() {
    fun item(size: Int) = BeMarginItem(BeMarginType.OnePx, size)
    val heading = BeStyleControl(BeHeader(HeaderStyle.BOLD).also { it.text.set("Tests") })
    heading.margin.set(BeMarginModifier(BeMargin(item(0), item(3), item(0), item(3))))
    val grid = BeGrid(GridOrientation.Vertical, BeMarginType.None)
    grid.items.set(
      listOf(heading, text("ShapeTest")).map {
        BeGridElement(it, BeUnitSize(BeSizingType.Fit, 1), BeAlignment.Left)
      },
    )
    val row = BeRow.of(BeTreeGridLine(listOf(grid))) { null }
    assertEquals("Tests" to "ShapeTest", row.header to row.text)
    assertEquals(RowInsets(), row.insets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/119
   *
   * A row whose icon is on its label (More Actions' "Debug 'Forever'") shows that icon.
   */
  @Test
  fun aLabelsIconIsTheRowsIcon() {
    val label =
      BeLabel(false).also {
        it.text.set("Debug 'Forever'")
        it.icon.set(EmptyIconModel(16, 16))
      }
    val row = BeRow.of(BeTreeGridLine(listOf(label))) { "debug.svg" }
    assertEquals("debug.svg", row.icon)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/976
   *
   * A class in Choose Target comes with a `RowIcon`: the class and the lock of its visibility.
   */
  @Test
  fun aRowIconShowsAllItsPictures() {
    val label =
      BeLabel(false).also {
        it.text.set("ShapeTest")
        it.icon.set(RowIconModel(listOf(EmptyIconModel(16, 1), EmptyIconModel(16, 2))))
      }
    val row =
      BeRow.of(BeTreeGridLine(listOf(label))) { icon ->
        (icon as? EmptyIconModel)?.let { "${it.height}.svg" }
      }
    assertEquals("1.svg" to listOf("2.svg"), row.icon to row.moreIcons)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/875
   *
   * Alt+Enter showed `<html>Migrate 'broken' type to 'String'</html>` with its tags. A name that
   * doesn't start with `<html>` stays as it is, e.g. one with a type parameter.
   */
  @Test
  fun anHtmlLabelShowsWithoutItsTags() {
    fun shown(name: String) =
      BeRow.of(BeTreeGridLine(listOf(BeLabel(false).also { it.text.set(name) }))) { null }.text
    assertEquals(
      "Migrate 'broken' type to 'String'",
      shown("<html>Migrate 'broken' type to 'String'</html>"),
    )
    assertEquals("Change to List<String>", shown("Change to List<String>"))
  }
}
