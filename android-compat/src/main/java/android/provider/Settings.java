package android.provider;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Desktop Settings: an in-memory table per namespace, seeded with the defaults of a stock device.
 * Readers get those values (or their default); writes stay in memory.
 */
public final class Settings {
    private Settings() {}

    public static final String AUTHORITY = "settings";

    public static final String ACTION_SETTINGS = "android.settings.SETTINGS";
    public static final String ACTION_APPLICATION_DETAILS_SETTINGS = "android.settings.APPLICATION_DETAILS_SETTINGS";
    public static final String ACTION_MANAGE_UNKNOWN_APP_SOURCES = "android.settings.MANAGE_UNKNOWN_APP_SOURCES";
    public static final String ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS = "android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS";
    public static final String ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS = "android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS";
    public static final String ACTION_APP_NOTIFICATION_SETTINGS = "android.settings.APP_NOTIFICATION_SETTINGS";
    public static final String ACTION_CHANNEL_NOTIFICATION_SETTINGS = "android.settings.CHANNEL_NOTIFICATION_SETTINGS";
    public static final String ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION = "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION";
    public static final String ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION = "android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION";
    public static final String ACTION_WEBVIEW_SETTINGS = "android.settings.WEBVIEW_SETTINGS";
    public static final String ACTION_APP_LOCALE_SETTINGS = "android.settings.APP_LOCALE_SETTINGS";
    public static final String ACTION_APP_OPEN_BY_DEFAULT_SETTINGS = "android.settings.APP_OPEN_BY_DEFAULT_SETTINGS";
    public static final String ACTION_SECURITY_SETTINGS = "android.settings.SECURITY_SETTINGS";
    public static final String ACTION_BIOMETRIC_ENROLL = "android.settings.BIOMETRIC_ENROLL";
    public static final String EXTRA_APP_PACKAGE = "android.provider.extra.APP_PACKAGE";
    public static final String EXTRA_CHANNEL_ID = "android.provider.extra.CHANNEL_ID";

    public static boolean canDrawOverlays(Context context) {
        return false;
    }

    public static class SettingNotFoundException extends Exception {
        public SettingNotFoundException(String msg) {
            super(msg);
        }
    }

    public static class NameValueTable implements BaseColumns {
        public static final String NAME = "name";
        public static final String VALUE = "value";

        public static Uri getUriFor(Uri uri, String name) {
            return Uri.withAppendedPath(uri, name);
        }
    }

    /** Shared implementation of the three namespaces. */
    private static final class Table {
        final Map<String, String> values = new ConcurrentHashMap<>();

        String get(String name) {
            return name == null ? null : values.get(name);
        }

        boolean put(String name, String value) {
            if (name == null) return false;
            if (value == null) values.remove(name); else values.put(name, value);
            return true;
        }

        int getInt(String name, int def) {
            try {
                String v = get(name);
                return v == null ? def : Integer.parseInt(v);
            } catch (NumberFormatException e) {
                return def;
            }
        }

        int getInt(String name) throws SettingNotFoundException {
            try {
                return Integer.parseInt(require(name));
            } catch (NumberFormatException e) {
                throw new SettingNotFoundException(name);
            }
        }

        long getLong(String name, long def) {
            try {
                String v = get(name);
                return v == null ? def : Long.parseLong(v);
            } catch (NumberFormatException e) {
                return def;
            }
        }

        long getLong(String name) throws SettingNotFoundException {
            try {
                return Long.parseLong(require(name));
            } catch (NumberFormatException e) {
                throw new SettingNotFoundException(name);
            }
        }

        float getFloat(String name, float def) {
            try {
                String v = get(name);
                return v == null ? def : Float.parseFloat(v);
            } catch (NumberFormatException e) {
                return def;
            }
        }

        float getFloat(String name) throws SettingNotFoundException {
            try {
                return Float.parseFloat(require(name));
            } catch (NumberFormatException e) {
                throw new SettingNotFoundException(name);
            }
        }

        private String require(String name) throws SettingNotFoundException {
            String v = get(name);
            if (v == null) throw new SettingNotFoundException(name);
            return v;
        }
    }

