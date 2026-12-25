package com.francisco.aod

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Vuelve a encender el servicio al reiniciar el teléfono o al actualizar la app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs(context).enabled) AodService.start(context)
    }
}
