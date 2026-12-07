package com.mokoko.communicatortrainer;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;

/** Draws the Communicator keyboard and handles touches. Geometry measured from the product photo. */
public class KeyboardView extends View {

    private static final int OFF = 0, ONE = 1, LOCK = 2;

    private static final int BODY = Color.rgb(236, 236, 236);
    private static final int KEY = Color.rgb(30, 30, 30);
    private static final int KEY_PRESSED = Color.rgb(90, 90, 90);
    private static final int KEY_ONE = Color.rgb(40, 90, 150);
    private static final int KEY_LOCK = Color.rgb(30, 130, 230);
    private static final int CLICKS_RED = Color.rgb(178, 34, 42);
    private static final int DOTS = Color.rgb(160, 160, 160);

    // Photo units: keyboard 945 wide; top gap 75 + keys 535 = 610 tall
    private static final float UNITS_W = 945f, UNITS_H = 610f, GAP = 75f, BOTTOM = 25f;

    static class Key {
        final String code, main, alt;
        final RectF r = new RectF();
        Key(String code, String main, String alt) { this.code = code; this.main = main; this.alt = alt; }
    }

    static class Track {
        Key key;
        float sx, sy;
        boolean moved, repeated, used, scrolling, dots;
        Runnable repeat;
    }

    private final KeyboardService svc;
    private final List<Key> keys = new ArrayList<>();
    private final SparseArray<Track> tracks = new SparseArray<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float slop;
    private float s = 1f;

    private int shift = OFF, sym = OFF, ctrl = OFF, meta = OFF, alt = OFF, clicks = OFF;

    private boolean offMode, menuOpen;
    private final RectF dots = new RectF(), menu = new RectF(), menuOff = new RectF(), menuSettings = new RectF();
    private int scrollId = -1;

    public KeyboardView(KeyboardService svc) {
        super(svc);
        this.svc = svc;
        slop = ViewConfiguration.get(svc).getScaledTouchSlop() * 2f;
        text.setTextAlign(Paint.Align.CENTER);
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    void setOffMode(boolean off) {
        offMode = off;
        menuOpen = false;
        invalidate();
    }

    void relayout() {
        if (getWidth() > 0 && getHeight() > 0) computeKeys(getWidth(), getHeight());
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        computeKeys(w, h);
    }

    // ---- layout ----

    private void computeKeys(int w, int h) {
        keys.clear();
        if (offMode) return;

        SharedPreferences p = svc.prefs();
        float size = p.getFloat("kb_size", -1f);
        if (size < 0) size = KeyboardService.autoKbSize(w, getResources().getDisplayMetrics().xdpi);
        s = w * size / UNITS_W;
        if (UNITS_H * s > h) s = h / UNITS_H; // shrink to fit a short panel
        float kbW = UNITS_W * s;
        float left = (w - kbW) / 2f;
        // 0 = right under the screen, 1 (default) = at the bottom with a small margin
        float pos = p.getFloat("kb_pos", 1f);
        float top = GAP * s + pos * Math.max(0f, h - (UNITS_H + BOTTOM) * s);

        float kw = 76 * s, kh = 125 * s, pitch = (UNITS_W - 76) / 9f * s, row = 145 * s;
        String[] mains = { "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM." };
        String[] alts = { "#123()_-+@", "*456/:;'\"", "789%?!,$" };

        for (int i = 0; i < 10; i++) add(mains[0].charAt(i), alts[0].charAt(i), left + i * pitch, top, kw, kh);
        for (int i = 0; i < 9; i++) add(mains[1].charAt(i), alts[1].charAt(i), left + i * pitch, top + row, kw, kh);
        addKey(new Key("bksp", "⌫", null), left + 9 * pitch, top + row, kw, kh);

        addKey(new Key("shift", "⇧", null), left, top + 2 * row, kw, kh);
        for (int i = 0; i < 8; i++) add(mains[2].charAt(i), alts[2].charAt(i), left + (i + 1) * pitch, top + 2 * row, kw, kh);
        addKey(new Key("enter", "↵", null), left + 9 * pitch, top + 2 * row, kw, kh);

        float by = top + 435 * s, bh = 100 * s;
        addKey(new Key("sym", "123", null), left + 50 * s, by, 75 * s, bh);
        addKey(new Key("ctrl", "ctrl", "0"), left + 135 * s, by, 80 * s, bh);
        addKey(new Key("meta", "", null), left + 235 * s, by, 75 * s, bh);
        addKey(new Key("space", "", null), left + 330 * s, by, 265 * s, bh);
        addKey(new Key("clicks", "C", null), left + 612 * s, by, 80 * s, bh);
        addKey(new Key("emoji", "☺", null), left + 710 * s, by, 80 * s, bh);
        addKey(new Key("alt", "alt", null), left + 807 * s, by, 83 * s, bh);

        dots.set(w - dp(40), 0, w, dp(24));
        menu.set(w - dp(160), dp(24), w - dp(8), dp(24) + dp(96));
        menuOff.set(menu.left, menu.top, menu.right, menu.top + dp(48));
        menuSettings.set(menu.left, menu.top + dp(48), menu.right, menu.bottom);
    }

    private void add(char main, char alt, float x, float y, float w, float h) {
        addKey(new Key("char", String.valueOf(main), String.valueOf(alt)), x, y, w, h);
    }

    private void addKey(Key k, float x, float y, float w, float h) {
        k.r.set(x, y, x + w, y + h);
        keys.add(k);
    }

    // ---- drawing ----

    @Override
    protected void onDraw(Canvas c) {
        if (offMode) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            fill.setColor(Color.argb(110, 0, 0, 0));
            c.drawCircle(cx, cy, Math.min(cx, cy), fill);
            drawDots(c, cx, cy, Color.WHITE);
            return;
        }
        c.drawColor(BODY);
        for (Key k : keys) {
            fill.setColor(colorFor(k));
            float rad = Math.min(k.r.width(), k.r.height()) / 2f;
            c.drawRoundRect(k.r, rad, rad, fill);
            drawLabel(c, k);
        }
        drawDots(c, dots.centerX(), dots.centerY(), DOTS);
        if (menuOpen) drawMenu(c);
    }

