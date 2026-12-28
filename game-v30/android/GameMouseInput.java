package com.casualtiesport.selfhost;

import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

/** 只观察游戏 Activity 收到的鼠标事件，原 MotionEvent 仍交给 Unity。 */
public final class GameMouseInput {
    private final MiddleButtonGuard guard = new MiddleButtonGuard();

    public void observe(MotionEvent event) {
        if (!event.isFromSource(InputDevice.SOURCE_MOUSE)) return;
        int action = event.getActionMasked();
        int buttons = event.getButtonState();
        int changed = action == MotionEvent.ACTION_BUTTON_PRESS || action == MotionEvent.ACTION_BUTTON_RELEASE
                ? event.getActionButton() : 0;
        boolean middle = (buttons & MotionEvent.BUTTON_TERTIARY) != 0;
        if (changed == MotionEvent.BUTTON_TERTIARY) middle = action == MotionEvent.ACTION_BUTTON_PRESS;
        guard.motion(event.getDeviceId(), event.getEventTime(), middle,
                ((buttons | changed) & (MotionEvent.BUTTON_BACK | MotionEvent.BUTTON_FORWARD)) != 0,
                action == MotionEvent.ACTION_CANCEL);
    }

    public boolean consume(KeyEvent event) {
        return event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() != KeyEvent.ACTION_MULTIPLE
                && guard.back(event.getDeviceId(), event.getEventTime(), event.getDownTime(),
                        event.getAction() == KeyEvent.ACTION_DOWN, event.isFromSource(InputDevice.SOURCE_MOUSE));
    }
}
