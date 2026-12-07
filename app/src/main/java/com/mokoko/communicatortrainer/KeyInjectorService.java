package com.mokoko.communicatortrainer;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import java.lang.reflect.Method;

/** Runs inside Shizuku's shell-level process, where sending real key presses is allowed. */
public class KeyInjectorService extends IKeyInjector.Stub {

    private Object inputManager;
    private Method injectMethod;

    public KeyInjectorService() {
        try {
            Class<?> c;
            try {
                c = Class.forName("android.hardware.input.InputManagerGlobal"); // Android 14+
            } catch (ClassNotFoundException e) {
                c = Class.forName("android.hardware.input.InputManager");
            }
            inputManager = c.getMethod("getInstance").invoke(null);
            injectMethod = c.getMethod("injectInputEvent", InputEvent.class, int.class);
        } catch (Exception ignored) {
            // injection unavailable; calls become no-ops
        }
    }

    @Override
    public void injectKey(int action, int keyCode, int metaState, long downTime) {
        if (injectMethod == null) return;
        KeyEvent ev = new KeyEvent(downTime, SystemClock.uptimeMillis(), action, keyCode, 0, metaState,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD);
        try {
            injectMethod.invoke(inputManager, ev, 0); // 0 = async
        } catch (Exception ignored) {
        }
    }

    @Override
    public void destroy() {
        System.exit(0);
    }
}
