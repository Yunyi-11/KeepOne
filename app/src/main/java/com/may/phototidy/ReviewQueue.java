package com.may.phototidy;

import android.content.*;
import android.graphics.*;
import android.view.View;
import java.util.*;

final class ReviewQueue {
  static Set<String> read(Context context) {
    return new HashSet<>(prefs(context).getStringSet("photos", Collections.emptySet()));
  }

  static void write(Context context, Set<String> photos) {
    prefs(context).edit().putStringSet("photos", new HashSet<>(photos)).apply();
  }

  private static SharedPreferences prefs(Context context) {
    return context.getSharedPreferences("pending_review", Context.MODE_PRIVATE);
  }

  static final class Badge extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int color;
    private int count;

    Badge(Context context, int color) {
      super(context);
      this.color = color;
      setBackground(ReviewUi.ripple(context, Color.TRANSPARENT, color, 24));
      setFocusable(true);
    }

    void update(int count) {
      this.count = count;
      setContentDescription(getContext().getString(R.string.cd_queue_badge, count));
      invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      canvas.save();
      canvas.scale(getWidth() / 52f, getHeight() / 48f);
      canvas.save();
      canvas.translate(11, 13);
      ReviewUi.drawGlyph(canvas, paint, ReviewUi.Icon.TRASH, color);
      canvas.restore();
      if (count > 0) {
        String label = count > 99 ? "99+" : String.valueOf(count);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffce373b);
        float left = label.length() > 2 ? 25 : 31;
        canvas.drawRoundRect(left, 3, 51, 21, 9, 9, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(11);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(label, (left + 51) / 2, 16, paint);
      }
      canvas.restore();
    }
  }
}
