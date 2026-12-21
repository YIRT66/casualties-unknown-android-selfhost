package com.yirt66.cu.account;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;

public final class UpdateFile extends ContentProvider {
  static final Uri URI = Uri.parse("content://com.yirt66.cu.account.updates/account.apk");
  static final String TYPE = "application/vnd.android.package-archive";

  static File apk(Context context) {
    return new File(context.getCacheDir(), "cu-upgrade.apk");
  }

  public boolean onCreate() {
    return true;
  }

  public String getType(Uri uri) {
    return URI.equals(uri) ? TYPE : null;
  }

  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (!URI.equals(uri) || !"r".equals(mode)) throw new FileNotFoundException();
    return ParcelFileDescriptor.open(apk(getContext()), ParcelFileDescriptor.MODE_READ_ONLY);
  }

  public Cursor query(Uri uri, String[] fields, String selection, String[] args, String sort) {
    if (!URI.equals(uri)) return null;
    if (fields == null) fields = new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
    MatrixCursor cursor = new MatrixCursor(fields);
    MatrixCursor.RowBuilder row = cursor.newRow();
    for (String field : fields) {
      if (OpenableColumns.DISPLAY_NAME.equals(field)) row.add("CU-Account.apk");
      else if (OpenableColumns.SIZE.equals(field)) row.add(apk(getContext()).length());
      else row.add(null);
    }
    return cursor;
  }

  public Uri insert(Uri u, ContentValues values) {
    throw new UnsupportedOperationException();
  }

  public int delete(Uri u, String s, String[] args) {
    throw new UnsupportedOperationException();
  }

  public int update(Uri u, ContentValues values, String s, String[] args) {
    throw new UnsupportedOperationException();
  }
}
