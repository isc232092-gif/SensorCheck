package com.example.sensorcheck.ui.sensors

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.sensorcheck.data.device.LectorBiometria
import com.example.sensorcheck.domain.dispositivo.InfoBiometrica
import com.example.sensorcheck.domain.dispositivo.TipoBiometrico
import com.example.sensorcheck.domain.dispositivo.textoRegistro
import com.example.sensorcheck.ui.components.DatoInfo
import com.example.sensorcheck.ui.components.GrupoInfo
import com.example.sensorcheck.ui.components.TituloSeccion

/**
 * Lectores biométricos. No forman parte de SensorManager, así que se
 * muestran aparte del inventario de sensores.
 */
@Composable
fun TarjetaBiometria(modifier: Modifier = Modifier) {
    val contexto = LocalContext.current
    var info by remember { mutableStateOf<InfoBiometrica?>(null) }

    // Se relee al volver a la app (p. ej. tras registrar una huella)
    LifecycleResumeEffect(Unit) {
        info = runCatching { LectorBiometria.leer(contexto) }.getOrNull()
        onPauseOrDispose { }
    }

    val i = info ?: return
    Column(modifier) {
        Box(Modifier.padding(top = 8.dp, bottom = 8.dp)) { TituloSeccion("Biométricos") }
        if (!i.tieneLector) {
            Text(
                "Este dispositivo no declara lector de huella, rostro ni iris.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            return@Column
        }
        GrupoInfo(
            listOf(
                DatoInfo(Icons.Outlined.Fingerprint, TipoBiometrico.HUELLA.nombre, presencia(i, TipoBiometrico.HUELLA)),
                DatoInfo(Icons.Outlined.Face, TipoBiometrico.ROSTRO.nombre, presencia(i, TipoBiometrico.ROSTRO)),
                DatoInfo(Icons.Outlined.RemoveRedEye, TipoBiometrico.IRIS.nombre, presencia(i, TipoBiometrico.IRIS)),
                DatoInfo(Icons.Outlined.Security, "Clase de seguridad", i.clase()),
                DatoInfo(Icons.Outlined.VerifiedUser, "Estado", i.debil.etiqueta)
            )
        )
        Text(
            "Para comprobar cada lector por separado, ejecuta «Lector de huella» y «Reconocimiento facial» en Diagnóstico.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp)
        )
    }
}

/** Si el lector existe y, en ese caso, si tiene datos registrados. */
private fun presencia(info: InfoBiometrica, tipo: TipoBiometrico): String =
    if (tipo !in info.tipos) "No declarado" else "Declarado · ${textoRegistro(info.registrado(tipo))}"
