package android.app;

import android.os.Handler;
import android.os.SystemClock;
import android.os.WorkSource;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Desktop AlarmManager: alarms fire their PendingIntent while the app runs (nothing wakes it up when closed). */
public class AlarmManager {
    public static final int RTC_WAKEUP = 0;
    public static final int RTC = 1;
    public static final int ELAPSED_REALTIME_WAKEUP = 2;
    public static final int ELAPSED_REALTIME = 3;
    public static final long INTERVAL_FIFTEEN_MINUTES = 15 * 60 * 1000L;
    public static final long INTERVAL_HALF_HOUR = 2 * INTERVAL_FIFTEEN_MINUTES;
    public static final long INTERVAL_HOUR = 2 * INTERVAL_HALF_HOUR;
    public static final long INTERVAL_HALF_DAY = 12 * INTERVAL_HOUR;
    public static final long INTERVAL_DAY = 2 * INTERVAL_HALF_DAY;
    public static final String ACTION_NEXT_ALARM_CLOCK_CHANGED = "android.app.action.NEXT_ALARM_CLOCK_CHANGED";
    public static final String ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED";

    public interface OnAlarmListener {
        void onAlarm();
    }

    public static final AlarmManager INSTANCE = new AlarmManager();

    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "AlarmManager");
        t.setDaemon(true);
        return t;
    });
    private final Map<Object, ScheduledFuture<?>> alarms = new ConcurrentHashMap<>();

    private static long delayMillis(int type, long triggerAtMillis) {
        long now = (type == RTC || type == RTC_WAKEUP) ? System.currentTimeMillis() : SystemClock.elapsedRealtime();
        return Math.max(0, triggerAtMillis - now);
    }

    private static void fire(PendingIntent operation) {
        try {
            operation.send();
        } catch (PendingIntent.CanceledException ignored) {
        }
    }

    private void schedule(Object key, int type, long triggerAtMillis, long intervalMillis, Runnable action) {
        cancelKey(key);
        long delay = delayMillis(type, triggerAtMillis);
        ScheduledFuture<?> future = intervalMillis > 0
                ? timer.scheduleAtFixedRate(action, delay, intervalMillis, TimeUnit.MILLISECONDS)
                : timer.schedule(() -> {
                    alarms.remove(key);
                    action.run();
                }, delay, TimeUnit.MILLISECONDS);
        alarms.put(key, future);
    }

    private void cancelKey(Object key) {
        ScheduledFuture<?> previous = alarms.remove(key);
        if (previous != null) previous.cancel(false);
    }

    public void set(int type, long triggerAtMillis, PendingIntent operation) {
        schedule(operation, type, triggerAtMillis, 0, () -> fire(operation));
    }

    public void set(int type, long triggerAtMillis, String tag, OnAlarmListener listener, Handler targetHandler) {
        schedule(listener, type, triggerAtMillis, 0, () -> post(listener, targetHandler));
    }

    public void set(int type, long triggerAtMillis, long windowMillis, long intervalMillis, PendingIntent operation, WorkSource workSource) {
        schedule(operation, type, triggerAtMillis, intervalMillis, () -> fire(operation));
    }

    public void setExact(int type, long triggerAtMillis, PendingIntent operation) { set(type, triggerAtMillis, operation); }

    public void setExact(int type, long triggerAtMillis, String tag, OnAlarmListener listener, Handler targetHandler) {
        set(type, triggerAtMillis, tag, listener, targetHandler);
    }

    public void setExactAndAllowWhileIdle(int type, long triggerAtMillis, PendingIntent operation) { set(type, triggerAtMillis, operation); }
    public void setAndAllowWhileIdle(int type, long triggerAtMillis, PendingIntent operation) { set(type, triggerAtMillis, operation); }

    public void setWindow(int type, long windowStartMillis, long windowLengthMillis, PendingIntent operation) {
        set(type, windowStartMillis, operation);
    }

    public void setRepeating(int type, long triggerAtMillis, long intervalMillis, PendingIntent operation) {
        schedule(operation, type, triggerAtMillis, intervalMillis, () -> fire(operation));
    }

    public void setInexactRepeating(int type, long triggerAtMillis, long intervalMillis, PendingIntent operation) {
        setRepeating(type, triggerAtMillis, intervalMillis, operation);
    }

    public void cancel(PendingIntent operation) { cancelKey(operation); }
    public void cancel(OnAlarmListener listener) { cancelKey(listener); }
    public void cancelAll() { for (Object key : alarms.keySet()) cancelKey(key); }

    public boolean canScheduleExactAlarms() { return true; }

    private static void post(OnAlarmListener listener, Handler handler) {
        if (handler != null) handler.post(listener::onAlarm); else listener.onAlarm();
    }
}
