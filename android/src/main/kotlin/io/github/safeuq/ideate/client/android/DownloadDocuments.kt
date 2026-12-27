package io.github.safeuq.ideate.client.android

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.DownloadFolders
import io.github.safeuq.ideate.client.session.DownloadTarget
import io.github.safeuq.ideate.client.session.cleanFileName
import java.io.File
import java.io.IOException

/**
 * The type the system itself gives [name]. With any other it adds that type's extension, or counts
 * a taken name as `a.txt (1)` instead of `a (1).txt`.
 */
private fun typeOf(name: String): String =
  MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
    ?: "application/octet-stream"

/** Android's dialogs: one file gets a place and a name, several get a folder (issue 869). */
@Composable
internal fun DownloadDocumentChooser(
  names: List<String>,
  onChoose: (DownloadTarget) -> Unit,
  onCancel: () -> Unit,
) {
  // The download outlives the activity.
  val resolver = LocalContext.current.applicationContext.contentResolver
  val newDocument =
    rememberLauncherForActivityResult(
      ActivityResultContracts.CreateDocument(typeOf(names.first())),
    ) { uri ->
      if (uri == null) onCancel() else onChoose(NewDocument(resolver, uri))
    }
  val folder =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri == null) onCancel() else onChoose(DocumentFolder(resolver, uri))
    }
  // Saved: the activity can be made anew under the open dialog, whose answer still arrives.
  var asked by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    if (asked) return@LaunchedEffect
    asked = true
    try {
      if (names.size == 1) newDocument.launch(cleanFileName(names.single()))
      else folder.launch(null)
    } catch (_: ActivityNotFoundException) {
      onCancel()
      DownloadFolders.missed.value =
        IdeateBundle.message("remote.files.failed", names.joinToString())
    }
  }
}

/** The document that the system's dialog made; it is empty until the download is complete. */
// shortcut: it stays, empty, when Android ends the process midway; note its address if it matters.
internal class NewDocument(private val resolver: ContentResolver, private val uri: Uri) :
  DownloadTarget {
  private var saved = false

  override fun save(name: String, file: File) {
    resolver.write(uri, file)
    saved = true
  }

  /** The user may have chosen to replace a file: one with something in it stays. */
  override fun close() {
    if (saved) return
    runCatching {
      val size = resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
      if (size == 0L) DocumentsContract.deleteDocument(resolver, uri)
    }
  }
}

/** A folder; its provider gives a file whose name is taken another one, e.g. `a (1).txt`. */
internal class DocumentFolder(private val resolver: ContentResolver, tree: Uri) : DownloadTarget {
  private val folder =
    DocumentsContract.buildDocumentUriUsingTree(
      tree,
      DocumentsContract.getTreeDocumentId(tree),
    )

  override fun save(name: String, file: File) {
    val clean = cleanFileName(name)
    if (clean.isBlank() || clean == ".") throw IOException("Not a file name")
    val document =
      DocumentsContract.createDocument(resolver, folder, typeOf(clean), clean)
        ?: throw IOException("The document was not created")
    resolver.write(document, file)
  }
}

/** Removes the document when not all of [file] could be written. */
private fun ContentResolver.write(document: Uri, file: File) {
  try {
    val output = openOutputStream(document, "wt") ?: throw IOException("The document is gone")
    output.use { file.inputStream().use { input -> input.copyTo(it) } }
  } catch (failure: Exception) {
    runCatching { DocumentsContract.deleteDocument(this, document) }
    throw failure
  }
}
