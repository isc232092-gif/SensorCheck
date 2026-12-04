package com.example.sensorcheck.domain.model

import com.example.sensorcheck.domain.dispositivo.EstadoBateria

data class HardwareInfo(
    val ramTotalBytes: Long,
    val ramDisponibleBytes: Long,
    val almacenamientoTotalBytes: Long,
    val almacenamientoDisponibleBytes: Long,
    /** null = Android no entregó el estado de la batería. */
    val bateria: EstadoBateria?,
    /** Momento de la lectura (los datos se actualizan en vivo). */
    val leidoEpochMs: Long
)
