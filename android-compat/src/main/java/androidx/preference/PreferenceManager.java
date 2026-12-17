package androidx.preference;

import android.content.Context;
import android.content.SharedPreferences;

/** Desktop version of androidx.preference.PreferenceManager: the default preferences are a named store. */
public final class PreferenceManager {
    private PreferenceManager() {}

    public static String getDefaultSharedPreferencesName(Context context) {
        return context.getPackageName() + "_preferences";
    }

    public static SharedPreferences getDefaultSharedPreferences(Context context) {
        return context.getSharedPreferences(getDefaultSharedPreferencesName(context), Context.MODE_PRIVATE);
    }
}
