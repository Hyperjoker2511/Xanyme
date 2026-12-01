package com.xanyme.app.di

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import dev.mihon.injekt.patchInjekt
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import uy.kohesive.injekt.api.InjektModule
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The Injekt registrations extensions resolve at their first real work:
 * the Application/Context, the shared [NetworkHelper], the shared
 * [Json] and [ProtoBuf] parsers, and the default [SharedPreferences].
 * Mirrors Aniyomi's AppModule shape. Without these, every extension
 * dies with NoClassDefFoundError / no-binding errors at first parse.
 *
 * [NetworkHelper.init] must run before this module's factories are
 * first resolved (NetworkHelper is registered as a factory over the
 * host singleton).
 */
class XanymeAppModule(private val app: Application) : InjektModule {

    override fun InjektRegistrar.registerInjectables() {
        addSingleton(app)
        addSingletonFactory<Context> { app }
        addSingletonFactory { NetworkHelper.get() }
        addSingletonFactory {
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }
        }
        addSingletonFactory<ProtoBuf> { ProtoBuf }
        addSingletonFactory<SharedPreferences> {
            PreferenceManager.getDefaultSharedPreferences(app)
        }
    }
}

private val injektInitialized = AtomicBoolean(false)

/**
 * Install the Mihon thread-safe registrar patch, then import
 * [XanymeAppModule] into the global Injekt scope. Safe to call more
 * than once — later calls are no-ops.
 */
fun initInjekt(app: Application) {
    if (!injektInitialized.compareAndSet(false, true)) return
    patchInjekt()
    // Via InjektBridge (Java): injekt-core 1.16.1's file-facade
    // metadata is too old for the Kotlin 2.x compiler to resolve
    // getInjekt() from Kotlin source; the class itself is fine.
    InjektBridge.importIntoGlobal(XanymeAppModule(app))
}
