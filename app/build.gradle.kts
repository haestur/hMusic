plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val ciVersionCode = providers.gradleProperty("haudio.versionCode")
    .orNull
    ?.toIntOrNull()
    ?: 100
val ciVersionName = providers.gradleProperty("haudio.versionName")
    .orNull
    ?.takeIf { it.isNotBlank() }
    ?: "1.0.0"

val releaseStorePath = providers.gradleProperty("android.injected.signing.store.file").orNull
    ?: providers.environmentVariable("HAUDIO_KEYSTORE_PATH").orNull
val releaseStorePassword = providers.gradleProperty("android.injected.signing.store.password").orNull
    ?: providers.environmentVariable("HAUDIO_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = providers.gradleProperty("android.injected.signing.key.alias").orNull
    ?: providers.environmentVariable("HAUDIO_KEY_ALIAS").orNull
val releaseKeyPassword = providers.gradleProperty("android.injected.signing.key.password").orNull
    ?: providers.environmentVariable("HAUDIO_KEY_PASSWORD").orNull
val hasReleaseSigning = !releaseStorePath.isNullOrBlank() &&
    file(releaseStorePath).exists() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "com.haudio"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.haudio"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = ciVersionCode
        versionName = ciVersionName

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning && !releaseStorePath.isNullOrBlank()) {
                storeFile = file(releaseStorePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE.md",
                "META-INF/LICENSE-notice.md",
            )
        }
    }

    lint {
        // Transitive JVM networking dependencies in :core:network reference optional desktop JDK packages.
        disable += "InvalidPackage"
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform()
        }
    }
}

configurations.configureEach {
    exclude(group = "xpp3", module = "xpp3")
    exclude(group = "xmlpull", module = "xmlpull")
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.sourceApi)
    implementation(projects.core.audioEngine)
    implementation(projects.core.tags)
    implementation(projects.core.database)
    implementation(projects.core.network)
    implementation(projects.core.designsystem)

    implementation(projects.feature.player)
    implementation(projects.feature.library)
    implementation(projects.feature.dsp)
    implementation(projects.feature.analyzer)
    implementation(projects.feature.tageditor)
    implementation(projects.feature.settings)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.bundles.compose)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.bundles.lifecycle)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.bundles.testing.unit)
    testRuntimeOnly(libs.junit5.engine)
}
