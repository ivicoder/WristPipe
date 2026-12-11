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
    namespace = "app.wristpipe.phone"
    compileSdk = 37

    defaultConfig {
        // The phone and watch APKs must share an applicationId for the Wearable Data Layer.
        applicationId = "app.wristpipe"
        minSdk = 26
        targetSdk = 36
        versionCode = 11
        versionName = "0.4.7"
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
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
