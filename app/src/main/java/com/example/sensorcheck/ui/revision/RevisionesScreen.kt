package com.example.sensorcheck.ui.revision

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sensorcheck.domain.diagnostico.ResultadoPrueba
import com.example.sensorcheck.domain.dispositivo.FichaTecnica
import com.example.sensorcheck.domain.revision.ConstructorRevision
import com.example.sensorcheck.domain.revision.DatosFormulario
import com.example.sensorcheck.domain.revision.EstadoSincronizacion
import com.example.sensorcheck.domain.revision.Revision
import com.example.sensorcheck.ui.components.ContenidoPantalla
import com.example.sensorcheck.ui.components.Espaciado
import com.example.sensorcheck.ui.components.EtiquetaEstado
import com.example.sensorcheck.ui.components.TarjetaGrupo
import com.example.sensorcheck.ui.components.TarjetaPrincipal
import com.example.sensorcheck.ui.components.TituloSeccion
import com.example.sensorcheck.ui.diagnostico.ChipResultado
import java.text.DateFormat
import java.util.Date

/**
 * Formulario de registro de una revisión (RF-10) con los resultados de la
 * sesión que acaba de terminar. Se guarda primero en el teléfono.
 */
@Composable
fun NuevaRevisionScreen(
    totalPruebas: Int,
    conteo: Map<ResultadoPrueba, Int>,
    folioSugerido: String,
    tecnicoInicial: String,
    onGuardar: (DatosFormulario) -> Map<String, String>,
    onCancelar: () -> Unit
) {
    // El folio se genera automáticamente y no se puede editar
    val folio by rememberSaveable { mutableStateOf(folioSugerido) }
    var cliente by rememberSaveable { mutableStateOf("") }
    var correo by rememberSaveable { mutableStateOf("") }
    var telefono by rememberSaveable { mutableStateOf("") }
    var tecnico by rememberSaveable { mutableStateOf(tecnicoInicial) }
    var observaciones by rememberSaveable { mutableStateOf("") }
    var errores by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    ContenidoPantalla {
        item(key = "volver") { BotonVolver("Volver al resumen", onCancelar) }
        item(key = "cabecera") {
            TarjetaPrincipal(
                icono = Icons.Outlined.FactCheck,
                etiqueta = "Registrar revisión",
                titulo = "$totalPruebas pruebas en esta revisión",
                subtitulo = ResultadoPrueba.entries.mapNotNull { r -> conteo[r]?.let { "${r.etiqueta}: $it" } }
                    .joinToString(" · ")
            )
        }
        item(key = "aviso") {
            Text(
                "Solo se registran las pruebas ejecutadas en esta sesión. La revisión se guarda en el " +
                    "teléfono y se envía al servidor cuando haya conexión.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        item(key = "campos") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = folio,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Folio de revisión") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    isError = errores["folio"] != null,
                    supportingText = { Text(errores["folio"] ?: "Generado automáticamente; no se puede editar") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TituloSeccion("Datos del cliente")
                Campo(
                    "Nombre del cliente", cliente, errores["cliente"], Icons.Outlined.Person,
                    KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                    ayuda = "${cliente.length} / ${ConstructorRevision.MAX_NOMBRE_CLIENTE} letras"
                ) { cliente = ConstructorRevision.limpiarNombre(it) }
                Campo(
                    "Correo del cliente", correo, errores["clienteCorreo"], Icons.Outlined.Email,
                    KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    ayuda = "Ej.: nombre@gmail.com, nombre@hotmail.com o cualquier otro dominio"
                ) { correo = ConstructorRevision.limpiarCorreo(it) }
                val sugerencias = ConstructorRevision.sugerenciasCorreo(correo)
                if (sugerencias.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        sugerencias.forEach { s ->
                            SuggestionChip(onClick = { correo = s }, label = { Text("@" + s.substringAfter('@')) })
                        }
                    }
                }
                Campo(
                    "Número del cliente", telefono, errores["clienteTelefono"], Icons.Outlined.Phone,
                    KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    ayuda = "${telefono.length} / ${ConstructorRevision.DIGITOS_TELEFONO} dígitos"
                ) { telefono = ConstructorRevision.limpiarTelefono(it) }
                TituloSeccion("Revisión")
                Campo("Técnico responsable", tecnico, errores["tecnico"]) { tecnico = it }
                OutlinedTextField(
                    value = observaciones,
                    onValueChange = { observaciones = it.take(ConstructorRevision.MAX_OBSERVACIONES) },
                    label = { Text("Observaciones (opcional)") },
                    isError = errores["observaciones"] != null,
                    supportingText = { Text(errores["observaciones"] ?: "${observaciones.length} / ${ConstructorRevision.MAX_OBSERVACIONES}") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item(key = "guardar") {
            Button(
                onClick = { errores = onGuardar(DatosFormulario(folio, cliente, tecnico, observaciones, correo, telefono)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) { Text("Guardar revisión") }
        }
    }
}

@Composable
private fun Campo(
    etiqueta: String,
    valor: String,
    error: String?,
    icono: ImageVector? = null,
    teclado: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
    ayuda: String? = null,
    onCambio: (String) -> Unit
) {
    OutlinedTextField(
        value = valor,
        onValueChange = { onCambio(it.take(ConstructorRevision.MAX_TEXTO_CORTO)) },
        label = { Text(etiqueta) },
        leadingIcon = icono?.let { { Icon(it, contentDescription = null) } },
        isError = error != null,
        supportingText = (error ?: ayuda)?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = teclado,
        // El mensaje de error aparece y desaparece suavemente
        modifier = Modifier.fillMaxWidth().animateContentSize()
    )
}

@Composable
private fun BotonVolver(texto: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 4.dp)) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(texto)
    }
}

/** Revisiones guardadas en el teléfono con su estado de sincronización (RF-12). */
@Composable
fun RevisionesScreen(onVolver: () -> Unit, vm: RevisionesViewModel = viewModel()) {
    val revisiones by vm.revisiones.collectAsStateWithLifecycle()
    val cfg by vm.configuracion.collectAsStateWithLifecycle()
    var editarServidor by rememberSaveable { mutableStateOf(false) }
    val pendientes = revisiones.count { it.estado == EstadoSincronizacion.PENDIENTE }
    val ordenadas = remember(revisiones) { revisiones.sortedByDescending { it.fechaEpochMs } }

    ContenidoPantalla {
        item(key = "volver") { BotonVolver("Todas las pruebas", onVolver) }
        item(key = "cabecera") {
            TarjetaPrincipal(
                icono = if (pendientes == 0) Icons.Outlined.CloudDone else Icons.Outlined.CloudSync,
                etiqueta = "Revisiones registradas",
                titulo = "${revisiones.size} revisiones",
                subtitulo = if (pendientes == 0) "Todo sincronizado" else "$pendientes pendientes de envío"
            )
        }
        if (pendientes > 0) {
            item(key = "aviso_pendientes") {
                Text(
                    "Las revisiones pendientes están guardadas en el teléfono. Si no hay internet, se enviarán " +
                        "todas automáticamente en cuanto vuelva la conexión, aunque cierres la app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
        item(key = "acciones") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = vm::sincronizarAhora,
                    enabled = pendientes > 0,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) {
                    Icon(Icons.Outlined.Sync, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Sincronizar ahora")
                }
                OutlinedButton(
                    onClick = { editarServidor = !editarServidor },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text(if (editarServidor) "Ocultar configuración del servidor" else "Configurar servidor") }
            }
        }
        if (editarServidor) {
            item(key = "servidor") {
                ConfiguracionServidorTarjeta(cfg.url, cfg.clave) { url, clave ->
                    vm.guardarConfiguracion(url, clave)
                    editarServidor = false
                }
            }
        } else if (cfg.clave.isBlank()) {
            item(key = "sin_clave") {
                Text(
                    "Falta la clave del dispositivo: las revisiones se conservan en el teléfono hasta configurarla.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
        if (ordenadas.isEmpty()) {
            item(key = "vacio") {
                Text(
                    "Aún no hay revisiones. Ejecuta un diagnóstico y pulsa «Registrar revisión» en el resumen.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        } else {
            item(key = "t_lista") { TituloSeccion("Historial local") }
            ordenadas.forEachIndexed { i, r ->
                item(key = r.id) { EntradaAnimada(i) { TarjetaRevision(r, onReintentar = { vm.reintentar(r.id) }) } }
            }
        }
    }
}

@Composable
private fun ConfiguracionServidorTarjeta(urlInicial: String, claveInicial: String, onGuardar: (String, String) -> Unit) {
    var url by rememberSaveable { mutableStateOf(urlInicial) }
    var clave by rememberSaveable { mutableStateOf(claveInicial) }
    TarjetaGrupo {
        Column(Modifier.padding(Espaciado.InternoTarjeta), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = url, onValueChange = { url = it },
                label = { Text("Dirección del servidor") },
                supportingText = { Text("Predeterminado: https://sensorcheck-web-production.up.railway.app") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = clave, onValueChange = { clave = it },
                label = { Text("Clave del dispositivo") },
                supportingText = { Text("La proporciona el administrador de la plataforma web") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = { onGuardar(url, clave) }, modifier = Modifier.fillMaxWidth()) { Text("Guardar y sincronizar") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TarjetaRevision(r: Revision, onReintentar: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val formato = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM) }
    val fecha = remember(r.fechaEpochMs) { formato.format(Date(r.fechaEpochMs)) }
    var abierta by rememberSaveable(r.id) { mutableStateOf(false) }
    val giro by animateFloatAsState(if (abierta) 180f else 0f, tween(250), label = "flecha")
    val (fondo, tinta) = when (r.estado) {
        EstadoSincronizacion.SINCRONIZADA -> c.primaryContainer to c.onPrimaryContainer
        EstadoSincronizacion.PENDIENTE -> c.tertiaryContainer to c.onTertiaryContainer
        EstadoSincronizacion.RECHAZADA -> c.errorContainer to c.onErrorContainer
    }
    TarjetaGrupo {
        Column(
            Modifier.padding(Espaciado.InternoTarjeta).animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    when (r.estado) {
                        EstadoSincronizacion.SINCRONIZADA -> Icons.Outlined.CloudDone
                        EstadoSincronizacion.PENDIENTE -> Icons.Outlined.CloudOff
                        EstadoSincronizacion.RECHAZADA -> Icons.Outlined.ErrorOutline
                    },
                    contentDescription = null, tint = c.primary, modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(Espaciado.InternoTarjeta))
                Text(r.folio, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                EtiquetaEstado(r.estado.etiqueta, fondo, tinta)
            }
            Text(r.cliente, style = MaterialTheme.typography.titleSmall)
            if (r.clienteCorreo.isNotBlank() || r.clienteTelefono.isNotBlank()) {
                Text(
                    listOf(r.clienteCorreo, r.clienteTelefono).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant
                )
            }
            Text("Técnico: ${r.tecnico}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            val marca = r.dispositivo.marca.ifBlank { r.dispositivo.fabricante }.replaceFirstChar { it.titlecase() }
            Text(
                "$marca · ${r.dispositivo.modelo} · Android ${r.dispositivo.versionAndroid}",
                style = MaterialTheme.typography.bodyMedium
            )
            LineaFecha("Registrada", fecha)
            r.ultimoEnvioEpochMs?.let {
                LineaFecha(if (r.estado == EstadoSincronizacion.SINCRONIZADA) "Enviada" else "Último intento de envío", formato.format(Date(it)))
            }
            r.sincronizadaEpochMs?.let { LineaFecha("Confirmada por el servidor", formato.format(Date(it))) }
            val conteo = r.pruebas.groupingBy { it.resultado }.eachCount()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ResultadoPrueba.entries.filter { it in conteo }.forEach { res ->
                    ChipResultado(res)
                    Text("${conteo[res]}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically))
                }
            }
            r.ultimoError?.let {
                Text(
                    (if (r.estado == EstadoSincronizacion.RECHAZADA) "Motivo: " else "Último intento: ") + it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (r.estado == EstadoSincronizacion.RECHAZADA) c.error else c.onSurfaceVariant
                )
            }
            if (r.estado == EstadoSincronizacion.RECHAZADA) {
                TextButton(onClick = onReintentar) { Text("Reintentar envío") }
            }
            val ficha = r.dispositivo.ficha
            if (ficha.isNotEmpty()) {
                TextButton(onClick = { abierta = !abierta }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(if (abierta) "Ocultar ficha del teléfono" else "Ficha del teléfono")
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.rotate(giro))
                }
                AnimatedVisibility(
                    visible = abierta,
                    enter = expandVertically(tween(300)) + fadeIn(tween(300)),
                    exit = shrinkVertically(tween(250)) + fadeOut(tween(200))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FichaTecnica.agrupar(ficha).forEach { (grupo, datos) ->
                            Text(grupo, style = MaterialTheme.typography.labelLarge, color = c.primary)
                            datos.forEach { d ->
                                Row(Modifier.fillMaxWidth()) {
                                    Text(d.nombre, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.weight(0.45f))
                                    Text(d.valor, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.55f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LineaFecha(etiqueta: String, valor: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text("$etiqueta: $valor", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Las tarjetas entran deslizándose, escalonadas según su posición (solo la primera vez). */
@Composable
private fun EntradaAnimada(indice: Int, contenido: @Composable () -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(300, delayMillis = (indice * 60).coerceAtMost(300))) +
            slideInVertically(tween(300, delayMillis = (indice * 60).coerceAtMost(300))) { it / 4 }
    ) { contenido() }
}
