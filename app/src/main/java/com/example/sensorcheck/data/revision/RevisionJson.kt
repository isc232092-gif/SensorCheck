package com.example.sensorcheck.data.revision

import com.example.sensorcheck.domain.diagnostico.IdPrueba
import com.example.sensorcheck.domain.diagnostico.ResultadoPrueba
import com.example.sensorcheck.domain.dispositivo.DatoFicha
import com.example.sensorcheck.domain.revision.DatosDispositivo
import com.example.sensorcheck.domain.revision.EstadoSincronizacion
import com.example.sensorcheck.domain.revision.Revision
import com.example.sensorcheck.domain.revision.ResultadoRevision
import org.json.JSONArray
import org.json.JSONObject

/**
 * Formato JSON de una revisión. [aCarga] es el contrato con el servidor
 * (versión 1); [aLocal] añade el estado de sincronización del teléfono.
 * Los campos añadidos después (contacto del cliente, marca, ficha,
 * enviada) son opcionales para el servidor y se leen con opt para que las
 * revisiones guardadas antes sigan cargando.
 */
object RevisionJson {

    const val VERSION_CONTRATO = 1

    /**
     * @param enviadaEpochMs fecha y hora del envío; el servidor la guarda pero
     * no la usa para detectar reenvíos (cada reintento lleva otra hora).
     */
    fun aCarga(r: Revision, enviadaEpochMs: Long? = null): JSONObject = JSONObject().apply {
        put("version", VERSION_CONTRATO)
        put("id", r.id)
        put("folio", r.folio)
        put("cliente", r.cliente)
        put("clienteCorreo", r.clienteCorreo)
        put("clienteTelefono", r.clienteTelefono)
        put("tecnico", r.tecnico)
        put("observaciones", r.observaciones)
        put("fecha", r.fechaEpochMs)
        if (enviadaEpochMs != null) put("enviada", enviadaEpochMs)
        put("versionApp", r.versionApp)
        put("dispositivo", JSONObject().apply {
            put("id", r.dispositivo.id)
            put("fabricante", r.dispositivo.fabricante)
            put("modelo", r.dispositivo.modelo)
            put("versionAndroid", r.dispositivo.versionAndroid)
            put("nivelApi", r.dispositivo.nivelApi)
            put("marca", r.dispositivo.marca)
            put("ficha", JSONArray().apply {
                r.dispositivo.ficha.forEach { put(JSONObject().put("grupo", it.grupo).put("nombre", it.nombre).put("valor", it.valor)) }
            })
        })
        put("pruebas", JSONArray().apply {
            r.pruebas.forEach { p ->
                put(JSONObject().apply {
                    put("prueba", p.prueba.name)
                    put("nombre", p.nombre)
                    put("resultado", p.resultado.name)
                    put("evidencia", JSONArray(p.evidencia))
                    put("recomendacion", p.recomendacion)
                })
            }
        })
    }

    fun aLocal(r: Revision): JSONObject = aCarga(r).apply {
        put("estado", r.estado.name)
        put("intentos", r.intentos)
        put("ultimoError", r.ultimoError ?: JSONObject.NULL)
        put("sincronizada", r.sincronizadaEpochMs ?: JSONObject.NULL)
        put("ultimoEnvio", r.ultimoEnvioEpochMs ?: JSONObject.NULL)
    }

    fun desdeLocal(o: JSONObject): Revision {
        val d = o.getJSONObject("dispositivo")
        val pruebas = o.getJSONArray("pruebas")
        return Revision(
            id = o.getString("id"),
            folio = o.getString("folio"),
            cliente = o.getString("cliente"),
            clienteCorreo = o.optString("clienteCorreo", ""),
            clienteTelefono = o.optString("clienteTelefono", ""),
            tecnico = o.getString("tecnico"),
            observaciones = o.optString("observaciones", ""),
            fechaEpochMs = o.getLong("fecha"),
            versionApp = o.optString("versionApp", ""),
            dispositivo = DatosDispositivo(
                id = d.getString("id"),
                fabricante = d.getString("fabricante"),
                modelo = d.getString("modelo"),
                versionAndroid = d.getString("versionAndroid"),
                nivelApi = d.getInt("nivelApi"),
                marca = d.optString("marca", ""),
                ficha = d.optJSONArray("ficha")?.let { a ->
                    List(a.length()) { i -> a.getJSONObject(i).let { DatoFicha(it.getString("grupo"), it.getString("nombre"), it.getString("valor")) } }
                }.orEmpty()
            ),
            // Las pruebas que ya no existen en la app (p. ej. HUELLA y ROSTRO) se omiten
            // para que la revisión siga cargando y pueda reenviarse.
            pruebas = (0 until pruebas.length()).mapNotNull { i ->
                val p = pruebas.getJSONObject(i)
                val id = IdPrueba.entries.firstOrNull { it.name == p.getString("prueba") } ?: return@mapNotNull null
                val ev = p.getJSONArray("evidencia")
                ResultadoRevision(
                    prueba = id,
                    nombre = p.getString("nombre"),
                    resultado = ResultadoPrueba.valueOf(p.getString("resultado")),
                    evidencia = List(ev.length()) { ev.getString(it) },
                    recomendacion = p.getString("recomendacion")
                )
            },
            estado = EstadoSincronizacion.valueOf(o.optString("estado", EstadoSincronizacion.PENDIENTE.name)),
            intentos = o.optInt("intentos", 0),
            ultimoError = if (o.isNull("ultimoError")) null else o.optString("ultimoError"),
            sincronizadaEpochMs = if (o.isNull("sincronizada")) null else o.optLong("sincronizada"),
            ultimoEnvioEpochMs = if (o.isNull("ultimoEnvio")) null else o.optLong("ultimoEnvio")
        )
    }
}
