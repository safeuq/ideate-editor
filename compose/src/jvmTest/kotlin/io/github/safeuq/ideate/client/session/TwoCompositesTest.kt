package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileEditorId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pending row 112: the backend made a second composite (29) for Main.java while composite 24 was
 * recorded. The edit session built for the new text control must name 29, take `text-editor#29`,
 * and not hold the user's actions.
 */
class TwoCompositesTest {
  private val path = "/demo/Main.java"
  private val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "Main.java"))
  private val projectId = RdProjectId("project")

  private fun composite(index: Int) =
    RdFileEditorCompositeId(documentId.fileId, "c", index, projectId)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A file open in two parts of the window: when the newest editor closes, the file still has the
   * other one's composite. The file had none, so its tab counted as closed.
   */
  @Test
  fun theOtherCompositeStaysWhenTheNewestEnds() {
    val compositeIds = mutableMapOf<String, RdFileEditorCompositeId>()
    val live = mutableSetOf<RdFileEditorCompositeId>()
    val lifetimes = (1..3).associateWith { LifetimeDefinition() }
    lifetimes.forEach { (index, lifetime) ->
      compositeIds.recordComposite(path, composite(index), lifetime, live)
    }
    lifetimes.getValue(2).terminate()
    assertEquals(composite(3), compositeIds[path])
    lifetimes.getValue(3).terminate()
    assertEquals(composite(1), compositeIds[path])
    lifetimes.getValue(1).terminate()
    assertEquals(null, compositeIds[path])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/223
   *
   * The newest composite is used and actions are not held.
   */
  @Test
  fun theNewestCompositeIsUsedAndActionsAreNotHeld() {
    val compositeIds = mutableMapOf<String, RdFileEditorCompositeId>()
    val first = LifetimeDefinition()
    val second = LifetimeDefinition()
    val live = mutableSetOf<RdFileEditorCompositeId>()
    compositeIds.recordComposite(path, composite(24), first, live)
    compositeIds.recordComposite(path, composite(29), second, live)
    assertEquals(composite(29), compositeIds[path])

    val control =
      KernelAwareTextControlId(
        "editor",
        documentId,
        29,
        TextControlLocation.EditorTab,
        "c",
        projectId,
      )
    val identity = requireNotNull(EditorIdentity.of(documentId, control, compositeIds[path]))
    val sent = mutableListOf<RdRequest>()
    val logged = mutableListOf<String>()
    val session =
      EditSession(
        identity,
        CommandChain(),
        { request -> sent.size.toLong().also { sent += request } },
        changed = {},
        log = { logged += it },
      )
    val document = RdDocumentVersion(0, VersionHashes.reset("ab"))
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange("ab", documentId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
    val real = RdFileEditorId(composite(29), EditorIdentity.TEXT_EDITOR_PROVIDER, 29)
    session.fileEditorArrived(real)
    assertTrue(identity.fileEditorKnown, "text-editor#29 accepted")
    assertEquals(real, identity.fileEditorId)

    session.moveCaret(1)
    assertTrue(sent.isNotEmpty(), "the caret move went out at once")
    assertFalse(logged.any { it.startsWith("Holding") }, "nothing held: $logged")

    // The old composite ending leaves the newer one recorded; the newer one ending removes it.
    first.terminate()
    assertEquals(composite(29), compositeIds[path])
    second.terminate()
    assertFalse(path in compositeIds)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/804
   *
   * A file renamed while it is open: closing it takes the entry of its new path away.
   */
  @Test
  fun aRenamedFilesCompositeEnds() {
    val compositeIds = mutableMapOf<String, RdFileEditorCompositeId>()
    val lifetime = LifetimeDefinition()
    compositeIds.recordComposite(path, composite(24), lifetime, mutableSetOf())
    compositeIds.rename(path, "/demo/Renamed.java")
    lifetime.terminate()
    assertEquals(emptyMap(), compositeIds)
  }
}
