package com.may.phototidy;

import android.app.Activity;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.drawable.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;

/** Opens the original media, retaining animation and providing a zoomable full-screen still. */
public final class PreviewActivity extends Activity {
  private static boolean cleanedMotionCache;
  private final ExecutorService loader = Executors.newSingleThreadExecutor();
  private ZoomImageView image;
  private ImageView neighbor;
  private TextView details;
  private ArrayList<String> metadata;
  private final ExecutorService preloader = Executors.newSingleThreadExecutor();
  private Future<?> preloadTask;
  private Bitmap previous, next;
  private final ExecutorService motionReader = Executors.newFixedThreadPool(2);
  private final Map<Uri, Boolean> motionTypes = new HashMap<>();
  private final Set<Uri> probingMotion = new HashSet<>();
  private Uri waitingForMotion;
  private Runnable pageWhenMotionReady;
  private float touchX, touchY;
  private boolean panning, draggingUp, settling, pagingAllowed;
  private VideoView video;
  private FrameLayout media;
  private Button playback;
  private TextView status;
  private AnimatedImageDrawable animation;
  private File clipFile;
  private volatile boolean closed;
  private boolean playing;
  private Uri uri;
  private TextView title;
  private boolean queueEnabled;
  private ReviewQueue.Badge queueBadge;
  private ArrayList<Uri> group;
  private ArrayList<String> names;
  private int position;
  private Future<?> loadTask;
  private volatile int generation;
  private boolean playWhenReady, motionChecked;

  private int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  private Button button(String label) {
    return ReviewUi.button(this, label, ReviewUi.Action.DARK);
  }

  private void ui(Runnable action) {
    runOnUiThread(
        () -> {
          if (!closed && !isDestroyed()) action.run();
        });
  }

