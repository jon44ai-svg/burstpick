// Top-level build configuration for BurstPick.
//
// Toolchain pins live in gradle/libs.versions.toml (single source of truth):
//   AGP 9.5.3 + Gradle 9.9.3 + Java 25 LTS + Kotlin 2.5.0
//   Compose BOM 2026.12.00, compileSdk/targetSdk 37
// See docs/plan.md section 8 (Milestones) for the baseline; bump the pins in
// one PR and re-run the full M0 gate.
//
// Repositories are declared once, in settings.gradle.kts (pluginManagement +
// dependencyResolutionManagement).
//
// AGP 9 ships built-in Kotlin support, so org.jetbrains.kotlin.android is
// deliberately absent. Only the Kotlin compiler plugins Compose and
// kotlinx.serialization need are applied.

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
