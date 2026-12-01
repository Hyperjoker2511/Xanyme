package keiyoushi.utils

import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/** Parse an OkHttp response body as a Jsoup document. */
fun Response.asJsoup(): Document = Jsoup.parse(body?.string() ?: "", request.url.toString())

fun Response.useAsJsoup(): Document = use { it.asJsoup() }

fun Response.bodyString(): String = use { it.body?.string() ?: "" }
