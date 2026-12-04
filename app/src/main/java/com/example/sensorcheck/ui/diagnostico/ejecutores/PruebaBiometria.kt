package com.example.sensorcheck.ui.diagnostico.ejecutores

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.sensorcheck.data.device.LectorBiometria
import com.example.sensorcheck.domain.diagnostico.EvaluadorBiometria
import com.example.sensorcheck.domain.diagnostico.IntentosBiometria
import com.example.sensorcheck.domain.diagnostico.VerificacionLector
import com.example.sensorcheck.domain.dispositivo.EstadoBiometrico
import com.example.sensorcheck.domain.dispositivo.TipoBiometrico
import com.example.sensorcheck.domain.dispositivo.textoRegistro
import com.example.sensorcheck.ui.components.Metrica
import com.example.sensorcheck.ui.components.RejillaMetricas

/**
 * Prueba de un único lector biométrico (huella o rostro) con BiometricPrompt.
 * Android no indica qué lector se usó ni ofrece una API pública solo para uno
 * (FingerprintManager salió del SDK en la API 37). Por eso:
 * - si el equipo solo tiene el lector probado, la autenticación lo confirma;
 * - si tiene varios, el usuario indica cuál usó y queda así en la evidencia.
 * La app nunca recibe la huella ni el rostro, solo si coincidieron.
 */
