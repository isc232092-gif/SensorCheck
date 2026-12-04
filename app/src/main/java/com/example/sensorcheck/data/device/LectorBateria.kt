package com.example.sensorcheck.data.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.sensorcheck.domain.dispositivo.CalculosBateria
import com.example.sensorcheck.domain.dispositivo.EstadoBateria

/**
 * Única fuente de lecturas de batería de la app (pantalla Hardware, prueba
 * de batería y ficha de la revisión), para que todas muestren lo mismo.
 */
object LectorBateria {

    private val FILTRO = IntentFilter(Intent.ACTION_BATTERY_CHANGED)

    /** Último Intent «sticky» del sistema: siempre trae el estado actual. */
    fun intentActual(context: Context): Intent? =
        ContextCompat.registerReceiver(context, null, FILTRO, ContextCompat.RECEIVER_NOT_EXPORTED)

    fun leer(context: Context): EstadoBateria? = desde(context, intentActual(context))

    fun desde(context: Context, intent: Intent?): EstadoBateria? {
        intent ?: return null
        val bm = context.getSystemService(BatteryManager::class.java)
        fun propiedad(id: Int): Int? = bm?.let { runCatching { it.getIntProperty(id) }.getOrNull() }

        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val fuente = CalculosBateria.fuente(plugged)
        val ciclos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            intent.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1).takeIf { it >= 0 }
        } else null

        return EstadoBateria(
            porcentaje = CalculosBateria.porcentaje(
                nivel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                escala = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
                capacidad = propiedad(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ),
            estado = CalculosBateria.estado(intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1), fuente != null),
            fuente = fuente,
            salud = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN),
            temperaturaC = CalculosBateria.temperaturaC(intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)),
            voltajeMv = CalculosBateria.voltajeMv(intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)),
            corrienteMa = CalculosBateria.corrienteMa(propiedad(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)),
            tecnologia = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it.isNotBlank() },
            ciclos = ciclos,
            cargaRestanteMah = CalculosBateria.cargaMah(propiedad(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER))
        )
    }
}

/** Lectura para el evaluador de la prueba de batería. */
fun EstadoBateria.aLectura(nivelInicial: Int?): com.example.sensorcheck.domain.diagnostico.LecturaBateria =
    com.example.sensorcheck.domain.diagnostico.LecturaBateria(
        nivelPorcentaje = porcentaje,
        salud = salud,
        temperaturaC = temperaturaC,
        voltajeMv = voltajeMv,
        conectada = fuente != null &&
            (estado == com.example.sensorcheck.domain.dispositivo.EstadoCargaBateria.CARGANDO ||
                estado == com.example.sensorcheck.domain.dispositivo.EstadoCargaBateria.LLENA),
        corrienteMa = corrienteMa,
        variacionNivel = if (nivelInicial != null && porcentaje != null) porcentaje - nivelInicial else null
    )
