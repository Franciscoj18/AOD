package com.francisco.aod

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Dibuja el contenido del Always On Display: imagen o GIF (opcional), hora, fecha,
 * íconos de notificaciones, canción y batería. Todo en gris claro sobre negro.
 */
@SuppressLint("ViewConstructor")
class AodView(context: Context, private val prefs: Prefs) : View(context) {

    private val dp = resources.displayMetrics.density
    private val locale = Locale("es", "MX")

    private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFEDEDED.toInt()
        typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val datePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFBDBDBD.toInt()
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val smallPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9E9E9E.toInt()
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }

    private var battery = 100
    private var charging = false
    private var asleep = false
    private var offsetX = 0f
    private var offsetY = 0f

    private var image: Drawable? = null

    init {
        setBackgroundColor(0xFF000000.toInt())
        loadImage()
    }

    // ------------------------------------------------------------ desde afuera

    fun onMinute() {
        if (prefs.shift) {
            offsetX = Random.nextInt(-14, 15) * dp
            offsetY = Random.nextInt(-28, 29) * dp
        }
        invalidate()
    }

    fun refreshExtras() = invalidate()

    fun setBattery(pct: Int, isCharging: Boolean) {
        battery = pct
        charging = isCharging
        invalidate()
    }

    /** Deja la pantalla en negro y detiene el GIF. */
    fun sleep() {
        asleep = true
        (image as? AnimatedImageDrawable)?.stop()
        invalidate()
    }

    // ------------------------------------------------------------------ imagen

    private fun loadImage() {
        if (!prefs.showImage) return
        val maxPx = (resources.displayMetrics.widthPixels * imageFraction()).toInt()
        image = ImageStore.load(context, maxPx, prefs.animate)?.also {
            it.callback = this
        }
    }

    private fun imageFraction() = when (prefs.imageSize) {
        0 -> 0.32f
        2 -> 0.75f
        else -> 0.52f
    }

    override fun verifyDrawable(who: Drawable) = who === image || super.verifyDrawable(who)

    override fun onDetachedFromWindow() {
        (image as? AnimatedImageDrawable)?.stop()
        image?.callback = null
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------------- dibujo

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (asleep) return

        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f + offsetX

        timePaint.textSize = w * 0.25f
        datePaint.textSize = 17f * dp
        smallPaint.textSize = 14f * dp

        val now = Date()
        val time = SimpleDateFormat(if (prefs.use24h) "H:mm" else "h:mm", locale).format(now)
        val date = SimpleDateFormat("EEE d 'de' MMM", locale).format(now)
            .replace(".", "")
            .replaceFirstChar { it.titlecase(locale) }

        // Medidas de cada bloque para centrar todo el conjunto.
        val img = image
        val imgW: Float
        val imgH: Float
        if (img != null) {
            val maxW = w * imageFraction()
            val iw = img.intrinsicWidth.coerceAtLeast(1).toFloat()
            val ih = img.intrinsicHeight.coerceAtLeast(1).toFloat()
            val s = minOf(maxW / iw, (h * 0.35f) / ih)
            imgW = iw * s
            imgH = ih * s
        } else {
            imgW = 0f; imgH = 0f
        }
        val gap = 18f * dp
        val tfm = timePaint.fontMetrics
        val timeH = tfm.descent - tfm.ascent
        val dfm = datePaint.fontMetrics
        val dateH = dfm.descent - dfm.ascent

        val icons = if (prefs.showNotifications) AodState.icons else emptyList()
        val iconSize = 20f * dp
        val music = if (prefs.showMusic) AodState.nowPlaying else null

        var total = timeH + 4f * dp + dateH
        if (img != null) total += imgH + gap
        if (icons.isNotEmpty()) total += gap + iconSize
        if (music != null) total += gap + 18f * dp

        var y = (h * 0.42f - total / 2f).coerceAtLeast(48f * dp) + offsetY

        // Imagen o GIF
        if (img != null) {
            val left = cx - imgW / 2f
            img.setBounds(left.toInt(), y.toInt(), (left + imgW).toInt(), (y + imgH).toInt())
            img.draw(canvas)
            y += imgH + gap
        }

        // Hora
        canvas.drawText(time, cx, y - tfm.ascent, timePaint)
        y += timeH + 4f * dp

        // Fecha
        canvas.drawText(date, cx, y - dfm.ascent, datePaint)
        y += dateH

        // Íconos de notificaciones
        if (icons.isNotEmpty()) {
            y += gap
            val spacing = 12f * dp
            val shown = icons.take(6)
            val rowW = shown.size * iconSize + (shown.size - 1) * spacing
            var x = cx - rowW / 2f
            for (d in shown) {
                d.setBounds(x.toInt(), y.toInt(), (x + iconSize).toInt(), (y + iconSize).toInt())
                d.draw(canvas)
                x += iconSize + spacing
            }
            y += iconSize
        }

        // Canción
        if (music != null) {
            y += gap
            val text = TextUtils.ellipsize("♪  $music", smallPaint, w * 0.8f, TextUtils.TruncateAt.END)
            canvas.drawText(text.toString(), cx, y + 14f * dp, smallPaint)
        }

        // Batería, abajo
        if (prefs.showBattery) {
            val label = if (charging) "Cargando · $battery %" else "$battery %"
            canvas.drawText(label, cx, h - 56f * dp + offsetY * 0.3f, smallPaint)
        }
    }
}
