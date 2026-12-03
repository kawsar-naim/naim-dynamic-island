package com.naim.dynamicisland;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView statusView;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("island", MODE_PRIVATE);
        buildUi();
        requestBasicPermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void buildUi() {
        ScrollView scrollView = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        root.setBackgroundColor(Color.rgb(8, 8, 12));
        scrollView.addView(root);

        TextView title = text("Naim Dynamic Island", 26, Color.WHITE);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(title);

        TextView subtitle = text("Fresh Dynamic Island for Android — offline, no internet permission.", 14, Color.rgb(190, 190, 200));
        subtitle.setGravity(Gravity.CENTER_HORIZONTAL);
        subtitle.setPadding(0, dp(6), 0, dp(16));
        root.addView(subtitle);

        statusView = text("", 14, Color.rgb(220, 220, 230));
        statusView.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.addView(statusView);

        root.addView(section("Setup"));
        root.addView(button("1. Allow Display Over Other Apps", v -> openOverlaySettings()));
        root.addView(button("2. Allow Notification Access", v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))));
        root.addView(button("3. Allow Phone State (optional, for calls)", v -> requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, 22)));
        root.addView(button("Battery: allow background running", v -> openBatterySettings()));

        root.addView(section("Island control"));
        root.addView(button("Start Island", v -> startIsland()));
        root.addView(button("Stop Island", v -> stopIsland()));

        root.addView(section("Test island states"));
        root.addView(button("Test OTP", v -> showTest("otp", "OTP 482913", "Verification code from Messages", "Copy OTP", "482913")));
        root.addView(button("Test Call", v -> showTest("call", "Incoming call", "Mobile call", "Open", "")));
        root.addView(button("Test Media", v -> showTest("media", "Now Playing", "Demo Track • Naim", "Pause", "")));
        root.addView(button("Test Notification", v -> showTest("notification", "New Message", "Notification preview from your app", "Open", "")));
        root.addView(button("Test Focus Timer", v -> showTest("timer", "Focus Timer", "25:00 remaining", "Pause", "")));
        root.addView(button("Test Charging", v -> showChargingTest()));

        root.addView(section("Position"));
        LinearLayout positionRow = row();
        positionRow.addView(rowButton("Left", v -> setPosition(1)));
        positionRow.addView(rowButton("Center", v -> setPosition(0)));
        positionRow.addView(rowButton("Right", v -> setPosition(2)));
        root.addView(positionRow);

        root.addView(section("Theme"));
        LinearLayout themeRow = row();
        themeRow.addView(rowButton("Classic", v -> setIslandTheme(0)));
        themeRow.addView(rowButton("Glass", v -> setIslandTheme(1)));
        themeRow.addView(rowButton("Aurora", v -> setIslandTheme(2)));
        root.addView(themeRow);

        root.addView(section("Compact width"));
        SeekBar seekBar = new SeekBar(this);
        seekBar.setMax(120);
        seekBar.setProgress(Math.max(0, prefs.getInt("widthDp", 190) - 130));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                prefs.edit().putInt("widthDp", 130 + progress).apply();
                refreshService();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        root.addView(seekBar);

        TextView help = text("Use: tap island to expand/collapse, long-press to open this app, swipe sideways to reset. Real OTP/media/call alerts appear after Notification Access is allowed.", 13, Color.rgb(170, 170, 185));
        help.setPadding(0, dp(18), 0, 0);
        root.addView(help);

        TextView credit = text("Made by Naim", 12, Color.rgb(140, 140, 155));
        credit.setGravity(Gravity.CENTER_HORIZONTAL);
        credit.setPadding(0, dp(22), 0, dp(4));
        root.addView(credit);

        setContentView(scrollView);
    }

    private void requestBasicPermissions() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 21);
        }
    }

    private void updateStatus() {
        if (statusView == null) return;
        boolean overlay = Settings.canDrawOverlays(this);
        boolean notifications = isNotificationAccessEnabled();
        boolean phone = checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
        statusView.setText("Overlay: " + yesNo(overlay) + "\nNotification access: " + yesNo(notifications) + "\nPhone state: " + yesNo(phone) + "\nInternet permission: No");
    }

    private boolean isNotificationAccessEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(getPackageName());
    }

    private void openOverlaySettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
        startActivity(intent);
    }

    private void openBatterySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS));
        }
    }

    private void startIsland() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "First allow Display Over Other Apps", Toast.LENGTH_SHORT).show();
            openOverlaySettings();
            return;
        }
        prefs.edit().putBoolean("enabled", true).apply();
        Intent intent = new Intent(this, IslandService.class);
        intent.setAction(IslandService.ACTION_START);
        startForegroundService(intent);
        Toast.makeText(this, "Island started", Toast.LENGTH_SHORT).show();
    }

    private void stopIsland() {
        prefs.edit().putBoolean("enabled", false).apply();
        Intent intent = new Intent(this, IslandService.class);
        intent.setAction(IslandService.ACTION_STOP);
        startService(intent);
    }

    private void showTest(String type, String title, String body, String actionText, String actionValue) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "First allow Display Over Other Apps", Toast.LENGTH_SHORT).show();
            openOverlaySettings();
            return;
        }
        prefs.edit().putBoolean("enabled", true).apply();
        IslandService.show(this, type, title, body, actionText, actionValue);
    }

    private void showChargingTest() {
        Intent battery = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int pct = 50;
        if (battery != null) {
            int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (level >= 0) pct = Math.round(level * 100f / Math.max(1, scale));
        }
        showTest("charging", "Charging", pct + "% battery", "Battery", "");
    }

    private void setPosition(int position) {
        prefs.edit().putInt("position", position).apply();
        refreshService();
    }

    private void setIslandTheme(int theme) {
        prefs.edit().putInt("theme", theme).apply();
        refreshService();
    }

    private void refreshService() {
        if (!Settings.canDrawOverlays(this)) return;
        Intent intent = new Intent(this, IslandService.class);
        intent.setAction(IslandService.ACTION_REFRESH);
        startForegroundService(intent);
    }

    private TextView section(String value) {
        TextView view = text(value, 17, Color.WHITE);
        view.setPadding(0, dp(20), 0, dp(8));
        return view;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private Button button(String label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        params.setMargins(0, dp(4), 0, dp(4));
        button.setLayoutParams(params);
        return button;
    }

    private Button rowButton(String label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1f);
        params.setMargins(dp(3), dp(4), dp(3), dp(4));
        button.setLayoutParams(params);
        return button;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        return row;
    }

    private String yesNo(boolean value) {
        return value ? "Allowed" : "Not allowed";
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
