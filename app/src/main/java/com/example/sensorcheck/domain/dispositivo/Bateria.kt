package com.example.sensorcheck.domain.dispositivo

import kotlin.math.abs
import kotlin.math.roundToInt

/** Qué está haciendo la batería según el controlador. */
enum class EstadoCargaBateria(val etiqueta: String) {
    CARGANDO("Cargando"),
    DESCARGANDO("Descargando"),
    LLENA("Carga completa"),
    SIN_CARGAR("Conectada, sin cargar"),
    DESCONOCIDO("Desconocido")
}

enum class FuenteCarga(val etiqueta: String) {
    CA("Cargador de pared"),
    USB("USB"),
    INALAMBRICA("Inalámbrica"),
    BASE("Base de carga")
}

/**
 * Estado de la batería ya normalizado. null = Android o el fabricante no
 * informan ese dato en este teléfono (nunca se rellena con estimaciones).
 */
data class EstadoBateria(
    val porcentaje: Int?,
    val estado: EstadoCargaBateria,
    val fuente: FuenteCarga?,
    /** BatteryManager.BATTERY_HEALTH_*. */
    val salud: Int,
    val temperaturaC: Float?,
    val voltajeMv: Int?,
    /** Magnitud de la corriente en mA; el sentido lo da [estado]. */
    val corrienteMa: Int?,
    val tecnologia: String?,
    /** Ciclos de carga (Android 14+ y solo si el fabricante lo informa). */
    val ciclos: Int?,
    /** Carga restante informada por el contador de carga, en mAh. */
    val cargaRestanteMah: Int?
) {
    val conectada: Boolean get() = fuente != null

    /** Capacidad total estimada = carga restante / porcentaje. Solo con datos fiables. */
    val capacidadEstimadaMah: Int? get() = CalculosBateria.capacidadEstimadaMah(cargaRestanteMah, porcentaje)
}

/** Conversión de los valores en bruto de BatteryManager (lógica pura, probada). */
object CalculosBateria {

    /**
     * Porcentaje igual al que muestra la barra de estado de Android:
     * SystemUI calcula `(int) (100f * nivel / escala)`. Si el Intent no trae
     * un nivel válido se usa BATTERY_PROPERTY_CAPACITY. Antes la app leía el
     * valor una sola vez al abrir; ahora se vuelve a leer continuamente.
     */
    fun porcentaje(nivel: Int, escala: Int, capacidad: Int?): Int? {
        if (nivel >= 0 && escala > 0) return (100f * nivel / escala).toInt().coerceIn(0, 100)
        return capacidad?.takeIf { it in 1..100 }
    }

    /**
     * BATTERY_PROPERTY_CURRENT_NOW se define en µA, pero varios fabricantes
     * lo entregan en mA y con signo invertido. Se devuelve la magnitud en mA;
     * null si no se informa (0 o Integer.MIN_VALUE).
     */
    fun corrienteMa(valor: Int?): Int? {
        if (valor == null || valor == 0 || valor == Int.MIN_VALUE) return null
        val magnitud = abs(valor.toLong())
        val ma = if (magnitud >= 10_000) (magnitud / 1000.0).roundToInt() else magnitud.toInt()
        return ma.takeIf { it in 1..20_000 }
    }

    /** BATTERY_PROPERTY_CHARGE_COUNTER (µAh; algunos fabricantes, mAh) → mAh. */
    fun cargaMah(valor: Int?): Int? {
        if (valor == null || valor <= 0 || valor == Int.MIN_VALUE) return null
        val mah = if (valor >= 100_000) valor / 1000 else valor
        return mah.takeIf { it in 1..30_000 }
    }

    /** Solo con 20 % o más de carga: por debajo el error relativo es grande. */
    fun capacidadEstimadaMah(cargaRestanteMah: Int?, porcentaje: Int?): Int? {
        if (cargaRestanteMah == null || porcentaje == null || porcentaje < 20) return null
        return (cargaRestanteMah * 100.0 / porcentaje).roundToInt().takeIf { it in 500..30_000 }
    }

    /** Algunos fabricantes informan voltios en lugar de milivoltios. */
    fun voltajeMv(v: Int?): Int? = when {
        v == null || v <= 0 -> null
        v < 100 -> v * 1000
        else -> v
    }

    /** Décimas de °C; Int.MIN_VALUE = no informado. */
    fun temperaturaC(decimas: Int?): Float? =
        decimas?.takeIf { it != Int.MIN_VALUE && it in -400..1000 }?.let { it / 10f }

    /** BatteryManager.BATTERY_STATUS_*: 2 cargando, 3 descargando, 4 sin cargar, 5 llena. */
    fun estado(status: Int, conectada: Boolean): EstadoCargaBateria = when (status) {
        2 -> EstadoCargaBateria.CARGANDO
        3 -> EstadoCargaBateria.DESCARGANDO
        4 -> if (conectada) EstadoCargaBateria.SIN_CARGAR else EstadoCargaBateria.DESCARGANDO
        5 -> EstadoCargaBateria.LLENA
        else -> EstadoCargaBateria.DESCONOCIDO
    }

    /** BatteryManager.BATTERY_PLUGGED_*: 1 CA, 2 USB, 4 inalámbrica, 8 base. */
    fun fuente(plugged: Int): FuenteCarga? = when {
        plugged and 1 != 0 -> FuenteCarga.CA
        plugged and 2 != 0 -> FuenteCarga.USB
        plugged and 4 != 0 -> FuenteCarga.INALAMBRICA
        plugged and 8 != 0 -> FuenteCarga.BASE
        else -> null
    }

    fun nombreSalud(s: Int) = when (s) {
        2 -> "Buena"; 3 -> "Sobrecalentada"; 4 -> "Agotada"; 5 -> "Sobretensión"
        6 -> "Fallo no especificado"; 7 -> "Fría"; else -> "Desconocida"
    }
}
