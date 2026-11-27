package com.example.sensorcheck.domain.diagnostico

/**
 * Acciones táctiles con los mismos valores que `MotionEvent.ACTION_*`,
 * para que la lógica pueda probarse sin Android.
 */
object AccionTactil {
    const val DOWN = 0
    const val UP = 1
    const val MOVE = 2
    const val CANCEL = 3
    const val POINTER_DOWN = 5
    const val POINTER_UP = 6
}

/** Contacto presente en un evento táctil (id de puntero y posición local). */
data class Contacto(val id: Int, val x: Float, val y: Float)

/** Cómo terminó la prueba multitáctil. */
enum class FinMultitactil { APROBADA, USUARIO_REPORTA_FALLO, TIEMPO_AGOTADO }

/**
 * Prueba multitáctil de cinco contactos simultáneos.
 *
 * - Cuenta solo los contactos **activos** (no acumulados): en
 *   `ACTION_POINTER_UP` el puntero que se levanta sigue en el evento y se
 *   descarta; `ACTION_UP` y `ACTION_CANCEL` dejan cero contactos.
 * - Aprueba únicamente cuando hay [requeridos] o más contactos activos
 *   de forma ininterrumpida durante [estabilidadMs]. Si en ese intervalo
 *   baja de [requeridos], el contador de estabilidad se reinicia.
 * - Una vez aprobada, la aprobación se conserva como evidencia.
 */
