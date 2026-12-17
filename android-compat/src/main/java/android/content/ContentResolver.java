package android.content;

import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;

/**
 * Desktop ContentResolver: documents are plain files (the pickers return file:// URIs), so streams open the
 * file; there are no content providers (queries find nothing) and URI grants are always held.
 */
public class ContentResolver {
    public static final String SCHEME_CONTENT = "content";
    public static final String SCHEME_ANDROID_RESOURCE = "android.resource";
    public static final String SCHEME_FILE = "file";
    public static final String CURSOR_ITEM_BASE_TYPE = "vnd.android.cursor.item";
    public static final String CURSOR_DIR_BASE_TYPE = "vnd.android.cursor.dir";
    public static final String QUERY_ARG_SQL_SELECTION = "android:query-arg-sql-selection";
    public static final String QUERY_ARG_SQL_SELECTION_ARGS = "android:query-arg-sql-selection-args";
    public static final String QUERY_ARG_SQL_SORT_ORDER = "android:query-arg-sql-sort-order";

    private final Context context;

    public ContentResolver(Context context) {
        this.context = context;
    }

    private static File fileOf(Uri uri) throws FileNotFoundException {
        if (uri == null) throw new FileNotFoundException("null uri");
        String scheme = uri.getScheme();
        if (scheme == null || SCHEME_FILE.equals(scheme)) return new File(uri.getPath());
        throw new FileNotFoundException("No content provider on desktop: " + uri);
    }

    public final InputStream openInputStream(Uri uri) throws FileNotFoundException {
        return new FileInputStream(fileOf(uri));
    }

    public final OutputStream openOutputStream(Uri uri) throws FileNotFoundException {
        return openOutputStream(uri, "w");
    }

    public final OutputStream openOutputStream(Uri uri, String mode) throws FileNotFoundException {
        File file = fileOf(uri);
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        return new FileOutputStream(file, mode != null && mode.contains("a"));
    }

    public final String getType(Uri uri) {
        try {
            return Files.probeContentType(fileOf(uri).toPath());
        } catch (IOException e) {
            return null;
        }
    }

    public final Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    public final Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder,
                              CancellationSignal cancellationSignal) {
        return null;
    }

    public final Cursor query(Uri uri, String[] projection, Bundle queryArgs, CancellationSignal cancellationSignal) {
        return null;
    }

    public final Uri insert(Uri url, ContentValues values) {
        return null;
    }

    public final int update(Uri uri, ContentValues values, String where, String[] selectionArgs) {
        return 0;
    }

    public final int delete(Uri url, String where, String[] selectionArgs) {
        try {
            return fileOf(url).delete() ? 1 : 0;
        } catch (FileNotFoundException e) {
            return 0;
        }
    }

    public void takePersistableUriPermission(Uri uri, int modeFlags) {}

    public void releasePersistableUriPermission(Uri uri, int modeFlags) {}

    public final void registerContentObserver(Uri uri, boolean notifyForDescendants, ContentObserver observer) {}

    public final void unregisterContentObserver(ContentObserver observer) {}

    public void notifyChange(Uri uri, ContentObserver observer) {}

    public void notifyChange(Uri uri, ContentObserver observer, boolean syncToNetwork) {}

    public void notifyChange(Uri uri, ContentObserver observer, int flags) {}
}
