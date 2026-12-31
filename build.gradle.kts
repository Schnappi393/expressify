// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    // AGP 9 nutzt Built-in Kotlin. Das (nicht angewendete) KGP-Plugin hebt die Kotlin-Version auf den
    // Stand des Version Catalogs an, damit aktuelle Bibliotheken (Compose 1.12, Coil 3.6, ...) kompilieren.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
