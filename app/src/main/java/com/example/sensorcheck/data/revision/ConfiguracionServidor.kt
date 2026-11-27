package com.example.sensorcheck.data.revision

import android.content.Context
import androidx.core.content.edit

/**
 * Dirección del servicio central y clave del dispositivo. Se guardan en
 * preferencias privadas de la app; no se incluyen en el código fuente.
 */
class ConfiguracionServidor(context: Context) {

    data class Datos(val url: String, val clave: String, val tecnico: String)

    private val prefs = context.applicationContext.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

    fun leer() = Datos(
        url = prefs.getString(URL, null) ?: URL_PREDETERMINADA,
        clave = prefs.getString(CLAVE, null).orEmpty(),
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
        /** 10.0.2.2 = equipo anfitrión visto desde el emulador de Android. */
        const val URL_PREDETERMINADA = "http://10.0.2.2:8080"
    }
}
