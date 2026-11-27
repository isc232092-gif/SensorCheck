package com.example.sensorcheck.domain.diagnostico

import com.example.sensorcheck.domain.diagnostico.AccionTactil.CANCEL
import com.example.sensorcheck.domain.diagnostico.AccionTactil.DOWN
import com.example.sensorcheck.domain.diagnostico.AccionTactil.MOVE
import com.example.sensorcheck.domain.diagnostico.AccionTactil.POINTER_DOWN
import com.example.sensorcheck.domain.diagnostico.AccionTactil.POINTER_UP
import com.example.sensorcheck.domain.diagnostico.AccionTactil.UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Simula la secuencia de MotionEvent que Android entrega al apoyar y
 * levantar dedos: en DOWN/POINTER_DOWN el evento ya incluye el nuevo
 * puntero; en POINTER_UP todavía incluye el que se levanta.
 */
class ValidadorMultitactilTest {

    private class Simulador(val v: ValidadorMultitactil = ValidadorMultitactil()) {
        val dedos = linkedSetOf<Int>()
        var t = 0L

        private fun punteros() = dedos.map { Contacto(it, it * 100f, 200f) }

        fun apoyar(id: Int) {
            dedos += id
            v.procesar(if (dedos.size == 1) DOWN else POINTER_DOWN, id, punteros(), t)
        }

        fun levantar(id: Int) {
            val accion = if (dedos.size == 1) UP else POINTER_UP
            v.procesar(accion, id, punteros(), t) // el evento aún contiene el puntero
            dedos -= id
        }

        fun mover() = v.procesar(MOVE, dedos.first(), punteros(), t)

        fun cancelar() {
            v.procesar(CANCEL, dedos.firstOrNull() ?: 0, punteros(), t)
            dedos.clear()
        }

        fun esperar(ms: Long) {
            t += ms
            v.tick(t)
        }

        fun apoyarVarios(n: Int) = (0 until n).forEach { apoyar(it) }
    }

    @Test
    fun ceroContactos_sinRespuesta() {
        val v = ValidadorMultitactil()
        v.tick(60_000)
        val r = v.evaluar(FinMultitactil.TIEMPO_AGOTADO, declaraCincoOMas = true)
        assertFalse(v.aprobado)
        assertEquals(ResultadoPrueba.SIN_RESPUESTA, r.resultado)
    }

    @Test
    fun deUnoACuatroContactos_nuncaAprueba() {
        for (n in 1..4) {
            val s = Simulador()
            s.apoyarVarios(n)
            s.esperar(5_000)
            s.mover()
            s.esperar(5_000)
            assertEquals(n, s.v.activosAhora)
            assertEquals(n, s.v.maximoSimultaneo)
            assertFalse("No debe aprobar con $n contactos", s.v.aprobado)
            assertEquals(0f, s.v.progreso(s.t))
            val tiempo = s.v.evaluar(FinMultitactil.TIEMPO_AGOTADO, declaraCincoOMas = true)
            assertEquals(ResultadoPrueba.INDETERMINADO, tiempo.resultado)
            val reporte = s.v.evaluar(FinMultitactil.USUARIO_REPORTA_FALLO, declaraCincoOMas = true)
            assertEquals(ResultadoPrueba.FALLO, reporte.resultado)
        }
    }

    @Test
    fun cincoContactosEstables_apruebaTrasElIntervalo() {
        val s = Simulador()
        s.apoyarVarios(5)
        assertEquals(5, s.v.activosAhora)
        s.esperar(999)
        assertFalse(s.v.aprobado)
        s.esperar(1)
        assertTrue(s.v.aprobado)
        val r = s.v.evaluar(FinMultitactil.APROBADA, declaraCincoOMas = true)
        assertEquals(ResultadoPrueba.CORRECTO, r.resultado)
        assertTrue(r.evidencia.any { it.contains("Máximo de contactos simultáneos detectados: 5") })
    }

    @Test
    fun cincoContactosSinTick_apruebaAlMoverDespuesDelIntervalo() {
        val s = Simulador()
        s.apoyarVarios(5)
        s.t += 1_200
        s.mover()
        assertTrue(s.v.aprobado)
    }

    @Test
    fun seisOMasContactos_apruebaYRegistraMaximo() {
        val s = Simulador()
        s.apoyarVarios(7)
        s.esperar(1_000)
        assertTrue(s.v.aprobado)
        assertEquals(7, s.v.maximoSimultaneo)
    }

