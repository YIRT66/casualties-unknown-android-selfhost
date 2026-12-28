package com.yirt66.cu.furuwu;

import android.animation.*;
import android.os.Build;
import android.view.View;
import android.view.animation.PathInterpolator;

final class Motion {
  private static final PathInterpolator OUT = new PathInterpolator(.22f, .85f, .25f, 1f);

  static boolean enabled() {
    return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
  }

  static void enter(View view, int x, int y, int delay) {
    if (!enabled()) return;
    view.animate().cancel();
    view.setAlpha(.18f);
    view.setTranslationX(x);
    view.setTranslationY(y);
    view.animate().alpha(1f).translationX(0f).translationY(0f)
        .setStartDelay(delay).setDuration(x == 0 ? 285 : 355).setInterpolator(OUT).start();
  }

  static void press(View view) {
    if (!enabled()) return;
    StateListAnimator states = new StateListAnimator();
    states.addState(new int[] {android.R.attr.state_pressed}, scale(view, .975f, 90));
    states.addState(new int[0], scale(view, 1f, 310));
    view.setStateListAnimator(states);
  }

  private static Animator scale(View view, float target, int duration) {
    ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(view,
        PropertyValuesHolder.ofFloat(View.SCALE_X, target),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, target));
    a.setDuration(duration);
    a.setInterpolator(target == 1f ? new android.view.animation.OvershootInterpolator(.75f) : OUT);
    return a;
  }

  static void select(View view, int rise) {
    if (!enabled()) return;
    ObjectAnimator pulse = ObjectAnimator.ofPropertyValuesHolder(view,
        PropertyValuesHolder.ofFloat(View.SCALE_X, .95f, 1.045f, 1f),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, .95f, 1.045f, 1f));
    pulse.setDuration(325);
    pulse.start();
  }

  static void zoom(View image) {
    if (!enabled()) return;
    image.setScaleX(1.035f);
    image.setScaleY(1.035f);
    image.animate().scaleX(1f).scaleY(1f).setDuration(950).setInterpolator(OUT).start();
  }
}
