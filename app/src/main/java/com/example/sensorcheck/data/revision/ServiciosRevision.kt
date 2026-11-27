package com.example.sensorcheck.data.revision

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.sensorcheck.domain.revision.DatosDispositivo
import com.example.sensorcheck.domain.revision.RevisionesRepository
import com.example.sensorcheck.domain.revision.SincronizadorRevisiones
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Punto único de acceso a revisiones: un solo repositorio por proceso
 * para que la pantalla y el Worker compartan el mismo estado y candado.
 */
object ServiciosRevision {

    @Volatile private var repo: RevisionesRepository? = null

    fun repositorio(context: Context): RevisionesRepository =
        repo ?: synchronized(this) {
            repo ?: RevisionesArchivo(File(context.applicationContext.filesDir, "revisiones.json")).also { repo = it }
        }

    fun configuracion(context: Context) = ConfiguracionServidor(context)

    fun sincronizador(context: Context): SincronizadorRevisiones {
        val cfg = configuracion(context)
        return SincronizadorRevisiones(repositorio(context), ApiRevisionesHttp { cfg.leer() })
    }

    /**
     * Programa el envío en cuanto haya red. Un único trabajo con nombre: el
     * nuevo reemplaza al anterior (p. ej. uno en espera exponencial tras un
     * fallo de red), así «Sincronizar ahora» no queda detrás de esa espera.
     * Es seguro porque el servidor es idempotente por id de revisión.
     */
    fun programarSincronizacion(context: Context) {
        val trabajo = OneTimeWorkRequestBuilder<SincronizacionWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(TRABAJO, ExistingWorkPolicy.REPLACE, trabajo)
    }

    /** Identificador del teléfono: ANDROID_ID (propio de esta app y usuario), o un UUID de instalación. */
    @SuppressLint("HardwareIds")
    fun dispositivoActual(context: Context): DatosDispositivo {
        val app = context.applicationContext
        val androidId = runCatching {
            Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.takeIf { it.isNotBlank() && it != "9774d56d682e549c" }
        val id = androidId ?: app.getSharedPreferences("instalacion", Context.MODE_PRIVATE).let { p ->
            p.getString("id", null) ?: UUID.randomUUID().toString().also { p.edit().putString("id", it).apply() }
        }
        return DatosDispositivo(
            id = id,
            fabricante = Build.MANUFACTURER.orEmpty().ifBlank { "Desconocido" },
            modelo = Build.MODEL.orEmpty().ifBlank { "Desconocido" },
            versionAndroid = Build.VERSION.RELEASE.orEmpty(),
            nivelApi = Build.VERSION.SDK_INT
        )
    }

    fun versionApp(context: Context): String = runCatching {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()

    private const val TRABAJO = "sincronizar_revisiones"
}

/** Envía las revisiones pendientes; reintenta con espera exponencial si falla la red. */
class SincronizacionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val resumen = ServiciosRevision.sincronizador(applicationContext).sincronizar()
        return if (resumen.hayPendientes) Result.retry() else Result.success()
    }
}
