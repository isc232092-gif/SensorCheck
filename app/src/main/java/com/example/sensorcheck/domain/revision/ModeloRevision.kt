package com.example.sensorcheck.domain.revision

import com.example.sensorcheck.domain.diagnostico.CatalogoPruebas
import com.example.sensorcheck.domain.diagnostico.IdPrueba
import com.example.sensorcheck.domain.diagnostico.ResultadoEvaluado
import com.example.sensorcheck.domain.diagnostico.ResultadoPrueba
import com.example.sensorcheck.domain.dispositivo.DatoFicha
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Estado de envío de una revisión al servicio central. */
enum class EstadoSincronizacion(val etiqueta: String) {
    /** Guardada en el teléfono; se enviará cuando haya conexión. */
    PENDIENTE("Pendiente de envío"),
    /** El servidor la recibió y validó. */
    SINCRONIZADA("Sincronizada"),
    /** El servidor la rechazó por datos no válidos (no se reintenta sola). */
    RECHAZADA("Rechazada por el servidor")
}

/** Identificación del teléfono revisado. */
data class DatosDispositivo(
    val id: String,
    val fabricante: String,
    val modelo: String,
    val versionAndroid: String,
    val nivelApi: Int,
    /** Build.BRAND («samsung», «google»…); vacío en revisiones antiguas. */
    val marca: String = "",
    /** Ficha técnica tal como la informó Android al registrar la revisión. */
    val ficha: List<DatoFicha> = emptyList()
)

/** Resultado individual tal como se obtuvo en la ejecución. */
data class ResultadoRevision(
    val prueba: IdPrueba,
    val nombre: String,
    val resultado: ResultadoPrueba,
    val evidencia: List<String>,
    val recomendacion: String
)

/**
 * Revisión técnica (RF-10): un diagnóstico asociado a cliente, folio y
 * técnico. Solo contiene las pruebas que realmente se incluyeron en la
 * sesión; las no evaluadas no aparecen.
 */
data class Revision(
    /** UUID generado en el teléfono: clave de idempotencia al sincronizar. */
    val id: String,
    val folio: String,
    /** Nombre del cliente (dueño del teléfono). */
    val cliente: String,
    val tecnico: String,
    val observaciones: String,
    val fechaEpochMs: Long,
    val dispositivo: DatosDispositivo,
    val pruebas: List<ResultadoRevision>,
    val versionApp: String,
    val estado: EstadoSincronizacion = EstadoSincronizacion.PENDIENTE,
    val intentos: Int = 0,
    val ultimoError: String? = null,
    /** Momento en que el servidor confirmó la recepción. */
    val sincronizadaEpochMs: Long? = null,
    /** Correo del cliente (vacío en revisiones anteriores a este campo). */
    val clienteCorreo: String = "",
    /** Número telefónico de contacto del cliente. */
    val clienteTelefono: String = "",
    /** Último intento de envío al servidor (fecha y hora), aunque fallara. */
    val ultimoEnvioEpochMs: Long? = null
)

/** Datos que captura el técnico en el formulario: los del cliente, no los suyos. */
data class DatosFormulario(
    val folio: String,
    /** Nombre del cliente. */
    val cliente: String,
    val tecnico: String,
    val observaciones: String,
    val clienteCorreo: String = "",
    val clienteTelefono: String = ""
)

object ConstructorRevision {

