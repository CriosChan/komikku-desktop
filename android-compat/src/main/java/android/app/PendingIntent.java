package android.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.UserHandle;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import xyz.nulldev.androidcompat.IntentRouter;

/**
 * Desktop PendingIntent: an intent kept in this process and fired through {@link IntentRouter}
 * (activities, broadcasts; services are started like broadcasts to their component).
 * Equal requests (same kind, request code and {@link Intent#filterEquals}) share one instance, as on Android.
 */
public final class PendingIntent implements Parcelable {
    public static final int FLAG_ONE_SHOT = 1 << 30;
    public static final int FLAG_NO_CREATE = 1 << 29;
    public static final int FLAG_CANCEL_CURRENT = 1 << 28;
    public static final int FLAG_UPDATE_CURRENT = 1 << 27;
    public static final int FLAG_IMMUTABLE = 1 << 26;
    public static final int FLAG_MUTABLE = 1 << 25;
    public static final int FLAG_MUTABLE_UNAUDITED = FLAG_MUTABLE;
    public static final int FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT = 1 << 24;

    private static final int ACTIVITY = 1, BROADCAST = 2, SERVICE = 3;

    public static class CanceledException extends android.util.AndroidException {
        public CanceledException() {}
        public CanceledException(String name) { super(name); }
        public CanceledException(Exception cause) { super(cause); }
    }

    public interface OnFinished {
        void onSendFinished(PendingIntent pendingIntent, Intent intent, int resultCode, String resultData, Bundle resultExtras);
    }

    private static final class Key {
        final int kind, requestCode;
        final Intent intent;

