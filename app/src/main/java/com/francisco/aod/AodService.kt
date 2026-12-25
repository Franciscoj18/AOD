package com.francisco.aod

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings

/**
 * Servicio en primer plano que espera a que se apague la pantalla
 * y entonces muestra la pantalla del reloj.
 */
class AodService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> onScreenOff()
                Intent.ACTION_SCREEN_ON -> onScreenOn()
                Intent.ACTION_USER_PRESENT -> {
                    AodState.suppressed = false
                    log("Desbloqueado")
                }
                Intent.ACTION_POWER_CONNECTED -> onPowerConnected()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        startInForeground()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!prefs.enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ---------------------------------------------------------------- lógica

    /** true solo si la pantalla del reloj existe de verdad (corrige un estado viejo). */
    private fun reallyShowing(): Boolean {
        if (!AodState.showing) return false
        val a = AodState.activity?.get()
        if (a == null || a.isFinishing || a.isDestroyed) {
            AodState.showing = false
            AodState.activity = null
            return false
        }
        return true
    }

    private fun onScreenOff() {
        if (reallyShowing()) {
            // Se apagó la pantalla mientras se veía el reloj: el usuario presionó
            // el botón de encendido o se acabó el tiempo. Se queda apagada hasta
            // que se vuelva a encender la pantalla.
            AodState.suppressed = true
            AodState.activity?.get()?.finishQuietly()
            log("Pantalla apagada con el reloj visible: se queda apagada")
            return
        }
        if (AodState.suppressed) {
            log("Pantalla apagada: reloj en pausa hasta encender la pantalla")
            return
        }
        val why = whyNot()
        if (why != null) {
            log("Pantalla apagada: no se muestra ($why)")
            return
        }
        // Una pausa corta para que el sistema termine de bloquear la pantalla.
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ launchClock() }, 350)
    }

    /** Al encender la pantalla (botón, cargador…) se quita la pausa. */
    private fun onScreenOn() {
        if (!reallyShowing() && AodState.suppressed) {
            AodState.suppressed = false
            log("Pantalla encendida: el reloj vuelve a estar listo")
        }
    }

    private fun onPowerConnected() {
        val pm = getSystemService(PowerManager::class.java)
        AodState.suppressed = false
        if (pm.isInteractive || reallyShowing()) return
        // Al conectar el cargador con la pantalla apagada, se muestra el reloj.
        if (whyNot() == null) handler.postDelayed({ launchClock() }, 350)
    }

    /** Motivo por el que no se debe mostrar el reloj, o null si sí se puede. */
    private fun whyNot(): String? {
        if (!prefs.enabled) return "desactivado"
        // No interrumpir llamadas.
        val audio = getSystemService(AudioManager::class.java)
        if (audio.mode == AudioManager.MODE_IN_CALL ||
            audio.mode == AudioManager.MODE_IN_COMMUNICATION ||
            audio.mode == AudioManager.MODE_RINGTONE
        ) return "llamada"
        val (level, charging) = batteryInfo(this)
        if (prefs.onlyCharging && !charging) return "no está cargando"
        if (!charging && level < prefs.minBattery) return "batería baja"
        return null
    }

    private fun launchClock() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isInteractive) {
            log("La pantalla se volvió a encender antes de abrir el reloj")
            return
        }
        if (reallyShowing()) return
        log("Abriendo el reloj")
        val intent = Intent(this, AodActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
        )
        if (Settings.canDrawOverlays(this)) {
            try {
                startActivity(intent)
                return
            } catch (_: Exception) {
                // si el sistema lo bloquea, probamos con la notificación de pantalla completa
            }
        }
        log(if (Settings.canDrawOverlays(this)) "Android bloqueó abrir el reloj; probando plan B"
            else "Falta el permiso «Mostrar sobre otras apps»; probando plan B")
        launchWithFullScreenNotification(intent)
    }

    private fun log(msg: String) = Prefs(this).addLog(msg)

    /** Plan B: notificación de pantalla completa (como las alarmas). */
    private fun launchWithFullScreenNotification(intent: Intent) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            log("Plan B sin permiso de pantalla completa: no se pudo abrir")
            return
        }
        val pi = PendingIntent.getActivity(
            this, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL_LAUNCH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(getString(R.string.app_name))
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(pi, true)
            .setTimeoutAfter(3000)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_LAUNCH, n)
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SERVICE, "Servicio activo", NotificationManager.IMPORTANCE_MIN)
                .apply { setShowBadge(false) }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LAUNCH, "Abrir el reloj", NotificationManager.IMPORTANCE_HIGH)
                .apply { setSound(null, null); enableVibration(false); setShowBadge(false) }
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Siempre Visible está activo")
            .setContentText("El reloj aparece al apagar la pantalla")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_SERVICE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_SERVICE, n)
        }
    }

    companion object {
        private const val CHANNEL_SERVICE = "servicio"
        private const val CHANNEL_LAUNCH = "abrir"
        private const val NOTIF_SERVICE = 1
        private const val NOTIF_LAUNCH = 2

        fun start(context: Context) {
            val i = Intent(context, AodService::class.java)
            try {
                context.startForegroundService(i)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AodService::class.java))
        }

        /** Nivel de batería (0-100) y si está cargando. */
        fun batteryInfo(context: Context): Pair<Int, Boolean> {
            val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val plugged = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            val pct = if (level >= 0 && scale > 0) level * 100 / scale else 100
            return pct to plugged
        }
    }
}
