package com.example.sensorcheck.ui.diagnostico

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sensorcheck.data.device.AndroidCameraRepository
import android.os.Build
import com.example.sensorcheck.data.device.LectorFichaTecnica
import com.example.sensorcheck.data.revision.ServiciosRevision
import com.example.sensorcheck.domain.revision.ConstructorRevision
import com.example.sensorcheck.domain.revision.DatosDispositivo
import com.example.sensorcheck.domain.revision.DatosFormulario
import com.example.sensorcheck.domain.revision.EstadoSincronizacion
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.example.sensorcheck.data.diagnostico.AndroidCompatibilidadPruebas
import com.example.sensorcheck.data.diagnostico.HistorialDiagnosticoArchivo
import com.example.sensorcheck.data.diagnostico.SesionPausadaArchivo
import com.example.sensorcheck.domain.diagnostico.SesionPausada
import com.example.sensorcheck.data.sensors.AndroidSensorRepository
import com.example.sensorcheck.domain.diagnostico.CatalogoPruebas
import com.example.sensorcheck.domain.diagnostico.Compatibilidad
import com.example.sensorcheck.domain.diagnostico.DefinicionPrueba
import com.example.sensorcheck.domain.diagnostico.IdPrueba
import com.example.sensorcheck.domain.diagnostico.RegistroDiagnostico
import com.example.sensorcheck.domain.diagnostico.ResultadoEvaluado
import com.example.sensorcheck.domain.diagnostico.SesionDiagnostico
import com.example.sensorcheck.domain.diagnostico.ultimoResultado
import com.example.sensorcheck.domain.repository.CameraRepository
import com.example.sensorcheck.domain.repository.CompatibilidadPruebasRepository
import com.example.sensorcheck.domain.repository.HistorialDiagnosticoRepository
import com.example.sensorcheck.domain.repository.SensorRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Prueba del catálogo con su compatibilidad real y su último resultado. */
data class ElementoPrueba(
    val definicion: DefinicionPrueba,
    val compatibilidad: Compatibilidad,
    val ultimo: RegistroDiagnostico?
) {
    val ejecutable: Boolean get() = definicion.implementada && compatibilidad is Compatibilidad.Compatible
}

sealed interface PantallaDiagnostico {
    data object Inicio : PantallaDiagnostico
    data class Individual(val id: IdPrueba) : PantallaDiagnostico
    data object Asistente : PantallaDiagnostico
    /** Formulario para registrar como revisión la sesión terminada. */
    data object NuevaRevision : PantallaDiagnostico
    /** Revisiones guardadas y su estado de sincronización. */
    data object Revisiones : PantallaDiagnostico
}

/**
 * Controlador del módulo Diagnóstico (GRASP: Controlador y Creador).
 * Las pruebas se ejecutan de una en una; cada resultado se añade al historial.
 */
class DiagnosticoViewModel(application: Application) : AndroidViewModel(application) {

    /** Repositorio de sensores compartido con los ejecutores (sin duplicar SensorManager). */
    val sensores: SensorRepository = AndroidSensorRepository(application)
    /** Repositorio de cámaras compartido con las pruebas de cámara y flash. */
    val camaras: CameraRepository = AndroidCameraRepository(application)
    private val compatibilidad: CompatibilidadPruebasRepository =
        AndroidCompatibilidadPruebas(application, sensores, camaras)
    private val historial: HistorialDiagnosticoRepository = HistorialDiagnosticoArchivo(application)

    private val _elementos = MutableStateFlow<List<ElementoPrueba>?>(null)
    val elementos: StateFlow<List<ElementoPrueba>?> = _elementos.asStateFlow()

    private val _pantalla = MutableStateFlow<PantallaDiagnostico>(PantallaDiagnostico.Inicio)
    val pantalla: StateFlow<PantallaDiagnostico> = _pantalla.asStateFlow()

    private val _sesion = MutableStateFlow<SesionDiagnostico?>(null)
    val sesion: StateFlow<SesionDiagnostico?> = _sesion.asStateFlow()

    /** Resultado de la ejecución en curso (se muestra hasta Repetir o Continuar). */
    private val _resultado = MutableStateFlow<ResultadoEvaluado?>(null)
    val resultado: StateFlow<ResultadoEvaluado?> = _resultado.asStateFlow()

    private val _seleccion = MutableStateFlow<Set<IdPrueba>?>(null)
    /** null = modo selección desactivado. */
    val seleccion: StateFlow<Set<IdPrueba>?> = _seleccion.asStateFlow()

    var contactosDeclarados = 1
        private set

    private val pausas = SesionPausadaArchivo(application)
    private val _pausada = MutableStateFlow<SesionPausada?>(null)
    /** Diagnóstico detenido a mitad (pausado o interrumpido al cerrar la app). */
    val pausada: StateFlow<SesionPausada?> = _pausada.asStateFlow()

