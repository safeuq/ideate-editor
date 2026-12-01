package io.github.safeuq.ideate.client.desktop

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.PrintStream
import java.time.ZonedDateTime

/**
 * The app's log file (row 115), as JetBrains Client's idea.log: System.out and System.err go to the
 * console and to [file]. The file rolls at [sizeLimit] bytes (ideate.log → ideate.1.log …
 * ideate.[count].log, the oldest dropped), as JulLogger.LOG_FILE_SIZE_LIMIT and LOG_FILE_COUNT.
 * Join links never reach the file: a link's fragment (`#jt=…&fp=…`) becomes `#<token>`, line by
 * line, so a link split across two writes is still masked. Ids such as `text-editor#29` stay, as
 * the log needs them.
 */
class LogFile(
  private val file: File,
  private val sizeLimit: Long = 10_000_000,
  private val count: Int = 12,
) : OutputStream() {
  private val line = ByteArrayOutputStream()
  private var output: FileOutputStream

  init {
    val folder = requireNotNull(file.parentFile) { "Log file $file has no folder" }
    folder.mkdirs()
    if (file.length() >= sizeLimit) roll()
    output = FileOutputStream(file, true)
  }

  @Synchronized
  override fun write(byte: Int) {
    line.write(byte)
    if (byte == '\n'.code) flushLine()
  }

  @Synchronized
  override fun flush() {
    output.flush()
  }

  @Synchronized
  override fun close() {
    if (line.size() > 0) flushLine()
    output.close()
  }

  private fun flushLine() {
    val masked = mask(line.toString(Charsets.UTF_8))
    line.reset()
    output.write(masked.toByteArray(Charsets.UTF_8))
    output.flush()
    if (file.length() >= sizeLimit) {
      output.close()
      roll()
      output = FileOutputStream(file, true)
    }
  }

  private fun roll() {
    val base = file.name.removeSuffix(".log")
    fun numbered(index: Int) = File(file.parentFile, "$base.$index.log")
    numbered(count).delete()
    for (index in count - 1 downTo 1) numbered(index)
      .takeIf { it.exists() }
      ?.renameTo(numbered(index + 1))
    file.renameTo(numbered(1))
  }

  companion object {
    private val token = Regex("#[A-Za-z_]+=\\S*")

    fun mask(text: String): String = token.replace(text, "#<token>")

    /** `<data>/logs/ideate.log` for `-Dideate.data`, else ~/Library/Logs/Ideate on macOS. */
    fun path(dataFolder: File, dataFolderGiven: Boolean): File =
      if (!dataFolderGiven && System.getProperty("os.name").startsWith("Mac")) {
        File(System.getProperty("user.home"), "Library/Logs/Ideate/ideate.log")
      } else {
        dataFolder.resolve("logs/ideate.log")
      }

    /** Sends System.out and System.err to the console and [file], and logs uncaught exceptions. */
    fun install(file: File, dataFolder: File) {
      val log = LogFile(file)
      System.setOut(PrintStream(Tee(System.out, log), true, Charsets.UTF_8))
      System.setErr(PrintStream(Tee(System.err, log), true, Charsets.UTF_8))
      // jpackage's launcher sets jpackage.app-version; a Gradle run has none.
      println(
        "${ZonedDateTime.now()} Ideate ${System.getProperty("jpackage.app-version") ?: "dev"} " +
          "starts; data folder $dataFolder",
      )
      val previous = Thread.getDefaultUncaughtExceptionHandler()
      Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        System.err.println("Uncaught exception in thread ${thread.name}")
        throwable.printStackTrace()
        previous?.uncaughtException(thread, throwable)
      }
    }
  }

  private class Tee(private val console: OutputStream, private val log: OutputStream) :
    OutputStream() {
    override fun write(byte: Int) {
      console.write(byte)
      log.write(byte)
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
      console.write(bytes, offset, length)
      log.write(bytes, offset, length)
    }

    override fun flush() {
      console.flush()
      log.flush()
    }
  }
}
