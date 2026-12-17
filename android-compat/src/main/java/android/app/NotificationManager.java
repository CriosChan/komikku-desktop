package android.app;

import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Desktop NotificationManager: keeps the posted notifications and hands them to {@link #listener}
 * (the desktop shell shows them); channels are accepted and kept, nothing else is needed on desktop.
 */
public class NotificationManager {
    public static final int IMPORTANCE_UNSPECIFIED = -1000;
    public static final int IMPORTANCE_NONE = 0;
    public static final int IMPORTANCE_MIN = 1;
    public static final int IMPORTANCE_LOW = 2;
    public static final int IMPORTANCE_DEFAULT = 3;
    public static final int IMPORTANCE_HIGH = 4;
    public static final int IMPORTANCE_MAX = 5;
    public static final int INTERRUPTION_FILTER_UNKNOWN = 0;
    public static final int INTERRUPTION_FILTER_ALL = 1;
    public static final String ACTION_NOTIFICATION_POLICY_ACCESS_GRANTED_CHANGED =
            "android.app.action.NOTIFICATION_POLICY_ACCESS_GRANTED_CHANGED";

    /** Receives the notifications posted and cancelled by the app. */
    public interface Listener {
        void onNotify(String tag, int id, Notification notification);
        void onCancel(String tag, int id);
    }

    public static volatile Listener listener;

    private static final NotificationManager INSTANCE = new NotificationManager();

    public static NotificationManager getInstance() { return INSTANCE; }

    private final Map<String, Notification> active = new ConcurrentHashMap<>();
    private final Map<String, NotificationChannel> channels = new ConcurrentHashMap<>();
    private final Map<String, NotificationChannelGroup> groups = new ConcurrentHashMap<>();

    private static String key(String tag, int id) { return tag + "#" + id; }

    public void notify(int id, Notification notification) { notify(null, id, notification); }

    public void notify(String tag, int id, Notification notification) {
        active.put(key(tag, id), notification);
        Listener l = listener;
        if (l != null) l.onNotify(tag, id, notification);
    }

    public void notifyAsPackage(String targetPackage, String tag, int id, Notification notification) {
        notify(tag, id, notification);
    }

    public void cancel(int id) { cancel(null, id); }

    public void cancel(String tag, int id) {
        if (active.remove(key(tag, id)) != null) {
            Listener l = listener;
            if (l != null) l.onCancel(tag, id);
        }
    }

    public void cancelAll() {
        for (String k : new ArrayList<>(active.keySet())) {
            int sep = k.lastIndexOf('#');
            String tag = k.substring(0, sep);
            cancel("null".equals(tag) ? null : tag, Integer.parseInt(k.substring(sep + 1)));
        }
    }

    public StatusBarNotification[] getActiveNotifications() { return new StatusBarNotification[0]; }

    public boolean areNotificationsEnabled() { return true; }
    public boolean areNotificationsPaused() { return false; }
    public boolean areBubblesAllowed() { return false; }
    public boolean areBubblesEnabled() { return false; }
    public int getImportance() { return IMPORTANCE_DEFAULT; }
    public int getCurrentInterruptionFilter() { return INTERRUPTION_FILTER_ALL; }
    public boolean isNotificationPolicyAccessGranted() { return true; }
    public boolean canUseFullScreenIntent() { return true; }

    public void createNotificationChannel(NotificationChannel channel) { channels.put(channel.getId(), channel); }
    public void createNotificationChannels(List<NotificationChannel> list) { for (NotificationChannel c : list) createNotificationChannel(c); }
    public NotificationChannel getNotificationChannel(String id) { return channels.get(id); }
    public NotificationChannel getNotificationChannel(String id, String conversationId) { return channels.get(id); }
    public List<NotificationChannel> getNotificationChannels() { return new ArrayList<>(channels.values()); }
    public void deleteNotificationChannel(String id) { channels.remove(id); }

    public void createNotificationChannelGroup(NotificationChannelGroup group) { groups.put(group.getId(), group); }
    public void createNotificationChannelGroups(List<NotificationChannelGroup> list) { for (NotificationChannelGroup g : list) createNotificationChannelGroup(g); }
    public NotificationChannelGroup getNotificationChannelGroup(String id) { return groups.get(id); }
    public List<NotificationChannelGroup> getNotificationChannelGroups() { return new ArrayList<>(groups.values()); }
    public void deleteNotificationChannelGroup(String id) { groups.remove(id); }

}
