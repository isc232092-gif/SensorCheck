package com.example.sensorcheck.data.device

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.example.sensorcheck.domain.model.HardwareInfo

class AndroidHardwareRepository(
    private val context: Context
) {

    /** Lectura instantánea; la pantalla Hardware la repite cada pocos segundos. */
    fun obtenerHardware(): HardwareInfo {

        val activityManager = context.getSystemService(
            Context.ACTIVITY_SERVICE
        ) as ActivityManager

        val memoria = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoria)

        val almacenamiento = StatFs(
            Environment.getDataDirectory().absolutePath
        )

        return HardwareInfo(
            ramTotalBytes = memoria.totalMem,
            ramDisponibleBytes = memoria.availMem,
            almacenamientoTotalBytes = almacenamiento.totalBytes,
            almacenamientoDisponibleBytes = almacenamiento.availableBytes,
            bateria = LectorBateria.leer(context),
            leidoEpochMs = System.currentTimeMillis()
        )
    }
}
