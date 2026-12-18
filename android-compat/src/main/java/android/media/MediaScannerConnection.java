package android.media;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.IBinder;

import java.io.File;

/**
 * Desktop: there is no media store to index into, so scanning a file only reports it as scanned (Komikku asks for
 * scans after writing .nomedia files, saved pages…).
 */
public class MediaScannerConnection implements ServiceConnection {
    private final MediaScannerConnectionClient client;
    private boolean connected;

    public MediaScannerConnection(Context context, MediaScannerConnectionClient client) {
        this.client = client;
    }

    public void connect() {
        synchronized (this) {
            connected = true;
        }
        if (client != null) client.onMediaScannerConnected();
    }

    public void disconnect() {
        synchronized (this) {
            connected = false;
        }
    }

    public synchronized boolean isConnected() {
        return connected;
    }

    public void scanFile(String path, String mimeType) {
        if (client != null) client.onScanCompleted(path, Uri.fromFile(new File(path)));
    }

    public static void scanFile(Context context, String[] paths, String[] mimeTypes, OnScanCompletedListener callback) {
        if (paths == null) return;
        for (String path : paths) {
            if (callback != null) callback.onScanCompleted(path, Uri.fromFile(new File(path)));
        }
    }

    @Override
    public void onServiceConnected(ComponentName className, IBinder service) {
    }

    @Override
    public void onServiceDisconnected(ComponentName className) {
    }

    public interface OnScanCompletedListener {
        void onScanCompleted(String path, Uri uri);
    }

    public interface MediaScannerConnectionClient extends OnScanCompletedListener {
        void onMediaScannerConnected();
    }
}