    @Test
    fun pasarDeCincoASeis_noReiniciaLaEstabilidad() {
        val s = Simulador()
        s.apoyarVarios(5)
        s.esperar(600)
        s.apoyar(5)
        s.esperar(400)
        assertTrue(s.v.aprobado)
        assertEquals(0, s.v.reinicios)
    }

    @Test
    fun levantarUnDedoAntesDeTiempo_reiniciaElContador() {
        val s = Simulador()
        s.apoyarVarios(5)
        s.esperar(800)
        s.levantar(4)
        assertEquals(4, s.v.activosAhora) // POINTER_UP no cuenta el que se levanta
        assertNull(s.v.inicioTramo)
        assertEquals(1, s.v.reinicios)
        s.esperar(800)
        assertFalse(s.v.aprobado)

        s.apoyar(4) // nuevo tramo: necesita otro segundo completo
        s.esperar(800)
        assertFalse(s.v.aprobado)
        s.esperar(200)
        assertTrue(s.v.aprobado)
    }

    @Test
    fun levantamientoNoSeContabilizaComoActivo() {
        val s = Simulador()
        s.apoyarVarios(3)
        s.levantar(1)
        assertEquals(2, s.v.activosAhora)
        assertEquals(listOf(0, 2), s.v.contactos.map { it.id })
        s.levantar(0)
        s.levantar(2) // último: ACTION_UP
        assertEquals(0, s.v.activosAhora)
        assertEquals(3, s.v.maximoSimultaneo)
    }

    @Test
    fun contactosAcumuladosNoSuman() {
        // Cinco dedos de uno en uno, nunca más de dos a la vez
        val s = Simulador()
        for (id in 0 until 5) {
            s.apoyar(id)
            if (id > 0) s.levantar(id - 1)
            s.esperar(500)
        }
        assertEquals(2, s.v.maximoSimultaneo)
        assertFalse(s.v.aprobado)
    }

    @Test
    fun cancelacion_ponaACeroYNoAprueba() {
        val s = Simulador()
        s.apoyarVarios(5)
        s.esperar(500)
        s.cancelar()
        assertEquals(0, s.v.activosAhora)
        assertEquals(1, s.v.cancelaciones)
        s.esperar(2_000)
        assertFalse(s.v.aprobado)
        val r = s.v.evaluar(FinMultitactil.USUARIO_REPORTA_FALLO, declaraCincoOMas = true)
        // Llegó a 5 pero el sistema interrumpió: inconclusa, no avería
        assertEquals(ResultadoPrueba.INDETERMINADO, r.resultado)
        assertTrue(r.evidencia.any { it.contains("canceladas por el sistema: 1") })
    }

    @Test
    fun cancelacionConMenosDeCinco_esInconclusaAunqueElUsuarioReporteFallo() {
        val s = Simulador()
        s.apoyarVarios(3)
        s.cancelar()
        val r = s.v.evaluar(FinMultitactil.USUARIO_REPORTA_FALLO, declaraCincoOMas = true)
        assertEquals(ResultadoPrueba.INDETERMINADO, r.resultado)
    }

    @Test
    fun panelQueNoDeclaraCincoContactos_esInconclusaNoAveria() {
        val s = Simulador()
        s.apoyarVarios(2)
        s.esperar(3_000)
        val r = s.v.evaluar(FinMultitactil.USUARIO_REPORTA_FALLO, declaraCincoOMas = false)
        assertEquals(ResultadoPrueba.INDETERMINADO, r.resultado)
    }

    @Test
    fun aprobacionSeConservaAlLevantarDedos() {
        val s = Simulador()
        s.apoyarVarios(5)
        s.esperar(1_100)
        (0 until 5).forEach { s.levantar(it) }
        assertTrue(s.v.aprobado)
        assertEquals(0, s.v.activosAhora)
        assertEquals(
            ResultadoPrueba.CORRECTO,
            s.v.evaluar(FinMultitactil.APROBADA, declaraCincoOMas = true).resultado
        )
    }

    @Test
    fun progresoAvanzaDuranteElTramo() {
        val s = Simulador()
        s.apoyarVarios(5)
        s.esperar(500)
        assertEquals(0.5f, s.v.progreso(s.t), 0.001f)
    }
}
