package dev.art.optimizer;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

public class ShizukuRunner {

    private static final Set<String> STORE_INSTALLERS = new HashSet<>(Arrays.asList(
        "com.android.vending",
        "com.amazon.venezia",
        "com.sec.android.app.samsungapps",
        "com.huawei.appmarket",
        "com.xiaomi.market",
        "com.oppo.market",
        "com.vivo.appstore",
        "com.google.android.feedback"
    ));

    public static class CommandResult {
        public final int exitCode;
        public final String stdout;
        public final String stderr;

        public CommandResult(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
        }

        public String output() {
            return (stdout + " " + stderr).trim();
        }
    }

    public interface ProgressCallback {
        void onProgress(String currentPackage, int current, int total);
    }

    public interface PackageUpdateListener {
        void onPackageOptimized(String packageName, DexoptParser.PackageDexState newState);
    }

    private static volatile PackageUpdateListener packageListener;
    private static final Object SELF_COMPILE_LOCK = new Object();

    public static void setPackageUpdateListener(PackageUpdateListener listener) {
        packageListener = listener;
    }

    public static void notifyPackageUpdated(String packageName, DexoptParser.PackageDexState newState) {
        PackageUpdateListener l = packageListener;
        if (l != null) {
            try {
                l.onPackageOptimized(packageName, newState);
            } catch (Throwable ignored) {}
        }
    }

    public static boolean isShizukuAvailable() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean hasPermission() {
        if (!isShizukuAvailable()) return false;
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean waitForBinder(long timeoutMs) {
        if (hasPermission()) return true;
        long deadline = android.os.SystemClock.uptimeMillis() + timeoutMs;
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            try {
                if (hasPermission()) return true;
                Thread.sleep(200);
            } catch (InterruptedException e) {
                break;
            }
        }
        return hasPermission();
    }

