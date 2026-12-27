package io.github.safeuq.ideate.client.android

import android.content.ContentResolver
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private const val AUTHORITY = "test.documents"

/** The files of [root], as the system's own file provider offers them. */
class FolderProvider : DocumentsProvider() {
  override fun onCreate() = true

  override fun queryRoots(projection: Array<String>?): Cursor = error("not asked")

  override fun queryDocument(id: String, projection: Array<String>?): Cursor = error("not asked")

  override fun queryChildDocuments(id: String, projection: Array<String>?, sort: String?): Cursor =
    error("not asked")

  override fun isChildDocument(parent: String, child: String) = true

  override fun createDocument(parent: String, type: String, name: String): String {
    types += type
    var file = root.resolve(name)
    if (!file.createNewFile()) file = root.resolve("$name (1)").also { it.createNewFile() }
    return file.name
  }

  override fun deleteDocument(id: String) {
    root.resolve(id).delete()
  }

  override fun openDocument(
    id: String,
    mode: String,
    signal: CancellationSignal?,
  ): ParcelFileDescriptor {
    if (readOnly && 'w' in mode) throw java.io.FileNotFoundException("read-only")
    return ParcelFileDescriptor.open(root.resolve(id), ParcelFileDescriptor.parseMode(mode))
  }

  companion object {
    lateinit var root: File
    var readOnly = false
    val types = mutableListOf<String>()
  }
}

/** Where a download goes on Android (issue 869). */
@RunWith(RobolectricTestRunner::class)
class DownloadDocumentsTest {
  private val scratch = Files.createTempDirectory("documents-test").toFile()
  private val chosen = scratch.resolve("chosen").apply { mkdir() }
  private val resolver: ContentResolver
    get() = RuntimeEnvironment.getApplication().contentResolver

  @Before
  fun provide() {
    FolderProvider.root = chosen
    FolderProvider.readOnly = false
    FolderProvider.types.clear()
    Robolectric.buildContentProvider(FolderProvider::class.java)
      .create(
        ProviderInfo().apply {
          authority = AUTHORITY
          exported = true
          grantUriPermissions = true
          readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
          writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
        },
      )
  }

  @After
  fun clean() {
    // Plain files only, no links.
    scratch.deleteRecursively()
  }

  private fun arrived(text: String) = scratch.resolve("arrived").apply { writeText(text) }

  private fun document(name: String): Uri = DocumentsContract.buildDocumentUri(AUTHORITY, name)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * Several files go into the folder, none over another. One that can't be written leaves nothing,
   * and a name without anything in it is refused.
   */
  @Test
  fun severalFilesGoIntoTheFolder() {
    val folder = DocumentFolder(resolver, DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root"))
    folder.save("a", arrived("first"))
    folder.save("../a", arrived("second"))
    fun saved() = chosen.listFiles()!!.associate { it.name to it.readText() }
    assertEquals(mapOf("a" to "first", "a (1)" to "second"), saved())
    FolderProvider.readOnly = true
    assertFailsWith<IOException> { folder.save("b", arrived("third")) }
    assertFailsWith<IOException> { folder.save("../", arrived("third")) }
    folder.close()
    assertEquals(setOf("a", "a (1)"), saved().keys)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * The system's dialog has made the document already: without the file it goes again. A file that
   * the user chose to replace stays as it was.
   */
  @Test
  fun anEmptyDocumentDoesNotStay() {
    val file = chosen.resolve("a.txt")
    file.createNewFile()
    NewDocument(resolver, document("a.txt")).apply { save("a.txt", arrived("text")) }.close()
    assertEquals("text", file.readText())

    NewDocument(resolver, document("a.txt")).close()
    assertEquals("text", file.readText())

    file.writeText("")
    NewDocument(resolver, document("a.txt")).close()
    assertEquals(emptyList(), chosen.list()!!.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * The system leaves the name alone, and counts a taken one before its extension, only when the
   * type is the extension's own. It was `note.txt (1)`.
   */
  @Test
  fun theTypeIsTheExtensionsOwn() {
    shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("txt", "text/plain")
    val folder = DocumentFolder(resolver, DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root"))
    for (name in listOf("a.TXT", "b.unknown", "Makefile")) folder.save(name, arrived(""))
    val anyType = "application/octet-stream"
    assertEquals(listOf("text/plain", anyType, anyType), FolderProvider.types.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * An empty file from the backend is a file like any other.
   */
  @Test
  fun anEmptyFileIsSaved() {
    chosen.resolve("a.txt").createNewFile()
    NewDocument(resolver, document("a.txt")).apply { save("a.txt", arrived("")) }.close()
    assertEquals(listOf("a.txt"), chosen.list()!!.toList())
  }
}
