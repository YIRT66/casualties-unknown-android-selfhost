package com.yirt66.cu.account;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;

/** Selection follows the actual child bounds even on narrow screens. */
final class Dock extends LinearLayout {
  private final Shell screen;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private float position = -1;
  private ValueAnimator slide;

  Dock(Shell screen) {
    super(screen);
    this.screen = screen;
    setOrientation(HORIZONTAL);
    setWillNotDraw(false);
  }

  void moveTo(int index) {
    if (slide != null) slide.cancel();
    if (position < 0 || position == index || !Motion.enabled()) {
      position = index;
      invalidate();
      return;
    }
    slide = ValueAnimator.ofFloat(position, index);
    slide.setDuration(290);
    slide.setInterpolator(new PathInterpolator(.18f, .83f, .2f, 1f));
    slide.addUpdateListener(
        a -> {
          position = (float) a.getAnimatedValue();
          invalidate();
        });
    slide.start();
  }

  @Override
  protected void onDraw(Canvas c) {
    super.onDraw(c);
    if (getChildCount() == 0 || position < 0) return;
    float step = (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) getChildCount();
    float left =
        getPaddingLeft()
            + step
                * (getLayoutDirection() == LAYOUT_DIRECTION_RTL
                    ? getChildCount() - 1 - position
                    : position);
    float r = screen.dp(19);
    paint.setColor(screen.soft);
    c.drawRoundRect(
        left, getPaddingTop(), left + step, getHeight() - getPaddingBottom(), r, r, paint);
    paint.setColor(screen.LILAC);
    c.drawRoundRect(
        left + step * .38f,
        getPaddingTop(),
        left + step * .62f,
        getPaddingTop() + screen.dp(2),
        r,
        r,
        paint);
  }

  @Override
  protected void onDetachedFromWindow() {
    if (slide != null) slide.cancel();
    super.onDetachedFromWindow();
  }
}
