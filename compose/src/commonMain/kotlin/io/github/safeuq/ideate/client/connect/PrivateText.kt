package io.github.safeuq.ideate.client.connect

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/**
 * A text in a [file] only the user's account can read, replaced in one step: a process that ends
 * while writing leaves the old text or the new one. An empty text deletes the file.
 */
class PrivateText(private val file: File) : StoredText {
  private val next = File(file.path + ".new")

  override fun read(): String? = file.takeIf { it.isFile }?.readText()

  @Synchronized
  override fun write(text: String) {
    // Not thrown: a full disk must not end the session whose text this is.
    try {
      Files.deleteIfExists(next.toPath())
      if (text.isEmpty()) {
        Files.deleteIfExists(file.toPath())
        return
      }
      // Windows has no POSIX permissions; the user's profile folder protects the file there.
      if ("posix" in file.toPath().fileSystem.supportedFileAttributeViews())
        Files.createFile(
          next.toPath(),
          PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")),
        )
      next.writeText(text)
      Files.move(
        next.toPath(),
        file.toPath(),
        StandardCopyOption.REPLACE_EXISTING,
        StandardCopyOption.ATOMIC_MOVE,
      )
    } catch (failure: IOException) {
      println("${file.name} not written: ${failure::class.simpleName}")
    }
  }
}
