package com.example.sensorcheck.data.diagnostico

import android.content.Context
import com.example.sensorcheck.domain.diagnostico.IdPrueba
import com.example.sensorcheck.domain.diagnostico.ResultadoEvaluado
import com.example.sensorcheck.domain.diagnostico.ResultadoPrueba
import com.example.sensorcheck.domain.diagnostico.SesionDiagnostico
import com.example.sensorcheck.domain.diagnostico.SesionPausada
import org.json.JSONArray
import org.json.JSONObject

/** Conversión JSON de una sesión pausada (lógica pura con org.json). */
object SesionJson {
    fun aJson(p: SesionPausada): JSONObject = JSONObject().apply {
        put("id", p.sesion.id)
        put("cola", JSONArray(p.sesion.cola.map { it.name }))
        put("indice", p.sesion.indice)
        put("pausada", p.pausadaEpochMs)
        put("resultados", JSONObject().apply {
            p.sesion.resultados.forEach { (id, r) ->
                put(id.name, JSONObject().apply {
                    put("resultado", r.resultado.name)
                    put("evidencia", JSONArray(r.evidencia))
                    put("recomendacion", r.recomendacion)
                })
            }
        })
    }

    /** null si el JSON no es válido o menciona pruebas que ya no existen. */
    fun desdeJson(o: JSONObject): SesionPausada? = runCatching {
        val cola = o.getJSONArray("cola").let { a -> List(a.length()) { IdPrueba.valueOf(a.getString(it)) } }
        val res = o.getJSONObject("resultados")
        val resultados = res.keys().asSequence().associate { k ->
            val r = res.getJSONObject(k)
            val ev = r.getJSONArray("evidencia")
            IdPrueba.valueOf(k) to ResultadoEvaluado(
                ResultadoPrueba.valueOf(r.getString("resultado")),
                List(ev.length()) { ev.getString(it) },
                r.getString("recomendacion")
            )
        }
        val sesion = SesionDiagnostico(o.getString("id"), cola, o.getInt("indice"), resultados)
        if (sesion.terminada || cola.isEmpty()) null else SesionPausada(sesion, o.getLong("pausada"))
    }.getOrNull()
}

/** Una sola sesión pausada por teléfono, guardada en SharedPreferences. */
class SesionPausadaArchivo(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("diagnostico_pausado", Context.MODE_PRIVATE)

    fun leer(): SesionPausada? =
        prefs.getString(CLAVE, null)?.let { runCatching { SesionJson.desdeJson(JSONObject(it)) }.getOrNull() }

    fun guardar(p: SesionPausada) {
        prefs.edit().putString(CLAVE, SesionJson.aJson(p).toString()).apply()
    }

    fun borrar() {
        prefs.edit().remove(CLAVE).apply()
    }

    private companion object { const val CLAVE = "sesion" }
}
