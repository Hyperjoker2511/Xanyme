package eu.kanade.tachiyomi.util.system

import dalvik.system.PathClassLoader
import java.io.InputStream
import java.net.URL
import java.util.Collections
import java.util.Enumeration

/**
 * A [PathClassLoader] that loads classes from the dex path FIRST
 * (child-first), so an extension's own bundled library classes win over
 * the host app's same-named classes.
 *
 * Behaviour copy of Aniyomi's ChildFirstPathClassLoader
 * (eu.kanade.tachiyomi.util.system, Aniyomi project) — the load order is
 * theirs: already-loaded → system classloader → this loader's dex
 * (findClass) → parent. Resources follow the same child-first order.
 */
class ChildFirstPathClassLoader(
    dexPath: String,
    librarySearchPath: String?,
    parent: ClassLoader?,
) : PathClassLoader(dexPath, librarySearchPath, parent) {

    private val systemClassLoader: ClassLoader? = getSystemClassLoader()

    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        var clazz: Class<*>? = findLoadedClass(name)

        val sysLoader = systemClassLoader
        if (clazz == null && sysLoader != null) {
            clazz = runCatching { sysLoader.loadClass(name) }.getOrNull()
        }

        if (clazz == null) {
            clazz = runCatching { findClass(name) }.getOrNull()
        }

        if (clazz == null) {
            return super.loadClass(name, resolve)
        }

        if (resolve) {
            resolveClass(clazz)
        }
        return clazz
    }

    override fun getResource(name: String): URL? {
        // Child first, then system, then parent (PathClassLoader's own
        // lookup already checks this loader's dex before delegating).
        return findResource(name)
            ?: systemClassLoader?.getResource(name)
            ?: super.getResource(name)
    }

    override fun getResources(name: String): Enumeration<URL> {
        val resources = mutableListOf<URL>()
        findResources(name)?.let { e ->
            while (e.hasMoreElements()) resources += e.nextElement()
        }
        systemClassLoader?.getResources(name)?.let { e ->
            while (e.hasMoreElements()) {
                val url = e.nextElement()
                if (url !in resources) resources += url
            }
        }
        super.getResources(name)?.let { e ->
            while (e.hasMoreElements()) {
                val url = e.nextElement()
                if (url !in resources) resources += url
            }
        }
        return Collections.enumeration(resources)
    }

    override fun getResourceAsStream(name: String): InputStream? {
        return findResource(name)?.openStream()
            ?: systemClassLoader?.getResourceAsStream(name)
            ?: super.getResourceAsStream(name)
    }
}
