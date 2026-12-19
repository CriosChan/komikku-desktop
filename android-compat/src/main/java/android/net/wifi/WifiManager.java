package android.net.wifi;

/**
 * Desktop WifiManager: a computer's connection counts as Wi-Fi (ConnectivityManager reports a Wi-Fi transport too),
 * so "download only over Wi-Fi" doesn't hold downloads back. Wi-Fi locks do nothing.
 */
public class WifiManager {
    public static final WifiManager INSTANCE = new WifiManager();

    public static final int WIFI_MODE_FULL = 1;
    public static final int WIFI_MODE_SCAN_ONLY = 2;
    public static final int WIFI_MODE_FULL_HIGH_PERF = 3;
    public static final int WIFI_MODE_FULL_LOW_LATENCY = 4;

    public static final int WIFI_STATE_DISABLING = 0;
    public static final int WIFI_STATE_DISABLED = 1;
    public static final int WIFI_STATE_ENABLING = 2;
    public static final int WIFI_STATE_ENABLED = 3;
    public static final int WIFI_STATE_UNKNOWN = 4;

    protected WifiManager() {
    }

    public boolean isWifiEnabled() {
        return true;
    }

    public WifiInfo getConnectionInfo() {
        return new WifiInfo();
    }

    public int getWifiState() {
        return WIFI_STATE_ENABLED;
    }

    public WifiLock createWifiLock(int lockType, String tag) {
        return new WifiLock(tag);
    }

    public WifiLock createWifiLock(String tag) {
        return new WifiLock(tag);
    }

    public class WifiLock {
        private final String tag;
        private boolean held;
        private boolean refCounted = true;
        private int count;

        WifiLock(String tag) {
            this.tag = tag;
        }

        public synchronized void acquire() {
            count++;
            held = true;
        }

        public synchronized void release() {
            if (refCounted) {
                if (count > 0) count--;
                held = count > 0;
            } else {
                count = 0;
                held = false;
            }
        }

        public void setReferenceCounted(boolean refCounted) {
            this.refCounted = refCounted;
        }

        public synchronized boolean isHeld() {
            return held;
        }

        @Override
        public String toString() {
            return "WifiLock{" + tag + ", held=" + held + "}";
        }
    }
}
