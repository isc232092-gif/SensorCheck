package com.example.sensorcheck.ui.diagnostico.ejecutores

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ElectricBolt
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.sensorcheck.data.diagnostico.EventoBle
import com.example.sensorcheck.data.diagnostico.EventoGps
import com.example.sensorcheck.data.diagnostico.bluetoothActivado
import com.example.sensorcheck.data.diagnostico.escanearBle
import com.example.sensorcheck.data.diagnostico.escucharGps
import com.example.sensorcheck.data.device.LectorBateria
import com.example.sensorcheck.data.device.aLectura
import com.example.sensorcheck.data.diagnostico.AvancePrueba
import com.example.sensorcheck.data.diagnostico.leerWifi
import com.example.sensorcheck.data.diagnostico.probarAlmacenamiento
import com.example.sensorcheck.data.diagnostico.probarRam
import com.example.sensorcheck.data.diagnostico.ubicacionActivada
import com.example.sensorcheck.domain.diagnostico.EvaluadorAlmacenamiento
import com.example.sensorcheck.domain.diagnostico.EvaluadorBateria
import com.example.sensorcheck.domain.diagnostico.EvaluadorBotones
import com.example.sensorcheck.domain.diagnostico.EvaluadorConectividad
import com.example.sensorcheck.domain.diagnostico.EvaluadorRam
import com.example.sensorcheck.domain.diagnostico.LecturaBateria
import com.example.sensorcheck.domain.dispositivo.CalculosBateria
import com.example.sensorcheck.domain.dispositivo.EstadoCargaBateria
import com.example.sensorcheck.ui.components.IndicadorEnVivo
import com.example.sensorcheck.ui.components.MedidorCircular
import com.example.sensorcheck.ui.components.Metrica
import com.example.sensorcheck.ui.components.PanelAvance
import com.example.sensorcheck.ui.components.RejillaMetricas
import java.util.Locale
import kotlinx.coroutines.delay

/** Cuenta atrás que solo avanza con la app en primer plano. */
@Composable
private fun cuentaAtras(segundos: Int, alTerminar: () -> Unit): Int {
    var restante by remember { mutableIntStateOf(segundos) }
    val ciclo = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        ciclo.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (restante > 0) {
                delay(1_000)
                restante--
            }
            alTerminar()
        }
    }
    return restante
}

