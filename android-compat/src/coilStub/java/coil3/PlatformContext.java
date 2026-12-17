package coil3;

import kotlin.jvm.internal.DefaultConstructorMarker;

/**
 * Compile-time view of Coil's JVM PlatformContext, used only to compile android.content.Context.
 * Kotlin gives the real class a private constructor plus a synthetic public one taking a DefaultConstructorMarker;
 * javac can't call synthetic members, this stub exposes it. At runtime the real class is used.
 */
public abstract class PlatformContext {
    public PlatformContext(DefaultConstructorMarker marker) {
    }
}
