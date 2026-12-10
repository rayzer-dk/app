plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "dk.rayzer.nexplay"
    compileSdk = 36
    defaultConfig {
        applicationId = "dk.rayzer.nexplay"
        minSdk = 29
        targetSdk = 36
        versionCode = 15
        versionName = "0.2.4"
    }
    flavorDimensions += "engine"
    productFlavors {
        create("lite") { dimension = "engine" }
        create("compat") {
            dimension = "engine"
            applicationIdSuffix = ".compat"
            ndk { abiFilters += "arm64-v8a" }
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildTypes { release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) } }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    val media3 = "1.9.4"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-exoplayer-rtsp:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-session:$media3")
    "compatImplementation"("androidx.fragment:fragment:1.8.9")
    "compatImplementation"("org.videolan.android:libvlc-all:3.7.5")
    testImplementation("junit:junit:4.13.2")
}
