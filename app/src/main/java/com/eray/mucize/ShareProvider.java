package com.eray.mucize;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Paylaşılan tek görseli, yalnızca izin verilen uygulamaya salt okunur açar. */
public class ShareProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://com.eray.mucize.paylas/mucize.png");
    private File file() { return new File(getContext().getCacheDir(), "mucize.png"); }
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return "image/png"; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException { return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY); }
    @Override public Cursor query(Uri u, String[] pr, String s, String[] a, String o) {
        String[] cols = pr != null ? pr : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}; MatrixCursor c = new MatrixCursor(cols); Object[] r = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) r[i] = OpenableColumns.DISPLAY_NAME.equals(cols[i]) ? "mucize.png" : OpenableColumns.SIZE.equals(cols[i]) ? (Object) file().length() : null;
        c.addRow(r); return c;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
