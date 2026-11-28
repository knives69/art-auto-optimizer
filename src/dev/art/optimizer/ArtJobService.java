package dev.art.optimizer;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.PersistableBundle;

public class ArtJobService extends JobService {

    public static final int JOB_ID = 2026;
    private static final long INTERVAL_24H = 24 * 60 * 60 * 1000L;

    public static void schedule(Context context) {
        try {
            JobScheduler js = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;

            ComponentName component = new ComponentName(context, ArtJobService.class);
            JobInfo.Builder builder = new JobInfo.Builder(JOB_ID, component);

            if (Build.VERSION.SDK_INT >= 24) {
                builder.setPeriodic(INTERVAL_24H, 60 * 60 * 1000L);
            } else {
                builder.setPeriodic(INTERVAL_24H);
            }

            builder.setPersisted(true);

            if (Build.VERSION.SDK_INT >= 26) {
                builder.setRequiresBatteryNotLow(true);
            }

            int result = js.schedule(builder.build());
            if (result == JobScheduler.RESULT_SUCCESS) {
                AppLog.log(context, "[JOBSCHEDULER] Programado correctamente (cada 24h).");
            } else {
                AppLog.log(context, "[JOBSCHEDULER] Fallo al registrar en el sistema.");
                DailyMaintenanceReceiver.scheduleDaily(context);
            }
        } catch (Throwable t) {
            AppLog.log(context, "[JOBSCHEDULER] Error al programar: " + t.getMessage());
            DailyMaintenanceReceiver.scheduleDaily(context);
        }
    }

    public static void schedulePackageCompile(Context context, String packageName) {
        try {
            JobScheduler js = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;

            ComponentName component = new ComponentName(context, ArtJobService.class);
            int jobId = 3000 + Math.abs(packageName.hashCode() % 10000);

            PersistableBundle extras = new PersistableBundle();
            extras.putString("package", packageName);

            JobInfo.Builder builder = new JobInfo.Builder(jobId, component)
                .setExtras(extras)
                .setOverrideDeadline(4000L)
                .setMinimumLatency(1500L);

            js.schedule(builder.build());
            AppLog.log(context, "[JOBSCHEDULER] Tarea de compilación encolada para: " + packageName);
        } catch (Throwable t) {
            AppLog.log(context, "[JOBSCHEDULER] Fallo al encolar paquete: " + t.getMessage());
        }
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        final String targetPkg;
        if (params.getExtras() != null) {
            targetPkg = params.getExtras().getString("package", null);
        } else {
            targetPkg = null;
        }

        if (targetPkg == null && !AppPreferences.isDailyMaintenanceEnabled(this)) {
            jobFinished(params, false);
            return false;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!ShizukuRunner.waitForBinder(8000)) {
                        AppLog.log(ArtJobService.this, "[JOBSCHEDULER] Shizuku sin conexión/permisos en segundo plano.");
                        jobFinished(params, true);
                        return;
                    }

                    if (targetPkg != null) {
                        int scope = AppPreferences.getAutoScope(ArtJobService.this);
                        if (scope == AppPreferences.SCOPE_SIDELOADED && !ShizukuRunner.isPackageSideloaded(ArtJobService.this, targetPkg)) {
                            AppLog.log(ArtJobService.this, "[JOBSCHEDULER] " + targetPkg + " es de tienda (alcance: solo sideloaded).");
                            jobFinished(params, false);
                            return;
                        }

                        if (!SystemLoadMonitor.isSafeToOptimizeForInstall(ArtJobService.this)) {
                            AppLog.log(ArtJobService.this, "[JOBSCHEDULER] Sistema ocupado para instalar " + targetPkg + ". Reintentando...");
                            jobFinished(params, true);
                            return;
                        }

                        String mode = AppPreferences.getPackageMode(ArtJobService.this, targetPkg);
                        ShizukuRunner.optimizePackage(ArtJobService.this, targetPkg, false, mode, "install");
                        jobFinished(params, false);
                        return;
                    }

                    // Tarea de mantenimiento diario
                    if (!SystemLoadMonitor.isSafeToOptimize(ArtJobService.this)) {
                        AppLog.log(ArtJobService.this, "[JOBSCHEDULER] Sistema ocupado o reposo. Reprogramando para reintentar más tarde.");
                        jobFinished(params, true);
                        return;
                    }

                    AppLog.log(ArtJobService.this, "[JOBSCHEDULER] Condiciones ideales. Iniciando mantenimiento de fondo...");
                    int scope = AppPreferences.getAutoScope(ArtJobService.this);
                    int compiled = ShizukuRunner.runMaintenanceSweep(ArtJobService.this, scope, "daily");
                    AppPreferences.setLastMaintenanceResult(ArtJobService.this, System.currentTimeMillis(),
                        compiled > 0 ? (compiled + " apps optimizadas") : "Todas al día");
                    jobFinished(params, false);
                } catch (Throwable t) {
                    AppLog.log(ArtJobService.this, "[JOBSCHEDULER] Error: " + t.getMessage());
                    jobFinished(params, false);
                }
            }
        }, "art-jobscheduler").start();

        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        AppLog.log(this, "[JOBSCHEDULER] Trabajo pausado por el sistema.");
        return true;
    }
}
