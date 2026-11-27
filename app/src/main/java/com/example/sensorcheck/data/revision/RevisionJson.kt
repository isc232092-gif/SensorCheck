package com.example.sensorcheck.data.revision

import com.example.sensorcheck.domain.diagnostico.IdPrueba
import com.example.sensorcheck.domain.diagnostico.ResultadoPrueba
import com.example.sensorcheck.domain.revision.DatosDispositivo
import com.example.sensorcheck.domain.revision.EstadoSincronizacion
import com.example.sensorcheck.domain.revision.Revision
import com.example.sensorcheck.domain.revision.ResultadoRevision
import org.json.JSONArray
import org.json.JSONObject

/**
 * Formato JSON de una revisión. [aCarga] es el contrato con el servidor
 * (versión 1); [aLocal] añade el estado de sincronización del teléfono.
 */
object RevisionJson {

    const val VERSION_CONTRATO = 1

    fun aCarga(r: Revision): JSONObject = JSONObject().apply {
        put("version", VERSION_CONTRATO)
        put("id", r.id)
        put("folio", r.folio)
        put("cliente", r.cliente)
        put("tecnico", r.tecnico)
        put("observaciones", r.observaciones)
        put("fecha", r.fechaEpochMs)
        put("versionApp", r.versionApp)
        put("dispositivo", JSONObject().apply {
            put("id", r.dispositivo.id)
            put("fabricante", r.dispositivo.fabricante)
            put("modelo", r.dispositivo.modelo)
            put("versionAndroid", r.dispositivo.versionAndroid)
            put("nivelApi", r.dispositivo.nivelApi)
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
    }

    fun desdeLocal(o: JSONObject): Revision {
        val d = o.getJSONObject("dispositivo")
        val pruebas = o.getJSONArray("pruebas")
        return Revision(
            id = o.getString("id"),
            folio = o.getString("folio"),
            cliente = o.getString("cliente"),
            tecnico = o.getString("tecnico"),
            observaciones = o.optString("observaciones", ""),
            fechaEpochMs = o.getLong("fecha"),
            versionApp = o.optString("versionApp", ""),
            dispositivo = DatosDispositivo(
                id = d.getString("id"),
                fabricante = d.getString("fabricante"),
                modelo = d.getString("modelo"),
                versionAndroid = d.getString("versionAndroid"),
                nivelApi = d.getInt("nivelApi")
            ),
            pruebas = List(pruebas.length()) { i ->
                val p = pruebas.getJSONObject(i)
                val ev = p.getJSONArray("evidencia")
                ResultadoRevision(
                    prueba = IdPrueba.valueOf(p.getString("prueba")),
                    nombre = p.getString("nombre"),
                    resultado = ResultadoPrueba.valueOf(p.getString("resultado")),
                    evidencia = List(ev.length()) { ev.getString(it) },
                    recomendacion = p.getString("recomendacion")
                )
            },
            estado = EstadoSincronizacion.valueOf(o.optString("estado", EstadoSincronizacion.PENDIENTE.name)),
            intentos = o.optInt("intentos", 0),
            ultimoError = if (o.isNull("ultimoError")) null else o.optString("ultimoError"),
            sincronizadaEpochMs = if (o.isNull("sincronizada")) null else o.optLong("sincronizada")
        )
    }
}
