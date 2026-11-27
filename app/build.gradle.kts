plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.nubo.pet"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nubo.pet"
        minSdk = 26
        targetSdk = 35
        // cada compilación de GitHub sube el número de versión: así Android acepta la actualización
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = "2.11.0"
        // solo arquitecturas de móviles reales: APK mucho más ligero
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Firma FIJA: Android solo actualiza una app si todas las versiones llevan la misma firma.
    // En GitHub la clave vive en la caché privada de Actions (NUBO_KEYSTORE); en tu ordenador se usa la de depuración.
    val ks = System.getenv("NUBO_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        create("nubo") {
            if (ks != null) {
                storeFile = ks; storePassword = "nubo-ajolote"; keyAlias = "nubo"; keyPassword = "nubo-ajolote"
            } else {
                initWith(getByName("debug"))
            }
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("nubo") }
        release {
            // R8: reduce y optimiza el APK
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("nubo")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // IA local (sin internet) con un modelo Gemma en formato .task
    implementation("com.google.mediapipe:tasks-genai:0.10.22")
}
