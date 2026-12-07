package com.mokoko.communicatortrainer;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.IBinder;
import android.os.SystemClock;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import rikka.shizuku.Shizuku;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

public class KeyboardService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    static final String PREFS = "settings";
    // Communicator screen is 1080 x 1200 (width / height)
    static final float SCREEN_ASPECT = 1080f / 1200f;
    // Approximate physical keyboard width of the Communicator, estimated from its 78.6 mm body
    static final float KEYBOARD_MM = 72f;

    // Keyboard drawing units (see KeyboardView): 945 wide, 75 top gap + 535 keys + 25 bottom margin
    static final float KB_UNITS_W = 945f, KB_UNITS_H = 635f;

    /** Default visible screen height: everything above the keyboard. */
    static float autoScreenPct(int w, int h, int navBottom, float kbSize) {
        float panel = KB_UNITS_H * (w * kbSize / KB_UNITS_W);
        return Math.max(0.25f, Math.min(0.85f, (h - navBottom - panel) / h));
    }

    /** Default keyboard width as a fraction of the display width (real size where it fits). */
    static float autoKbSize(int w, float xdpi) {
        float px = KEYBOARD_MM / 25.4f * xdpi;
        return Math.max(0.5f, Math.min(0.96f, px / w));
    }

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private KeyboardView view;
    private SharedPreferences prefs;
    private int screenWidth;
    private int visibleHeight;

    // Real key presses through Shizuku (optional)
    private volatile IKeyInjector injector;
    private Shizuku.UserServiceArgs userArgs;
    private boolean bound;
    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            injector = IKeyInjector.Stub.asInterface(binder);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            injector = null;
        }
    };
    private final Shizuku.OnBinderReceivedListener binderReceived = this::updateInjector;
    private final Shizuku.OnBinderDeadListener binderDead = () -> {
        injector = null;
        bound = false;
    };

    SharedPreferences prefs() { return prefs; }

    @Override
    protected void onServiceConnected() {
        wm = getSystemService(WindowManager.class);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(this);

        userArgs = new Shizuku.UserServiceArgs(
                new ComponentName(getPackageName(), KeyInjectorService.class.getName()))
                .daemon(false)
                .processNameSuffix("keys")
                .debuggable(false)
                .version(1);
        Shizuku.addBinderReceivedListenerSticky(binderReceived);
        Shizuku.addBinderDeadListener(binderDead);

        view = new KeyboardView(this);
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        wm.addView(view, lp);
        applyLayout();
    }

    void applyLayout() {
        if (view == null) return;
        WindowMetrics m = wm.getCurrentWindowMetrics();
        Rect b = m.getBounds();
        int navBottom = m.getWindowInsets()
                .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;

        if (b.width() > b.height()) { // landscape: the Communicator is portrait only
            view.setVisibility(View.GONE);
            return;
        }
        view.setVisibility(View.VISIBLE);

        float pct = prefs.getFloat("screen_pct", -1f);
        if (pct < 0) {
            float kbSize = prefs.getFloat("kb_size", -1f);
            if (kbSize < 0) kbSize = autoKbSize(b.width(), getResources().getDisplayMetrics().xdpi);
            pct = autoScreenPct(b.width(), b.height(), navBottom, kbSize);
        }
        screenWidth = b.width();
        visibleHeight = Math.round(b.height() * pct);

        boolean on = prefs.getBoolean("enabled", true);
        if (on) {
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = Math.max(1, b.height() - visibleHeight - navBottom);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = 0;
            lp.y = visibleHeight;
        } else {
            int size = dp(36);
            lp.width = size;
            lp.height = size;
            lp.gravity = Gravity.BOTTOM | Gravity.END;
            lp.x = dp(4);
            lp.y = navBottom + dp(4);
        }
        view.setOffMode(!on);
        wm.updateViewLayout(view, lp);
        view.relayout();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if ("real_keys".equals(key)) updateInjector();
        else applyLayout();
    }

    static boolean shizukuReady() {
        try {
            return Shizuku.pingBinder()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private void updateInjector() {
        if (prefs == null) return;
        boolean want = prefs.getBoolean("real_keys", false);
        try {
            if (want && !bound && shizukuReady()) {
                Shizuku.bindUserService(userArgs, conn);
                bound = true;
            } else if (!want && bound) {
                Shizuku.unbindUserService(userArgs, conn, true);
                bound = false;
                injector = null;
            }
        } catch (Throwable ignored) {
            // Shizuku not running; keys fall back to accessibility typing
        }
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyLayout();
    }

    @Override
    public void onDestroy() {
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        Shizuku.removeBinderReceivedListener(binderReceived);
        Shizuku.removeBinderDeadListener(binderDead);
        if (bound) {
            try { Shizuku.unbindUserService(userArgs, conn, true); } catch (Throwable ignored) { }
            bound = false;
        }
        if (view != null && wm != null) {
            wm.removeView(view);
            view = null;
        }
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }

    void setOn(boolean on) {
        prefs.edit().putBoolean("enabled", on).apply();
    }

    void openSettings() {
        launch(new Intent(this, SettingsActivity.class));
    }

    // ---- text editing on the focused field ----

    private AccessibilityNodeInfo field() {
        AccessibilityNodeInfo n = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (n == null || !n.isEditable()) return null;
        n.refresh(); // cached text can be stale right after the previous key, which made each key replace the last
        return n;
    }

    private static String textOf(AccessibilityNodeInfo n) {
        CharSequence t = n.getText();
        if (t == null) return "";
        if (n.isShowingHintText()) {
            // Some apps leave this flag on after typing; only treat it as empty if the text really is the hint
            CharSequence hint = n.getHintText();
            if (hint == null || hint.toString().contentEquals(t)) return "";
        }
        return t.toString();
    }

    private static int[] selectionOf(AccessibilityNodeInfo n, int len) {
        int s = n.getTextSelectionStart();
        int e = n.getTextSelectionEnd();
        if (s < 0 || e < 0 || s > len || e > len) { s = len; e = len; }
        return new int[] { Math.min(s, e), Math.max(s, e) };
    }

    private static void setSelection(AccessibilityNodeInfo n, int start, int end) {
        Bundle a = new Bundle();
        a.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start);
        a.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end);
        n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, a);
    }

    private static void replace(AccessibilityNodeInfo n, String text, int cursor) {
        Bundle a = new Bundle();
        a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a);
        setSelection(n, cursor, cursor);
    }

    // ---- real key presses (Shizuku mode) ----

    private static final int CTRL = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
    private static final int META = KeyEvent.META_META_ON | KeyEvent.META_META_LEFT_ON;
    private static final int ALT = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;

    private boolean inject(int action, int code, int meta, long downTime) {
        IKeyInjector i = injector;
        if (i == null) return false;
        try {
            i.injectKey(action, code, meta, downTime);
            return true;
        } catch (Exception e) {
            injector = null;
            return false;
        }
    }

    /** Press a key, optionally while holding one modifier key. */
    private boolean press(int code, int meta, int modifierKey) {
        if (injector == null || code == 0) return false;
        long t = SystemClock.uptimeMillis();
        if (modifierKey != 0) inject(KeyEvent.ACTION_DOWN, modifierKey, meta, t);
        inject(KeyEvent.ACTION_DOWN, code, meta, t);
        inject(KeyEvent.ACTION_UP, code, meta, t);
        if (modifierKey != 0) return inject(KeyEvent.ACTION_UP, modifierKey, 0, t);
        return true;
    }

    private boolean typeKeys(String s) {
        if (injector == null) return false;
        KeyEvent[] evs = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(s.toCharArray());
        if (evs == null) return false;
        for (KeyEvent ev : evs) {
            if (!inject(ev.getAction(), ev.getKeyCode(), ev.getMetaState(), ev.getDownTime())) return false;
        }
        return true;
    }

    private static int keyCodeFor(char c) {
        if (c >= 'a' && c <= 'z') return KeyEvent.KEYCODE_A + (c - 'a');
        if (c == '.') return KeyEvent.KEYCODE_PERIOD;
        return 0;
    }

    /** Alt + key: a real Alt combination in Shizuku mode, otherwise just the character. */
    void altKey(char c, String fallback) {
        if (!press(keyCodeFor(c), ALT, KeyEvent.KEYCODE_ALT_LEFT)) type(fallback);
    }

    // ---- typing ----

    void type(String s) {
        if (typeKeys(s)) return;
        AccessibilityNodeInfo n = field();
        if (n == null) return;
        String cur = textOf(n);
        int[] sel = selectionOf(n, cur.length());
        replace(n, cur.substring(0, sel[0]) + s + cur.substring(sel[1]), sel[0] + s.length());
    }

    void backspace() {
        if (press(KeyEvent.KEYCODE_DEL, 0, 0)) return;
        AccessibilityNodeInfo n = field();
        if (n == null) return;
        String cur = textOf(n);
        int[] sel = selectionOf(n, cur.length());
        int start = sel[0];
        if (sel[0] == sel[1]) {
            if (start == 0) return;
            start = cur.offsetByCodePoints(start, -1);
        }
        replace(n, cur.substring(0, start) + cur.substring(sel[1]), start);
    }

    void enter() {
        if (press(KeyEvent.KEYCODE_ENTER, 0, 0)) return;
        AccessibilityNodeInfo n = field();
        if (n == null) return;
        if (!n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) {
            type("\n");
        }
    }

    /** ctrl + letter. Shizuku mode: any real Ctrl combo. Otherwise: a = select all, c = copy, x = cut, v = paste. */
    void ctrl(char c) {
        if (press(keyCodeFor(c), CTRL, KeyEvent.KEYCODE_CTRL_LEFT)) return;
        AccessibilityNodeInfo n = field();
        if (n == null) return;
        switch (c) {
            case 'a': setSelection(n, 0, textOf(n).length()); break;
            case 'c': n.performAction(AccessibilityNodeInfo.ACTION_COPY); break;
            case 'x': n.performAction(AccessibilityNodeInfo.ACTION_CUT); break;
            case 'v': n.performAction(AccessibilityNodeInfo.ACTION_PASTE); break;
            default: break;
        }
    }

    // ---- shortcuts ----

    void action(String a) {
        switch (a) {
            case "home": performGlobalAction(GLOBAL_ACTION_HOME); break;
            case "back": performGlobalAction(GLOBAL_ACTION_BACK); break;
            case "recents": performGlobalAction(GLOBAL_ACTION_RECENTS); break;
            case "notifications": performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); break;
            case "quick_settings": performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS); break;
            case "lock": performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN); break;
            case "screenshot": performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT); break;
            case "assistant": launch(new Intent(Intent.ACTION_ASSIST)); break;
            default: break;
        }
    }

    /** Meta + letter, per Clicks' published Android shortcut list (plus Meta + H for home). */
    void metaShortcut(char c) {
        switch (c) {
            case 'l': action("lock"); break;
            case 'n': action("notifications"); break;
            case 'h': action("home"); break;
            case 'a': action("assistant"); break;
            case 'b': launchCategory(Intent.CATEGORY_APP_BROWSER); break;
            case 'c': launchCategory(Intent.CATEGORY_APP_CONTACTS); break;
            case 'g': launchCategory(Intent.CATEGORY_APP_EMAIL); break;
            case 'k': launchCategory(Intent.CATEGORY_APP_CALENDAR); break;
            case 'p': launchCategory(Intent.CATEGORY_APP_MUSIC); break;
            case 's': launchCategory(Intent.CATEGORY_APP_MESSAGING); break;
            case 'u': launchCategory(Intent.CATEGORY_APP_CALCULATOR); break;
            case 'm': launchCategory(Intent.CATEGORY_APP_MAPS); break;
            case 'y': launchPackage("com.google.android.youtube"); break;
            case 'i': launch(new Intent(Settings.ACTION_SETTINGS)); break;
            default: press(keyCodeFor(c), META, KeyEvent.KEYCODE_META_LEFT); break; // other Meta combos, Shizuku mode only
        }
    }

    /** Clicks key, then a letter: the user's own shortcut for that letter. */
    void runCustom(char c) {
        String v = prefs.getString("clicks_" + c, null);
        if (v == null) return;
        if (v.startsWith("app:")) launchPackage(v.substring(4));
        else if (v.startsWith("act:")) action(v.substring(4));
    }

    private void launchCategory(String category) {
        launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category));
    }

    private void launchPackage(String pkg) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) launch(i);
    }

    private void launch(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception ignored) {
            // no app handles it
        }
    }

    // ---- live scrolling: one held touch on the visible screen that follows the finger ----

    private static final float SCROLL_GAIN = 1.5f;
    private GestureDescription.StrokeDescription stroke;
    private float gx, gy, startY, targetY;
    private boolean busy, ending, scrolling;

    void scrollStart() {
        gx = screenWidth / 2f;
        gy = visibleHeight / 2f;
        startY = gy;
        targetY = gy;
        stroke = null;
        ending = false;
        scrolling = true;
        pump();
    }

    void scrollMove(float dy) {
        if (!scrolling) return;
        targetY = Math.max(2f, Math.min(visibleHeight - 2f, startY + dy * SCROLL_GAIN));
        pump();
    }

    void scrollEnd() {
        if (!scrolling) return;
        ending = true;
        pump();
    }

    private void pump() {
        if (busy || !scrolling) return;
        if (stroke != null && !ending && Math.abs(targetY - gy) < 1f) return;

        Path p = new Path();
        p.moveTo(gx, gy);
        p.lineTo(gx, targetY);
        boolean last = ending;
        stroke = (stroke == null)
                ? new GestureDescription.StrokeDescription(p, 0, 16, !last)
                : stroke.continueStroke(p, 0, 16, !last);
        gy = targetY;
        busy = true;
        if (last) scrolling = false;

        dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(),
                new GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription g) {
                        busy = false;
                        pump();
                    }

                    @Override
                    public void onCancelled(GestureDescription g) {
                        busy = false;
                        stroke = null;
                        scrolling = false;
                    }
                }, null);
    }
}