    private void drawDots(Canvas c, float cx, float cy, int color) {
        fill.setColor(color);
        float r = dp(1.8f), gap = dp(5);
        c.drawCircle(cx, cy - gap, r, fill);
        c.drawCircle(cx, cy, r, fill);
        c.drawCircle(cx, cy + gap, r, fill);
    }

    private void drawMenu(Canvas c) {
        fill.setColor(Color.WHITE);
        c.drawRoundRect(menu, dp(10), dp(10), fill);
        fill.setColor(Color.rgb(210, 210, 210));
        c.drawRect(menu.left + dp(12), menuOff.bottom - dp(0.5f), menu.right - dp(12), menuOff.bottom + dp(0.5f), fill);
        text.setColor(Color.rgb(30, 30, 30));
        text.setTextSize(dp(15));
        float off = (text.descent() + text.ascent()) / 2f;
        c.drawText("Turn off", menuOff.centerX(), menuOff.centerY() - off, text);
        c.drawText("Settings", menuSettings.centerX(), menuSettings.centerY() - off, text);
    }

    private int colorFor(Key k) {
        if (isHeld(k.code, k)) return KEY_PRESSED;
        int state = stateOf(k.code);
        if (state == ONE) return KEY_ONE;
        if (state == LOCK) return KEY_LOCK;
        return k.code.equals("clicks") ? CLICKS_RED : KEY;
    }

    private int stateOf(String code) {
        switch (code) {
            case "shift": return shift;
            case "sym": return sym;
            case "ctrl": return ctrl;
            case "meta": return meta;
            case "alt": return alt;
            case "clicks": return clicks;
            default: return OFF;
        }
    }

    private void drawLabel(Canvas c, Key k) {
        text.setColor(Color.WHITE);
        float cx = k.r.centerX();
        if (k.code.equals("meta")) {
            float cy = k.r.centerY(), d = 9 * s, r = 6 * s;
            fill.setColor(Color.WHITE);
            c.drawCircle(cx - d, cy - d, r, fill);
            c.drawCircle(cx + d, cy - d, r, fill);
            c.drawCircle(cx - d, cy + d, r, fill);
            c.drawCircle(cx + d, cy + d, r, fill);
            return;
        }
        if (k.alt != null) {
            text.setTextSize(30 * s);
            c.drawText(k.alt, cx, k.r.top + 42 * s, text);
            text.setTextSize(k.main.length() > 1 ? 26 * s : 44 * s);
            c.drawText(k.main, cx, k.r.bottom - 22 * s, text);
        } else if (!k.main.isEmpty()) {
            text.setTextSize(k.main.length() > 1 ? 28 * s : 40 * s);
            c.drawText(k.main, cx, k.r.centerY() - (text.descent() + text.ascent()) / 2f, text);
        }
    }

    // ---- touch ----

