package komikku.desktop.shell

import android.content.Context
import androidx.work.Configuration
import androidx.work.impl.Processor
import androidx.work.impl.Schedulers
import androidx.work.impl.WorkDatabase
import androidx.work.impl.WorkLauncherImpl
import androidx.work.impl.WorkManagerImpl
import androidx.work.impl.background.greedy.GreedyScheduler
import androidx.work.impl.constraints.NetworkState
import androidx.work.impl.constraints.trackers.BatteryNotLowTracker
import androidx.work.impl.constraints.trackers.ConstraintTracker
import androidx.work.impl.constraints.trackers.Trackers
import androidx.work.impl.utils.taskexecutor.TaskExecutor
import androidx.work.impl.utils.taskexecutor.WorkManagerTaskExecutor
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat

/**
 * Komikku's jobs (library update, downloads, backups, sync…) run on the real WorkManager, inside the
 * desktop process: its usual Room database, the in-process (greedy) scheduler
 * instead of JobScheduler/AlarmManager, and constraint trackers answering for a desktop (on power, online).
 * Work persisted by a previous run is scheduled again at startup.
 */
object DesktopWorkManager {

    fun initialize(context: Context) {
        if (WorkManagerImpl.getInstance() != null) return
        val configuration = Configuration.Builder()
            .setDefaultProcessName(context.packageName)
            // -Dkomikku.desktop.debugWork: WorkManager's own scheduling/run logs
            .setMinimumLoggingLevel(if (System.getProperty("komikku.desktop.debugWork") != null) android.util.Log.DEBUG else android.util.Log.WARN)
            // A start-up check reaching an Android-only API must not take the app down.
            .setInitializationExceptionHandler { logcat(LogPriority.WARN, it) { "WorkManager start-up check" } }
            .build()
        val taskExecutor = WorkManagerTaskExecutor(configuration.taskExecutor)
        // WorkManager's own database (Room, framework open helper over android-compat's JDBC SQLite)
        val database = WorkDatabase.create(context, taskExecutor.serialTaskExecutor, configuration.clock, false)
        val trackers = Trackers(
            context = context,
            taskExecutor = taskExecutor,
            batteryChargingTracker = FixedTracker(context, taskExecutor, true),
            batteryNotLowTracker = BatteryNotLowTracker(context, taskExecutor),
            networkStateTracker = FixedTracker(
                context,
                taskExecutor,
                NetworkState(isConnected = true, isValidated = true, isMetered = false, isNotRoaming = true, isBlocked = false),
            ),
            storageNotLowTracker = FixedTracker(context, taskExecutor, true),
        )
        val processor = Processor(context, configuration, taskExecutor, database)
        // Kotlin name of WorkManagerImplExt's createWorkManager
        val workManager = WorkManagerImpl(
            context,
            configuration,
            taskExecutor,
            database,
            trackers,
            processor,
        ) { ctx: Context, config: Configuration, executor: TaskExecutor, _: WorkDatabase, tr: Trackers, proc: Processor ->
            listOf(GreedyScheduler(ctx, config, tr, proc, WorkLauncherImpl(proc, executor), executor))
        }
        WorkManagerImpl.setDelegate(workManager)
        taskExecutor.executeOnTaskThread {
            Schedulers.schedule(configuration, database, workManager.schedulers)
        }
    }

    private class FixedTracker<T>(context: Context, executor: TaskExecutor, private val value: T) :
        ConstraintTracker<T>(context, executor) {
        override fun readSystemState(): T = value
        override fun startTracking() = Unit
        override fun stopTracking() = Unit
    }
}
