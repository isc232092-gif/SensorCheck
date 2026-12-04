package com.example.sensorcheck.domain.revision

import kotlinx.coroutines.flow.StateFlow

/** Almacén local de revisiones (persistente y sin conexión). */
interface RevisionesRepository {
    val revisiones: StateFlow<List<Revision>>
    suspend fun cargar()
    suspend fun guardar(revision: Revision)
    suspend fun actualizar(id: String, cambio: (Revision) -> Revision)
}

/** Respuesta del servicio central a un envío. */
sealed interface RespuestaEnvio {
    /** Registrada (nueva o ya existente con el mismo contenido: idempotente). */
    data object Aceptada : RespuestaEnvio
    /** Datos rechazados por validación: reintentar sin cambios no sirve. */
    data class Rechazada(val motivo: String) : RespuestaEnvio
    /** Sin conexión, servidor caído o configuración pendiente: se reintentará. */
    data class ErrorTemporal(val motivo: String) : RespuestaEnvio
}

fun interface ApiRevisiones {
    suspend fun enviar(revision: Revision): RespuestaEnvio
}

data class ResumenSincronizacion(val enviadas: Int, val rechazadas: Int, val pendientes: Int) {
    val hayPendientes: Boolean get() = pendientes > 0
}

/**
 * Envía las revisiones pendientes una por una (RF-12). El envío usa el id
 * de la revisión como clave de idempotencia, de modo que repetirlo tras
 * un corte de red no genera duplicados en el servidor.
 */
class SincronizadorRevisiones(
    private val repositorio: RevisionesRepository,
    private val api: ApiRevisiones,
    private val reloj: () -> Long = System::currentTimeMillis
) {
    suspend fun sincronizar(): ResumenSincronizacion {
        repositorio.cargar()
        var enviadas = 0
        var rechazadas = 0
        var pendientes = 0
        val cola = repositorio.revisiones.value.filter { it.estado == EstadoSincronizacion.PENDIENTE }
        for (revision in cola) {
            val intento = reloj()
            when (val r = api.enviar(revision)) {
                RespuestaEnvio.Aceptada -> {
                    enviadas++
                    repositorio.actualizar(revision.id) {
                        it.copy(
                            estado = EstadoSincronizacion.SINCRONIZADA,
                            intentos = it.intentos + 1,
                            ultimoError = null,
                            ultimoEnvioEpochMs = intento,
                            sincronizadaEpochMs = reloj()
                        )
                    }
                }
                is RespuestaEnvio.Rechazada -> {
                    rechazadas++
                    repositorio.actualizar(revision.id) {
                        it.copy(estado = EstadoSincronizacion.RECHAZADA, intentos = it.intentos + 1, ultimoError = r.motivo, ultimoEnvioEpochMs = intento)
                    }
                }
                is RespuestaEnvio.ErrorTemporal -> {
                    pendientes++
                    repositorio.actualizar(revision.id) {
                        it.copy(intentos = it.intentos + 1, ultimoError = r.motivo, ultimoEnvioEpochMs = intento)
                    }
                }
            }
        }
        return ResumenSincronizacion(enviadas, rechazadas, pendientes)
    }
}
