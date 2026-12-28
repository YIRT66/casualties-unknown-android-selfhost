package com.casualtiesport.selfhost;

/** 按输入设备及事件时间关联鼠标中键和兼容层额外合成的返回键。 */
final class MiddleButtonGuard {
    private static final long PAIR_MS = 180;
    private int mouse = -1, consumedDevice;
    private long lastMiddle, consumedDown;
    private boolean pressed, consumed;

    void motion(int device, long time, boolean middle, boolean side, boolean cancel) {
        if (device < 0) return;
        if (side || cancel) {
            if (mouse == device) {
                mouse = -1;
                pressed = false;
            }
            return;
        }
        if (middle || (pressed && device == mouse)) {
            mouse = device;
            lastMiddle = time;
            pressed = middle;
        }
    }

    boolean back(int device, long time, long downTime, boolean down, boolean mouseSource) {
        if (consumed && device == consumedDevice && downTime == consumedDown) {
            if (!down) consumed = false;
            return true;
        }
        if (!down || mouse < 0 || time < lastMiddle || time - lastMiddle > PAIR_MS) return false;
        // 鸿蒙可能把同一鼠标的附加返回按键标成键盘。虚拟返回只接受明确的鼠标来源。
        if (device != mouse && !(device < 0 && mouseSource)) return false;
        consumedDevice = device;
        consumedDown = downTime;
        consumed = true;
        mouse = -1;
        pressed = false;
        return true;
    }
}
