package com.naim.dynamicisland;

import android.app.Notification;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class IslandNotificationListener extends NotificationListenerService {
    private static final Pattern OTP_PATTERN = Pattern.compile("\\b\\d{4,8}\\b");

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || sbn.getPackageName() == null) return;
        if (sbn.getPackageName().equals(getPackageName())) return;
        if (!Settings.canDrawOverlays(this)) return;

        Notification notification = sbn.getNotification();
        Bundle extras = notification.extras;
        String title = charSequence(extras.getCharSequence(Notification.EXTRA_TITLE));
        String text = charSequence(extras.getCharSequence(Notification.EXTRA_TEXT));
        String bigText = charSequence(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        String appName = appLabel(sbn.getPackageName());
        String combined = (title + " " + text + " " + bigText).trim();
        String category = notification.category == null ? "" : notification.category;

        String otp = findOtp(combined);
        if (!otp.isEmpty() && looksLikeOtp(combined)) {
            IslandService.show(this, "otp", "OTP " + otp, appName + " • " + firstNonEmpty(title, "Verification code"), "Copy OTP", otp);
            return;
        }

        if (Notification.CATEGORY_CALL.equals(category) || combined.toLowerCase().contains("incoming call")) {
            IslandService.show(this, "call", firstNonEmpty(title, "Incoming call"), firstNonEmpty(text, appName), "Open", sbn.getPackageName());
            return;
        }

        if (Notification.CATEGORY_TRANSPORT.equals(category) || isMediaPackage(sbn.getPackageName(), combined)) {
            IslandService.show(this, "media", firstNonEmpty(title, "Now Playing"), firstNonEmpty(text, appName), "Pause", sbn.getPackageName());
            return;
        }

        if (!title.isEmpty() || !text.isEmpty()) {
            IslandService.show(this, "notification", firstNonEmpty(title, appName), firstNonEmpty(text, bigText), "Open", sbn.getPackageName());
        }
    }

    private String findOtp(String value) {
        Matcher matcher = OTP_PATTERN.matcher(value);
        return matcher.find() ? matcher.group() : "";
    }

    private boolean looksLikeOtp(String value) {
        String lower = value.toLowerCase();
        return lower.contains("otp") || lower.contains("code") || lower.contains("verification") || lower.contains("verify") || lower.contains("pin") || lower.contains("password");
    }

    private boolean isMediaPackage(String packageName, String combined) {
        String lowerPackage = packageName.toLowerCase();
        String lowerText = combined.toLowerCase();
        return lowerPackage.contains("music") || lowerPackage.contains("spotify") || lowerPackage.contains("youtube") || lowerText.contains("now playing");
    }

    private String appLabel(String packageName) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            CharSequence label = pm.getApplicationLabel(info);
            return label == null ? packageName : label.toString();
        } catch (Exception e) {
            return packageName;
        }
    }

    private String charSequence(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }

    private String firstNonEmpty(String first, String second) {
        return first == null || first.trim().isEmpty() ? (second == null ? "" : second) : first;
    }
}
