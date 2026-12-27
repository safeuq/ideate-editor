package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.RdTaskResult
import com.jetbrains.rd.ide.model.FileTransmissionChunk
import com.jetbrains.rd.ide.model.FileTransmissionModel
import com.jetbrains.rd.ide.model.FileTransmissionRequest
import com.jetbrains.rd.ide.model.FileTransmissionSession
import com.jetbrains.rd.ide.model.RemoteFileAddress
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.isAlive
import com.jetbrains.rd.util.reactive.IScheduler
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.StoredText
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Where downloads go; the platform sets it at the start. */
object DownloadFolders {
  /**
   * Holds a file until all of it has arrived. Null: this platform can't save files yet, and
   * Download File to Local Machine is greyed.
   */
  var unfinished: File? = null
    internal set

  private var processId = 0L

  /** The folder chosen last. */
  var storage: StoredText? = null

  /**
   * Names the files that didn't arrive, until a session on screen shows it: the one that was
   * fetching them may have ended, and another taken its place.
   */
  val missed = MutableStateFlow<String?>(null)

  val initial: String
    get() =
      storage?.read()?.takeIf { File(it).isDirectory } ?: System.getProperty("user.home").orEmpty()

  internal fun newUnfinished(): File {
    val folder = checkNotNull(unfinished) { "No folder for unfinished downloads" }
    folder.mkdirs()
    return File.createTempFile("$processId-", ".tmp", folder)
  }

  /**
   * Files can be saved from now on. Removes what an Ideate that was killed left in [unfinished];
   * another one may be running. The caller names the process: Android has no `ProcessHandle`.
   */
  fun start(unfinished: File, processId: Long, isRunning: (processId: Long) -> Boolean) {
    this.processId = processId
    this.unfinished = unfinished
    unfinished.listFiles().orEmpty().forEach { file ->
      val owner = file.name.substringBefore('-').toLongOrNull() ?: return@forEach
      if (!isRunning(owner)) file.delete()
    }
  }
}

/** Where the files of one download go. Not called on the main thread. */
fun interface DownloadTarget {
  /** Puts the whole [file] there under [name], which comes from the backend; may move it. */
  fun save(name: String, file: File)

  /** The download is over, whether or not everything was saved. */
  fun close() {}
}

/**
 * Fetches files from the backend over [model] (docs/plans/file-transfer.md): `fetchFile` asks for
 * one, a session in `sessions` carries its chunks, and each is answered with `ack`. [onRd] runs on
 * [scheduler]. When [lifetime] ends, a download stops with a message.
 */
internal class FileDownloads(
  private val lifetime: Lifetime,
  private val model: FileTransmissionModel,
  private val scheduler: IScheduler,
  private val onRd: (() -> Unit) -> Unit,
  /** Shows a task with what cancels it; null: it is over. */
  private val showTask: (id: Long, BackgroundTask?, cancel: () -> Unit) -> Unit,
  private val log: (String) -> Unit,
) {
  /** Below 0: the backend's tasks count up from 0. */
  private var lastTask = 0L

  init {
    // The registry's defaults; with the experimental mode off only the chunk size counts.
    model.chunkSizeKB.set(512)
    model.packetSizeKB.set(16)
    model.ackSizeKB.set(1024)
    model.experimentalMode.set(false)
  }

  /** Saves [files] in [target]; on the rd thread. */
  fun start(files: List<RemoteFileAddress>, target: DownloadTarget) {
    val id = --lastTask
    // Not a child of the session's job: the end of the connection must still give its message.
    val job = Job()
    fun show(file: RemoteFileAddress, done: Int) =
      showTask(
        id,
        BackgroundTask(
          id,
          IdeateBundle.message("remote.files.loading.title", files.size),
          text = file.name,
          fraction = (done.toDouble() / files.size).takeIf { files.size > 1 },
          cancellable = true,
        ),
        job::cancel,
      )
    show(files.first(), 0)
    CoroutineScope(job + Dispatchers.IO).launch {
      val failed = mutableListOf<String>()
      try {
        files.forEachIndexed { index, file ->
          onRd { if (job.isActive) show(file, index) }
          try {
            download(file, target)
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (failure: Exception) {
            // Not the message: it can hold the path.
            log("A file was not downloaded: ${failure.javaClass.name}")
            failed += file.name
          }
        }
      } finally {
        target.close()
        // Not through [onRd]: it drops what comes after the connection's end.
        showTask(id, null) {}
        if (failed.isNotEmpty())
          DownloadFolders.missed.value =
            if (lifetime.isAlive) IdeateBundle.message("remote.files.failed", failed.joinToString())
            else IdeateBundle.message("remote.files.connection.ended", failed.joinToString())
        job.complete()
      }
    }
  }

  private suspend fun download(address: RemoteFileAddress, target: DownloadTarget) {
    val unfinished = DownloadFolders.newUnfinished()
    try {
      receive(FileTransmissionRequest(address.name, address.uuid), unfinished)
      target.save(address.name, unfinished)
    } finally {
      unfinished.delete()
    }
  }

  private suspend fun receive(request: FileTransmissionRequest, target: File) {
    val chunks = Channel<FileTransmissionChunk>(Channel.UNLIMITED)
    val transfer = lifetime.createNested()
    transfer.onTermination { chunks.close(IOException("The connection ended")) }
    var prepared: FileTransmissionRequest? = null
    val session = FileTransmissionSession()
    try {
      onRd {
        model.fetchFile.start(transfer, request).result.advise(transfer) { result ->
          val answer = (result as? RdTaskResult.Success)?.value
          if (answer == null) chunks.close(IOException("The backend has no such file"))
          else {
            prepared = answer
            session.chunk.adviseOn(transfer, scheduler) { chunks.trySend(it) }
            model.sessions[answer] = session
          }
        }
      }
      target.outputStream().use { output ->
        for (chunk in chunks) {
          chunk.error?.let { throw IOException("The backend stopped sending") }
          output.write(chunk.bytes)
          if (chunk.eof) return
          session.ack.fire(Unit)
        }
      }
    } finally {
      onRd {
        prepared?.let(model.sessions::remove)
        transfer.terminate()
      }
    }
  }
}

/** [name] comes from the other computer: without what could lead out of a folder. */
fun cleanFileName(name: String): String = name.replace("/", "").replace("\\", "").replace("..", "")

/**
 * Moves [file] into [folder] as [name], or as `name_1.txt`, `name_2.txt`, … when that is taken.
 * [name] comes from the backend, so it may not lead out of [folder].
 */
internal fun moveInto(folder: File, name: String, file: File): File {
  val clean = cleanFileName(name)
  val base = clean.substringBeforeLast('.')
  val extension = clean.substring(base.length)
  var number = 0
  while (true) {
    val target = File(folder, if (number == 0) clean else "${base}_$number$extension")
    if (target.toPath().normalize().parent != folder.toPath().normalize())
      throw IOException("Not a file name")
    try {
      Files.move(file.toPath(), target.toPath())
      return target
    } catch (_: FileAlreadyExistsException) {
      number++
    }
  }
}
