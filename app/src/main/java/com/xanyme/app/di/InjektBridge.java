package com.xanyme.app.di;

import uy.kohesive.injekt.InjektKt;
import uy.kohesive.injekt.api.InjektModule;

/**
 * Bridge to injekt-core's global scope.
 *
 * injekt-core 1.16.1 was built with a 2016-era Kotlin compiler; its
 * Kotlin metadata for the InjektKt file facade is too old for the
 * Kotlin 2.x compiler to resolve the top-level getInjekt() function
 * from Kotlin source (the injekt-api declarations resolve fine).
 * Java sees InjektKt as the ordinary public class it is, so the one
 * call the host needs — importing our module into the global scope
 * the extensions read — goes through here. Runtime behaviour is
 * identical: this is the same static method the extensions call.
 */
public final class InjektBridge {

    private InjektBridge() {
    }

    public static void importIntoGlobal(InjektModule module) {
        InjektKt.getInjekt().importModule(module);
    }
}
