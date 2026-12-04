package com.example.sensorcheck.ui.device

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.example.sensorcheck.domain.dispositivo.CalculosBateria
import com.example.sensorcheck.domain.dispositivo.EstadoCargaBateria
import com.example.sensorcheck.domain.model.HardwareInfo
import com.example.sensorcheck.ui.components.TituloSeccionEnVivo
import com.example.sensorcheck.ui.components.ContenidoPantalla
import com.example.sensorcheck.ui.components.DatoInfo
import com.example.sensorcheck.ui.components.TarjetaProgreso
import com.example.sensorcheck.ui.components.TituloSeccion
import java.util.Locale

private const val BYTES_POR_GB = 1024.0 * 1024.0 * 1024.0

@Composable
fun HardwareInfoScreen(info: HardwareInfo) {

    val colores = MaterialTheme.colorScheme

    val ramUsada = info.ramTotalBytes - info.ramDisponibleBytes
    val almacenamientoUsado =
        info.almacenamientoTotalBytes - info.almacenamientoDisponibleBytes

    ContenidoPantalla {

        item { TituloSeccionEnVivo("Memoria", "En vivo") }
        item {
            TarjetaProgreso(
                icono = Icons.Outlined.Memory,
                titulo = "RAM en uso",
                fraccion = fraccion(ramUsada, info.ramTotalBytes),
                detalle = "${formatoGB(ramUsada)} usados de ${formatoGB(info.ramTotalBytes)}",
                color = colores.primary,
                datosAdicionales = listOf(
                    DatoInfo(Icons.Outlined.Memory, "RAM total", formatoGB(info.ramTotalBytes)),
                    DatoInfo(Icons.Outlined.CheckCircleOutline, "RAM disponible", formatoGB(info.ramDisponibleBytes))
                )
            )
        }

        item { TituloSeccion("Almacenamiento interno") }
        item {
            TarjetaProgreso(
                icono = Icons.Outlined.Storage,
                titulo = "Almacenamiento en uso",
                fraccion = fraccion(almacenamientoUsado, info.almacenamientoTotalBytes),
                detalle = "${formatoGB(almacenamientoUsado)} usados de " +
                    formatoGB(info.almacenamientoTotalBytes),
                color = colores.secondary,
                datosAdicionales = listOf(
                    DatoInfo(Icons.Outlined.Storage, "Almacenamiento total", formatoGB(info.almacenamientoTotalBytes)),
                    DatoInfo(Icons.Outlined.CheckCircleOutline, "Almacenamiento disponible", formatoGB(info.almacenamientoDisponibleBytes))
                )
            )
        }

        item { TituloSeccionEnVivo("Batería", "En vivo · cada 2 s") }
        item {
            val b = info.bateria
            if (b == null) {
                TarjetaProgreso(
                    icono = Icons.Outlined.BatteryUnknown,
                    titulo = "Nivel de batería",
                    fraccion = null,
                    detalle = "Android no entregó el estado de la batería."
                )
            } else {
                TarjetaProgreso(
                    icono = if (b.estado == EstadoCargaBateria.CARGANDO) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryStd,
                    titulo = "Nivel de batería",
                    fraccion = b.porcentaje?.let { it / 100f },
                    detalle = b.estado.etiqueta + (b.fuente?.let { " · ${it.etiqueta}" } ?: ""),
                    color = if (b.porcentaje != null && b.porcentaje <= 15) colores.error else colores.tertiary,
                    datosAdicionales = listOf(
                        DatoInfo(Icons.Outlined.HealthAndSafety, "Salud informada", CalculosBateria.nombreSalud(b.salud)),
                        DatoInfo(
                            Icons.Outlined.Thermostat,
                            "Temperatura",
                            b.temperaturaC?.let { String.format(Locale.getDefault(), "%.1f °C", it) }
                        ),
                        DatoInfo(
                            Icons.Outlined.Bolt,
                            "Voltaje",
                            b.voltajeMv?.let { String.format(Locale.getDefault(), "%.2f V (%d mV)", it / 1000f, it) }
                        ),
                        DatoInfo(
                            Icons.Outlined.ElectricBolt,
                            "Corriente",
                            b.corrienteMa?.let {
                                "$it mA" + when (b.estado) {
                                    EstadoCargaBateria.CARGANDO -> " (cargando)"
                                    EstadoCargaBateria.DESCARGANDO -> " (consumo)"
                                    else -> ""
                                }
                            }
                        ),
                        DatoInfo(Icons.Outlined.Science, "Tecnología", b.tecnologia),
                        DatoInfo(Icons.Outlined.Autorenew, "Ciclos de carga", b.ciclos?.toString()),
                        DatoInfo(Icons.Outlined.BatteryFull, "Capacidad estimada", b.capacidadEstimadaMah?.let { "$it mAh (aprox.)" })
                    )
                )
            }
        }
        item {
            Text(
                "El nivel se calcula igual que la barra de estado de Android y se vuelve a leer " +
                    "cada 2 segundos. Los datos que el fabricante no informa se muestran como «No disponible».",
                style = MaterialTheme.typography.bodySmall,
                color = colores.onSurfaceVariant
            )
        }
    }
}

/** Fracción usada/total; null si el total no es válido. */
private fun fraccion(usado: Long, total: Long): Float? =
    if (total > 0 && usado >= 0) usado.toFloat() / total else null

private fun formatoGB(bytes: Long): String =
    String.format(Locale.getDefault(), "%.2f GB", bytes / BYTES_POR_GB)
