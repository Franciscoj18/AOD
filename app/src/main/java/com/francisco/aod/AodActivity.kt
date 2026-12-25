package com.francisco.aod

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import java.lang.ref.WeakReference

/**
 * La pantalla del reloj: fondo negro, brillo al mínimo y sin barras.
 * Doble toque o deslizar hacia arriba la cierra y aparece la pantalla de bloqueo.
 */
class AodActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var view: AodView
    private val handler = Handler(Looper.getMainLooper())
    private var proximityLock: PowerManager.WakeLock? = null
    private var sleeping = false
    private var lastCharging: Boolean? = null
    private var finishingQuietly = false

    private val stateListener: () -> Unit = { view.refreshExtras() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_TIME_TICK,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED -> view.onMinute()

                Intent.ACTION_BATTERY_CHANGED -> onBattery(intent)
                Intent.ACTION_USER_PRESENT -> finishQuietly()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        AodState.showing = true
        AodState.activity = WeakReference(this)

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            screenBrightness = (prefs.brightness.coerceIn(1, 30) / 100f)
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        view = AodView(this, prefs)
        setContentView(view)
        hideBars()

        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onDoubleTap(e: MotionEvent): Boolean {
                finishQuietly(); return true
            }
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (vy < -1500) { finishQuietly(); return true }
                return false
            }
        })
        view.setOnTouchListener { _, ev -> gestures.onTouchEvent(ev) }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        val sticky = if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        sticky?.let { onBattery(it) }

        prefs.addLog("Reloj visible")
        AodState.addListener(stateListener)
        startProximity()
        scheduleTimeout()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun onDestroy() {
        AodState.removeListener(stateListener)
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        handler.removeCallbacksAndMessages(null)
        proximityLock?.let { if (it.isHeld) it.release() }
        if (AodState.activity?.get() === this) {
            AodState.showing = false
            AodState.activity = null
        }
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        finishQuietly()
    }

    /** Cierra el reloj sin animación. */
    fun finishQuietly() {
        if (finishingQuietly) return
        finishingQuietly = true
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    // --------------------------------------------------------------- detalles

    private fun hideBars() {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    /** En la bolsa o boca abajo, el sensor de proximidad apaga la pantalla. */
    private fun startProximity() {
        if (!prefs.pocket) return
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
        proximityLock = pm.newWakeLock(
            PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "SiempreVisible:bolsa"
        ).apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L) // máximo 6 horas
        }
    }

    private fun scheduleTimeout() {
        handler.removeCallbacksAndMessages(null)
        val (_, charging) = AodService.batteryInfo(this)
        val minutes = prefs.timeoutMinutes
        if (charging || minutes <= 0) return
        handler.postDelayed({ goToSleep() }, minutes * 60_000L)
    }

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else 100
        view.setBattery(pct, charging)
        if (sleeping) return
        val chargingChanged = lastCharging != null && lastCharging != charging
        lastCharging = charging
        when {
            prefs.onlyCharging && !charging -> goToSleep()
            !charging && pct < prefs.minBattery -> goToSleep()
            chargingChanged -> scheduleTimeout() // al conectar o desconectar, vuelve a contar
        }
    }

    /**
     * Se acabó el tiempo (o se desconectó el cargador): la pantalla se queda en negro
     * y se deja que el sistema la apague sola. Al apagarse, el servicio cierra el reloj.
     */
    private fun goToSleep() {
        if (sleeping) return
        sleeping = true
        handler.removeCallbacksAndMessages(null)
        view.sleep()
        prefs.addLog("Tiempo cumplido o sin carga: la pantalla se apagará sola")
        proximityLock?.let { if (it.isHeld) it.release() }
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = 0.01f }
    }
}
