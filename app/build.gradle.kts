plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "io.github.prairietree.bookmediaplayer"
    compileSdk = 35

    val signingVariables = listOf(
        "SIGNING_KEYSTORE_PATH",
        "SIGNING_STORE_PASSWORD",
        "SIGNING_KEY_ALIAS",
        "SIGNING_KEY_PASSWORD",
    )
    if (signingVariables.any { System.getenv(it) != null }) {
        fun requiredSigningVariable(name: String): String =
            System.getenv(name)?.takeIf { it.isNotBlank() }
                ?: error("Missing required signing environment variable: $name")

        signingConfigs {
            create("ciRelease") {
                storeFile = file(requiredSigningVariable("SIGNING_KEYSTORE_PATH"))
                storePassword = requiredSigningVariable("SIGNING_STORE_PASSWORD")
                keyAlias = requiredSigningVariable("SIGNING_KEY_ALIAS")
                keyPassword = requiredSigningVariable("SIGNING_KEY_PASSWORD")
            }
        }
    }

    defaultConfig {
        applicationId = "io.github.prairietree.bookmediaplayer"
        minSdk = 34
        targetSdk = 35
        // Overridable from CI (e.g. -PappVersionName=1.2.0) so the About page
        // reflects the release tag; falls back to these defaults locally.
        versionCode = providers.gradleProperty("appVersionCode")
            .map { it.toIntOrNull() ?: error("appVersionCode must be an integer, got '$it'") }
            .getOrElse(1)
        versionName = providers.gradleProperty("appVersionName").getOrElse("0.1.0")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("ciRelease")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
