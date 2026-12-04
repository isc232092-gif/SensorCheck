package com.example.sensorcheck.domain.dispositivo

/** Tipo de lector biométrico que el fabricante declara a Android. */
enum class TipoBiometrico(val nombre: String) {
    HUELLA("Huella dactilar"),
    ROSTRO("Reconocimiento facial"),
    IRIS("Iris")
}

/**
 * Respuesta de BiometricManager.canAuthenticate(). Android nunca entrega la
 * huella ni la imagen del rostro: solo si el lector existe, funciona y tiene datos registrados.
 */
enum class EstadoBiometrico(val etiqueta: String) {
    DISPONIBLE("Disponible y con datos registrados"),
    SIN_REGISTRO("Hay lector, pero no hay datos registrados"),
    SIN_HARDWARE("Sin lector compatible"),
    NO_DISPONIBLE("Lector no disponible en este momento"),
    ACTUALIZACION_REQUERIDA("Requiere una actualización de seguridad"),
    NO_SOPORTADO("Android no lo admite en esta versión"),
    DESCONOCIDO("Estado desconocido")
}

/**
 * Lectores biométricos del dispositivo.
 * @param fuerte estado para biometría de clase 3 (válida para pagos y llaves).
 * @param debil estado para biometría de clase 2 o superior (incluye muchos desbloqueos faciales).
 */
data class InfoBiometrica(
    val tipos: Set<TipoBiometrico>,
    val fuerte: EstadoBiometrico,
    val debil: EstadoBiometrico
) {
    /** Hay algún lector, ya sea porque se declara la característica o porque Android lo reporta. */
    val tieneLector: Boolean
        get() = tipos.isNotEmpty() || listOf(fuerte, debil).any {
            it == EstadoBiometrico.DISPONIBLE || it == EstadoBiometrico.SIN_REGISTRO ||
                it == EstadoBiometrico.NO_DISPONIBLE || it == EstadoBiometrico.ACTUALIZACION_REQUERIDA
        }

    /**
     * Si el lector tiene datos registrados. Android solo informa del conjunto de
     * lectores, así que con varios lectores no siempre se puede saber. null = desconocido.
     */
    fun registrado(tipo: TipoBiometrico): Boolean? = when {
        tipo !in tipos -> false
        debil == EstadoBiometrico.SIN_REGISTRO -> false
        debil == EstadoBiometrico.DISPONIBLE && tipos == setOf(tipo) -> true
        else -> null
    }

    /** Hay otro lector que el diálogo del sistema podría usar en lugar de [tipo]. */
    fun hayOtroLector(tipo: TipoBiometrico): Boolean = (tipos - tipo).isNotEmpty()

    fun descripcionTipos(): String =
        if (tipos.isEmpty()) "No declarado" else tipos.joinToString(", ") { it.nombre }

    fun clase(): String = when {
        fuerte == EstadoBiometrico.DISPONIBLE || fuerte == EstadoBiometrico.SIN_REGISTRO -> "Clase 3 (fuerte)"
        debil == EstadoBiometrico.DISPONIBLE || debil == EstadoBiometrico.SIN_REGISTRO -> "Clase 2 (débil)"
        else -> "No determinada"
    }
}

/** Texto para un valor de registro: sí, no o desconocido. */
fun textoRegistro(valor: Boolean?): String = when (valor) {
    true -> "Registrado"
    false -> "Sin registrar"
    null -> "Android no lo informa por separado"
}
