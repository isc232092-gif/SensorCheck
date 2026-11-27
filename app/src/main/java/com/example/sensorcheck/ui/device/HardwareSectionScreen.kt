package com.example.sensorcheck.ui.device

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.style.TextOverflow
import com.example.sensorcheck.domain.model.CamerasResultado
import com.example.sensorcheck.domain.model.CpuDisplayInfo
import com.example.sensorcheck.domain.model.HardwareInfo

private enum class SubseccionHardware(val titulo: String) {
    MEMORIA("Memoria"),
    CPU_PANTALLA("CPU y pantalla"),
    CAMARAS("Cámaras")
}

/**
 * Sección Hardware: agrupa memoria/batería, CPU y pantalla,
 * y cámaras, reutilizando sus pantallas sin modificarlas.
 */
@Composable
fun HardwareSectionScreen(
    hardware: HardwareInfo,
    cpuPantalla: CpuDisplayInfo,
    camaras: CamerasResultado
) {

    var subseccion by rememberSaveable { mutableStateOf(SubseccionHardware.MEMORIA) }

    Column(modifier = Modifier.fillMaxSize()) {

        // Las pestañas ocupan su propia franja y se dibujan por encima del
        // contenido; el contenido se recorta a su área para que ni el
        // desplazamiento ni el efecto de sobredesplazamiento se dibujen debajo.
        PrimaryTabRow(
            selectedTabIndex = subseccion.ordinal,
            modifier = Modifier.zIndex(1f)
        ) {
            SubseccionHardware.entries.forEach { item ->
                Tab(
                    selected = subseccion == item,
                    onClick = { subseccion = item },
                    text = {
                        Text(
                            text = item.titulo,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
        ) {
            when (subseccion) {
                SubseccionHardware.MEMORIA -> HardwareInfoScreen(info = hardware)
                SubseccionHardware.CPU_PANTALLA -> CpuDisplayScreen(info = cpuPantalla)
                SubseccionHardware.CAMARAS -> CameraInfoScreen(resultado = camaras)
            }
        }
    }
}
