package com.example.sensorcheck.ui.revision

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sensorcheck.data.revision.ConfiguracionServidor
import com.example.sensorcheck.data.revision.ServiciosRevision
import com.example.sensorcheck.domain.revision.EstadoSincronizacion
import com.example.sensorcheck.domain.revision.Revision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Listado de revisiones guardadas, su estado de envío y la configuración del servidor. */
class RevisionesViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ServiciosRevision.repositorio(application)
    private val config = ServiciosRevision.configuracion(application)

    val revisiones: StateFlow<List<Revision>> = repo.revisiones

    private val _configuracion = MutableStateFlow(config.leer())
    val configuracion: StateFlow<ConfiguracionServidor.Datos> = _configuracion.asStateFlow()

    init {
        viewModelScope.launch { repo.cargar() }
    }

    fun guardarConfiguracion(url: String, clave: String) {
        config.guardar(url, clave)
        _configuracion.value = config.leer()
        sincronizarAhora()
    }

    /** Encola el envío; se ejecuta de inmediato si hay red o al recuperarla. */
    fun sincronizarAhora() = ServiciosRevision.programarSincronizacion(getApplication())

    /** Vuelve a poner en cola una revisión rechazada (p. ej. tras corregir la configuración del servidor). */
    fun reintentar(id: String) {
        viewModelScope.launch {
            repo.actualizar(id) { it.copy(estado = EstadoSincronizacion.PENDIENTE, ultimoError = null) }
            sincronizarAhora()
        }
    }
}
