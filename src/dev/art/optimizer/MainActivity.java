package dev.art.optimizer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import rikka.shizuku.Shizuku;

public class MainActivity extends Activity implements AppLog.LogListener {

    private static final int SHIZUKU_REQUEST_CODE = 4001;

    private TextView tvShizukuStatus;
    private Button btnShizukuAuth;
    private Button btnOptimizeNow;
    private Button btnRefreshList;
    private Button btnTools;
    private ProgressBar progressBar;
    private TextView tvProgressStatus;
    private TextView tvLogs;
    private ScrollView scrollLogs;
    private TextView btnClearLogs;

    // Switches y sus filas para navegación con mando de TV
    private View rowAutoInstall;
    private Switch switchAutoInstall;
    private View rowAllowSuspend;
    private Switch switchAllowSuspend;
    private View rowAvoidHeavy;
    private Switch switchAvoidHeavy;
    private View rowDaily;
    private Switch switchDaily;
    private View rowAutoScope;
    private TextView tvAutoScopeVal;
    private View rowAutoHistory;
    private TextView tvAutoHistoryBadge;
    private TextView tvLastMaintenanceInfo;
    private volatile boolean isCatchupRunning = false;

    // Panel derecho: Filtro y listado vertical scrolleable para apps
    private TextView btnFilterApps;
    private TextView tvAppsSummary;
    private ScrollView scrollRightApps;
    private LinearLayout containerApps;

