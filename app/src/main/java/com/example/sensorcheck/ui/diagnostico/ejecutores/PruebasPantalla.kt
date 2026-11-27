package com.example.sensorcheck.ui.diagnostico.ejecutores

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.systemGestureExclusion
import android.os.SystemClock
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.sensorcheck.domain.diagnostico.Contacto
import com.example.sensorcheck.domain.diagnostico.FinMultitactil
import com.example.sensorcheck.domain.diagnostico.ValidadorMultitactil
import com.example.sensorcheck.domain.diagnostico.EvaluadorTactil
import com.example.sensorcheck.domain.diagnostico.EvaluadorVisual
import com.example.sensorcheck.domain.diagnostico.IdPrueba
import com.example.sensorcheck.domain.diagnostico.RespuestaVisual
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.max

/** Lado aproximado de cada zona táctil. */
private val LadoZona = 64.dp

@Composable
fun PruebaTactil(ctx: ContextoEjecucion) {
    var evaluador by remember { mutableStateOf<EvaluadorTactil?>(null) }

    MarcoPrueba(
        onCancelar = ctx::cancelar,
        inmersiva = true,
        opcionFallo = "Algunas zonas no responden",
        onFallo = { evaluador?.let { ctx.terminar(it.evaluar(usuarioReportaFallo = true)) } }
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columnas = (maxWidth / LadoZona).toInt().coerceIn(4, 12)
            val filas = (maxHeight / LadoZona).toInt().coerceIn(6, 24)
            val ev = remember(columnas, filas) { EvaluadorTactil(columnas, filas).also { evaluador = it } }
            var version by remember(ev) { mutableIntStateOf(0) }
            val marcado = MaterialTheme.colorScheme.primary
            val rejilla = MaterialTheme.colorScheme.outlineVariant

            LaunchedEffect(ev, version) {
                if (ev.completo) {
                    delay(300)
                    ctx.terminar(ev.evaluar(usuarioReportaFallo = false))
                }
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(ev) {
                        val anchoZona = size.width.toFloat() / columnas
                        val altoZona = size.height.toFloat() / filas
                        fun marcar(p: Offset) {
                            if (ev.marcar((p.x / anchoZona).toInt(), (p.y / altoZona).toInt())) version++
                        }
                        awaitPointerEventScope {
                            while (true) {
                                val evento = awaitPointerEvent()
                                evento.changes.forEach { cambio ->
                                    if (cambio.pressed) {
                                        // Interpola el trazo para no saltar zonas en deslizamientos rápidos
                                        val desde = if (cambio.previousPressed) cambio.previousPosition else cambio.position
                                        val delta = cambio.position - desde
                                        val pasos = max(1, ceil(delta.getDistance() / (minOf(anchoZona, altoZona) / 2)).toInt())
                                        for (i in 0..pasos) marcar(desde + delta * (i.toFloat() / pasos))
                                    }
                                    cambio.consume()
                                }
                            }
                        }
                    }
            ) {
                version // lectura para redibujar al marcar zonas
                val w = size.width / columnas
                val h = size.height / filas
                for (f in 0 until filas) for (c in 0 until columnas) {
                    val origen = Offset(c * w, f * h)
                    if (ev.tocada(c, f)) drawRect(marcado, origen, Size(w, h))
                    drawRect(rejilla, origen, Size(w, h), style = Stroke(1f))
                }
            }

            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("${ev.conteo} / ${ev.total}", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Desliza por todas las zonas.\nAtrás: opciones",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Prueba multitáctil de cinco contactos. Lee los `MotionEvent` reales
 * (pointerInteropFilter) para tratar cada acción —DOWN, POINTER_DOWN, MOVE,
 * POINTER_UP, UP y CANCEL— y delega el conteo en [ValidadorMultitactil].
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PruebaMultitactil(ctx: ContextoEjecucion) {
    // remember: sobrevive a las recomposiciones; cada ejecución crea un ContextoEjecucion nuevo
    val validador = remember(ctx) { ValidadorMultitactil() }
    val declaraCinco = ctx.contactosDeclarados >= ValidadorMultitactil.REQUERIDOS
    /** Instantánea para dibujar; se actualiza con cada evento y con un reloj de 50 ms. */
    var contactos by remember(ctx) { mutableStateOf<List<Contacto>>(emptyList()) }
    var progreso by remember(ctx) { mutableFloatStateOf(0f) }
    var maximo by remember(ctx) { mutableIntStateOf(0) }
    var aprobado by remember(ctx) { mutableStateOf(false) }
    var restante by remember(ctx) { mutableIntStateOf(LIMITE_MULTITACTIL_S) }
    val colores = MaterialTheme.colorScheme
    val pincel = remember {
        android.graphics.Paint().apply {
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }

    fun refrescar(ahora: Long) {
        validador.tick(ahora)
        contactos = validador.contactos
        progreso = validador.progreso(ahora)
        maximo = validador.maximoSimultaneo
        aprobado = validador.aprobado
    }

    LaunchedEffect(validador) {
        var ultimoSegundo = SystemClock.uptimeMillis()
        while (!validador.aprobado && restante > 0) {
            delay(50)
            val ahora = SystemClock.uptimeMillis()
            refrescar(ahora)
            if (ahora - ultimoSegundo >= 1_000) {
                ultimoSegundo = ahora
                restante--
            }
        }
        if (validador.aprobado) {
            delay(700) // deja ver la confirmación antes de cerrar
            ctx.terminar(validador.evaluar(FinMultitactil.APROBADA, declaraCinco))
        } else {
            ctx.terminar(validador.evaluar(FinMultitactil.TIEMPO_AGOTADO, declaraCinco))
        }
    }

    MarcoPrueba(
        onCancelar = ctx::cancelar,
        inmersiva = true,
        opcionFallo = "Apoyé cinco dedos y no los detecta",
        onFallo = { ctx.terminar(validador.evaluar(FinMultitactil.USUARIO_REPORTA_FALLO, declaraCinco)) }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                // Reduce la interferencia de los gestos de borde del sistema (Android 10+)
                .systemGestureExclusion()
                .pointerInteropFilter { evento ->
                    val punteros = List(evento.pointerCount) { i ->
                        Contacto(evento.getPointerId(i), evento.getX(i), evento.getY(i))
                    }
                    validador.procesar(
                        accion = evento.actionMasked,
                        idPunteroAccion = evento.getPointerId(evento.actionIndex),
                        punteros = punteros,
                        tiempoMs = evento.eventTime
                    )
                    refrescar(SystemClock.uptimeMillis())
                    true // consume toda la secuencia: nada debajo recibe los toques
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val radio = 48.dp.toPx()
                contactos.forEachIndexed { i, p ->
                    val centro = Offset(p.x, p.y)
                    val tinta = if (aprobado) colores.tertiary else colores.primary
                    drawCircle(tinta.copy(alpha = 0.25f), radius = radio, center = centro)
                    drawCircle(tinta, radius = radio, center = centro, style = Stroke(3.dp.toPx()))
                    drawContext.canvas.nativeCanvas.drawText(
                        "${i + 1}", centro.x, centro.y - radio - 8.dp.toPx(),
                        pincel.apply {
                            color = tinta.toArgb()
                            textSize = 18.dp.toPx()
                        }
                    )
                }
            }
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Coloca cinco dedos al mismo tiempo sobre la pantalla",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Text("${contactos.size}", style = MaterialTheme.typography.displayLarge)
                Text(
                    "contactos simultáneos ahora · máximo $maximo de ${validador.requeridos}",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = colores.onSurfaceVariant
                )
                LinearProgressIndicator(
                    progress = { progreso },
                    modifier = Modifier.fillMaxWidth(0.7f).height(8.dp)
                )
                Text(
                    when {
                        aprobado -> "Correcto: cinco contactos estables detectados"
                        contactos.size >= validador.requeridos -> "Mantén los dedos quietos…"
                        contactos.isNotEmpty() -> "Faltan ${validador.requeridos - contactos.size} dedos"
                        else -> "Tiempo restante: $restante s · Atrás: opciones"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = if (aprobado) colores.tertiary else colores.onSurfaceVariant
                )
                if (!declaraCinco) {
                    Text(
                        "Android no declara soporte para cinco contactos en este panel.",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = colores.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Tiempo máximo sin aprobar antes de cerrar la prueba como inconclusa o sin respuesta. */
private const val LIMITE_MULTITACTIL_S = 60

private val ColoresPrueba = listOf(
    "Rojo" to Color(0xFFFF0000),
    "Verde" to Color(0xFF00FF00),
    "Azul" to Color(0xFF0000FF),
    "Blanco" to Color.White,
    "Negro" to Color.Black
)

private val FondosPixeles = listOf(
    "Negro" to Color.Black,
    "Blanco" to Color.White,
    "Gris" to Color(0xFF808080)
)

@Composable
fun PruebaColores(ctx: ContextoEjecucion) = PruebaVisual(
    ctx, IdPrueba.COLORES, ColoresPrueba,
    "¿Los colores se vieron uniformes, sin manchas, líneas ni tonos incorrectos?",
    sinDefectos = "Sí, se vieron uniformes", conDefectos = "No, vi defectos"
)

@Composable
fun PruebaPixeles(ctx: ContextoEjecucion) = PruebaVisual(
    ctx, IdPrueba.PIXELES, FondosPixeles,
    "¿Viste puntos que no cambiaban de color (píxeles muertos o atascados)?",
    sinDefectos = "No vi ninguno", conDefectos = "Sí, vi puntos"
)

/** Muestra fondos sólidos a brillo máximo y después pregunta al usuario. */
@Composable
private fun PruebaVisual(
    ctx: ContextoEjecucion,
    id: IdPrueba,
    pantallas: List<Pair<String, Color>>,
    pregunta: String,
    sinDefectos: String,
    conDefectos: String
) {
    var indice by remember { mutableIntStateOf(0) }

    if (indice < pantallas.size) {
        val (nombre, color) = pantallas[indice]
        var pista by remember(indice) { mutableStateOf(true) }
        LaunchedEffect(indice) {
            delay(1_500)
            pista = false
        }
        MarcoPrueba(onCancelar = ctx::cancelar, inmersiva = true, brilloMaximo = true, fondo = color) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { indice++ }
            )
            if (pista) {
                Text(
                    "$nombre · ${indice + 1} de ${pantallas.size}\nToca para continuar",
                    color = if (color.luminance() > 0.5f) Color.Black else Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    } else {
        MarcoPrueba(onCancelar = ctx::cancelar) {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .safeDrawingPadding()
                    .padding(24.dp)
                    .widthIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(pregunta, style = MaterialTheme.typography.titleLarge)
                val vistas = pantallas.map { it.first }
                fun responder(r: RespuestaVisual) = ctx.terminar(EvaluadorVisual.evaluar(id, vistas, r))
                Button(onClick = { responder(RespuestaVisual.SIN_DEFECTOS) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(sinDefectos)
                }
                Button(
                    onClick = { responder(RespuestaVisual.CON_DEFECTOS) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(conDefectos) }
                OutlinedButton(onClick = { responder(RespuestaVisual.NO_SEGURO) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("No estoy seguro")
                }
                TextButton(onClick = { indice = 0 }, Modifier.fillMaxWidth()) { Text("Ver las pantallas de nuevo") }
            }
        }
    }
}
