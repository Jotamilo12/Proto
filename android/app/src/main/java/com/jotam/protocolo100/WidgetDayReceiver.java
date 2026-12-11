package com.jotam.protocolo100;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Actualiza widgets y recordatorios al cambiar fecha, hora o zona y tras reiniciar o actualizar. */
public final class WidgetDayReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        ProtocoloWidgets.updateAll(context);
        ProtoReminders.extendAgenda(context);
        ProtoReminders.reschedule(context);
    }
}
