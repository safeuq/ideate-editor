package io.github.safeuq.ideate.client.connect

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The `.xml` files of one folder in Ideate's own data, by file name without the extension. */
class StoredFolder(private val folder: File) {
  fun names(): List<String> =
    folder
      .listFiles { file -> file.isFile && file.name.endsWith(EXTENSION) }
      .orEmpty()
      .map { it.name.removeSuffix(EXTENSION) }
      .sorted()

  fun read(name: String): String = file(name).readText()

  /** Writes a temporary file and moves it over, so a crash never leaves half a file. */
  fun write(name: String, text: String) {
    val file = file(name)
    Files.createDirectories(folder.toPath())
    val temporary = File(folder, "${file.name}.tmp")
    temporary.writeText(text)
    Files.move(
      temporary.toPath(),
      file.toPath(),
      StandardCopyOption.ATOMIC_MOVE,
      StandardCopyOption.REPLACE_EXISTING,
    )
  }

  fun delete(name: String) {
    Files.deleteIfExists(file(name).toPath())
  }

  private fun file(name: String) = File(folder, name + EXTENSION)

  companion object {
    private const val EXTENSION = ".xml"

    /**
     * `CURRENT_NAME_CONVERTER`, `FileUtil.sanitizeFileName(name, false)`, which IntelliJ's scheme
     * manager names its files with: letters, digits, `_ $ @ -` and spaces stay, other Latin-1
     * characters become `_`, the rest are left out. "Mac OS X 10.5+ copy" → "Mac OS X 10_5_ copy".
     * A name already in [taken] gets a number from 2 (`UniqueNameGenerator`); upper and lower case
     * count as the same, as on a Mac's disk.
     */
    fun fileNameFor(name: String, taken: Collection<String>): String {
      val clean = buildString {
        for (char in name) {
          when {
            char.code !in 1..254 -> Unit
            Character.isJavaIdentifierPart(char) || char in " @-" -> append(char)
            else -> append('_')
          }
        }
      }
      return generateSequence(1) { it + 1 }
        .map { number -> if (number == 1) clean else clean + number }
        .first { candidate -> taken.none { it.equals(candidate, ignoreCase = true) } }
    }
  }
}
