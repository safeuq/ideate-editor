package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.session.PasswordAccessDeniedException
import io.github.safeuq.ideate.client.session.PasswordEntry
import io.github.safeuq.ideate.client.session.PasswordStore
import io.github.safeuq.ideate.client.session.SERVICE_NAME_PREFIX
import io.github.safeuq.ideate.client.session.SavedLogin
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.invoke.MethodHandle

/**
 * The login Keychain of macOS, with the names and rules of IntelliJ's `KeyChainCredentialStore`, so
 * that both find each other's logins. macOS may ask the user before it gives out an entry another
 * program saved.
 */
class KeychainPasswordStore : PasswordStore {
  override val providerType = "KEYCHAIN"

  override fun read(entry: PasswordEntry): SavedLogin? {
    val found = Keychain.find(entry.serviceName, entry.userName, withPassword = true) ?: return null
    try {
      return SavedLogin(entry.userName ?: Keychain.account(found.item), found.password)
    } finally {
      Keychain.release(found.item)
    }
  }

  override fun save(entry: PasswordEntry, login: SavedLogin) {
    val account = entry.userName ?: login.userName
    // One login per service, except for the bare prefix.
    val searched = account.takeIf { entry.serviceName == SERVICE_NAME_PREFIX }
    val password = login.password.takeUnless { entry.isPasswordMemoryOnly }
    val found = Keychain.find(entry.serviceName, searched, withPassword = false)
    if (found == null) return Keychain.add(entry.serviceName, account, password)
    try {
      Keychain.change(found.item, account, password)
    } finally {
      Keychain.release(found.item)
    }
  }

  override fun remove(entry: PasswordEntry) {
    val found = Keychain.find(entry.serviceName, entry.userName, withPassword = false) ?: return
    try {
      Keychain.delete(found.item)
    } finally {
      Keychain.release(found.item)
    }
  }
}

/** The calls of macOS's Security framework that IntelliJ's `Keychain` makes. */
private object Keychain {
  class Found(val item: MemorySegment, val password: ByteArray?)

  private const val SUCCESS = 0
  private const val NOT_FOUND = -25300
  private const val USER_CANCELED = -128
  /** Also after a click on Deny in macOS's question. */
  private const val USER_NAME_NOT_CORRECT = -25293
  /** `kSecAccountItemAttr`, "acct". */
  private const val ACCOUNT_ATTRIBUTE = 0x61636374

  private val linker = Linker.nativeLinker()
  private val security = framework("Security")
  private val coreFoundation = framework("CoreFoundation")

  private val findGenericPassword =
    security.status(
      "SecKeychainFindGenericPassword",
      ADDRESS,
      JAVA_INT,
      ADDRESS,
      JAVA_INT,
      ADDRESS,
      ADDRESS,
      ADDRESS,
      ADDRESS,
    )
  private val addGenericPassword =
    security.status(
      "SecKeychainAddGenericPassword",
      ADDRESS,
      JAVA_INT,
      ADDRESS,
      JAVA_INT,
      ADDRESS,
      JAVA_INT,
      ADDRESS,
      ADDRESS,
    )
  private val modifyContent =
    security.status("SecKeychainItemModifyContent", ADDRESS, ADDRESS, JAVA_INT, ADDRESS)
  private val copyAttributes =
    security.status(
      "SecKeychainItemCopyAttributesAndData",
      ADDRESS,
      ADDRESS,
      ADDRESS,
      ADDRESS,
      ADDRESS,
      ADDRESS,
    )
  private val freeAttributes =
    security.status("SecKeychainItemFreeAttributesAndData", ADDRESS, ADDRESS)
  private val freeContent = security.status("SecKeychainItemFreeContent", ADDRESS, ADDRESS)
  private val deleteItem = security.status("SecKeychainItemDelete", ADDRESS)
  private val releaseItem =
    linker.downcallHandle(
      coreFoundation.find("CFRelease").orElseThrow(),
      FunctionDescriptor.ofVoid(ADDRESS),
    )

  /** `{UInt32 tag; UInt32 length; void *data;}` */
  private val attribute = MemoryLayout.structLayout(JAVA_INT, JAVA_INT, ADDRESS)
  /** `{UInt32 count; SecKeychainAttribute *attr;}` */
  private val attributeList =
    MemoryLayout.structLayout(JAVA_INT, MemoryLayout.paddingLayout(4), ADDRESS)
  /** `{UInt32 count; UInt32 *tag; UInt32 *format;}` */
  private val attributeInfo =
    MemoryLayout.structLayout(JAVA_INT, MemoryLayout.paddingLayout(4), ADDRESS, ADDRESS)

  private fun framework(name: String) =
    SymbolLookup.libraryLookup(
      "/System/Library/Frameworks/$name.framework/$name",
      Arena.global(),
    )

  /** A function returning an `OSStatus`. */
  private fun SymbolLookup.status(name: String, vararg parameters: MemoryLayout): MethodHandle =
    linker.downcallHandle(find(name).orElseThrow(), FunctionDescriptor.of(JAVA_INT, *parameters))

