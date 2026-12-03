package com.naim.dynamicisland;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class IslandService extends Service {
    public static final String ACTION_START = "com.naim.dynamicisland.START";
    public static final String ACTION_STOP = "com.naim.dynamicisland.STOP";
    public static final String ACTION_SHOW = "com.naim.dynamicisland.SHOW";
    public static final String ACTION_REFRESH = "com.naim.dynamicisland.REFRESH";
    public static final String EXTRA_TYPE = "type";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_BODY = "body";
    public static final String EXTRA_ACTION_TEXT = "actionText";
    public static final String EXTRA_ACTION_VALUE = "actionValue";

    private static final int NOTIFICATION_ID = 4451;
    private static final String CHANNEL_ID = "naim_dynamic_island";

    private WindowManager windowManager;
    private LinearLayout islandView;
    private TextView iconView;
    private TextView titleView;
    private TextView bodyView;
    private Button actionButton;
    private WindowManager.LayoutParams layoutParams;
    private Handler handler;
    private boolean expanded = false;
    private boolean timerRunning = false;
    private int timerSeconds = 25 * 60;
    private boolean mediaPlaying = true;

    private String currentType = "idle";
    private String currentTitle = "Dynamic Island";
    private String currentBody = "Tap to expand";
    private String currentActionText = "Open";
    private String currentActionValue = "";

    private TelephonyManager telephonyManager;
    private PhoneStateListener phoneStateListener;

    private final Runnable collapseRunnable = () -> {
        expanded = false;
        updateIsland();
    };

    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!timerRunning) return;
            if (timerSeconds > 0) timerSeconds--;
            currentBody = formatTime(timerSeconds) + " remaining";
            if (timerSeconds == 0) {
                timerRunning = false;
                currentTitle = "Timer finished";
                currentBody = "Focus session complete";
                currentActionText = "Restart";
            }
            updateIsland();
            if (timerRunning) handler.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_POWER_CONNECTED.equals(action) || Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
                if (charging && level >= 0) {
                    int pct = Math.round(level * 100f / Math.max(1, scale));
                    showState("charging", "Charging", pct + "% battery", "Battery", "");
                }
            }
        }
    };

    public static void show(Context context, String type, String title, String body, String actionText, String actionValue) {
        Intent intent = new Intent(context, IslandService.class);
        intent.setAction(ACTION_SHOW);
        intent.putExtra(EXTRA_TYPE, type);
        intent.putExtra(EXTRA_TITLE, title);
        intent.putExtra(EXTRA_BODY, body);
        intent.putExtra(EXTRA_ACTION_TEXT, actionText);
        intent.putExtra(EXTRA_ACTION_VALUE, actionValue);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (RuntimeException ignored) {
            // Android may block a background foreground-service start; the user can start the island from the app.
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        createChannel();
        startAsForeground();
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildIslandView();
        registerBatteryReceiver();
        registerPhoneListener();
        updateIsland();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (islandView == null) {
            windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            buildIslandView();
        }
        if (intent != null && ACTION_SHOW.equals(intent.getAction())) {
            showState(
                    valueOr(intent.getStringExtra(EXTRA_TYPE), "notification"),
                    valueOr(intent.getStringExtra(EXTRA_TITLE), "Notification"),
                    valueOr(intent.getStringExtra(EXTRA_BODY), ""),
                    valueOr(intent.getStringExtra(EXTRA_ACTION_TEXT), "Open"),
                    valueOr(intent.getStringExtra(EXTRA_ACTION_VALUE), "")
            );
        } else {
            updateIsland();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try { unregisterReceiver(batteryReceiver); } catch (Exception ignored) {}
        if (telephonyManager != null && phoneStateListener != null) {
            try { telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE); } catch (Exception ignored) {}
        }
        if (windowManager != null && islandView != null) {
            try { windowManager.removeView(islandView); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startAsForeground() {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Naim Dynamic Island")
                .setContentText("Island is active")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void createChannel() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Dynamic Island", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Keeps the Dynamic Island overlay active");
        manager.createNotificationChannel(channel);
    }

    private void buildIslandView() {
        islandView = new LinearLayout(this);
        islandView.setOrientation(LinearLayout.HORIZONTAL);
        islandView.setGravity(Gravity.CENTER_VERTICAL);
        islandView.setPadding(dp(14), dp(6), dp(10), dp(6));
        islandView.setElevation(dp(10));

        iconView = new TextView(this);
        iconView.setTextColor(Color.WHITE);
        iconView.setTextSize(15);
        iconView.setGravity(Gravity.CENTER);
        islandView.addView(iconView, new LinearLayout.LayoutParams(dp(34), dp(34)));

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textParams.leftMargin = dp(6);
        islandView.addView(textColumn, textParams);

        titleView = new TextView(this);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(14);
        titleView.setSingleLine(true);
        textColumn.addView(titleView);

        bodyView = new TextView(this);
        bodyView.setTextColor(Color.rgb(210, 210, 210));
        bodyView.setTextSize(12);
        bodyView.setSingleLine(false);
        bodyView.setMaxLines(2);
        textColumn.addView(bodyView);

        actionButton = new Button(this);
        actionButton.setAllCaps(false);
        actionButton.setTextSize(12);
        actionButton.setMinHeight(dp(34));
        actionButton.setPadding(dp(10), 0, dp(10), 0);
        actionButton.setOnClickListener(v -> handleAction());
        islandView.addView(actionButton, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36)));

        islandView.setOnClickListener(v -> {
            expanded = !expanded;
            updateIsland();
            if (expanded) scheduleCollapseIfNeeded();
        });
        islandView.setOnLongClickListener(v -> {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return true;
        });
        islandView.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = event.getRawX();
                    downY = event.getRawY();
                } else if (event.getAction() == MotionEvent.ACTION_UP) {
                    float dx = event.getRawX() - downX;
                    float dy = event.getRawY() - downY;
                    if (Math.abs(dx) > dp(70) && Math.abs(dx) > Math.abs(dy)) {
                        expanded = false;
                        currentType = "idle";
                        currentTitle = "Dynamic Island";
                        currentBody = "Tap to expand";
                        currentActionText = "Open";
                        updateIsland();
                        return true;
                    }
                }
                return false;
            }
        });

        layoutParams = new WindowManager.LayoutParams(
                dp(190),
                dp(42),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        layoutParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        layoutParams.y = dp(8);
        windowManager.addView(islandView, layoutParams);
    }

    private void showState(String type, String title, String body, String actionText, String actionValue) {
        currentType = type;
        currentTitle = title;
        currentBody = body;
        currentActionText = actionText;
        currentActionValue = actionValue;
        expanded = true;
        if ("timer".equals(type)) {
            timerSeconds = 25 * 60;
            timerRunning = true;
            currentBody = formatTime(timerSeconds) + " remaining";
            currentActionText = "Pause";
            handler.removeCallbacks(timerRunnable);
            handler.postDelayed(timerRunnable, 1000);
        }
        updateIsland();
        scheduleCollapseIfNeeded();
    }

    private void scheduleCollapseIfNeeded() {
        handler.removeCallbacks(collapseRunnable);
        if ("otp".equals(currentType) || "notification".equals(currentType) || "charging".equals(currentType)) {
            handler.postDelayed(collapseRunnable, 7000);
        }
    }

    private void updateIsland() {
        if (islandView == null) return;
        SharedPreferences prefs = getSharedPreferences("island", MODE_PRIVATE);
        int position = prefs.getInt("position", 0);
        int widthDp = prefs.getInt("widthDp", 190);
        int theme = prefs.getInt("theme", 0);

        iconView.setText(iconForType(currentType));
        titleView.setText(currentTitle);
        bodyView.setText(currentBody);
        actionButton.setText(currentActionText);
        bodyView.setVisibility(expanded ? View.VISIBLE : View.GONE);
        actionButton.setVisibility(expanded ? View.VISIBLE : View.GONE);

        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(expanded ? 28 : 24));
        if (theme == 1) {
            background.setColor(Color.argb(225, 28, 32, 38));
            background.setStroke(dp(1), Color.argb(150, 255, 255, 255));
        } else if (theme == 2) {
            background.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            background.setColors(new int[]{Color.rgb(20, 20, 28), Color.rgb(45, 20, 70), Color.rgb(0, 70, 80)});
        } else {
            background.setColor(Color.rgb(5, 5, 8));
            background.setStroke(dp(1), Color.argb(80, 255, 255, 255));
        }
        islandView.setBackground(background);

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        layoutParams.width = expanded ? Math.min(screenWidth - dp(24), dp(360)) : dp(widthDp);
        layoutParams.height = expanded ? dp(94) : dp(42);
        if (position == 1) {
            layoutParams.gravity = Gravity.TOP | Gravity.START;
            layoutParams.x = dp(10);
        } else if (position == 2) {
            layoutParams.gravity = Gravity.TOP | Gravity.END;
            layoutParams.x = dp(10);
        } else {
            layoutParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            layoutParams.x = 0;
        }
        layoutParams.y = dp(8);
        try { windowManager.updateViewLayout(islandView, layoutParams); } catch (Exception ignored) {}
    }

    private void handleAction() {
        try {
            if ("otp".equals(currentType)) {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("OTP", currentActionValue));
                Toast.makeText(this, "OTP copied", Toast.LENGTH_SHORT).show();
            } else if ("call".equals(currentType)) {
                Intent intent = new Intent(Intent.ACTION_DIAL);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } else if ("media".equals(currentType)) {
                AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
                audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                mediaPlaying = !mediaPlaying;
                currentActionText = mediaPlaying ? "Pause" : "Play";
                currentBody = mediaPlaying ? "Playing" : "Paused";
                updateIsland();
            } else if ("timer".equals(currentType)) {
                if (timerSeconds == 0) {
                    timerSeconds = 25 * 60;
                    timerRunning = true;
                    currentTitle = "Focus Timer";
                    currentActionText = "Pause";
                    handler.postDelayed(timerRunnable, 1000);
                } else {
                    timerRunning = !timerRunning;
                    currentActionText = timerRunning ? "Pause" : "Resume";
                    if (timerRunning) handler.postDelayed(timerRunnable, 1000);
                }
                currentBody = formatTime(timerSeconds) + " remaining";
                updateIsland();
            } else if ("charging".equals(currentType)) {
                Intent intent = new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } else if (currentActionValue != null && !currentActionValue.isEmpty()) {
                Intent launch = getPackageManager().getLaunchIntentForPackage(currentActionValue);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(launch);
                }
            } else {
                Intent intent = new Intent(this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            }
        } catch (Exception e) {
            Toast.makeText(this, "Action failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void registerBatteryReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(batteryReceiver, filter);
    }

    private void registerPhoneListener() {
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return;
        try {
            telephonyManager = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
            phoneStateListener = new PhoneStateListener() {
                @Override
                public void onCallStateChanged(int state, String phoneNumber) {
                    if (state == TelephonyManager.CALL_STATE_RINGING) {
                        showState("call", "Incoming call", phoneNumber == null || phoneNumber.isEmpty() ? "Phone call" : phoneNumber, "Open", "");
                    } else if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
                        showState("call", "Call ongoing", phoneNumber == null || phoneNumber.isEmpty() ? "Phone call" : phoneNumber, "Open", "");
                    }
                }
            };
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE);
        } catch (Exception ignored) {}
    }

    private String iconForType(String type) {
        if ("otp".equals(type)) return "OTP";
        if ("call".equals(type)) return "☎";
        if ("media".equals(type)) return "♪";
        if ("timer".equals(type)) return "◷";
        if ("charging".equals(type)) return "⚡";
        if ("notification".equals(type)) return "●";
        return "●";
    }

    private String formatTime(int seconds) {
        int m = seconds / 60;
        int s = seconds % 60;
        return String.format("%02d:%02d", m, s);
    }

    private String valueOr(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
