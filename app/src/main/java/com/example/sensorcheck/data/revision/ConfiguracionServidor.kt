package com.example.sensorcheck.data.revision

import android.content.Context
import androidx.core.content.edit
import com.example.sensorcheck.BuildConfig

/**
 * Dirección del servicio central y clave del dispositivo. Por defecto se usa
 * el servidor de producción; el técnico puede cambiarlos y se guardan en
 * preferencias privadas de la app.
 */
class ConfiguracionServidor(context: Context) {

    data class Datos(val url: String, val clave: String, val tecnico: String)

    private val prefs = context.applicationContext.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

    fun leer() = Datos(
        url = prefs.getString(URL, null)?.takeIf { it.isNotBlank() && it != URL_ANTIGUA } ?: URL_PREDETERMINADA,
        clave = prefs.getString(CLAVE, null)?.takeIf { it.isNotBlank() } ?: CLAVE_PREDETERMINADA,
        tecnico = prefs.getString(TECNICO, null).orEmpty()
    )

    fun guardar(url: String, clave: String) = prefs.edit {
        putString(URL, url.trim())
        putString(CLAVE, clave.trim())
    }

    /** Recuerda el último técnico para no escribirlo en cada revisión. */
    fun recordarTecnico(nombre: String) = prefs.edit { putString(TECNICO, nombre.trim()) }

    private companion object {
        const val ARCHIVO = "servidor_sensorcheck"
        const val URL = "url"
        const val CLAVE = "clave_dispositivo"
        const val TECNICO = "tecnico"
        /** Servidor de producción de SensorCheck. */
        const val URL_PREDETERMINADA = "https://sensorcheck-web-production.up.railway.app"
        /** Valor por defecto de versiones anteriores (emulador); se sustituye por el nuevo. */
        const val URL_ANTIGUA = "http://10.0.2.2:8080"
        /** Viene de local.properties (sensorcheck.clave) al compilar; no está en el repositorio. */
        val CLAVE_PREDETERMINADA: String = BuildConfig.CLAVE_SERVIDOR
    }
}
