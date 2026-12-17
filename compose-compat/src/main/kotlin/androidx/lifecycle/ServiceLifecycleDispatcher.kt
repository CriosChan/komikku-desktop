package androidx.lifecycle

import javax.swing.SwingUtilities

/**
 * Desktop replacement for lifecycle-service's dispatcher (shadows it on the classpath).
 * Desktop LifecycleRegistry insists on Dispatchers.Main's thread (the EDT), while the
 * original posts to an android main-Looper Handler: post to the EDT instead.
 */
public open class ServiceLifecycleDispatcher(provider: LifecycleOwner) {
    private val registry = LifecycleRegistry(provider)
    private var lastDispatchRunnable: DispatchRunnable? = null

    private fun postDispatchRunnable(event: Lifecycle.Event) {
        lastDispatchRunnable?.run()
        val runnable = DispatchRunnable(registry, event)
        lastDispatchRunnable = runnable
        if (SwingUtilities.isEventDispatchThread()) runnable.run() else SwingUtilities.invokeLater(runnable)
    }

    public open fun onServicePreSuperOnCreate(): Unit = postDispatchRunnable(Lifecycle.Event.ON_CREATE)

    public open fun onServicePreSuperOnBind(): Unit = postDispatchRunnable(Lifecycle.Event.ON_START)

    public open fun onServicePreSuperOnStart(): Unit = postDispatchRunnable(Lifecycle.Event.ON_START)

    public open fun onServicePreSuperOnDestroy() {
        postDispatchRunnable(Lifecycle.Event.ON_STOP)
        postDispatchRunnable(Lifecycle.Event.ON_DESTROY)
    }

    public open val lifecycle: Lifecycle
        get() = registry

    public class DispatchRunnable(
        private val registry: LifecycleRegistry,
        public val event: Lifecycle.Event,
    ) : Runnable {
        private var wasExecuted = false

        override fun run() {
            if (!wasExecuted) {
                registry.handleLifecycleEvent(event)
                wasExecuted = true
            }
        }
    }
}