    private val revisiones = ServiciosRevision.repositorio(application)
    private val configServidor = ServiciosRevision.configuracion(application)
    val dispositivoActual: DatosDispositivo by lazy { ServiciosRevision.dispositivoActual(application) }

    /** Sesiones ya registradas como revisión: evita registrar dos veces la misma. */
    private val _sesionesRegistradas = MutableStateFlow<Set<String>>(emptySet())
    val sesionesRegistradas: StateFlow<Set<String>> = _sesionesRegistradas.asStateFlow()

    /** Revisiones que aún no llegan al servidor (para el aviso en el inicio). */
    val pendientesEnvio: StateFlow<Int> = revisiones.revisiones
        .map { l -> l.count { it.estado == EstadoSincronizacion.PENDIENTE } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    init {
        cargar()
    }

    fun cargar() {
        viewModelScope.launch { revisiones.cargar() }
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) { pausas.leer() }
            if (_sesion.value == null) _pausada.value = p
        }
        viewModelScope.launch {
            val (compat, registros) = withContext(Dispatchers.Default) {
                contactosDeclarados = compatibilidad.contactosDeclarados()
                CatalogoPruebas.pruebas.associate { it.id to compatibilidad.compatibilidad(it.id) } to
                    runCatching { historial.leerTodos() }.getOrDefault(emptyList())
            }
            _elementos.value = CatalogoPruebas.pruebas.map {
                ElementoPrueba(it, compat.getValue(it.id), ultimoResultado(registros, it.id))
            }
        }
    }

    fun elemento(id: IdPrueba): ElementoPrueba? = _elementos.value?.firstOrNull { it.definicion.id == id }

    // ---- Navegación ----

    fun abrirPrueba(id: IdPrueba) {
        _resultado.value = null
        _pantalla.value = PantallaDiagnostico.Individual(id)
    }

    fun volverAlInicio() {
        // Salir o finalizar un diagnóstico en curso descarta su progreso guardado
        if (_sesion.value != null) descartarPausa()
        _resultado.value = null
        _sesion.value = null
        _pantalla.value = PantallaDiagnostico.Inicio
    }

    // ---- Pausa ----

    /**
     * Detiene el diagnóstico guiado y lo guarda en el teléfono. Si la prueba
     * actual ya tiene resultado se conserva; si estaba en curso, no se registra
     * y al reanudar se vuelve a empezar esa misma prueba.
     */
    fun pausarSesion() {
        var s = _sesion.value ?: return
        _resultado.value?.let { s = s.registrar(it) }
        _resultado.value = null
        _sesion.value = null
        if (s.terminada) {
            _sesion.value = s
            _pantalla.value = PantallaDiagnostico.Asistente
            return
        }
        val p = SesionPausada(s, System.currentTimeMillis())
        _pausada.value = p
        viewModelScope.launch(Dispatchers.IO) { pausas.guardar(p) }
        _pantalla.value = PantallaDiagnostico.Inicio
    }

    fun reanudarSesion() {
        val p = _pausada.value ?: return
        _pausada.value = null
        _resultado.value = null
        _sesion.value = p.sesion
        _pantalla.value = PantallaDiagnostico.Asistente
    }

    fun descartarPausa() {
        _pausada.value = null
        viewModelScope.launch(Dispatchers.IO) { pausas.borrar() }
    }

    /** Guarda el avance tras cada prueba: si se cierra la app, se puede reanudar. */
    private fun guardarAvance(s: SesionDiagnostico) {
        viewModelScope.launch(Dispatchers.IO) {
            if (s.terminada) pausas.borrar() else pausas.guardar(SesionPausada(s, System.currentTimeMillis()))
        }
    }

    // ---- Revisiones (RF-10, RF-12) ----

    fun abrirRevisiones() {
        _pantalla.value = PantallaDiagnostico.Revisiones
    }

    fun abrirRegistroRevision() {
        val s = _sesion.value ?: return
        if (!s.terminada || s.id in _sesionesRegistradas.value) return
        _pantalla.value = PantallaDiagnostico.NuevaRevision
    }

    /** Vuelve del formulario al resumen de la sesión. */
    fun cancelarRegistroRevision() {
        _pantalla.value = if (_sesion.value != null) PantallaDiagnostico.Asistente else PantallaDiagnostico.Inicio
    }

    fun folioSugerido(): String = ConstructorRevision.folioSugerido(System.currentTimeMillis(), dispositivoActual.id)

    fun tecnicoRecordado(): String = configServidor.leer().tecnico

    private fun dispositivoConFicha(): DatosDispositivo {
        val base = dispositivoActual
        val ficha = runCatching { LectorFichaTecnica(getApplication()).leer() }.getOrDefault(emptyList())
        return base.copy(
            marca = Build.BRAND.orEmpty(),
            ficha = ficha
        )
    }

    /**
     * Guarda la sesión terminada como revisión (primero en el teléfono) y
     * programa su envío. @return errores de validación por campo.
     */
    fun registrarRevision(formulario: DatosFormulario): Map<String, String> {
        val errores = ConstructorRevision.validar(formulario)
        if (errores.isNotEmpty()) return errores
        val s = _sesion.value ?: return mapOf("folio" to "No hay una sesión de diagnóstico terminada")
        if (s.id in _sesionesRegistradas.value) return emptyMap()
        val existe = revisiones.revisiones.value.any { it.folio.equals(formulario.folio.trim(), ignoreCase = true) }
        if (existe) return mapOf("folio" to "Ya hay una revisión con este folio en el teléfono")

        val fecha = System.currentTimeMillis()
        _sesionesRegistradas.value = _sesionesRegistradas.value + s.id
        configServidor.recordarTecnico(formulario.tecnico)
        viewModelScope.launch {
            // Ficha técnica completa en el momento de la revisión
            val dispositivo = withContext(Dispatchers.Default) { dispositivoConFicha() }
            val revision = ConstructorRevision.crear(
                id = UUID.randomUUID().toString(),
                formulario = formulario,
                fechaEpochMs = fecha,
                dispositivo = dispositivo,
                cola = s.cola,
                resultados = s.resultados,
                versionApp = ServiciosRevision.versionApp(getApplication())
            )
            revisiones.guardar(revision)
            ServiciosRevision.programarSincronizacion(getApplication())
        }
        _pantalla.value = PantallaDiagnostico.Revisiones
        return emptyMap()
    }

    // ---- Selección individual ----

    fun alternarModoSeleccion() {
        _seleccion.value = if (_seleccion.value == null) emptySet() else null
    }

    fun alternarSeleccion(id: IdPrueba) {
        val actual = _seleccion.value ?: return
        _seleccion.value = if (id in actual) actual - id else actual + id
    }

    // ---- Diagnóstico guiado ----

    fun iniciarCompleto() = iniciarSesion(CatalogoPruebas.pruebas.map { it.id })

    fun iniciarSeleccionadas() {
        val ids = _seleccion.value.orEmpty()
        _seleccion.value = null
        iniciarSesion(ids)
    }

    fun repetirPendientes() {
        val anterior = _sesion.value ?: return
        iniciarSesion(anterior.paraRepetir())
    }

    private fun iniciarSesion(ids: Collection<IdPrueba>) {
        val sesion = SesionDiagnostico.crear(UUID.randomUUID().toString(), ids) { id ->
            elemento(id)?.ejecutable == true
        }
        if (sesion.cola.isEmpty()) return
        descartarPausa()
        _resultado.value = null
        _sesion.value = sesion
        _pantalla.value = PantallaDiagnostico.Asistente
    }

    /** Guarda cada ejecución (incluidas canceladas) como un registro nuevo. */
    fun guardar(id: IdPrueba, evaluado: ResultadoEvaluado) {
        _resultado.value = evaluado
        val registro = RegistroDiagnostico(
            id = UUID.randomUUID().toString(),
            sesionId = _sesion.value?.id,
            fechaEpochMs = System.currentTimeMillis(),
            dispositivo = historial.dispositivo(),
            prueba = id,
            resultado = evaluado.resultado,
            evidencia = evaluado.evidencia,
            recomendacion = evaluado.recomendacion
        )
        viewModelScope.launch {
            runCatching { historial.guardar(registro) }
            actualizarUltimo(registro)
        }
    }

    fun repetir() {
        _resultado.value = null
    }

    /** Continúa con la siguiente prueba usando el último resultado mostrado. */
    fun continuarAsistente() {
        val sesion = _sesion.value ?: return
        val evaluado = _resultado.value ?: return
        _resultado.value = null
        val siguiente = sesion.registrar(evaluado)
        _sesion.value = siguiente
        guardarAvance(siguiente)
    }

    fun omitirActual() {
        val sesion = _sesion.value ?: return
        val id = sesion.actual ?: return
        guardar(id, CatalogoPruebas.noEjecutada(id, "Omitida por el usuario"))
        continuarAsistente()
    }

    private fun actualizarUltimo(registro: RegistroDiagnostico) {
        val lista = _elementos.value ?: return
        _elementos.value = lista.map {
            if (it.definicion.id == registro.prueba) {
                it.copy(ultimo = ultimoResultado(listOfNotNull(it.ultimo, registro), registro.prueba))
            } else it
        }
    }
}
