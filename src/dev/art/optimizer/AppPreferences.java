package dev.art.optimizer;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

public class AppPreferences {
    private static final String PREF_NAME = "art_optimizer_prefs";
    private static final String KEY_AUTO_INSTALL = "auto_install";
    private static final String KEY_OPTIMIZE_ON_SUSPEND = "optimize_on_suspend";
    private static final String KEY_DAILY_MAINTENANCE = "daily_maintenance";
    private static final String KEY_AVOID_HEAVY_TASKS = "avoid_heavy_tasks";
    private static final String KEY_EXCLUDED_PACKAGES = "excluded_packages";
    private static final String KEY_FILTER_MODE = "app_filter_mode";
    private static final String KEY_AUTO_SCOPE = "auto_scope";
    private static final String KEY_AUTO_HISTORY = "auto_compile_history";
    private static final String KEY_LAST_MAINT_TIME = "last_maint_time";
    private static final String KEY_LAST_MAINT_SUMMARY = "last_maint_summary";

    private static final String KEY_MODE_PREFIX = "pkg_mode_";
    private static final String KEY_EXCLUDED_TIME_PREFIX = "pkg_excl_time_";
    private static final String KEY_LAST_COMPILE_TIME_PREFIX = "pkg_last_compile_time_";

    private static final String KEY_LAUNCH_PREFIX = "pkg_launch_";
    private static final String KEY_RESTORE_PENDING_PKG = "restore_pending_pkg";
    private static final String KEY_RESTORE_PENDING_MODE = "restore_pending_mode";

    private static final String KEY_SELF_COMPILED_VER = "self_compiled_ver";
    private static final String KEY_SELF_COMPILED_TIME = "self_compiled_time";

    private static final String KEY_ANIM_HAS_ORIG = "anim_has_orig";
    private static final String KEY_ANIM_ORIG_WIN = "anim_orig_win";
    private static final String KEY_ANIM_ORIG_TRANS = "anim_orig_trans";
    private static final String KEY_ANIM_ORIG_ANIM = "anim_orig_anim";

    public static final int FILTER_ALL = 0;
    public static final int FILTER_SIDELOADED = 1;
    public static final int FILTER_PENDING = 2;

    public static final int SCOPE_SIDELOADED = 0;
    public static final int SCOPE_ALL = 1;

    private static SharedPreferences getPrefs(Context context) {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isAutoInstallEnabled(Context context) {
        return getPrefs(context).getBoolean(KEY_AUTO_INSTALL, true);
    }

    public static void setAutoInstallEnabled(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_AUTO_INSTALL, enabled).apply();
    }

    public static boolean isOptimizeOnSuspendEnabled(Context context) {
        return getPrefs(context).getBoolean(KEY_OPTIMIZE_ON_SUSPEND, false);
    }

