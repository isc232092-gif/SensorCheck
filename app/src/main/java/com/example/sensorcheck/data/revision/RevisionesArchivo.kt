package com.example.sensorcheck.data.revision

import com.example.sensorcheck.domain.revision.Revision
import com.example.sensorcheck.domain.revision.RevisionesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

/**
 * Revisiones en un archivo JSON privado. Cada escritura va a un archivo
 * temporal que luego reemplaza al original, para no dejarlo a medias si
 * el proceso termina durante la escritura.
 */
class RevisionesArchivo(private val archivo: File) : RevisionesRepository {

    private val candado = Mutex()
    private val _revisiones = MutableStateFlow<List<Revision>>(emptyList())
    override val revisiones: StateFlow<List<Revision>> = _revisiones.asStateFlow()
    private var cargado = false

    override suspend fun cargar() = candado.withLock { cargarSinCandado() }

    override suspend fun guardar(revision: Revision) = candado.withLock {
        cargarSinCandado()
        // Mismo id = misma revisión: nunca se duplica localmente
        if (_revisiones.value.any { it.id == revision.id }) return@withLock
        escribir(_revisiones.value + revision)
    }

    override suspend fun actualizar(id: String, cambio: (Revision) -> Revision) = candado.withLock {
        cargarSinCandado()
        escribir(_revisiones.value.map { if (it.id == id) cambio(it) else it })
    }

    private suspend fun cargarSinCandado() {
        if (cargado) return
        _revisiones.value = withContext(Dispatchers.IO) { leer() }
        cargado = true
    }

    private fun leer(): List<Revision> {
        if (!archivo.exists()) return emptyList()
        val texto = runCatching { archivo.readText() }.getOrNull() ?: return emptyList()
        val arreglo = runCatching { JSONArray(texto) }.getOrNull() ?: return emptyList()
        return (0 until arreglo.length()).mapNotNull { i ->
            runCatching { RevisionJson.desdeLocal(arreglo.getJSONObject(i)) }.getOrNull()
        }
    }

    private suspend fun escribir(lista: List<Revision>) {
        withContext(Dispatchers.IO) {
            archivo.parentFile?.mkdirs()
            val temporal = File(archivo.parentFile, archivo.name + ".tmp")
            val json = JSONArray().apply { lista.forEach { put(RevisionJson.aLocal(it)) } }
            temporal.writeText(json.toString())
            if (!temporal.renameTo(archivo)) {
                // En algunos sistemas de archivos renameTo no reemplaza: copia y borra
                temporal.copyTo(archivo, overwrite = true)
                temporal.delete()
            }
        }
        _revisiones.value = lista
    }
}