  @Override
  protected void attachBaseContext(Context newBase) {
    super.attachBaseContext(AppLocale.wrap(newBase));
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    uri = getIntent().getData();
    boolean hasPlaylist = getIntent().getBooleanExtra("playlist", false);
    if (uri == null && !hasPlaylist) {
      finish();
      return;
    }
    if (!cleanedMotionCache) {
      File[] stale =
          getCacheDir()
              .listFiles(
                  (dir, name) ->
                      name.startsWith("motion-source-") || name.startsWith("motion-preview-"));
      if (stale != null) for (File file : stale) file.delete();
      cleanedMotionCache = true;
    }
    group = getIntent().getParcelableArrayListExtra("group");
    metadata = getIntent().getStringArrayListExtra("details");
    names = getIntent().getStringArrayListExtra("names");
    position = state == null ? getIntent().getIntExtra("position", 0) : state.getInt("position");
    queueEnabled = getIntent().getBooleanExtra("queueEnabled", false);
    if (hasPlaylist) {
      group = new ArrayList<>();
      names = new ArrayList<>();
      metadata = new ArrayList<>();
      boolean hasMotionTypes = getIntent().getBooleanExtra("playlistMotionTypes", false);
      try (DataInputStream input =
          new DataInputStream(
              new BufferedInputStream(
                  new FileInputStream(new File(getCacheDir(), "review-playlist"))))) {
        int count = input.readInt();
        for (int i = 0; i < count; i++) {
          Uri entry = Uri.parse(input.readUTF());
          group.add(entry);
          names.add(input.readUTF());
          metadata.add(input.readUTF());
          if (hasMotionTypes) {
            int hint = input.readByte();
            if (hint >= 0) motionTypes.put(entry, hint == 1);
          }
        }
      } catch (IOException e) {
        Toast.makeText(this, R.string.toast_cannot_read_playlist, Toast.LENGTH_SHORT).show();
        finish();
        return;
      }
    }
    if (queueEnabled && state != null && group != null) {
      java.util.Set<String> queued = ReviewQueue.read(this);
      String current = state.getString("current");
      for (int i = group.size() - 1; i >= 0; i--) {
        if (!queued.contains(group.get(i).toString())) continue;
        group.remove(i);
        names.remove(i);
        metadata.remove(i);
      }
      int restored = current == null ? -1 : group.indexOf(Uri.parse(current));
      position = restored >= 0 ? restored : Math.min(position, group.size() - 1);
    }
    if (group != null && (group.isEmpty() || position < 0 || position >= group.size())) {
      finish();
      return;
    }
    getWindow().setStatusBarColor(ReviewUi.NIGHT);
    getWindow().setNavigationBarColor(ReviewUi.NIGHT);
    getWindow().getDecorView().setSystemUiVisibility(0);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setClipChildren(false);
    root.setBackgroundColor(ReviewUi.NIGHT);
    root.setPadding(dp(10), dp(8), dp(10), dp(8));
    setContentView(root);
    LinearLayout header = new LinearLayout(this);
    header.setGravity(Gravity.CENTER_VERTICAL);
    ImageButton back =
        ReviewUi.control(this, ReviewUi.Icon.BACK, getString(R.string.cd_back), ReviewUi.LIGHT);
    back.setOnClickListener(v -> finish());
    header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
    TextView name = title = new TextView(this);
    name.setTextColor(ReviewUi.LIGHT);
    name.setTextSize(14);
    name.setMaxLines(1);
    name.setGravity(Gravity.CENTER);
    name.setTypeface(null, android.graphics.Typeface.BOLD);
    header.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
    if (queueEnabled) {
      queueBadge = new ReviewQueue.Badge(this, ReviewUi.LIGHT);
      queueBadge.update(ReviewQueue.read(this).size());
      queueBadge.setOnClickListener(v -> openReviewQueue());
      header.addView(queueBadge, new LinearLayout.LayoutParams(dp(52), dp(48)));
    }
    root.addView(header);
    media = new FrameLayout(this);
    media.setClipChildren(false);
    root.addView(media, new LinearLayout.LayoutParams(-1, 0, 1));
    image = new ZoomImageView(this, this::settle, this::playOnce);
    media.addView(image, new FrameLayout.LayoutParams(-1, -1));
    neighbor = new ImageView(this);
    neighbor.setScaleType(ImageView.ScaleType.FIT_CENTER);
    neighbor.setVisibility(View.INVISIBLE);
    media.addView(neighbor, 0, new FrameLayout.LayoutParams(-1, -1));
    View gestures = new View(this);
    media.addView(gestures, new FrameLayout.LayoutParams(-1, -1));
    gestures.setOnTouchListener((v, event) -> handleGesture(event));
    status = new TextView(this);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    status.setTextColor(0xffd4dfd7);
    status.setPadding(dp(8), dp(8), dp(8), dp(8));
    status.setVisibility(View.GONE);
    root.addView(status);
    details = new TextView(this);
    details.setGravity(Gravity.CENTER);
    details.setTextColor(0xffd4dfd7);
    details.setPadding(0, dp(8), 0, dp(8));
    root.addView(details);
    LinearLayout controls = new LinearLayout(this);
    root.addView(controls);
    playback = button(getString(R.string.action_play));
    playback.setContentDescription(getString(R.string.cd_play_motion));
    playback.setVisibility(View.INVISIBLE);
    playback.setCompoundDrawablePadding(dp(8));
    playback.setCompoundDrawablesRelativeWithIntrinsicBounds(
        ReviewUi.glyph(this, ReviewUi.Icon.PLAY, ReviewUi.LIGHT, 18), null, null, null);
    controls.addView(playback, new LinearLayout.LayoutParams(0, -2, 1));
    playback.setOnClickListener(v -> playOnce());
    ImageButton gallery =
        ReviewUi.control(
            this,
            ReviewUi.Icon.EXTERNAL,
            getString(R.string.cd_open_in_gallery),
            ReviewUi.LIGHT);
    LinearLayout.LayoutParams galleryLayout = new LinearLayout.LayoutParams(dp(52), dp(48));
    galleryLayout.setMarginStart(dp(8));
    galleryLayout.gravity = Gravity.CENTER_VERTICAL;
    controls.addView(gallery, galleryLayout);
    gallery.setOnClickListener(v -> openGallery());
    if (getIntent().getBooleanExtra("restore", false)) {
      Button restore = button(getString(R.string.action_restore_photo));
      root.addView(restore);
      restore.setOnClickListener(
          v -> {
            setResult(RESULT_OK, new Intent().setData(uri));
            finish();
          });
    }
    showPhoto(position, null);
  }

  @Override
  protected void onSaveInstanceState(Bundle state) {
    state.putInt("position", position);
    if (uri != null) state.putString("current", uri.toString());
    super.onSaveInstanceState(state);
  }

