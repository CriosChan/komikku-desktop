package android.app;

/**
 * Desktop AppOpsManager: no app ops, every operation is allowed (AOSP's class needs Binder services).
 */
public class AppOpsManager {
    public static final int MODE_ALLOWED = 0;
    public static final int MODE_IGNORED = 1;
    public static final int MODE_ERRORED = 2;
    public static final int MODE_DEFAULT = 3;
    public static final int MODE_FOREGROUND = 4;

    public static String permissionToOp(String permission) {
        return null;
    }

    public int checkOp(String op, int uid, String packageName) { return MODE_ALLOWED; }
    public int checkOpNoThrow(String op, int uid, String packageName) { return MODE_ALLOWED; }
    public int unsafeCheckOp(String op, int uid, String packageName) { return MODE_ALLOWED; }
    public int unsafeCheckOpNoThrow(String op, int uid, String packageName) { return MODE_ALLOWED; }
    public int noteOp(String op, int uid, String packageName) { return MODE_ALLOWED; }
    public int noteOp(String op, int uid, String packageName, String attributionTag, String message) { return MODE_ALLOWED; }
    public int noteOpNoThrow(String op, int uid, String packageName) { return MODE_ALLOWED; }
    public int noteOpNoThrow(String op, int uid, String packageName, String attributionTag, String message) { return MODE_ALLOWED; }
    public int noteProxyOp(String op, String proxiedPackageName) { return MODE_ALLOWED; }
    public int noteProxyOpNoThrow(String op, String proxiedPackageName) { return MODE_ALLOWED; }
    public int noteProxyOpNoThrow(String op, String proxiedPackageName, int proxiedUid) { return MODE_ALLOWED; }
    public void checkPackage(int uid, String packageName) {}
}
