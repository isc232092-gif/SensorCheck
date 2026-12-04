package com.example.sensorcheck.domain.dispositivo

/**
 * Un dato de la ficha técnica del teléfono, tal como lo informa Android en
 * el momento de la revisión. Solo se incluyen datos que Android entrega;
 * los que no informa se omiten (no se inventan).
 */
data class DatoFicha(val grupo: String, val nombre: String, val valor: String)

object FichaTecnica {
    const val MAX_DATOS = 120
    const val MAX_VALOR = 300

    /** Orden de presentación de los grupos (en la app, la web y el PDF). */
    val GRUPOS = listOf(
        "Identificación", "Sistema", "Procesador", "Memoria y almacenamiento",
        "Pantalla", "Batería", "Cámaras y sensores", "Conectividad"
    )

    /** Descarta vacíos y recorta a los límites que acepta el servidor. */
    fun normalizar(datos: List<DatoFicha>): List<DatoFicha> = datos
        .filter { it.valor.isNotBlank() }
        .map { it.copy(valor = it.valor.trim().take(MAX_VALOR)) }
        .distinctBy { it.grupo to it.nombre }
        .take(MAX_DATOS)

    fun agrupar(datos: List<DatoFicha>): List<Pair<String, List<DatoFicha>>> {
        val porGrupo = datos.groupBy { it.grupo }
        val orden = GRUPOS + (porGrupo.keys - GRUPOS.toSet())
        return orden.mapNotNull { g -> porGrupo[g]?.let { g to it } }
    }
}