  /** The item of [service], and of [account] unless that is null. It must be released. */
  fun find(service: String, account: String?, withPassword: Boolean): Found? =
    Arena.ofConfined().use { arena ->
      val serviceBytes = arena.bytes(service.toByteArray())
      val accountBytes = arena.bytes(account?.toByteArray())
      val length = if (withPassword) arena.allocate(JAVA_INT) else MemorySegment.NULL
      val data = if (withPassword) arena.allocate(ADDRESS) else MemorySegment.NULL
      val item = arena.allocate(ADDRESS)
      val status =
        findGenericPassword.invokeWithArguments(
          MemorySegment.NULL,
          serviceBytes.byteSize().toInt(),
          serviceBytes,
          accountBytes.byteSize().toInt(),
          accountBytes,
          length,
          data,
          item,
        ) as Int
      if (status == NOT_FOUND) return null
      check("find", status)
      val password = if (withPassword) takeContent(data.get(ADDRESS, 0), length) else null
      Found(item.get(ADDRESS, 0), password)
    }

  private fun takeContent(content: MemorySegment, length: MemorySegment): ByteArray? {
    if (content.address() == 0L) return null
    try {
      return content.reinterpret(length.get(JAVA_INT, 0).toLong()).toArray(JAVA_BYTE)
    } finally {
      freeContent.invokeWithArguments(MemorySegment.NULL, content)
    }
  }

  fun account(item: MemorySegment): String? =
    Arena.ofConfined().use { arena ->
      val info = arena.allocate(attributeInfo)
      info.set(JAVA_INT, 0, 1)
      info.set(ADDRESS, 8, arena.allocate(JAVA_INT).also { it.set(JAVA_INT, 0, ACCOUNT_ATTRIBUTE) })
      info.set(ADDRESS, 16, arena.allocate(JAVA_INT))
      val result = arena.allocate(ADDRESS)
      val none = MemorySegment.NULL
      check(
        "account",
        copyAttributes.invokeWithArguments(item, info, none, result, none, none) as Int,
      )
      val list = result.get(ADDRESS, 0).reinterpret(attributeList.byteSize())
      try {
        val account = list.get(ADDRESS, 8).reinterpret(attribute.byteSize())
        val data = account.get(ADDRESS, 8)
        if (data.address() == 0L) null
        else String(data.reinterpret(account.get(JAVA_INT, 4).toLong()).toArray(JAVA_BYTE))
      } finally {
        freeAttributes.invokeWithArguments(list, none)
      }
    }

  fun add(service: String, account: String?, password: ByteArray?) =
    withPassword(password) { arena, secret ->
      val serviceBytes = arena.bytes(service.toByteArray())
      val accountBytes = arena.bytes(account?.toByteArray())
      val status =
        addGenericPassword.invokeWithArguments(
          MemorySegment.NULL,
          serviceBytes.byteSize().toInt(),
          serviceBytes,
          accountBytes.byteSize().toInt(),
          accountBytes,
          secret.byteSize().toInt(),
          secret,
          MemorySegment.NULL,
        ) as Int
      check("add", status)
    }

  fun change(item: MemorySegment, account: String?, password: ByteArray?) =
    withPassword(password) { arena, secret ->
      val accountBytes = arena.bytes(account?.toByteArray())
      val changed = arena.allocate(attribute)
      changed.set(JAVA_INT, 0, ACCOUNT_ATTRIBUTE)
      changed.set(JAVA_INT, 4, accountBytes.byteSize().toInt())
      changed.set(ADDRESS, 8, accountBytes)
      val list = arena.allocate(attributeList)
      list.set(JAVA_INT, 0, 1)
      list.set(ADDRESS, 8, changed)
      // Not a null pointer for an empty password: that would leave the old one.
      val content = if (secret.byteSize() == 0L) arena.allocate(1) else secret
      val status =
        modifyContent.invokeWithArguments(item, list, secret.byteSize().toInt(), content) as Int
      check("change", status)
    }

  fun delete(item: MemorySegment) = check("delete", deleteItem.invokeWithArguments(item) as Int)

  fun release(item: MemorySegment) {
    releaseItem.invokeWithArguments(item)
  }

  /** The native copy of [password] is cleared after [action]. */
  private fun withPassword(password: ByteArray?, action: (Arena, MemorySegment) -> Unit) =
    Arena.ofConfined().use { arena ->
      val secret = arena.bytes(password)
      try {
        action(arena, secret)
      } finally {
        if (secret.byteSize() > 0) secret.fill(0)
      }
    }

  private fun Arena.bytes(value: ByteArray?): MemorySegment =
    if (value == null || value.isEmpty()) MemorySegment.NULL
    else allocate(value.size.toLong()).also { it.copyFrom(MemorySegment.ofArray(value)) }

  private fun check(call: String, status: Int) {
    if (status == USER_CANCELED || status == USER_NAME_NOT_CORRECT)
      throw PasswordAccessDeniedException()
    check(status == SUCCESS) { "Keychain $call: $status" }
  }
}
