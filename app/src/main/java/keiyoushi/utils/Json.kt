package keiyoushi.utils

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.InputStream

/** Shared lenient JSON instance, like the extension API's. */
val jsonInstance: Json = Json {
    isLenient = true
    ignoreUnknownKeys = true
    explicitNulls = false
}

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

inline fun <reified T> String.parseAs(json: Json = jsonInstance): T =
    json.decodeFromString(serializer(), this)

inline fun <reified T> String.parseAs(json: Json = jsonInstance, transform: (String) -> String): T =
    transform(this).parseAs(json)

inline fun <reified T> Response.parseAs(json: Json = jsonInstance): T = use {
    (it.body?.string() ?: "").parseAs(json)
}

inline fun <reified T> Response.parseAs(json: Json = jsonInstance, transform: (String) -> String): T = use {
    (it.body?.string() ?: "").parseAs(json, transform)
}

inline fun <reified T> JsonElement.parseAs(json: Json = jsonInstance): T =
    json.decodeFromJsonElement(serializer(), this)

inline fun <reified T> InputStream.parseAs(json: Json = jsonInstance): T = use {
    it.readBytes().decodeToString().parseAs(json)
}

inline fun <reified T> T.toJsonString(json: Json = jsonInstance): String =
    json.encodeToString(serializer(), this)

fun String.toJsonBody(): RequestBody = toRequestBody(JSON_MEDIA_TYPE)

inline fun <reified T> T.toJsonRequestBody(json: Json = jsonInstance): RequestBody =
    toJsonString(json).toJsonBody()

inline fun <reified T> T.toJsonElement(json: Json = jsonInstance): JsonElement =
    json.encodeToJsonElement(serializer(), this)
