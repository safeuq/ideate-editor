package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.impl.RdTask
import com.jetbrains.rd.ide.model.FileTransmissionChunk
import com.jetbrains.rd.ide.model.FileTransmissionModel
import com.jetbrains.rd.ide.model.FileTransmissionRequest
import com.jetbrains.rd.ide.model.FileTransmissionSession
import com.jetbrains.rd.ide.model.RemoteFileAddress
import com.jetbrains.rd.ide.model.SplitIde
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.isAlive
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.launch

/**
 * The files of this computer that the backend may fetch (docs/plans/file-transfer.md): only those
 * given to [offer], each once, until [lifetime], the connection's, ends. The backend's `fetchFile`
 * asks for one, then opens a session in `sessions`, which gets the chunks and answers each with
 * `ack`. Everything but the reading is on the rd thread, where [onRd] runs its argument.
 */
internal class FileOffers(
  private val lifetime: Lifetime,
  model: FileTransmissionModel,
  private val onRd: (() -> Unit) -> Unit,
  private val log: (String) -> Unit,
) {
  private val offered = mutableMapOf<FileTransmissionRequest, File>()

  /** Asked for; the backend's session for it comes next. */
  private val fetched = mutableMapOf<FileTransmissionRequest, File>()

  init {
    model.fetchFile.set { _, request ->
      val file = offered.remove(request)
      if (file != null) fetched[request] = file
      RdTask.fromResult(request.takeIf { file != null })
    }
    // The client's own downloads are in here too.
    model.sessions.view(lifetime) { sessionLifetime, request, session ->
      fetched.remove(request)?.let { send(it, session, sessionLifetime) }
    }
    lifetime.onTermination {
      offered.clear()
      fetched.clear()
    }
  }

  fun offer(file: File): RemoteFileAddress {
    val address = RemoteFileAddress(file.name, UUID.randomUUID(), SplitIde.Client)
    offered[FileTransmissionRequest(address.name, address.uuid)] = file
    return address
  }

  private fun send(file: File, session: FileTransmissionSession, sessionLifetime: Lifetime) {
    val acknowledged = Channel<Unit>(Channel.UNLIMITED)
    sessionLifetime.onTermination { acknowledged.close() }
    session.ack.advise(sessionLifetime) { acknowledged.trySend(Unit) }
    fun fire(chunk: FileTransmissionChunk) = onRd {
      if (sessionLifetime.isAlive) session.chunk.fire(chunk)
    }
    CoroutineScope(Dispatchers.IO).launch {
      try {
        // Not a pipe or a device, whose reading never ends.
        if (!file.isFile) throw IOException("Not a file")
        file.inputStream().use { input ->
          val buffer = ByteArray(CHUNK_SIZE)
          while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            fire(FileTransmissionChunk(buffer.copyOf(count), false, null))
            acknowledged.receive()
          }
        }
        fire(FileTransmissionChunk(ByteArray(0), true, null))
      } catch (_: ClosedReceiveChannelException) {
        // The backend or the user stopped it, or the connection ended.
      } catch (failure: Exception) {
        // Neither here nor to the backend the message: it holds the path.
        log("A file was not sent: ${failure.javaClass.name}")
        fire(FileTransmissionChunk(ByteArray(0), true, "The file can't be read"))
      }
    }
  }
}

private const val CHUNK_SIZE = 512 * 1024
