// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Firma de release: se lee de keystore.properties (no versionado) o de variables de entorno (CI).
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingValue(key: String, env: String): String? =
    keystoreProperties.getProperty(key) ?: System.getenv(env)

val releaseStoreFile = signingValue("storeFile", "MISLIBROS_KEYSTORE_FILE")

// Clave de Google Books: de local.properties (no versionado) o del entorno. Sin ella, ese catálogo no sale.
val googleBooksKey: String = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}.getProperty("googleBooksKey") ?: System.getenv("MISLIBROS_GOOGLE_BOOKS_KEY").orEmpty()

android {
    namespace = "com.ferlagod.mislibros"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.ferlagod.mislibros"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.0.2"

        buildConfigField("String", "GOOGLE_BOOKS_KEY", "\"${googleBooksKey.trim().replace("\\", "\\\\").replace("\"", "\\\"")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingValue("storePassword", "MISLIBROS_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "MISLIBROS_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "MISLIBROS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            versionNameSuffix = "-debug"
        }
        release {
            // R8: quita el código y los recursos que no se usan y acorta los nombres. Sus reglas
            // están en src/main/keepRules/rules.keep.
            optimization {
                enable = true
            }
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Los tests se reparten entre varios procesos: la mitad de los núcleos, para no ahogar el ordenador.
        unitTests.all { it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4) }
    }
    androidResources {
        // La app está solo en español: sobran los textos de las bibliotecas en otros 80 idiomas.
        localeFilters += "es"
    }
    packaging {
        // Ficheros de las bibliotecas que solo sirven al compilar.
        resources.excludes += listOf("kotlin/**", "META-INF/*.version", "META-INF/**/*.kotlin_module", "DebugProbesKt.bin", "META-INF/androidx/**/LICENSE.txt")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    // Base de datos local
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Red (Nextcloud y catálogos de libros) y sincronización en segundo plano
    implementation(libs.okhttp)
    implementation(libs.androidx.work.runtime.ktx)

    // Portadas
    implementation(libs.coil.compose)

    // Credenciales cifradas con el Keystore del móvil
    implementation(libs.androidx.security.crypto)

    // Escáner de ISBN: CameraX + ZXing (software libre, sin servicios de Google)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    testImplementation(libs.kotlinx.coroutines.test)
    // Pruebas de la sincronización contra un servidor WebDAV falso
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.okhttp.mockwebserver)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