    public static void setOptimizeOnSuspendEnabled(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_OPTIMIZE_ON_SUSPEND, enabled).apply();
    }

    public static boolean isDailyMaintenanceEnabled(Context context) {
        return getPrefs(context).getBoolean(KEY_DAILY_MAINTENANCE, true);
    }

    public static void setDailyMaintenanceEnabled(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_DAILY_MAINTENANCE, enabled).apply();
    }

    public static boolean isAvoidHeavyTasks(Context context) {
        return getPrefs(context).getBoolean(KEY_AVOID_HEAVY_TASKS, true);
    }

    public static void setAvoidHeavyTasks(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_AVOID_HEAVY_TASKS, enabled).apply();
    }

    public static int getFilterMode(Context context) {
        return getPrefs(context).getInt(KEY_FILTER_MODE, FILTER_ALL);
    }

    public static void setFilterMode(Context context, int mode) {
        getPrefs(context).edit().putInt(KEY_FILTER_MODE, mode).apply();
    }

    public static int getAutoScope(Context context) {
        return getPrefs(context).getInt(KEY_AUTO_SCOPE, SCOPE_SIDELOADED);
    }

    public static void setAutoScope(Context context, int scope) {
        getPrefs(context).edit().putInt(KEY_AUTO_SCOPE, scope).apply();
    }

    public static long getLastMaintenanceTime(Context context) {
        return getPrefs(context).getLong(KEY_LAST_MAINT_TIME, 0L);
    }

    public static String getLastMaintenanceSummary(Context context) {
        return getPrefs(context).getString(KEY_LAST_MAINT_SUMMARY, "Ninguno aún");
    }

    public static void setLastMaintenanceResult(Context context, long time, String summary) {
        getPrefs(context).edit()
            .putLong(KEY_LAST_MAINT_TIME, time)
            .putString(KEY_LAST_MAINT_SUMMARY, summary != null ? summary : "")
            .apply();
    }

    public static synchronized void addCompileHistoryEntry(Context context, String pkg, String label, String filter, boolean success, String trigger) {
        List<CompileHistoryItem> list = getCompileHistory(context);
        CompileHistoryItem newItem = new CompileHistoryItem(pkg, label, filter, System.currentTimeMillis(), success, trigger);
        list.add(0, newItem);
        while (list.size() > 30) {
            list.remove(list.size() - 1);
        }
        JSONArray arr = new JSONArray();
        for (CompileHistoryItem item : list) {
            arr.put(item.toJsonObject());
        }
        getPrefs(context).edit().putString(KEY_AUTO_HISTORY, arr.toString()).apply();
    }

    public static List<CompileHistoryItem> getCompileHistory(Context context) {
        List<CompileHistoryItem> list = new ArrayList<>();
        String raw = getPrefs(context).getString(KEY_AUTO_HISTORY, null);
        if (raw == null || raw.isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) {
                    CompileHistoryItem item = CompileHistoryItem.fromJsonObject(obj);
                    if (item != null) list.add(item);
                }
            }
        } catch (Throwable ignored) {}
        return list;
    }

    public static void clearCompileHistory(Context context) {
        getPrefs(context).edit().remove(KEY_AUTO_HISTORY).apply();
    }

    public static String getPackageMode(Context context, String packageName) {
        String mode = getPrefs(context).getString(KEY_MODE_PREFIX + packageName, "speed");
        return "speed-profile".equals(mode) ? "speed-profile" : "speed";
    }

    public static void setPackageMode(Context context, String packageName, String mode) {
        String clean = "speed-profile".equals(mode) ? "speed-profile" : "speed";
        getPrefs(context).edit().putString(KEY_MODE_PREFIX + packageName, clean).apply();
    }

    public static boolean isPackageExcluded(Context context, String packageName) {
        return getPrefs(context).getStringSet(KEY_EXCLUDED_PACKAGES, Collections.<String>emptySet()).contains(packageName);
    }

    /**
     * Si la app se actualizó después de haber sido marcada como omitida,
     * se limpia su exclusión para darle una nueva oportunidad.
     */
    public static boolean isPackageExcludedForUpdate(Context context, String packageName, long lastUpdateTime) {
        if (!isPackageExcluded(context, packageName)) return false;
        long exclTime = getPrefs(context).getLong(KEY_EXCLUDED_TIME_PREFIX + packageName, 0L);
        if (lastUpdateTime > 0 && exclTime > 0 && lastUpdateTime > exclTime) {
            setPackageExcluded(context, packageName, false, lastUpdateTime);
            return false;
        }
        return true;
    }

    public static void setPackageExcluded(Context context, String packageName, boolean excluded) {
        setPackageExcluded(context, packageName, excluded, 0L);
    }

    public static void setPackageExcluded(Context context, String packageName, boolean excluded, long appUpdateTime) {
        SharedPreferences prefs = getPrefs(context);
        Set<String> current = new HashSet<>(prefs.getStringSet(KEY_EXCLUDED_PACKAGES, Collections.<String>emptySet()));
        SharedPreferences.Editor editor = prefs.edit();
        if (excluded) {
            current.add(packageName);
            if (appUpdateTime > 0) {
                editor.putLong(KEY_EXCLUDED_TIME_PREFIX + packageName, appUpdateTime);
            }
        } else {
            current.remove(packageName);
            editor.remove(KEY_EXCLUDED_TIME_PREFIX + packageName);
        }
        editor.putStringSet(KEY_EXCLUDED_PACKAGES, current).apply();
    }

    public static void setLastCompiledUpdateTime(Context context, String packageName, long appUpdateTime) {
        getPrefs(context).edit().putLong(KEY_LAST_COMPILE_TIME_PREFIX + packageName, appUpdateTime).apply();
    }

    public static long getLastCompiledUpdateTime(Context context, String packageName) {
        return getPrefs(context).getLong(KEY_LAST_COMPILE_TIME_PREFIX + packageName, 0L);
    }

    // --- Launch Benchmark persistence ---
    public static void saveLaunchBenchmark(Context context, String pkg, long versionCode, long updateTime, long beforeMs, long afterMs) {
        String val = versionCode + "|" + updateTime + "|" + beforeMs + "|" + afterMs;
        getPrefs(context).edit().putString(KEY_LAUNCH_PREFIX + pkg, val).apply();
    }

    public static String getFormattedLaunchBenchmark(Context context, String pkg, long currentVer, long currentUpdateTime) {
        String raw = getPrefs(context).getString(KEY_LAUNCH_PREFIX + pkg, null);
        if (raw == null || raw.isEmpty()) return null;
        String[] parts = raw.split("\\|");
        if (parts.length != 4) return null;
        try {
            long ver = Long.parseLong(parts[0]);
            long upd = Long.parseLong(parts[1]);
            long beforeMs = Long.parseLong(parts[2]);
            long afterMs = Long.parseLong(parts[3]);
            boolean stale = (currentVer > 0 && ver != currentVer) || (currentUpdateTime > 0 && upd != currentUpdateTime);
            if (beforeMs > 0 && afterMs > 0) {
                int pct = (int) Math.round(((beforeMs - afterMs) * 100.0) / beforeMs);
                String beforeSec = String.format(Locale.US, "%.2fs", beforeMs / 1000.0);
                String afterSec = String.format(Locale.US, "%.2fs", afterMs / 1000.0);
                String delta = pct > 0 ? (" (-" + pct + "%)") : "";
                return "⚡ " + beforeSec + " → " + afterSec + delta + (stale ? " [antiguo]" : "");
            } else if (afterMs > 0) {
                String afterSec = String.format(Locale.US, "%.2fs", afterMs / 1000.0);
                return "⚡ Arranque: " + afterSec + (stale ? " [antiguo]" : "");
            }
        } catch (Throwable ignored) {}
        return null;
    }

    // --- Guard para restaurar una app si un benchmark fue interrumpido ---
    public static void setRestorePending(Context context, String pkg, String mode) {
        getPrefs(context).edit()
            .putString(KEY_RESTORE_PENDING_PKG, pkg)
            .putString(KEY_RESTORE_PENDING_MODE, mode != null ? mode : "speed")
            .apply();
    }

    public static void clearRestorePending(Context context) {
        getPrefs(context).edit()
            .remove(KEY_RESTORE_PENDING_PKG)
            .remove(KEY_RESTORE_PENDING_MODE)
            .apply();
    }

    public static String getRestorePendingPkg(Context context) {
        return getPrefs(context).getString(KEY_RESTORE_PENDING_PKG, null);
    }

    public static String getRestorePendingMode(Context context) {
        return getPrefs(context).getString(KEY_RESTORE_PENDING_MODE, "speed");
    }

    // --- Self-Compile tracking ---
    public static boolean isSelfCompiled(Context context, long versionCode, long updateTime) {
        SharedPreferences prefs = getPrefs(context);
        return prefs.getLong(KEY_SELF_COMPILED_VER, -1) == versionCode &&
               prefs.getLong(KEY_SELF_COMPILED_TIME, -1) == updateTime;
    }

    public static void markSelfCompiled(Context context, long versionCode, long updateTime) {
        getPrefs(context).edit()
            .putLong(KEY_SELF_COMPILED_VER, versionCode)
            .putLong(KEY_SELF_COMPILED_TIME, updateTime)
            .apply();
    }

    // --- Animation scale originals ---
    public static boolean hasAnimationOriginals(Context context) {
        return getPrefs(context).getBoolean(KEY_ANIM_HAS_ORIG, false);
    }

    public static void saveAnimationOriginalsIfAbsent(Context context, String win, String trans, String anim) {
        SharedPreferences prefs = getPrefs(context);
        if (prefs.getBoolean(KEY_ANIM_HAS_ORIG, false)) return;
        prefs.edit()
            .putBoolean(KEY_ANIM_HAS_ORIG, true)
            .putString(KEY_ANIM_ORIG_WIN, win != null ? win : "1")
            .putString(KEY_ANIM_ORIG_TRANS, trans != null ? trans : "1")
            .putString(KEY_ANIM_ORIG_ANIM, anim != null ? anim : "1")
            .apply();
    }

    public static String[] getAnimationOriginals(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return new String[] {
            prefs.getString(KEY_ANIM_ORIG_WIN, "1"),
            prefs.getString(KEY_ANIM_ORIG_TRANS, "1"),
            prefs.getString(KEY_ANIM_ORIG_ANIM, "1")
        };
    }

    public static void clearAnimationOriginals(Context context) {
        getPrefs(context).edit()
            .putBoolean(KEY_ANIM_HAS_ORIG, false)
            .remove(KEY_ANIM_ORIG_WIN)
            .remove(KEY_ANIM_ORIG_TRANS)
            .remove(KEY_ANIM_ORIG_ANIM)
            .apply();
    }
}
