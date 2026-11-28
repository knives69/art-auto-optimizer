package dev.art.optimizer;

import android.graphics.drawable.Drawable;

public class AppItem {
    public final String packageName;
    public final String label;
    public final boolean isSideloaded;
    public final long lastUpdateTime;
    public final long versionCode;
    public boolean isSpeed;
    public boolean isSpeedProfile;
    public boolean isNonOptimizable;
    public String currentFilter;
    public String targetMode;
    public String launchSummary;
    public Drawable icon;
    public boolean isCompiling;

    public AppItem(
        String packageName,
        String label,
        boolean isSideloaded,
        long lastUpdateTime,
        long versionCode,
        boolean isSpeed,
        boolean isSpeedProfile,
        boolean isNonOptimizable,
        String currentFilter,
        String targetMode,
        String launchSummary,
        Drawable icon
    ) {
        this.packageName = packageName;
        this.label = label;
        this.isSideloaded = isSideloaded;
        this.lastUpdateTime = lastUpdateTime;
        this.versionCode = versionCode;
        this.isSpeed = isSpeed;
        this.isSpeedProfile = isSpeedProfile;
        this.isNonOptimizable = isNonOptimizable;
        this.currentFilter = currentFilter;
        this.targetMode = targetMode != null ? targetMode : "speed";
        this.launchSummary = launchSummary;
        this.icon = icon;
        this.isCompiling = false;
    }

    public boolean satisfiesTarget() {
        if ("speed-profile".equals(targetMode)) {
            return isSpeed || isSpeedProfile;
        }
        return isSpeed;
    }
}
