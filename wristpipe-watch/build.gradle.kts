plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val wristpipeStoreFile = System.getenv("WRISTPIPE_KEYSTORE_PATH")
val wristpipeStorePassword = System.getenv("WRISTPIPE_KEYSTORE_PASSWORD")
val wristpipeKeyAlias = System.getenv("WRISTPIPE_KEY_ALIAS")
val wristpipeKeyPassword = System.getenv("WRISTPIPE_KEY_PASSWORD")
val wristpipeSigningConfigured = listOf(
    wristpipeStoreFile,
    wristpipeStorePassword,
    wristpipeKeyAlias,
    wristpipeKeyPassword
).all { !it.isNullOrBlank() }

android {
    namespace = "app.wristpipe.watch"
    compileSdk = 37

    defaultConfig {
        // Must match the phone module so both apps can communicate through the Data Layer.
        applicationId = "app.wristpipe"
        minSdk = 30
        targetSdk = 36
        versionCode = 28
        versionName = "0.7.3"
    }

    signingConfigs {
        if (wristpipeSigningConfigured) {
            create("wristpipe") {
                storeFile = file(wristpipeStoreFile!!)
                storePassword = wristpipeStorePassword
                keyAlias = wristpipeKeyAlias
                keyPassword = wristpipeKeyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (wristpipeSigningConfigured) {
                signingConfig = signingConfigs.getByName("wristpipe")
            }
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    implementation("androidx.wear.compose:compose-ui-tooling:1.7.2")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation("androidx.wear:wear-ongoing:1.1.0")
    implementation("androidx.core:core-ktx:1.19.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
