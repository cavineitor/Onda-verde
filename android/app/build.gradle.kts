import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Endereços configuráveis em android/local.properties (não versionar chaves):
//   ondaverde.api=http://192.168.0.10:8080
//   ondaverde.valhalla=http://192.168.0.10:8002
//   ondaverde.photon=https://photon.komoot.io
//   ondaverde.style=https://tiles.openfreemap.org/styles/liberty
//   ondaverde.tomtomKey=   (opcional: camada de trânsito)
val local = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun cfg(key: String, default: String) = "\"" + (local.getProperty(key) ?: default) + "\""

android {
    namespace = "br.com.ondaverde"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.ondaverde"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "API_URL", cfg("ondaverde.api", "http://10.0.2.2:8080"))
        buildConfigField("String", "VALHALLA_URL", cfg("ondaverde.valhalla", "http://10.0.2.2:8002"))
        buildConfigField("String", "PHOTON_URL", cfg("ondaverde.photon", "https://photon.komoot.io"))
        buildConfigField("String", "MAP_STYLE", cfg("ondaverde.style", "https://tiles.openfreemap.org/styles/liberty"))
        buildConfigField("String", "TOMTOM_KEY", cfg("ondaverde.tomtomKey", ""))
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")

    implementation("org.maplibre.gl:android-sdk:11.8.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    testImplementation("junit:junit:4.13.2")
}