    private static final Table GLOBAL = new Table();
    private static final Table SYSTEM = new Table();
    private static final Table SECURE = new Table();

    static {
        GLOBAL.put("animator_duration_scale", "1.0");
        GLOBAL.put("transition_animation_scale", "1.0");
        GLOBAL.put("window_animation_scale", "1.0");
        GLOBAL.put("auto_time", "1");
        GLOBAL.put("auto_time_zone", "1");
        GLOBAL.put("airplane_mode_on", "0");
        GLOBAL.put("development_settings_enabled", "0");
        GLOBAL.put("adb_enabled", "0");
        GLOBAL.put("always_finish_activities", "0");
        SYSTEM.put("font_scale", "1.0");
        SYSTEM.put("time_12_24", "24");
        SYSTEM.put("screen_brightness", "128");
        SYSTEM.put("screen_brightness_mode", "0");
        SYSTEM.put("accelerometer_rotation", "1");
        SYSTEM.put("haptic_feedback_enabled", "1");
        SECURE.put("android_id", "komikkudesktop01");
        SECURE.put("accessibility_enabled", "0");
        SECURE.put("navigation_mode", "0");
    }

    public static final class Global extends NameValueTable {
        public static final Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/global");
        public static final String ANIMATOR_DURATION_SCALE = "animator_duration_scale";
        public static final String TRANSITION_ANIMATION_SCALE = "transition_animation_scale";
        public static final String WINDOW_ANIMATION_SCALE = "window_animation_scale";
        public static final String AUTO_TIME = "auto_time";
        public static final String AUTO_TIME_ZONE = "auto_time_zone";
        public static final String AIRPLANE_MODE_ON = "airplane_mode_on";
        public static final String DEVELOPMENT_SETTINGS_ENABLED = "development_settings_enabled";
        public static final String ADB_ENABLED = "adb_enabled";
        public static final String ALWAYS_FINISH_ACTIVITIES = "always_finish_activities";
        public static final String DEVICE_NAME = "device_name";

        public static String getString(ContentResolver resolver, String name) { return GLOBAL.get(name); }
        public static boolean putString(ContentResolver resolver, String name, String value) { return GLOBAL.put(name, value); }
        public static Uri getUriFor(String name) { return getUriFor(CONTENT_URI, name); }
        public static int getInt(ContentResolver cr, String name, int def) { return GLOBAL.getInt(name, def); }
        public static int getInt(ContentResolver cr, String name) throws SettingNotFoundException { return GLOBAL.getInt(name); }
        public static boolean putInt(ContentResolver cr, String name, int value) { return GLOBAL.put(name, Integer.toString(value)); }
        public static long getLong(ContentResolver cr, String name, long def) { return GLOBAL.getLong(name, def); }
        public static long getLong(ContentResolver cr, String name) throws SettingNotFoundException { return GLOBAL.getLong(name); }
        public static boolean putLong(ContentResolver cr, String name, long value) { return GLOBAL.put(name, Long.toString(value)); }
        public static float getFloat(ContentResolver cr, String name, float def) { return GLOBAL.getFloat(name, def); }
        public static float getFloat(ContentResolver cr, String name) throws SettingNotFoundException { return GLOBAL.getFloat(name); }
        public static boolean putFloat(ContentResolver cr, String name, float value) { return GLOBAL.put(name, Float.toString(value)); }
    }

