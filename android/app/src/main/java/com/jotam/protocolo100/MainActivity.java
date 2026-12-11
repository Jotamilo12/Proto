package com.jotam.protocolo100;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Proto: contenedor local, sin permiso de Internet ni Chrome. El estado anterior de Protocolo 100 ("state") se conserva sin usarse. */
public class MainActivity extends Activity {
    private static final int EXPORT = 10, IMPORT = 11, NOTIFY = 12, MAX_BYTES = 1048576;
    private static java.lang.ref.WeakReference<MainActivity> current = new java.lang.ref.WeakReference<>(null);
    private static final int LIGHT_BACKGROUND = 0xfff3f5f9, DARK_BACKGROUND = 0xff080b14;
    private WebView web;
    private FrameLayout content;
    private SharedPreferences store;
    private boolean pageReady;
    private boolean pageFailed;
    private View loadError;
    private TextView errorText;
    private Button retry;
    private String pendingView;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    @Override @SuppressLint("SetJavaScriptEnabled")
    public void onCreate(Bundle state) {
        store = getSharedPreferences(ProtocoloWidgets.PREFS, MODE_PRIVATE);
        String mode = savedThemeMode();
        boolean dark = "dark".equals(mode) || ("system".equals(mode) && systemIsDark());
        setTheme(dark ? R.style.AppThemeDark : R.style.AppTheme);
        super.onCreate(state);
        current = new java.lang.ref.WeakReference<>(this);
        ProtoReminders.createChannels(this);
        applyNativeTheme(dark);
        pendingView = widgetView(getIntent());
        web = new WebView(this);
        web.setBackgroundColor(dark ? DARK_BACKGROUND : LIGHT_BACKGROUND);
        WebSettings settings = web.getSettings();
        // JavaScript solo procesa el calendario que viene firmado dentro del APK.
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        web.addJavascriptInterface(new LocalBridge(), "ProtocoloNative");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (LocalPage.accepts(url)) { pageReady = false; pageFailed = false; }
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (pageFailed || !LocalPage.accepts(url)) return;
                view.evaluateJavascript("typeof window.protocoloExportar === 'function' && typeof window.protocoloAbrirVista === 'function'", ready -> {
                    if (isFinishing() || isDestroyed() || pageFailed) return;
                    if (!"true".equals(ready)) { showLoadError(); return; }
                    pageReady = true;
                    openWidgetView();
                });
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !LocalPage.accepts(request.getUrl().toString());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !LocalPage.accepts(url);
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return localResponse(request.getUrl().toString(), request.getMethod());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                return localResponse(url, "GET");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) showLoadError();
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame()) showLoadError();
            }
        });
        content = new FrameLayout(this);
        content.addView(web, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout errorBox = new LinearLayout(this);
        errorBox.setOrientation(LinearLayout.VERTICAL);
        errorBox.setGravity(android.view.Gravity.CENTER);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        errorBox.setPadding(padding, padding, padding, padding);
        errorText = new TextView(this);
        errorText.setText("No se pudo abrir Proto.\nTu progreso sigue guardado en este teléfono.");
        errorText.setTextSize(18);
        errorText.setGravity(android.view.Gravity.CENTER);
        errorBox.addView(errorText);
        retry = new Button(this);
        retry.setText("Volver a abrir");
        retry.setOnClickListener(view -> loadLocalPage());
        errorBox.addView(retry);
        loadError = errorBox;
        loadError.setVisibility(View.GONE);
        content.addView(loadError, new FrameLayout.LayoutParams(-1, -1));
        setContentView(content);
        applyNativeTheme(dark);
        // Android 15 dibuja de borde a borde: respetar barras y teclado.
        content.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        loadLocalPage();
    }

    private String savedThemeMode() {
        try {
            JSONObject cfg = new JSONObject(store.getString(ProtocoloWidgets.STATE_KEY, "{}")).optJSONObject("cfg");
            JSONObject saved = cfg == null ? null : cfg.optJSONObject("theme");
            String mode = saved == null ? "system" : saved.optString("v", "system");
            return "dark".equals(mode) || "light".equals(mode) ? mode : "system";
        } catch (Exception invalid) { return "system"; }
    }

    private boolean systemIsDark() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Colores nativos e insets acompañan al tema web; el estado lo guarda la app. */
    private void applyNativeTheme(boolean dark) {
        if (isFinishing() || isDestroyed()) return;
        int background = dark ? DARK_BACKGROUND : LIGHT_BACKGROUND;
        setTheme(dark ? R.style.AppThemeDark : R.style.AppTheme);
        getWindow().setBackgroundDrawable(new ColorDrawable(background));
        getWindow().getDecorView().setBackgroundColor(background);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
        int lightBars = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        getWindow().getDecorView().setSystemUiVisibility(dark ? flags & ~lightBars : flags | lightBars);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int appearance = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : appearance, appearance);
            }
        }
        if (web != null) web.setBackgroundColor(background);
        if (content != null) content.setBackgroundColor(background);
        if (loadError != null) loadError.setBackgroundColor(background);
        if (errorText != null) errorText.setTextColor(dark ? 0xffeef2f9 : 0xff0d1220);
        if (retry != null) {
            retry.setBackgroundTintList(ColorStateList.valueOf(dark ? 0xff244f49 : 0xffd7efe9));
            retry.setTextColor(dark ? 0xffeef2f9 : 0xff134e43);
        }
    }

    private WebResourceResponse localResponse(String url, String method) {
        if (LocalPage.accepts(url) && "GET".equals(method)) {
            try {
                // También una recarga recibe el archivo del APK. Nunca se intenta
                // resolver este origen en Internet y se conserva el almacenamiento.
                return new WebResourceResponse("text/html", "UTF-8", 200, "OK",
                        java.util.Collections.singletonMap("Cache-Control", "no-store"),
                        getAssets().open("index.html"));
            } catch (java.io.IOException exception) {
                return new WebResourceResponse("text/plain", "UTF-8", 500, "Local content unavailable",
                        java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
            }
        }
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked",
                java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private void loadLocalPage() {
        pageReady = false;
        pageFailed = false;
        loadError.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        web.loadUrl(LocalPage.URL);
    }

    private void showLoadError() {
        if (isFinishing() || isDestroyed()) return;
        pageReady = false;
        pageFailed = true;
        web.setVisibility(View.GONE);
        loadError.setVisibility(View.VISIBLE);
    }

    private class LocalBridge {
        private long readRevision = store.getLong(ProtoTrackerModel.REVISION_KEY, 0);
        @JavascriptInterface public void pinHabitWidget() {
            runOnUiThread(() -> {
                android.appwidget.AppWidgetManager manager = android.appwidget.AppWidgetManager.getInstance(MainActivity.this);
                if (manager.isRequestPinAppWidgetSupported())
                    manager.requestPinAppWidget(new android.content.ComponentName(MainActivity.this, HabitosWidget.class), null, null);
                else message("Mantén pulsada tu pantalla de inicio → Widgets → Proto → Mis hábitos.");
            });
        }
        @JavascriptInterface public boolean isSystemDark() { return systemIsDark(); }
        @JavascriptInterface public void setTheme(String mode, boolean dark) {
            if (!"dark".equals(mode) && !"light".equals(mode) && !"system".equals(mode)) return;
            boolean effectiveDark = "dark".equals(mode) || ("system".equals(mode) && dark);
            runOnUiThread(() -> applyNativeTheme(effectiveDark));
        }
        @JavascriptInterface public String readState() {
            synchronized (ProtoTrackerModel.class) {
                readRevision = store.getLong(ProtoTrackerModel.REVISION_KEY, 0);
                return store.getString(ProtocoloWidgets.STATE_KEY, "");
            }
        }
        @JavascriptInterface public boolean saveState(String json) {
            try {
                if (json == null || json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) return false;
                JSONObject value = new JSONObject(json);
                if (!"Proto".equals(value.optString("app"))) return false;
                value.getJSONArray("habits");
                for (String field : new String[]{"log", "cfg"}) value.getJSONObject(field);
                // commit confirma el guardado antes de mostrar 'Guardado'.
                synchronized (ProtoTrackerModel.class) {
                    if (readRevision != store.getLong(ProtoTrackerModel.REVISION_KEY, 0)) {
                        reloadIfOpen();
                        return false;
                    }
                    return store.edit().putString(ProtocoloWidgets.STATE_KEY, json).commit();
                }
            } catch (Exception exception) { return false; }
        }
        @JavascriptInterface public boolean saveWidgetSnapshot(String json) {
            try {
                if (json == null || json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) return false;
                JSONObject value = new JSONObject(json);
                if (value.optInt("v") != 2) return false;
                value.getJSONArray("days");
                value.getJSONObject("racha");
                if (!store.edit().putString(ProtocoloWidgets.SNAPSHOT_KEY, json).commit()) return false;
                runOnUiThread(() -> ProtocoloWidgets.updateAll(MainActivity.this));
                return true;
            } catch (Exception exception) { return false; }
        }
        @JavascriptInterface public boolean saveReminders(String json) {
            if (json == null || json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) return false;
            return ProtoReminders.save(MainActivity.this, json);
        }
        @JavascriptInterface public boolean notificationsAllowed() { return ProtoReminders.allowed(MainActivity.this); }
        @JavascriptInterface public void requestNotifications() { runOnUiThread(MainActivity.this::requestNotificationPermission); }
        @JavascriptInterface public void testNotification() { ProtoReminders.test(MainActivity.this); }
        @JavascriptInterface public void openNotificationSettings() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                } catch (Exception exception) { message("No se pudieron abrir los ajustes de notificaciones."); }
            });
        }
        @JavascriptInterface public void exportBackup() { runOnUiThread(MainActivity.this::exportBackup); }
        @JavascriptInterface public void importBackup() { runOnUiThread(MainActivity.this::importBackup); }
    }

    private void requestNotificationPermission() {
        ProtoReminders.createChannels(this);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
        } else notifyPermission(ProtoReminders.allowed(this));
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == NOTIFY) notifyPermission(results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED);
    }

    private void notifyPermission(boolean granted) {
        if (pageReady) web.evaluateJavascript("window.protoPermisoNotif && window.protoPermisoNotif(" + granted + ")", null);
    }

    /** El botón «Hecho ✓» de una notificación cambió el estado: la interfaz abierta lo vuelve a leer. */
    static void reloadIfOpen() {
        MainActivity activity = current.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        activity.runOnUiThread(() -> {
            if (activity.pageReady) activity.web.evaluateJavascript("window.protoRecargarEstado && window.protoRecargarEstado()", null);
        });
    }

    private void exportBackup() {
        web.evaluateJavascript("window.protocoloExportar()", value -> {
            try {
                Object decoded = new JSONTokener(value).nextValue();
                if (!(decoded instanceof String)) throw new IllegalArgumentException();
                if (!store.edit().putString("pending-export", (String) decoded).commit()) throw new IllegalStateException();
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, "Proto-copia.json");
                startActivityForResult(intent, EXPORT);
            } catch (Exception exception) { message("No se pudo preparar la copia."); }
        });
    }

    private void importBackup() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            startActivityForResult(intent, IMPORT);
        } catch (Exception exception) { message("No se pudo abrir el selector de archivos."); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == EXPORT) {
            String copy = store.getString("pending-export", "");
            io.execute(() -> {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null || copy.isEmpty()) throw new IllegalStateException();
                    out.write(copy.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    message("Copia guardada.");
                } catch (Exception exception) { message("No se pudo guardar el archivo."); }
            });
        } else if (request == IMPORT) {
            io.execute(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IllegalStateException();
                    String copy = new String(readLimited(in), StandardCharsets.UTF_8);
                    new JSONObject(copy); // Rechazar archivos que no sean JSON antes de confirmar.
                    runOnUiThread(() -> new AlertDialog.Builder(this)
                        .setTitle("Restaurar copia")
                        .setMessage("Se reemplazara el progreso actual por el de esta copia.")
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Restaurar", (dialog, which) -> web.evaluateJavascript(
                            "window.protocoloImportar(" + JSONObject.quote(copy) + ")", resultJson -> {
                                try {
                                    JSONObject status = new JSONObject(resultJson);
                                    message(status.optBoolean("ok") ? "Copia restaurada." : status.optString("error"));
                                } catch (Exception exception) { message("No se pudo restaurar la copia."); }
                            })).show());
                } catch (Exception exception) { message("El archivo no es una copia valida o es demasiado grande."); }
            });
        }
    }

    private static byte[] readLimited(InputStream input) throws java.io.IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (result.size() + count > MAX_BYTES) throw new java.io.IOException("Too large");
            result.write(buffer, 0, count);
        }
        return result.toByteArray();
    }

    private void message(String text) {
        runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) Toast.makeText(this, text, Toast.LENGTH_LONG).show(); });
    }

    @Override protected void onResume() {
        super.onResume();
        // Reconsultar el sistema al volver desde sus ajustes, sin escribir preferencias.
        String mode = savedThemeMode();
        applyNativeTheme("dark".equals(mode) || ("system".equals(mode) && systemIsDark()));
        if (pageReady) {
            web.evaluateJavascript("window.protocoloAplicarTema && window.protocoloAplicarTema()", null);
            web.evaluateJavascript("window.protoRecargarEstado && window.protoRecargarEstado()", null);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        pendingView = widgetView(intent);
        openWidgetView();
    }

    private static String widgetView(Intent intent) {
        String view = intent == null ? null : intent.getStringExtra(ProtocoloWidgets.EXTRA_VIEW);
        return "hoy".equals(view) || "progreso".equals(view) || "metas".equals(view) ? view : null;
    }

    private void openWidgetView() {
        if (!pageReady || pendingView == null) return;
        String view = pendingView;
        pendingView = null;
        getIntent().removeExtra(ProtocoloWidgets.EXTRA_VIEW);
        web.evaluateJavascript("window.protocoloAbrirVista && window.protocoloAbrirVista(" + JSONObject.quote(view) + ")", null);
    }

    @Override public void onBackPressed() {
        if (!pageReady) { finish(); return; }
        web.evaluateJavascript("window.protocoloBack()", handled -> {
            if (!"true".equals(handled)) finish();
        });
    }

    @Override protected void onDestroy() {
        if (current.get() == this) current.clear();
        web.removeJavascriptInterface("ProtocoloNative");
        web.destroy();
        io.shutdown();
        super.onDestroy();
    }
}
