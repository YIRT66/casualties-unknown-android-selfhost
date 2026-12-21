package com.yirt66.cu.account;

import android.animation.*;
import android.os.Build;
import android.view.View;
import android.view.animation.PathInterpolator;

final class Motion {
  private static final PathInterpolator OUT = new PathInterpolator(.2f, .8f, .2f, 1f);

  static boolean enabled() {
    return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
  }

  static void enter(View view, int x, int y, int delay) {
    if (!enabled()) return;
    view.setAlpha(0f);
    view.setTranslationX(x);
    view.setTranslationY(y);
    view.animate().alpha(1f).translationX(0f).translationY(0f)
        .setStartDelay(delay).setDuration(240).setInterpolator(OUT).start();
  }

  static void press(View view) {
    if (!enabled()) return;
    StateListAnimator states = new StateListAnimator();
    states.addState(new int[] {android.R.attr.state_pressed}, scale(view, .965f, 85));
    states.addState(new int[0], scale(view, 1f, 160));
    view.setStateListAnimator(states);
  }

  private static Animator scale(View view, float target, int duration) {
    ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(view,
        PropertyValuesHolder.ofFloat(View.SCALE_X, target),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, target));
    a.setDuration(duration);
    a.setInterpolator(OUT);
    return a;
  }

  static void select(View view, int rise) {
    if (!enabled()) return;
    ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, 0f, -rise, 0f)
        .setDuration(290).start();
  }

  static void zoom(View image) {
    if (!enabled()) return;
    image.setScaleX(1.09f);
    image.setScaleY(1.09f);
    image.animate().scaleX(1f).scaleY(1f).setDuration(950).setInterpolator(OUT).start();
  }
}
