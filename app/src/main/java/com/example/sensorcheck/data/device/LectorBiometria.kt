package com.example.sensorcheck.data.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import com.example.sensorcheck.domain.dispositivo.EstadoBiometrico
import com.example.sensorcheck.domain.dispositivo.InfoBiometrica
import com.example.sensorcheck.domain.dispositivo.TipoBiometrico

/**
 * Detecta los lectores biométricos. Los lectores de huella y rostro no
 * aparecen en SensorManager: se consultan con PackageManager y BiometricManager.
 * FingerprintManager ya no forma parte del SDK público (API 37), así que no hay
 * forma pública de consultar ni autenticar solo la huella.
 */
object LectorBiometria {

    fun leer(contexto: Context): InfoBiometrica {
        val app = contexto.applicationContext
        val pm = app.packageManager
        val tipos = buildSet {
            if (pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) add(TipoBiometrico.HUELLA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (pm.hasSystemFeature(PackageManager.FEATURE_FACE)) add(TipoBiometrico.ROSTRO)
                if (pm.hasSystemFeature(PackageManager.FEATURE_IRIS)) add(TipoBiometrico.IRIS)
            }
        }
        val manager = BiometricManager.from(app)
        return InfoBiometrica(
            tipos = tipos,
            fuerte = estado(manager, BIOMETRIC_STRONG),
            debil = estado(manager, BIOMETRIC_WEAK)
        )
    }

    private fun estado(manager: BiometricManager, autenticadores: Int): EstadoBiometrico =
        runCatching {
            when (manager.canAuthenticate(autenticadores)) {
                BiometricManager.BIOMETRIC_SUCCESS -> EstadoBiometrico.DISPONIBLE
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> EstadoBiometrico.SIN_REGISTRO
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> EstadoBiometrico.SIN_HARDWARE
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> EstadoBiometrico.NO_DISPONIBLE
                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> EstadoBiometrico.ACTUALIZACION_REQUERIDA
                BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> EstadoBiometrico.NO_SOPORTADO
                else -> EstadoBiometrico.DESCONOCIDO
            }
        }.getOrDefault(EstadoBiometrico.DESCONOCIDO)

    /** Abre el registro de huella/rostro (Android 11+) o, si no existe, los ajustes de seguridad. */
    fun abrirRegistro(contexto: Context) {
        val intentos = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(
                    Intent(Settings.ACTION_BIOMETRIC_ENROLL)
                        .putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BIOMETRIC_WEAK)
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                add(Intent(Settings.ACTION_FINGERPRINT_ENROLL))
            }
            add(Intent(Settings.ACTION_SECURITY_SETTINGS))
        }
        intentos.firstOrNull { abrir(contexto, it) }
    }

    private fun abrir(contexto: Context, intent: Intent): Boolean = runCatching {
        contexto.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}
