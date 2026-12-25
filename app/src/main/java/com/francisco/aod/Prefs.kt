package com.francisco.aod

import android.content.Context
import android.content.SharedPreferences

/** Ajustes de la app, guardados en el teléfono. */
class Prefs(context: Context) {
    private val appContext: Context = context.applicationContext
    private val sp: SharedPreferences =
        appContext.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** Interruptor general. */
    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    /** true = solo mientras el teléfono está cargando. */
    var onlyCharging: Boolean
        get() = sp.getBoolean("onlyCharging", false)
        set(v) = sp.edit().putBoolean("onlyCharging", v).apply()

    /** Minutos que se queda el reloj con batería (0 = sin límite). Cargando no hay límite. */
    var timeoutMinutes: Int
        get() = sp.getInt("timeoutMinutes", 10)
        set(v) = sp.edit().putInt("timeoutMinutes", v).apply()

    /** Por debajo de este porcentaje (sin cargar) no se muestra. */
    var minBattery: Int
        get() = sp.getInt("minBattery", 20)
        set(v) = sp.edit().putInt("minBattery", v).apply()

    /** Brillo de la pantalla del reloj, de 1 a 30 (%). */
    var brightness: Int
        get() = sp.getInt("brightness", 3)
        set(v) = sp.edit().putInt("brightness", v).apply()

    /** Apagar la pantalla cuando el sensor de proximidad está tapado (bolsa, boca abajo). */
    var pocket: Boolean
        get() = sp.getBoolean("pocket", true)
        set(v) = sp.edit().putBoolean("pocket", v).apply()

    var showNotifications: Boolean
        get() = sp.getBoolean("showNotifications", true)
        set(v) = sp.edit().putBoolean("showNotifications", v).apply()

    var showMusic: Boolean
        get() = sp.getBoolean("showMusic", true)
        set(v) = sp.edit().putBoolean("showMusic", v).apply()

    var showBattery: Boolean
        get() = sp.getBoolean("showBattery", true)
        set(v) = sp.edit().putBoolean("showBattery", v).apply()

    /** Si nunca se ha cambiado, sigue el formato de hora del sistema. */
    var use24h: Boolean
        get() = if (sp.contains("use24h")) sp.getBoolean("use24h", false)
                else android.text.format.DateFormat.is24HourFormat(appContext)
        set(v) = sp.edit().putBoolean("use24h", v).apply()

    /** Mover un poco el reloj cada minuto (cuida la pantalla). */
    var shift: Boolean
        get() = sp.getBoolean("shift", true)
        set(v) = sp.edit().putBoolean("shift", v).apply()

    /** Mostrar la imagen o GIF elegido arriba del reloj. */
    var showImage: Boolean
        get() = sp.getBoolean("showImage", false)
        set(v) = sp.edit().putBoolean("showImage", v).apply()

    /** Tamaño de la imagen: 0 = pequeña, 1 = mediana, 2 = grande. */
    var imageSize: Int
        get() = sp.getInt("imageSize", 1)
        set(v) = sp.edit().putInt("imageSize", v).apply()

    /** Animar los GIF (si es false, se muestra el primer cuadro). */
    var animate: Boolean
        get() = sp.getBoolean("animate", true)
        set(v) = sp.edit().putBoolean("animate", v).apply()

    /** Últimos eventos, para saber por qué no apareció el reloj. */
    val log: String
        get() = sp.getString("log", "") ?: ""

    fun addLog(msg: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        val lines = (listOf("$time  $msg") + log.lines().filter { it.isNotBlank() }).take(12)
        sp.edit().putString("log", lines.joinToString("\n")).apply()
    }

    companion object {
        /** Opciones del límite de tiempo, en minutos. 0 = sin límite. */
        val TIMEOUTS = intArrayOf(1, 2, 5, 10, 15, 30, 60, 0)
    }
}
