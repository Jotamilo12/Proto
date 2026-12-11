package com.jotam.protocolo100;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Recibe la alarma de los recordatorios y el botón «Hecho ✓» de las notificaciones. */
public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (action == null) return;
        String base = context.getPackageName();
        if (action.equals(base + ProtoReminders.ACTION_ALARM)) {
            ProtoReminders.deliver(context);
        } else if (action.startsWith(base + ProtoReminders.ACTION_DONE)) {
            String item = intent.getStringExtra(ProtoReminders.EXTRA_ITEM);
            String habit = intent.getStringExtra(ProtoReminders.EXTRA_HABIT);
            String date = intent.getStringExtra(ProtoReminders.EXTRA_DATE);
            if (item != null && habit != null && date != null) ProtoReminders.markDone(context, item, habit, date);
        }
    }
}
