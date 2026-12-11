package com.jotam.protocolo100;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Los widgets calculan el progreso desde el estado local, incluso sin abrir la app.
 */
final class ProtocoloWidgets {
    static final String PREFS = "protocolo100-local-v1";
    /** Estado de Proto. La clave "state" del antiguo Protocolo 100 se conserva intacta. */
    static final String STATE_KEY = "proto-state";
    static final String SNAPSHOT_KEY = "proto-widget-snapshot";
    static final String EXTRA_VIEW = "protocolo-widget-view";
    private static final Class<?>[] PROVIDERS = {HoyWidget.class, ProgresoWidget.class, MetasWidget.class, HabitosWidget.class};
    private static final Locale SPANISH = new Locale("es");
    private static final int[] MILESTONES = {3, 7, 14, 21, 30, 50, 75, 100, 150, 200, 365};

    private ProtocoloWidgets() {}

    static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        boolean active = false;
        for (Class<?> provider : PROVIDERS) if (manager.getAppWidgetIds(new ComponentName(context, provider)).length > 0) active = true;
        if (!active) { scheduleNextDay(context, manager); return; }
        LocalDate today = LocalDate.now();
        ProtoTrackerModel model;
        JSONObject snapshot;
        try {
            JSONObject state = new JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(STATE_KEY, "{}"));
            model = new ProtoTrackerModel(state, today);
            snapshot = model.snapshot();
        } catch (Exception invalid) { model = new ProtoTrackerModel(new JSONObject(), today); snapshot = new JSONObject(); }
        for (int type = 0; type < PROVIDERS.length; type++) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, PROVIDERS[type]));
            if (type < 3 && ids.length != 0) manager.updateAppWidget(ids, render(context, snapshot, today, type));
            if (type == 3) for (int id : ids) {
                try { manager.updateAppWidget(id, HabitosWidget.render(context, model, snapshot, id)); }
                catch (Exception invalid) { android.util.Log.w("ProtoWidget", "No se pudo dibujar Mis hábitos", invalid); }
            }
        }
        scheduleNextDay(context, manager);
    }

    private static RemoteViews render(Context context, JSONObject snapshot, LocalDate today, int type) {
        int layout = type == 0 ? R.layout.widget_hoy : type == 1 ? R.layout.widget_progreso : R.layout.widget_metas;
        String destination = type == 0 ? "hoy" : type == 1 ? "progreso" : "metas";
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        applyTheme(context, views);
        Intent intent = new Intent(context, MainActivity.class)
                .setAction(context.getPackageName() + ".widget." + destination)
                .putExtra(EXTRA_VIEW, destination)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openApp = PendingIntent.getActivity(context, type, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_root, openApp);
        // Un resumen de otra versión (sin "v":2) solo invita a abrir la app.
        if (snapshot.optInt("v") != 2) snapshot = new JSONObject();
        if (type == 0) renderToday(views, snapshot, today);
        else if (type == 1) renderGoal(views, snapshot, today);
        else renderStreak(views, snapshot, today);
        return views;
    }

    private static void renderToday(RemoteViews views, JSONObject snapshot, LocalDate today) {
        String title = "HOY · " + today.format(DateTimeFormatter.ofPattern("d MMM", SPANISH)).toUpperCase(SPANISH);
        JSONObject day = findDay(snapshot.optJSONArray("days"), today);
        if (day == null) {
            bind(views, title, "Proto", "Abre Proto para cargar tus hábitos de hoy.", "", 0, "Toca para abrir Proto");
            return;
        }
        int total = Math.max(0, day.optInt("total"));
        int done = clamp(day.optInt("done"), 0, total);
        int percent = clamp(day.optInt("percent"), 0, 100);
        if (total == 0) {
            bind(views, title, "Día libre", "No tienes hábitos diarios para hoy.", flexLine(snapshot, today), 0, "Toca para ver tu día");
            return;
        }
        String[] pending = new String[2];
        int count = 0;
        JSONArray tasks = day.optJSONArray("tasks");
        if (tasks != null) for (int i = 0; i < tasks.length() && count < pending.length; i++) {
            JSONObject task = tasks.optJSONObject(i);
            if (task != null && !task.optBoolean("done") && !task.optString("title").isEmpty())
                pending[count++] = "• " + label(task.optString("title"), 120);
        }
        String first = count > 0 ? pending[0] : "Todo completo por hoy. ¡Bien hecho!";
        String second = count > 1 ? pending[1] : "";
        bind(views, title, done + " de " + total + " hábitos", first, second, percent, "Toca para marcar tus hábitos");
    }

    private static void renderGoal(RemoteViews views, JSONObject snapshot, LocalDate today) {
        JSONObject goal = snapshot.optJSONObject("goal");
        LocalDate start = goal == null ? null : date(goal.optString("start"));
        LocalDate end = goal == null ? null : date(goal.optString("end"));
        if (goal == null || start == null || end == null) {
            bind(views, "MI META", "Sin meta", "Abre Proto y define tu meta.", "", 0, "Toca para crear tu meta");
            return;
        }
        String title = label(goal.optString("title", "Mi meta"), 60).toUpperCase(SPANISH);
        int total = (int) Math.max(1, ChronoUnit.DAYS.between(start, end) + 1);
        int compliance = clamp(goal.optInt("percent"), 0, 100);
        if (today.isBefore(start)) {
            long wait = ChronoUnit.DAYS.between(today, start);
            bind(views, title, "Empieza en " + wait + (wait == 1 ? " día" : " días"),
                    "Del " + shortDate(start) + " al " + shortDate(end), total + " días en total", 0, "Toca para ver tu plan");
        } else if (today.isAfter(end)) {
            bind(views, title, "Meta terminada", "Cumplimiento: " + compliance + " %", "Abre Proto para empezar otra meta.", 100, "Toca para ver tu progreso");
        } else {
            int day = (int) ChronoUnit.DAYS.between(start, today) + 1;
            long left = ChronoUnit.DAYS.between(today, end);
            bind(views, title, "Día " + day + " de " + total, "Cumplimiento: " + compliance + " %",
                    left == 0 ? "Hoy es el último día." : "Faltan " + left + (left == 1 ? " día" : " días") + " · termina el " + shortDate(end),
                    Math.round(day * 100f / total), "Toca para ver tu progreso");
        }
    }

    private static void renderStreak(RemoteViews views, JSONObject snapshot, LocalDate today) {
        JSONObject streak = snapshot.optJSONObject("racha");
        LocalDate saved = streak == null ? null : date(streak.optString("date"));
        if (streak == null || saved == null) {
            bind(views, "RACHA", "🔥 0 días", "Abre Proto para encender tu racha.", "", 0, "Toca para ver tus logros");
            return;
        }
        int current = Math.max(0, streak.optInt("current"));
        boolean doneThatDay = streak.optBoolean("todayDone");
        int freezes = Math.max(0, streak.optInt("freezes"));
        String metric = "🔥 " + current + (current == 1 ? " día" : " días");
        String first;
        String second;
        if (saved.equals(today)) {
            first = doneThatDay ? "Hoy ya está asegurado." : "Completa tus hábitos de hoy para mantenerla.";
            second = flexLine(snapshot, today);
        } else if (saved.plusDays(1).equals(today) && doneThatDay) {
            first = "Completa tus hábitos de hoy para llegar a " + (current + 1) + ".";
            second = "";
        } else {
            first = "Abre Proto para actualizar tu racha.";
            second = "";
        }
        if (second.isEmpty() && freezes > 0) second = "❄ " + freezes + (freezes == 1 ? " protector disponible" : " protectores disponibles");
        int next = MILESTONES[MILESTONES.length - 1];
        for (int milestone : MILESTONES) if (milestone > current) { next = milestone; break; }
        bind(views, "RACHA · PRÓXIMO HITO " + next, metric, first, second, clamp(Math.round(current * 100f / next), 0, 100), "Toca para ver tus logros");
    }

    /** Primera actividad flexible: "Gimnasio 2/3 esta semana". */
    private static String flexLine(JSONObject snapshot, LocalDate today) {
        JSONArray flex = snapshot.optJSONArray("flex");
        if (flex == null || !today.toString().equals(snapshot.optString("date"))) return "";
        for (int i = 0; i < flex.length(); i++) {
            JSONObject item = flex.optJSONObject(i);
            if (item == null) continue;
            int done = Math.max(0, item.optInt("done"));
            int target = Math.max(1, item.optInt("target"));
            if (done >= target) continue;
            String period = "month".equals(item.optString("period")) ? " este mes" : " esta semana";
            return label(item.optString("name"), 60) + " · " + done + "/" + target + period;
        }
        return flex.length() > 0 ? "Actividades flexibles al día." : "";
    }

    private static void bind(RemoteViews views, String title, String metric, String first, String second, int percent, String footer) {
        views.setTextViewText(R.id.widget_title, title);
        views.setTextViewText(R.id.widget_metric, metric);
        views.setTextViewText(R.id.widget_first, first);
        views.setTextViewText(R.id.widget_second, second);
        views.setViewVisibility(R.id.widget_second, second.isEmpty() ? View.GONE : View.VISIBLE);
        views.setTextViewText(R.id.widget_footer, footer);
        views.setProgressBar(R.id.widget_progress, 100, percent, false);
        views.setContentDescription(R.id.widget_root, title + ". " + metric + ". " + first + ". " + second + ". " + footer);
    }

    private static void applyTheme(Context context, RemoteViews views) {
        String mode = "system";
        try {
            JSONObject state = new JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(STATE_KEY, "{}"));
            mode = state.getJSONObject("cfg").getJSONObject("theme").optString("v", "system");
        } catch (Exception empty) { /* La primera apertura sigue el tema del teléfono. */ }
        boolean dark = "dark".equals(mode) || (!"light".equals(mode)
                && (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        views.setInt(R.id.widget_root, "setBackgroundResource", dark ? R.drawable.widget_background_dark : R.drawable.widget_background);
        views.setTextColor(R.id.widget_title, dark ? 0xff2fc9b0 : 0xff0b7f70);
        views.setTextColor(R.id.widget_metric, dark ? 0xffeef2f9 : 0xff0d1220);
        views.setTextColor(R.id.widget_first, dark ? 0xffc4cddd : 0xff2b3446);
        views.setTextColor(R.id.widget_second, dark ? 0xffc4cddd : 0xff2b3446);
        views.setTextColor(R.id.widget_footer, dark ? 0xffa3aec2 : 0xff5b6678);
    }

    private static JSONObject findDay(JSONArray days, LocalDate target) {
        if (days == null) return null;
        for (int i = 0; i < days.length(); i++) {
            JSONObject item = days.optJSONObject(i);
            if (item != null && target.toString().equals(item.optString("date"))) return item;
        }
        return null;
    }

    private static String shortDate(LocalDate value) { return value.format(DateTimeFormatter.ofPattern("d MMM", SPANISH)); }

    private static LocalDate date(String value) {
        try { return LocalDate.parse(value); } catch (Exception invalid) { return null; }
    }

    private static int clamp(int value, int minimum, int maximum) { return Math.max(minimum, Math.min(maximum, value)); }
    private static String label(String value, int limit) { return value.length() > limit ? value.substring(0, limit - 1) + "…" : value; }

    private static void scheduleNextDay(Context context, AppWidgetManager manager) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        Intent intent = new Intent(context, WidgetDayReceiver.class).setAction(context.getPackageName() + ".WIDGET_NEXT_DAY");
        PendingIntent alarm = PendingIntent.getBroadcast(context, 100, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        boolean active = false;
        for (Class<?> provider : PROVIDERS) if (manager.getAppWidgetIds(new ComponentName(context, provider)).length > 0) active = true;
        if (!active) { alarms.cancel(alarm); return; }
        long next = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000;
        // Alarma aproximada: funciona sin acceso especial a alarmas exactas.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm);
    }
}

abstract class BaseProtocoloWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) { ProtocoloWidgets.updateAll(context); }
    @Override public void onEnabled(Context context) { ProtocoloWidgets.updateAll(context); }
    @Override public void onDisabled(Context context) { ProtocoloWidgets.updateAll(context); }
    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) { ProtocoloWidgets.updateAll(context); }
}
