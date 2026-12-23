package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.testing.MemoryText
import kotlin.test.Test
import kotlin.test.assertEquals

class ConnectionHistoryTest {

  /**
   * As the Android app wrote it with org.json before 2026-11-17: null values (here project,
   * openFile) left out.
   */
  private val writtenByOrgJson =
    """[{"kind":"LINK","name":"smoke · 127.0.0.1:5991","host":"127.0.0.1","port":5991,""" +
      """"fingerprint":"A7FD8A50","lastLink":"tcp://127.0.0.1:5991#jt=e29d662f&fp=A7FD8A50","identity":"MIIB…","lastConnected":1763290000000}]"""

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/381
   *
   * Reads history written by org.json.
   */
  @Test
  fun readsHistoryWrittenByOrgJson() {
    val entry = ConnectionHistory(MemoryText(writtenByOrgJson)).entries().single()
    assertEquals(ConnectionKind.LINK, entry.kind)
    assertEquals(5991, entry.port)
    assertEquals(null, entry.project)
    assertEquals(null, entry.openFile)
    assertEquals(1763290000000, entry.lastConnected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/381
   *
   * Saves newest first one per key and reads back.
   */
  @Test
  fun savesNewestFirstOnePerKeyAndReadsBack() {
    val storage = MemoryText(writtenByOrgJson)
    val history = ConnectionHistory(storage)
    val old = history.entries().single()
    val termux =
      old.copy(
        kind = ConnectionKind.TERMUX,
        name = "This phone · smoke",
        project = "/data/data/com.termux/files/home/smoke",
        openFile = "/x/Main.java",
      )
    history.save(termux)
    history.save(old.copy(lastConnected = 1763290100000))
    assertEquals(
      listOf(ConnectionKind.LINK, ConnectionKind.TERMUX),
      history.entries().map { it.kind },
    )
    assertEquals(1763290100000, history.entries().first().lastConnected)
    assertEquals(termux, ConnectionHistory(MemoryText(storage.text)).entries()[1])
    history.remove(termux)
    assertEquals(1, history.entries().size)
  }

  private fun link(project: String, at: Long, identity: String = "first") =
    SavedConnection(
      ConnectionKind.LINK,
      "$project · 127.0.0.1:5990",
      "127.0.0.1",
      5990,
      "/work/$project",
      "A7FD8A50",
      "tcp://127.0.0.1:5990#jt=$identity&fp=A7FD8A50",
      identity,
      openFile = null,
      lastConnected = at,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/490
   *
   * Each project of a backend has its own row, and removing one leaves the others. The backend's
   * link and the accepted identity are the same for all of them, so a save renews both on every row
   * of that address, and only there.
   */
  @Test
  fun eachProjectOfABackendHasItsOwnRow() {
    val storage = MemoryText("[]")
    val history = ConnectionHistory(storage)
    val elsewhere = link("alpha", 1).copy(port = 5991)
    history.save(elsewhere)
    history.save(link("alpha", 2))
    history.save(link("beta", 3))
    history.save(link("gamma", 4, identity = "second"))

    val rows = ConnectionHistory(MemoryText(storage.text)).entries()
    assertEquals(
      listOf("/work/gamma" to 4L, "/work/beta" to 3L, "/work/alpha" to 2L, "/work/alpha" to 1L),
      rows.map { it.project to it.lastConnected },
    )
    assertEquals(listOf("second", "second", "second", "first"), rows.map { it.identity })
    assertEquals(rows[0].lastLink, rows[2].lastLink)
    assertEquals(elsewhere, rows[3])

    history.remove(rows[1])
    assertEquals(
      listOf("/work/gamma", "/work/alpha", "/work/alpha"),
      history.entries().map { it.project },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/490
   *
   * A row from before has no project path. The row of the project it names replaces it; another
   * project's row leaves it.
   */
  @Test
  fun aRowWithoutAPathIsReplacedByItsProject() {
    val history = ConnectionHistory(MemoryText("[]"))
    val old = link("gamma", 1).copy(project = null)
    history.save(old)
    history.save(link("beta", 2))
    assertEquals(listOf("/work/beta", null), history.entries().map { it.project })
    history.save(link("gamma", 3))
    assertEquals(listOf("/work/gamma", "/work/beta"), history.entries().map { it.project })
  }
}