@Composable
private fun FilaEstado(texto: String, cumplido: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (cumplido) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = if (cumplido) "Sí" else "No",
            tint = if (cumplido) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(texto, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun abrirAjustes(contexto: Context, accion: String) =
    runCatching { contexto.startActivity(Intent(accion).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

// ---------------- Wi-Fi ----------------

@Composable
fun PruebaWifi(ctx: ContextoEjecucion) {
    val contexto = LocalContext.current
    var estado by remember { mutableStateOf(leerWifi(contexto)) }
    fun evaluar(reporta: Boolean) = ctx.terminar(
        EvaluadorConectividad.wifi(estado.activado, estado.conectado, estado.validado, estado.rssiDbm, reporta)
    )
    LaunchedEffect(Unit) {
        while (true) {
            estado = leerWifi(contexto)
            if (estado.conectado) {
                delay(1_500) // da tiempo a que Android valide el acceso a internet
                estado = leerWifi(contexto)
                evaluar(false)
            }
            delay(1_000)
        }
    }
    val restante = cuentaAtras(90) { evaluar(false) }

    MarcoPrueba(onCancelar = ctx::cancelar, opcionFallo = "No logro conectarme", onFallo = { evaluar(true) }) {
        ColumnaPrueba(ctx) {
            FilaEstado("Wi-Fi activado", estado.activado)
            FilaEstado("Conectado a una red Wi-Fi", estado.conectado)
            Button(
                onClick = {
                    abrirAjustes(
                        contexto,
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
                    )
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text("Abrir ajustes de Wi-Fi") }
            Text("Tiempo restante: $restante s", style = MaterialTheme.typography.labelLarge)
            OutlinedButton(onClick = { evaluar(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("No logro conectarme a una red conocida")
            }
        }
    }
}

// ---------------- Bluetooth ----------------

@Composable
fun PruebaBluetooth(ctx: ContextoEjecucion) {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    var activado by remember { mutableStateOf(bluetoothActivado(contexto) == true) }
    var encontrados by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    fun evaluar(reporta: Boolean) = ctx.terminar(EvaluadorConectividad.bluetooth(activado, encontrados, error, reporta))

    LaunchedEffect(Unit) {
        while (!activado) {
            delay(1_000)
            activado = bluetoothActivado(contexto) == true
        }
    }
    if (activado) {
        LaunchedEffect(Unit) {
            ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
                escanearBle(contexto).collect { e ->
                    when (e) {
                        is EventoBle.Encontrados -> {
                            encontrados = e.total
                            evaluar(false)
                        }
                        is EventoBle.Fallo -> error = e.mensaje
                    }
                }
            }
        }
    }
    val restante = cuentaAtras(45) { evaluar(false) }

    MarcoPrueba(onCancelar = ctx::cancelar, opcionFallo = "Hay dispositivos cerca y no los encuentra", onFallo = { evaluar(true) }) {
        ColumnaPrueba(ctx) {
            FilaEstado("Bluetooth activado", activado)
            if (!activado) {
                Button(
                    onClick = { abrirAjustes(contexto, Settings.ACTION_BLUETOOTH_SETTINGS) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) { Text("Abrir ajustes de Bluetooth") }
            } else {
                Text("Buscando dispositivos Bluetooth cercanos…", style = MaterialTheme.typography.bodyLarge)
                LinearProgressIndicator(Modifier.fillMaxWidth())
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && !ubicacionActivada(contexto)) {
                    Text(
                        "En esta versión de Android la ubicación debe estar activada para encontrar dispositivos.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Text("Tiempo restante: $restante s", style = MaterialTheme.typography.labelLarge)
            OutlinedButton(onClick = { evaluar(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Hay dispositivos cerca y no los encuentra")
            }
        }
    }
}

// ---------------- GPS ----------------

@Composable
fun PruebaGps(ctx: ContextoEjecucion) {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    var activado by remember { mutableStateOf(ubicacionActivada(contexto)) }
    var vistos by remember { mutableIntStateOf(0) }
    var enUso by remember { mutableIntStateOf(0) }
    fun evaluar(reporta: Boolean, posicion: Boolean = false, precision: Float? = null, motivo: String? = null) =
        ctx.terminar(EvaluadorConectividad.gps(activado, vistos, enUso, posicion, precision, reporta, motivo))

    LaunchedEffect(Unit) {
        while (!activado) {
            delay(1_000)
            activado = ubicacionActivada(contexto)
        }
    }
    if (activado) {
        LaunchedEffect(Unit) {
            ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
                escucharGps(contexto).collect { e ->
                    when (e) {
                        is EventoGps.Satelites -> {
                            vistos = maxOf(vistos, e.vistos)
                            enUso = maxOf(enUso, e.enUso)
                        }
                        is EventoGps.Posicion -> evaluar(false, posicion = true, precision = e.precisionM.takeIf { it.isFinite() })
                        is EventoGps.Fallo -> evaluar(false, motivo = e.mensaje)
                    }
                }
            }
        }
    }
    val restante = cuentaAtras(120) { evaluar(false) }

    MarcoPrueba(onCancelar = ctx::cancelar, opcionFallo = "Estoy al aire libre y no hay señal", onFallo = { evaluar(true) }) {
        ColumnaPrueba(ctx) {
            FilaEstado("Ubicación activada", activado)
            if (!activado) {
                Button(
                    onClick = { abrirAjustes(contexto, Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) { Text("Abrir ajustes de ubicación") }
            } else {
                Text("Satélites visibles: $vistos · en uso: $enUso", style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    "La posición no se guarda; solo se registra su precisión.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("Tiempo restante: $restante s", style = MaterialTheme.typography.labelLarge)
            OutlinedButton(onClick = { evaluar(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Estoy al aire libre y no hay señal")
            }
        }
    }
}

// ---------------- Batería ----------------

/**
 * Lee la batería en vivo (aviso del sistema + sondeo cada segundo, porque la
 * corriente cambia sin que Android emita aviso) y detecta la carga sola.
 */
@Composable
fun PruebaBateria(ctx: ContextoEjecucion) {
    val contexto = LocalContext.current
    var estado by remember { mutableStateOf(LectorBateria.leer(contexto)) }
    val inicial = remember { estado }
    val yaConectada = remember { inicial?.aLectura(null)?.conectada == true }

    DisposableEffect(Unit) {
        val receptor = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                estado = LectorBateria.desde(c, i)
            }
        }
        ContextCompat.registerReceiver(contexto, receptor, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { contexto.unregisterReceiver(receptor) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            LectorBateria.leer(contexto)?.let { estado = it }
        }
    }

    fun evaluar(carga: Boolean?) {
        val l = (estado ?: inicial)?.aLectura(inicial?.porcentaje)
            ?: LecturaBateria(null, EvaluadorBateria.SALUD_DESCONOCIDA, null, null, false)
        val r = EvaluadorBateria.evaluar(l, carga)
        ctx.terminar(if (yaConectada) r.copy(evidencia = r.evidencia + "El cargador ya estaba conectado al iniciar") else r)
    }
    val cargando = estado?.aLectura(null)?.conectada == true
    LaunchedEffect(cargando) {
        if (cargando) {
            // Unos segundos para registrar la corriente de carga en la evidencia
            delay(3_000)
            evaluar(true)
        }
    }

    MarcoPrueba(onCancelar = ctx::cancelar) {
        ColumnaPrueba(ctx) {
            val e = estado
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { IndicadorEnVivo("En vivo · cada segundo") }
            if (e == null) {
                Text("Android no entregó el estado de la batería.", color = MaterialTheme.colorScheme.error)
            } else {
                val c = MaterialTheme.colorScheme
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    MedidorCircular(
                        fraccion = e.porcentaje?.let { it / 100f },
                        valor = e.porcentaje?.let { "$it %" } ?: "—",
                        etiqueta = e.estado.etiqueta,
                        color = when {
                            e.porcentaje != null && e.porcentaje <= 15 -> c.error
                            e.estado == EstadoCargaBateria.CARGANDO -> c.primary
                            else -> c.tertiary
                        }
                    )
                }
                RejillaMetricas(
                    listOf(
                        Metrica(Icons.Outlined.Bolt, "Corriente", e.corrienteMa?.let { "$it mA" }),
                        Metrica(Icons.Outlined.Thermostat, "Temperatura", e.temperaturaC?.let { String.format(Locale.getDefault(), "%.1f °C", it) }),
                        Metrica(Icons.Outlined.ElectricBolt, "Voltaje", e.voltajeMv?.let { String.format(Locale.getDefault(), "%.2f V", it / 1000f) }),
                        Metrica(Icons.Outlined.HealthAndSafety, "Salud", CalculosBateria.nombreSalud(e.salud)),
                        Metrica(Icons.Outlined.Power, "Fuente", e.fuente?.etiqueta ?: "Sin conectar"),
                        Metrica(Icons.Outlined.Autorenew, "Ciclos", e.ciclos?.toString())
                    )
                )
            }
            if (cargando) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.BatteryChargingFull, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text("Carga detectada. Registrando la corriente…", style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else {
                Text("Conecta ahora el cargador.", style = MaterialTheme.typography.titleLarge)
                Text(
                    "La carga se detecta sola en cuanto Android la informa.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LinearProgressIndicator(Modifier.fillMaxWidth())
                OutlinedButton(onClick = { evaluar(false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Lo conecté y no detecta la carga")
                }
                TextButton(onClick = { evaluar(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text("No tengo cargador ahora")
                }
            }
        }
    }
}

// ---------------- Almacenamiento y RAM ----------------

@Composable
fun PruebaAlmacenamiento(ctx: ContextoEjecucion) {
    val contexto = LocalContext.current
    var avance by remember { mutableStateOf(AvancePrueba("Preparando", 0f)) }
    LaunchedEffect(Unit) {
        ctx.terminar(EvaluadorAlmacenamiento.evaluar(probarAlmacenamiento(contexto.cacheDir) { avance = it }))
    }
    PantallaEspera(ctx, "Se escriben 32 MB de datos aleatorios, se releen y se comparan con SHA-256. El archivo se borra al terminar.", avance)
}

@Composable
fun PruebaRam(ctx: ContextoEjecucion) {
    val contexto = LocalContext.current
    var avance by remember { mutableStateOf(AvancePrueba("Preparando", 0f)) }
    LaunchedEffect(Unit) {
        val m = probarRam(contexto) { avance = it }
        ctx.terminar(EvaluadorRam.evaluar(m.mbVerificados, m.errores, m.sinMemoria, m.totalMb, m.disponibleMb))
    }
    PantallaEspera(ctx, "Se reserva un bloque de memoria, se escribe un patrón y su inverso y se verifica cada valor.", avance)
}

@Composable
private fun PantallaEspera(ctx: ContextoEjecucion, explicacion: String, avance: AvancePrueba) {
    MarcoPrueba(onCancelar = ctx::cancelar) {
        ColumnaPrueba(ctx) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { IndicadorEnVivo("En curso") }
            Text(explicacion, style = MaterialTheme.typography.bodyLarge)
            PanelAvance(avance.fase, avance.fraccion, avance.detalle)
        }
    }
}

// ---------------- Botones ----------------

@Composable
fun PruebaBotones(ctx: ContextoEjecucion) {
    var subir by remember { mutableIntStateOf(0) }
    var bajar by remember { mutableIntStateOf(0) }
    val foco = remember { FocusRequester() }
    fun evaluar(reporta: Boolean) = ctx.terminar(EvaluadorBotones.evaluar(subir, bajar, reporta))

    LaunchedEffect(subir > 0 && bajar > 0) {
        if (subir > 0 && bajar > 0) {
            delay(600)
            evaluar(false)
        }
    }
    val restante = cuentaAtras(30) { evaluar(false) }

    MarcoPrueba(onCancelar = ctx::cancelar, opcionFallo = "Un botón no responde", onFallo = { evaluar(true) }) {
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(foco)
                .focusable()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent e.key == Key.VolumeUp || e.key == Key.VolumeDown
                    when (e.key) {
                        Key.VolumeUp -> { subir++; true } // se consume: el volumen no cambia
                        Key.VolumeDown -> { bajar++; true }
                        else -> false
                    }
                }
        ) {
            ColumnaPrueba(ctx) {
                FilaEstado("Subir volumen (${subir})", subir > 0)
                FilaEstado("Bajar volumen (${bajar})", bajar > 0)
                Text("Tiempo restante: $restante s", style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = { evaluar(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Pulsé y un botón no responde")
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }
    }
}
