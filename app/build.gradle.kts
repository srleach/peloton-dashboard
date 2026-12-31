plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/** Releases are tagged v<this>. Two digits at most for the last two parts, or versionCode would collide. */
val appVersion = "1.1.1"
val keystore = providers.environmentVariable("PELODASH_KEYSTORE").orNull

android {
    namespace = "dev.homelab.pelodash"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.homelab.pelodash"
        // The original Peloton Bike (PLTN-RB1VQ) runs Android 11.
        minSdk = 30
        targetSdk = 33
        versionCode = appVersion.split(".").map(String::toInt).let { (major, minor, patch) -> major * 10_000 + minor * 100 + patch }
        versionName = appVersion
        // A fork's own builds look for updates in the fork.
        val repo = providers.environmentVariable("GITHUB_REPOSITORY").getOrElse("srleach/peloton-dashboard")
        buildConfigField("String", "UPDATE_REPO", "\"$repo\"")
    }
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("PELODASH_KEYSTORE_PASSWORD").get()
                keyAlias = "pelodash"
                keyPassword = storePassword
            }
        }
    }
    buildTypes {
        debug {
            // Installs beside the real app with its own data, for testing on the bike.
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "PeloDash test")
        }
        release {
            resValue("string", "app_name", "PeloDash")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Without the release key a local build still installs, but not over a published one.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        // The test app at full speed. The debug build is too slow on the bike to judge smoothness.
        create("trial") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "PeloDash test")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint { disable += "ExpiredTargetSdkVersion" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    // Android's own org.json is only a stub in unit tests.
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
