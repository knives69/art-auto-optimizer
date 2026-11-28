package dev.art.optimizer;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Herramientas seguras inspiradas en SideSpeed ejecutadas vía Shizuku:
 * - Salud de la TV (Modelo, Android/SDK, ABI, RAM, Almacenamiento)
 * - Liberar cachés de apps (`pm trim-caches`)
 * - Velocidad de animaciones UI (`1x / 0.5x / 0x` + Restaurar originales con protección Fire OS)
 * - Medición real de arranque en frío (`am start -W -S`) antes y después de compilar
 */
public class TvTools {

    private static final String KEY_WIN = "window_animation_scale";
    private static final String KEY_TRANS = "transition_animation_scale";
    private static final String KEY_ANIM = "animator_duration_scale";
    private static final Pattern TOTAL_TIME_PATTERN = Pattern.compile("TotalTime:\\s*(\\d+)");

    public static class DeviceHealth {
        public final String model;
        public final String androidVersion;
        public final int sdk;
        public final String primaryAbi;
        public final boolean isFireOs;
        public final long ramAvailBytes;
        public final long ramTotalBytes;
        public final long storageFreeBytes;
        public final long storageTotalBytes;

        public DeviceHealth(
            String model, String androidVersion, int sdk, String primaryAbi, boolean isFireOs,
            long ramAvailBytes, long ramTotalBytes, long storageFreeBytes, long storageTotalBytes
        ) {
            this.model = model;
            this.androidVersion = androidVersion;
            this.sdk = sdk;
            this.primaryAbi = primaryAbi;
            this.isFireOs = isFireOs;
            this.ramAvailBytes = ramAvailBytes;
            this.ramTotalBytes = ramTotalBytes;
            this.storageFreeBytes = storageFreeBytes;
            this.storageTotalBytes = storageTotalBytes;
        }
    }

    public interface BenchmarkCallback {
        void onStep(String message);
        void onComplete(boolean success, String summary);
    }

    public static boolean isFireOs(Context context) {
        try {
            if (context.getPackageManager().hasSystemFeature("amazon.hardware.fire_tv")) {
                return true;
            }
        } catch (Throwable ignored) {}
        String mfg = Build.MANUFACTURER != null ? Build.MANUFACTURER.toLowerCase(Locale.US) : "";
        String model = Build.MODEL != null ? Build.MODEL.toUpperCase(Locale.US) : "";
        return mfg.contains("amazon") && model.startsWith("AFT");
    }

    public static DeviceHealth readDeviceHealth(Context context) {
        long freeStorage = 0L;
        long totalStorage = 0L;
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            freeStorage = stat.getAvailableBytes();
            totalStorage = stat.getTotalBytes();
        } catch (Throwable ignored) {}

