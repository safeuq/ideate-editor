package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText
import java.net.IDN
import java.net.URI
import kotlinx.serialization.json.Json

/**
 * JetBrains Client's `TrustedDomainsSettings`: the hosts whose links open without the question,
 * e.g. `["docs.example.org", "www.jetbrains.com"]`. Only the exact host counts: `jetbrains.com`
 * doesn't trust `www.jetbrains.com`, and the port and http or https make no difference, as in the
 * client.
 *
 * Saved as `trusted-domains.json` in Ideate's own folder; JetBrains Client's file is only read,
 * once (docs/deviations.md, D50).
 */
object TrustedDomains {
  /** Where the list goes after each change. Set once at startup. */
  var storage: StoredText? = null

  /** Sorted, without regard to case, as `TrustedDomainsPanel` shows them. */
  var domains: List<String> = emptyList()
    @Synchronized get
    private set

  /**
   * [text] is what [storage] had; null at the first start, which takes [clientDomains], JetBrains
   * Client's list, and saves it. A damaged [text] trusts nothing, so Ideate asks again.
   */
  @Synchronized
  fun loadState(text: String?, clientDomains: () -> List<String> = { emptyList() }) {
    if (text == null) replace(clientDomains())
    else
      domains =
        sorted(runCatching { Json.decodeFromString<List<String>>(text) }.getOrDefault(emptyList()))
  }

  @Synchronized
  fun replace(all: List<String>) {
    domains = sorted(all)
    storage?.write(Json.encodeToString(domains))
  }

  @Synchronized fun trust(host: String) = replace(domains + host)

  @Synchronized fun isTrusted(url: String): Boolean = hostOf(url)?.let { it in domains } == true

  /**
   * The host of the web address [url] as [normalized] writes it, e.g. `www.jetbrains.com` for
   * `https://www.JetBrains.com:443/idea`. Null, so always asked about, when [url] isn't a plain web
   * address: another scheme could start any program, and `URI` finds no host where a browser may
   * read one differently, e.g. in `https://good.example\@bad.example/`.
   */
  fun hostOf(url: String): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
    return uri.host?.let(::normalized)?.takeIf { it.isNotEmpty() }
  }

  /**
   * [domain] in lower case and ASCII, so a look-alike name with foreign letters is another one,
   * e.g. `bücher.example` is `xn--bcher-kva.example`. Text that is no host name stays, and matches
   * no link.
   */
  fun normalized(domain: String): String {
    val text = domain.trim()
    return runCatching { IDN.toASCII(text, IDN.USE_STD3_ASCII_RULES) }
      .getOrDefault(text)
      .lowercase()
  }

  private fun sorted(all: List<String>) =
    all.map(::normalized).filter { it.isNotEmpty() }.distinct().sorted()
}
