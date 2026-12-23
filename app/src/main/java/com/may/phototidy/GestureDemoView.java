package com.may.phototidy;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Lightweight looping gesture illustration for the Instructions screen. */
final class GestureDemoView extends View {
  private static final int CARD_BG = 0xffffffff;
  private static final int CARD_ALT = 0xffdce8e0;
  private static final int MOUNTAIN_FAR = 0xff7da695;
  private static final int MOUNTAIN_NEAR = 0xff2f6657;
  private static final int SUN = 0xffdfb262;
  private static final int TOUCH_FILL = 0xcc245f4c;
  private static final int TOUCH_RING = 0x55245f4c;
  private static final int BADGE_RED = 0xffce373b;

  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF rect = new RectF();
  private final Path path = new Path();
  private ValueAnimator animator;
  private float phase;
  private int step;

  GestureDemoView(Context context) {
    super(context);
  }

  void setStep(int step) {
    this.step = step;
    phase = 0f;
    if (animator != null) {
      animator.setDuration(step == 2 ? 3200 : 2400);
      animator.cancel();
      animator.start();
    }
    invalidate();
  }

  void start() {
    if (animator == null) {
      animator = ValueAnimator.ofFloat(0f, 1f);
      animator.setRepeatCount(ValueAnimator.INFINITE);
      animator.setInterpolator(new LinearInterpolator());
      animator.addUpdateListener(
          a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
          });
    }
    animator.setDuration(step == 2 ? 3200 : 2400);
    if (!animator.isRunning()) animator.start();
  }

  void stop() {
    if (animator != null) animator.cancel();
  }

  @Override
  protected void onDetachedFromWindow() {
    stop();
    super.onDetachedFromWindow();
  }

  @Override
  protected void onDraw(Canvas c) {
    super.onDraw(c);
    float w = getWidth();
    float h = getHeight();
    if (w <= 0 || h <= 0) return;

    float d = getResources().getDisplayMetrics().density;
    // Soft sage rounded stage matching the app theme.
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(ReviewUi.TINT);
    rect.set(0, 0, w, h);
    c.drawRoundRect(rect, 20 * d, 20 * d, paint);

    // Subtle phone frame silhouette inside the stage.
    float phoneW = Math.min(w * 0.56f, h * 0.62f);
    float phoneH = phoneW * 1.24f;
    float px = (w - phoneW) / 2f;
    float py = (h - phoneH) / 2f;

    paint.setColor(0xfffcfdfb);
    rect.set(px, py, px + phoneW, py + phoneH);
    c.drawRoundRect(rect, 18 * d, 18 * d, paint);

    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(1.5f * d);
    paint.setColor(0x22192a24);
    c.drawRoundRect(rect, 18 * d, 18 * d, paint);
    paint.setStyle(Paint.Style.FILL);

    c.save();
    path.reset();
    rect.set(px + 2 * d, py + 2 * d, px + phoneW - 2 * d, py + phoneH - 2 * d);
    path.addRoundRect(rect, 16 * d, 16 * d, Path.Direction.CW);
    c.clipPath(path);

    if (step == 0) drawSwipeHorizontal(c, px, py, phoneW, phoneH, d);
    else if (step == 1) drawSwipeUp(c, px, py, phoneW, phoneH, d);
    else drawTapTrash(c, px, py, phoneW, phoneH, d);

    c.restore();
  }

  private void drawSwipeHorizontal(
      Canvas c, float px, float py, float pw, float ph, float d) {
    float cardW = pw * 0.68f;
    float cardH = ph * 0.62f;
    float cy = py + (ph - cardH) / 2f;
    float baseX = px + (pw - cardW) / 2f;

    // Smooth ease-in-out slide left, pause, slide back.
    float t = easeInOut(phase < 0.45f ? phase / 0.45f : phase < 0.55f ? 1f : (1f - phase) / 0.45f);
    float offset = -t * (cardW + pw * 0.14f);

    drawMiniPhoto(c, baseX + offset, cy, cardW, cardH, d, true);
    drawMiniPhoto(c, baseX + offset + cardW + pw * 0.14f, cy, cardW, cardH, d, false);

    // Touch indicator gliding horizontally.
    float touchX = px + pw * (0.72f - 0.44f * t);
    float touchY = py + ph * 0.72f;
    float touchAlpha = (phase > 0.05f && phase < 0.95f) ? 1f : 0.4f;
    drawTouch(c, touchX, touchY, d, touchAlpha, 0f);
  }

  private void drawSwipeUp(Canvas c, float px, float py, float pw, float ph, float d) {
    float cardW = pw * 0.66f;
    float cardH = ph * 0.6f;
    float cx = px + (pw - cardW) / 2f;
    float cy = py + (ph - cardH) / 2f + ph * 0.05f;

    // Next photo waiting calmly underneath.
    drawMiniPhoto(c, cx, cy, cardW, cardH, d, false);

    // Active card lifts upward, tilts slightly, and fades out.
    float raw = Math.min(1f, Math.max(0f, (phase - 0.12f) / 0.58f));
    float t = easeInOut(raw);
    float alpha = phase > 0.78f ? (1f - (phase - 0.78f) / 0.22f) : 1f;

    c.save();
    float pivotX = cx + cardW / 2f;
    float pivotY = cy + cardH / 2f;
    c.translate(t * pw * 0.22f, -t * ph * 0.85f);
    c.rotate(t * 14f, pivotX, pivotY);
    paint.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, 1f - t * 0.7f))));
    drawMiniPhoto(c, cx, cy, cardW, cardH, d, true);
    paint.setAlpha(255);
    c.restore();

    // Small trash badge at top right pulses when the card lifts away.
    float pulse = (phase > 0.52f && phase < 0.76f) ? 1.18f : 1f;
    drawMiniTrashBadge(c, px + pw - 22 * d, py + 20 * d, d, pulse, phase > 0.52f ? 1 : 0);

    // Touch indicator gliding upward.
    float touchY = py + ph * (0.76f - 0.42f * t);
    float touchAlpha = (phase > 0.08f && phase < 0.72f) ? 1f : Math.max(0f, 1f - raw) * alpha;
    drawTouch(c, px + pw * 0.5f, touchY, d, touchAlpha, 0f);
  }

  private void drawTapTrash(Canvas c, float px, float py, float pw, float ph, float d) {
    // Phase 0.00 - 0.36: Results header with trash badge, tap the trash icon.
    // Phase 0.36 - 0.50: Smooth crossfade into the Pending Delete review screen.
    // Phase 0.50 - 0.90: Checked 4-column grid + bottom Withdraw / red Delete button, tap Delete.
    float toQueue = easeInOut((phase - 0.34f) / 0.16f);

    if (toQueue < 1f) {
      int alpha = Math.round(255 * (1f - toQueue));
      c.saveLayerAlpha(px, py, px + pw, py + ph, alpha);

      // Header bar with trash badge in top right.
      paint.setColor(0xffeaf1ec);
      c.drawRect(px, py, px + pw, py + 34 * d, paint);

      // Mini 4-column results grid.
      float pad = 8 * d;
      float gap = 3 * d;
      float tile = (pw - pad * 2 - gap * 3) / 4f;
      for (int row = 0; row < 3; row++) {
        for (int col = 0; col < 4; col++) {
          float x = px + pad + col * (tile + gap);
          float y = py + 42 * d + row * (tile + gap);
          paint.setColor((row + col) % 2 == 0 ? 0xffcfe0d6 : 0xffdfeae3);
          rect.set(x, y, x + tile, y + tile);
          c.drawRoundRect(rect, 3 * d, 3 * d, paint);
        }
      }

      float bx = px + pw - 20 * d;
      float by = py + 17 * d;
      float pulse = (phase > 0.22f && phase < 0.36f) ? 1.18f : 1f;
      drawMiniTrashBadge(c, bx, by, d, pulse, 2);

      // Tap ripple on the top-right trash icon.
      if (phase > 0.10f && phase < 0.38f) {
        float ripple = phase > 0.22f ? (phase - 0.22f) / 0.16f : 0f;
        drawTouch(c, bx, by, d, 1f, ripple);
      }

      c.restore();
    }

    if (toQueue > 0f) {
      int alpha = Math.round(255 * toQueue);
      c.saveLayerAlpha(px, py, px + pw, py + ph, alpha);

      // Pending Delete header bar (back arrow + title bar).
      paint.setColor(0xfff7f8f4);
      c.drawRect(px, py, px + pw, py + 34 * d, paint);
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeWidth(1.6f * d);
      paint.setColor(ReviewUi.INK);
      paint.setStrokeCap(Paint.Cap.ROUND);
      paint.setStrokeJoin(Paint.Join.ROUND);
      float ax = px + 14 * d;
      float ay = py + 17 * d;
      path.reset();
      path.moveTo(ax + 4 * d, ay - 4 * d);
      path.lineTo(ax - 1 * d, ay);
      path.lineTo(ax + 4 * d, ay + 4 * d);
      c.drawPath(path, paint);
      c.drawLine(ax - 1 * d, ay, ax + 7 * d, ay, paint);
      paint.setStyle(Paint.Style.FILL);

      // Short header title placeholder bar.
      paint.setColor(0x55192a24);
      rect.set(px + 28 * d, py + 14 * d, px + 76 * d, py + 20 * d);
      c.drawRoundRect(rect, 3 * d, 3 * d, paint);

      // Small 4-column grid of staged photos with green check dots.
      float pad = 8 * d;
      float gap = 3 * d;
      float tile = (pw - pad * 2 - gap * 3) / 4f;
      for (int col = 0; col < 3; col++) {
        float x = px + pad + col * (tile + gap);
        float y = py + 42 * d;
        paint.setColor(col == 1 ? 0xffc3d8cb : 0xffd5e4db);
        rect.set(x, y, x + tile, y + tile);
        c.drawRoundRect(rect, 3 * d, 3 * d, paint);
        // Green check circle matching actual selection badge.
        float cx = x + tile - 5.5f * d;
        float cy = y + 5.5f * d;
        paint.setColor(ReviewUi.GREEN);
        c.drawCircle(cx, cy, 4 * d, paint);
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * d);
        path.reset();
        path.moveTo(cx - 1.8f * d, cy);
        path.lineTo(cx - 0.3f * d, cy + 1.5f * d);
        path.lineTo(cx + 2 * d, cy - 1.4f * d);
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
      }

      // Secondary Withdraw button (matches actual Pending Delete layout).
      float btnX = px + 10 * d;
      float btnW = pw - 20 * d;
      float withdrawY = py + ph - 52 * d;
      paint.setColor(ReviewUi.TINT);
      rect.set(btnX, withdrawY, btnX + btnW, withdrawY + 19 * d);
      c.drawRoundRect(rect, 7 * d, 7 * d, paint);

      // Primary red Delete button.
      float deleteY = py + ph - 28 * d;
      boolean tappingDelete = phase > 0.66f && phase < 0.84f;
      paint.setColor(tappingDelete ? 0xff8f242d : ReviewUi.RED);
      rect.set(btnX, deleteY, btnX + btnW, deleteY + 20 * d);
      c.drawRoundRect(rect, 7 * d, 7 * d, paint);

      // White placeholder label inside red Delete button.
      paint.setColor(0xe6ffffff);
      rect.set(px + pw * 0.34f, deleteY + 8 * d, px + pw * 0.66f, deleteY + 12 * d);
      c.drawRoundRect(rect, 2 * d, 2 * d, paint);

      // Touch indicator tapping the red Delete button.
      if (phase > 0.56f && phase < 0.90f) {
        float ripple = phase > 0.66f ? (phase - 0.66f) / 0.24f : 0f;
        drawTouch(c, px + pw * 0.5f, deleteY + 10 * d, d, 1f, ripple);
      }

      c.restore();
    }
  }

  private void drawMiniPhoto(
      Canvas c, float x, float y, float w, float h, float d, boolean primary) {
    paint.setColor(primary ? CARD_BG : CARD_ALT);
    rect.set(x, y, x + w, y + h);
    c.drawRoundRect(rect, 10 * d, 10 * d, paint);

    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(1.2f * d);
    paint.setColor(0x1f192a24);
    c.drawRoundRect(rect, 10 * d, 10 * d, paint);
    paint.setStyle(Paint.Style.FILL);

    float pad = 7 * d;
    float ix = x + pad;
    float iy = y + pad;
    float iw = w - pad * 2;
    float ih = h - pad * 2 - 10 * d;

    paint.setColor(primary ? 0xffe8f0eb : 0xffd2e0d7);
    rect.set(ix, iy, ix + iw, iy + ih);
    c.drawRoundRect(rect, 6 * d, 6 * d, paint);

    // Warm sun dot.
    paint.setColor(SUN);
    c.drawCircle(ix + iw * (primary ? 0.72f : 0.65f), iy + ih * 0.30f, iw * 0.11f, paint);

    // Far hill.
    paint.setColor(MOUNTAIN_FAR);
    path.reset();
    path.moveTo(ix + iw * 0.38f, iy + ih);
    path.lineTo(ix + iw * 0.68f, iy + ih * 0.56f);
    path.lineTo(ix + iw, iy + ih * 0.85f);
    path.lineTo(ix + iw, iy + ih);
    path.close();
    c.drawPath(path, paint);

    // Near hill.
    paint.setColor(MOUNTAIN_NEAR);
    path.reset();
    path.moveTo(ix, iy + ih);
    path.lineTo(ix + iw * 0.36f, iy + ih * 0.52f);
    path.lineTo(ix + iw * 0.76f, iy + ih);
    path.close();
    c.drawPath(path, paint);

    // Subtle caption bar.
    paint.setColor(0x28192a24);
    rect.set(ix, iy + ih + 5 * d, ix + iw * 0.58f, iy + ih + 8.5f * d);
    c.drawRoundRect(rect, 2 * d, 2 * d, paint);
  }

  private void drawMiniTrashBadge(
      Canvas c, float cx, float cy, float d, float scale, int count) {
    c.save();
    c.translate(cx, cy);
    c.scale(scale, scale);
    c.translate(-12 * d, -12 * d);
    c.scale(d, d);
    ReviewUi.drawGlyph(c, paint, ReviewUi.Icon.TRASH, ReviewUi.INK);
    if (count > 0) {
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(BADGE_RED);
      c.drawCircle(20f, 5f, 5.2f, paint);
    }
    c.restore();
  }

  private void drawTouch(
      Canvas c, float x, float y, float d, float alpha, float ripple) {
    if (alpha <= 0.01f) return;
    paint.setStyle(Paint.Style.FILL);
    if (ripple > 0f) {
      paint.setColor(TOUCH_RING);
      paint.setAlpha(Math.round(130 * (1f - ripple)));
      c.drawCircle(x, y, (11f + ripple * 16f) * d, paint);
    }
    paint.setColor(TOUCH_RING);
    paint.setAlpha(Math.round(90 * alpha));
    c.drawCircle(x, y, 13 * d, paint);
    paint.setColor(TOUCH_FILL);
    paint.setAlpha(Math.round(215 * alpha));
    c.drawCircle(x, y, 7.5f * d, paint);
    paint.setAlpha(255);
  }

  private static float easeInOut(float x) {
    x = Math.max(0f, Math.min(1f, x));
    return x * x * (3f - 2f * x);
  }
}
