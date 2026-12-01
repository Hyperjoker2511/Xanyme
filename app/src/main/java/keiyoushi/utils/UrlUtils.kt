package keiyoushi.utils

import org.jsoup.nodes.Element

/** Resolve a possibly-relative href/src against the element's base URI. */
fun Element.absUrl(attr: String): String = absUrl(attr)

fun String.absUrl(base: String): String {
    if (startsWith("http://") || startsWith("https://") || startsWith("//")) {
        return if (startsWith("//")) "https:$this" else this
    }
    return try {
        java.net.URI(base).resolve(this).toString()
    } catch (_: Exception) {
        this
    }
}
