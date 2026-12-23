package com.may.phototidy.diagnostic;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;

public final class TrashTestActivity extends Activity {
  private static final int DELETE_TEST = 31;
  private TextView status;
  private Button test;

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout layout = new LinearLayout(this);
    layout.setOrientation(LinearLayout.VERTICAL);
    int padding = (int) (24 * getResources().getDisplayMetrics().density);
    layout.setPadding(padding, padding * 2, padding, padding);
    status = new TextView(this);
    status.setTextSize(18);
    status.setText("本工具只处理自己生成的测试图。系统可能永久删除这张测试图。");
    layout.addView(status);
    test = new Button(this);
    test.setText("生成并删除测试图");
    test.setOnClickListener(view -> requestTest());
    layout.addView(test);
    setContentView(layout);
  }

  private void requestTest() {
    test.setEnabled(false);
    try {
      // The request can only receive the fresh URI created by this app.
      // No gallery selection, input URI, or media read permission is used.
      Uri image = createFixture();
      status.setText("测试图：回收站测试 " + image.getLastPathSegment() + "。请在系统弹窗中确认。");
      startIntentSenderForResult(
          MediaStore.createDeleteRequest(getContentResolver(), Collections.singletonList(image))
              .getIntentSender(),
          DELETE_TEST, null, 0, 0, 0);
    } catch (Exception error) {
      status.setText("测试未完成：" + error.getClass().getSimpleName());
      test.setEnabled(true);
    }
  }

  private Uri createFixture() throws IOException {
    ContentValues values = new ContentValues();
    values.put(MediaStore.Images.Media.DISPLAY_NAME,
        "GalleryTrashTest_" + System.currentTimeMillis() + ".jpg");
    values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
    values.put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Camera");
    values.put(MediaStore.Images.Media.IS_PENDING, 1);
    Uri uri = getContentResolver().insert(
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
    if (uri == null) throw new IOException("Unable to create test image");
    Bitmap bitmap = Bitmap.createBitmap(760, 500, Bitmap.Config.ARGB_8888);
    try (OutputStream stream = getContentResolver().openOutputStream(uri)) {
      Canvas canvas = new Canvas(bitmap);
      canvas.drawColor(0xff006a58);
      Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
      paint.setColor(Color.WHITE);
      paint.setTextSize(72);
      canvas.drawText("回收站测试", 55, 200, paint);
      paint.setTextSize(48);
      canvas.drawText("TEST " + uri.getLastPathSegment(), 55, 300, paint);
      if (stream == null || !bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream))
        throw new IOException("Unable to write test image");
    } finally {
      bitmap.recycle();
    }
    values.clear();
    values.put(MediaStore.Images.Media.IS_PENDING, 0);
    if (getContentResolver().update(uri, values, null, null) != 1)
      throw new IOException("Unable to publish test image");
    return uri;
  }

  @Override protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != DELETE_TEST) return;
    status.setText(result == RESULT_OK
        ? "系统请求已完成。请打开小米相册 → 最近删除，查看是否有绿色的「回收站测试」图。"
        : "系统没有确认删除。测试图可能仍在相册中。");
    test.setEnabled(true);
  }
}
