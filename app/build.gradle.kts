plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.kapt") }
android {
 namespace="dk.musicday.app"
 compileSdk=35
 defaultConfig { applicationId="dk.musicday.app"; minSdk=26; targetSdk=35; versionCode=12; versionName="0.2.1" }
 compileOptions { sourceCompatibility=JavaVersion.VERSION_17; targetCompatibility=JavaVersion.VERSION_17 }
 buildTypes { release { isMinifyEnabled=false } }
}
kotlin { jvmToolchain(17) }
dependencies {
 implementation("com.google.android.material:material:1.13.0")
 implementation("androidx.recyclerview:recyclerview:1.4.0")
 implementation("androidx.media3:media3-exoplayer:1.6.1")
 implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
 implementation("androidx.media3:media3-exoplayer-midi:1.6.1")
 implementation("androidx.media3:media3-exoplayer-dash:1.6.1")
 implementation("androidx.media3:media3-session:1.6.1")
 implementation("androidx.room:room-runtime:2.7.2")
 kapt("androidx.room:room-compiler:2.7.2")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("org.jsoup:jsoup:1.21.2")
 implementation("io.coil-kt:coil:2.7.0")
 testImplementation("junit:junit:4.13.2")
}