    public static CommandResult exec(String... command) {
        if (!hasPermission()) {
            return new CommandResult(-1, "", "Permiso de Shizuku no concedido");
        }

        try {
            IBinder binder = Shizuku.getBinder();
            if (binder == null) {
                return new CommandResult(-1, "", "Binder de Shizuku nulo");
            }

            IShizukuService service = IShizukuService.Stub.asInterface(binder);
            if (service == null) {
                return new CommandResult(-1, "", "No se pudo obtener el servicio Shizuku");
            }

            IRemoteProcess process = service.newProcess(command, null, null);
            if (process == null) {
                return new CommandResult(-1, "", "Fallo al instanciar el proceso remoto");
            }

            StringBuilder stdout = new StringBuilder();
            ParcelFileDescriptor pfdOut = process.getInputStream();
            if (pfdOut != null) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new ParcelFileDescriptor.AutoCloseInputStream(pfdOut)
                ));
                String line;
                while ((line = reader.readLine()) != null) {
                    stdout.append(line).append("\n");
                }
                reader.close();
            }

            StringBuilder stderr = new StringBuilder();
            ParcelFileDescriptor pfdErr = process.getErrorStream();
            if (pfdErr != null) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new ParcelFileDescriptor.AutoCloseInputStream(pfdErr)
                ));
                String line;
                while ((line = reader.readLine()) != null) {
                    stderr.append(line).append("\n");
                }
                reader.close();
            }

            int exitCode = process.waitFor();
            return new CommandResult(exitCode, stdout.toString(), stderr.toString());

        } catch (Throwable t) {
            return new CommandResult(-1, "", t.getMessage() != null ? t.getMessage() : "Error de ejecución");
        }
    }

    /** Lectura individual con `dumpsys package <pkg>` */
    public static DexoptParser.PackageDexState getPackageDexState(String packageName) {
        CommandResult res = exec("dumpsys", "package", packageName);
        if (res.exitCode != 0 || res.stdout.isEmpty()) {
            return new DexoptParser.PackageDexState("desconocido", false, false, false);
        }
        return DexoptParser.parseSingle(res.stdout, packageName);
    }

    /** Lectura masiva en UNA sola llamada `dumpsys package dexopt` */
    public static Map<String, DexoptParser.PackageDexState> getAllPackageDexStates() {
        CommandResult res = exec("dumpsys", "package", "dexopt");
        if (res.exitCode == 0 && !res.stdout.isEmpty()) {
            return DexoptParser.parseAll(res.stdout);
        }
        return Collections.emptyMap();
    }

    /**
     * Ejecuta `pm compile -m <mode> -f <pkg>` y si falla recurre a `cmd package compile -m <mode> -f <pkg>`.
     * En segundo plano (`!highPriority`) envuelve la orden en `nice -n 19`.
     */
    public static CommandResult runCompileCommand(String packageName, String mode, boolean highPriority) {
        String cleanMode = "speed-profile".equals(mode) ? "speed-profile"
                         : ("verify".equals(mode) ? "verify" : "speed");

        CommandResult res;
        if (highPriority) {
            res = exec("pm", "compile", "-m", cleanMode, "-f", packageName);
        } else {
            res = exec("nice", "-n", "19", "pm", "compile", "-m", cleanMode, "-f", packageName);
        }

        if (res.exitCode == 0 && res.stdout.contains("Success")) {
            return res;
        }

        if (highPriority) {
            return exec("cmd", "package", "compile", "-m", cleanMode, "-f", packageName);
        } else {
            return exec("nice", "-n", "19", "cmd", "package", "compile", "-m", cleanMode, "-f", packageName);
        }
    }

    public static boolean optimizePackage(Context context, String packageName, boolean highPriority) {
        return optimizePackage(context, packageName, highPriority, AppPreferences.getPackageMode(context, packageName), highPriority ? "manual" : "auto");
    }

    public static boolean optimizePackage(Context context, String packageName, boolean highPriority, String mode) {
        return optimizePackage(context, packageName, highPriority, mode, highPriority ? "manual" : "auto");
    }

    public static boolean optimizePackage(Context context, String packageName, boolean highPriority, String mode, String trigger) {
        if (!hasPermission()) {
            AppLog.log(context, "[ERROR] " + packageName + ": Shizuku sin permisos");
            return false;
        }

        String targetMode = "speed-profile".equals(mode) ? "speed-profile" : "speed";

        long updateTime = 0L;
        String label = packageName;
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo pi = pm.getPackageInfo(packageName, 0);
            updateTime = pi.lastUpdateTime;
            ApplicationInfo ai = pi.applicationInfo;
            if (ai != null) {
                CharSequence cs = pm.getApplicationLabel(ai);
                if (cs != null && !cs.toString().trim().isEmpty()) {
                    label = cs.toString().trim();
                }
            }
        } catch (Throwable ignored) {}

        // 1. Comprobación rápida antes de compilar
        DexoptParser.PackageDexState state = getPackageDexState(packageName);
        if (state.satisfiesTarget(targetMode)) {
            AppPreferences.setPackageExcluded(context, packageName, false, updateTime);
            AppPreferences.setLastCompiledUpdateTime(context, packageName, updateTime);
            AppLog.log(context, "[SKIP] " + packageName + " ya está en modo '" + state.filter + "'");
            notifyPackageUpdated(packageName, state);
            return true;
        }

        // 2. Condiciones de seguridad en segundo plano
        if (!highPriority) {
            boolean safe = "install".equalsIgnoreCase(trigger)
                ? SystemLoadMonitor.isSafeToOptimizeForInstall(context)
                : SystemLoadMonitor.isSafeToOptimize(context);
            if (!safe) {
                AppLog.log(context, "[ESPERA] " + packageName + ": Pospuesto por reposo o CPU ocupada.");
                return false;
            }
        }

        if (highPriority) {
            AppLog.log(context, "[MANUAL] Compilando " + packageName + " en '" + targetMode + "' (MÁXIMA PRIORIDAD)...");
        } else {
            AppLog.log(context, "[FONDO] Compilando " + packageName + " en '" + targetMode + "' (nice 19)...");
        }

        // 3. Detener la aplicación para liberar dex/vdex bloqueados
        exec("am", "force-stop", packageName);

        // 4. Compilar (pm compile -> fallback cmd package compile)
        CommandResult compileRes = runCompileCommand(packageName, targetMode, highPriority);

        // 5. Verificar resultado real en ART
        DexoptParser.PackageDexState newState = getPackageDexState(packageName);
        if (newState.satisfiesTarget(targetMode)) {
            AppPreferences.setPackageExcluded(context, packageName, false, updateTime);
            AppPreferences.setLastCompiledUpdateTime(context, packageName, updateTime);
            AppPreferences.addCompileHistoryEntry(context, packageName, label, newState.filter, true, trigger);
            AppLog.log(context, "[ÉXITO] " + packageName + " compilado en '" + newState.filter + "'");
            notifyPackageUpdated(packageName, newState);
            return true;
        } else {
            AppPreferences.setPackageExcluded(context, packageName, true, updateTime);
            AppPreferences.addCompileHistoryEntry(context, packageName, label, newState.filter, false, trigger);
            AppLog.log(context, "[OMITIDA] " + packageName + " no admite '" + targetMode + "' (estado: " + newState.filter + "). Marcada como omitida.");
            notifyPackageUpdated(packageName, newState);
            return false;
        }
    }

    /**
     * Auto-compila nuestra propia app (una sola vez por versión/actualización) en segundo plano.
     * Nunca hace force-stop de nosotros mismos y solo corre si no es compilación debuggable.
     */
    public static void trySelfCompileAsync(final Context context) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                synchronized (SELF_COMPILE_LOCK) {
                    try {
                        if (!hasPermission()) return;
                        String ownPkg = context.getPackageName();
                        PackageManager pm = context.getPackageManager();
                        PackageInfo pi = pm.getPackageInfo(ownPkg, 0);
                        ApplicationInfo ai = pi.applicationInfo;
                        if (ai != null && (ai.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                            return;
                        }
                        long verCode = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
                        long updTime = pi.lastUpdateTime;
                        if (AppPreferences.isSelfCompiled(context, verCode, updTime)) {
                            return;
                        }

                        DexoptParser.PackageDexState current = getPackageDexState(ownPkg);
                        if (current.isSpeed) {
                            AppPreferences.markSelfCompiled(context, verCode, updTime);
                            return;
                        }

                        CommandResult res = runCompileCommand(ownPkg, "speed", false);
                        DexoptParser.PackageDexState after = getPackageDexState(ownPkg);
                        if (after.isSpeed || (res.exitCode == 0 && res.stdout.contains("Success"))) {
                            AppPreferences.markSelfCompiled(context, verCode, updTime);
                            AppLog.log(context, "[AUTO] ART Auto-Optimizer auto-compilado a 'speed' ✔");
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }, "art-self-compile").start();
    }

    private static String getInstallerPackage(PackageManager pm, String pkg) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                return pm.getInstallSourceInfo(pkg).getInstallingPackageName();
            } else {
                @SuppressWarnings("deprecation")
                String installer = pm.getInstallerPackageName(pkg);
                return installer;
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isPackageSideloaded(Context context, String pkg) {
        try {
            PackageManager pm = context.getPackageManager();
            String installer = getInstallerPackage(pm, pkg);
            return installer == null || !STORE_INSTALLERS.contains(installer);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static int runMaintenanceSweep(Context context, int scope, String trigger) {
        if (!hasPermission()) return 0;
        List<AppItem> apps = loadUserApps(context);
        int compiled = 0;
        for (AppItem app : apps) {
            if (scope == AppPreferences.SCOPE_SIDELOADED && !app.isSideloaded) {
                continue;
            }
            if (app.satisfiesTarget() || app.isNonOptimizable) {
                continue;
            }
            if (!SystemLoadMonitor.isSafeToOptimize(context)) {
                AppLog.log(context, "[PAUSA] Mantenimiento en pausa por uso de TV o CPU.");
                break;
            }
            boolean ok = optimizePackage(context, app.packageName, false, app.targetMode, trigger);
            if (ok) compiled++;
            try {
                Thread.sleep(2000);
            } catch (InterruptedException ignored) {}
        }
        return compiled;
    }

    public static List<AppItem> loadUserApps(Context context) {
        List<AppItem> list = new ArrayList<>();
        if (!hasPermission()) return list;

        CommandResult listRes = exec("pm", "list", "packages", "-3");
        if (listRes.exitCode != 0) return list;

        // UNA sola llamada para todas las apps (20x+ más rápido)
        Map<String, DexoptParser.PackageDexState> allStates = getAllPackageDexStates();

        PackageManager pm = context.getPackageManager();
        String myPkg = context.getPackageName();

        for (String line : listRes.stdout.split("\n")) {
            line = line.trim();
            if (!line.startsWith("package:")) continue;

            String pkg = line.substring(8).trim();
            if (pkg.isEmpty() || pkg.equals(myPkg)) continue;

            String label = pkg;
            Drawable icon = null;
            boolean isSideloaded = true;
            long lastUpdateTime = 0L;
            long versionCode = 0L;

            try {
                PackageInfo pi = pm.getPackageInfo(pkg, 0);
                lastUpdateTime = pi.lastUpdateTime;
                versionCode = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
                ApplicationInfo ai = pi.applicationInfo;
                if (ai != null) {
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (cs != null && !cs.toString().trim().isEmpty()) {
                        label = cs.toString();
                    }
                    icon = pm.getApplicationIcon(ai);
                }
                String installer = getInstallerPackage(pm, pkg);
                if (installer != null && STORE_INSTALLERS.contains(installer)) {
                    isSideloaded = false;
                }
            } catch (Throwable ignored) {}

            DexoptParser.PackageDexState state = allStates.get(pkg);
            if (state == null) {
                state = getPackageDexState(pkg);
            }

            String targetMode = AppPreferences.getPackageMode(context, pkg);
            boolean isExcluded = AppPreferences.isPackageExcludedForUpdate(context, pkg, lastUpdateTime);
            boolean satisfies = state.satisfiesTarget(targetMode);
            boolean isNonOptimizable = (state.isCmdlineVerify || isExcluded) && !satisfies;

            String launchSummary = AppPreferences.getFormattedLaunchBenchmark(context, pkg, versionCode, lastUpdateTime);

            list.add(new AppItem(
                pkg,
                label,
                isSideloaded,
                lastUpdateTime,
                versionCode,
                state.isSpeed,
                state.isSpeedProfile,
                isNonOptimizable,
                state.filter,
                targetMode,
                launchSummary,
                icon
            ));
        }

        // Ordenar: 1) Pendientes (externas primero), 2) Omitidas, 3) Optimizadas
        Collections.sort(list, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                int scoreA = a.satisfiesTarget() ? 2 : (a.isNonOptimizable ? 1 : 0);
                int scoreB = b.satisfiesTarget() ? 2 : (b.isNonOptimizable ? 1 : 0);
                if (scoreA != scoreB) {
                    return Integer.compare(scoreA, scoreB);
                }
                if (scoreA == 0 && a.isSideloaded != b.isSideloaded) {
                    return a.isSideloaded ? -1 : 1;
                }
                return a.label.compareToIgnoreCase(b.label);
            }
        });

        return list;
    }

    public static void optimizeAllUserPackages(Context context, boolean highPriority, ProgressCallback callback) {
        if (!hasPermission()) {
            AppLog.log(context, "[ERROR] No se puede iniciar barrido: Shizuku sin permisos");
            return;
        }

        String modeText = highPriority ? "MÁXIMA PRIORIDAD (Manual)" : "Segundo plano (nice 19)";
        AppLog.log(context, "--- Iniciando comprobación en modo " + modeText + " ---");

        List<AppItem> apps = loadUserApps(context);
        int total = apps.size();
        AppLog.log(context, "Se encontraron " + total + " aplicaciones de usuario");

        int optimizedCount = 0;
        int skippedCount = 0;

        for (int i = 0; i < total; i++) {
            AppItem item = apps.get(i);
            if (callback != null) {
                callback.onProgress(item.packageName, i + 1, total);
            }

            if (item.satisfiesTarget()) {
                skippedCount++;
                AppLog.log(context, "[OK] (" + (i + 1) + "/" + total + ") " + item.label + " ya en " + item.currentFilter);
            } else if (item.isNonOptimizable) {
                skippedCount++;
                AppLog.log(context, "[OMITIDA] (" + (i + 1) + "/" + total + ") " + item.label + " marcada como no optimizable");
            } else {
                if (!highPriority && !SystemLoadMonitor.isSafeToOptimize(context)) {
                    AppLog.log(context, "[PAUSA] Sistema ocupado o TV en reposo. Pausando barrido.");
                    break;
                }

                boolean ok = optimizePackage(context, item.packageName, highPriority, item.targetMode);
                if (ok) {
                    optimizedCount++;
                    if ("speed-profile".equals(item.targetMode)) {
                        item.isSpeedProfile = true;
                        item.currentFilter = "speed-profile";
                    } else {
                        item.isSpeed = true;
                        item.currentFilter = "speed";
                    }
                }

                try {
                    Thread.sleep(highPriority ? 800 : 2500);
                } catch (InterruptedException ignored) {}
            }
        }

        AppLog.log(context, "--- Finalizado: " + optimizedCount + " compiladas, " + skippedCount + " ya listas/omitidas ---");
    }
}