@Composable
fun PruebaBiometria(ctx: ContextoEjecucion, tipo: TipoBiometrico) {
    val contexto = LocalContext.current
    val actividad = remember(contexto) { contexto.buscarActividad() }
    var info by remember { mutableStateOf(LectorBiometria.leer(contexto)) }
    var intentos by remember { mutableStateOf(IntentosBiometria()) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var preguntarLector by remember { mutableStateOf(false) }
    val esHuella = tipo == TipoBiometrico.HUELLA

    fun evaluar(reporta: Boolean) = ctx.terminar(EvaluadorBiometria.evaluar(tipo, info, intentos, reporta))

    fun aprobar(verificacion: VerificacionLector) {
        intentos = intentos.copy(verificacion = verificacion)
        evaluar(false)
    }

    fun registrarError(texto: String, sinRespuesta: Boolean = false, bloqueado: Boolean = false) {
        intentos = intentos.copy(
            errores = intentos.errores + texto,
            sensorSinRespuesta = intentos.sensorSinRespuesta || sinRespuesta,
            bloqueado = intentos.bloqueado || bloqueado
        )
        mensaje = texto
    }

    // Al volver de Ajustes (registro de huella o rostro) se relee el estado
    LifecycleResumeEffect(Unit) {
        info = LectorBiometria.leer(contexto)
        onPauseOrDispose { }
    }

    val prompt = remember(actividad) {
        actividad?.let { a ->
            BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    // Con un único lector no hay duda de cuál se usó
                    if (info.hayOtroLector(tipo)) preguntarLector = true
                    else aprobar(VerificacionLector.SISTEMA)
                }

                override fun onAuthenticationFailed() {
                    intentos = intentos.copy(noReconocidos = intentos.noReconocidos + 1)
                    mensaje = "El lector captó la lectura pero no la reconoció. Inténtalo de nuevo."
                }

                override fun onAuthenticationError(codigo: Int, texto: CharSequence) {
                    when (codigo) {
                        // Cerrar el diálogo no es una avería: se puede volver a intentar
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_CANCELED -> mensaje = "Autenticación cancelada."
                        BiometricPrompt.ERROR_LOCKOUT,
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> registrarError(texto.toString(), bloqueado = true)
                        BiometricPrompt.ERROR_HW_UNAVAILABLE,
                        BiometricPrompt.ERROR_HW_NOT_PRESENT -> registrarError(texto.toString(), sinRespuesta = true)
                        BiometricPrompt.ERROR_NO_BIOMETRICS -> {
                            info = LectorBiometria.leer(contexto)
                            mensaje = "No hay datos biométricos registrados."
                        }
                        else -> registrarError(texto.toString())
                    }
                }
            })
        }
    }
    DisposableEffect(prompt) { onDispose { prompt?.cancelAuthentication() } }

    fun probar() {
        mensaje = null
        val datos = BiometricPrompt.PromptInfo.Builder()
            .setTitle(if (esHuella) "Prueba del lector de huella" else "Prueba del reconocimiento facial")
            .setSubtitle(
                if (esHuella) "Apoya un dedo registrado sobre el lector. No mires a la cámara."
                else "Mira a la cámara frontal. No toques el lector de huella."
            )
            .setDescription("SensorCheck solo recibe si coincidió; nunca tu huella ni tu rostro.")
            // Para la huella se pide clase 3 si existe: en muchos equipos el rostro es
            // clase 2 y así el diálogo ni siquiera lo ofrece
            .setAllowedAuthenticators(
                if (esHuella && info.fuerte == EstadoBiometrico.DISPONIBLE) BIOMETRIC_STRONG else BIOMETRIC_WEAK
            )
            .setNegativeButtonText("Cancelar")
            .setConfirmationRequired(false)
            .build()
        runCatching { prompt?.authenticate(datos) }
            .onFailure { mensaje = "No se pudo iniciar la autenticación: ${it.message}" }
    }

    val registrado = info.registrado(tipo)
    val icono = if (esHuella) Icons.Outlined.Fingerprint else Icons.Outlined.Face

    MarcoPrueba(onCancelar = ctx::cancelar, opcionFallo = "El lector no me reconoce", onFallo = { evaluar(true) }) {
        ColumnaPrueba(ctx) {
            RejillaMetricas(
                listOf(
                    Metrica(icono, "Lector", tipo.nombre),
                    Metrica(Icons.Outlined.HowToReg, "Datos", textoRegistro(registrado)),
                    Metrica(Icons.Outlined.Security, "Seguridad", info.clase()),
                    Metrica(Icons.Outlined.ErrorOutline, "No reconocidas", intentos.noReconocidos.toString())
                )
            )

            when {
                actividad == null -> Text(
                    "No se pudo abrir la prueba biométrica en esta pantalla.",
                    color = MaterialTheme.colorScheme.error
                )

                registrado == false -> {
                    Text(
                        "El lector existe, pero no hay datos registrados. Regístralos y vuelve: " +
                            "la prueba se actualizará sola.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Button(
                        onClick = { LectorBiometria.abrirRegistro(contexto) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) { Text(if (esHuella) "Registrar huella" else "Registrar rostro") }
                }

                intentos.bloqueado -> Text(
                    "Android bloqueó la biometría por demasiados intentos. Espera unos segundos o desbloquea " +
                        "el teléfono con tu PIN y repite la prueba.",
                    style = MaterialTheme.typography.bodyLarge
                )

                else -> {
                    Button(onClick = ::probar, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Icon(icono, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (esHuella) "Probar huella" else "Probar rostro")
                    }
                    if (info.hayOtroLector(tipo)) {
                        Text(
                            (if (esHuella) "Usa solo el dedo; no mires a la cámara. "
                            else "Usa solo el rostro; no toques el lector de huella. ") +
                                "Al terminar te preguntaremos qué lector usaste, porque Android no lo indica.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            mensaje?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            OutlinedButton(onClick = { evaluar(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Tengo datos registrados y no me reconoce")
            }
            TextButton(onClick = { evaluar(false) }, modifier = Modifier.fillMaxWidth()) {
                Text("Terminar sin autenticar")
            }
        }

        if (preguntarLector) {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("¿Con qué lector te autenticaste?") },
                text = {
                    Text(
                        "Android confirmó la autenticación, pero no indica qué lector se usó. " +
                            "Esta prueba solo cuenta si usaste: ${tipo.nombre.lowercase()}."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        preguntarLector = false
                        aprobar(VerificacionLector.USUARIO)
                    }) { Text(if (esHuella) "Con la huella" else "Con el rostro") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        preguntarLector = false
                        intentos = intentos.copy(conOtroLector = intentos.conOtroLector + 1)
                        mensaje = "Esa autenticación no cuenta. Repite la prueba usando: ${tipo.nombre.lowercase()}."
                    }) { Text("Con otro lector") }
                }
            )
        }
    }
}

private tailrec fun Context.buscarActividad(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.buscarActividad()
    else -> null
}
