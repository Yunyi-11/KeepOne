package com.may.phototidy;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.Gravity;
import android.widget.*;

final class ReviewUi {
  static final int BG = 0xfff7f8f4, INK = 0xff192a24, MUTED = 0xff52645c;
  static final int GREEN = 0xff245f4c, TINT = 0xffe5eee8, RED = 0xffa82c36;
  static final int NIGHT = 0xff101713, LIGHT = 0xfff3f8f4;

  enum Action {
    PRIMARY,
    SECONDARY,
    DANGER,
    DARK
  }

  enum Icon {
    BACK,
    DOWN,
    TICK,
    CHEVRON,
    EXTERNAL,
    PLAY,
    TRASH,
    CHECK,
    CIRCLE,
    OUTLINE_CIRCLE,
    MOTION,
    INFO,
    MENU,
    GLOBE,
    BROOM,
    BOOK,
    SHIELD,
    CODE,
    STORAGE
  }

  private ReviewUi() {}

  static int dp(Context context, float value) {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }

  static GradientDrawable surface(int color, int radius) {
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(color);
    shape.setCornerRadius(radius);
    return shape;
  }

  static RippleDrawable ripple(Context context, int color, int ink, int radius) {
    return new RippleDrawable(
        ColorStateList.valueOf((ink & 0xffffff) | 0x24000000),
        surface(color, dp(context, radius)),
        surface(Color.WHITE, dp(context, radius)));
  }

  static Button button(Context context, String label, Action action) {
    Button view = new Button(context);
    view.setText(label);
    view.setAllCaps(false);
    view.setTextSize(15);
    view.setGravity(Gravity.CENTER);
    view.setMinWidth(0);
    view.setMinimumWidth(0);
    view.setMinHeight(dp(context, 48));
    view.setMinimumHeight(dp(context, 48));
    view.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
    style(view, action);
    return view;
  }

