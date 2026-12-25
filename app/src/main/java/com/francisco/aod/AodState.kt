package com.francisco.aod

import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import java.lang.ref.WeakReference

/** Estado compartido entre el servicio, la pantalla del reloj y el lector de notificaciones. */
object AodState {
    private val main = Handler(Looper.getMainLooper())

    /** true desde que se crea la pantalla del reloj hasta que se destruye. */
    @Volatile
    var showing = false

    /**
     * true cuando el usuario apagó la pantalla con el botón mientras se veía el reloj.
     * Entonces no se vuelve a mostrar hasta que desbloquee el teléfono.
     */
    @Volatile
    var suppressed = false

    var activity: WeakReference<AodActivity>? = null

    /** Íconos de las apps con notificaciones pendientes (ya listos para dibujar). */
    @Volatile
    var icons: List<Drawable> = emptyList()

    /** Canción que suena ahora, o null. */
    @Volatile
    var nowPlaying: String? = null

    private val listeners = mutableSetOf<() -> Unit>()

    fun addListener(l: () -> Unit) = synchronized(listeners) { listeners.add(l) }
    fun removeListener(l: () -> Unit) = synchronized(listeners) { listeners.remove(l) }

    fun changed() {
        val copy = synchronized(listeners) { listeners.toList() }
        main.post { copy.forEach { it() } }
    }
}
