plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.burstpick.camera"
    compileSdk = 37
    compileSdkMinor = 2

    // Version numbers are derived, never hard-coded. A constant versionCode is
    // what made every rebuild a "downgrade" that Android refused to install over
    // the previous one (INSTALL_FAILED_VERSION_DOWNGRADE).
    //
    // versionCode tracks the git commit count, so it rises with every commit and
    // is monotonic along the branch history that gets installed. Release builds
    // may override it (BURSTPICK_VERSION_CODE) when a tag has to be re-cut.
    val gitCommitCount = providers.exec {
        commandLine("git", "rev-list", "--count", "HEAD")
    }.standardOutput.asText.map { it.trim().toIntOrNull() ?: 1 }.orElse(1)

    val overrideCode = providers.environmentVariable("BURSTPICK_VERSION_CODE")
        .map { it.toIntOrNull() }

    // A tagged commit is a real release and takes its name from the tag;
    // anything else is a development build and says so. `git tag --points-at`
    // exits 0 with empty output when nothing matches, unlike
    // `git describe --exact-match`, which exits 128 and would fail the build on
    // every ordinary commit.
    val exactTag = providers.exec {
        commandLine("git", "tag", "--points-at", "HEAD", "--list", "v*")
    }.standardOutput.asText.map { it.lines().firstOrNull { l -> l.isNotBlank() }?.trim() ?: "" }

    val baseVersion = "0.1.0"
    val derivedName = exactTag.zip(gitCommitCount) { tag, count ->
        if (tag.startsWith("v") && tag.length > 1) tag.removePrefix("v") else "$baseVersion-dev.$count"
    }.orElse("$baseVersion-dev")

    defaultConfig {
        applicationId = "com.burstpick.camera"
        minSdk = 31
        targetSdk = 37
        versionCode = overrideCode.orElse(gitCommitCount).get().coerceAtLeast(1)
        versionName = providers.environmentVariable("BURSTPICK_VERSION_NAME")
            .orElse(derivedName)
            .get()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Declared before buildTypes so `findByName("release")` below resolves.
    // Configured only when the keystore is supplied via environment variables
    // (CI does this from repository secrets); otherwise the release build still
    // assembles unsigned so a contributor can build without keys.
    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("BURSTPICK_KEYSTORE_PATH")
            if (keystorePath != null && file(keystorePath).exists()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("BURSTPICK_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BURSTPICK_KEY_ALIAS")
                keyPassword = System.getenv("BURSTPICK_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // AGP 9 built-in Kotlin: kotlin.compilerOptions.jvmTarget defaults to this
    // targetCompatibility, so no separate kotlin block is needed.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    // Fails the build on lint errors instead of only warning, and points at
    // app/lint.xml where the documented exceptions live.
    lint {
        lintConfig = file("lint.xml")
        warningsAsErrors = true
        abortOnError = true
        checkDependencies = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    // Declared now, first used in M1 (camera) and M4 (analysis).
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.camerax.extensions)
    implementation(libs.mlkit.face.detection)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.exifinterface)
    implementation(libs.coil.compose)
    implementation(libs.compose.material.icons.extended)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
}
