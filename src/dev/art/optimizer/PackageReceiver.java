package dev.art.optimizer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.BatteryManager;

public class PackageReceiver extends BroadcastReceiver {

    public static boolean isDeviceCharging(Context context) {
        try {
            IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent batteryStatus = context.registerReceiver(null, ifilter);
            if (batteryStatus == null) return false;
            int status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            return status == BatteryManager.BATTERY_STATUS_CHARGING ||
                   status == BatteryManager.BATTERY_STATUS_FULL;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void onReceive(final Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;

        String action = intent.getAction();
        boolean isAdded = Intent.ACTION_PACKAGE_ADDED.equals(action);
        boolean isReplaced = Intent.ACTION_PACKAGE_REPLACED.equals(action);
        if (!isAdded && !isReplaced) {
            return;
        }

        // Al actualizar una app Android emite PACKAGE_ADDED(EXTRA_REPLACING=true) seguido de PACKAGE_REPLACED:
        // ignoramos el primero para no compilar dos veces seguidas.
        if (isAdded && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
            return;
        }

        if (!AppPreferences.isAutoInstallEnabled(context)) {
            return;
        }

        Uri data = intent.getData();
        if (data == null) return;
        final String packageName = data.getSchemeSpecificPart();
        if (packageName == null || packageName.equals(context.getPackageName())) {
            return;
        }

        AppLog.log(context, "[EVENTO] App instalada o actualizada: " + packageName);
        AppPreferences.setPackageExcluded(context, packageName, false);

        int scope = AppPreferences.getAutoScope(context);
        if (scope == AppPreferences.SCOPE_SIDELOADED && !ShizukuRunner.isPackageSideloaded(context, packageName)) {
            AppLog.log(context, "[AUTO-INSTALL] " + packageName + " es de tienda (omitida por alcance: solo sideloaded).");
            return;
        }

        // Programar en JobScheduler para ejecución protegida sin límite de broadcast receiver
        ArtJobService.schedulePackageCompile(context, packageName);

        final PendingResult pendingResult = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!ShizukuRunner.waitForBinder(8000)) {
                        AppLog.log(context, "[AUTO-INSTALL] " + packageName + ": Shizuku no disponible.");
                        return;
                    }
                    try {
                        Thread.sleep(2500);
                    } catch (InterruptedException ignored) {}

                    String mode = AppPreferences.getPackageMode(context, packageName);
                    ShizukuRunner.optimizePackage(context, packageName, false, mode, "install");
                } finally {
                    pendingResult.finish();
                }
            }
        }, "art-pkg-optimizer").start();
    }
}
