package com.may.phototidy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.GridView;

/** Keeps the fast-scroll handle visible while giving photos and the handle separate touch areas. */
final class FastPhotoGrid extends GridView {
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF thumb = new RectF();
  private boolean dragging;
  private long lastScroll;
  private float grabOffset;
  private int target = -1;
  private int appliedTarget = -1;
  private float dragFraction;
  private long lastSeek;
  private final Runnable applySeek = () -> seek(false);
  private ViewTreeObserver.OnPreDrawListener scrollRestore;

  FastPhotoGrid(Context context) {
    super(context);
    setVerticalScrollBarEnabled(false);
    setFastScrollEnabled(false);
  }

  void restoreScrollPosition(int position, int offset) {
    cancelScrollRestore();
    setSelection(position);
    scrollRestore =
        new ViewTreeObserver.OnPreDrawListener() {
          private boolean retried;

          @Override
          public boolean onPreDraw() {
            View anchor = getChildAt(position - getFirstVisiblePosition());
            if (anchor == null && !retried && isShown() && position < getCount()) {
              // A pending adapter update can take precedence over the first selection.
              retried = true;
              setSelection(position);
              return false;
            }
            cancelScrollRestore();
            if (anchor != null) scrollListBy(anchor.getTop() - getPaddingTop() - offset);
            return true;
          }
        };
    getViewTreeObserver().addOnPreDrawListener(scrollRestore);
  }

  private void cancelScrollRestore() {
    if (scrollRestore != null) {
      getViewTreeObserver().removeOnPreDrawListener(scrollRestore);
      scrollRestore = null;
    }
  }

  private int dp(float value) {
    return ReviewUi.dp(getContext(), value);
  }

  private int rowStride() {
    return getChildAt(0).getHeight() + getVerticalSpacing();
  }

  private int viewport() {
    return getHeight() - getPaddingTop() - getPaddingBottom();
  }

  private int scrollable() {
    int rows = (getCount() + getNumColumns() - 1) / getNumColumns();
    return Math.max(0, rows * rowStride() - getVerticalSpacing() - viewport());
  }

  private float scrollFraction() {
    if (!canScrollList(-1)) return 0;
    if (!canScrollList(1)) return 1;
    int firstRow = getFirstVisiblePosition() / getNumColumns();
    int offset = firstRow * rowStride() + getPaddingTop() - getChildAt(0).getTop();
    return Math.max(0f, Math.min(1f, (float) offset / scrollable()));
  }

  private boolean updateThumb() {
    if (getChildCount() == 0
        || getNumColumns() <= 0
        || viewport() <= dp(48)
        || (!canScrollList(1) && !canScrollList(-1))) return false;
    float track = viewport();
    float length = Math.min(track, Math.max(dp(44), track * track / (track + scrollable())));
    float top = getPaddingTop() + (dragging ? dragFraction : scrollFraction()) * (track - length);
    float center = getWidth() - getPaddingRight() / 2f;
    thumb.set(center - dp(2), top, center + dp(2), top + length);
    return true;
  }

  @Override
  protected void dispatchDraw(Canvas canvas) {
    super.dispatchDraw(canvas);
    if (!updateThumb()) return;
    boolean moving = android.os.SystemClock.uptimeMillis() - lastScroll < 700;
    paint.setColor(dragging ? ReviewUi.GREEN : moving ? 0xff778d81 : 0xffa4b4aa);
    canvas.drawRoundRect(thumb, dp(2), dp(2), paint);
  }

  @Override
  protected void onScrollChanged(int x, int y, int previousX, int previousY) {
    super.onScrollChanged(x, y, previousX, previousY);
    lastScroll = android.os.SystemClock.uptimeMillis();
    postInvalidateOnAnimation();
    postInvalidateDelayed(720);
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent event) {
    int action = event.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN
        && isEnabled()
        && updateThumb()
        && event.getX() >= getWidth() - getPaddingRight()
        && event.getY() >= thumb.top - dp(8)
        && event.getY() <= thumb.bottom + dp(8)) {
      dragging = true;
      target = appliedTarget = -1;
      lastSeek = 0;
      dragFraction = scrollFraction();
      grabOffset = Math.max(0, Math.min(thumb.height(), event.getY() - thumb.top));
      getParent().requestDisallowInterceptTouchEvent(true);
      invalidate();
      return true;
    }
    if (!dragging) return super.dispatchTouchEvent(event);
    if (getChildCount() > 0
        && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)) {
      float travel = getHeight() - getPaddingTop() - getPaddingBottom() - thumb.height();
      if (travel > 0) {
        float fraction =
            Math.max(0, Math.min(1, (event.getY() - grabOffset - getPaddingTop()) / travel));
        dragFraction = fraction;
        int columns = Math.max(1, getNumColumns());
        int lastRow = (getCount() - 1) / columns;
        int targetRow =
            fraction >= .999f
                ? lastRow
                : Math.min(lastRow, Math.round(fraction * scrollable() / rowStride()));
        target = targetRow * columns;
        if (action == MotionEvent.ACTION_MOVE) {
          removeCallbacks(applySeek);
          long remaining = 55 - (android.os.SystemClock.uptimeMillis() - lastSeek);
          if (remaining <= 0) seek(false);
          else postDelayed(applySeek, remaining);
        }
        invalidate();
      }
    }
    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
      removeCallbacks(applySeek);
      if (action == MotionEvent.ACTION_UP) seek(true);
      dragging = false;
      getParent().requestDisallowInterceptTouchEvent(false);
      invalidate();
    }
    return true;
  }

  private void seek(boolean finalPosition) {
    if (target < 0 || target == appliedTarget || (!dragging && !finalPosition)) return;
    appliedTarget = target;
    lastSeek = android.os.SystemClock.uptimeMillis();
    setSelection(target);
  }

  @Override
  protected void onDetachedFromWindow() {
    cancelScrollRestore();
    removeCallbacks(applySeek);
    dragging = false;
    super.onDetachedFromWindow();
  }
}
