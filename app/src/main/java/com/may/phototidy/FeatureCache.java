package com.may.phototidy;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;

final class FeatureCache extends SQLiteOpenHelper {
  FeatureCache(Context c) {
    super(c, "features.db", null, 1);
  }

  @Override
  public void onCreate(SQLiteDatabase db) {
    db.execSQL(
        "CREATE TABLE features (uri TEXT PRIMARY KEY, signature TEXT, hash INTEGER, sharp REAL,"
            + " exposure REAL, deviation REAL, red REAL, green REAL, blue REAL, gray BLOB)");
  }

  @Override
  public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
    db.execSQL("DROP TABLE features");
    onCreate(db);
  }

  Similarity.Feature get(Photo p) {
    try (Cursor c =
        getReadableDatabase()
            .query("features", null, "uri=?", new String[] {p.uri.toString()}, null, null, null)) {
      if (!c.moveToFirst()) return null;
      p.changedSinceCache = !p.signature.equals(c.getString(1));
      if (p.changedSinceCache) return null;
      Similarity.Feature f = new Similarity.Feature();
      f.hash = c.getLong(2);
      f.sharpness = c.getFloat(3);
      f.exposure = c.getFloat(4);
      f.deviation = c.getFloat(5);
      f.red = c.getFloat(6);
      f.green = c.getFloat(7);
      f.blue = c.getFloat(8);
      f.gray = c.getBlob(9);
      return f;
    }
  }

  void putAll(java.util.List<Photo> photos) {
    SQLiteDatabase db = getWritableDatabase();
    db.beginTransaction();
    try {
      for (Photo photo : photos) put(db, photo);
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
  }

  void clear() {
    getWritableDatabase().delete("features", null, null);
  }

  private void put(SQLiteDatabase db, Photo p) {
    Similarity.Feature f = p.feature;
    ContentValues v = new ContentValues();
    v.put("uri", p.uri.toString());
    v.put("signature", p.signature);
    v.put("hash", f.hash);
    v.put("sharp", f.sharpness);
    v.put("exposure", f.exposure);
    v.put("deviation", f.deviation);
    v.put("red", f.red);
    v.put("green", f.green);
    v.put("blue", f.blue);
    v.put("gray", f.gray);
    db.insertWithOnConflict("features", null, v, SQLiteDatabase.CONFLICT_REPLACE);
  }
}
