package com.example.sensorcheck.data.device

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import com.example.sensorcheck.domain.dispositivo.CalculosBateria
import com.example.sensorcheck.domain.dispositivo.DatoFicha
import com.example.sensorcheck.domain.dispositivo.FichaTecnica
import java.io.File
import java.util.Locale
import kotlin.math.hypot

/**
 * Ficha técnica completa del teléfono en el momento de la revisión, con
 * datos de APIs públicas de Android. No incluye IMEI ni número de serie:
 * Android no los entrega a las apps.
 */
class LectorFichaTecnica(private val context: Context) {

    fun leer(): List<DatoFicha> {
        val datos = mutableListOf<DatoFicha>()
        fun dato(grupo: String, nombre: String, valor: Any?) {
            val texto = valor?.toString()?.trim().orEmpty()
            if (texto.isNotEmpty() && texto != "unknown") datos += DatoFicha(grupo, nombre, texto)
        }
        fun seguro(bloque: () -> Unit) = runCatching(bloque)

        // Identificación
        val g1 = "Identificación"
        dato(g1, "Fabricante", Build.MANUFACTURER)
        dato(g1, "Marca", Build.BRAND)
        dato(g1, "Modelo", Build.MODEL)
        dato(g1, "Nombre del dispositivo", Build.DEVICE)
        dato(g1, "Producto", Build.PRODUCT)
        dato(g1, "Placa", Build.BOARD)

        // Sistema
        val g2 = "Sistema"
        dato(g2, "Versión de Android", Build.VERSION.RELEASE)
        dato(g2, "Nivel de API", Build.VERSION.SDK_INT)
        dato(g2, "Parche de seguridad", Build.VERSION.SECURITY_PATCH)
        dato(g2, "Compilación", Build.DISPLAY)
        dato(g2, "Huella de compilación", Build.FINGERPRINT)
        dato(g2, "Kernel", System.getProperty("os.version"))
        seguro { dato(g2, "Banda base", Build.getRadioVersion()) }
        dato(g2, "Bootloader", Build.BOOTLOADER)

        // Procesador
        val g3 = "Procesador"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val soc = listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL).filter { it.isNotBlank() && it != Build.UNKNOWN }
            if (soc.isNotEmpty()) dato(g3, "Chip (SoC)", soc.joinToString(" "))
        }
        dato(g3, "Hardware", Build.HARDWARE)
        dato(g3, "Núcleos", Runtime.getRuntime().availableProcessors())
        frecuenciaMaximaMhz()?.let { dato(g3, "Frecuencia máxima", "$it MHz") }
        dato(g3, "Arquitecturas", Build.SUPPORTED_ABIS.joinToString(", "))

        // Memoria y almacenamiento
        val g4 = "Memoria y almacenamiento"
        seguro {
            val hw = AndroidHardwareRepository(context).obtenerHardware()
            dato(g4, "RAM total", gb(hw.ramTotalBytes))
            dato(g4, "RAM disponible", gb(hw.ramDisponibleBytes))
            dato(g4, "Almacenamiento total", gb(hw.almacenamientoTotalBytes))
            dato(g4, "Almacenamiento libre", gb(hw.almacenamientoDisponibleBytes))
        }

        // Pantalla
        val g5 = "Pantalla"
        seguro {
            val p = AndroidCpuDisplayRepository(context).obtenerInformacion()
            dato(g5, "Resolución", p.resolucion.takeIf { it != "No disponible" })
            dato(g5, "Densidad", "${p.densidadDpi} dpi")
            p.frecuenciaActualHz?.let { dato(g5, "Frecuencia de actualización", hz(it)) }
            if (p.frecuenciasSoportadasHz.size > 1) {
                dato(g5, "Frecuencias soportadas", p.frecuenciasSoportadasHz.joinToString(", ") { hz(it) })
            }
            val m = context.resources.displayMetrics
            if (m.xdpi > 0 && m.ydpi > 0) {
                val pulgadas = hypot(m.widthPixels / m.xdpi, m.heightPixels / m.ydpi)
                if (pulgadas in 2f..20f) dato(g5, "Diagonal aproximada", String.format(Locale.ROOT, "%.1f in", pulgadas))
            }
        }

        // Batería
        val g6 = "Batería"
        LectorBateria.leer(context)?.let { b ->
            b.porcentaje?.let { dato(g6, "Nivel", "$it %") }
            dato(g6, "Estado", b.estado.etiqueta + (b.fuente?.let { " (${it.etiqueta})" } ?: ""))
            dato(g6, "Salud informada", CalculosBateria.nombreSalud(b.salud))
            b.temperaturaC?.let { dato(g6, "Temperatura", String.format(Locale.ROOT, "%.1f °C", it)) }
            b.voltajeMv?.let { dato(g6, "Voltaje", String.format(Locale.ROOT, "%.2f V", it / 1000.0)) }
            b.corrienteMa?.let { dato(g6, "Corriente", "$it mA") }
            dato(g6, "Tecnología", b.tecnologia)
            b.ciclos?.let { dato(g6, "Ciclos de carga", it) }
            b.cargaRestanteMah?.let { dato(g6, "Carga restante", "$it mAh") }
            b.capacidadEstimadaMah?.let { dato(g6, "Capacidad estimada", "$it mAh (aprox.)") }
        }

        // Cámaras y sensores
        val g7 = "Cámaras y sensores"
        seguro {
            val cm = context.getSystemService(CameraManager::class.java)
            val camaras = cm.cameraIdList.map { id ->
                val c = cm.getCameraCharacteristics(id)
                val lado = when (c.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_BACK -> "trasera"
                    CameraCharacteristics.LENS_FACING_FRONT -> "frontal"
                    else -> "externa"
                }
                val px = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                val mp = px?.let { String.format(Locale.ROOT, " %.0f MP", it.width * it.height / 1_000_000.0) }.orEmpty()
                "$lado$mp"
            }
            dato(g7, "Cámaras", "${camaras.size}" + if (camaras.isNotEmpty()) " (${camaras.joinToString(", ")})" else "")
        }
        seguro {
            val sm = context.getSystemService(SensorManager::class.java)
            val lista = sm.getSensorList(Sensor.TYPE_ALL)
            dato(g7, "Sensores", lista.size)
            val clave = mapOf(
                Sensor.TYPE_ACCELEROMETER to "acelerómetro", Sensor.TYPE_GYROSCOPE to "giroscopio",
                Sensor.TYPE_MAGNETIC_FIELD to "magnetómetro", Sensor.TYPE_PROXIMITY to "proximidad",
                Sensor.TYPE_LIGHT to "luz", Sensor.TYPE_PRESSURE to "barómetro"
            )
            val presentes = clave.filterKeys { sm.getDefaultSensor(it) != null }.values
            if (presentes.isNotEmpty()) dato(g7, "Sensores principales", presentes.joinToString(", "))
        }

        // Conectividad y funciones
        val g8 = "Conectividad"
        val pm = context.packageManager
        fun tiene(f: String) = if (pm.hasSystemFeature(f)) "Sí" else "No"
        dato(g8, "Telefonía", tiene(PackageManager.FEATURE_TELEPHONY))
        dato(g8, "Wi-Fi", tiene(PackageManager.FEATURE_WIFI))
        dato(g8, "Bluetooth", tiene(PackageManager.FEATURE_BLUETOOTH))
        dato(g8, "GPS", tiene(PackageManager.FEATURE_LOCATION_GPS))
        dato(g8, "NFC", tiene(PackageManager.FEATURE_NFC))
        dato(g8, "Lector de huellas", tiene(PackageManager.FEATURE_FINGERPRINT))
        dato(g8, "Pantalla multitáctil (5+ contactos)", tiene(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND))

        return FichaTecnica.normalizar(datos)
    }

    /** Máximo de cpuinfo_max_freq entre núcleos, si el sistema permite leerlo. */
    private fun frecuenciaMaximaMhz(): Int? = runCatching {
        File("/sys/devices/system/cpu").listFiles { f -> f.name.matches(Regex("cpu\\d+")) }
            ?.mapNotNull { File(it, "cpufreq/cpuinfo_max_freq").takeIf { f -> f.canRead() }?.readText()?.trim()?.toLongOrNull() }
            ?.maxOrNull()?.let { (it / 1000).toInt() }
    }.getOrNull()?.takeIf { it in 100..10_000 }

    private fun gb(bytes: Long): String? =
        bytes.takeIf { it > 0 }?.let { String.format(Locale.ROOT, "%.2f GB", it / (1024.0 * 1024 * 1024)) }

    private fun hz(v: Float): String = String.format(Locale.ROOT, "%.0f Hz", v)
}