    const val MAX_TEXTO_CORTO = 120
    const val MAX_OBSERVACIONES = 2_000
    private val FOLIO_VALIDO = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{2,39}$")
    /** Mismas reglas que web/src/dominio.js (CORREO y TELEFONO). */
    private val CORREO_VALIDO = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]{2,}$""")
    private val TELEFONO_CARACTERES = Regex("""^\+?[0-9 ()-]+$""")
    const val MAX_CORREO = 120

    fun correoValido(correo: String): Boolean = correo.trim().let { it.length <= MAX_CORREO && CORREO_VALIDO.matches(it) }

    /** De 7 a 15 dígitos; se permiten +, espacios, guiones y paréntesis. */
    fun telefonoValido(telefono: String): Boolean {
        val t = telefono.trim()
        return t.length <= 25 && TELEFONO_CARACTERES.matches(t) && t.count { it.isDigit() } in 7..15
    }

    /** Errores por campo; vacío si el formulario es válido. Mismas reglas que valida el servidor. */
    fun validar(f: DatosFormulario): Map<String, String> = buildMap {
        if (!FOLIO_VALIDO.matches(f.folio.trim())) {
            put("folio", "De 3 a 40 caracteres: letras, números, guion o guion bajo")
        }
        if (f.cliente.isBlank()) put("cliente", "Indica el nombre del cliente")
        else if (f.cliente.trim().length > MAX_TEXTO_CORTO) put("cliente", "Máximo $MAX_TEXTO_CORTO caracteres")
        if (f.clienteCorreo.isBlank()) put("clienteCorreo", "Indica el correo del cliente")
        else if (!correoValido(f.clienteCorreo)) put("clienteCorreo", "Correo no válido (ej.: nombre@dominio.com)")
        if (f.clienteTelefono.isBlank()) put("clienteTelefono", "Indica el número del cliente")
        else if (!telefonoValido(f.clienteTelefono)) put("clienteTelefono", "De 7 a 15 dígitos; se permiten +, espacios y guiones")
        if (f.tecnico.isBlank()) put("tecnico", "Indica el técnico responsable")
        else if (f.tecnico.trim().length > MAX_TEXTO_CORTO) put("tecnico", "Máximo $MAX_TEXTO_CORTO caracteres")
        if (f.observaciones.length > MAX_OBSERVACIONES) put("observaciones", "Máximo $MAX_OBSERVACIONES caracteres")
    }

    /** Folio sugerido: SC-AAAAMMDD-HHMMSS-XXXX (últimos 4 del id del equipo). */
    fun folioSugerido(fechaEpochMs: Long, dispositivoId: String): String {
        val formato = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).apply { timeZone = TimeZone.getDefault() }
        val sufijo = dispositivoId.filter { it.isLetterOrDigit() }.takeLast(4).uppercase(Locale.ROOT).ifEmpty { "0000" }
        return "SC-${formato.format(Date(fechaEpochMs))}-$sufijo"
    }

    /**
     * Crea la revisión con los resultados de la sesión, en el orden de la cola.
     * Las pruebas de la cola sin resultado se registran como «No ejecutado».
     */
    fun crear(
        id: String,
        formulario: DatosFormulario,
        fechaEpochMs: Long,
        dispositivo: DatosDispositivo,
        cola: List<IdPrueba>,
        resultados: Map<IdPrueba, ResultadoEvaluado>,
        versionApp: String
    ): Revision {
        require(validar(formulario).isEmpty()) { "Formulario no válido" }
        require(cola.isNotEmpty()) { "La revisión necesita al menos una prueba" }
        val pruebas = cola.map { prueba ->
            val r = resultados[prueba] ?: CatalogoPruebas.noEjecutada(prueba, "No se completó durante la sesión")
            ResultadoRevision(prueba, CatalogoPruebas.definicion(prueba).nombre, r.resultado, r.evidencia, r.recomendacion)
        }
        return Revision(
            id = id,
            folio = formulario.folio.trim(),
            cliente = formulario.cliente.trim(),
            tecnico = formulario.tecnico.trim(),
            observaciones = formulario.observaciones.trim(),
            clienteCorreo = formulario.clienteCorreo.trim(),
            clienteTelefono = formulario.clienteTelefono.trim(),
            fechaEpochMs = fechaEpochMs,
            dispositivo = dispositivo,
            pruebas = pruebas,
            versionApp = versionApp
        )
    }
}
