package com.jotam.protocolo100;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Recordatorios locales de Proto. La interfaz calcula la agenda de los próximos
 * días (qué avisar y cuándo) y la guarda aquí; Android solo programa la siguiente
 * alarma, muestra las notificaciones que tocan y vuelve a programar.
 * Todo ocurre en el teléfono: no hay servidor ni Internet.
 */
final class ProtoReminders {
    static final String ACTION_ALARM = ".PROTO_RECORDATORIO";
    static final String ACTION_DONE = ".PROTO_HECHO";
    static final String EXTRA_ITEM = "proto-item";
    static final String EXTRA_HABIT = "proto-habit";
    static final String EXTRA_DATE = "proto-date";
    private static final String KEY_LIST = "proto-reminders";
    private static final String KEY_LAST = "proto-reminders-last";
    private static final String KEY_POSTED = "proto-reminders-posted";
    private static final long LATE_LIMIT = 2 * 60 * 60 * 1000L; // no mostrar avisos de hace más de 2 h
    private static final int MAX_ITEMS = 300;

    private ProtoReminders() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(ProtocoloWidgets.PREFS, Context.MODE_PRIVATE);
    }

    /** Guarda la agenda enviada por la interfaz, retira avisos ya resueltos y reprograma. */
    static boolean save(Context context, String json) {
        try {
            JSONArray items = new JSONArray(json);
            if (items.length() > MAX_ITEMS) return false;
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                if (item.optString("id").isEmpty() || time(item.optString("at")) == Long.MIN_VALUE) return false;
            }
            SharedPreferences store = prefs(context);
            SharedPreferences.Editor edit = store.edit().putString(KEY_LIST, items.toString());
            if (store.getLong(KEY_LAST, 0) == 0) edit.putLong(KEY_LAST, System.currentTimeMillis());
            if (!edit.commit()) return false;
            dismissResolved(context, items);
            reschedule(context);
            return true;
        } catch (Exception invalid) { return false; }
    }

    static void createChannels(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel habits = new NotificationChannel("habitos", "Recordatorios de hábitos", NotificationManager.IMPORTANCE_DEFAULT);
        habits.setDescription("A la hora que elegiste para cada hábito, si aún no lo marcaste.");
        NotificationChannel streak = new NotificationChannel("racha", "Racha en riesgo", NotificationManager.IMPORTANCE_HIGH);
        streak.setDescription("Si se acerca el final del día y tu racha no está asegurada.");
        NotificationChannel summary = new NotificationChannel("resumen", "Resumen de la mañana", NotificationManager.IMPORTANCE_LOW);
        summary.setDescription("Tus hábitos del día y tu racha.");
        manager.createNotificationChannel(habits);
        manager.createNotificationChannel(streak);
        manager.createNotificationChannel(summary);
    }

    static boolean allowed(Context context) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        return manager != null && manager.areNotificationsEnabled();
    }

    /** Programa una sola alarma: la del próximo aviso pendiente. */
    static void reschedule(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        PendingIntent alarm = PendingIntent.getBroadcast(context, 200,
                new Intent(context, ReminderReceiver.class).setAction(context.getPackageName() + ACTION_ALARM),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long last = prefs(context).getLong(KEY_LAST, System.currentTimeMillis());
        long next = Long.MAX_VALUE;
        JSONArray items = list(context);
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            long at = item == null ? Long.MIN_VALUE : time(item.optString("at"));
            if (at > last && at < next) next = at;
        }
        if (next == Long.MAX_VALUE) { alarms.cancel(alarm); return; }
        long now = System.currentTimeMillis();
        // Alarma aproximada que funciona en reposo y sin permiso de alarmas exactas;
        // Android puede retrasarla unos minutos para ahorrar batería.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Math.max(next, now + 1000), alarm);
    }

    /** Muestra los avisos vencidos desde la última vez y programa el siguiente. */
    static void deliver(Context context) {
        SharedPreferences store = prefs(context);
        long now = System.currentTimeMillis();
        long last = store.getLong(KEY_LAST, now);
        JSONArray items = list(context);
        if (allowed(context)) {
            createChannels(context);
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                long at = time(item.optString("at"));
                if (at > last && at <= now + 30000 && at >= now - LATE_LIMIT) post(context, item, at);
            }
        }
        store.edit().putLong(KEY_LAST, now + 30000).commit();
        extendAgenda(context);
        reschedule(context);
    }

    static void post(Context context, JSONObject item, long when) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !allowed(context)) return;
        createChannels(context);
        String id = item.optString("id");
        int notificationId = id.hashCode();
        String kind = item.optString("kind");
        String channel = "racha".equals(kind) ? "racha" : "resumen".equals(kind) ? "resumen" : "habitos";
        Intent open = new Intent(context, MainActivity.class)
                .setAction(context.getPackageName() + ".notificacion." + notificationId)
                .putExtra(ProtocoloWidgets.EXTRA_VIEW, "hoy")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        String text = item.optString("text");
        Notification.Builder builder = new Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(0xff0e9c8a)
                .setContentTitle(item.optString("title", "Proto"))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setWhen(when)
                .setShowWhen(true)
                .setAutoCancel(true)
                .setCategory("racha".equals(kind) ? Notification.CATEGORY_REMINDER : Notification.CATEGORY_RECOMMENDATION)
                .setContentIntent(PendingIntent.getActivity(context, notificationId, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        String habit = item.optString("habit");
        if (item.optBoolean("done") && !habit.isEmpty()) {
            Intent done = new Intent(context, ReminderReceiver.class)
                    .setAction(context.getPackageName() + ACTION_DONE + "." + notificationId)
                    .putExtra(EXTRA_ITEM, id).putExtra(EXTRA_HABIT, habit).putExtra(EXTRA_DATE, item.optString("date"));
            PendingIntent doneIntent = PendingIntent.getBroadcast(context, notificationId, done,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder(null, "Hecho ✓", doneIntent).build());
        }
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        manager.notify(notificationId, builder.build());
        rememberPosted(context, id);
    }

    /** Notificación de ejemplo para el botón «Enviar una notificación de prueba». */
    static void test(Context context) {
        try {
            JSONObject item = new JSONObject();
            item.put("id", "prueba");
            item.put("kind", "habito");
            item.put("title", "🔔 Así se verán tus recordatorios");
            item.put("text", "Proto te avisará a la hora de tus hábitos y si tu racha está en riesgo.");
            post(context, item, System.currentTimeMillis());
        } catch (Exception ignored) { }
    }

    /**
     * Botón «Hecho ✓»: marca el hábito en el estado guardado, actualiza el resumen
     * de los widgets (incluida la racha si el día queda asegurado) y retira los
     * avisos de ese hábito. La interfaz recalcula todo al volver a abrirse.
     */
    static void markDone(Context context, String itemId, String habitId, String date) {
        synchronized (ProtoTrackerModel.class) { markDoneLocked(context, itemId, habitId, date); }
    }
    private static void markDoneLocked(Context context, String itemId, String habitId, String date) {
        SharedPreferences store = prefs(context);
        try {
            JSONObject state = new JSONObject(store.getString(ProtocoloWidgets.STATE_KEY, "{}"));
            JSONArray habits = state.getJSONArray("habits");
            JSONObject habit = null;
            for (int i = 0; i < habits.length(); i++) {
                JSONObject h = habits.optJSONObject(i);
                if (h != null && habitId.equals(h.optString("id"))) habit = h;
            }
            if (habit == null || LocalDate.parse(date).isAfter(LocalDate.now())) return;
            if (date.compareTo(habit.optString("created")) < 0) return;
            String archived = habit.optString("archived", "");
            if (!archived.isEmpty() && !"null".equals(archived) && date.compareTo(archived) >= 0) return;
            JSONObject terms = habit;
            String effective = habit.optString("created");
            JSONArray revisions = habit.optJSONArray("revisions");
            if (revisions != null) for (int i = 0; i < revisions.length(); i++) {
                JSONObject revision = revisions.optJSONObject(i);
                if (revision == null) continue;
                String from = revision.optString("from");
                if (from.compareTo(date) <= 0 && from.compareTo(effective) >= 0) {
                    terms = revision;
                    effective = from;
                }
            }
            boolean flex = "flex".equals(terms.optString("type"));
            JSONArray scheduledDays = terms.optJSONArray("days");
            if (!flex && scheduledDays != null && !scheduledDays.optBoolean(LocalDate.parse(date).getDayOfWeek().getValue() - 1)) return;
            int amount = flex ? 1 : Math.max(1, terms.optInt("count", 1));
            JSONObject log = state.getJSONObject("log");
            JSONObject day = log.optJSONObject(date);
            if (day == null) { day = new JSONObject(); log.put(date, day); }
            boolean already = day.optInt(habitId) >= amount;
            day.put(habitId, amount);
            if (!store.edit().putString(ProtocoloWidgets.STATE_KEY, state.toString())
                    .putLong(ProtoTrackerModel.REVISION_KEY, store.getLong(ProtoTrackerModel.REVISION_KEY, 0) + 1).commit()) return;
            if (!already) updateSnapshot(context, state, habitId, date, flex);
            // Retirar los avisos pendientes de este hábito para esa fecha.
            JSONArray items = list(context), kept = new JSONArray();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                boolean sameHabit = habitId.equals(item.optString("habit")) && date.equals(item.optString("date"));
                if (!sameHabit) kept.put(item);
            }
            store.edit().putString(KEY_LIST, kept.toString()).commit();
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) manager.cancel(itemId.hashCode());
            // Recalcular hoy con el estado guardado: si el día quedó asegurado se
            // retira la alerta de racha aunque la app no se haya abierto hoy.
            if (date.equals(LocalDate.now().toString())) refreshToday(context, new ProtoTrackerModel(state, LocalDate.now()));
            else { dismissResolved(context, kept); reschedule(context); }
            ProtocoloWidgets.updateAll(context);
            MainActivity.reloadIfOpen();
        } catch (Exception ignored) { }
    }

    private static void updateSnapshot(Context context, JSONObject state, String habitId, String date, boolean flex) throws Exception {
        SharedPreferences store = prefs(context);
        JSONObject snapshot = new JSONObject(store.getString(ProtocoloWidgets.SNAPSHOT_KEY, "{}"));
        if (snapshot.optInt("v") != 2) return;
        boolean secured = false;
        JSONArray days = snapshot.optJSONArray("days");
        if (days != null) for (int i = 0; i < days.length(); i++) {
            JSONObject day = days.optJSONObject(i);
            if (day == null || !date.equals(day.optString("date"))) continue;
            int total = Math.max(0, day.optInt("total"));
            JSONArray tasks = day.optJSONArray("tasks");
            JSONObject marks = state.getJSONObject("log").optJSONObject(date);
            int completed = 0;
            double partial = 0;
            if (tasks != null) for (int t = 0; t < tasks.length(); t++) {
                JSONObject task = tasks.optJSONObject(t);
                if (task == null) continue;
                int count = Math.max(1, task.optInt("count", 1));
                int value = marks == null ? 0 : marks.optInt(task.optString("id"));
                boolean done = value >= count;
                task.put("done", done);
                if (done) completed++;
                partial += Math.min(value, count) / (double) count;
            }
            day.put("done", completed);
            day.put("percent", total > 0 ? Math.round(partial / total * 100) : flex ? 100 : 0);
            int rule = day.optInt("rule", snapshot.optInt("rule", 100));
            secured = total > 0 ? day.optInt("percent") >= rule : flex;
        }
        if (flex) {
            JSONArray items = snapshot.optJSONArray("flex");
            if (items != null) for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item != null && habitId.equals(item.optString("id")) && !item.optBoolean("today")
                        && date.compareTo(item.optString("start")) >= 0 && date.compareTo(item.optString("end")) <= 0) {
                    item.put("done", item.optInt("done") + 1);
                    item.put("today", true);
                }
            }
        }
        JSONObject streak = snapshot.optJSONObject("racha");
        if (secured && streak != null && date.equals(LocalDate.now().toString())
                && date.equals(streak.optString("date")) && !streak.optBoolean("todayDone")) {
            streak.put("todayDone", true);
            streak.put("current", streak.optInt("current") + 1);
            streak.put("best", Math.max(streak.optInt("best"), streak.optInt("current")));
            // El día quedó asegurado: la alerta de racha de hoy ya no hace falta.
            JSONArray list = list(context), kept = new JSONArray();
            for (int i = 0; i < list.length(); i++) {
                JSONObject item = list.optJSONObject(i);
                if (item != null && !(date + "|r").equals(item.optString("id"))) kept.put(item);
            }
            store.edit().putString(KEY_LIST, kept.toString()).commit();
        }
        store.edit().putString(ProtocoloWidgets.SNAPSHOT_KEY, snapshot.toString()).commit();
    }

    /** Retira notificaciones ya mostradas cuyo aviso dejó de estar en la agenda (hábito marcado). */
    private static void dismissResolved(Context context, JSONArray items) {
        SharedPreferences store = prefs(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        try {
            JSONArray posted = new JSONArray(store.getString(KEY_POSTED, "[]")), kept = new JSONArray();
            java.util.HashSet<String> current = new java.util.HashSet<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item != null) current.add(item.optString("id"));
            }
            for (int i = 0; i < posted.length(); i++) {
                String id = posted.optString(i);
                if (current.contains(id)) kept.put(id);
                else if (manager != null && !"prueba".equals(id)) manager.cancel(id.hashCode());
            }
            store.edit().putString(KEY_POSTED, kept.toString()).commit();
        } catch (Exception ignored) { }
    }

    private static void rememberPosted(Context context, String id) {
        SharedPreferences store = prefs(context);
        try {
            JSONArray posted = new JSONArray(store.getString(KEY_POSTED, "[]"));
            for (int i = 0; i < posted.length(); i++) if (id.equals(posted.optString(i))) return;
            posted.put(id);
            while (posted.length() > 100) posted.remove(0);
            store.edit().putString(KEY_POSTED, posted.toString()).commit();
        } catch (Exception ignored) { }
    }

    private static JSONArray list(Context context) {
        try { return new JSONArray(prefs(context).getString(KEY_LIST, "[]")); }
        catch (Exception invalid) { return new JSONArray(); }
    }

    /** Reconstruye los avisos de hoy tras sumar o deshacer desde el widget. */
    static void refreshToday(Context context, ProtoTrackerModel model) throws Exception {
        String date = model.today.toString();
        JSONArray items = list(context), kept = new JSONArray();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null && (!date.equals(item.optString("date")) || "resumen".equals(item.optString("kind")))) kept.put(item);
        }
        addDay(model, kept, false);
        save(context, kept.toString());
    }

    /**
     * La interfaz deja agenda para 7 días. Si la app no se abre (solo widgets y
     * «Hecho ✓»), la agenda se agotaba y dejaban de llegar avisos. Aquí se
     * completan, con el estado guardado, los días de la próxima semana que no
     * tengan ningún aviso calculado.
     */
    static void extendAgenda(Context context) {
        synchronized (ProtoTrackerModel.class) {
            try {
                JSONObject state = new JSONObject(prefs(context).getString(ProtocoloWidgets.STATE_KEY, "{}"));
                LocalDate today = LocalDate.now();
                ProtoTrackerModel base = new ProtoTrackerModel(state, today);
                if (!base.ready()) return;
                LocalDate since = ProtoTrackerModel.date(state.optString("since"));
                JSONObject goal = state.optJSONObject("goal");
                LocalDate goalEnd = goal == null ? null : ProtoTrackerModel.date(goal.optString("end"));
                JSONArray items = list(context);
                java.util.HashSet<String> covered = new java.util.HashSet<>();
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.optJSONObject(i);
                    if (item != null) covered.add(item.optString("date"));
                }
                boolean added = false;
                for (int i = 0; i < 7; i++) {
                    LocalDate d = today.plusDays(i);
                    if (covered.contains(d.toString()) || (since != null && d.isBefore(since))
                            || (goalEnd != null && d.isAfter(goalEnd) && i > 0)) continue;
                    int before = items.length();
                    addDay(new ProtoTrackerModel(state, d), items, true);
                    added |= items.length() > before;
                }
                if (added) save(context, items.toString());
            } catch (Exception ignored) { }
        }
    }

    /** Añade a [out] los avisos del día [model.today] que siguen pendientes. */
    private static void addDay(ProtoTrackerModel model, JSONArray out, boolean withSummary) throws Exception {
        String date = model.today.toString();
        JSONObject cfg = model.state.optJSONObject("cfg"), n = cfg == null ? null : cfg.optJSONObject("notif");
        if (n == null || !n.optBoolean("on")) return;
        JSONObject day = model.day(model.today);
        if (withSummary && n.optBoolean("morning") && day.optInt("total") > 0) {
            out.put(new JSONObject().put("id", date + "|m").put("date", date).put("at", date + "T" + n.optString("morningAt", "08:00"))
                    .put("kind", "resumen").put("title", "☀️ Buenos días")
                    .put("text", "Hoy tienes " + day.optInt("total") + (day.optInt("total") == 1 ? " hábito." : " hábitos.")));
        }
        for (JSONObject h : model.visible()) {
            JSONObject t = model.terms(h, model.today);
            boolean flex = model.flex(t);
            if (model.value(h.optString("id"), model.today) >= model.count(t)) continue;
            int done = flex ? model.periodDone(h, model.today) : model.value(h.optString("id"), model.today);
            int target = flex ? t.optInt("target", 1) : model.count(t);
            if (done >= target) continue;
            String text = "Llevas " + done + " de " + target + (flex ? ("month".equals(t.optString("period")) ? " este mes." : " esta semana.") : " hoy.");
            if (n.optBoolean("habits") && h.optBoolean("remind", true) && !h.optString("time").isEmpty())
                out.put(reminder(date, h, "h", h.optString("time"), text, target == 1 || flex));
            if (flex && n.optBoolean("streak")) {
                long left = java.time.temporal.ChronoUnit.DAYS.between(model.today, model.period(h, model.today)[1]) + 1;
                if (left <= target - done) out.put(reminder(date, h, "f", n.optString("streakAt", "20:00"), text + " Quedan " + left + " días en este periodo.", true));
            }
        }
        if (n.optBoolean("streak") && day.optInt("total") > 0 && !day.optBoolean("secured"))
            out.put(new JSONObject().put("id", date + "|r").put("date", date).put("at", date + "T" + n.optString("streakAt", "20:00"))
                    .put("kind", "racha").put("title", "🔥 Aún puedes asegurar tu día")
                    .put("text", "Llevas " + day.optInt("percent") + "%. Tu objetivo de hoy es " + day.optInt("rule") + "%."));
    }
    private static JSONObject reminder(String date, JSONObject h, String kind, String time, String text, boolean done) throws Exception {
        return new JSONObject().put("id", date + "|" + kind + "|" + h.optString("id")).put("date", date).put("at", date + "T" + time)
                .put("habit", h.optString("id")).put("kind", "habito").put("title", ProtoTrackerModel.title(h)).put("text", text).put("done", done);
    }

    /** "AAAA-MM-DDTHH:MM" en la zona horaria actual del teléfono. */
    private static long time(String value) {
        try { return LocalDateTime.parse(value).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); }
        catch (Exception invalid) { return Long.MIN_VALUE; }
    }
}