  private boolean handleGesture(MotionEvent event) {
    if (settling) return true;
    int action = event.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN) {
      if (image.getDrawable() != null) {
        waitingForMotion = null;
        pageWhenMotionReady = null;
      }
      touchX = event.getX();
      touchY = event.getY();
      pagingAllowed = image.isAtFit();
    }
    if (event.getPointerCount() > 1) {
      pagingAllowed = false;
      resetSlide();
    }
    if (action == MotionEvent.ACTION_MOVE
        && queueEnabled
        && pagingAllowed
        && image.isAtFit()
        && !panning
        && image.getDrawable() != null) {
      float lift = touchY - event.getY();
      if (!draggingUp && lift > dp(10) && lift > Math.abs(event.getX() - touchX) * 1.4f) {
        draggingUp = true;
        cancelImageGesture(event);
        if (playing) stopVideo();
        if (animation != null && animation.isRunning()) animation.stop();
      }
      if (draggingUp) {
        float distance = Math.max(0, lift);
        float tilt = Math.min(12f, distance / dp(12));
        image.setTranslationX(distance * .48f);
        image.setTranslationY(-distance);
        image.setRotation(tilt);
        Bitmap upcoming = next != null ? next : position == group.size() - 1 ? previous : null;
        if (upcoming != null) {
          neighbor.setTranslationX(0);
          neighbor.setImageBitmap(upcoming);
          neighbor.setAlpha(Math.min(1f, .35f + distance / dp(260)));
          neighbor.setVisibility(View.VISIBLE);
        }
        return true;
      }
    }
    if (draggingUp && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
      boolean commit = action == MotionEvent.ACTION_UP && touchY - event.getY() > dp(70);
      settling = true;
      if (commit) neighbor.animate().alpha(1f).setDuration(220).start();
      image
          .animate()
          .translationX(commit ? image.getWidth() * 1.05f : 0)
          .translationY(commit ? -image.getHeight() * 1.2f : 0)
          .rotation(commit ? 20f : 0)
          .setDuration(commit ? 220 : 150)
          .withEndAction(
              () -> {
                if (commit) queueCurrent();
                resetSlide();
                settling = false;
              })
          .start();
      return true;
    }
    if (action == MotionEvent.ACTION_MOVE && pagingAllowed && image.isAtFit()) {
      float dx = event.getX() - touchX;
      float dy = event.getY() - touchY;
      Bitmap candidate = dx < 0 ? next : previous;
      if (candidate != null && (panning || Math.abs(dx) > dp(8) && Math.abs(dx) > Math.abs(dy))) {
        if (playing) stopVideo();
        if (animation != null && animation.isRunning()) animation.stop();
        panning = true;
        float width = image.getWidth();
        float offset = Math.max(-width, Math.min(width, dx));
        neighbor.setImageBitmap(candidate);
        neighbor.setVisibility(View.VISIBLE);
        image.setTranslationX(offset);
        neighbor.setTranslationX(offset + (dx < 0 ? width : -width));
      } else if (panning) resetSlide();
    }
    image.onTouchEvent(event);
    if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
        && !settling
        && panning) {
      settling = true;
      image.animate().translationX(0).setDuration(160).start();
      neighbor
          .animate()
          .translationX(image.getTranslationX() < 0 ? image.getWidth() : -image.getWidth())
          .setDuration(160)
          .withEndAction(
              () -> {
                resetSlide();
                settling = false;
              })
          .start();
    }
    return true;
  }

  private void cancelImageGesture(MotionEvent event) {
    MotionEvent cancel = MotionEvent.obtain(event);
    cancel.setAction(MotionEvent.ACTION_CANCEL);
    image.onTouchEvent(cancel);
    cancel.recycle();
  }

  private void openReviewQueue() {
    setResult(32, new Intent().putExtra("previewPhoto", uri == null ? null : uri.toString()));
    finish();
  }

  private void queueCurrent() {
    java.util.Set<String> queued = ReviewQueue.read(this);
    queued.add(uri.toString());
    ReviewQueue.write(this, queued);
    queueBadge.update(queued.size());
    if (group == null || group.size() <= 1) {
      openReviewQueue();
      return;
    }
    Bitmap adjacent = position + 1 < group.size() ? next : previous;
    group.remove(position);
    if (names != null) names.remove(position);
    if (metadata != null) metadata.remove(position);
    showPhoto(Math.min(position, group.size() - 1), adjacent);
  }

  private void resetSlide() {
    panning = false;
    draggingUp = false;
    image.setTranslationY(0);
    image.setRotation(0);
    neighbor.animate().cancel();
    neighbor.setAlpha(1f);
    image.setTranslationX(0);
    neighbor.setVisibility(View.INVISIBLE);
    neighbor.setImageDrawable(null);
  }

  private void settle(int direction) {
    Bitmap candidate = direction > 0 ? next : previous;
    if (!pagingAllowed
        || settling
        || group == null
        || position + direction < 0
        || position + direction >= group.size()) return;
    int destination = position + direction;
    if (!motionReady(destination, () -> settle(direction))) {
      resetSlide();
      return;
    }
    if (candidate == null) {
      resetSlide();
      showPhoto(destination, null);
      return;
    }
    settling = true;
    float end = -direction * image.getWidth();
    if (!panning || image.getTranslationX() * direction > 0) {
      neighbor.setTranslationX(-end);
    }
    neighbor.setImageBitmap(candidate);
    neighbor.setVisibility(View.VISIBLE);
    image.animate().translationX(end).setDuration(190).start();
    neighbor
        .animate()
        .translationX(0)
        .setDuration(190)
        .withEndAction(
            () -> {
              resetSlide();
              settling = false;
              showPhoto(destination, candidate);
            })
        .start();
  }

  private boolean motionReady(int index, Runnable continuation) {
    Uri source = group == null ? uri : group.get(index);
    if (motionTypes.containsKey(source)) return true;
    waitingForMotion = source;
    pageWhenMotionReady = continuation;
    requestMotion(source);
    return false;
  }

  private void requestMotion(Uri source) {
    if (motionTypes.containsKey(source) || !probingMotion.add(source)) return;
    motionReader.execute(
        () -> {
          Boolean result = MainActivity.probeMotion(getContentResolver(), source);
          if (result == null && !Thread.currentThread().isInterrupted()) {
            // When the provider only exposes a pipe, use the same private staging as playback.
            try {
              if (MotionPhoto.canContainClip(getContentResolver().getType(source))) {
                File clip = extractMotion(source, () -> closed);
                if (clip != null) {
                  clip.delete();
                  result = true;
                }
              }
            } catch (IOException | RuntimeException ignored) {
              // Unreadable items have no confirmed playback.
            }
          }
          boolean dynamic = Boolean.TRUE.equals(result);
          ui(
              () -> {
                probingMotion.remove(source);
                motionTypes.put(source, dynamic);
                if (!source.equals(waitingForMotion)) return;
                Runnable ready = pageWhenMotionReady;
                waitingForMotion = null;
                pageWhenMotionReady = null;
                ready.run();
              });
        });
  }

  private void preloadNeighbors(int token, int index) {
    if (preloadTask != null) preloadTask.cancel(true);
    previous = next = null;
    if (group == null || group.size() <= 1) return;
    Uri left = index > 0 ? group.get(index - 1) : null;
    Uri right = index + 1 < group.size() ? group.get(index + 1) : null;
    if (right != null) requestMotion(right);
    if (left != null) requestMotion(left);
    preloadTask =
        preloader.submit(
            () -> {
              for (int direction : new int[] {1, -1}) {
                Uri target = direction > 0 ? right : left;
                if (target == null || token != generation) continue;
                try {
                  Bitmap bitmap =
                      ImageDecoder.decodeBitmap(
                          ImageDecoder.createSource(getContentResolver(), target),
                          (decoder, info, source) -> {
                            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                            double scale = Math.min(1, 1280.0 / Math.max(w, h));
                            decoder.setTargetSize(
                                Math.max(1, (int) (w * scale)), Math.max(1, (int) (h * scale)));
                          });
                  ui(
                      () -> {
                        if (token != generation) return;
                        if (direction > 0) next = bitmap;
                        else previous = bitmap;
                      });
                } catch (IOException | RuntimeException ignored) {
                  // An unavailable photo has no preview to slide into.
                }
              }
            });
  }

  private void showPhoto(int index, Bitmap placeholder) {
    if (group != null && (index < 0 || index >= group.size())) return;
    if (!motionReady(index, () -> showPhoto(index, placeholder))) {
      if (image.getDrawable() == null) {
        status.setText(R.string.status_loading_photo);
        status.setVisibility(View.VISIBLE);
      }
      return;
    }
    if (loadTask != null) loadTask.cancel(true);
    int token = ++generation;
    if (animation != null) animation.stop();
    animation = null;
    stopVideo();
    if (clipFile != null) clipFile.delete();
    clipFile = null;
    playWhenReady = false;
    position = index;
    if (group != null) uri = group.get(position);
    boolean dynamic = Boolean.TRUE.equals(motionTypes.get(uri));
    motionChecked = !dynamic;
    playback.setVisibility(dynamic ? View.VISIBLE : View.INVISIBLE);
    image.setImageBitmap(placeholder);
    String name = names != null ? names.get(position) : getIntent().getStringExtra("name");
    title.setText(
        group != null && group.size() > 1
            ? (position + 1) + " / " + group.size()
            : getString(R.string.title_photo_preview));
    title.setContentDescription(
        getString(R.string.cd_preview_title_format, title.getText(), name == null ? "" : name));
    details.setText(
        metadata == null ? getIntent().getStringExtra("details") : metadata.get(position));
    if (image.getDrawable() == null) {
      status.setText(R.string.status_loading_photo);
      status.setVisibility(View.VISIBLE);
    } else {
      status.setVisibility(View.GONE);
    }
    preloadNeighbors(token, position);
    Uri source = uri;
    image.setContentDescription(
        name == null || name.isEmpty() ? getString(R.string.cd_photo) : name);
    loadTask = loader.submit(() -> loadOriginal(source, dynamic, token));
  }

  private void loadOriginal(Uri uri, boolean dynamic, int token) {
    try {
      ImageDecoder.Source source = ImageDecoder.createSource(getContentResolver(), uri);
      Drawable drawable =
          ImageDecoder.decodeDrawable(
              source,
              (decoder, info, src) -> {
                int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                // Decode from the source at native resolution where memory permits, never from a
                // thumbnail.
                long budget = Math.min(20_000_000L, Runtime.getRuntime().maxMemory() / 20);
                double scale = Math.min(1, Math.sqrt((double) budget / ((long) width * height)));
                if (scale < 1)
                  decoder.setTargetSize(
                      Math.max(1, (int) (width * scale)), Math.max(1, (int) (height * scale)));
              });
      ui(
          () -> {
            if (token != generation) return;
            image.setImageDrawable(drawable);
            status.setVisibility(View.GONE);
            if (drawable instanceof AnimatedImageDrawable) {
              animation = (AnimatedImageDrawable) drawable;
              animation.setRepeatCount(0);

              if (playWhenReady) playOnce();
            }
          });
      if (dynamic && !(drawable instanceof AnimatedImageDrawable) && !closed)
        loadMotionClip(uri, token);
    } catch (Exception | OutOfMemoryError e) {
      ui(
          () -> {
            if (token == generation) {
              image.setImageDrawable(null);
              status.setText(R.string.status_cannot_read_photo);
              status.setVisibility(View.VISIBLE);
              finishMotionCheck(getString(R.string.toast_cannot_read_original));
            }
          });
    }
  }

  private void loadMotionClip(Uri uri, int token) {
    File extracted = null;
    try {
      if (closed
          || token != generation
          || Thread.currentThread().isInterrupted()
          || !MotionPhoto.canContainClip(getContentResolver().getType(uri))) return;
      extracted = extractMotion(uri, () -> closed || token != generation);
      if (extracted == null) return;
      try (MediaMetadataRetriever retriever = new MediaMetadataRetriever()) {
        retriever.setDataSource(extracted.getAbsolutePath());
        if (!"yes".equals(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)))
          throw new IOException("No video track");
      }
      File ready = extracted;
      extracted = null;
      runOnUiThread(
          () -> {
            if (closed || isDestroyed() || token != generation) {
              ready.delete();
              return;
            }
            motionChecked = true;
            clipFile = ready;
            if (playWhenReady) playOnce();
          });
    } catch (Exception ignored) {
      // Leave the still available when its embedded clip cannot be played.
    } finally {
      ui(
          () -> {
            if (token == generation && clipFile == null) {
              String message = getString(R.string.status_cannot_play_motion);
              status.setText(message);
              status.setVisibility(View.VISIBLE);
              finishMotionCheck(message);
            }
          });
      if (extracted != null) extracted.delete();
    }
  }

  private File extractMotion(Uri uri, java.util.function.BooleanSupplier cancelled)
      throws IOException {
    ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(uri, "r");
    if (fd == null) return null;
    try (ParcelFileDescriptor.AutoCloseInputStream input =
        new ParcelFileDescriptor.AutoCloseInputStream(fd)) {
      if (fd.getStatSize() > 0) return extractMotion(input.getChannel(), cancelled);
    }

    // A pipe has no seekable file descriptor. Stage it in private cache when needed.
    File source = File.createTempFile("motion-source-", ".tmp", getCacheDir());
    try {
      try (InputStream input = getContentResolver().openInputStream(uri);
          OutputStream output = new FileOutputStream(source)) {
        if (input == null) return null;
        byte[] buffer = new byte[65536];
        long copied = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
          if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) return null;
          copied += read;
          if (copied > 256L * 1024 * 1024) return null;
          output.write(buffer, 0, read);
        }
      }
      try (FileInputStream input = new FileInputStream(source)) {
        return extractMotion(input.getChannel(), cancelled);
      }
    } finally {
      source.delete();
    }
  }

  private File extractMotion(
      java.nio.channels.FileChannel source, java.util.function.BooleanSupplier cancelled)
      throws IOException {
    MotionPhoto.Clip clip = MotionPhoto.find(source);
    if (clip == null || clip.length > 256L * 1024 * 1024 || cancelled.getAsBoolean()) return null;
    File output = File.createTempFile("motion-preview-", ".mp4", getCacheDir());
    try {
      MotionPhoto.extract(source, clip, output);
      return output;
    } catch (IOException | RuntimeException e) {
      output.delete();
      throw e;
    }
  }

  private void showPlaybackMessage(String message) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
  }

  private void finishMotionCheck(String message) {
    motionChecked = true;
    if (playWhenReady) showPlaybackMessage(message);
    playWhenReady = false;
  }

  private void playOnce() {
    if (animation != null) {
      if (!animation.isRunning()) animation.start();
      return;
    }
    if (clipFile == null) {
      if (playback.getVisibility() != View.VISIBLE) return;
      if (motionChecked) showPlaybackMessage(getString(R.string.toast_motion_unreadable));
      else {
        playWhenReady = true;
        showPlaybackMessage(getString(R.string.toast_loading_motion));
      }
      return;
    }
    if (playing) return;
    playing = true;
    playWhenReady = false;
    VideoView current = new VideoView(this);
    video = current;
    int token = generation;
    current.setOnPreparedListener(
        player -> {
          if (video != current || token != generation) return;
          player.setLooping(false);
          current.start();
        });
    current.setOnCompletionListener(
        player -> {
          if (video == current && token == generation) stopVideo();
        });
    current.setOnErrorListener(
        (player, what, extra) -> {
          if (video == current && token == generation) {
            stopVideo();
            showPlaybackMessage(getString(R.string.toast_motion_play_error));
          }
          return true;
        });
    image.setVisibility(View.INVISIBLE);
    // Put the fresh playback surface below the gesture view.
    media.addView(
        current, media.getChildCount() - 1, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    current.setVideoPath(clipFile.getAbsolutePath());
    current.start();
  }

  private void stopVideo() {
    playing = false;
    VideoView previous = video;
    video = null;
    if (previous != null) {
      previous.stopPlayback();
      media.removeView(previous);
    }
    image.setVisibility(View.VISIBLE);
  }

  private void openGallery() {
    if (uri == null) return;
    try {
      String mime = getContentResolver().getType(uri);
      Intent view =
          new Intent(Intent.ACTION_VIEW)
              .setDataAndType(uri, mime == null ? "image/*" : mime)
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      view.setClipData(ClipData.newRawUri("photo", uri));
      startActivity(Intent.createChooser(view, getString(R.string.chooser_open_original)));
    } catch (ActivityNotFoundException e) {
      showPlaybackMessage(getString(R.string.toast_no_gallery_app));
    } catch (SecurityException e) {
      showPlaybackMessage(getString(R.string.toast_permission_changed));
    }
  }

  @Override
  protected void onStop() {
    playWhenReady = false;
    if (animation != null) {
      animation.stop();
      playing = false;
    } else if (playing) stopVideo();
    super.onStop();
  }

  @Override
  protected void onDestroy() {
    closed = true;
    loader.shutdownNow();
    preloader.shutdownNow();
    motionReader.shutdownNow();
    if (animation != null) animation.stop();
    if (video != null) stopVideo();
    if (clipFile != null) clipFile.delete();
    if (isFinishing() && getIntent().getBooleanExtra("playlist", false)) {
      new File(getCacheDir(), "review-playlist").delete();
    }
    super.onDestroy();
  }
}
