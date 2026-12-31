import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Sicherstellen, dass das Android SDK auf CachyOS gefunden wird (local.properties -> sdk.dir).
run {
    val localPropertiesFile = rootProject.file("local.properties")
    val defaultSdkDir = "/home/${System.getProperty("user.name")}/Android/Sdk"
    val properties = Properties()
    if (localPropertiesFile.exists()) {
        localPropertiesFile.inputStream().use { properties.load(it) }
    }
    val configuredSdk = properties.getProperty("sdk.dir")
    if (configuredSdk.isNullOrBlank() || !file(configuredSdk).exists()) {
        if (file(defaultSdkDir).exists()) {
            properties.setProperty("sdk.dir", defaultSdkDir)
            localPropertiesFile.outputStream().use { properties.store(it, "Android SDK location (CachyOS)") }
            logger.lifecycle("local.properties: sdk.dir auf $defaultSdkDir gesetzt")
        }
    }
}

android {
    namespace = "com.spotify.expressive"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.spotify.expressive"
        minSdk = 31
        targetSdk = 37
        versionCode = 28
        versionName = "1.10.11"

        ndk {
            // Moderne Android-12+-Smartphones (minSdk 31) nutzen 64-Bit ARM (arm64-v8a);
            // entfernt Emulator- (x86/x86_64) und 32-Bit-Duplikate von ML Kit ohne Funktionsverlust.
            abiFilters += "arm64-v8a"
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Optionaler eigener Release-Keystore via keystore.properties (Opt-in).
    // Ohne keystore.properties bleibt die bisherige Signatur erhalten, damit Spotify App Remote SHA-1,
    // adb install -r und Auto-Updater ohne Neuinstallation weiterfunktionieren.
    val keystorePropertiesFile = rootProject.file("keystore.properties")
    val keystoreProperties = Properties()
    val hasReleaseKeystore = if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
        val storeFilePath = keystoreProperties.getProperty("storeFile")?.trim().orEmpty()
        storeFilePath.isNotEmpty() &&
            rootProject.file(storeFilePath).exists() &&
            !keystoreProperties.getProperty("storePassword").isNullOrBlank() &&
            !keystoreProperties.getProperty("keyAlias").isNullOrBlank() &&
            !keystoreProperties.getProperty("keyPassword").isNullOrBlank()
    } else {
        false
    }

    if (hasReleaseKeystore) {
        signingConfigs {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile").trim())
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        jniLibs {
            // Komprimiert native ML-Kit-.so-Dateien innerhalb der Release-APK für deutlich kleinere Downloads
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "androidx.compose.material3.ExperimentalMaterial3Api",
        )
    }
}

dependencies {
    // Lokales Spotify App Remote SDK (+ Gson ist zwingend für dessen JSON-Mapper)
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
    implementation(libs.gson)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.graphics.shapes)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)

    // Navigation (typsicher) + Serialization
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // Netzwerk
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization.converter)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)

    // Bilder & Farben
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.androidx.palette.ktx)

    // Persistenz & Login
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.browser)

    // On-Device Live-Übersetzung & Spracherkennung (Google ML Kit)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