    public static final class System extends NameValueTable {
        public static final Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/system");
        public static final Uri DEFAULT_RINGTONE_URI = getUriFor("ringtone");
        public static final Uri RINGTONE_CACHE_URI = Uri.parse("content://media/internal/audio/media/ringtone_cache");
        public static final Uri DEFAULT_NOTIFICATION_URI = getUriFor("notification_sound");
        public static final Uri NOTIFICATION_SOUND_CACHE_URI = Uri.parse("content://media/internal/audio/media/notification_sound_cache");
        public static final Uri DEFAULT_ALARM_ALERT_URI = getUriFor("alarm_alert");
        public static final Uri ALARM_ALERT_CACHE_URI = Uri.parse("content://media/internal/audio/media/alarm_alert_cache");
        public static final String FONT_SCALE = "font_scale";
        public static final String TIME_12_24 = "time_12_24";
        public static final String SCREEN_BRIGHTNESS = "screen_brightness";
        public static final String SCREEN_BRIGHTNESS_MODE = "screen_brightness_mode";
        public static final int SCREEN_BRIGHTNESS_MODE_MANUAL = 0;
        public static final int SCREEN_BRIGHTNESS_MODE_AUTOMATIC = 1;
        public static final String ACCELEROMETER_ROTATION = "accelerometer_rotation";
        public static final String HAPTIC_FEEDBACK_ENABLED = "haptic_feedback_enabled";
        @Deprecated public static final String ANIMATOR_DURATION_SCALE = Global.ANIMATOR_DURATION_SCALE;
        @Deprecated public static final String TRANSITION_ANIMATION_SCALE = Global.TRANSITION_ANIMATION_SCALE;
        @Deprecated public static final String WINDOW_ANIMATION_SCALE = Global.WINDOW_ANIMATION_SCALE;

        public static boolean canWrite(Context context) { return false; }
        public static String getString(ContentResolver resolver, String name) { return SYSTEM.get(name); }
        public static boolean putString(ContentResolver resolver, String name, String value) { return SYSTEM.put(name, value); }
        public static Uri getUriFor(String name) { return getUriFor(CONTENT_URI, name); }
        public static int getInt(ContentResolver cr, String name, int def) { return SYSTEM.getInt(name, def); }
        public static int getInt(ContentResolver cr, String name) throws SettingNotFoundException { return SYSTEM.getInt(name); }
        public static boolean putInt(ContentResolver cr, String name, int value) { return SYSTEM.put(name, Integer.toString(value)); }
        public static long getLong(ContentResolver cr, String name, long def) { return SYSTEM.getLong(name, def); }
        public static long getLong(ContentResolver cr, String name) throws SettingNotFoundException { return SYSTEM.getLong(name); }
        public static boolean putLong(ContentResolver cr, String name, long value) { return SYSTEM.put(name, Long.toString(value)); }
        public static float getFloat(ContentResolver cr, String name, float def) { return SYSTEM.getFloat(name, def); }
        public static float getFloat(ContentResolver cr, String name) throws SettingNotFoundException { return SYSTEM.getFloat(name); }
        public static boolean putFloat(ContentResolver cr, String name, float value) { return SYSTEM.put(name, Float.toString(value)); }
    }

    public static final class Secure extends NameValueTable {
        public static final Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/secure");
        public static final String ANDROID_ID = "android_id";
        public static final String ACCESSIBILITY_ENABLED = "accessibility_enabled";
        public static final String ENABLED_ACCESSIBILITY_SERVICES = "enabled_accessibility_services";
        public static final String DEFAULT_INPUT_METHOD = "default_input_method";

        public static String getString(ContentResolver resolver, String name) { return SECURE.get(name); }
        public static boolean putString(ContentResolver resolver, String name, String value) { return SECURE.put(name, value); }
        public static Uri getUriFor(String name) { return getUriFor(CONTENT_URI, name); }
        public static int getInt(ContentResolver cr, String name, int def) { return SECURE.getInt(name, def); }
        public static int getInt(ContentResolver cr, String name) throws SettingNotFoundException { return SECURE.getInt(name); }
        public static boolean putInt(ContentResolver cr, String name, int value) { return SECURE.put(name, Integer.toString(value)); }
        public static long getLong(ContentResolver cr, String name, long def) { return SECURE.getLong(name, def); }
        public static long getLong(ContentResolver cr, String name) throws SettingNotFoundException { return SECURE.getLong(name); }
        public static boolean putLong(ContentResolver cr, String name, long value) { return SECURE.put(name, Long.toString(value)); }
        public static float getFloat(ContentResolver cr, String name, float def) { return SECURE.getFloat(name, def); }
        public static float getFloat(ContentResolver cr, String name) throws SettingNotFoundException { return SECURE.getFloat(name); }
        public static boolean putFloat(ContentResolver cr, String name, float value) { return SECURE.put(name, Float.toString(value)); }
    }
}
