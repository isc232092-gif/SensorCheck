package com.example.sensorcheck.domain.dispositivo

import com.example.sensorcheck.domain.diagnostico.IdPrueba
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculosBateriaTest {

    @Test fun porcentajeIgualQueLaBarraDeEstado() {
        assertEquals(92, CalculosBateria.porcentaje(92, 100, null))
        // Escala distinta de 100: SystemUI trunca (int)(100f * nivel / escala)
        assertEquals(92, CalculosBateria.porcentaje(185, 200, null))
        assertEquals(46, CalculosBateria.porcentaje(93, 200, 47))
        assertEquals(100, CalculosBateria.porcentaje(100, 100, null))
    }

    @Test fun sinNivelEnElIntentUsaLaCapacidad() {
        assertEquals(57, CalculosBateria.porcentaje(-1, -1, 57))
        assertNull(CalculosBateria.porcentaje(-1, 100, Int.MIN_VALUE))
        assertNull(CalculosBateria.porcentaje(-1, 0, 0))
    }

    @Test fun corrienteEnMicroamperiosOMiliamperios() {
        assertEquals(850, CalculosBateria.corrienteMa(-850_000))
        assertEquals(850, CalculosBateria.corrienteMa(850_000))
        assertEquals(850, CalculosBateria.corrienteMa(850)) // fabricantes que informan mA
        assertNull(CalculosBateria.corrienteMa(0))
        assertNull(CalculosBateria.corrienteMa(Int.MIN_VALUE))
        assertNull(CalculosBateria.corrienteMa(null))
    }

    @Test fun cargaYCapacidadEstimada() {
        assertEquals(3_200, CalculosBateria.cargaMah(3_200_000))
        assertEquals(3_200, CalculosBateria.cargaMah(3_200))
        assertNull(CalculosBateria.cargaMah(Int.MIN_VALUE))
        assertEquals(4_000, CalculosBateria.capacidadEstimadaMah(3_200, 80))
        // Con poca carga el error relativo es grande: no se estima
        assertNull(CalculosBateria.capacidadEstimadaMah(500, 10))
        assertNull(CalculosBateria.capacidadEstimadaMah(null, 80))
    }

    @Test fun estadoFuenteVoltajeYTemperatura() {
        assertEquals(EstadoCargaBateria.CARGANDO, CalculosBateria.estado(2, true))
        assertEquals(EstadoCargaBateria.SIN_CARGAR, CalculosBateria.estado(4, true))
        assertEquals(EstadoCargaBateria.DESCARGANDO, CalculosBateria.estado(4, false))
        assertEquals(EstadoCargaBateria.LLENA, CalculosBateria.estado(5, true))
        assertEquals(FuenteCarga.USB, CalculosBateria.fuente(2))
        assertEquals(FuenteCarga.INALAMBRICA, CalculosBateria.fuente(4))
        assertNull(CalculosBateria.fuente(0))
        assertEquals(4_000, CalculosBateria.voltajeMv(4))
        assertEquals(3_870, CalculosBateria.voltajeMv(3_870))
        assertEquals(31.5f, CalculosBateria.temperaturaC(315))
        assertEquals(-5.0f, CalculosBateria.temperaturaC(-50))
        assertNull(CalculosBateria.temperaturaC(Int.MIN_VALUE))
    }
}

class FichaTecnicaTest {

    @Test fun normalizarQuitaVaciosDuplicadosYRecorta() {
        val largo = "x".repeat(400)
        val r = FichaTecnica.normalizar(
            listOf(
                DatoFicha("Sistema", "Kernel", "  "),
                DatoFicha("Sistema", "Huella", largo),
                DatoFicha("Sistema", "Huella", "otra"),
                DatoFicha("Batería", "Nivel", " 92 % ")
            )
        )
        assertEquals(2, r.size)
        assertEquals(FichaTecnica.MAX_VALOR, r[0].valor.length)
        assertEquals("92 %", r[1].valor)
    }

    @Test fun agruparRespetaElOrdenDeGrupos() {
        val g = FichaTecnica.agrupar(
            listOf(DatoFicha("Batería", "Nivel", "1"), DatoFicha("Otro", "x", "y"), DatoFicha("Identificación", "Marca", "m"))
        ).map { it.first }
        assertEquals(listOf("Identificación", "Batería", "Otro"), g)
    }
}