    private List<AppItem> allLoadedApps = new ArrayList<>();
    private List<AppItem> currentApps = new ArrayList<>();
    private int lastRightFocusedIndex = 0;
    private View lastLeftFocusedView = null;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Shizuku.OnBinderReceivedListener binderReceivedListener = new Shizuku.OnBinderReceivedListener() {
        @Override
        public void onBinderReceived() {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    updateShizukuUI();
                    loadAppsAsync();
                }
            });
        }
    };

    private final Shizuku.OnBinderDeadListener binderDeadListener = new Shizuku.OnBinderDeadListener() {
        @Override
        public void onBinderDead() {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    updateShizukuUI();
                }
            });
        }
    };

    private final Shizuku.OnRequestPermissionResultListener permissionResultListener = new Shizuku.OnRequestPermissionResultListener() {
        @Override
        public void onRequestPermissionResult(int requestCode, int grantResult) {
            if (requestCode == SHIZUKU_REQUEST_CODE) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        updateShizukuUI();
                        loadAppsAsync();
                    }
                });
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvShizukuStatus = findViewById(R.id.tv_shizuku_status);
        btnShizukuAuth = findViewById(R.id.btn_shizuku_auth);
        btnOptimizeNow = findViewById(R.id.btn_optimize_now);
        btnRefreshList = findViewById(R.id.btn_refresh_list);
        btnTools = findViewById(R.id.btn_tools);
        progressBar = findViewById(R.id.progress_bar);
        tvProgressStatus = findViewById(R.id.tv_progress_status);
        tvLogs = findViewById(R.id.tv_logs);
        scrollLogs = findViewById(R.id.scroll_logs);
        btnClearLogs = findViewById(R.id.btn_clear_logs);

        btnFilterApps = findViewById(R.id.btn_filter_apps);
        tvAppsSummary = findViewById(R.id.tv_apps_summary);
        scrollRightApps = findViewById(R.id.scroll_right_apps);
        containerApps = findViewById(R.id.container_apps);

        updateFilterButtonText();

        // Configuración de filas y switches para control desde mando de TV
        rowAutoInstall = findViewById(R.id.row_auto_install);
        switchAutoInstall = findViewById(R.id.switch_auto_install);
        setupTvSwitchRow(rowAutoInstall, switchAutoInstall, new OnToggleCallback() {
            @Override
            public void onToggle(boolean isChecked) {
                AppPreferences.setAutoInstallEnabled(MainActivity.this, isChecked);
            }
        }, AppPreferences.isAutoInstallEnabled(this));

        rowAllowSuspend = findViewById(R.id.row_allow_suspend);
        switchAllowSuspend = findViewById(R.id.switch_allow_suspend);
        setupTvSwitchRow(rowAllowSuspend, switchAllowSuspend, new OnToggleCallback() {
            @Override
            public void onToggle(boolean isChecked) {
                AppPreferences.setOptimizeOnSuspendEnabled(MainActivity.this, isChecked);
            }
        }, AppPreferences.isOptimizeOnSuspendEnabled(this));

        rowAvoidHeavy = findViewById(R.id.row_avoid_heavy);
        switchAvoidHeavy = findViewById(R.id.switch_avoid_heavy);
        setupTvSwitchRow(rowAvoidHeavy, switchAvoidHeavy, new OnToggleCallback() {
            @Override
            public void onToggle(boolean isChecked) {
                AppPreferences.setAvoidHeavyTasks(MainActivity.this, isChecked);
            }
        }, AppPreferences.isAvoidHeavyTasks(this));

        rowDaily = findViewById(R.id.row_daily);
        switchDaily = findViewById(R.id.switch_daily);
        setupTvSwitchRow(rowDaily, switchDaily, new OnToggleCallback() {
            @Override
            public void onToggle(boolean isChecked) {
                AppPreferences.setDailyMaintenanceEnabled(MainActivity.this, isChecked);
                if (isChecked) {
                    ArtJobService.schedule(MainActivity.this);
                    DailyMaintenanceReceiver.scheduleDaily(MainActivity.this);
                }
            }
        }, AppPreferences.isDailyMaintenanceEnabled(this));

        rowAutoScope = findViewById(R.id.row_auto_scope);
        tvAutoScopeVal = findViewById(R.id.tv_auto_scope_val);
        rowAutoHistory = findViewById(R.id.row_auto_history);
        tvAutoHistoryBadge = findViewById(R.id.tv_auto_history_badge);
        tvLastMaintenanceInfo = findViewById(R.id.tv_last_maintenance_info);

        updateAutoMaintenanceUI();

        rowAutoScope.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int cur = AppPreferences.getAutoScope(MainActivity.this);
                int next = cur == AppPreferences.SCOPE_SIDELOADED ? AppPreferences.SCOPE_ALL : AppPreferences.SCOPE_SIDELOADED;
                AppPreferences.setAutoScope(MainActivity.this, next);
                updateAutoMaintenanceUI();
                String label = next == AppPreferences.SCOPE_SIDELOADED ? "Solo Sideloaded / Externas" : "Todas las aplicaciones";
                AppLog.log(MainActivity.this, "[ALCANCE] Auto-optimización cambiada a: " + label);
            }
        });

        rowAutoHistory.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCompileHistoryDialog();
            }
        });

        // Enlace desde el panel izquierdo hacia la lista con la flecha DERECHA del mando
        View.OnKeyListener leftPanelKeyListener = new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;

                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    lastLeftFocusedView = v;
                    focusRightPanel();
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    return true;
                }
                return false;
            }
        };

        setupLeftFocusable(btnOptimizeNow, leftPanelKeyListener);
        setupLeftFocusable(rowAutoInstall, leftPanelKeyListener);
        setupLeftFocusable(rowAllowSuspend, leftPanelKeyListener);
        setupLeftFocusable(rowAvoidHeavy, leftPanelKeyListener);
        setupLeftFocusable(rowDaily, leftPanelKeyListener);
        setupLeftFocusable(rowAutoScope, leftPanelKeyListener);
        setupLeftFocusable(rowAutoHistory, leftPanelKeyListener);
        setupLeftFocusable(btnShizukuAuth, leftPanelKeyListener);
        setupLeftFocusable(btnClearLogs, leftPanelKeyListener);

        // btnRefreshList (izquierda) y btnTools (derecha) en la misma fila
        btnRefreshList.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) lastLeftFocusedView = v;
            }
        });
        btnRefreshList.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return true;
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    btnTools.requestFocus();
                    return true;
                }
                return false;
            }
        });

        btnTools.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) lastLeftFocusedView = v;
            }
        });
        btnTools.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    btnRefreshList.requestFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    lastLeftFocusedView = v;
                    focusRightPanel();
                    return true;
                }
                return false;
            }
        });

        // Bloqueo de tope arriba en el primer botón del panel izquierdo
        btnOptimizeNow.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) return true;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return true;
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    lastLeftFocusedView = v;
                    focusRightPanel();
                    return true;
                }
                return false;
            }
        });

        // Navegación desde el botón limpiar logs
        btnClearLogs.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    scrollLogs.requestFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return true;
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    lastLeftFocusedView = v;
                    focusRightPanel();
                    return true;
                }
                return false;
            }
        });

        // Navegación y desplazamiento suave por el visor de logs con el mando TV
        scrollLogs.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) lastLeftFocusedView = v;
            }
        });
        scrollLogs.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    scrollLogs.smoothScrollBy(0, 90);
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (scrollLogs.getScrollY() > 0) {
                        scrollLogs.smoothScrollBy(0, -90);
                        return true;
                    } else {
                        btnClearLogs.requestFocus();
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    lastLeftFocusedView = v;
                    focusRightPanel();
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    return true;
                }
                return false;
            }
        });

        // Navegación y clic del botón filtro en panel derecho
        btnFilterApps.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int nextMode = (AppPreferences.getFilterMode(MainActivity.this) + 1) % 3;
                AppPreferences.setFilterMode(MainActivity.this, nextMode);
                updateFilterButtonText();
                lastRightFocusedIndex = 0;
                applyFilterAndRender();
            }
        });
        btnFilterApps.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    focusLeftPanel();
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (containerApps.getChildCount() > 0) {
                        containerApps.getChildAt(0).requestFocus();
                    }
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return true;
                }
                return false;
            }
        });

        // Botón autorizar Shizuku
        btnShizukuAuth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    if (Shizuku.isPreV11()) {
                        requestPermissions(new String[]{"moe.shizuku.manager.permission.API_V23"}, SHIZUKU_REQUEST_CODE);
                    } else {
                        Shizuku.requestPermission(SHIZUKU_REQUEST_CODE);
                    }
                } catch (Throwable t) {
                    AppLog.log(MainActivity.this, "[ERROR] Al pedir permiso a Shizuku: " + t.getMessage());
                }
            }
        });

        btnOptimizeNow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runManualBatchOptimization();
            }
        });

        btnRefreshList.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadAppsAsync();
            }
        });

        btnTools.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showToolsDialog();
            }
        });

        btnClearLogs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AppLog.clear(MainActivity.this);
                tvLogs.setText("Sin actividad registrada aún.");
            }
        });

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
        Shizuku.addBinderDeadListener(binderDeadListener);
        Shizuku.addRequestPermissionResultListener(permissionResultListener);

        ArtJobService.schedule(this);
        DailyMaintenanceReceiver.scheduleDaily(this);

        if ("Sin actividad registrada aún.".equals(AppLog.getLogs(this))) {
            AppLog.log(this, "[LISTO] Servicio v2.0 iniciado. Esperando órdenes...");
        }
        tvLogs.setText(AppLog.getLogs(this));
        lastLeftFocusedView = btnOptimizeNow;
        btnOptimizeNow.requestFocus();
    }

    private void updateFilterButtonText() {
        int mode = AppPreferences.getFilterMode(this);
        if (mode == AppPreferences.FILTER_SIDELOADED) {
            btnFilterApps.setText("Filtro: Externas");
        } else if (mode == AppPreferences.FILTER_PENDING) {
            btnFilterApps.setText("Filtro: Pendientes");
        } else {
            btnFilterApps.setText("Filtro: Todas");
        }
    }

    private void focusLeftPanel() {
        if (lastLeftFocusedView != null && lastLeftFocusedView.isShown()) {
            lastLeftFocusedView.requestFocus();
        } else {
            btnOptimizeNow.requestFocus();
        }
    }

    private void focusRightPanel() {
        if (containerApps == null || containerApps.getChildCount() == 0) {
            btnFilterApps.requestFocus();
            return;
        }
        int targetIdx = Math.max(0, Math.min(lastRightFocusedIndex, containerApps.getChildCount() - 1));
        View target = containerApps.getChildAt(targetIdx);
        if (target != null) {
            target.requestFocus();
        }
    }

    private interface OnToggleCallback {
        void onToggle(boolean isChecked);
    }

    private void setupTvSwitchRow(View row, final Switch sw, final OnToggleCallback callback, boolean initialChecked) {
        sw.setChecked(initialChecked);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean newState = !sw.isChecked();
                sw.setChecked(newState);
                callback.onToggle(newState);
            }
        });
    }

    private void setupLeftFocusable(final View v, View.OnKeyListener listener) {
        if (v == null) return;
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean hasFocus) {
                if (hasFocus) {
                    lastLeftFocusedView = view;
                }
            }
        });
        v.setOnKeyListener(listener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppLog.setListener(this);
        ShizukuRunner.setPackageUpdateListener(new ShizukuRunner.PackageUpdateListener() {
            @Override
            public void onPackageOptimized(final String packageName, final DexoptParser.PackageDexState newState) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        updateSingleAppInList(packageName, newState);
                    }
                });
            }
        });
        updateShizukuUI();
        updateAutoMaintenanceUI();
        tvLogs.setText(AppLog.getLogs(this));
        TvTools.restorePendingAsync(this);
        loadAppsAsync();
    }

    @Override
    protected void onPause() {
        super.onPause();
        AppLog.setListener(null);
        ShizukuRunner.setPackageUpdateListener(null);
        // Al salir de nuestra app, auto-compilarnos a speed en segundo plano si aún no se ha hecho
        ShizukuRunner.trySelfCompileAsync(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Shizuku.removeBinderReceivedListener(binderReceivedListener);
        Shizuku.removeBinderDeadListener(binderDeadListener);
        Shizuku.removeRequestPermissionResultListener(permissionResultListener);
    }

    private void updateShizukuUI() {
        if (!ShizukuRunner.isShizukuAvailable()) {
            tvShizukuStatus.setText("❌ Inactivo");
            tvShizukuStatus.setTextColor(0xFFFFFFFF);
            tvShizukuStatus.setBackgroundResource(R.drawable.badge_yellow);
            btnShizukuAuth.setVisibility(View.GONE);
            btnOptimizeNow.setEnabled(false);
            btnRefreshList.setEnabled(false);
            btnTools.setEnabled(true);
            return;
        }

        if (ShizukuRunner.hasPermission()) {
            tvShizukuStatus.setText("✔ Shizuku activo");
            tvShizukuStatus.setTextColor(0xFFFFFFFF);
            tvShizukuStatus.setBackgroundResource(R.drawable.badge_green);
            btnShizukuAuth.setVisibility(View.GONE);
            btnOptimizeNow.setEnabled(true);
            btnRefreshList.setEnabled(true);
            btnTools.setEnabled(true);
        } else {
            tvShizukuStatus.setText("⚠ Sin permiso");
            tvShizukuStatus.setTextColor(0xFFFFFFFF);
            tvShizukuStatus.setBackgroundResource(R.drawable.badge_yellow);
            btnShizukuAuth.setVisibility(View.VISIBLE);
            btnOptimizeNow.setEnabled(false);
            btnRefreshList.setEnabled(false);
            btnTools.setEnabled(true);
        }
    }

    private void loadAppsAsync() {
        if (!ShizukuRunner.hasPermission()) return;
        tvAppsSummary.setText("Cargando...");

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AppItem> apps = ShizukuRunner.loadUserApps(MainActivity.this);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        allLoadedApps = apps != null ? apps : new ArrayList<AppItem>();
                        applyFilterAndRender();
                        updateAutoMaintenanceUI();
                        checkAndRunAutoCatchupAsync();
                    }
                });
            }
        }, "load-apps-thread").start();
    }

    private void applyFilterAndRender() {
        int filterMode = AppPreferences.getFilterMode(this);
        List<AppItem> filtered = new ArrayList<>();
        for (AppItem item : allLoadedApps) {
            if (filterMode == AppPreferences.FILTER_SIDELOADED) {
                if (item.isSideloaded) filtered.add(item);
            } else if (filterMode == AppPreferences.FILTER_PENDING) {
                if (!item.satisfiesTarget() && !item.isNonOptimizable) filtered.add(item);
            } else {
                filtered.add(item);
            }
        }
        renderAppsList(filtered);
        updateSummaryText();
    }

    private void updateSummaryText() {
        int speedCount = 0;
        int nonOptCount = 0;
        int pendingCount = 0;
        for (AppItem a : allLoadedApps) {
            if (a.satisfiesTarget()) speedCount++;
            else if (a.isNonOptimizable) nonOptCount++;
            else pendingCount++;
        }
        if (pendingCount == 0 && !allLoadedApps.isEmpty()) {
            tvAppsSummary.setText(speedCount + " listas | " + nonOptCount + " omitidas | Todo OK ✔");
        } else {
            tvAppsSummary.setText(speedCount + " listas | " + nonOptCount + " omitidas | " + pendingCount + " pend.");
        }
    }

    private String buildAppSubline(AppItem item) {
        StringBuilder sb = new StringBuilder(item.packageName);
        sb.append(item.isSideloaded ? " • Externa" : " • Tienda");
        if ("speed-profile".equals(item.targetMode)) {
            sb.append(" • Perfil");
        }
        if (item.launchSummary != null && !item.launchSummary.isEmpty()) {
            sb.append(" • ").append(item.launchSummary);
        }
        return sb.toString();
    }

    private void renderAppsList(final List<AppItem> apps) {
        currentApps = apps != null ? apps : new ArrayList<AppItem>();
        containerApps.removeAllViews();
        final int count = currentApps.size();
        if (count == 0) {
            TextView empty = new TextView(this);
            empty.setText("No hay aplicaciones en este filtro.");
            empty.setTextColor(0xFF9CA3AF);
            empty.setTextSize(14f);
            empty.setPadding(16, 24, 16, 24);
            containerApps.addView(empty);
            return;
        }

        final List<View> rowViews = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            final int index = i;
            final AppItem item = currentApps.get(i);
            final View rowView = getLayoutInflater().inflate(R.layout.item_app, containerApps, false);
            rowView.setId(View.generateViewId());
            rowView.setTag(item.packageName);

            final TextView tvCursor = rowView.findViewById(R.id.tv_cursor);
            final ImageView ivIcon = rowView.findViewById(R.id.iv_app_icon);
            final TextView tvLabel = rowView.findViewById(R.id.tv_app_label);
            final TextView tvPackage = rowView.findViewById(R.id.tv_app_package);
            final TextView tvHint = rowView.findViewById(R.id.tv_app_hint);
            final TextView tvStatus = rowView.findViewById(R.id.tv_app_status);

            tvLabel.setText(item.label);
            tvPackage.setText(buildAppSubline(item));
            if (item.icon != null) {
                ivIcon.setImageDrawable(item.icon);
                ivIcon.setVisibility(View.VISIBLE);
            } else {
                ivIcon.setVisibility(View.GONE);
            }

            updateItemBadge(item, tvStatus);

            rowView.setFocusable(true);
            rowView.setClickable(true);

            rowView.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    if (hasFocus) {
                        lastRightFocusedIndex = index;
                        tvCursor.setVisibility(View.VISIBLE);
                        tvLabel.setTextColor(0xFFFFFFFF);
                        tvHint.setVisibility(View.VISIBLE);
                        updateItemHint(item, tvHint);
                        scrollRightApps.requestChildFocus(containerApps, v);
                    } else {
                        tvCursor.setVisibility(View.GONE);
                        tvHint.setVisibility(View.GONE);
                        tvLabel.setTextColor(0xFFCBD5E1);
                    }
                }
            });

            rowView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (item.isCompiling) return;
                    showAppActionsDialog(item, rowView);
                }
            });

            rowView.setOnKeyListener(new View.OnKeyListener() {
                @Override
                public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (event.getAction() != KeyEvent.ACTION_DOWN) return false;

                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        if (index < count - 1) {
                            View next = containerApps.getChildAt(index + 1);
                            if (next != null) next.requestFocus();
                        }
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        if (index > 0) {
                            View prev = containerApps.getChildAt(index - 1);
                            if (prev != null) prev.requestFocus();
                        } else {
                            btnFilterApps.requestFocus();
                        }
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        focusLeftPanel();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                        if (!item.isCompiling) {
                            showAppActionsDialog(item, rowView);
                        }
                        return true;
                    }
                    return false;
                }
            });

            containerApps.addView(rowView);
            rowViews.add(rowView);
        }

        for (int i = 0; i < count; i++) {
            View row = rowViews.get(i);
            row.setNextFocusLeftId(lastLeftFocusedView != null ? lastLeftFocusedView.getId() : R.id.btn_optimize_now);
            row.setNextFocusRightId(row.getId());
            row.setNextFocusUpId(i == 0 ? R.id.btn_filter_apps : rowViews.get(i - 1).getId());
            row.setNextFocusDownId(i == count - 1 ? row.getId() : rowViews.get(i + 1).getId());
        }
    }

    private void updateItemHint(AppItem item, TextView tvHint) {
        if (item.isCompiling) {
            tvHint.setText("Compilando con prioridad alta...");
        } else if (item.isNonOptimizable) {
            tvHint.setText("No compatible con modo seleccionado. Pulsa [OK] para opciones o reintentar.");
        } else if (item.satisfiesTarget()) {
            tvHint.setText("Optimizada ✔ Pulsa [OK] para medir velocidad o cambiar modo.");
        } else {
            String filter = item.currentFilter != null ? item.currentFilter.toLowerCase() : "";
            if (filter.contains("speed-profile")) {
                tvHint.setText("Optimización parcial de tienda. Pulsa [OK] para compilar al 100% o medir.");
            } else {
                tvHint.setText("Sin optimizar. Pulsa [OK] para compilar o medir velocidad de arranque.");
            }
        }
    }

    private void updateItemBadge(AppItem item, TextView tvStatus) {
        if (item.isCompiling) {
            tvStatus.setText("COMPILANDO...");
            tvStatus.setBackgroundResource(R.drawable.badge_yellow);
        } else if (item.satisfiesTarget()) {
            tvStatus.setText("speed-profile".equals(item.targetMode) ? "✔ PERFIL" : "✔ SPEED");
            tvStatus.setBackgroundResource(R.drawable.badge_green);
        } else if (item.isNonOptimizable) {
            tvStatus.setText("⚪ OMITIDA");
            tvStatus.setBackgroundResource(R.drawable.badge_gray);
        } else {
            String filter = item.currentFilter != null ? item.currentFilter.toLowerCase() : "";
            if (filter.contains("speed-profile")) {
                tvStatus.setText("⚠ PARCIAL");
            } else if (filter.contains("verify") || filter.contains("run-from-apk") || filter.contains("quicken")) {
                tvStatus.setText("⚠ SIN OPTIMIZAR");
            } else {
                tvStatus.setText("⚠ PENDIENTE");
            }
            tvStatus.setBackgroundResource(R.drawable.badge_yellow);
        }
    }

    private void updateSingleAppInList(String packageName, DexoptParser.PackageDexState newState) {
        if (packageName == null || newState == null) return;

        AppItem foundItem = null;
        for (AppItem a : allLoadedApps) {
            if (packageName.equals(a.packageName)) {
                foundItem = a;
                break;
            }
        }

        if (foundItem == null) {
            if (!packageName.equals(getPackageName())) {
                loadAppsAsync();
            }
            return;
        }

        foundItem.isSpeed = newState.isSpeed;
        foundItem.isSpeedProfile = newState.isSpeedProfile;
        foundItem.currentFilter = newState.filter;
        boolean excluded = AppPreferences.isPackageExcluded(this, packageName);
        foundItem.isNonOptimizable = (newState.isCmdlineVerify || excluded) && !foundItem.satisfiesTarget();
        foundItem.isCompiling = false;

        View rowView = containerApps.findViewWithTag(packageName);
        if (rowView != null) {
            TextView tvStatus = rowView.findViewById(R.id.tv_app_status);
            TextView tvPackage = rowView.findViewById(R.id.tv_app_package);
            TextView tvHint = rowView.findViewById(R.id.tv_app_hint);
            tvPackage.setText(buildAppSubline(foundItem));
            updateItemBadge(foundItem, tvStatus);

            if (rowView.hasFocus()) {
                tvHint.setVisibility(View.VISIBLE);
                updateItemHint(foundItem, tvHint);
            }
        }

        updateSummaryText();
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    private Button createDialogButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13f);
        b.setTextColor(0xFFFFFFFF);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setBackgroundResource(primary ? R.drawable.selector_btn_tv : R.drawable.selector_item_tv);
        b.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private AlertDialog buildDarkTvDialog(View contentView) {
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        dialog.setView(contentView);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0x00000000));
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        }
        return dialog;
    }

    private LinearLayout createDarkDialogContainer() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.card_background);
        root.setPadding(dp(20), dp(18), dp(20), dp(16));
        return root;
    }

    /** Diálogo contextual de acciones por aplicación (Compilar SPEED / PERFIL / Benchmark arranque). */
    private void showAppActionsDialog(final AppItem item, final View rowView) {
        LinearLayout root = createDarkDialogContainer();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(10));

        if (item.icon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(item.icon);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(42), dp(42));
            ilp.rightMargin = dp(12);
            iv.setLayoutParams(ilp);
            header.addView(iv);
        }

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(this);
        tvTitle.setText(item.label);
        tvTitle.setTextSize(17f);
        tvTitle.setTextColor(0xFFFFFFFF);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView tvSub = new TextView(this);
        tvSub.setText(buildAppSubline(item) + "\nFiltro actual: " + item.currentFilter + " • Objetivo: " + item.targetMode);
        tvSub.setTextSize(12f);
        tvSub.setTextColor(0xFF9CA3AF);
        titleCol.addView(tvTitle);
        titleCol.addView(tvSub);
        header.addView(titleCol);
        root.addView(header);

        final AlertDialog dialog = buildDarkTvDialog(root);

        Button btnSpeed = createDialogButton("🚀 Compilar en SPEED (Máximo rendimiento)", true);
        btnSpeed.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                item.targetMode = "speed";
                AppPreferences.setPackageMode(MainActivity.this, item.packageName, "speed");
                AppPreferences.setPackageExcluded(MainActivity.this, item.packageName, false);
                optimizeSingleAppManual(item, rowView);
            }
        });
        root.addView(btnSpeed);

        Button btnProfile = createDialogButton("⚡ Compilar en SPEED-PROFILE (Ahorro de espacio)", false);
        btnProfile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                item.targetMode = "speed-profile";
                AppPreferences.setPackageMode(MainActivity.this, item.packageName, "speed-profile");
                AppPreferences.setPackageExcluded(MainActivity.this, item.packageName, false);
                optimizeSingleAppManual(item, rowView);
            }
        });
        root.addView(btnProfile);

        final boolean hasLaunch = TvTools.resolveLaunchActivity(this, item.packageName) != null;
        if (hasLaunch && !item.isNonOptimizable) {
            String benchLabel = item.satisfiesTarget()
                ? "⏱ Medir velocidad real (Reset temporal Antes vs Después)"
                : "⏱ Medir velocidad real (Antes → Compilar → Después)";
            Button btnBench = createDialogButton(benchLabel, false);
            btnBench.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    startLaunchBenchmark(item, rowView);
                }
            });
            root.addView(btnBench);
        }

        if (item.isNonOptimizable) {
            Button btnUnblock = createDialogButton("🔓 Quitar de Omitidas y reintentar", false);
            btnUnblock.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    AppPreferences.setPackageExcluded(MainActivity.this, item.packageName, false);
                    item.isNonOptimizable = false;
                    optimizeSingleAppManual(item, rowView);
                }
            });
            root.addView(btnUnblock);
        }

        Button btnCancel = createDialogButton("Cerrar", false);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        root.addView(btnCancel);

        dialog.show();
        btnSpeed.requestFocus();
    }

    private void startLaunchBenchmark(final AppItem item, final View rowView) {
        LinearLayout root = createDarkDialogContainer();
        TextView tvTitle = new TextView(this);
        tvTitle.setText("⏱ Midiendo arranque: " + item.label);
        tvTitle.setTextSize(16f);
        tvTitle.setTextColor(0xFFFFFFFF);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        tvTitle.setPadding(0, 0, 0, dp(8));

        final TextView tvStep = new TextView(this);
        tvStep.setText("Preparando mediciones en frío (3 inicios)...");
        tvStep.setTextSize(13f);
        tvStep.setTextColor(0xFF93C5FD);

        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setIndeterminate(true);
        pb.setPadding(0, dp(10), 0, dp(6));

        root.addView(tvTitle);
        root.addView(tvStep);
        root.addView(pb);

        final AlertDialog progressDialog = buildDarkTvDialog(root);
        progressDialog.setCancelable(false);
        progressDialog.show();

        TvTools.runBeforeAfterBenchmarkAsync(this, item, new TvTools.BenchmarkCallback() {
            @Override
            public void onStep(final String message) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        tvStep.setText(message);
                    }
                });
            }

            @Override
            public void onComplete(final boolean success, final String summary) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        progressDialog.dismiss();
                        updateSingleAppInList(item.packageName, ShizukuRunner.getPackageDexState(item.packageName));

                        LinearLayout resRoot = createDarkDialogContainer();
                        TextView resTitle = new TextView(MainActivity.this);
                        resTitle.setText(success ? "⚡ Resultado de Velocidad" : "⚠ Aviso de Medición");
                        resTitle.setTextSize(16f);
                        resTitle.setTextColor(0xFFFFFFFF);
                        resTitle.setTypeface(null, android.graphics.Typeface.BOLD);
                        resTitle.setPadding(0, 0, 0, dp(8));

                        TextView resBody = new TextView(MainActivity.this);
                        resBody.setText(item.label + "\n\n" + summary);
                        resBody.setTextSize(14f);
                        resBody.setTextColor(success ? 0xFF34D399 : 0xFFFBBF24);
                        resBody.setPadding(0, 0, 0, dp(14));

                        resRoot.addView(resTitle);
                        resRoot.addView(resBody);
                        final AlertDialog resDialog = buildDarkTvDialog(resRoot);
                        Button btnOk = createDialogButton("Aceptar", true);
                        btnOk.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                resDialog.dismiss();
                            }
                        });
                        resRoot.addView(btnOk);
                        resDialog.show();
                        btnOk.requestFocus();
                    }
                });
            }
        });
    }

    /** Diálogo de Herramientas TV & Salud del dispositivo. */
    private void showToolsDialog() {
        LinearLayout root = createDarkDialogContainer();

        TextView tvTitle = new TextView(this);
        tvTitle.setText("🛠 Herramientas TV & Salud del Sistema");
        tvTitle.setTextSize(17f);
        tvTitle.setTextColor(0xFFFFFFFF);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        tvTitle.setPadding(0, 0, 0, dp(8));
        root.addView(tvTitle);

        final TextView tvHealth = new TextView(this);
        TvTools.DeviceHealth health = TvTools.readDeviceHealth(this);
        String fireNote = health.isFireOs ? " (Fire OS: animador protegido)" : "";
        tvHealth.setText(
            "• Modelo: " + health.model + " (" + health.primaryAbi + ")\n" +
            "• Android: " + health.androidVersion + " (SDK " + health.sdk + ")" + fireNote + "\n" +
            "• Memoria RAM libre: " + TvTools.formatBytes(health.ramAvailBytes) + " / " + TvTools.formatBytes(health.ramTotalBytes) + "\n" +
            "• Almacenamiento libre: " + TvTools.formatBytes(health.storageFreeBytes) + " / " + TvTools.formatBytes(health.storageTotalBytes)
        );
        tvHealth.setTextSize(12f);
        tvHealth.setTextColor(0xFFCBD5E1);
        tvHealth.setLineSpacing(dp(2), 1.0f);
        tvHealth.setPadding(0, 0, 0, dp(12));
        root.addView(tvHealth);

        final TextView tvToolsStatus = new TextView(this);
        tvToolsStatus.setText("Comprobando estado de animaciones...");
        tvToolsStatus.setTextSize(12f);
        tvToolsStatus.setTextColor(0xFF93C5FD);
        tvToolsStatus.setPadding(0, 0, 0, dp(10));
        root.addView(tvToolsStatus);

        final AlertDialog dialog = buildDarkTvDialog(root);

        final Button btnTrim = createDialogButton("🧹 Limpiar cachés de apps (liberar espacio)", true);
        final Button btnAnim1 = createDialogButton("🎞 Animaciones: Normal (1x)", false);
        final Button btnAnim05 = createDialogButton("⚡ Animaciones: Rápidas (0.5x)", false);
        final Button btnAnim0 = createDialogButton("🚀 Animaciones: Desactivadas (0x)", false);
        final Button btnAnimRestore = createDialogButton("↩ Restaurar animaciones originales", false);
        Button btnClose = createDialogButton("Cerrar", false);

        boolean shizukuOk = ShizukuRunner.hasPermission();
        btnTrim.setEnabled(shizukuOk);
        btnAnim1.setEnabled(shizukuOk);
        btnAnim05.setEnabled(shizukuOk);
        btnAnim0.setEnabled(shizukuOk);
        btnAnimRestore.setEnabled(shizukuOk && AppPreferences.hasAnimationOriginals(this));

        new Thread(new Runnable() {
            @Override
            public void run() {
                final String animDesc = ShizukuRunner.hasPermission()
                    ? TvTools.describeCurrentAnimationSpeed(MainActivity.this)
                    : "Requiere Shizuku activo";
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        tvToolsStatus.setText("Velocidad de animaciones actual: " + animDesc);
                    }
                });
            }
        }, "tools-anim-read").start();

        btnTrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                btnTrim.setEnabled(false);
                tvToolsStatus.setText("Limpiando cachés de aplicaciones...");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final long freed = TvTools.trimAppCaches(MainActivity.this);
                        final TvTools.DeviceHealth updated = TvTools.readDeviceHealth(MainActivity.this);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                btnTrim.setEnabled(true);
                                tvHealth.setText(
                                    "• Modelo: " + updated.model + " (" + updated.primaryAbi + ")\n" +
                                    "• Android: " + updated.androidVersion + " (SDK " + updated.sdk + ")\n" +
                                    "• Memoria RAM libre: " + TvTools.formatBytes(updated.ramAvailBytes) + " / " + TvTools.formatBytes(updated.ramTotalBytes) + "\n" +
                                    "• Almacenamiento libre: " + TvTools.formatBytes(updated.storageFreeBytes) + " / " + TvTools.formatBytes(updated.storageTotalBytes)
                                );
                                tvToolsStatus.setText(freed >= 0
                                    ? "✅ Cachés limpiadas: liberados " + TvTools.formatBytes(freed)
                                    : "❌ No se pudo limpiar cachés");
                            }
                        });
                    }
                }, "tools-trim-caches").start();
            }
        });

        View.OnClickListener animPresetClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String scale = (v == btnAnim0) ? "0" : (v == btnAnim05 ? "0.5" : "1");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final boolean ok = TvTools.applyAnimationScale(MainActivity.this, scale);
                        final String desc = TvTools.describeCurrentAnimationSpeed(MainActivity.this);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                btnAnimRestore.setEnabled(AppPreferences.hasAnimationOriginals(MainActivity.this));
                                tvToolsStatus.setText(ok
                                    ? "✅ Animaciones: " + desc
                                    : "❌ Error al cambiar animaciones");
                            }
                        });
                    }
                }, "tools-anim-write").start();
            }
        };
        btnAnim1.setOnClickListener(animPresetClick);
        btnAnim05.setOnClickListener(animPresetClick);
        btnAnim0.setOnClickListener(animPresetClick);

        btnAnimRestore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final boolean ok = TvTools.restoreAnimationScales(MainActivity.this);
                        final String desc = TvTools.describeCurrentAnimationSpeed(MainActivity.this);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                btnAnimRestore.setEnabled(AppPreferences.hasAnimationOriginals(MainActivity.this));
                                tvToolsStatus.setText(ok
                                    ? "✅ Restaurado: " + desc
                                    : "❌ Error al restaurar animaciones");
                            }
                        });
                    }
                }, "tools-anim-restore").start();
            }
        });

        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        root.addView(btnTrim);
        root.addView(btnAnim1);
        root.addView(btnAnim05);
        root.addView(btnAnim0);
        root.addView(btnAnimRestore);
        root.addView(btnClose);

        dialog.show();
        btnTrim.requestFocus();
    }

    /**
     * Optimiza una app individual manualmente con PRIORIDAD ALTA (sin 'nice').
     */
    private void optimizeSingleAppManual(final AppItem item, final View rowView) {
        item.isCompiling = true;
        final TextView tvStatus = rowView.findViewById(R.id.tv_app_status);
        final TextView tvPackage = rowView.findViewById(R.id.tv_app_package);
        final TextView tvHint = rowView.findViewById(R.id.tv_app_hint);
        updateItemBadge(item, tvStatus);
        tvPackage.setText(buildAppSubline(item));
        tvHint.setVisibility(View.VISIBLE);
        tvHint.setText("Compilando en '" + item.targetMode + "' (alta prioridad)...");

        new Thread(new Runnable() {
            @Override
            public void run() {
                ShizukuRunner.optimizePackage(MainActivity.this, item.packageName, true, item.targetMode);
                item.isCompiling = false;
                DexoptParser.PackageDexState state = ShizukuRunner.getPackageDexState(item.packageName);
                item.isSpeed = state.isSpeed;
                item.isSpeedProfile = state.isSpeedProfile;
                item.currentFilter = state.filter;
                item.isNonOptimizable = (state.isCmdlineVerify || AppPreferences.isPackageExcluded(MainActivity.this, item.packageName))
                    && !item.satisfiesTarget();

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        updateItemBadge(item, tvStatus);
                        tvPackage.setText(buildAppSubline(item));
                        if (rowView.hasFocus()) {
                            tvHint.setVisibility(View.VISIBLE);
                            updateItemHint(item, tvHint);
                        }
                        updateSummaryText();
                    }
                });
            }
        }, "manual-single-compile").start();
    }

    /**
     * Optimiza todas las apps pendientes manualmente con PRIORIDAD ALTA (sin 'nice').
     */
    private void runManualBatchOptimization() {
        isCatchupRunning = false;
        btnOptimizeNow.setEnabled(false);
        progressBar.setVisibility(View.VISIBLE);
        tvProgressStatus.setVisibility(View.VISIBLE);
        tvProgressStatus.setText("Iniciando optimización manual prioritaria...");

        new Thread(new Runnable() {
            @Override
            public void run() {
                ShizukuRunner.optimizeAllUserPackages(MainActivity.this, true, new ShizukuRunner.ProgressCallback() {
                    @Override
                    public void onProgress(final String currentPackage, final int current, final int total) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                tvProgressStatus.setText("(" + current + "/" + total + ") " + currentPackage);
                            }
                        });
                    }
                });

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        btnOptimizeNow.setEnabled(true);
                        progressBar.setVisibility(View.GONE);
                        tvProgressStatus.setText("¡Optimización prioritaria completada!");
                        loadAppsAsync();
                    }
                });
            }
        }, "art-manual-batch").start();
    }

    private void updateAutoMaintenanceUI() {
        if (tvAutoScopeVal != null) {
            int scope = AppPreferences.getAutoScope(this);
            tvAutoScopeVal.setText(scope == AppPreferences.SCOPE_SIDELOADED ? "Solo Externas" : "Todas");
        }
        if (tvAutoHistoryBadge != null) {
            List<CompileHistoryItem> list = AppPreferences.getCompileHistory(this);
            tvAutoHistoryBadge.setText(list.size() + (list.size() == 1 ? " evento" : " eventos"));
        }
        if (tvLastMaintenanceInfo != null) {
            long lastTime = AppPreferences.getLastMaintenanceTime(this);
            if (lastTime > 0) {
                CompileHistoryItem dummy = new CompileHistoryItem("", "", "", lastTime, true, "");
                String summary = AppPreferences.getLastMaintenanceSummary(this);
                tvLastMaintenanceInfo.setText("Último barrido: " + dummy.getRelativeTime() + " (" + summary + ")");
            } else {
                tvLastMaintenanceInfo.setText("Último barrido: Ninguno aún");
            }
        }
    }

    private void showCompileHistoryDialog() {
        final List<CompileHistoryItem> history = AppPreferences.getCompileHistory(this);

        LinearLayout root = createDarkDialogContainer();

        TextView title = new TextView(this);
        title.setText("📜 Historial de Auto-Optimizaciones");
        title.setTextSize(16f);
        title.setTextColor(0xFFFFFFFF);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(0, 0, 0, dp(10));
        root.addView(title);

        if (history.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Aún no hay compilaciones automáticas registradas.\n\nEl sistema optimiza automáticamente las aplicaciones cuando se instalan, actualizan o durante el mantenimiento diario.");
            empty.setTextColor(0xFF94A3B8);
            empty.setTextSize(13f);
            empty.setPadding(0, dp(6), 0, dp(14));
            root.addView(empty);
        } else {
            ScrollView sv = new ScrollView(this);
            LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(240)
            );
            sv.setLayoutParams(svLp);

            LinearLayout listLayout = new LinearLayout(this);
            listLayout.setOrientation(LinearLayout.VERTICAL);

            for (CompileHistoryItem item : history) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(4), 0, dp(4));

                TextView tvStatus = new TextView(this);
                tvStatus.setText(item.success ? "✔ " : "✖ ");
                tvStatus.setTextColor(item.success ? 0xFF10B981 : 0xFFEF4444);
                tvStatus.setTextSize(13f);
                tvStatus.setTypeface(null, android.graphics.Typeface.BOLD);
                row.addView(tvStatus);

                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                col.setLayoutParams(colLp);

                TextView tvLabel = new TextView(this);
                tvLabel.setText(item.label + " → " + item.filter);
                tvLabel.setTextColor(0xFFFFFFFF);
                tvLabel.setTextSize(12f);
                tvLabel.setTypeface(null, android.graphics.Typeface.BOLD);
                col.addView(tvLabel);

                TextView tvSub = new TextView(this);
                tvSub.setText(item.getFormattedDate() + " (" + item.getRelativeTime() + ") · " + item.getTriggerLabel());
                tvSub.setTextColor(0xFF94A3B8);
                tvSub.setTextSize(10f);
                col.addView(tvSub);

                row.addView(col);
                listLayout.addView(row);
            }
            sv.addView(listLayout);
            root.addView(sv);
        }

        final AlertDialog dialog = buildDarkTvDialog(root);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        btnRow.setPadding(0, dp(12), 0, 0);

        if (!history.isEmpty()) {
            Button btnClear = createDialogButton("Limpiar historial", false);
            btnClear.setTextColor(0xFFEF4444);
            LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clearLp.setMarginEnd(dp(8));
            btnClear.setLayoutParams(clearLp);
            btnClear.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AppPreferences.clearCompileHistory(MainActivity.this);
                    updateAutoMaintenanceUI();
                    dialog.dismiss();
                    AppLog.log(MainActivity.this, "[HISTORIAL] Historial de auto-optimizaciones vaciado.");
                }
            });
            btnRow.addView(btnClear);
        }

        Button btnClose = createDialogButton("Cerrar", true);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnClose.setLayoutParams(closeLp);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnRow.addView(btnClose);

        root.addView(btnRow);

        dialog.show();
        btnClose.requestFocus();
    }

    private void checkAndRunAutoCatchupAsync() {
        if (!AppPreferences.isAutoInstallEnabled(this) && !AppPreferences.isDailyMaintenanceEnabled(this)) {
            return;
        }
        if (!ShizukuRunner.hasPermission() || isCatchupRunning || !btnOptimizeNow.isEnabled()) {
            return;
        }

        final int scope = AppPreferences.getAutoScope(this);
        final List<AppItem> pending = new ArrayList<>();
        for (AppItem app : allLoadedApps) {
            if (scope == AppPreferences.SCOPE_SIDELOADED && !app.isSideloaded) continue;
            if (app.satisfiesTarget() || app.isNonOptimizable) continue;
            pending.add(app);
        }

        if (pending.isEmpty()) {
            return;
        }

        isCatchupRunning = true;
        tvProgressStatus.setText("⚡ Auto-optimizando " + pending.size() + " app(s) pendientes en segundo plano...");
        tvProgressStatus.setVisibility(View.VISIBLE);

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    int compiledCount = 0;
                    for (int i = 0; i < pending.size(); i++) {
                        if (!isCatchupRunning) break;

                        final AppItem target = pending.get(i);
                        final int currentIdx = i + 1;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                tvProgressStatus.setText("⚡ Auto-optimizando (" + currentIdx + "/" + pending.size() + "): " + target.label);
                            }
                        });

                        boolean ok = ShizukuRunner.optimizePackage(MainActivity.this, target.packageName, false, target.targetMode, "catchup");
                        if (ok) compiledCount++;

                        try {
                            Thread.sleep(1500);
                        } catch (InterruptedException ignored) {}
                    }

                    final int finalCompiled = compiledCount;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            isCatchupRunning = false;
                            updateAutoMaintenanceUI();
                            if (finalCompiled > 0) {
                                AppPreferences.setLastMaintenanceResult(MainActivity.this, System.currentTimeMillis(), finalCompiled + " al abrir");
                                updateAutoMaintenanceUI();
                                tvProgressStatus.setText("✔ Auto-optimización al día (" + finalCompiled + " compiladas)");
                            } else {
                                tvProgressStatus.setText("✔ Verificación de fondo completada");
                            }
                            mainHandler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    if (!isCatchupRunning && btnOptimizeNow.isEnabled()) {
                                        tvProgressStatus.setVisibility(View.GONE);
                                    }
                                }
                            }, 4000);
                        }
                    });
                } catch (Throwable t) {
                    isCatchupRunning = false;
                }
            }
        }, "art-auto-catchup").start();
    }

    @Override
    public void onLogUpdated() {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (tvLogs != null) {
                    tvLogs.setText(AppLog.getLogs(MainActivity.this));
                }
            }
        });
    }
}
