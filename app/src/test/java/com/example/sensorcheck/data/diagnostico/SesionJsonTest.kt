package com.example.sensorcheck.data.diagnostico

import com.example.sensorcheck.domain.diagnostico.IdPrueba
import com.example.sensorcheck.domain.diagnostico.ResultadoEvaluado
import com.example.sensorcheck.domain.diagnostico.ResultadoPrueba
import com.example.sensorcheck.domain.diagnostico.SesionDiagnostico
import com.example.sensorcheck.domain.diagnostico.SesionPausada
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SesionJsonTest {

    private val correcta = ResultadoEvaluado(ResultadoPrueba.CORRECTO, listOf("Integridad SHA-256: coincide"), "Nada")

    @Test fun pausaConservaColaPosicionYResultados() {
        val s = SesionDiagnostico("s1", listOf(IdPrueba.COLORES, IdPrueba.ALMACENAMIENTO, IdPrueba.RAM))
            .registrar(correcta)
        val p = SesionPausada(s, 1_795_000_000_000)
        val leida = SesionJson.desdeJson(JSONObject(SesionJson.aJson(p).toString()))
        assertEquals(p, leida)
        assertEquals(IdPrueba.ALMACENAMIENTO, leida!!.sesion.actual)
    }

    @Test fun sesionTerminadaNoSeReanuda() {
        val s = SesionDiagnostico("s2", listOf(IdPrueba.RAM)).registrar(correcta)
        assertNull(SesionJson.desdeJson(SesionJson.aJson(SesionPausada(s, 1))))
    }

    @Test fun pruebaDesconocidaInvalidaLaPausa() {
        val o = SesionJson.aJson(SesionPausada(SesionDiagnostico("s3", listOf(IdPrueba.RAM)), 1))
        o.put("cola", org.json.JSONArray(listOf("PRUEBA_RETIRADA")))
        assertNull(SesionJson.desdeJson(o))
    }
}
