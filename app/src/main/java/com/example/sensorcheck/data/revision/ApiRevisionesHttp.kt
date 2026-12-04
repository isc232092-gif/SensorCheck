package com.example.sensorcheck.data.revision

import com.example.sensorcheck.domain.revision.ApiRevisiones
import com.example.sensorcheck.domain.revision.RespuestaEnvio
import com.example.sensorcheck.domain.revision.Revision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Cliente del servicio central: `PUT /api/v1/revisiones/{id}`.
 * PUT con el id generado en el teléfono hace el envío idempotente.
 */
class ApiRevisionesHttp(private val configuracion: () -> ConfiguracionServidor.Datos) : ApiRevisiones {

    override suspend fun enviar(revision: Revision): RespuestaEnvio = withContext(Dispatchers.IO) {
        val cfg = configuracion()
        if (cfg.url.isBlank() || cfg.clave.isBlank()) {
            return@withContext RespuestaEnvio.ErrorTemporal("Configura la dirección del servidor y la clave del dispositivo")
        }
        val destino = runCatching {
            URL(cfg.url.trimEnd('/') + "/api/v1/revisiones/" + URLEncoder.encode(revision.id, "UTF-8"))
        }.getOrElse { return@withContext RespuestaEnvio.ErrorTemporal("Dirección del servidor no válida") }

        val conexion = try {
            destino.openConnection() as HttpURLConnection
        } catch (e: IOException) {
            return@withContext RespuestaEnvio.ErrorTemporal("Sin conexión: ${e.message}")
        }
        try {
            conexion.requestMethod = "PUT"
            conexion.connectTimeout = 15_000
            conexion.readTimeout = 20_000
            conexion.doOutput = true
            conexion.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conexion.setRequestProperty("Accept", "application/json")
            conexion.setRequestProperty("X-Clave-Dispositivo", cfg.clave)
            // Fecha y hora reales de este envío (el servidor la conserva junto a la de recepción)
            val carga = RevisionJson.aCarga(revision, enviadaEpochMs = System.currentTimeMillis())
            conexion.outputStream.use { it.write(carga.toString().toByteArray(Charsets.UTF_8)) }

            val codigo = conexion.responseCode
            val cuerpo = runCatching {
                (if (codigo < 400) conexion.inputStream else conexion.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull().orEmpty()
            interpretar(codigo, cuerpo)
        } catch (e: IOException) {
            RespuestaEnvio.ErrorTemporal("Sin conexión con el servidor: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            conexion.disconnect()
        }
    }

    companion object {
        /** Traduce la respuesta HTTP. Público para poder probarlo sin red. */
        fun interpretar(codigo: Int, cuerpo: String): RespuestaEnvio {
            val mensaje = runCatching {
                val o = JSONObject(cuerpo)
                val errores = o.optJSONArray("errores")
                if (errores != null && errores.length() > 0) {
                    List(errores.length()) { errores.getString(it) }.joinToString("; ")
                } else o.optString("error").ifBlank { null }
            }.getOrNull() ?: "HTTP $codigo"
            return when (codigo) {
                200, 201 -> RespuestaEnvio.Aceptada
                400, 409, 413, 422 -> RespuestaEnvio.Rechazada(mensaje)
                401, 403 -> RespuestaEnvio.ErrorTemporal("Clave de dispositivo no aceptada por el servidor")
                else -> RespuestaEnvio.ErrorTemporal("El servidor respondió: $mensaje")
            }
        }
    }
}