        Key(int kind, int requestCode, Intent intent) {
            this.kind = kind;
            this.requestCode = requestCode;
            this.intent = intent;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Key)) return false;
            Key k = (Key) o;
            return kind == k.kind && requestCode == k.requestCode && intent.filterEquals(k.intent);
        }

        @Override public int hashCode() { return Objects.hash(kind, requestCode, intent.filterHashCode()); }
    }

    private static final Map<Key, PendingIntent> active = new ConcurrentHashMap<>();

    private final Key key;
    private final Context context;
    private volatile Intent intent;
    private final int flags;
    private volatile boolean canceled;

    private PendingIntent(Key key, Context context, Intent intent, int flags) {
        this.key = key;
        this.context = context;
        this.intent = intent;
        this.flags = flags;
    }

    private static PendingIntent obtain(int kind, Context context, int requestCode, Intent intent, int flags) {
        Intent copy = new Intent(intent);
        Key key = new Key(kind, requestCode, copy);
        synchronized (active) {
            PendingIntent existing = active.get(key);
            if ((flags & FLAG_NO_CREATE) != 0) return existing;
            if (existing != null && (flags & FLAG_CANCEL_CURRENT) != 0) {
                existing.cancel();
                existing = null;
            }
            if (existing != null) {
                if ((flags & FLAG_UPDATE_CURRENT) != 0) existing.intent = copy;
                return existing;
            }
            PendingIntent created = new PendingIntent(key, context.getApplicationContext() != null ? context.getApplicationContext() : context, copy, flags);
            active.put(key, created);
            return created;
        }
    }

    public static PendingIntent getActivity(Context context, int requestCode, Intent intent, int flags) {
        return obtain(ACTIVITY, context, requestCode, intent, flags);
    }

    public static PendingIntent getActivity(Context context, int requestCode, Intent intent, int flags, Bundle options) {
        return getActivity(context, requestCode, intent, flags);
    }

    public static PendingIntent getActivityAsUser(Context context, int requestCode, Intent intent, int flags, Bundle options, UserHandle user) {
        return getActivity(context, requestCode, intent, flags);
    }

    public static PendingIntent getActivities(Context context, int requestCode, Intent[] intents, int flags) {
        return getActivity(context, requestCode, intents[intents.length - 1], flags);
    }

    public static PendingIntent getActivities(Context context, int requestCode, Intent[] intents, int flags, Bundle options) {
        return getActivities(context, requestCode, intents, flags);
    }

    public static PendingIntent getBroadcast(Context context, int requestCode, Intent intent, int flags) {
        return obtain(BROADCAST, context, requestCode, intent, flags);
    }

    public static PendingIntent getService(Context context, int requestCode, Intent intent, int flags) {
        return obtain(SERVICE, context, requestCode, intent, flags);
    }

    public static PendingIntent getForegroundService(Context context, int requestCode, Intent intent, int flags) {
        return getService(context, requestCode, intent, flags);
    }

    /** No IntentSender on desktop (only package installers and app updates use it; desktop replaces them). */
    public android.content.IntentSender getIntentSender() { return null; }

    public Intent getIntent() { return new Intent(intent); }

    public void cancel() {
        canceled = true;
        active.remove(key, this);
    }

    public void send() throws CanceledException { send(null, 0, null, null, null, null, null); }

    public void send(int code) throws CanceledException { send(null, code, null, null, null, null, null); }

    public void send(Bundle options) throws CanceledException { send(null, 0, null, null, null, null, options); }

    public void send(Context context, int code, Intent intent) throws CanceledException {
        send(context, code, intent, null, null, null, null);
    }

    public void send(int code, OnFinished onFinished, Handler handler) throws CanceledException {
        send(null, code, null, onFinished, handler, null, null);
    }

    public void send(Context context, int code, Intent intent, OnFinished onFinished, Handler handler) throws CanceledException {
        send(context, code, intent, onFinished, handler, null, null);
    }

    public void send(Context context, int code, Intent intent, OnFinished onFinished, Handler handler, String requiredPermission) throws CanceledException {
        send(context, code, intent, onFinished, handler, requiredPermission, null);
    }

    public void send(Context context, int code, Intent fillIn, OnFinished onFinished, Handler handler, String requiredPermission, Bundle options) throws CanceledException {
        if (canceled) throw new CanceledException();
        Intent toSend = new Intent(intent);
        if (fillIn != null && (flags & FLAG_IMMUTABLE) == 0) {
            if (toSend.getAction() == null) toSend.setAction(fillIn.getAction());
            if (toSend.getData() == null && fillIn.getData() != null) toSend.setData(fillIn.getData());
            if (fillIn.getExtras() != null) toSend.putExtras(fillIn.getExtras());
        }
        if ((flags & FLAG_ONE_SHOT) != 0) cancel();
        if (key.kind == ACTIVITY) {
            IntentRouter.startActivity(toSend);
        } else {
            IntentRouter.sendBroadcast(this.context, toSend);
        }
        if (onFinished != null) {
            Runnable done = () -> onFinished.onSendFinished(this, toSend, code, null, null);
            if (handler != null) handler.post(done); else done.run();
        }
    }

    public String getCreatorPackage() { return context.getPackageName(); }
    public String getTargetPackage() { return context.getPackageName(); }
    public int getCreatorUid() { return android.os.Process.myUid(); }
    public UserHandle getCreatorUserHandle() { return null; }
    public boolean isImmutable() { return (flags & FLAG_IMMUTABLE) != 0; }
    public boolean isActivity() { return key.kind == ACTIVITY; }
    public boolean isBroadcast() { return key.kind == BROADCAST; }
    public boolean isService() { return key.kind == SERVICE; }
    public boolean isForegroundService() { return key.kind == SERVICE; }

    @Override public boolean equals(Object o) { return this == o; }
    @Override public int hashCode() { return System.identityHashCode(this); }
    @Override public String toString() { return "PendingIntent{" + intent + "}"; }

    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(Parcel dest, int flags) {}

    public static final Creator<PendingIntent> CREATOR = new Creator<PendingIntent>() {
        @Override public PendingIntent createFromParcel(Parcel source) { return null; }
        @Override public PendingIntent[] newArray(int size) { return new PendingIntent[size]; }
    };
}