  static void style(Button view, Action action) {
    int background =
        action == Action.PRIMARY
            ? GREEN
            : action == Action.DANGER ? RED : action == Action.DARK ? 0xff23342c : TINT;
    int foreground = action == Action.SECONDARY ? GREEN : Color.WHITE;
    int disabledBackground = action == Action.DARK ? 0xff23342c : 0xffebefeb;
    int[][] states = {{-android.R.attr.state_enabled}, {}};
    GradientDrawable disabled = surface(disabledBackground, dp(view.getContext(), 14));
    StateListDrawable content = new StateListDrawable();
    content.addState(states[0], disabled);
    content.addState(states[1], surface(background, dp(view.getContext(), 14)));
    view.setTextColor(new ColorStateList(states, new int[] {0xff64736a, foreground}));
    view.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf((foreground & 0xffffff) | 0x24000000), content, null));
    view.setStateListAnimator(null);
    view.setTypeface(null, Typeface.BOLD);
  }

  static ImageButton control(Context context, Icon icon, String description, int color) {
    ImageButton button = new ImageButton(context);
    button.setImageDrawable(glyph(context, icon, color, 24));
    button.setScaleType(ImageView.ScaleType.CENTER);
    button.setBackground(ripple(context, Color.TRANSPARENT, color, 24));
    button.setContentDescription(description);
    button.setTooltipText(description);
    button.setPadding(0, 0, 0, 0);
    return button;
  }

  static Drawable glyph(Context context, Icon icon, int color, int size) {
    int pixels = dp(context, size);
    return new Drawable() {
      final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

      @Override
      public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        canvas.save();
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(bounds.width() / 24f, bounds.height() / 24f);
        drawGlyph(canvas, paint, icon, color);
        canvas.restore();
      }

      @Override
      public int getIntrinsicWidth() {
        return pixels;
      }

      @Override
      public int getIntrinsicHeight() {
        return pixels;
      }

      @Override
      public void setAlpha(int alpha) {}

      @Override
      public void setColorFilter(ColorFilter filter) {}

      @Override
      public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
      }
    };
  }

  static void drawGlyph(Canvas c, Paint p, Icon icon, int color) {
    p.setColor(color);
    if (icon == Icon.MOTION) p.setShadowLayer(1.8f, 0f, 1f, 0xe6000000);
    else p.clearShadowLayer();
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(1.8f);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);
    switch (icon) {
      case BACK:
        path(c, p, 13, 5, 6, 12, 13, 19);
        c.drawLine(6, 12, 20, 12, p);
        break;
      case TICK:
        path(c, p, 5, 12, 10, 17, 19, 7);
        break;
      case CHEVRON:
        path(c, p, 9, 5, 16, 12, 9, 19);
        break;
      case DOWN:
        path(c, p, 6, 9, 12, 15, 18, 9);
        break;
      case EXTERNAL:
        path(c, p, 13, 6, 5, 6, 5, 20, 19, 20, 19, 12);
        path(c, p, 15, 4, 21, 4, 21, 10);
        c.drawLine(21, 4, 11, 14, p);
        break;
      case PLAY:
        p.setStyle(Paint.Style.FILL);
        path(c, p, 8, 5, 19, 12, 8, 19, 8, 5);
        break;
      case TRASH:
        path(c, p, 6, 7, 7, 21, 17, 21, 18, 7);
        c.drawLine(4, 7, 20, 7, p);
        path(c, p, 9, 7, 9, 4, 15, 4, 15, 7);
        c.drawLine(10, 11, 10, 17, p);
        c.drawLine(14, 11, 14, 17, p);
        break;
      case CHECK:
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(12, 12, 10.5f, p);
        p.setColor(Color.WHITE);
        p.setStyle(Paint.Style.STROKE);
        path(c, p, 7, 12, 10.5f, 15.5f, 17, 9);
        break;
      case CIRCLE:
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x99101914);
        c.drawCircle(12, 12, 10.5f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(color);
        c.drawCircle(12, 12, 9.5f, p);
        break;
      case OUTLINE_CIRCLE:
        c.drawCircle(12, 12, 9.5f, p);
        break;
      case MOTION:
        c.drawArc(3, 3, 21, 21, -80, 290, false, p);
        p.setStyle(Paint.Style.FILL);
        path(c, p, 10, 8, 16, 12, 10, 16, 10, 8);
        break;
      case INFO:
        c.drawCircle(12, 12, 9.2f, p);
        c.drawLine(12, 11, 12, 16.2f, p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(12, 7.6f, 1.15f, p);
        break;
      case MENU:
        c.drawLine(4.5f, 7, 19.5f, 7, p);
        c.drawLine(4.5f, 12, 19.5f, 12, p);
        c.drawLine(4.5f, 17, 19.5f, 17, p);
        break;
      case GLOBE:
        c.drawCircle(12, 12, 8.8f, p);
        c.drawLine(3.5f, 12, 20.5f, 12, p);
        c.drawOval(8.2f, 3.3f, 15.8f, 20.7f, p);
        break;
      case BROOM:
        c.drawLine(15.5f, 4.5f, 9.5f, 10.5f, p);
        path(c, p, 7.5f, 8.8f, 15.2f, 16.5f, 10.2f, 20, 4, 13.8f, 7.5f, 8.8f);
        break;
      case BOOK:
        path(c, p, 5, 5.5f, 10.5f, 5.5f, 12, 7, 13.5f, 5.5f, 19, 5.5f, 19, 18, 13.5f, 18, 12, 19.5f, 10.5f, 18, 5, 18, 5, 5.5f);
        c.drawLine(12, 7, 12, 19.5f, p);
        break;
      case SHIELD:
        path(c, p, 12, 3.8f, 19, 6.6f, 19, 12.2f, 12, 20.2f, 5, 12.2f, 5, 6.6f, 12, 3.8f);
        path(c, p, 9, 12, 11.2f, 14.2f, 15.4f, 10);
        break;
      case CODE:
        path(c, p, 8.5f, 8, 4.5f, 12, 8.5f, 16);
        path(c, p, 15.5f, 8, 19.5f, 12, 15.5f, 16);
        c.drawLine(13.5f, 6.5f, 10.5f, 17.5f, p);
        break;
      case STORAGE:
        c.drawRoundRect(4.5f, 5.5f, 19.5f, 11.5f, 2.5f, 2.5f, p);
        c.drawRoundRect(4.5f, 13.5f, 19.5f, 19.5f, 2.5f, 2.5f, p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(8, 8.5f, 1.1f, p);
        c.drawCircle(8, 16.5f, 1.1f, p);
        break;
    }
  }

  private static void path(Canvas canvas, Paint paint, float... points) {
    Path path = new Path();
    path.moveTo(points[0], points[1]);
    for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
    canvas.drawPath(path, paint);
  }
}
