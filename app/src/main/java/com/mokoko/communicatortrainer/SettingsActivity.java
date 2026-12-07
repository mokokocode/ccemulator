package com.mokoko.communicatortrainer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowMetrics;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

import rikka.shizuku.Shizuku;
import java.util.Collections;
import java.util.List;

public class SettingsActivity extends Activity {

    private static final String[] ACTION_NAMES = {
            "None", "Open an app…", "Home", "Back", "Recent apps", "Notifications",
            "Quick settings", "Lock screen", "Screenshot", "Assistant" };
    private static final String[] ACTION_IDS = {
            null, null, "home", "back", "recents", "notifications",
            "quick_settings", "lock", "screenshot", "assistant" };

    private SharedPreferences prefs;
    private int w, h, navBottom;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(KeyboardService.PREFS, MODE_PRIVATE);
        WindowMetrics m = getWindowManager().getCurrentWindowMetrics();
        Rect b = m.getBounds();
        w = Math.min(b.width(), b.height());
        h = Math.max(b.width(), b.height());
        navBottom = m.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
        build();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void build() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(16), dp(16), dp(16));
        scroll.addView(col);

        TextView title = new TextView(this);
        title.setText("ccemulator");
        title.setTextSize(22);
        col.addView(title);

        Button access = new Button(this);
        access.setText("Open Accessibility settings");
        access.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        col.addView(access);

        Switch on = new Switch(this);
        on.setText("Keyboard on");
        on.setTextSize(16);
        on.setChecked(prefs.getBoolean("enabled", true));
        on.setOnCheckedChangeListener((v, checked) -> prefs.edit().putBoolean("enabled", checked).apply());
        on.setPadding(0, dp(12), 0, dp(12));
        col.addView(on);

        Switch real = new Switch(this);
        real.setText("Real key presses (needs Shizuku running)");
        real.setTextSize(16);
        real.setChecked(prefs.getBoolean("real_keys", false));
        real.setPadding(0, dp(12), 0, dp(12));
        real.setOnCheckedChangeListener((v, checked) -> {
            if (!checked) {
                prefs.edit().putBoolean("real_keys", false).apply();
            } else if (KeyboardService.shizukuReady()) {
                prefs.edit().putBoolean("real_keys", true).apply();
            } else if (!pingShizuku()) {
                Toast.makeText(this, "Start Shizuku first", Toast.LENGTH_LONG).show();
                v.setChecked(false);
            } else {
                Shizuku.addRequestPermissionResultListener(new Shizuku.OnRequestPermissionResultListener() {
                    @Override
                    public void onRequestPermissionResult(int code, int result) {
                        Shizuku.removeRequestPermissionResultListener(this);
                        boolean ok = result == PackageManager.PERMISSION_GRANTED;
                        if (ok) prefs.edit().putBoolean("real_keys", true).apply();
                        else v.setChecked(false);
                    }
                });
                Shizuku.requestPermission(1);
            }
        });
        col.addView(real);

        float xdpi = getResources().getDisplayMetrics().xdpi;
        float kbSize = prefs.getFloat("kb_size", -1f);
        if (kbSize < 0) kbSize = KeyboardService.autoKbSize(w, xdpi);
        slider(col, "Screen height", "screen_pct", 0.25f, 0.85f,
                KeyboardService.autoScreenPct(w, h, navBottom, kbSize));
        slider(col, "Keyboard size", "kb_size", 0.5f, 1f, KeyboardService.autoKbSize(w, xdpi));
        slider(col, "Keyboard position", "kb_pos", 0f, 1f, 1f);

        Button reset = new Button(this);
        reset.setText("Reset layout");
        reset.setOnClickListener(v -> {
            prefs.edit().remove("screen_pct").remove("kb_size").remove("kb_pos").apply();
            recreate();
        });
        col.addView(reset);

        TextView header = new TextView(this);
        header.setText("Clicks key shortcuts");
        header.setTextSize(18);
        header.setPadding(0, dp(24), 0, dp(4));
        col.addView(header);

        TextView note = new TextView(this);
        note.setText("Press the Clicks key, then a letter.");
        col.addView(note);

        for (char c = 'a'; c <= 'z'; c++) {
            final char letter = c;
            TextView row = new TextView(this);
            row.setTextSize(16);
            row.setPadding(0, dp(12), 0, dp(12));
            row.setText(rowText(letter));
            row.setOnClickListener(v -> pick(letter, row));
            col.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        setContentView(scroll);
    }

    private static boolean pingShizuku() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    private void slider(LinearLayout col, String name, String key, float min, float max, float auto) {
        TextView label = new TextView(this);
        label.setTextSize(16);
        label.setPadding(0, dp(12), 0, 0);
        col.addView(label);

        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        float cur = prefs.getFloat(key, -1f);
        if (cur < 0) cur = auto;
        bar.setProgress(Math.round((cur - min) / (max - min) * 100));
        label.setText(name + ": " + bar.getProgress() + "%");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                label.setText(name + ": " + progress + "%");
                if (fromUser) prefs.edit().putFloat(key, min + (max - min) * progress / 100f).apply();
            }

            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });
        col.addView(bar);
    }

    private String rowText(char c) {
        String v = prefs.getString("clicks_" + c, null);
        String what = "None";
        if (v != null && v.startsWith("app:")) {
            try {
                PackageManager pm = getPackageManager();
                what = pm.getApplicationLabel(pm.getApplicationInfo(v.substring(4), 0)).toString();
            } catch (PackageManager.NameNotFoundException e) {
                what = "App not installed";
            }
        } else if (v != null && v.startsWith("act:")) {
            for (int i = 0; i < ACTION_IDS.length; i++) {
                if (v.substring(4).equals(ACTION_IDS[i])) what = ACTION_NAMES[i];
            }
        }
        return "Clicks + " + Character.toUpperCase(c) + "   " + what;
    }

    private void pick(char c, TextView row) {
        new AlertDialog.Builder(this)
                .setTitle("Clicks + " + Character.toUpperCase(c))
                .setItems(ACTION_NAMES, (d, i) -> {
                    if (i == 0) prefs.edit().remove("clicks_" + c).apply();
                    else if (i == 1) { pickApp(c, row); return; }
                    else prefs.edit().putString("clicks_" + c, "act:" + ACTION_IDS[i]).apply();
                    row.setText(rowText(c));
                })
                .show();
    }

    private void pickApp(char c, TextView row) {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<String[]> apps = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (seen.contains(pkg) || pkg.equals(getPackageName())) continue;
            seen.add(pkg);
            apps.add(new String[] { ri.loadLabel(pm).toString(), pkg });
        }
        Collections.sort(apps, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        String[] labels = new String[apps.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = apps.get(i)[0];

        new AlertDialog.Builder(this)
                .setTitle("Clicks + " + Character.toUpperCase(c))
                .setItems(labels, (d, i) -> {
                    prefs.edit().putString("clicks_" + c, "app:" + apps.get(i)[1]).apply();
                    row.setText(rowText(c));
                })
                .show();
    }
}