    private Key hit(float x, float y) {
        for (Key k : keys) if (k.r.contains(x, y)) return k;
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();

        if (offMode) {
            if (action == MotionEvent.ACTION_UP) svc.setOn(true);
            return true;
        }
        if (menuOpen) {
            if (action == MotionEvent.ACTION_UP) {
                float x = e.getX(), y = e.getY();
                menuOpen = false;
                if (menuOff.contains(x, y)) svc.setOn(false);
                else if (menuSettings.contains(x, y)) svc.openSettings();
                invalidate();
            }
            return true;
        }

        int idx = e.getActionIndex();
        int id = e.getPointerId(idx);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                Track t = new Track();
                t.sx = e.getX(idx);
                t.sy = e.getY(idx);
                t.dots = dots.contains(t.sx, t.sy);
                if (!t.dots) t.key = hit(t.sx, t.sy);
                tracks.put(id, t);
                if (t.key != null) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (t.key.code.equals("bksp") && !active("meta")) startRepeat(t);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                for (int i = 0; i < e.getPointerCount(); i++) {
                    int pid = e.getPointerId(i);
                    Track t = tracks.get(pid);
                    if (t == null) continue;
                    float dx = e.getX(i) - t.sx, dy = e.getY(i) - t.sy;
                    if (!t.moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                        t.moved = true;
                        stopRepeat(t);
                        if (scrollId == -1 && Math.abs(dy) >= Math.abs(dx)) {
                            scrollId = pid;
                            t.scrolling = true;
                            svc.scrollStart();
                        }
                    }
                    if (t.scrolling) svc.scrollMove(dy);
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                Track t = tracks.get(id);
                tracks.remove(id);
                if (t != null) {
                    stopRepeat(t);
                    if (t.scrolling) {
                        svc.scrollEnd();
                        scrollId = -1;
                    } else if (t.dots && !t.moved) {
                        menuOpen = true;
                    } else if (t.key != null && !t.moved && !t.repeated) {
                        release(t);
                    }
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                for (int i = 0; i < tracks.size(); i++) stopRepeat(tracks.valueAt(i));
                tracks.clear();
                if (scrollId != -1) {
                    svc.scrollEnd();
                    scrollId = -1;
                }
                break;
            }
            default:
                break;
        }
        invalidate();
        return true;
    }

    private void startRepeat(final Track t) {
        t.repeat = new Runnable() {
            @Override
            public void run() {
                t.repeated = true;
                svc.backspace();
                handler.postDelayed(this, 60);
            }
        };
        handler.postDelayed(t.repeat, 400);
    }

    private void stopRepeat(Track t) {
        if (t.repeat != null) {
            handler.removeCallbacks(t.repeat);
            t.repeat = null;
        }
    }

    // ---- key logic ----

    private static boolean isModifier(String code) {
        switch (code) {
            case "shift": case "sym": case "ctrl": case "meta": case "alt": case "clicks": return true;
            default: return false;
        }
    }

    /** True if a key with this code is being held down (optionally excluding one key). */
    private boolean isHeld(String code, Key only) {
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.valueAt(i);
            if (t.key != null && !t.moved && t.key.code.equals(code) && (only == null || t.key == only)) return true;
        }
        return false;
    }

    /** A modifier counts if it is latched (tapped) or held down while another key is pressed. */
    private boolean active(String code) {
        return stateOf(code) != OFF || isHeld(code, null);
    }

    /** After a key combination fires: clear one-shot modifiers and mark held modifiers as used. */
    private void consume() {
        if (shift == ONE) shift = OFF;
        if (sym == ONE) sym = OFF;
        ctrl = OFF;
        meta = OFF;
        alt = OFF;
        clicks = OFF;
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.valueAt(i);
            if (t.key != null && isModifier(t.key.code)) t.used = true;
        }
    }

    private static int cycle(int state) {
        return state == OFF ? ONE : state == ONE ? LOCK : OFF;
    }

    private static int toggle(int state) {
        return state == OFF ? ONE : OFF;
    }

    private void release(Track t) {
        Key k = t.key;
        if (isModifier(k.code)) {
            if (!t.used) tapModifier(k);
        } else {
            onKey(k);
        }
    }

    private void tapModifier(Key k) {
        switch (k.code) {
            case "shift": shift = cycle(shift); break;
            case "sym": sym = cycle(sym); break;
            case "ctrl":
                if (active("sym")) { svc.type(k.alt); consume(); }
                else if (active("meta")) { svc.action("home"); consume(); } // Meta + ctrl: all apps (launcher)
                else ctrl = toggle(ctrl);
                break;
            case "meta":
                if (active("ctrl")) { svc.action("home"); consume(); }
                else meta = toggle(meta);
                break;
            case "alt": alt = toggle(alt); break;
            case "clicks":
                if (active("alt")) { svc.action("recents"); consume(); } // Alt + Clicks: recent apps
                else clicks = toggle(clicks);
                break;
            default: break;
        }
    }

    private void onKey(Key k) {
        boolean m = active("meta"), c = active("ctrl"), cl = active("clicks"), sy = active("sym"), sh = active("shift");
        switch (k.code) {
            case "char": {
                char l = Character.toLowerCase(k.main.charAt(0));
                if (cl) svc.runCustom(l);
                else if (m && c && l == 's') svc.action("screenshot");
                else if (m) svc.metaShortcut(l);
                else if (c) svc.ctrl(l);
                else if (sy) svc.type(k.alt);
                else if (active("alt")) svc.altKey(l, sh ? k.main : k.main.toLowerCase());
                else svc.type(sh ? k.main : k.main.toLowerCase());
                break;
            }
            case "space": svc.type(" "); break;
            case "bksp":
                if (m) svc.action("back");
                else svc.backspace();
                break;
            case "enter":
                if (m) svc.action("home");
                else svc.enter();
                break;
            default: break; // emoji: no system-wide emoji picker without being a real keyboard app
        }
        consume();
    }
}
