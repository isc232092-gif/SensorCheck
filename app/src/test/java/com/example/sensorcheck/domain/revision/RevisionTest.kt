package com.example.sensorcheck.domain.revision

import com.example.sensorcheck.data.revision.ApiRevisionesHttp
import com.example.sensorcheck.data.revision.RevisionJson
import com.example.sensorcheck.data.revision.RevisionesArchivo
import com.example.sensorcheck.domain.diagnostico.IdPrueba
import com.example.sensorcheck.domain.diagnostico.ResultadoEvaluado
import com.example.sensorcheck.domain.diagnostico.ResultadoPrueba
import com.example.sensorcheck.domain.dispositivo.DatoFicha
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private val DISPOSITIVO = DatosDispositivo("abc123def", "Google", "Pixel 8", "15", 35)
private val FORM = DatosFormulario("SC-0001", "Cliente Demo", "Técnico Uno", "Pantalla rayada", "cliente@ejemplo.com", "5512345678")

private fun revision(
    id: String = "r1",
    folio: String = "SC-0001",
    estado: EstadoSincronizacion = EstadoSincronizacion.PENDIENTE
) = ConstructorRevision.crear(
    id = id,
    formulario = FORM.copy(folio = folio),
    fechaEpochMs = 1_700_000_000_000,
    dispositivo = DISPOSITIVO,
    cola = listOf(IdPrueba.MULTITACTIL, IdPrueba.GPS),
    resultados = mapOf(
        IdPrueba.MULTITACTIL to ResultadoEvaluado(ResultadoPrueba.CORRECTO, listOf("Máximo 5"), "Nada")
    ),
    versionApp = "1.0"
).copy(estado = estado)

class ConstructorRevisionTest {

    @Test fun validar_camposObligatorios() {
        val errores = ConstructorRevision.validar(DatosFormulario("x", "", " ", ""))
        assertEquals(setOf("folio", "cliente", "tecnico", "clienteCorreo", "clienteTelefono"), errores.keys)
        assertTrue(ConstructorRevision.validar(FORM).isEmpty())
    }

    @Test fun crear_soloIncluyeLasPruebasDeLaSesion() {
        val r = revision()
        assertEquals(listOf(IdPrueba.MULTITACTIL, IdPrueba.GPS), r.pruebas.map { it.prueba })
        assertEquals(ResultadoPrueba.CORRECTO, r.pruebas[0].resultado)
        // Prueba de la cola sin resultado: no ejecutada, nunca aprobada
        assertEquals(ResultadoPrueba.NO_EJECUTADO, r.pruebas[1].resultado)
        assertEquals(EstadoSincronizacion.PENDIENTE, r.estado)
    }

    @Test fun validar_correoYTelefonoDelCliente() {
        listOf("ana@", "ana@dominio", "a b@dominio.com", "@dominio.com").forEach {
            assertTrue(it, "clienteCorreo" in ConstructorRevision.validar(FORM.copy(clienteCorreo = it)))
        }
        listOf("ana@gmail.com", "Juan.Perez@hotmail.com", "x_y+1@outlook.com", "ventas@empresa.com.mx", "a@icloud.com").forEach {
            assertTrue(it, ConstructorRevision.validar(FORM.copy(clienteCorreo = it)).isEmpty())
        }
        listOf("123", "55-12a4-5678", "551234567", "55123456789", "+52 (55) 1234-5678").forEach {
            assertTrue(it, "clienteTelefono" in ConstructorRevision.validar(FORM.copy(clienteTelefono = it)))
        }
        assertTrue(ConstructorRevision.validar(FORM.copy(clienteTelefono = "5512345678")).isEmpty())
        val r = ConstructorRevision.crear("r", FORM.copy(clienteCorreo = " Ana@Gmail.com "), 1L, DISPOSITIVO, listOf(IdPrueba.GPS), emptyMap(), "1")
        assertEquals("ana@gmail.com", r.clienteCorreo)
        assertEquals("5512345678", r.clienteTelefono)
    }

    @Test fun nombreDelCliente_hasta50Letras() {
        assertTrue(ConstructorRevision.validar(FORM.copy(cliente = "María José O'Neil-Pérez")).isEmpty())
        assertTrue("cliente" in ConstructorRevision.validar(FORM.copy(cliente = "a".repeat(51))))
        assertTrue("cliente" in ConstructorRevision.validar(FORM.copy(cliente = "Ana123")))
        assertEquals(50, ConstructorRevision.limpiarNombre("b".repeat(80)).length)
        assertEquals("Ana Ruiz", ConstructorRevision.limpiarNombre("Ana  Ruiz7"))
    }