class ValidadorMultitactil(
    val requeridos: Int = REQUERIDOS,
    val estabilidadMs: Long = ESTABILIDAD_MS
) {
    init {
        require(requeridos > 0 && estabilidadMs > 0)
    }

    private val activos = LinkedHashMap<Int, Contacto>()

    /** Contactos activos ahora mismo. */
    val contactos: List<Contacto> get() = activos.values.toList()
    val activosAhora: Int get() = activos.size

    /** Máximo de contactos activos a la vez durante toda la prueba. */
    var maximoSimultaneo = 0
        private set

    /** Momento en que empezó el tramo actual con ≥ [requeridos] contactos; null si no hay tramo. */
    var inicioTramo: Long? = null
        private set

    /** Duración del tramo estable más largo observado. */
    var tramoMasLargoMs = 0L
        private set

    var aprobado = false
        private set

    /** Veces que un tramo con ≥ [requeridos] contactos se interrumpió antes de validarse. */
    var reinicios = 0
        private set

    /** Secuencias canceladas por el sistema (p. ej. un gesto de navegación). */
    var cancelaciones = 0
        private set

    /** Eventos táctiles procesados (evidencia de que hubo respuesta del panel). */
    var eventos = 0
        private set

    /**
     * Procesa un evento táctil.
     * @param accion acción enmascarada (`MotionEvent.actionMasked`).
     * @param idPunteroAccion id del puntero que provoca DOWN/UP (`getPointerId(actionIndex)`).
     * @param punteros todos los punteros que contiene el evento.
     */
    fun procesar(accion: Int, idPunteroAccion: Int, punteros: List<Contacto>, tiempoMs: Long) {
        eventos++
        when (accion) {
            AccionTactil.DOWN -> {
                // Inicio de una secuencia: cualquier contacto anterior ya no existe
                activos.clear()
                punteros.forEach { activos[it.id] = it }
            }
            AccionTactil.POINTER_DOWN, AccionTactil.MOVE -> {
                activos.clear()
                punteros.forEach { activos[it.id] = it }
            }
            AccionTactil.POINTER_UP -> {
                // El puntero que se levanta aún aparece en el evento: no se cuenta
                activos.clear()
                punteros.filter { it.id != idPunteroAccion }.forEach { activos[it.id] = it }
            }
            AccionTactil.UP -> activos.clear()
            AccionTactil.CANCEL -> {
                activos.clear()
                cancelaciones++
            }
            else -> return
        }
        if (activos.size > maximoSimultaneo) maximoSimultaneo = activos.size
        actualizar(tiempoMs)
    }

    /** Comprueba la estabilidad aunque no lleguen eventos (dedos quietos). */
    fun tick(tiempoMs: Long) = actualizar(tiempoMs)

    /** Fracción del intervalo de estabilidad cumplida en el tramo actual (0..1). */
    fun progreso(tiempoMs: Long): Float {
        if (aprobado) return 1f
        val inicio = inicioTramo ?: return 0f
        return ((tiempoMs - inicio).toFloat() / estabilidadMs).coerceIn(0f, 1f)
    }

    private fun actualizar(tiempoMs: Long) {
        val inicio = inicioTramo
        if (activos.size >= requeridos) {
            if (inicio == null) {
                inicioTramo = tiempoMs
            } else {
                val duracion = tiempoMs - inicio
                if (duracion > tramoMasLargoMs) tramoMasLargoMs = duracion
                if (duracion >= estabilidadMs) aprobado = true
            }
        } else if (inicio != null) {
            val duracion = tiempoMs - inicio
            if (duracion > tramoMasLargoMs) tramoMasLargoMs = duracion
            if (!aprobado && duracion < estabilidadMs) reinicios++
            if (duracion >= estabilidadMs) aprobado = true
            inicioTramo = null
        }
    }

    /**
     * @param declaraCincoOMas si Android declara `FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND`
     * (5 o más contactos independientes).
     */
    fun evaluar(fin: FinMultitactil, declaraCincoOMas: Boolean): ResultadoEvaluado {
        val evidencia = mutableListOf(
            "Contactos simultáneos requeridos: $requeridos",
            "Máximo de contactos simultáneos detectados: $maximoSimultaneo",
            "Tramo más largo con $requeridos o más contactos: $tramoMasLargoMs ms (se exigen $estabilidadMs ms)",
            "Soporte de 5 o más contactos declarado por Android: " + if (declaraCincoOMas) "sí" else "no"
        )
        if (reinicios > 0) evidencia += "Tramos interrumpidos al levantar dedos antes de validar: $reinicios"
        if (cancelaciones > 0) evidencia += "Secuencias táctiles canceladas por el sistema: $cancelaciones"

        val resultado = when {
            aprobado -> {
                evidencia += "Se mantuvieron $requeridos o más contactos simultáneos y estables"
                ResultadoPrueba.CORRECTO
            }
            eventos == 0 || maximoSimultaneo == 0 -> {
                evidencia += "El panel no registró ningún contacto durante la prueba"
                ResultadoPrueba.SIN_RESPUESTA
            }
            !declaraCincoOMas -> {
                evidencia += "Android no declara soporte para $requeridos contactos: no se puede " +
                    "atribuir el resultado a una avería del panel"
                ResultadoPrueba.INDETERMINADO
            }
            maximoSimultaneo >= requeridos -> {
                evidencia += "Se alcanzaron $requeridos contactos pero no se mantuvieron el tiempo de validación"
                ResultadoPrueba.INDETERMINADO
            }
            cancelaciones > 0 -> {
                evidencia += "El sistema interrumpió los contactos: el resultado no es concluyente"
                ResultadoPrueba.INDETERMINADO
            }
            fin == FinMultitactil.USUARIO_REPORTA_FALLO -> {
                evidencia += "El usuario indicó que apoyó cinco dedos y no se detectaron todos"
                ResultadoPrueba.FALLO
            }
            else -> {
                evidencia += "Tiempo agotado sin alcanzar $requeridos contactos simultáneos"
                ResultadoPrueba.INDETERMINADO
            }
        }
        return ResultadoEvaluado(resultado, evidencia, CatalogoPruebas.recomendacion(IdPrueba.MULTITACTIL, resultado))
    }

    companion object {
        const val REQUERIDOS = 5
        const val ESTABILIDAD_MS = 1_000L
    }
}
