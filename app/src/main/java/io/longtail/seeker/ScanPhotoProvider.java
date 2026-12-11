package io.longtail.seeker;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Grants the camera one fixed temporary JPEG, not a directory or arbitrary file. */
public final class ScanPhotoProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://io.longtail.seeker.official.photo/capture.jpg");
    static File file(Context c) { return new File(c.getCacheDir(), "temporary-scan.jpg"); }
    private static void check(Uri u) {
        if (!URI.equals(u)) throw new IllegalArgumentException("Unknown temporary photo.");
    }
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { check(u); return "image/jpeg"; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        check(u);
        if (!("r".equals(mode) || "w".equals(mode) || "wt".equals(mode) || "rw".equals(mode)
                || "rwt".equals(mode))) throw new FileNotFoundException("Unsupported access mode.");
        return ParcelFileDescriptor.open(file(getContext()), ParcelFileDescriptor.parseMode(mode));
    }
    @Override public Cursor query(Uri u, String[] cols, String selection, String[] args, String order) {
        check(u);
        if (cols == null) cols = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols);
        MatrixCursor.RowBuilder row = c.newRow();
        for (String col : cols) {
            if (OpenableColumns.DISPLAY_NAME.equals(col)) row.add("capture.jpg");
            else if (OpenableColumns.SIZE.equals(col)) row.add(file(getContext()).length());
            else row.add(null);
        }
        return c;
    }
    @Override public Uri insert(Uri u, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String where, String[] args) { throw new UnsupportedOperationException(); }
}
