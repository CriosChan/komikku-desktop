package android.net.wifi;

/** Desktop WifiInfo: the "Wi-Fi" connection of [WifiManager] (a placeholder access point). */
public class WifiInfo {
    public static final String DEFAULT_MAC_ADDRESS = "02:00:00:00:00:00";

    WifiInfo() {
    }

    public String getSSID() {
        return "\"desktop\"";
    }

    public String getBSSID() {
        return DEFAULT_MAC_ADDRESS;
    }

    public String getMacAddress() {
        return DEFAULT_MAC_ADDRESS;
    }

    public int getRssi() {
        return -50;
    }

    public int getLinkSpeed() {
        return 1000;
    }

    public int getNetworkId() {
        return 0;
    }
}
