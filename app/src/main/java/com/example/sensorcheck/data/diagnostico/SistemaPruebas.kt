package com.example.sensorcheck.data.diagnostico

import android.app.ActivityManager
import android.content.Context
import com.example.sensorcheck.domain.diagnostico.EvaluadorAlmacenamiento
import com.example.sensorcheck.domain.diagnostico.MedicionAlmacenamiento
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlin.random.Random

/**
 * Escribe un archivo temporal con datos aleatorios, lo sincroniza con el
 * disco, lo relee y compara los SHA-256. El archivo se borra siempre.
 */
/** Avance de una prueba larga: fase actual y fracción completada (0–1). */
data class AvancePrueba(val fase: String, val fraccion: Float, val detalle: String = "")

suspend fun probarAlmacenamiento(
    dir: File,
    bytes: Long = 32L * 1024 * 1024,
    avance: (AvancePrueba) -> Unit = {}
): MedicionAlmacenamiento =
    withContext(Dispatchers.IO) {
        if (dir.usableSpace < bytes * 3) {
            return@withContext MedicionAlmacenamiento(bytes, 0, 0, null, espacioInsuficiente = true)
        }
        val archivo = File(dir, "sensorcheck_prueba_almacenamiento.tmp")
        val bloque = ByteArray(1024 * 1024)
        val aleatorio = Random(System.nanoTime())
        try {
            val escrito = MessageDigest.getInstance("SHA-256")
            var nsEscritura = 0L
            val bloques = (bytes / bloque.size).toInt()
            FileOutputStream(archivo).use { salida ->
                repeat(bloques) { i ->
                    aleatorio.nextBytes(bloque)
                    escrito.update(bloque)
                    val t = System.nanoTime()
                    salida.write(bloque)
                    nsEscritura += System.nanoTime() - t
                    val mbs = EvaluadorAlmacenamiento.mbPorSegundo((i + 1L) * bloque.size, nsEscritura / 1_000_000)
                    avance(AvancePrueba("Escribiendo", (i + 1f) / bloques * 0.5f, "${i + 1} de $bloques MB · ${"%.1f".format(mbs)} MB/s"))
                }
                avance(AvancePrueba("Sincronizando con el disco", 0.5f))
                val t = System.nanoTime()
                salida.fd.sync()
                nsEscritura += System.nanoTime() - t
            }
            val leido = MessageDigest.getInstance("SHA-256")
            val t0 = System.nanoTime()
            var leidos = 0L
            FileInputStream(archivo).use { entrada ->
                while (true) {
                    val n = entrada.read(bloque)
                    if (n < 0) break
                    leido.update(bloque, 0, n)
                    leidos += n
                    avance(AvancePrueba("Leyendo y verificando", 0.5f + leidos.toFloat() / bytes * 0.5f, "${leidos / 1_048_576} de ${bytes / 1_048_576} MB"))
                }
            }
            val nsLectura = System.nanoTime() - t0
            MedicionAlmacenamiento(
                bytes = bytes,
                msEscritura = nsEscritura / 1_000_000,
                msLectura = nsLectura / 1_000_000,
                integridadCorrecta = escrito.digest().contentEquals(leido.digest())
            )
        } catch (e: IOException) {
            MedicionAlmacenamiento(bytes, 0, 0, null, error = e.message ?: e.javaClass.simpleName)
        } finally {
            archivo.delete()
        }
    }

data class MedicionRam(val mbVerificados: Int, val errores: Long, val sinMemoria: Boolean, val totalMb: Long?, val disponibleMb: Long?)

/**
 * Reserva bloques de 4 MB (hasta 64 MB o un cuarto del montón de la app),
 * escribe un patrón y su inverso y verifica ambos.
 */
suspend fun probarRam(context: Context, avance: (AvancePrueba) -> Unit = {}): MedicionRam = withContext(Dispatchers.Default) {
    val am = context.getSystemService(ActivityManager::class.java)
    val info = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
    val enterosPorBloque = 1 shl 20 // 4 MB
    val objetivo = minOf(16, (Runtime.getRuntime().maxMemory() / 4 / (4L shl 20)).toInt()).coerceAtLeast(1)
    val bloques = ArrayList<IntArray>()
    var sinMemoria = false
    try {
        repeat(objetivo) {
            bloques += IntArray(enterosPorBloque)
            avance(AvancePrueba("Reservando memoria", (it + 1f) / objetivo * 0.2f, "${(it + 1) * 4} de ${objetivo * 4} MB"))
        }
    } catch (e: OutOfMemoryError) {
        sinMemoria = true
    }
    var errores = 0L
    val semilla = Random.nextInt()
    for (pasada in 0..1) {
        bloques.forEachIndexed { b, bloque ->
            val base = semilla xor (b * -0x61c88647)
            for (i in bloque.indices) bloque[i] = (base xor i).let { if (pasada == 1) it.inv() else it }
        }
        bloques.forEachIndexed { b, bloque ->
            val base = semilla xor (b * -0x61c88647)
            for (i in bloque.indices) {
                val esperado = (base xor i).let { if (pasada == 1) it.inv() else it }
                if (bloque[i] != esperado) errores++
            }
            val hechas = pasada * bloques.size + b + 1
            avance(AvancePrueba(
                if (pasada == 0) "Verificando patrón" else "Verificando patrón inverso",
                0.2f + 0.8f * hechas / (2f * bloques.size),
                "Errores encontrados: $errores"
            ))
        }
    }
    val mb = bloques.size * 4
    bloques.clear()
    MedicionRam(
        mbVerificados = mb,
        errores = errores,
        sinMemoria = sinMemoria,
        totalMb = info.totalMem.takeIf { it > 0 }?.div(1_048_576),
        disponibleMb = info.availMem.takeIf { it > 0 }?.div(1_048_576)
    )
}
