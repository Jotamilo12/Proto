package com.jotam.protocolo100;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.time.LocalDate;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Widget interactivo con páginas estables: completar no mueve las filas. */
public final class HabitosWidget extends BaseProtocoloWidget {
    private static final String ACTION = "com.yourwebcrafter.protocolo100.TRACK_HABIT";
    private static final int[] ROWS = {R.id.track_row_0, R.id.track_row_1, R.id.track_row_2};
    private static final int[] NAMES = {R.id.track_name_0, R.id.track_name_1, R.id.track_name_2};
    private static final int[] DETAILS = {R.id.track_detail_0, R.id.track_detail_1, R.id.track_detail_2};
    private static final int[] ADD = {R.id.track_add_0, R.id.track_add_1, R.id.track_add_2};
    private static final int[] SUB = {R.id.track_sub_0, R.id.track_sub_1, R.id.track_sub_2};
    private static final int[] WEEK = {R.id.track_day_0, R.id.track_day_1, R.id.track_day_2, R.id.track_day_3, R.id.track_day_4, R.id.track_day_5, R.id.track_day_6};
    private static final String[] LETTERS = {"L", "M", "X", "J", "V", "S", "D"};

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(ProtocoloWidgets.PREFS, Context.MODE_PRIVATE); }
    static RemoteViews render(Context c, ProtoTrackerModel model, JSONObject snapshot, int id) throws Exception {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_habitos);
        JSONObject cfg = model.state.optJSONObject("cfg"), theme = cfg == null ? null : cfg.optJSONObject("theme");
        String mode = theme == null ? "system" : theme.optString("v", "system");
        boolean dark = "dark".equals(mode) || (!"light".equals(mode) && (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        int ink = dark ? 0xffeef2f9 : 0xff0d1220, muted = dark ? 0xffa3aec2 : 0xff5b6678, accent = dark ? 0xff61d7c5 : 0xff0b7f70;
        v.setInt(R.id.track_root, "setBackgroundResource", dark ? R.drawable.widget_background_dark : R.drawable.widget_background);
        for (int view : new int[]{R.id.track_title, R.id.track_streak, R.id.track_prev, R.id.track_next}) v.setTextColor(view, accent);
        for (int view : new int[]{R.id.track_metric, R.id.track_empty}) v.setTextColor(view, ink);
        for (int view : new int[]{R.id.track_hint, R.id.track_page}) v.setTextColor(view, muted);
        Intent open = new Intent(c, MainActivity.class).setAction(c.getPackageName() + ".widget.habitos")
                .putExtra(ProtocoloWidgets.EXTRA_VIEW, "hoy").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent app = PendingIntent.getActivity(c, 4, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        v.setOnClickPendingIntent(R.id.track_header, app);
        v.setOnClickPendingIntent(R.id.track_empty, app);
        v.setOnClickPendingIntent(R.id.track_week, app);
        JSONObject day = model.day(model.today), streak = snapshot.optJSONObject("racha");
        int percent = day.optInt("percent"), total = day.optInt("total");
        v.setTextViewText(R.id.track_metric, !model.ready() ? "Empieza en Proto" : total > 0 ? percent + "% de hoy" : day.optBoolean("secured") ? "Hoy suma ✓" : "A tu ritmo");
        v.setTextViewText(R.id.track_streak, "🔥 " + (streak == null ? 0 : streak.optInt("current")) + " días");
        v.setProgressBar(R.id.track_progress, 100, percent, false);
        v.setContentDescription(R.id.track_header, "Abrir Proto. Progreso de hoy: " + percent + " por ciento. " + (streak == null ? 0 : streak.optInt("current")) + " días de racha.");
        v.setTextViewText(R.id.track_hint, !model.ready() ? "Tu progreso, a un toque" : day.optBoolean("secured") ? "Día asegurado · sigue a tu ritmo" : total > 0 ? day.optInt("done") + "/" + total + " diarios · objetivo " + day.optInt("rule") + "%" : "Hoy no hay hábitos diarios");
        JSONArray week = snapshot.optJSONArray("week");
        for (int i = 0; i < WEEK.length; i++) {
            JSONObject d = week == null ? null : week.optJSONObject(i);
            String status = d == null ? "future" : d.optString("status"), date = d == null ? "" : d.optString("date");
            boolean now = model.today.toString().equals(date);
            String symbol = "ok".equals(status) ? "✓" : "frz".equals(status) ? "❄" : "miss".equals(status) ? "·" : "neu".equals(status) ? "–" : now ? "○" : "·";
            v.setTextViewText(WEEK[i], LETTERS[i] + "\n" + symbol);
            v.setTextColor(WEEK[i], "ok".equals(status) || now ? accent : "miss".equals(status) ? (dark ? 0xffffad85 : 0xffa44825) : muted);
            v.setInt(WEEK[i], "setBackgroundResource", now ? (dark ? R.drawable.track_today_dark : R.drawable.track_today) : android.R.color.transparent);
            String description = "ok".equals(status) ? "cumplido" : "frz".equals(status) ? "protegido" : "miss".equals(status) ? "sin completar" : "neu".equals(status) ? "descanso" : now ? "en curso" : "sin registro";
            v.setContentDescription(WEEK[i], date + (now ? ", hoy, " : ", ") + description);
        }
        List<JSONObject> habits = model.visible();
        int height = AppWidgetManager.getInstance(c).getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 410);
        float scale = c.getResources().getConfiguration().fontScale;
        int rows = Math.max(1, Math.min(3, (int) ((height - 175 - 55 * scale) / Math.max(60, 48 * scale))));
        int pages = Math.max(1, (habits.size() + rows - 1) / rows), page = Math.max(0, Math.min(pages - 1, prefs(c).getInt("track-page-" + id, 0)));
        v.setViewVisibility(R.id.track_empty, habits.isEmpty() ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.track_empty, model.ready() ? "Sin hábitos para hoy.\nToca para añadir uno en Proto." : "Crea tu meta y tus hábitos.\nToca para abrir Proto.");
        v.setTextViewText(R.id.track_page, habits.isEmpty() ? "Tu siguiente paso empieza aquí" : (page + 1) + " / " + pages + " · " + habits.size() + " hábitos");
        v.setViewVisibility(R.id.track_prev, pages > 1 ? View.VISIBLE : View.INVISIBLE);
        v.setViewVisibility(R.id.track_next, pages > 1 ? View.VISIBLE : View.INVISIBLE);
        v.setOnClickPendingIntent(R.id.track_prev, action(c, id, model.today, "page", "", page, (page + pages - 1) % pages));
        v.setOnClickPendingIntent(R.id.track_next, action(c, id, model.today, "page", "", page, (page + 1) % pages));
        for (int row = 0; row < ROWS.length; row++) {
            int index = page * rows + row;
            v.setViewVisibility(ROWS[row], row < rows && index < habits.size() ? View.VISIBLE : View.GONE);
            if (row >= rows || index >= habits.size()) continue;
            JSONObject h = habits.get(index), t = model.terms(h, model.today);
            String habitId = h.optString("id"), title = ProtoTrackerModel.title(h);
            int current = model.value(habitId, model.today), count = model.count(t);
            boolean done = current >= count;
            String detail = model.flex(t) ? model.periodDone(h, model.today) + "/" + t.optInt("target", 1) + ("month".equals(t.optString("period")) ? " este mes" : " esta semana") + (done ? " · hoy ✓" : " · hoy pendiente") : Math.min(current, count) + "/" + count + " hoy" + (done ? " · completo" : "");
            v.setTextViewText(NAMES[row], title);
            v.setTextViewText(DETAILS[row], detail);
            v.setTextColor(NAMES[row], ink);
            v.setTextColor(DETAILS[row], muted);
            v.setOnClickPendingIntent(NAMES[row], app);
            v.setOnClickPendingIntent(DETAILS[row], app);
            v.setTextViewText(ADD[row], done ? "✓" : count > 1 ? "+" : "○");
            v.setTextColor(ADD[row], accent);
            v.setInt(ADD[row], "setBackgroundResource", dark ? R.drawable.track_today_dark : R.drawable.track_today);
            v.setBoolean(ADD[row], "setEnabled", !done);
            v.setOnClickPendingIntent(ADD[row], action(c, id, model.today, "mark", habitId, current, 1));
            v.setContentDescription(ADD[row], (count > 1 ? "Sumar una repetición de " : "Marcar ") + title + ". " + detail);
            v.setTextColor(SUB[row], muted);
            v.setViewVisibility(SUB[row], current > 0 ? View.VISIBLE : View.INVISIBLE);
            v.setOnClickPendingIntent(SUB[row], action(c, id, model.today, "mark", habitId, current, -1));
            v.setContentDescription(SUB[row], "Deshacer " + (count > 1 ? "una repetición de " : "la marca de hoy de ") + title);
        }
        return v;
    }
    private static PendingIntent action(Context c, int widget, LocalDate date, String kind, String habit, int expected, int amount) {
        Uri data = new Uri.Builder().scheme("proto-widget").authority(kind).appendPath(Integer.toString(widget)).appendPath(date.toString())
                .appendPath(habit).appendPath(Integer.toString(expected)).appendPath(Integer.toString(amount)).build();
        Intent intent = new Intent(c, HabitosWidget.class).setAction(ACTION).setData(data)
                .putExtra("widget", widget).putExtra("date", date.toString()).putExtra("kind", kind).putExtra("habit", habit).putExtra("expected", expected).putExtra("amount", amount);
        return PendingIntent.getBroadcast(c, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    @Override public void onReceive(Context c, Intent intent) {
        if (!ACTION.equals(intent.getAction())) { super.onReceive(c, intent); return; }
        try {
            if (!LocalDate.now().toString().equals(intent.getStringExtra("date"))) {
                Toast.makeText(c, "Es un nuevo día. Widget actualizado.", Toast.LENGTH_SHORT).show();
            } else if ("page".equals(intent.getStringExtra("kind"))) {
                prefs(c).edit().putInt("track-page-" + intent.getIntExtra("widget", 0), Math.max(0, intent.getIntExtra("amount", 0))).apply();
            } else if ("mark".equals(intent.getStringExtra("kind"))) {
                synchronized (ProtoTrackerModel.class) {
                    JSONObject state = new JSONObject(prefs(c).getString(ProtocoloWidgets.STATE_KEY, "{}"));
                    ProtoTrackerModel model = new ProtoTrackerModel(state, LocalDate.now());
                    if (model.change(intent.getStringExtra("habit"), LocalDate.now(), intent.getIntExtra("expected", -1), intent.getIntExtra("amount", 0))) {
                        if (!prefs(c).edit().putString(ProtocoloWidgets.STATE_KEY, state.toString())
                                .putLong(ProtoTrackerModel.REVISION_KEY, prefs(c).getLong(ProtoTrackerModel.REVISION_KEY, 0) + 1).commit()) throw new IllegalStateException("save");
                        ProtoReminders.refreshToday(c, model);
                        MainActivity.reloadIfOpen();
                    }
                }
            }
        } catch (Exception invalid) { Toast.makeText(c, "No se pudo guardar. Abre Proto para intentarlo.", Toast.LENGTH_SHORT).show(); }
        ProtocoloWidgets.updateAll(c);
    }
    @Override public void onDeleted(Context c, int[] ids) {
        SharedPreferences.Editor edit = prefs(c).edit();
        for (int id : ids) edit.remove("track-page-" + id);
        edit.apply();
        super.onDeleted(c, ids);
    }
}