    @Test fun entradaDeTelefonoYCorreo_seLimpiaAlEscribir() {
        assertEquals("5512345678", ConstructorRevision.limpiarTelefono("(55) 1234-5678 99"))
        assertEquals("ana@gmail.com", ConstructorRevision.limpiarCorreo(" Ana @Gmail.com"))
        assertEquals(listOf("ana@hotmail.com"), ConstructorRevision.sugerenciasCorreo("ana@h"))
        assertTrue(ConstructorRevision.sugerenciasCorreo("ana").contains("ana@gmail.com"))
        assertTrue(ConstructorRevision.sugerenciasCorreo("ana@gmail.com").isEmpty())
        assertTrue(ConstructorRevision.sugerenciasCorreo("").isEmpty())
    }

    @Test fun folioSugerido_usaSufijoDelDispositivo() {
        val folio = ConstructorRevision.folioSugerido(1_700_000_000_000, "abc123def")
        assertTrue(folio, folio.matches(Regex("SC-\\d{8}-\\d{6}-3DEF")))
        assertTrue(ConstructorRevision.validar(FORM.copy(folio = folio)).isEmpty())
    }
}

class RevisionJsonTest {

    @Test fun idaYVuelta_conservaTodo() {
        val original = revision().copy(
            intentos = 2, ultimoError = "Sin red", ultimoEnvioEpochMs = 99L,
            dispositivo = DISPOSITIVO.copy(
                marca = "google",
                ficha = listOf(DatoFicha("Batería", "Tecnología", "Li-ion"))
            )
        )
        val copia = RevisionJson.desdeLocal(JSONObject(RevisionJson.aLocal(original).toString()))
        assertEquals(original, copia)
    }

    @Test fun pruebasQueYaNoExisten_seOmitenAlCargar() {
        val original = revision()
        val guardada = RevisionJson.aLocal(original).apply {
            getJSONArray("pruebas").put(
                JSONObject().put("prueba", "PRUEBA_RETIRADA").put("nombre", "Prueba retirada").put("resultado", "CORRECTO")
                    .put("evidencia", org.json.JSONArray()).put("recomendacion", "")
            )
        }
        val r = RevisionJson.desdeLocal(JSONObject(guardada.toString()))
        assertEquals(original.pruebas, r.pruebas)
    }

    @Test fun revisionGuardadaAntesDeLosCamposNuevos_sigueCargando() {
        val antigua = RevisionJson.aLocal(revision()).apply {
            remove("clienteCorreo"); remove("clienteTelefono"); remove("ultimoEnvio")
            getJSONObject("dispositivo").apply { remove("marca"); remove("ficha") }
        }
        val r = RevisionJson.desdeLocal(JSONObject(antigua.toString()))
        assertEquals("", r.clienteCorreo)
        assertEquals("", r.dispositivo.marca)
        assertTrue(r.dispositivo.ficha.isEmpty())
        assertNull(r.ultimoEnvioEpochMs)
    }

    @Test fun cargaIncluyeFechaYHoraDeEnvioSoloAlEnviar() {
        assertFalse(RevisionJson.aCarga(revision()).has("enviada"))
        assertEquals(123L, RevisionJson.aCarga(revision(), enviadaEpochMs = 123L).getLong("enviada"))
    }

    @Test fun cargaAlServidor_noIncluyeEstadoLocal() {
        val carga = RevisionJson.aCarga(revision())
        assertFalse(carga.has("estado"))
        assertFalse(carga.has("intentos"))
        assertEquals(1, carga.getInt("version"))
        assertEquals("Pixel 8", carga.getJSONObject("dispositivo").getString("modelo"))
        assertEquals(2, carga.getJSONArray("pruebas").length())
    }
}

class RevisionesArchivoTest {
    @get:Rule val carpeta = TemporaryFolder()

