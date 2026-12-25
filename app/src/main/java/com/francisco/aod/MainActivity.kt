package com.francisco.aod

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Pantalla de ajustes. Todo se arma en código para que la app sea pequeña. */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var root: LinearLayout
    private val permissionRows = mutableListOf<() -> Unit>()
    private lateinit var preview: ImageView
    private lateinit var logText: TextView
    private val dp get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(28), px(20), px(40))
        }
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        header("Siempre Visible")
        note("Muestra la hora sobre fondo negro cuando apagas la pantalla. Doble toque o desliza hacia arriba para ver tu pantalla de bloqueo. El botón de encendido apaga la pantalla por completo hasta que desbloquees.")

        // ---------------------------------------------------------- permisos
        section("Permisos")
        permission(
            "Mostrar sobre otras apps",
            "Obligatorio. Sin esto el reloj no puede aparecer al apagar la pantalla.",
            { Settings.canDrawOverlays(this) }
        ) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        if (Build.VERSION.SDK_INT >= 33) {
            permission(
                "Notificaciones",
                "Para el aviso de que el servicio está activo.",
                { checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
        permission(
            "Acceso a notificaciones",
            "Opcional: muestra los íconos de tus notificaciones y la canción que suena. Si sale «Configuración restringida», ve a Ajustes → Apps → Siempre Visible → ⋮ → Permitir configuración restringida.",
            { NotifListener.isEnabled(this) }
        ) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        permission(
            "Batería sin restricciones",
            "Evita que Android cierre el servicio en segundo plano.",
            { getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) }
        ) {
            @Suppress("BatteryLife")
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        }
        if (Build.VERSION.SDK_INT >= 34) {
            permission(
                "Notificaciones de pantalla completa",
                "Opcional, plan B por si Android bloquea abrir el reloj.",
                { getSystemService(NotificationManager::class.java).canUseFullScreenIntent() }
            ) {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))
                )
            }
        }

        // ---------------------------------------------------------- activar
        section("General")
        switch("Activar Siempre Visible", prefs.enabled) { on ->
            if (on && !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Primero da el permiso «Mostrar sobre otras apps»", Toast.LENGTH_LONG).show()
            }
            prefs.enabled = on
            if (on) AodService.start(this) else AodService.stop(this)
        }
        switch("Solo mientras carga", prefs.onlyCharging, "Recomendado en pantallas LCD para no gastar batería.") {
            prefs.onlyCharging = it
        }

        val timeouts = Prefs.TIMEOUTS
        val tIndex = timeouts.indexOf(prefs.timeoutMinutes).let { if (it < 0) 3 else it }
        slider("Apagar después de (con batería)", timeouts.size - 1, tIndex,
            { i -> if (timeouts[i] == 0) "Sin límite" else "${timeouts[i]} min" }
        ) { i -> prefs.timeoutMinutes = timeouts[i] }

        slider("No mostrar con batería menor a", 9, (prefs.minBattery / 5 - 1).coerceIn(0, 9),
            { i -> "${(i + 1) * 5} %" }
        ) { i -> prefs.minBattery = (i + 1) * 5 }

        switch("Apagar en la bolsa o boca abajo", prefs.pocket, "Usa el sensor de proximidad.") {
            prefs.pocket = it
        }

        // ---------------------------------------------------------- pantalla
        section("Pantalla")
        slider("Brillo del reloj", 29, prefs.brightness - 1, { i -> "${i + 1} %" }) { i ->
            prefs.brightness = i + 1
        }
        switch("Formato de 24 horas", prefs.use24h) { prefs.use24h = it }
        switch("Mostrar batería", prefs.showBattery) { prefs.showBattery = it }
        switch("Mostrar íconos de notificaciones", prefs.showNotifications) { prefs.showNotifications = it }
        switch("Mostrar canción", prefs.showMusic) { prefs.showMusic = it }
        switch("Mover el reloj cada minuto", prefs.shift, "Cambia un poco de lugar para cuidar la pantalla.") {
            prefs.shift = it
        }

        // ---------------------------------------------------------- imagen
        section("Imagen o GIF")
        note("Aparece arriba del reloj. Un GIF animado gasta un poco más de batería que una imagen fija.")
        switch("Mostrar imagen", prefs.showImage) { on ->
            prefs.showImage = on
            if (on && !ImageStore.hasImage(this)) pickImage()
        }
        preview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0xFF000000.toInt())
            setPadding(px(12), px(12), px(12), px(12))
        }
        root.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(180)).apply {
            topMargin = px(8)
        })
        refreshPreview()

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Button(this).apply {
            text = "Elegir imagen o GIF"
            setOnClickListener { pickImage() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(Button(this).apply {
            text = "Quitar"
            setOnClickListener {
                ImageStore.delete(this@MainActivity)
                refreshPreview()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(buttons)

        label("Tamaño")
        val sizes = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        listOf("Pequeña", "Mediana", "Grande").forEachIndexed { i, name ->
            sizes.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = name
                isChecked = prefs.imageSize == i
                setOnCheckedChangeListener { _, checked -> if (checked) prefs.imageSize = i }
            })
        }
        root.addView(sizes)
        switch("Animar los GIF", prefs.animate) { prefs.animate = it }

        // ---------------------------------------------------------- probar
        section("Probar")
        root.addView(Button(this).apply {
            text = "Ver el reloj ahora"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, AodActivity::class.java))
            }
        })
        note("Para salir de la prueba, toca dos veces la pantalla.")

        // ---------------------------------------------------------- diagnóstico
        section("Diagnóstico")
        note("Últimos eventos. Si el reloj no aparece, aquí se ve el motivo.")
        logText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(0, px(6), 0, 0)
        }
        root.addView(logText)
    }

    override fun onResume() {
        super.onResume()
        permissionRows.forEach { it() }
        logText.text = prefs.log.ifBlank { "Todavía no hay eventos." }
        if (prefs.enabled) AodService.start(this)
    }

    // ------------------------------------------------------------ imagen

    private fun pickImage() {
        val intent = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES).apply { type = "image/*" }
        } else {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, PICK_IMAGE)
        } catch (_: Exception) {
            Toast.makeText(this, "No hay una app para elegir imágenes", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_IMAGE || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        Thread {
            val error = ImageStore.save(this, uri)
            runOnUiThread {
                if (error != null) {
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show()
                } else {
                    prefs.showImage = true
                    Toast.makeText(this, "Imagen lista", Toast.LENGTH_SHORT).show()
                }
                refreshPreview()
            }
        }.start()
    }

    private fun refreshPreview() {
        (preview.drawable as? AnimatedImageDrawable)?.stop()
        val d = ImageStore.load(this, px(240), prefs.animate)
        preview.setImageDrawable(d)
        preview.visibility = if (d == null) View.GONE else View.VISIBLE
    }

    // ------------------------------------------------------------ piezas

    private fun px(v: Int) = (v * dp).toInt()

    private fun header(text: String) {
        root.addView(TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        })
    }

    private fun section(text: String) {
        root.addView(TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            alpha = 0.75f
            setPadding(0, px(28), 0, px(6))
        })
    }

    private fun label(text: String) {
        root.addView(TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, px(12), 0, 0)
        })
    }

    private fun note(text: String) {
        root.addView(TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            alpha = 0.7f
            setPadding(0, px(4), 0, px(4))
        })
    }

    @Suppress("UseSwitchCompatOrMaterialCode")
    private fun switch(text: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
        root.addView(Switch(this).apply {
            this.text = text
            isChecked = checked
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, px(10), 0, px(if (hint == null) 10 else 0))
            setOnCheckedChangeListener { _: CompoundButton, on: Boolean -> onChange(on) }
        })
        hint?.let { note(it) }
    }

    private fun slider(
        text: String, max: Int, value: Int,
        format: (Int) -> String, onChange: (Int) -> Unit
    ) {
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(12), 0, 0)
        }
        val name = TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }
        val valueText = TextView(this).apply {
            this.text = format(value)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.END
            alpha = 0.8f
        }
        head.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(valueText)
        root.addView(head)
        root.addView(SeekBar(this).apply {
            this.max = max
            progress = value
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    valueText.text = format(p)
                    if (fromUser) onChange(p)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
    }

    private fun permission(title: String, desc: String, granted: () -> Boolean, request: () -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(8), 0, px(8))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val t = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }
        val d = TextView(this).apply {
            text = desc
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            alpha = 0.7f
        }
        texts.addView(t); texts.addView(d)
        val b = Button(this).apply { setOnClickListener { request() } }
        box.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(b)
        root.addView(box)
        val refresh = {
            val ok = granted()
            t.text = (if (ok) "✓  " else "•  ") + title
            b.text = if (ok) "Listo" else "Dar"
            b.isEnabled = !ok
        }
        refresh()
        permissionRows.add(refresh)
    }

    companion object {
        private const val PICK_IMAGE = 10
    }
}
