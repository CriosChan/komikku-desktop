package androidx.lifecycle

/**
 * Desktop ProcessLifecycleOwner: the app is "started" while its window is shown. The desktop shell moves it with
 * [onAppStarted]/[onAppStopped] (Android derives it from the activities' lifecycles through ReportFragment).
 */
class ProcessLifecycleOwner private constructor() : LifecycleOwner {
    private val registry = LifecycleRegistry.createUnsafe(this)

    override val lifecycle: Lifecycle get() = registry

    init {
        registry.currentState = Lifecycle.State.CREATED
    }

    companion object {
        private val instance = ProcessLifecycleOwner()

        @JvmStatic
        fun get(): LifecycleOwner = instance

        fun onAppStarted() {
            instance.registry.currentState = Lifecycle.State.RESUMED
        }

        fun onAppStopped() {
            instance.registry.currentState = Lifecycle.State.CREATED
        }
    }
}
