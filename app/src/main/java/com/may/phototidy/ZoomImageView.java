package com.may.phototidy;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.ImageView;

final class ZoomImageView extends ImageView {
  private final Matrix transform = new Matrix();
  private final ScaleGestureDetector scaleDetector;
  private final GestureDetector gestures;
  private boolean multiTouch;
  private float downX, downY;
  private final java.util.function.IntConsumer swipe;
  private float zoom = 1, offsetX, offsetY, fit = 1;

  ZoomImageView(Context context, java.util.function.IntConsumer swipe, Runnable play) {
    super(context);
    this.swipe = swipe;
    setScaleType(ScaleType.MATRIX);
    scaleDetector =
        new ScaleGestureDetector(
            context,
            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
              @Override
              public boolean onScale(ScaleGestureDetector detector) {
                float previous = zoom;
                zoom = Math.max(1, Math.min(8, zoom * detector.getScaleFactor()));
                float ratio = zoom / previous;
                offsetX = detector.getFocusX() - (detector.getFocusX() - offsetX) * ratio;
                offsetY = detector.getFocusY() - (detector.getFocusY() - offsetY) * ratio;
                update();
                return true;
              }
            });
    gestures =
        new GestureDetector(
            context,
            new GestureDetector.SimpleOnGestureListener() {
              @Override
              public boolean onDown(android.view.MotionEvent event) {
                return true;
              }

              @Override
              public void onLongPress(MotionEvent event) {
                if (!multiTouch) play.run();
              }

              @Override
              public boolean onDoubleTap(android.view.MotionEvent event) {
                if (zoom > 1.1f) reset();
                else {
                  zoom = 3;
                  offsetX = event.getX() - (event.getX() - offsetX) * 3;
                  offsetY = event.getY() - (event.getY() - offsetY) * 3;
                  update();
                }
                return true;
              }

              @Override
              public boolean onScroll(
                  android.view.MotionEvent first,
                  android.view.MotionEvent last,
                  float dx,
                  float dy) {
                if (!scaleDetector.isInProgress()) {
                  offsetX -= dx;
                  offsetY -= dy;
                  update();
                }
                return true;
              }
            });
  }

  @Override
  public void setImageDrawable(Drawable drawable) {
    super.setImageDrawable(drawable);
    reset();
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldW, int oldH) {
    super.onSizeChanged(w, h, oldW, oldH);
    reset();
  }

  private void reset() {
    if (getDrawable() == null || getWidth() == 0 || getHeight() == 0) return;
    zoom = 1;
    fit =
        Math.min(
            (float) getWidth() / Math.max(1, getDrawable().getIntrinsicWidth()),
            (float) getHeight() / Math.max(1, getDrawable().getIntrinsicHeight()));
    offsetX = (getWidth() - getDrawable().getIntrinsicWidth() * fit) / 2;
    offsetY = (getHeight() - getDrawable().getIntrinsicHeight() * fit) / 2;
    update();
  }

  private void update() {
    if (getDrawable() == null) return;
    float width = getDrawable().getIntrinsicWidth() * fit * zoom;
    float height = getDrawable().getIntrinsicHeight() * fit * zoom;
    offsetX =
        width <= getWidth()
            ? (getWidth() - width) / 2
            : Math.max(getWidth() - width, Math.min(0, offsetX));
    offsetY =
        height <= getHeight()
            ? (getHeight() - height) / 2
            : Math.max(getHeight() - height, Math.min(0, offsetY));
    transform.setScale(fit * zoom, fit * zoom);
    transform.postTranslate(offsetX, offsetY);
    setImageMatrix(transform);
  }

  boolean isAtFit() {
    return zoom <= 1.01f;
  }

  @Override
  public boolean onTouchEvent(android.view.MotionEvent event) {
    int action = event.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN) {
      multiTouch = false;
      downX = event.getX();
      downY = event.getY();
    }
    if (event.getPointerCount() > 1) multiTouch = true;
    scaleDetector.onTouchEvent(event);
    gestures.onTouchEvent(event);
    if (action == MotionEvent.ACTION_UP && !multiTouch && zoom <= 1.01f) {
      float dx = event.getX() - downX;
      float dy = event.getY() - downY;
      if (Math.abs(dx) > getResources().getDisplayMetrics().density * 48
          && Math.abs(dx) > Math.abs(dy) * 1.4f) {
        swipe.accept(dx < 0 ? 1 : -1);
      }
    }
    return true;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }
}
