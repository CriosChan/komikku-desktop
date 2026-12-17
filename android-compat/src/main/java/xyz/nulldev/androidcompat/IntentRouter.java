package xyz.nulldev.androidcompat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Where Android intents go on the desktop: activities are handed to the shell (which maps them to screens, windows or
 * the system browser), broadcasts are delivered to receivers registered through the context.
 */
public final class IntentRouter {
    private IntentRouter() {}

    /** Set by the desktop shell. Intents started before it is set are dropped (and logged). */
    public static volatile Consumer<Intent> activityStarter = null;

    private static final Map<BroadcastReceiver, IntentFilter> receivers = new ConcurrentHashMap<>();

    public static void startActivity(Intent intent) {
        Consumer<Intent> starter = activityStarter;
        if (starter == null) {
            System.err.println("IntentRouter: no activity starter for " + intent);
            return;
        }
        starter.accept(intent);
    }

    public static void register(BroadcastReceiver receiver, IntentFilter filter) {
        if (receiver != null && filter != null) receivers.put(receiver, filter);
    }

    public static void unregister(BroadcastReceiver receiver) {
        if (receiver != null) receivers.remove(receiver);
    }

    /**
     * Delivers on the main thread, like Android: to the registered receivers whose filter has the action, or to
     * the explicit component (instantiated when it is a manifest receiver nobody registered).
     */
    public static void sendBroadcast(Context context, Intent intent) {
        String action = intent.getAction();
        android.content.ComponentName component = intent.getComponent();
        java.util.List<BroadcastReceiver> targets = new java.util.ArrayList<>();
        receivers.forEach((receiver, filter) -> {
            boolean matches = action != null && filter.hasAction(action);
            boolean explicit = component != null && component.getClassName().equals(receiver.getClass().getName());
            if (matches || explicit) targets.add(receiver);
        });
        if (targets.isEmpty() && component != null) {
            try {
                Class<?> cls = Class.forName(component.getClassName());
                if (BroadcastReceiver.class.isAssignableFrom(cls)) {
                    targets.add((BroadcastReceiver) cls.getDeclaredConstructor().newInstance());
                }
            } catch (ReflectiveOperationException e) {
                System.err.println("IntentRouter: no receiver " + component.getClassName() + ": " + e);
            }
        }
        if (targets.isEmpty()) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            for (BroadcastReceiver receiver : targets) {
                try {
                    receiver.onReceive(context, intent);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
    }
}
