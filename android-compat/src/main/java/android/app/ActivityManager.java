package android.app;

import android.content.ComponentName;

import java.util.Collections;
import java.util.List;

import xyz.nulldev.androidcompat.androidimpl.CustomContext;

/** Desktop ActivityManager: one process (this JVM), memory figures from the JVM heap. */
public class ActivityManager {
    public static final ActivityManager INSTANCE = new ActivityManager();

    public static class RunningAppProcessInfo {
        public static final int IMPORTANCE_FOREGROUND = 100;
        public static final int IMPORTANCE_FOREGROUND_SERVICE = 125;
        public static final int IMPORTANCE_VISIBLE = 200;
        public static final int IMPORTANCE_SERVICE = 300;
        public static final int IMPORTANCE_CACHED = 400;
        public static final int IMPORTANCE_GONE = 1000;

        public String processName;
        public int pid;
        public int uid;
        public String[] pkgList;
        public int importance = IMPORTANCE_FOREGROUND;
        public int lastTrimLevel;
        public int lru;
        public int importanceReasonCode;
        public int importanceReasonPid;
        public ComponentName importanceReasonComponent;

        public RunningAppProcessInfo() {}

        public RunningAppProcessInfo(String processName, int pid, String[] pkgList) {
            this.processName = processName;
            this.pid = pid;
            this.pkgList = pkgList;
        }
    }

    public static class MemoryInfo {
        public long availMem;
        public long totalMem;
        public long threshold;
        public boolean lowMemory;
        public long advertisedMem;
    }

    public static class TaskDescription {
        public TaskDescription() {}
        public TaskDescription(String label) {}
    }

    public static boolean isUserAMonkey() { return false; }
    public static boolean isLowRamDeviceStatic() { return false; }
    public static boolean isHighEndGfx() { return true; }
    public static boolean isRunningInTestHarness() { return false; }
    public static boolean isRunningInUserTestHarness() { return false; }
    public static boolean isLowMemoryKillReportSupported() { return false; }

    public static void getMyMemoryState(RunningAppProcessInfo outState) {
        outState.processName = CustomContext.packageName;
        outState.pid = android.os.Process.myPid();
        outState.importance = RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    public List<RunningAppProcessInfo> getRunningAppProcesses() {
        RunningAppProcessInfo info = new RunningAppProcessInfo(
                CustomContext.packageName, android.os.Process.myPid(), new String[]{CustomContext.packageName});
        info.uid = android.os.Process.myUid();
        return Collections.singletonList(info);
    }

    public void getMemoryInfo(MemoryInfo outInfo) {
        Runtime rt = Runtime.getRuntime();
        outInfo.totalMem = rt.maxMemory();
        outInfo.availMem = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory());
        outInfo.threshold = rt.maxMemory() / 10;
        outInfo.lowMemory = outInfo.availMem < outInfo.threshold;
        outInfo.advertisedMem = outInfo.totalMem;
    }

    public int getMemoryClass() { return (int) Math.min(Integer.MAX_VALUE, Runtime.getRuntime().maxMemory() / (1024 * 1024)); }
    public int getLargeMemoryClass() { return getMemoryClass(); }
    public boolean isLowRamDevice() { return false; }
    public boolean isBackgroundRestricted() { return false; }
    public boolean clearApplicationUserData() { return false; }
    public List<?> getAppTasks() { return Collections.emptyList(); }
    public List<?> getHistoricalProcessExitReasons(String packageName, int pid, int maxNum) { return Collections.emptyList(); }
}
