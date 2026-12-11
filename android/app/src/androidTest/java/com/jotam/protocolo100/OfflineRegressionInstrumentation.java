package com.jotam.protocolo100;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.Iterator;
import org.json.JSONArray;
import org.json.JSONObject;

/** Regresión offline: paridad JS/Java, botones reales de RemoteViews y capturas. */
public final class OfflineRegressionInstrumentation extends Instrumentation {
    private int assertions;
    private Context target;
    private SharedPreferences prefs;
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    @Override public void onStart() {
        Bundle result = new Bundle();
        target = getTargetContext();
        prefs = target.getSharedPreferences(ProtocoloWidgets.PREFS, Context.MODE_PRIVATE);
        Map<String, ?> original = prefs.getAll();
        int code = Activity.RESULT_OK;
        try {
            JSONArray fixtures = new JSONArray(new String(getContext().getAssets().open("widget-parity.json").readAllBytes(), StandardCharsets.UTF_8));
            for (int i = 0; i < fixtures.length(); i++) {
                JSONObject f = fixtures.getJSONObject(i);
                ProtoTrackerModel m = new ProtoTrackerModel(f.getJSONObject("state"), LocalDate.parse(f.getString("date")));
                subset(f.getJSONObject("snapshot"), m.snapshot(), f.getString("date"));
            }
            check(!new ProtoTrackerModel(new JSONObject(), LocalDate.now()).ready(), "Sin onboarding no se inventan hábitos");
            LocalDate date = LocalDate.parse("2026-10-01");
            JSONObject state = new JSONObject(fixtures.getJSONObject(3).getJSONObject("state").toString());
            ProtoTrackerModel m = new ProtoTrackerModel(state, date);
            check(m.change("hagua", date, 1, 1), "Sumar contador");
            check(!m.change("hagua", date, 1, 1), "Doble toque con vista antigua no duplica");
            check(m.change("hagua", date, 2, -1), "Restar contador");
            check(m.change("hcaminar", date, 1, -1), "Deshacer semanal");
            check(m.value("hcaminar", date) == 0, "Marca semanal borrada");
            check(!m.change("hfuturo", date, 0, 1), "Hábito futuro protegido");
            check(!m.change("harchivo", date, 0, 1), "Archivo protegido");
            check(!m.change("hagua", date.minusDays(1), 3, -1), "Vista de ayer protegida");
            ProtoTrackerModel tomorrow = new ProtoTrackerModel(state, date.plusDays(1));
            check(tomorrow.count(tomorrow.terms(tomorrow.habit("hagua"), date.plusDays(1))) == 2, "Condiciones nuevas mañana");
            ProtoTrackerModel nextMonth = new ProtoTrackerModel(state, LocalDate.parse("2026-11-01"));
            check(nextMonth.period(nextMonth.habit("horden"), nextMonth.today)[0].equals(nextMonth.today), "Cambio de mes a semana sin reutilizar marcas");
            exerciseRemoteViews();
            result.putString("stream", "\nOK: " + assertions + " comprobaciones; 10 escenarios JS/Java, botones, deshacer, notificaciones, temas y texto grande.\n");
        } catch (Throwable e) {
            code = Activity.RESULT_CANCELED;
            result.putString("stream", "\nERROR: " + android.util.Log.getStackTraceString(e));
        } finally {
            SharedPreferences.Editor edit = prefs.edit().clear();
            for (Map.Entry<String, ?> entry : original.entrySet()) {
                Object v = entry.getValue(); String k = entry.getKey();
                if (v instanceof String) edit.putString(k, (String) v);
                else if (v instanceof Long) edit.putLong(k, (Long) v);
                else if (v instanceof Integer) edit.putInt(k, (Integer) v);
                else if (v instanceof Boolean) edit.putBoolean(k, (Boolean) v);
                else if (v instanceof Float) edit.putFloat(k, (Float) v);
            }
            edit.commit();
            ProtoReminders.reschedule(target);
            ProtocoloWidgets.updateAll(target);
        }
        finish(code, result);
    }
    private void check(boolean condition, String label) { assertions++; if (!condition) throw new AssertionError(label); }
    private void subset(Object expected, Object actual, String path) throws Exception {
        if (expected instanceof JSONObject) {
            check(actual instanceof JSONObject, path + " objeto");
            JSONObject e = (JSONObject) expected, a = (JSONObject) actual;
            for (Iterator<String> it = e.keys(); it.hasNext();) { String key = it.next(); subset(e.get(key), a.get(key), path + "." + key); }
        } else if (expected instanceof JSONArray) {
            JSONArray e = (JSONArray) expected, a = (JSONArray) actual;
            check(e.length() == a.length(), path + " longitud");
            for (int i = 0; i < e.length(); i++) subset(e.get(i), a.get(i), path + "[" + i + "]");
        } else check(String.valueOf(expected).equals(String.valueOf(actual)), path + ": " + expected + " != " + actual);
    }
    private JSONObject demo() throws Exception {
        LocalDate t = LocalDate.now();
        JSONObject s = new JSONObject().put("app", "Proto").put("v", 2).put("since", t.minusDays(10).toString())
                .put("cfg", new JSONObject("{theme:{v:'light'},rule:100,freezes:true,notif:{on:true,habits:true,streak:true,streakAt:'23:55'}}"))
                .put("goal", new JSONObject().put("title", "Pequeños pasos").put("start", t.minusDays(10).toString()).put("end", t.plusDays(30).toString()))
                .put("notes", new JSONObject()).put("ach", new JSONObject()).put("history", new JSONArray());
        String[] names = {"Beber agua", "Leer 15 minutos", "Salir a caminar", "Ordenar mi espacio", "Aprender algo nuevo"};
        String[] icons = {"💧", "📖", "🌿", "🏡", "✨"};
        JSONArray habits = new JSONArray();
        for (int i = 0; i < names.length; i++) habits.put(new JSONObject().put("id", "hdemo" + i).put("name", names[i]).put("emoji", icons[i])
                .put("type", i == 2 || i == 3 ? "flex" : "daily").put("period", i == 3 ? "month" : "week").put("target", 3)
                .put("count", i == 0 ? 8 : 1).put("days", new JSONArray("[true,true,true,true,true,true,true]"))
                .put("time", "23:50").put("remind", true).put("created", t.minusDays(10).toString()));
        JSONObject log = new JSONObject();
        for (int i = 1; i <= 10; i++) if (i != 3) log.put(t.minusDays(i).toString(), new JSONObject("{hdemo0:8,hdemo1:1,hdemo2:1,hdemo4:1}"));
        log.put(t.toString(), new JSONObject("{hdemo0:3,hdemo1:1}"));
        return s.put("habits", habits).put("log", log);
    }
    private ProtoTrackerModel saved() throws Exception { return new ProtoTrackerModel(new JSONObject(prefs.getString(ProtocoloWidgets.STATE_KEY, "{}")), LocalDate.now()); }
    private View draw(String name, int width, float font, boolean dark, int page) throws Exception {
        JSONObject state = saved().state;
        if (state.optJSONObject("cfg") != null) state.getJSONObject("cfg").put("theme", new JSONObject().put("v", dark ? "dark" : "light"));
        prefs.edit().putString(ProtocoloWidgets.STATE_KEY, state.toString()).putInt("track-page-42", page).commit();
        Configuration config = new Configuration(target.getResources().getConfiguration()); config.fontScale = font; config.densityDpi = 160;
        Context themed = target.createConfigurationContext(config);
        ProtoTrackerModel model = saved();
        RemoteViews remote = HabitosWidget.render(themed, model, model.snapshot(), 42);
        View[] root = new View[1]; Throwable[] error = new Throwable[1];
        runOnMainSync(() -> { try {
            root[0] = remote.apply(themed, new FrameLayout(themed));
            root[0].measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(410, View.MeasureSpec.EXACTLY));
            root[0].layout(0, 0, width, 410);
            View row = root[0].findViewById(font > 1 ? R.id.track_row_1 : R.id.track_row_2);
            View footer = root[0].findViewById(R.id.track_page);
            android.graphics.Rect a = new android.graphics.Rect(), b = new android.graphics.Rect(); row.getDrawingRect(a); footer.getDrawingRect(b);
            ((android.view.ViewGroup) root[0]).offsetDescendantRectToMyCoords(row, a);
            ((android.view.ViewGroup) root[0]).offsetDescendantRectToMyCoords(footer, b);
            Bitmap bitmap = Bitmap.createBitmap(width, 410, Bitmap.Config.ARGB_8888);
            root[0].draw(new Canvas(bitmap));
            File dir = new File(target.getExternalFilesDir(null), "widget-qa"); dir.mkdirs();
            try (FileOutputStream output = new FileOutputStream(new File(dir, name + ".png"))) { bitmap.compress(Bitmap.CompressFormat.PNG, 100, output); }
            bitmap.recycle();
            check(row.getVisibility() != View.VISIBLE || a.bottom <= b.top, name + ": filas sin solapamiento " + a + " / " + b);
        } catch (Throwable e) { error[0] = e; }});
        if (error[0] != null) throw new AssertionError(error[0]);
        return root[0];
    }
    private void click(View root, int id) {
        runOnMainSync(() -> check(root.findViewById(id).performClick(), "Botón clicable " + id));
        waitForIdleSync();
        android.os.SystemClock.sleep(250);
    }
    private void exerciseRemoteViews() throws Exception {
        prefs.edit().putString(ProtocoloWidgets.STATE_KEY, demo().toString()).putLong("proto-reminders-last", System.currentTimeMillis()).commit();
        View first = draw("mis-habitos-claro", 320, 1f, false, 0);
        check(((TextView) first.findViewById(R.id.track_page)).getText().toString().contains("1 / 2"), "Paginación de cinco hábitos");
        click(first, R.id.track_add_0);
        check(saved().value("hdemo0", LocalDate.now()) == 4, "PendingIntent suma y guarda sin abrir app");
        click(first, R.id.track_add_0);
        check(saved().value("hdemo0", LocalDate.now()) == 4, "PendingIntent repetido no duplica");
        View updated = draw("mis-habitos-suma", 320, 1f, false, 0);
        click(updated, R.id.track_sub_0);
        check(saved().value("hdemo0", LocalDate.now()) == 3, "PendingIntent resta");
        click(updated, R.id.track_sub_1);
        check(saved().value("hdemo1", LocalDate.now()) == 0, "PendingIntent deshace hábito completo");
        check(prefs.getString("proto-reminders", "").contains("|h|hdemo1"), "Deshacer vuelve a programar aviso pendiente");
        View undone = draw("mis-habitos-deshacer", 320, 1f, false, 0);
        click(undone, R.id.track_add_1);
        check(saved().value("hdemo1", LocalDate.now()) == 1, "Volver a completar");
        check(!prefs.getString("proto-reminders", "").contains("|h|hdemo1"), "Completar retira aviso");
        click(undone, R.id.track_add_2);
        check(saved().value("hdemo2", LocalDate.now()) == 1, "Flexible se registra una vez al día");
        click(undone, R.id.track_next);
        check(prefs.getInt("track-page-42", -1) == 1, "Botón siguiente cambia página");
        draw("mis-habitos-mensual", 320, 1f, false, 1);
        draw("mis-habitos-oscuro", 320, 1f, true, 0);
        draw("mis-habitos-grande", 250, 1.3f, false, 0);
        draw("mis-habitos-muy-grande", 320, 2f, true, 0);
        prefs.edit().putString(ProtocoloWidgets.STATE_KEY, "{}").commit();
        draw("mis-habitos-vacio", 320, 1f, false, 0);
    }
}
