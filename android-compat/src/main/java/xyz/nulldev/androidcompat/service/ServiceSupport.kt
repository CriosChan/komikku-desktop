package xyz.nulldev.androidcompat.service

import android.app.Service
import android.content.Context
import android.content.Intent
import io.github.oshai.kotlinlogging.KotlinLogging
import java.util.concurrent.ConcurrentHashMap

/**
 * Service emulation class
 *
 * TODO Possibly handle starting services via bindService
 */

class ServiceSupport {
    companion object {
        /**
         * Where service callbacks run: Android's main thread (lifecycle-aware services check it). The desktop shell
         * points it at its UI thread; by default, the main Looper.
         */
        @JvmStatic
        @Volatile
        var mainThread: java.util.concurrent.Executor =
            java.util.concurrent.Executor { android.os.Handler(android.os.Looper.getMainLooper()).post(it) }
    }

    val runningServices = ConcurrentHashMap<String, Service>()

    private val logger = KotlinLogging.logger {}

    fun startService(
        @Suppress("UNUSED_PARAMETER") context: Context,
        intent: Intent,
    ) {
        val name = intentToClassName(intent)

        logger.debug { "Starting service: $name" }

        // As on Android: one instance per service, created once, then each start is a new onStartCommand
        var created = false
        val service = runningServices.getOrPut(name) {
            created = true
            serviceInstanceFromClass(name)
        }

        mainThread.execute {
            try {
                if (created) callOnCreate(service)
                service.onStartCommand(intent, 0, 0)
            } catch (e: Throwable) {
                logger.error(e) { "Service $name failed to start" }
            }
        }
    }

    fun stopService(
        @Suppress("UNUSED_PARAMETER") context: Context,
        intent: Intent,
    ) {
        val name = intentToClassName(intent)
        stopService(name)
    }

    fun stopService(name: String) {
        logger.debug { "Stopping service: $name" }
        val service = runningServices.remove(name)
        if (service == null) {
            logger.warn { "An attempt was made to stop a service that is not running: $name" }
        } else {
            mainThread.execute {
                runCatching { service.onDestroy() }.onFailure { logger.error(it) { "Service $name failed to stop" } }
            }
        }
    }

    fun stopSelf(service: Service) {
        stopService(service.javaClass.name)
    }

    fun callOnCreate(service: Service) = service.onCreate()

    fun intentToClassName(intent: Intent) = intent.component.className!!

    fun serviceInstanceFromClass(className: String): Service {
        val clazzObj = Class.forName(className)
        return clazzObj.getDeclaredConstructor().newInstance() as? Service
            ?: throw IllegalArgumentException("$className is not a Service!")
    }
}