    @Test fun guardarYReleer_sinDuplicarPorId() = runBlocking {
        val archivo = File(carpeta.root, "revisiones.json")
        val repo = RevisionesArchivo(archivo)
        repo.guardar(revision())
        repo.guardar(revision()) // mismo id
        repo.actualizar("r1") { it.copy(estado = EstadoSincronizacion.SINCRONIZADA) }

        val otra = RevisionesArchivo(archivo)
        otra.cargar()
        assertEquals(1, otra.revisiones.value.size)
        assertEquals(EstadoSincronizacion.SINCRONIZADA, otra.revisiones.value[0].estado)
    }

    @Test fun archivoDanado_seLeeVacio() = runBlocking {
        val archivo = File(carpeta.root, "revisiones.json").apply { writeText("{no es json") }
        val repo = RevisionesArchivo(archivo)
        repo.cargar()
        assertTrue(repo.revisiones.value.isEmpty())
    }
}

class SincronizadorRevisionesTest {
    @get:Rule val carpeta = TemporaryFolder()

    /** Servidor simulado idempotente: guarda por id, como el servicio real. */
    private class ServidorFalso : ApiRevisiones {
        val almacenadas = mutableMapOf<String, Revision>()
        var sinRed = false
        var rechazar: String? = null
        var llamadas = 0
        override suspend fun enviar(revision: Revision): RespuestaEnvio {
            llamadas++
            if (sinRed) return RespuestaEnvio.ErrorTemporal("Sin conexión")
            rechazar?.let { return RespuestaEnvio.Rechazada(it) }
            almacenadas[revision.id] = revision
            return RespuestaEnvio.Aceptada
        }
    }

    private fun repo() = RevisionesArchivo(File(carpeta.root, "r.json"))

    @Test fun sinConexion_seConservaPendienteYLuegoSeEnvia() = runBlocking {
        val repo = repo()
        val servidor = ServidorFalso().apply { sinRed = true }
        repo.guardar(revision("a", "SC-A"))
        repo.guardar(revision("b", "SC-B"))
        val sinc = SincronizadorRevisiones(repo, servidor) { 42L }

        val r1 = sinc.sincronizar()
        assertEquals(ResumenSincronizacion(0, 0, 2), r1)
        assertTrue(repo.revisiones.value.all { it.estado == EstadoSincronizacion.PENDIENTE && it.intentos == 1 })

        servidor.sinRed = false
        val r2 = sinc.sincronizar()
        assertEquals(ResumenSincronizacion(2, 0, 0), r2)
        assertTrue(repo.revisiones.value.all { it.estado == EstadoSincronizacion.SINCRONIZADA })
        assertEquals(42L, repo.revisiones.value[0].sincronizadaEpochMs)
        assertEquals(42L, repo.revisiones.value[0].ultimoEnvioEpochMs)
        assertNull(repo.revisiones.value[0].ultimoError)
    }

    @Test fun sincronizarDosVeces_noReenviaNiDuplica() = runBlocking {
        val repo = repo()
        val servidor = ServidorFalso()
        repo.guardar(revision("a", "SC-A"))
        val sinc = SincronizadorRevisiones(repo, servidor)
        sinc.sincronizar()
        sinc.sincronizar()
        assertEquals(1, servidor.llamadas)
        assertEquals(1, servidor.almacenadas.size)
    }

    @Test fun rechazo_quedaRechazadaConMotivo() = runBlocking {
        val repo = repo()
        val servidor = ServidorFalso().apply { rechazar = "Folio duplicado" }
        repo.guardar(revision("a", "SC-A"))
        val r = SincronizadorRevisiones(repo, servidor).sincronizar()
        assertEquals(1, r.rechazadas)
        assertFalse(r.hayPendientes)
        val guardada = repo.revisiones.value.single()
        assertEquals(EstadoSincronizacion.RECHAZADA, guardada.estado)
        assertEquals("Folio duplicado", guardada.ultimoError)
    }
}

class ApiRevisionesHttpTest {
    @Test fun interpretarRespuestas() {
        assertEquals(RespuestaEnvio.Aceptada, ApiRevisionesHttp.interpretar(201, "{}"))
        assertEquals(RespuestaEnvio.Aceptada, ApiRevisionesHttp.interpretar(200, ""))
        val rechazo = ApiRevisionesHttp.interpretar(422, """{"errores":["folio no válido","cliente vacío"]}""")
        assertEquals(RespuestaEnvio.Rechazada("folio no válido; cliente vacío"), rechazo)
        assertEquals(RespuestaEnvio.Rechazada("Folio ya usado"), ApiRevisionesHttp.interpretar(409, """{"error":"Folio ya usado"}"""))
        assertTrue(ApiRevisionesHttp.interpretar(401, "") is RespuestaEnvio.ErrorTemporal)
        assertTrue(ApiRevisionesHttp.interpretar(503, "<html>") is RespuestaEnvio.ErrorTemporal)
    }
}