        long availRam = 0L;
        long totalRam = 0L;
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                availRam = mi.availMem;
                totalRam = mi.totalMem;
            }
        } catch (Throwable ignored) {}

        String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
            ? Build.SUPPORTED_ABIS[0] : "desconocida";

        return new DeviceHealth(
            Build.MODEL,
            Build.VERSION.RELEASE,
            Build.VERSION.SDK_INT,
            abi,
            isFireOs(context),
            availRam,
            totalRam,
            freeStorage,
            totalStorage
        );
    }

    public static String formatBytes(long bytes) {
        long b = Math.max(0L, bytes);
        if (b < 1_000_000_000L) {
            return (b / 1_000_000L) + " MB";
        }
        return String.format(Locale.US, "%.1f GB", b / 1_000_000_000.0);
    }

    /** Limpia cachés de aplicaciones sin borrar datos ni sesiones y retorna bytes liberados. */
    public static long trimAppCaches(Context context) {
        if (!ShizukuRunner.hasPermission()) return -1L;
        long before = readDeviceHealth(context).storageFreeBytes;
        ShizukuRunner.CommandResult res = ShizukuRunner.exec("pm", "trim-caches", "999999999999999");
        if (res.exitCode != 0) {
            AppLog.log(context, "[HERRAMIENTAS] Error al limpiar cachés: " + res.output());
            return -1L;
        }
        long after = readDeviceHealth(context).storageFreeBytes;
        long freed = Math.max(0L, after - before);
        AppLog.log(context, "[HERRAMIENTAS] Cachés limpiadas. Espacio liberado: " + formatBytes(freed));
        return freed;
    }

    public static String getAnimationScale(String key) {
        ShizukuRunner.CommandResult res = ShizukuRunner.exec("settings", "get", "global", key);
        if (res.exitCode != 0) return null;
        String val = res.stdout.trim();
        if (val.isEmpty() || "null".equalsIgnoreCase(val)) return null;
        return val;
    }

    public static String describeCurrentAnimationSpeed(Context context) {
        String win = getAnimationScale(KEY_WIN);
        String trans = getAnimationScale(KEY_TRANS);
        if (win == null || trans == null) return "Desconocida";
        try {
            double w = Double.parseDouble(win);
            double t = Double.parseDouble(trans);
            if (!isFireOs(context)) {
                String anim = getAnimationScale(KEY_ANIM);
                if (anim == null) return win + "x";
                double a = Double.parseDouble(anim);
                if (w != t || w != a) return "Personalizada (" + win + "/" + trans + "/" + anim + ")";
            } else if (w != t) {
                return "Personalizada (" + win + "/" + trans + ")";
            }
            if (w == 1.0) return "Normal (1x)";
            if (w == 0.5) return "Rápida (0.5x)";
            if (w == 0.0) return "Desactivadas (0x)";
            return win + "x";
        } catch (Throwable t) {
            return win;
        }
    }

    public static boolean applyAnimationScale(Context context, String value) {
        if (!ShizukuRunner.hasPermission()) return false;
        String origWin = getAnimationScale(KEY_WIN);
        String origTrans = getAnimationScale(KEY_TRANS);
        String origAnim = getAnimationScale(KEY_ANIM);
        AppPreferences.saveAnimationOriginalsIfAbsent(context, origWin, origTrans, origAnim);

        boolean ok1 = ShizukuRunner.exec("settings", "put", "global", KEY_WIN, value).exitCode == 0;
        boolean ok2 = ShizukuRunner.exec("settings", "put", "global", KEY_TRANS, value).exitCode == 0;
        boolean ok3 = true;
        // En Fire OS tocar animator_duration_scale rompe el panel de Ajustes
        if (!isFireOs(context)) {
            ok3 = ShizukuRunner.exec("settings", "put", "global", KEY_ANIM, value).exitCode == 0;
        }
        boolean ok = ok1 && ok2 && ok3;
        if (ok) {
            AppLog.log(context, "[HERRAMIENTAS] Velocidad de animaciones ajustada a " + value + "x");
        }
        return ok;
    }

    public static boolean restoreAnimationScales(Context context) {
        if (!ShizukuRunner.hasPermission()) return false;
        String[] orig = AppPreferences.getAnimationOriginals(context);
        boolean ok1 = ShizukuRunner.exec("settings", "put", "global", KEY_WIN, orig[0]).exitCode == 0;
        boolean ok2 = ShizukuRunner.exec("settings", "put", "global", KEY_TRANS, orig[1]).exitCode == 0;
        boolean ok3 = ShizukuRunner.exec("settings", "put", "global", KEY_ANIM, orig[2]).exitCode == 0;
        if (ok1 && ok2 && ok3) {
            AppPreferences.clearAnimationOriginals(context);
            AppLog.log(context, "[HERRAMIENTAS] Animaciones restauradas a valores originales (" + orig[0] + "x)");
            return true;
        }
        return false;
    }

    /** Resuelve la Activity principal de lanzamiento de una app (Leanback primero). */
    public static String resolveLaunchActivity(Context context, String pkg) {
        PackageManager pm = context.getPackageManager();
        String[] categories = { Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER };
        for (String cat : categories) {
            try {
                Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(cat).setPackage(pkg);
                List<ResolveInfo> matches = pm.queryIntentActivities(intent, 0);
                if (matches != null && !matches.isEmpty()) {
                    for (ResolveInfo ri : matches) {
                        if (ri.activityInfo != null && pkg.equals(ri.activityInfo.packageName)) {
                            String name = ri.activityInfo.name;
                            if (name == null || name.isEmpty()) continue;
                            if (name.startsWith(".")) return pkg + name;
                            if (!name.contains(".")) return pkg + "." + name;
                            return name;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static long measureSingleLaunchMs(Context context, String pkg, String cls) {
        long ms = -1L;
        try {
            ShizukuRunner.CommandResult res = ShizukuRunner.exec("am", "start", "-W", "-S", "-n", pkg + "/" + cls);
            if (res.exitCode == 0 && res.stdout != null) {
                Matcher m = TOTAL_TIME_PATTERN.matcher(res.stdout);
                if (m.find()) {
                    ms = Long.parseLong(m.group(1));
                }
            }
        } catch (Throwable ignored) {
        } finally {
            ShizukuRunner.exec("am", "force-stop", pkg);
            try {
                Thread.sleep(400);
            } catch (InterruptedException ignored) {}
            ShizukuRunner.exec(
                "am", "start",
                "--activity-clear-top", "--activity-single-top",
                "-n", context.getPackageName() + "/.MainActivity"
            );
            try {
                Thread.sleep(500);
            } catch (InterruptedException ignored) {}
        }
        return ms;
    }

    /** Mide la mediana de 3 arranques en frío (`am start -W -S`). */
    public static long measureMedianLaunchMs(Context context, String pkg, String cls, int runs) {
        List<Long> samples = new ArrayList<>();
        for (int i = 0; i < runs; i++) {
            long ms = measureSingleLaunchMs(context, pkg, cls);
            if (ms <= 0) return -1L;
            samples.add(ms);
        }
        Collections.sort(samples);
        return samples.get(samples.size() / 2);
    }

    /** Si quedó alguna app sin restaurar por cierre inesperado en mitad de un benchmark, la recompila. */
    public static void restorePendingAsync(final Context context) {
        final String pkg = AppPreferences.getRestorePendingPkg(context);
        if (pkg == null || pkg.isEmpty()) return;
        final String mode = AppPreferences.getRestorePendingMode(context);

        new Thread(new Runnable() {
            @Override
            public void run() {
                if (!ShizukuRunner.waitForBinder(3000)) return;
                AppLog.log(context, "[RECUPERACIÓN] Restaurando compilación de " + pkg + "...");
                boolean ok = ShizukuRunner.optimizePackage(context, pkg, true, mode);
                if (ok) {
                    AppPreferences.clearRestorePending(context);
                }
            }
        }, "art-restore-pending").start();
    }

    /**
     * Mide arranque real ANTES y DESPUÉS de compilar (mediana de 3 inicios).
     * Protegido con `setRestorePending` en caso de que la app ya estuviera compilada y se resetee brevemente.
     */
    public static void runBeforeAfterBenchmarkAsync(final Context context, final AppItem item, final BenchmarkCallback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                String cls = resolveLaunchActivity(context, item.packageName);
                if (cls == null) {
                    cb.onComplete(false, "Esta app no tiene actividad lanzable en TV.");
                    return;
                }

                long beforeMs = -1L;
                long afterMs = -1L;
                boolean wasAlreadyOptimized = item.satisfiesTarget();

                if (wasAlreadyOptimized) {
                    AppPreferences.setRestorePending(context, item.packageName, item.targetMode);
                    try {
                        cb.onStep("1/3 Midiendo arranque SIN compilar (3x)...");
                        ShizukuRunner.exec("am", "force-stop", item.packageName);
                        ShizukuRunner.runCompileCommand(item.packageName, "verify", true);
                        beforeMs = measureMedianLaunchMs(context, item.packageName, cls, 3);

                        cb.onStep("2/3 Recompilando en '" + item.targetMode + "'...");
                        boolean ok = ShizukuRunner.optimizePackage(context, item.packageName, true, item.targetMode);
                        if (ok) {
                            AppPreferences.clearRestorePending(context);
                        }

                        if (beforeMs <= 0) {
                            cb.onComplete(false, "No se pudo leer TotalTime al iniciar " + item.label);
                            return;
                        }

                        cb.onStep("3/3 Midiendo arranque OPTIMIZADO (3x)...");
                        afterMs = measureMedianLaunchMs(context, item.packageName, cls, 3);
                    } finally {
                        // Garantizar restauración incluso si hubo fallo
                        if (AppPreferences.getRestorePendingPkg(context) != null) {
                            boolean restored = ShizukuRunner.optimizePackage(context, item.packageName, true, item.targetMode);
                            if (restored) AppPreferences.clearRestorePending(context);
                        }
                    }
                } else {
                    cb.onStep("1/3 Midiendo arranque ANTES (3x)...");
                    beforeMs = measureMedianLaunchMs(context, item.packageName, cls, 3);
                    if (beforeMs <= 0) {
                        cb.onComplete(false, "No se pudo medir el arranque de " + item.label);
                        return;
                    }

                    cb.onStep("2/3 Compilando en modo '" + item.targetMode + "'...");
                    boolean ok = ShizukuRunner.optimizePackage(context, item.packageName, true, item.targetMode);
                    if (!ok) {
                        cb.onComplete(false, item.label + " no se pudo compilar a " + item.targetMode);
                        return;
                    }

                    cb.onStep("3/3 Midiendo arranque DESPUÉS (3x)...");
                    afterMs = measureMedianLaunchMs(context, item.packageName, cls, 3);
                }

                if (beforeMs > 0 && afterMs > 0) {
                    AppPreferences.saveLaunchBenchmark(context, item.packageName, item.versionCode, item.lastUpdateTime, beforeMs, afterMs);
                    String formatted = AppPreferences.getFormattedLaunchBenchmark(context, item.packageName, item.versionCode, item.lastUpdateTime);
                    item.launchSummary = formatted;
                    AppLog.log(context, "[BENCHMARK] " + item.label + ": " + formatted);
                    cb.onComplete(true, formatted);
                } else {
                    cb.onComplete(false, "Error midiendo el arranque tras compilar.");
                }
            }
        }, "art-launch-bench").start();
    }
}
