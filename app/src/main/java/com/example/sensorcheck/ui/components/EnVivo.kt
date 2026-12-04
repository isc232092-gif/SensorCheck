package com.example.sensorcheck.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Punto que late junto a «En vivo»: indica que los datos se están releyendo. */
@Composable
fun IndicadorEnVivo(texto: String = "En vivo", modifier: Modifier = Modifier) {
    val transicion = rememberInfiniteTransition(label = "en_vivo")
    val alfa by transicion.animateFloat(
        initialValue = 1f, targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "alfa"
    )
    val c = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .background(c.primaryContainer, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).alpha(alfa).background(c.primary, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(texto, style = MaterialTheme.typography.labelMedium, color = c.onPrimaryContainer)
    }
}

/** Título de sección con indicador «En vivo» a la derecha. */
@Composable
fun TituloSeccionEnVivo(texto: String, indicador: String = "En vivo") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { TituloSeccion(texto) }
        IndicadorEnVivo(indicador)
    }
}

/**
 * Medidor circular animado. [fraccion] null = sin dato (solo se dibuja la pista).
 */
@Composable
fun MedidorCircular(
    fraccion: Float?,
    valor: String,
    etiqueta: String,
    color: Color = MaterialTheme.colorScheme.primary,
    tamano: Dp = 168.dp,
    grosor: Dp = 14.dp
) {
    val pista = MaterialTheme.colorScheme.surfaceContainerHighest
    val animada by animateFloatAsState((fraccion ?: 0f).coerceIn(0f, 1f), tween(600), label = "medidor")
    Box(
        Modifier.size(tamano).semantics { contentDescription = "$etiqueta: $valor" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val trazo = grosor.toPx()
            val lado = size.minDimension - trazo
            val origen = Offset((size.width - lado) / 2, (size.height - lado) / 2)
            val area = Size(lado, lado)
            drawArc(pista, 135f, 270f, false, origen, area, style = Stroke(trazo, cap = StrokeCap.Round))
            if (fraccion != null && animada > 0f) {
                drawArc(color, 135f, 270f * animada, false, origen, area, style = Stroke(trazo, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(valor, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/** Dato medido en una baldosa compacta. */
data class Metrica(val icono: ImageVector, val titulo: String, val valor: String?)

/** Rejilla de métricas en dos columnas. */
@Composable
fun RejillaMetricas(metricas: List<Metrica>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        metricas.chunked(2).forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fila.forEach { BaldosaMetrica(it, Modifier.weight(1f)) }
                if (fila.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BaldosaMetrica(m: Metrica, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(modifier = modifier, color = c.surfaceContainerLow, shape = Espaciado.Esquinas, tonalElevation = 1.dp) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(m.icono, contentDescription = null, tint = c.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(m.titulo, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(m.valor ?: TEXTO_NO_DISPONIBLE, style = MaterialTheme.typography.titleMedium, color = c.onSurface)
            }
        }
    }
}

/** Cabecera común de las pruebas: icono, nombre y componente. */
@Composable
fun CabeceraPrueba(icono: ImageVector, nombre: String, componente: String) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = c.primaryContainer, contentColor = c.onPrimaryContainer, modifier = Modifier.size(52.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icono, contentDescription = null, modifier = Modifier.size(28.dp)) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(componente.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.primary)
            Text(nombre, style = MaterialTheme.typography.headlineSmall, color = c.onSurface)
        }
    }
}

/** Avance determinado de una prueba larga, con fase y detalle en vivo. */
@Composable
fun PanelAvance(fase: String, fraccion: Float, detalle: String) {
    val c = MaterialTheme.colorScheme
    val animada by animateFloatAsState(fraccion.coerceIn(0f, 1f), tween(250), label = "avance")
    TarjetaGrupo {
        Column(Modifier.padding(Espaciado.InternoTarjeta), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(fase, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(formatoPorcentaje(animada), style = MaterialTheme.typography.titleMedium, color = c.primary)
            }
            LinearProgressIndicator(
                progress = { animada },
                trackColor = c.surfaceContainerHighest,
                drawStopIndicator = {},
                gapSize = 0.dp,
                modifier = Modifier.fillMaxWidth().height(10.dp)
            )
            if (detalle.isNotBlank()) Text(detalle, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        }
    }
}
