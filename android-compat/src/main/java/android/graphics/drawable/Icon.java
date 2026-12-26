package android.graphics.drawable;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Parcel;
import android.os.Parcelable;

/**
 * Desktop Icon: a reference to a resource, bitmap, URI or data, enough for notifications (the desktop shows
 * them itself). AOSP's class depends on newer framework graphics than android-compat provides.
 */
public final class Icon implements Parcelable {
    public static final int TYPE_BITMAP = 1;
    public static final int TYPE_RESOURCE = 2;
    public static final int TYPE_DATA = 3;
    public static final int TYPE_URI = 4;
    public static final int TYPE_ADAPTIVE_BITMAP = 5;
    public static final int TYPE_URI_ADAPTIVE_BITMAP = 6;

    private final int type;
    private String resPackage;
    private int resId;
    private Bitmap bitmap;
    private Uri uri;
    private byte[] data;

    private Icon(int type) {
        this.type = type;
    }

    public static Icon createWithResource(Context context, int resId) {
        return createWithResource(context != null ? context.getPackageName() : null, resId);
    }

    public static Icon createWithResource(String resPackage, int resId) {
        Icon icon = new Icon(TYPE_RESOURCE);
        icon.resPackage = resPackage;
        icon.resId = resId;
        return icon;
    }

    public static Icon createWithBitmap(Bitmap bitmap) {
        Icon icon = new Icon(TYPE_BITMAP);
        icon.bitmap = bitmap;
        return icon;
    }

    public static Icon createWithAdaptiveBitmap(Bitmap bitmap) {
        return createWithBitmap(bitmap);
    }

    public static Icon createWithData(byte[] data, int offset, int length) {
        Icon icon = new Icon(TYPE_DATA);
        icon.data = java.util.Arrays.copyOfRange(data, offset, offset + length);
        return icon;
    }

    public static Icon createWithContentUri(String uri) {
        return createWithContentUri(Uri.parse(uri));
    }

    public static Icon createWithContentUri(Uri uri) {
        Icon icon = new Icon(TYPE_URI);
        icon.uri = uri;
        return icon;
    }

    public int getType() { return type; }
    public int getResId() { return resId; }
    public String getResPackage() { return resPackage; }
    public Bitmap getBitmap() { return bitmap; }
    public Uri getUri() { return uri; }
    public byte[] getDataBytes() { return data; }

    public Drawable loadDrawable(Context context) { return null; }

    public boolean sameAs(Icon other) {
        if (other == this) return true;
        if (other == null || other.type != type) return false;
        switch (type) {
            case TYPE_RESOURCE: return resId == other.resId && java.util.Objects.equals(resPackage, other.resPackage);
            case TYPE_BITMAP: case TYPE_ADAPTIVE_BITMAP: return bitmap == other.bitmap;
            case TYPE_URI: case TYPE_URI_ADAPTIVE_BITMAP: return java.util.Objects.equals(uri, other.uri);
            default: return java.util.Arrays.equals(data, other.data);
        }
    }

    public void scaleDownIfNecessary(int maxWidth, int maxHeight) {}

    /** Bitmap icons go to shared memory before crossing processes (Notification.Builder.build); in-process here. */
    public void convertToAshmem() {}

    public static Bitmap scaleDownIfNecessary(Bitmap bitmap, int maxWidth, int maxHeight) { return bitmap; }

    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(Parcel dest, int flags) {}

    public static final Creator<Icon> CREATOR = new Creator<Icon>() {
        @Override public Icon createFromParcel(Parcel source) { return null; }
        @Override public Icon[] newArray(int size) { return new Icon[size]; }
    };
}
