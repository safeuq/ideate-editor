package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * A key that needs the rows on the screen, e.g. Left or Copy, pressed in [view] on the file at
 * [path]. [withoutRows] does the same on the newest file when the view doesn't draw any more. An
 * [edits] key changes the text, so the next one needs new rows.
 */
class WaitingKey(
  val actionId: String,
  val view: Any,
  val path: String,
  val edits: Boolean,
  val withoutRows: (EditorFile) -> Unit,
)

/**
 * Keeps what the user does in order. IntelliJ handles one key after the other, each on the finished
 * text. Here a letter changes the text on the rd thread and the view draws it a moment later, but
 * only the view knows the rows a caret key goes by. So a key pressed before the letters are drawn
 * waits for them, and everything after it waits behind it (issue 924):
 *
 *     a b Left X   →   [a] [b] | Left waits until "ab" is drawn | [X]
 *
 * Nothing waits forever: a view that stops drawing says so ([stopsDrawing]), and then all of it
 * runs on the newest text.
 */
class InputOrder
internal constructor(
  /** Runs an action on the rd thread, after those queued before; `dropped` when that fails. */
  private val queue: (dropped: () -> Unit, action: () -> Unit) -> Unit,
  private val failed: (Throwable) -> Unit,
  private val isOnRd: () -> Boolean,
  /** On the rd thread: puts all letters typed into the state. */
  private val showEdits: () -> Unit,
  /** On the rd thread: the lowest [EditorFile.changes] the state has for a path, 0 for none. */
  private val changesOf: (path: String) -> Int,
  /** On the rd thread, for keys that no view draws: with the carets letters go to now. */
  private val fileOf: (path: String) -> EditorFile?,
  /**
   * On the rd thread: actions go to the document at this path until one selects another, null: to
   * the selected one again.
   */
  private val inputGoesTo: (path: String?) -> Unit,
) {
  /** What [view] has to draw before its key runs. */
  class ToDraw(val view: Any, val changes: Int)

  /** Read in the composition of a view, which then calls [drawn]. */
  var toDraw by mutableStateOf<ToDraw?>(null)
    private set

  private sealed interface Step

  private class Key(val key: WaitingKey) : Step

  private class Action(val dropped: () -> Unit, val run: () -> Unit) : Step

  /** Guarded by itself. The first one is always a [Key]. */
  private val waiting = ArrayDeque<Step>()
  private val asked = AtomicInteger()
  private val done = AtomicInteger()

  /** [EditorFile.changes] of the last edit of each file. */
  private val lastEdits = ConcurrentHashMap<String, Int>()

  /** The thread that runs a waiting key now: what the key does goes before all that waits. */
  @Volatile private var runner: Thread? = null

  /** Set while keys run without a view, on the rd thread. */
  private var isInline = false

  /** The text of the file at [path] changed. */
  internal fun edited(path: String, changes: Int) {
    lastEdits[path] = changes
  }

  /**
   * Runs [action] on the rd thread in its turn. A caret move that comes with its place [isPlaced]:
   * a key right after it doesn't wait, the view knows where the caret goes.
   */
  internal fun post(isPlaced: Boolean = false, dropped: () -> Unit = {}, action: () -> Unit) {
    if (isInline && isOnRd()) return action()
    if (!isPlaced) asked.incrementAndGet()
    val run = {
      try {
        action()
      } finally {
        if (!isPlaced) done.incrementAndGet()
      }
    }
    // The rd thread's own actions aren't the user's.
    if (runner === Thread.currentThread() || isOnRd()) return queue(dropped, run)
    synchronized(waiting) {
      if (waiting.isEmpty()) queue(dropped, run) else waiting += Action(dropped, run)
    }
  }

  /**
   * Whether [key] waits: letters typed before it aren't in [shown], the file its view drew last. If
   * not, the view runs it now.
   */
  fun waits(key: WaitingKey, shown: EditorFile): Boolean {
    if (runner === Thread.currentThread()) return false
    synchronized(waiting) {
      val isDrawn =
        waiting.isEmpty() &&
          asked.get() == done.get() &&
          shown.changes >= (lastEdits[key.path] ?: 0)
      if (isDrawn) return false
      waiting += Key(key)
      if (waiting.size == 1) ask(key)
    }
    return true
  }

  /** When that fails, or the session has ended, the key and what is behind it don't wait on. */
  private fun ask(key: WaitingKey): Unit =
    queue({ stopsDrawing(key.view) }) {
      showEdits()
      val changes = changesOf(key.path)
      lastEdits[key.path] = changes
      synchronized(waiting) {
        if ((waiting.firstOrNull() as? Key)?.key === key) toDraw = ToDraw(key.view, changes)
      }
    }

  /**
   * [view] shows the file with [changes]. If its key waited for them, it runs now, with [perform].
   * Keys that wait together go together, so a key held down in a huge file doesn't run on after it
   * is released.
   */
  fun drawn(view: Any, changes: Int, perform: (actionId: String) -> Unit) {
    synchronized(waiting) {
      val next = toDraw ?: return
      if (next.view !== view || changes < next.changes) return
      toDraw = null
    }
    runner = Thread.currentThread()
    try {
      do {
        val key = synchronized(waiting) { (waiting.firstOrNull() as? Key)?.key }
        if (key == null || key.view !== view) break
        try {
          perform(key.actionId)
        } finally {
          // The session can have ended meanwhile.
          synchronized(waiting) { waiting.removeFirstOrNull() }
        }
      } while (!key.edits)
    } finally {
      runner = null
      goOn()
    }
  }

  private fun goOn() =
    synchronized(waiting) {
      while (true) {
        val action = waiting.firstOrNull() as? Action ?: break
        waiting.removeFirst()
        queue(action.dropped, action.run)
      }
      (waiting.firstOrNull() as? Key)?.let { ask(it.key) }
      Unit
    }

  /**
   * [view] is hidden, closed or in the background. If a key waits for it, all that waits runs on
   * the newest text, in the same order. Null: the session ends, so for every view.
   */
  fun stopsDrawing(view: Any?) {
    synchronized(waiting) {
      if (waiting.none { it is Key && (view == null || it.key.view === view) }) return
      toDraw = null
      val steps = waiting.toList()
      waiting.clear()
      queue({ steps.forEach { (it as? Action)?.dropped?.invoke() } }) {
        steps.forEach(::runInline)
        inputGoesTo(null)
      }
    }
  }

  private fun runInline(step: Step) {
    isInline = true
    try {
      when (step) {
        is Action -> step.run()
        is Key -> {
          inputGoesTo(step.key.path)
          showEdits()
          fileOf(step.key.path)?.let(step.key.withoutRows)
        }
      }
    } catch (failure: Throwable) {
      // The letters after it still go in.
      failed(failure)
      (step as? Action)?.dropped?.invoke()
    } finally {
      isInline = false
    }
  }
}
