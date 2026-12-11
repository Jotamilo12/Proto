package com.jotam.protocolo100;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Cálculo local de los widgets. Mismas condiciones por fecha que proto.html. */
final class ProtoTrackerModel {
    static final String REVISION_KEY = "proto-native-log-revision";
    final JSONObject state;
    final LocalDate today;
    private final JSONArray habits;
    private final JSONObject log;
    private final Map<String, List<JSONObject>> stages = new TreeMap<>();
    private final Map<LocalDate, JSONObject> days = new TreeMap<>();

    ProtoTrackerModel(JSONObject state, LocalDate today) {
        this.state = state;
        this.today = today;
        habits = state.optJSONArray("habits") == null ? new JSONArray() : state.optJSONArray("habits");
        log = state.optJSONObject("log") == null ? new JSONObject() : state.optJSONObject("log");
    }

    boolean ready() { return "Proto".equals(state.optString("app")) && date(state.optString("since")) != null; }
    JSONObject habit(String id) {
        for (int i = 0; i < habits.length(); i++) {
            JSONObject h = habits.optJSONObject(i);
            if (h != null && id.equals(h.optString("id"))) return h;
        }
        return null;
    }
    private List<JSONObject> stages(JSONObject h) {
        String id = h.optString("id");
        if (stages.containsKey(id)) return stages.get(id);
        TreeMap<String, JSONObject> sorted = new TreeMap<>();
        sorted.put(h.optString("created"), h);
        JSONArray revisions = h.optJSONArray("revisions");
        if (revisions != null) for (int i = 0; i < revisions.length(); i++) {
            JSONObject r = revisions.optJSONObject(i);
            if (r != null && date(r.optString("from")) != null) sorted.put(r.optString("from"), r);
        }
        List<JSONObject> result = new ArrayList<>(sorted.values());
        stages.put(id, result);
        return result;
    }
    private String from(JSONObject h) { return h.optString("from", h.optString("created")); }
    JSONObject terms(JSONObject h, LocalDate d) {
        JSONObject result = h;
        for (JSONObject r : stages(h)) if (from(r).compareTo(d.toString()) <= 0) result = r;
        return result;
    }
    boolean active(JSONObject h, LocalDate d) {
        LocalDate created = date(h.optString("created")), archived = date(h.optString("archived"));
        return created != null && !d.isBefore(created) && (archived == null || d.isBefore(archived));
    }
    boolean flex(JSONObject terms) { return "flex".equals(terms.optString("type")); }
    int count(JSONObject terms) { return flex(terms) ? 1 : Math.max(1, terms.optInt("count", 1)); }
    boolean scheduled(JSONObject h, LocalDate d) {
        if (!active(h, d)) return false;
        JSONObject t = terms(h, d);
        JSONArray weekdays = t.optJSONArray("days");
        return flex(t) || weekdays == null || weekdays.optBoolean(d.getDayOfWeek().getValue() - 1);
    }
    int value(String id, LocalDate d) {
        JSONObject marks = log.optJSONObject(d.toString());
        return marks == null ? 0 : Math.max(0, marks.optInt(id));
    }
    JSONObject rules(LocalDate d) {
        JSONObject cfg = state.optJSONObject("cfg");
        if (cfg == null) return new JSONObject();
        JSONObject result = cfg;
        String latest = "";
        JSONArray revisions = cfg.optJSONArray("revisions");
        if (revisions != null) for (int i = 0; i < revisions.length(); i++) {
            JSONObject r = revisions.optJSONObject(i);
            if (r != null && r.optString("from").compareTo(d.toString()) <= 0 && r.optString("from").compareTo(latest) >= 0) {
                result = r;
                latest = r.optString("from");
            }
        }
        return result;
    }
    JSONObject day(LocalDate d) throws JSONException {
        if (days.containsKey(d)) return days.get(d);
        int total = 0, done = 0, flexible = 0;
        double partial = 0;
        JSONArray tasks = new JSONArray();
        for (int i = 0; i < habits.length(); i++) {
            JSONObject h = habits.optJSONObject(i);
            if (h == null || !scheduled(h, d)) continue;
            JSONObject t = terms(h, d);
            int value = value(h.optString("id"), d), count = count(t);
            if (flex(t)) { if (value > 0) flexible++; continue; }
            total++;
            if (value >= count) done++;
            partial += Math.min(value, count) / (double) count;
            tasks.put(new JSONObject().put("id", h.optString("id")).put("title", title(h)).put("done", value >= count).put("count", count));
        }
        int rule = rules(d).optInt("rule", 100);
        JSONObject result = new JSONObject().put("date", d.toString()).put("total", total).put("done", done)
                .put("percent", total == 0 ? (flexible > 0 ? 100 : 0) : Math.round(partial / total * 100))
                .put("rule", rule).put("secured", total == 0 ? flexible > 0 : partial / total * 100 >= rule - 1e-9)
                .put("neutral", total == 0 && flexible == 0).put("tasks", tasks);
        days.put(d, result);
        return result;
    }
    LocalDate[] period(JSONObject h, LocalDate d) {
        JSONObject t = terms(h, d);
        boolean month = "month".equals(t.optString("period"));
        LocalDate a = month ? d.withDayOfMonth(1) : d.minusDays(d.getDayOfWeek().getValue() - 1);
        LocalDate b = month ? a.plusMonths(1).minusDays(1) : a.plusDays(6);
        LocalDate tranche = date(h.optString("created"));
        JSONObject previous = null;
        for (JSONObject r : stages(h)) {
            LocalDate start = date(from(r));
            if (start == null) continue;
            if (start.isAfter(d)) { if (!start.isAfter(b)) b = start.minusDays(1); break; }
            if (previous != null && (!r.optString("type").equals(previous.optString("type")) || !r.optString("period").equals(previous.optString("period")))) tranche = start;
            previous = r;
        }
        if (tranche != null && tranche.isAfter(a)) a = tranche;
        LocalDate archived = date(h.optString("archived"));
        if (archived != null && archived.isAfter(d) && !archived.isAfter(b)) b = archived.minusDays(1);
        return new LocalDate[]{a, b};
    }
    int periodDone(JSONObject h, LocalDate d) {
        LocalDate[] range = period(h, d);
        int n = 0;
        for (LocalDate date = range[0]; !date.isAfter(range[1]); date = date.plusDays(1)) if (value(h.optString("id"), date) > 0) n++;
        return n;
    }
    List<JSONObject> visible() {
        List<JSONObject> result = new ArrayList<>();
        for (int i = 0; i < habits.length(); i++) {
            JSONObject h = habits.optJSONObject(i);
            if (h != null && scheduled(h, today)) result.add(h);
        }
        return result;
    }
    /** Compare-and-set: una pulsación repetida o una vista de ayer no duplica marcas. */
    boolean change(String id, LocalDate d, int expected, int delta) throws JSONException {
        JSONObject h = habit(id);
        if (!ready() || !today.equals(d) || d.toString().compareTo(state.optString("since")) < 0 || h == null || !scheduled(h, d) || Math.abs(delta) != 1 || value(id, d) != expected) return false;
        int next = Math.max(0, Math.min(count(terms(h, d)), expected + delta));
        if (next == expected) return false;
        JSONObject marks = log.optJSONObject(d.toString());
        if (marks == null) { marks = new JSONObject(); log.put(d.toString(), marks); }
        if (next == 0) { marks.remove(id); if (marks.length() == 0) log.remove(d.toString()); }
        else marks.put(id, next);
        state.put("log", log);
        days.clear();
        return true;
    }
    JSONObject snapshot() throws JSONException {
        if (!ready()) return new JSONObject();
        int cur = 0, best = 0, freezes = 0;
        JSONObject statuses = new JSONObject();
        for (LocalDate d = date(state.optString("since")); !d.isAfter(today); d = d.plusDays(1)) {
            JSONObject stat = day(d);
            String status;
            if (stat.optBoolean("secured")) {
                cur++; best = Math.max(best, cur); status = "ok";
                if (rules(d).optBoolean("freezes", true) && cur % 7 == 0 && freezes < 2) freezes++;
            } else if (d.equals(today)) status = "pend";
            else if (stat.optBoolean("neutral")) status = "neu";
            else if (rules(d).optBoolean("freezes", true) && freezes > 0 && cur > 0) { freezes--; status = "frz"; }
            else { cur = 0; status = "miss"; }
            statuses.put(d.toString(), status);
        }
        JSONArray week = new JSONArray(), future = new JSONArray(), flexible = new JSONArray();
        LocalDate monday = today.minusDays(today.getDayOfWeek().getValue() - 1);
        for (int i = 0; i < 7; i++) {
            LocalDate d = monday.plusDays(i);
            week.put(new JSONObject().put("date", d.toString()).put("status", statuses.optString(d.toString(), "future")));
        }
        for (int i = -1; i <= 7; i++) future.put(day(today.plusDays(i)));
        for (JSONObject h : visible()) {
            JSONObject t = terms(h, today);
            if (!flex(t)) continue;
            LocalDate[] range = period(h, today);
            flexible.put(new JSONObject().put("id", h.optString("id")).put("name", title(h)).put("done", periodDone(h, today))
                    .put("target", t.optInt("target", 1)).put("period", t.optString("period", "week"))
                    .put("start", range[0].toString()).put("end", range[1].toString()).put("today", value(h.optString("id"), today) > 0));
        }
        JSONObject goal = state.optJSONObject("goal"), goalSummary = null;
        if (goal != null) {
            LocalDate start = date(goal.optString("start")), end = date(goal.optString("end"));
            if (start != null && end != null) {
                int n = 0; double sum = 0;
                for (LocalDate d = start; !d.isAfter(end) && !d.isAfter(today); d = d.plusDays(1)) {
                    if (d.toString().compareTo(state.optString("since")) < 0) continue;
                    JSONObject st = day(d);
                    if (st.optBoolean("neutral") || (d.equals(today) && !st.optBoolean("secured"))) continue;
                    n++; sum += st.optInt("percent");
                }
                goalSummary = new JSONObject().put("title", goal.optString("title")).put("start", start.toString()).put("end", end.toString())
                        .put("totalDays", Math.max(1, ChronoUnit.DAYS.between(start, end) + 1)).put("percent", n == 0 ? 0 : Math.round(sum / n));
            }
        }
        return new JSONObject().put("v", 2).put("date", today.toString()).put("days", future).put("week", week).put("goal", goalSummary)
                .put("flex", flexible).put("rule", rules(today).optInt("rule", 100))
                .put("racha", new JSONObject().put("current", cur).put("best", best).put("freezes", rules(today).optBoolean("freezes", true) ? freezes : 0)
                        .put("todayDone", "ok".equals(statuses.optString(today.toString()))).put("date", today.toString()));
    }
    static String title(JSONObject h) { return (h.optString("emoji") + " " + h.optString("name")).trim(); }
    static LocalDate date(String s) { try { return LocalDate.parse(s); } catch (Exception invalid) { return null; } }
}
