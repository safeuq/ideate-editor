package io.github.safeuq.ideate.client.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.safeuq.ideate.client.ssh.LoginMethod
import io.github.safeuq.ideate.client.ssh.SshHostEntry
import io.github.safeuq.ideate.client.ssh.SshLogins
import java.io.File
import java.util.Properties
import javax.crypto.KeyGenerator
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.w3c.dom.Element

/** What leaves the device in a cloud backup or a move to a new device. */
@RunWith(RobolectricTestRunner::class)
class BackupTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()

  private fun preferences(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

  private fun elements(file: File, name: String): List<Element> {
    val nodes =
      DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(file)
        .getElementsByTagName(name)
    return (0 until nodes.length).map { nodes.item(it) as Element }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/684
   *
   * Without rules Android backs up every preferences file: join links, history, the saved screen,
   * SSH hosts. Only the settings may go, in both kinds of copy; a missing one would take all.
   */
  @Test
  fun onlySettingsLeaveTheDevice() {
    val config = Properties()
    javaClass.classLoader!!.getResourceAsStream("com/android/tools/test_config.properties").use {
      config.load(it)
    }
    val application = elements(File(config.getProperty("android_merged_manifest")), "application")
    assertEquals(
      "@xml/data_extraction_rules",
      application.single().getAttribute("android:dataExtractionRules"),
    )
    val rules = File("src/main/res/xml/data_extraction_rules.xml")
    for (copy in listOf("cloud-backup", "device-transfer")) {
      val included = elements(rules, copy).single().getElementsByTagName("include")
      assertEquals(
        listOf("sharedpref ideate.xml", "file keymaps"),
        (0 until included.length).map { index ->
          (included.item(index) as Element).let {
            "${it.getAttribute("domain")} ${it.getAttribute("path")}"
          }
        },
        copy,
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/684
   *
   * Trusted domains and the windows' places leave the settings' file, which is backed up, and are
   * kept.
   */
  @Test
  fun hostsMoveOutOfTheBackup() {
    preferences("ideate")
      .edit()
      .putString("laf.xml", "theme")
      .putString("trusted-domains.json", "domains")
      .putString("window-bounds.json", "bounds")
      .commit()
    repeat(2) { movePrivateTexts(context) }
    assertEquals("domains", preferences("connection").getString("trustedDomains", null))
    assertEquals("bounds", preferences("connection").getString("windowBounds", null))
    assertEquals(setOf("laf.xml"), preferences("ideate").all.keys)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1120
   *
   * The saved screen, now in a file of its own, leaves the preferences, which are written again as
   * a whole for each small change.
   */
  @Test
  fun theOldSavedScreenIsRemoved() {
    preferences("connection").edit().putString("savedSession", "old").putString("a", "b").commit()
    movePrivateTexts(context)
    assertEquals(setOf("a"), preferences("connection").all.keys)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/684
   *
   * Restored on another device, whose Keystore has another key: the secret counts as not saved, so
   * the password is asked for again.
   */
  @Test
  fun aSecretOfAnotherDeviceIsAskedForAgain() {
    val host = SshHostEntry("id", "build.example", 22, "me", LoginMethod.PASSWORD)
    fun device(): AndroidSecretStore {
      val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
      return AndroidSecretStore(context, key = { key })
    }
    val before = device()
    before.write("ssh-password:id", "made up")
    assertEquals("made up", before.read("ssh-password:id"))

    val after = device()
    assertEquals(null, after.read("ssh-password:id"))
    assertFailsWith<SshLogins.MissingSecret> { SshLogins.resolve(host, after, null, "phone") }
    after.write("ssh-password:id", "typed again")
    assertEquals("typed again", after.read("ssh-password:id"))
  }
}
