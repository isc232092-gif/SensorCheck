
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
// Clave del dispositivo: se puede sobrescribir con local.properties
// (sensorcheck.clave) o la variable de entorno SENSORCHECK_CLAVE.
// la variable de entorno SENSORCHECK_CLAVE, para no dejarla en el repositorio.
val claveServidor: String = run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
    props.getProperty("sensorcheck.clave") ?: System.getenv("SENSORCHECK_CLAVE")
        ?: "kD4B8C5XN7ZgJmTuPZESV1D7iVMIckoz"
}

android {
    namespace = "com.example.sensorcheck"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.sensorcheck"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner =
            "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "CLAVE_SERVIDOR", "\"$claveServidor\"")
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // Sincronización de revisiones en segundo plano cuando vuelve la red
    implementation(libs.androidx.work.runtime.ktx)
    // Lectores biométricos (huella, rostro, iris) y prueba con BiometricPrompt
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)

    testImplementation(libs.junit)
    // org.json real para probar la serialización en la JVM (en Android es parte del sistema)
    testImplementation(libs.org.json)

    androidTestImplementation(
        platform(libs.androidx.compose.bom)
    )
    androidTestImplementation(
        libs.androidx.compose.ui.test.junit4
    )
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
