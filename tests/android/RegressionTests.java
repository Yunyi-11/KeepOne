package com.may.phototidy;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.Callable;

public class RegressionTests extends Instrumentation {
  private final List<Uri> fixtures=new ArrayList<>();
  private final List<String> passed=new ArrayList<>();
  private boolean scanPreviewOnly, benchmark, highResolution;
  private MainActivity main;
  private PreviewActivity preview;
  @Override public void onCreate(Bundle arguments){super.onCreate(arguments);scanPreviewOnly="true".equals(arguments.getString("scanPreviewOnly"));benchmark="true".equals(arguments.getString("benchmark"));highResolution="true".equals(arguments.getString("highResolution"));start();}
  private void check(boolean value,String label){if(!value)throw new AssertionError(label);passed.add(label);Bundle b=new Bundle();b.putString("stream","PASS "+label+"\n");sendStatus(0,b);}
  private Object field(Object target,String name)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
  private void set(Object target,String name,Object value)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
  private Object invoke(Object target,String name,Class<?>[] types,Object... args)throws Exception{Method m=target.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(target,args);}
  private void waitUntil(Callable<Boolean> condition,String label)throws Exception{
    waitUntil(condition, label, 20000);
  }
  private void waitUntil(Callable<Boolean> condition,String label,int timeout)throws Exception{long until=System.currentTimeMillis()+timeout;while(System.currentTimeMillis()<until){if(condition.call())return;Thread.sleep(100);}throw new AssertionError("Timeout: "+label);}
  private void onMain(Runnable action){runOnMainSync(action);waitForIdleSync();}
  private Uri insert(String name,String mime,byte[] bytes,long date)throws Exception{
    ContentResolver resolver=getTargetContext().getContentResolver();ContentValues values=new ContentValues();
    values.put(MediaStore.Images.Media.DISPLAY_NAME,"PhotoTidyTest_"+System.nanoTime()+"_"+name);
    values.put(MediaStore.Images.Media.MIME_TYPE,mime);values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/PhotoTidyTests");
    values.put(MediaStore.Images.Media.DATE_TAKEN,date);values.put(MediaStore.Images.Media.IS_PENDING,1);
    Uri uri=resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);fixtures.add(uri);
    try(OutputStream out=resolver.openOutputStream(uri)){out.write(bytes);}
    values.clear();values.put(MediaStore.Images.Media.IS_PENDING,0);values.put(MediaStore.Images.Media.DATE_TAKEN,date);resolver.update(uri,values,null,null);return uri;
  }
  private byte[] datedJpeg(byte[] bytes, long date) throws IOException {
    File file = File.createTempFile("dated-fixture-", ".jpg", getTargetContext().getCacheDir());
    try {
      java.nio.file.Files.write(file.toPath(), bytes);
      android.media.ExifInterface exif = new android.media.ExifInterface(file.getAbsolutePath());
      ZonedDateTime local = Instant.ofEpochMilli(date).atZone(ZoneId.systemDefault());
      String timestamp = local.format(java.time.format.DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss"));
      String offset = local.getOffset().getId().replace("Z", "+00:00");
      exif.setAttribute(android.media.ExifInterface.TAG_DATETIME, timestamp);
      exif.setAttribute(android.media.ExifInterface.TAG_DATETIME_ORIGINAL, timestamp);
      exif.setAttribute(android.media.ExifInterface.TAG_OFFSET_TIME_ORIGINAL, offset);
      exif.saveAttributes();
      return java.nio.file.Files.readAllBytes(file.toPath());
    } finally {
      file.delete();
    }
  }
  private void report(String message) {
    Bundle result = new Bundle();
    result.putString("stream", message + "\n");
    sendStatus(0, result);
  }

  private long scan(String period, int level) throws Exception {
    long start = SystemClock.elapsedRealtime();
    onMain(() -> {
      try {
        set(main, "periodKey", period);
        set(main, "level", level);
        invoke(main, "startScan", new Class<?>[]{});
      } catch (Exception e) {
        throw new RuntimeException(e);
      }
    });
    waitUntil(() -> !(Boolean)field(main, "scanning"), "scan completes", 240000);
    onMain(() -> {});
    check((Boolean)field(main, "hasResults"), "scan publishes results for " + period
        + " (" + field(main, "notice") + ")");
    return SystemClock.elapsedRealtime() - start;
  }

  private boolean groupedTogether(Uri a, Uri b) throws Exception {
    for (Photo.Group group : (List<Photo.Group>)field(main, "groups")) {
      if (group.photos.stream().anyMatch(p -> p.uri.equals(a))
          && group.photos.stream().anyMatch(p -> p.uri.equals(b))) return true;
    }
    return false;
  }

  private String signature(Uri uri) throws Exception {
    for (Photo p : (List<Photo>)field(main, "scanned")) {
      if (p.uri.equals(uri)) return p.signature;
    }
    throw new AssertionError("Missing fixture in scan");
  }

  private Uri evidencePhoto(String name, String directory, byte[] contents) throws IOException {
    ContentResolver resolver = getTargetContext().getContentResolver();
    ContentValues values = new ContentValues();
    values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
    values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
    values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PhotoTidyTests/" + directory);
    values.put(MediaStore.Images.Media.IS_PENDING, 1);
    Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
    fixtures.add(uri);
    try (OutputStream out = resolver.openOutputStream(uri)) {
      out.write(contents);
    }
    values.clear();
    values.put(MediaStore.Images.Media.IS_PENDING, 0);
    resolver.update(uri, values, null, null);
    return uri;
  }

  private byte[] recompress(byte[] jpeg, boolean different) throws IOException {
    Bitmap source = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
    Bitmap reduced = Bitmap.createScaledBitmap(source, 1200, 800, true).copy(Bitmap.Config.ARGB_8888, true);
    if (different) {
      Canvas canvas = new Canvas(reduced);
      canvas.drawColor(Color.WHITE);
      Paint paint = new Paint();
      paint.setColor(Color.BLACK);
      canvas.drawRect(0, 0, 300, 800, paint);
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    reduced.compress(Bitmap.CompressFormat.JPEG, 35, out);
    return out.toByteArray();
  }

  private byte[] shiftCapture(byte[] jpeg) {
    Bitmap source = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
    Bitmap shifted = Bitmap.createBitmap(source.getWidth(), source.getHeight(), Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(shifted);
    canvas.drawColor(Color.rgb(225, 235, 210));
    canvas.drawBitmap(source, 14, 8, null);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    shifted.compress(Bitmap.CompressFormat.JPEG, 90, out);
    source.recycle();
    shifted.recycle();
    return out.toByteArray();
  }

  private void checkCrossGroupPreview() throws Exception {
    List<Photo.Group> groups = (List<Photo.Group>)field(main, "groups");
    check(groups.size() == 2, "two separate groups available to exercise cross-group paging");
    List<Photo> photos = (List<Photo>)field(main, "visiblePhotos");
    int boundary = groups.get(0).photos.size();
    Uri before = photos.get(boundary - 1).uri, after = photos.get(boundary).uri;
    ActivityMonitor monitor = addMonitor(PreviewActivity.class.getName(), null, false);
    runOnMainSync(() -> {
      try {
        invoke(main,"preview",new Class<?>[]{Photo.class, List.class},photos.get(boundary-1),photos);
      } catch (Exception e) { throw new RuntimeException(e); }
    });
    preview = (PreviewActivity)waitForMonitorWithTimeout(monitor, 10000);
    check(preview != null && before.equals(field(preview, "uri")), "results grid opens correct photo");
    ZoomImageView image = (ZoomImageView)field(preview, "image");
    waitUntil(() -> image.getDrawable() != null && image.getWidth() > 0, "first group original");
    int[] location = new int[2];
    image.getLocationOnScreen(location);
    int y = location[1] + image.getHeight()/2;
    gesture(location[0] + image.getWidth()*3/4, y, location[0] + image.getWidth()/4, y, 200);
    waitUntil(() -> after.equals(field(preview, "uri")), "horizontal swipe into next group");
    check(((TextView)field(preview, "title")).getText().toString().startsWith((boundary + 1) + " / "),
        "actual results playlist switches across groups with matching position label");
    closePreview();
  }

  private void acceptScan(byte[] still, ZoneId zone) throws Exception {
    long last = LocalDate.of(2022,12,31).atTime(23,59,59).atZone(zone).toInstant().toEpochMilli();
    long first = LocalDate.of(2023,1,1).atStartOfDay(zone).toInstant().toEpochMilli();
    byte[] original = datedJpeg(still, last);
    byte[] compressed = datedJpeg(recompress(still, false), last);
    byte[] different = datedJpeg(recompress(still, true), last);
    Uri a = evidencePhoto("same.jpg", "first", original);
    Uri b = evidencePhoto("same.jpg", "second", different);
    Uri copy = evidencePhoto("compressed.jpg", "first", compressed);
    Uri acrossYear = evidencePhoto("new-year.jpg", "first", datedJpeg(still, first));
    scan("2022", 0);
    List<Photo> scanned = (List<Photo>)field(main, "scanned");
    check(scanned.size() == 3 && scanned.stream().noneMatch(p -> p.uri.equals(acrossYear)),
        "Dec 31 23:59:59 included, Jan 1 00:00 excluded by MediaStore/scan");
    check(scanned.stream().filter(p -> "same.jpg".equals(p.name)).count() == 2,
        "same display name was preserved across folders");
    for (int level = 0; level < 3; level++) {
      if (level != 0) scan("2022", level);
      check(groupedTogether(a, copy) && !groupedTogether(a, b),
          "level " + level + " groups original and JPEG recompression, separates unrelated same-name photo");
    }
    String old = signature(copy);
    ContentResolver resolver = getTargetContext().getContentResolver();
    try (OutputStream out = resolver.openOutputStream(copy, "wt")) {
      out.write(different);
    }
    ContentValues updated = new ContentValues();
    updated.put(MediaStore.Images.Media.DATE_MODIFIED, System.currentTimeMillis() / 1000);
    updated.put(MediaStore.Images.Media.SIZE, different.length);
    resolver.update(copy, updated, null, null);
    Uri added = evidencePhoto("added.jpg", "first", original);
    Uri burst = evidencePhoto("burst.jpg", "first", datedJpeg(shiftCapture(still), last));
    scan("2022", 1);
    check(groupedTogether(a, burst), "slightly shifted follow-up frame groups at standard similarity");
    check(!signature(copy).equals(old) && !groupedTogether(a, copy) && groupedTogether(a, added),
        "changed content invalidates the cache and newly added photo is grouped");
    check(((List<?>)field(main,"groups")).stream().map(g -> (Photo.Group)g)
        .allMatch(g -> g.recommended != null && g.photos.contains(g.recommended)),
        "updated groups have valid recommendations");
    checkCrossGroupPreview();
    onMain(() -> {
      try {
        invoke(main, "changePeriod", new Class<?>[]{String.class}, "2023");
      } catch (Exception e) { throw new RuntimeException(e); }
    });
    waitUntil(() -> !(Boolean)field(main, "scanning"), "switching date triggers a fresh scan");
    onMain(() -> {});
    List<Photo> refreshed = (List<Photo>)field(main, "scanned");
    check(refreshed.stream().anyMatch(p -> p.uri.equals(acrossYear))
            && refreshed.stream().noneMatch(p -> p.uri.equals(a))
            && refreshed.size() == (Integer)field(main, "analyzedCount"),
        "switching year refreshes data and result count together");
    scan("1901", 1);
    check((Integer)field(main, "analyzedCount") == 0, "empty date range reports zero photos");
    evidencePhoto("broken.jpg", "first", new byte[]{(byte)0xff,(byte)0xd8,(byte)0xff,(byte)0xd9});
    java.util.concurrent.atomic.AtomicInteger skipToasts = new java.util.concurrent.atomic.AtomicInteger();
    getUiAutomation().setOnAccessibilityEventListener(event -> {
      if (event.getEventType() == android.view.accessibility.AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
          && event.getText().stream().anyMatch(text -> text.toString().contains("张无法读取的照片"))) {
        skipToasts.incrementAndGet();
      }
    });
    try {
      scan("all", 1);
      check((Integer)field(main, "skippedCount") >= 1, "broken JPEG is skipped without aborting the scan");
      waitUntil(() -> skipToasts.get() > 0, "scan completion surfaces a skip toast", 5000);
      check(skipToasts.get() == 1, "skipped photos surface once at scan completion");
      check(((View)field(main, "busyLabel")).getVisibility() == View.GONE
          && !((String)field(main, "notice")).contains("跳过"),
          "skip count leaves no banner on results or scan home");
      checkResultGridLayout();
    } finally {
      getUiAutomation().setOnAccessibilityEventListener(null);
    }
  }

  private void checkResultGridLayout() throws Exception {
    GridView grid = (GridView)field(main, "list");
    View root = (View)field(main, "root");
    waitUntil(() -> grid.getNumColumns() == 4 && grid.getChildCount() >= 8, "four-column grid");
    View first = grid.getChildAt(0), second = grid.getChildAt(1), lastInRow = grid.getChildAt(3);
    View nextRow = grid.getChildAt(4);
    int gap = ReviewUi.dp(getTargetContext(), 3);
    check(first.getWidth() == first.getHeight()
        && second.getLeft() - first.getRight() == gap
        && nextRow.getTop() - first.getBottom() == gap,
        "four square columns have 3 dp gaps in both directions");
    int leftMargin = grid.getLeft() + first.getLeft();
    int rightMargin = root.getWidth() - grid.getLeft() - lastInRow.getRight();
    check(Math.abs(leftMargin - rightMargin) <= 3, "first and last photos have equal screen margins");
    Thread.sleep(2300);
    screenshot("four-column-results.png");
  }

  private void gesture(int x1, int y1, int x2, int y2, long duration) {
    long down = SystemClock.uptimeMillis();
    for (int i = 0; i <= 12; i++) {
      SystemClock.sleep(Math.max(0, down + duration * i / 12 - SystemClock.uptimeMillis()));
      int action = i == 0 ? MotionEvent.ACTION_DOWN : i == 12 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
      MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
          x1 + (x2 - x1) * i / 12f, y1 + (y2 - y1) * i / 12f, 0);
      event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
      getUiAutomation().injectInputEvent(event, true);
      event.recycle();
    }
  }

  private void tapPreview(int x, int y) {
    long down = SystemClock.uptimeMillis();
    for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
      MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
      event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
      getUiAutomation().injectInputEvent(event, true);
      event.recycle();
    }
  }

  private void dragThumb(GridView grid, float fraction) throws Exception {
    RectF thumb = new RectF((RectF)field(grid, "thumb"));
    int[] location = new int[2];
    grid.getLocationOnScreen(location);
    gesture(location[0] + (int)thumb.centerX(), location[1] + (int)thumb.centerY(),
        location[0] + (int)thumb.centerX(), location[1] + (int)(grid.getHeight()*fraction), 420);
  }

  private void checkFastScroll() throws Exception {
    GridView grid = (GridView)field(main, "list");
    waitUntil(() -> grid.getChildCount() > 0, "large grid");
    dragThumb(grid, .5f);
    waitUntil(() -> Math.abs(grid.getFirstVisiblePosition() - grid.getCount()/2) < grid.getCount()/12,
        "drag reaches middle");
    Thread.sleep(300);
    int[] position = new int[2];
    grid.getLocationOnScreen(position);
    int center = position[0] + grid.getWidth() / 2;
    int before = grid.getFirstVisiblePosition();
    float previousThumb = ((RectF)field(grid, "thumb")).centerY();
    gesture(center, position[1] + grid.getHeight()*3/4,
        center, position[1] + grid.getHeight()/3, 400);
    waitUntil(() -> grid.getFirstVisiblePosition() > before, "ordinary photo-area scroll");
    waitUntil(() -> ((RectF)field(grid, "thumb")).centerY() > previousThumb,
        "thumb moves in the same direction as an ordinary swipe");
    check(true, "thumb tracks ordinary scroll");
    dragThumb(grid, 1f);
    waitUntil(() -> !grid.canScrollList(1) && grid.getLastVisiblePosition() == grid.getCount()-1,
        "drag reaches exact bottom");
    dragThumb(grid, 0f);
    waitUntil(() -> !grid.canScrollList(-1) && grid.getFirstVisiblePosition() == 0,
        "drag reaches exact top");
    check(true, "actual thumb drags reach middle, exact bottom and exact top");
  }

  private void waitForQueue() throws Exception {
    waitUntil(() -> Boolean.TRUE.equals(field(main,"reviewingQueue"))
        && !Boolean.TRUE.equals(field(main,"operating")), "review queue is loaded");
  }

  private void confirmFixtureTrash() throws Exception {
    android.view.accessibility.AccessibilityNodeInfo window = getUiAutomation().getRootInActiveWindow();
    if (window == null || !window.getPackageName().toString().contains("providers.media")) return;
    for (android.view.accessibility.AccessibilityNodeInfo positive : window.findAccessibilityNodeInfosByViewId("android:id/button1")) {
      if (positive.isEnabled() && positive.isClickable()) {
        TextView busy = (TextView)field(main, "busyLabel");
        check(busy.getVisibility() == View.GONE && busy.getText().length() == 0,
            "system confirmation has no redundant app banner");
        positive.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
        break;
      }
    }
  }

  private void checkQueuePosition() throws Exception {
    GridView grid = (GridView)field(main, "list");
    View badge = (View)field(main, "queueBadge");
    View bulk = (View)field(main, "selectAllQueue");
    Button delete = (Button)field(main, "cleanButton");
    List<Photo> photos = (List<Photo>)field(main, "visiblePhotos");
    Set<String> originalQueue = new HashSet<>(ReviewQueue.read(main));
    byte[] sample = jpeg();
    long date = System.currentTimeMillis();
    Set<String> disposable = new HashSet<>();
    for (int i = 0; i < 4; i++) {
      disposable.add(insert("queue-position-" + i + ".jpg", "image/jpeg", sample, date).toString());
    }

    try {
      ReviewQueue.write(main, disposable);
      waitUntil(() -> grid.getChildCount() > 0, "large grid is laid out");
      dragThumb(grid, .5f);
      waitUntil(() -> Math.abs(grid.getFirstVisiblePosition() - grid.getCount()/2) < grid.getCount()/12,
          "middle result row");
      onMain(() -> grid.scrollListBy(37));
      waitUntil(() -> grid.getChildAt(0) != null && grid.getChildAt(0).getTop() < grid.getPaddingTop(),
          "partially scrolled result row");
      int first = grid.getFirstVisiblePosition(), top = grid.getChildAt(0).getTop();
      int resultWidth = grid.getChildAt(0).getWidth();
      String anchor = photos.get(first).uri.toString();
      String next = photos.get(first + 1).uri.toString();

      onMain(() -> badge.performClick());
      waitForQueue();
      waitUntil(() -> grid.getChildCount() == 4 && grid.getNumColumns() == 4, "four queue tiles");
      check(grid.getChildAt(0).getWidth() == resultWidth
          && grid.getChildAt(3).getTop() == grid.getChildAt(0).getTop()
          && grid.getChildAt(1).getLeft() - grid.getChildAt(0).getRight() == ReviewUi.dp(getTargetContext(), 3),
          "queue uses four columns and identical tile sizing and spacing");
      check("取消全选".contentEquals(bulk.getContentDescription()), "bulk control reflects default selection");
      onMain(() -> bulk.performClick());
      check(!delete.isEnabled() && "全选待删除照片".contentEquals(bulk.getContentDescription()),
          "bulk control deselects every queued photo");
      android.graphics.drawable.Drawable circle = ((ImageButton)bulk).getDrawable();
      int iconSize = circle.getIntrinsicWidth();
      Bitmap icon = Bitmap.createBitmap(iconSize, iconSize, Bitmap.Config.ARGB_8888);
      onMain(() -> circle.draw(new Canvas(icon)));
      check(Color.alpha(icon.getPixel(iconSize / 2, iconSize / 2)) == 0
          && Color.alpha(icon.getPixel(iconSize / 2, Math.round(iconSize * .104f))) > 0,
          "unchecked bulk circle has a transparent center and visible outline");
      icon.recycle();
      ViewGroup tile = (ViewGroup)grid.getChildAt(0);
      onMain(() -> tile.getChildAt(tile.getChildCount()-1).performClick());
      check(((Set<?>)field(main,"queueSelection")).size() == 1
          && "全选待删除照片".contentEquals(bulk.getContentDescription()), "partial selection offers select all");
      onMain(() -> bulk.performClick());
      check(disposable.equals(field(main,"queueSelection"))
          && "取消全选".contentEquals(bulk.getContentDescription()), "bulk control selects all four disposable photos");

      onMain(() -> delete.performClick());
      waitUntil(() -> {
        if (!(Boolean)field(main,"operating")) return true;
        confirmFixtureTrash();
        return false;
      }, "system trash completes for the four disposable fixtures");
      check(ReviewQueue.read(main).isEmpty(), "only the disposable fixtures were cleared from the queue");
      onMain(() -> main.onBackPressed());
      waitUntil(() -> grid.getFirstVisiblePosition() == first && grid.getChildAt(0) != null
          && grid.getChildAt(0).getTop() == top, "same result row and pixel offset after confirmed cleanup");
      check(anchor.equals(photos.get(first).uri.toString()), "queue cleanup returns to the exact browsing position");

      onMain(() -> badge.performClick());
      waitForQueue();
      ReviewQueue.write(main, Collections.singleton(anchor));
      onMain(() -> main.onBackPressed());
      waitUntil(() -> grid.getFirstVisiblePosition() == first && grid.getChildAt(0) != null
          && grid.getChildAt(0).getTop() == top, "result offset after the anchor disappears");
      check(next.equals(photos.get(first).uri.toString()), "removed anchor falls back to its nearest surviving photo");
    } finally {
      ReviewQueue.write(main, originalQueue);
      onMain(() -> {
        try { invoke(main, "refresh", new Class<?>[]{}); }
        catch (Exception e) { throw new RuntimeException(e); }
      });
    }

    int previewIndex = grid.getCount() / 3;
    Photo previewPhoto = photos.get(previewIndex);
    ActivityMonitor monitor = addMonitor(PreviewActivity.class.getName(), null, false);
    runOnMainSync(() -> {
      try { invoke(main, "preview", new Class<?>[]{Photo.class,List.class}, previewPhoto, photos); }
      catch (Exception e) { throw new RuntimeException(e); }
    });
    preview = (PreviewActivity)waitForMonitorWithTimeout(monitor, 10000);
    check(preview != null, "large preview opens before queue navigation");
    PreviewActivity opened = preview;
    waitUntil(() -> previewPhoto.uri.equals(field(opened, "uri")), "preview photo becomes current");
    onMain(() -> ((View)uncheckedField(opened,"queueBadge")).performClick());
    preview = null;
    waitForQueue();
    onMain(() -> main.onBackPressed());
    waitUntil(() -> grid.getFirstVisiblePosition() <= previewIndex
        && grid.getLastVisiblePosition() >= previewIndex, "return to last previewed photo");
    check(!((Boolean)field(main,"reviewingQueue")), "queue opened from preview returns to its photo in the grid");
  }

  private void clearSyntheticBenchmarkFeatures() throws Exception {
    List<Photo> available = (List<Photo>)invoke(main, "queryPhotos",
        new Class<?>[]{ScanPeriod.class}, ScanPeriod.of("all", LocalDate.now(), ZoneId.systemDefault()));
    FeatureCache cache = (FeatureCache)field(main, "cache");
    android.database.sqlite.SQLiteDatabase db = cache.getWritableDatabase();
    db.beginTransaction();
    try {
      for (Photo photo : available) {
        if (photo.name != null && photo.name.matches("Scene[0-9]{3}-[0-9]{2}[.]jpg")) {
          db.delete("features", "uri=?", new String[]{photo.uri.toString()});
        }
      }
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
  }

  private void benchmark() throws Exception {
    clearSyntheticBenchmarkFeatures();
    long first = scan("all", 1);
    int count = (Integer)field(main,"analyzedCount");
    long warm = scan("all", 1);
    check(count >= 3000 && count == (Integer)field(main,"analyzedCount"), "large album size stable on warm repeat");
    report("album " + count + " readable, " + field(main,"skippedCount") + " skipped, first completed "
        + first + " ms, repeat " + warm + " ms");

    checkQueuePosition();
    checkFastScroll();
    onMain(() -> main.onBackPressed());
    clearSyntheticBenchmarkFeatures();
    long start = SystemClock.elapsedRealtime();
    runOnMainSync(() -> {
      try {
        invoke(main, "startScan", new Class<?>[]{});
      } catch (Exception e) { throw new RuntimeException(e); }
    });
    ProgressBar progress = (ProgressBar)field(main, "progress");
    waitUntil(() -> Boolean.TRUE.equals(field(main, "scanning"))
        && !progress.isIndeterminate() && progress.getProgress() >= 26, "scan has analyzed photos");
    long stop = SystemClock.elapsedRealtime();
    runOnMainSync(() -> ((Button)uncheckedField(main,"scanButton")).performClick());
    waitUntil(() -> !(Boolean)field(main,"scanning"), "stopped scan returns");
    onMain(() -> {});
    int partial = (Integer)field(main, "analyzedCount");
    check(partial > 0 && partial < count && (Boolean)field(main, "hasResults")
        && (Boolean)field(main, "results"), "stop opens results with only the photos analyzed so far");
    check(((List<?>)field(main,"groups")).size() > 0
        && ((TextView)field(main,"resultTitle")).getText().toString().contains("停止时已扫描 " + partial + " 张"),
        "stop preserves actual similarity groups and labels the analyzed count");
    report("stop after " + (stop-start) + " ms, partial results after "
        + (SystemClock.elapsedRealtime()-stop) + " ms, " + partial + " photos analyzed");
    scan("all", 1);
    check(count == (Integer)field(main, "analyzedCount") && !(Boolean)field(main, "stoppedResult"),
        "full rescan replaces the stopped result");
    stopBeforePhotoList(false);
    stopBeforePhotoList(true);
  }

  private void stopBeforePhotoList(boolean invalidateAccess) throws Exception {
    java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
    java.util.concurrent.ExecutorService worker =
        (java.util.concurrent.ExecutorService)field(main, "worker");
    worker.execute(() -> {
      try {
        release.await();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    });
    try {
      runOnMainSync(() -> {
        try {
          invoke(main, "startScan", new Class<?>[]{});
          if (invalidateAccess) invoke(main, "invalidateScanAccess", new Class<?>[]{});
          else ((Button)uncheckedField(main, "scanButton")).performClick();
        } catch (Exception e) {
          throw new RuntimeException(e);
        }
      });
    } finally {
      release.countDown();
    }
    waitUntil(() -> !(Boolean)field(main,"scanning"), "scan settled before analysis");
    onMain(() -> {});
    if (invalidateAccess) {
      check(!(Boolean)field(main, "hasResults") && ((List<?>)field(main,"groups")).isEmpty(),
          "access invalidation discards results instead of publishing a stopped scan");
    } else {
      check((Boolean)field(main, "results") && (Integer)field(main, "analyzedCount") == 0
          && "停止前还没有成功读取照片".contentEquals(((TextView)field(main,"emptyResults")).getText()),
          "stopping before analysis opens an explanatory empty result");
    }
  }

  private void profileHighResolution() throws Exception {
    for (String year : Arrays.asList("2024", "2025")) {
      int expected = year.equals("2024") ? 278 : 1500;
      List<Photo> fixtures = (List<Photo>)invoke(main, "queryPhotos",
          new Class<?>[]{ScanPeriod.class}, ScanPeriod.of(year, LocalDate.now(), ZoneId.systemDefault()));
      check(fixtures.size() == expected && fixtures.stream().allMatch(
          p -> p.width == 4032 && p.height == 3024 && p.name.startsWith("PerfPhoto-")),
          expected + " × 12 MP timestamps and MediaStore rows match");
      FeatureCache cache = (FeatureCache)field(main, "cache");
      android.database.sqlite.SQLiteDatabase db = cache.getWritableDatabase();
      db.beginTransaction();
      try {
        for (Photo photo : fixtures) db.delete("features", "uri=?", new String[]{photo.uri.toString()});
        db.setTransactionSuccessful();
      } finally {
        db.endTransaction();
      }
      long cold = scan(year, 2);
      int count = (Integer) field(main, "analyzedCount");
      long warm = scan(year, 2);
      check(count == expected && count == (Integer)field(main, "analyzedCount"),
          "loose scans both include all " + expected + " photos");
      long groupStart = SystemClock.elapsedRealtime();
      List<Photo> ready = (List<Photo>)field(main, "scanned");
      List<Photo.Group> groups = (List<Photo.Group>)invoke(main, "group",
          new Class<?>[]{List.class,int.class},ready,2);
      long regroup = SystemClock.elapsedRealtime() - groupStart;
      check(groups.stream().mapToInt(g -> g.photos.size()).sum() == expected,
          "loose similarity groups the expected set of JPEG variants");
      report(expected + " × 12 MP, loose: cold " + cold + " ms, warm " + warm
          + " ms, group only " + regroup + " ms");
    }
  }

  private void checkPlaybackTransitions(Uri live, Uri gif, Uri still) throws Exception {
    Intent playlist = new Intent(getTargetContext(), PreviewActivity.class).setData(live)
        .putParcelableArrayListExtra("group", new ArrayList<>(Arrays.asList(live, gif, still)))
        .putStringArrayListExtra("names", new ArrayList<>(Arrays.asList("motion", "gif", "still")))
        .putStringArrayListExtra("details", new ArrayList<>(Arrays.asList("motion", "gif", "still")))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    preview = (PreviewActivity)startActivitySync(playlist);
    PreviewActivity activity = preview;
    Button playback = (Button)field(activity,"playback");
    ImageView image = (ImageView)field(activity,"image");
    waitUntil(() -> field(activity,"clipFile") != null && image.getWidth() > 0,"initial motion page");
    List<String> wrongFrames = new ArrayList<>();
    View decor = activity.getWindow().getDecorView();
    ViewTreeObserver.OnPreDrawListener listener = () -> {
      Uri shown = (Uri)uncheckedField(activity,"uri");
      boolean visible = playback.getVisibility() == View.VISIBLE;
      if (visible == still.equals(shown)) wrongFrames.add(String.valueOf(visible));
      return true;
    };
    runOnMainSync(() -> decor.getViewTreeObserver().addOnPreDrawListener(listener));
    int[] location = new int[2];
    image.getLocationOnScreen(location);
    int y = location[1]+image.getHeight()/2;
    int end = location[0]+image.getWidth()*3/4, start = location[0]+image.getWidth()/4;
    Uri[] sequence = {gif, still, gif, live};
    for (int i=0; i<sequence.length; i++) {
      Uri target = sequence[i];
      if (i < 2) gesture(end,y,start,y,175);
      else gesture(start,y,end,y,175);
      waitUntil(() -> target.equals(field(activity,"uri")), "playback page " + i);
      onMain(() -> {});
      check((playback.getVisibility() == View.VISIBLE) == !still.equals(target),
          "playback visibility matches destination " + i);
    }
    runOnMainSync(() -> decor.getViewTreeObserver().removeOnPreDrawListener(listener));
    check(wrongFrames.isEmpty(), "zero rendered frames with incorrect playback visibility");
    closePreview();
  }

  private Object uncheckedField(Object target, String name) {
    try {
      return field(target, name);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }
  private byte[] asset(String path)throws Exception{try(InputStream in=getContext().getAssets().open(path);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}}
  private byte[] jpeg(){Bitmap bitmap=Bitmap.createBitmap(2400,1600,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(bitmap);c.drawColor(Color.rgb(225,235,210));Paint p=new Paint();
    for(int i=0;i<70;i++){p.setColor(Color.rgb(i*17%255,i*29%255,i*43%255));c.drawCircle((i*313)%2400,(i*137)%1600,30+i,p);}p.setColor(Color.BLACK);p.setTextSize(100);c.drawText("ORIGINAL 2400 x 1600",100,150,p);
    ByteArrayOutputStream out=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.JPEG,95,out);bitmap.recycle();return out.toByteArray();}
  private Photo photo(Uri uri,int sharpness){Photo p=new Photo();p.uri=uri;p.name="测试照片";p.date=System.currentTimeMillis();p.width=2400;p.height=1600;p.size=100000;p.feature=new Similarity.Feature();p.feature.sharpness=sharpness;p.feature.exposure=128;return p;}
  private Button findButton(View view,String label){if(view instanceof Button && label.contentEquals(((Button)view).getText()))return (Button)view;if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++){Button b=findButton(g.getChildAt(i),label);if(b!=null)return b;}}return null;}
  private void startPreview(Uri uri)throws Exception{
    Intent intent=new Intent(getTargetContext(),PreviewActivity.class).setData(uri).putExtra("name","test.jpg").putExtra("details","Regression fixture").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    preview=(PreviewActivity)startActivitySync(intent);waitUntil(()->((ImageView)field(preview,"image")).getDrawable()!=null,"original preview");
  }
  private void closePreview(){onMain(()->preview.finish());preview=null;}
  private void screenshot(String name)throws Exception{
    Bitmap shot=getUiAutomation().takeScreenshot();File dir=new File(getTargetContext().getExternalFilesDir(null),"test-evidence");dir.mkdirs();
    try(OutputStream out=new FileOutputStream(new File(dir,name))){shot.compress(Bitmap.CompressFormat.PNG,100,out);}shot.recycle();
  }
  @Override public void onStart(){
    Bundle result=new Bundle();int code=Activity.RESULT_CANCELED;
    try{
      if (!scanPreviewOnly) getUiAutomation().adoptShellPermissionIdentity("android.permission.READ_MEDIA_IMAGES");
      main=(MainActivity)startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      if (highResolution) {
        profileHighResolution();
        result.putString("stream","OK high-resolution profile\n");
        code=Activity.RESULT_OK;
        return;
      }
      if (benchmark) {
        benchmark();
        result.putString("stream","OK benchmark\n");
        code=Activity.RESULT_OK;
        return;
      }
      byte[] still=jpeg();ZoneId zone=ZoneId.systemDefault();long now=System.currentTimeMillis();
      Uri a=insert("a.jpg","image/jpeg",still,now),b=insert("b.jpg","image/jpeg",still,now),c=insert("c.jpg","image/jpeg",still,now),d=insert("d.jpg","image/jpeg",still,now);
      if (!scanPreviewOnly) {
      Photo.Group first=new Photo.Group(),second=new Photo.Group();first.photos.add(photo(a,100));first.photos.add(photo(b,60));second.photos.add(photo(c,100));second.photos.add(photo(d,50));first.recommend();second.recommend();
      check(first.pending.isEmpty()&&second.pending.isEmpty(),"scan recommendations start with zero selected");
      onMain(()->{try{List<Photo.Group> groups=(List<Photo.Group>)field(main,"groups");groups.add(first);groups.add(second);set(main,"results",true);invoke(main,"refresh",new Class<?>[]{});}catch(Exception e){throw new RuntimeException(e);}});
      check(!((Button)field(main,"cleanButton")).isEnabled(),"cleanup disabled until explicit selection");
      GridView grid = (GridView) field(main, "list");
      waitUntil(() -> grid.getChildCount() >= 2, "photo grid");
      onMain(() -> {
        ViewGroup tile = (ViewGroup) grid.getChildAt(1);
        tile.getChildAt(tile.getChildCount() - 1).performClick();
      });
      check(first.pending.size() == 1 && second.pending.isEmpty(), "grid selection affects only the tapped photo");
      List<Uri> submitted=(List<Uri>)invoke(main,"selection",new Class<?>[]{});
      check(submitted.size()==1&&submitted.get(0).equals(b),"cleanup submission contains only explicitly selected photo");
      screenshot("selection.png");
      first.toggle(first.recommended);
      check(first.pending.size() == 2, "both images in one group can be selected");
      check(((List<?>) invoke(main, "selection", new Class<?>[] {})).size() == 2,
          "submission includes every explicitly selected image in the group");
      first.toggle(first.recommended);
      first.toggle(first.photos.get(1));
      check(first.pending.isEmpty(), "individual photos can be deselected");
      onMain(() -> {
        first.toggle(first.photos.get(1));
        try { invoke(main, "submitSelection", new Class<?>[] {}); }
        catch (Exception e) { throw new RuntimeException(e); }
      });
      check(ReviewQueue.read(main).contains(b.toString()), "adding selected photo records it in the review queue");
      check(!((Boolean) field(main, "operating")), "adding to queue does not start system deletion");
      try (InputStream original = getTargetContext().getContentResolver().openInputStream(b)) {
        check(original != null && original.read() >= 0, "queued original remains readable");
      }
      Set<String> queued = ReviewQueue.read(main);
      queued.remove(b.toString());
      ReviewQueue.write(main, queued);
      first.pending.add(a.toString());first.photos.removeIf(p->p.uri.equals(a));first.pending.remove(a.toString());first.updateRecommendation();first.selectSuggestions();
      check(first.pending.isEmpty()&&first.recommended.uri.equals(b),"recommendation remains valid after original keeper removal");
      }
      for(int year=2023;year<=2025;year++){
        long capture = LocalDate.of(year,12,31).atTime(23,59,59).atZone(zone).toInstant().toEpochMilli();
        Uri dated=insert("year"+year+".jpg","image/jpeg",datedJpeg(still,capture),capture);
        ScanPeriod period=ScanPeriod.of(String.valueOf(year),LocalDate.now(),zone);
        List<Photo> selected=(List<Photo>)invoke(main,"queryPhotos",new Class<?>[]{ScanPeriod.class},period);
        check(selected.stream().anyMatch(p->p.uri.getLastPathSegment().equals(dated.getLastPathSegment())),"MediaStore fixed-year query includes "+year);
        check(selected.stream().noneMatch(p->p.uri.getLastPathSegment().equals(a.getLastPathSegment())),"MediaStore fixed-year query excludes current photo for "+year);
      }
      if (scanPreviewOnly) acceptScan(still, zone);
      onMain(()->{try{invoke(main,"changePeriod",new Class<?>[]{String.class},"month");}catch(Exception e){throw new RuntimeException(e);}});
      check(((List<?>)field(main,"groups")).isEmpty() || (Boolean)field(main,"hasResults"),
          "changing scan period clears previous results and can publish a refreshed scan");
      waitUntil(() -> !(Boolean)field(main,"scanning"), "date change completes");
      startPreview(a);
      Drawable drawable=((ImageView)field(preview,"image")).getDrawable();check(drawable.getIntrinsicWidth()==2400,"preview reads 2400px original instead of thumbnail");
      screenshot("original-preview.png");closePreview();
      Uri gif=insert("animated.gif","image/gif",asset("animated.gif"),now);startPreview(gif);
      waitUntil(()->field(preview,"animation")!=null,"GIF decode");check(!((AnimatedImageDrawable)field(preview,"animation")).isRunning(),"GIF waits for playback request");
      onMain(()->{try{((Button)field(preview,"playback")).performClick();}catch(Exception e){throw new RuntimeException(e);}});
      waitUntil(()->((AnimatedImageDrawable)field(preview,"animation")).isRunning(),"GIF starts");
      waitUntil(()->!((AnimatedImageDrawable)field(preview,"animation")).isRunning(),"GIF ends after one run");closePreview();
      ByteArrayOutputStream motion=new ByteArrayOutputStream();motion.write(still);motion.write(asset("motion.mp4"));motion.write("XIAOMI_TEST_TRAILER".getBytes("UTF-8"));
      Uri live=insert("MVIMG_motion.jpg","image/jpeg",motion.toByteArray(),now);startPreview(live);
      waitUntil(()->field(preview,"clipFile")!=null,"motion clip extraction");
      onMain(()->{try{((Button)field(preview,"playback")).performClick();}catch(Exception e){throw new RuntimeException(e);}});
      waitUntil(()->((VideoView)field(preview,"video")).isPlaying(),"motion clip playback");check(true,"embedded motion-photo video plays on Android");
      screenshot("motion-preview.png");
      waitUntil(()->field(preview,"video")==null && ((ImageView)field(preview,"image")).getVisibility()==View.VISIBLE,"motion playback returns to still");
      File clip = (File)field(preview, "clipFile");
      check(clip.getParentFile().equals(getTargetContext().getCacheDir()), "motion clip lives in private app cache");
      onMain(()->((Button)uncheckedField(preview,"playback")).performClick());
      waitUntil(()->field(preview,"video") != null,"repeated playback starts");
      check(clip.equals(field(preview, "clipFile")), "repeated playback reuses the same extracted clip");
      closePreview();
      waitUntil(() -> !clip.exists(), "closing preview removes extracted clip");
      if (scanPreviewOnly) {
        checkPlaybackTransitions(live, gif, a);
        Uri broken = evidencePhoto("broken-preview.jpg", "first", new byte[]{(byte)0xff,(byte)0xd8});
        Intent playlist = new Intent(getTargetContext(), PreviewActivity.class).setData(a)
            .putParcelableArrayListExtra("group", new ArrayList<>(Arrays.asList(a, broken, gif)))
            .putStringArrayListExtra("names", new ArrayList<>(Arrays.asList("still", "broken", "gif")))
            .putStringArrayListExtra("details", new ArrayList<>(Arrays.asList("2022 · 10 kB", "2023 · 2 B", "2024 · 20 kB")))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        preview = (PreviewActivity)startActivitySync(playlist);
        ZoomImageView image = (ZoomImageView)field(preview,"image");
        waitUntil(() -> image.getDrawable() != null && image.getWidth() > 0, "first playlist image");
        int[] location = new int[2];
        image.getLocationOnScreen(location);
        int x = location[0]+image.getWidth()/2, y = location[1]+image.getHeight()/2;
        tapPreview(x,y); Thread.sleep(80); tapPreview(x,y);
        waitUntil(() -> !image.isAtFit(), "double tap zooms in");
        Thread.sleep(350);
        tapPreview(x,y); Thread.sleep(80); tapPreview(x,y);
        waitUntil(image::isAtFit, "double tap resets zoom");
        check(true, "double tap enlarges preview and resets zoom");
        int from = location[0]+image.getWidth()*3/4, to = location[0]+image.getWidth()/4;
        gesture(from,y,to,y,180);
        TextView status = (TextView)field(preview,"status");
        TextView details = (TextView)field(preview,"details");
        waitUntil(() -> status.getVisibility() == View.VISIBLE && status.getText().toString().startsWith("无法读取照片"), "broken neighbor gets clear feedback");
        check(image.getDrawable() == null && "2023 · 2 B".contentEquals(details.getText()),
            "unreadable neighbor clears previous image and shows its own metadata");
        gesture(from,y,to,y,180);
        waitUntil(() -> field(preview,"animation") != null, "swipe past unreadable photo reaches GIF");
        check("2024 · 20 kB".contentEquals(details.getText())
            && ((Button)field(preview,"playback")).getVisibility() == View.VISIBLE,
            "new GIF metadata and playback match the current photo");
        closePreview();
      }
      result.putString("stream","OK "+passed.size()+" Android regression checks\n");code=Activity.RESULT_OK;
    }catch(Throwable e){StringWriter out=new StringWriter();e.printStackTrace(new PrintWriter(out));result.putString("stream",out.toString());}
    finally{
      if(preview!=null)closePreview();if(main!=null)onMain(()->main.finish());
      for(Uri uri:fixtures)try{getTargetContext().getContentResolver().delete(uri,null,null);}catch(Exception ignored){}
      if (!scanPreviewOnly) getUiAutomation().dropShellPermissionIdentity();finish(code,result);
    }
  }
}