/**
 * Contrato Android ↔ servidor: la carga que envía la app debe coincidir
 * exactamente con web/test/fixtures/revision-android.json, el mismo
 * archivo que las pruebas del servidor aceptan como válido.
 */
class ContratoServidorTest {
    @Test fun cargaCoincideConElContratoDelServidor() {
        val contrato = File("../web/test/fixtures/revision-android.json")
        assertTrue("No se encontró ${contrato.absolutePath}", contrato.exists())
        val revision = Revision(
            id = "6f1c2b8e-3d4a-4f5b-9c6d-7e8f90a1b2c3",
            folio = "SC-20261127-101500-3DEF",
            cliente = "Cliente Demostración",
            clienteCorreo = "cliente@ejemplo.com",
            clienteTelefono = "+52 55 1234 5678",
            tecnico = "Técnico Uno",
            observaciones = "Pantalla con rayón leve",
            fechaEpochMs = 1_795_688_100_000,
            dispositivo = DISPOSITIVO.copy(
                marca = "google",
                ficha = listOf(
                    DatoFicha("Identificación", "Marca", "google"),
                    DatoFicha("Batería", "Capacidad estimada", "4500 mAh"),
                    DatoFicha("Procesador", "Núcleos", "9")
                )
            ),
            versionApp = "1.0",
            pruebas = listOf(
                ResultadoRevision(
                    IdPrueba.MULTITACTIL, "Multitáctil", ResultadoPrueba.CORRECTO,
                    listOf(
                        "Contactos simultáneos requeridos: 5",
                        "Máximo de contactos simultáneos detectados: 5",
                        "Tramo más largo con 5 o más contactos: 1000 ms (se exigen 1000 ms)"
                    ),
                    "No se requiere ninguna acción."
                ),
                ResultadoRevision(
                    IdPrueba.GPS, "GPS", ResultadoPrueba.INDETERMINADO,
                    listOf("Ubicación activada: no"),
                    "No hubo evidencia suficiente para decidir. Repite la prueba siguiendo las instrucciones."
                )
            )
        )
        val esperado = JSONObject(contrato.readText(Charsets.UTF_8))
        val generado = RevisionJson.aCarga(revision, enviadaEpochMs = 1_795_688_160_000)
        assertEquals(aNativo(esperado), aNativo(generado))
    }

    /** JSON → mapas/listas de Kotlin para comparar sin depender de JSONObject.similar. */
    private fun aNativo(v: Any?): Any? = when (v) {
        is JSONObject -> v.keys().asSequence().associateWith { aNativo(v.get(it)) }
        is org.json.JSONArray -> List(v.length()) { aNativo(v.get(it)) }
        is Number -> v.toLong()
        else -> v
    }

    @Test fun nombresDelCatalogoCoincidenConElContrato() {
        // Los nombres del contrato son los del catálogo real de la app
        assertEquals("Multitáctil", com.example.sensorcheck.domain.diagnostico.CatalogoPruebas.definicion(IdPrueba.MULTITACTIL).nombre)
        assertEquals("GPS", com.example.sensorcheck.domain.diagnostico.CatalogoPruebas.definicion(IdPrueba.GPS).nombre)
    }

    @Test fun idsDePruebaCoincidenConElServidor() {
        val dominio = File("../web/src/dominio.js").readText(Charsets.UTF_8)
        val bloque = dominio.substringAfter("const PRUEBAS = [").substringBefore("];")
        val servidor = Regex("'([A-Z_]+)'").findAll(bloque).map { it.groupValues[1] }.toList()
        assertEquals(IdPrueba.entries.map { it.name }, servidor)
        val resultados = dominio.substringAfter("const RESULTADOS = {").substringBefore("};")
        ResultadoPrueba.entries.forEach { r ->
            assertTrue("Falta ${r.name} en el servidor", resultados.contains("${r.name}: '${r.etiqueta}'"))
        }
    }
}
