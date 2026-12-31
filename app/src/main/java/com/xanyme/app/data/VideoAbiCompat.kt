package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.Video
import java.lang.reflect.Method

/**
 * Safe access to the newer extension-ABI fields
 * (memo / status / type / mimeType on Video, memo /
 * status / selected on Hoster).
 *
 * The host classes carry these fields, so a normally
 * loaded extension's objects answer directly. Access
 * still goes through reflection with every failure
 * swallowed to a safe default: an extension compiled
 * against a newer ABI than the object in hand (a
 * shadow-bundled model class, a getter that throws, a
 * value of an unexpected type) must degrade to
 * "unstated", never crash the walk or the player.
 * Nothing here invents a value: absent reads as
 * empty / VIDEO / null, exactly the model defaults.
 */
object VideoAbiCompat {

    /** Memo as JSON text; "" when absent or empty. */
    fun memoJsonOf(video: Any?): String =
        reflective(video, "getMemo")
            ?.toString()
            ?.takeIf { it.isNotBlank() && it != "{}" }
            .orEmpty()

    fun hosterMemoJsonOf(hoster: Any?): String =
        reflective(hoster, "getMemo")
            ?.toString()
            ?.takeIf { it.isNotBlank() && it != "{}" }
            .orEmpty()

    /** Status enum name ("QUEUE"/"READY"/…); "" absent. */
    fun statusNameOf(video: Any?): String =
        reflective(video, "getStatus")
            ?.let { enumName(it) }
            .orEmpty()

    fun hosterStatusNameOf(hoster: Any?): String =
        reflective(hoster, "getStatus")
            ?.let { enumName(it) }
            .orEmpty()

    /** Stated container kind name; "VIDEO" when unstated. */
    fun typeNameOf(video: Any?): String =
        reflective(video, "getType")
            ?.let { enumName(it) }
            ?.takeIf { it.isNotBlank() }
            ?: "VIDEO"

    /** Stated MIME type; null when unstated/blank. */
    fun mimeTypeOf(video: Any?): String? =
        (reflective(video, "getMimeType") as? String)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    fun hosterSelectedOf(hoster: Any?): Boolean =
        reflective(hoster, "getSelected") as? Boolean
            ?: false

    /**
     * Carry the body-var ABI state (status / type /
     * mimeType / videoPageUrl) from [from] onto a copy
     * the generated data-class copy produced — that
     * copy carries constructor fields (memo included)
     * but resets body vars to defaults, which would
     * silently unstate what the source stated. Returns
     * [to] for chaining. Reflective fallback covers a
     * [from] whose class is not the host Video.
     */
    fun carryVideoState(from: Video, to: Video): Video {
        from.carryBodyStateTo(to)
        return to
    }

    fun carryHosterState(from: Hoster, to: Hoster): Hoster {
        from.carryBodyStateTo(to)
        return to
    }

    private fun enumName(value: Any): String =
        (value as? Enum<*>)?.name ?: value.toString()

    private fun reflective(
        target: Any?,
        getter: String
    ): Any? {
        if (target == null) return null
        return runCatching {
            // A shadow-bundled model class may be
            // non-public even though its getter is:
            // getMethod finds it, but invoke then
            // throws IllegalAccessException and a
            // stated memo/status/type would read as
            // unstated. Open access explicitly, and
            // fall back to declared methods (walked
            // up the hierarchy) for a non-public
            // getter. A getter that itself throws
            // still degrades to null via runCatching.
            val method: Method = runCatching {
                target.javaClass.getMethod(getter)
            }.getOrElse { missing ->
                var cls: Class<*>? = target.javaClass
                var found: Method? = null
                while (cls != null && found == null) {
                    found = cls.declaredMethods
                        .firstOrNull {
                            it.name == getter &&
                                it.parameterCount == 0
                        }
                    cls = cls.superclass
                }
                found ?: throw missing
            }
            method.isAccessible = true
            method.invoke(target)
        }.getOrNull()
    }
}
