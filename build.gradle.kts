// Top-level build configuration for BurstPick.
//
// Versions are pinned in gradle/libs.versions.toml as a deliberate toolchain
// decision for M0:
//   AGP 8.13.2 + Gradle 8.13 + JDK 17
//   Kotlin 2.3.0 (Compose compiler ships with KGP from 2.0 onward)
//   Compose BOM 2025.10.00
// See docs/plan.md section 8 (Milestones) for the full baseline and upgrade
// guidance: bump all pins in one PR and re-run the full M0 gate.
//
// Repositories are declared once, in settings.gradle.kts (pluginManagement +
// dependencyResolutionManagement).

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
