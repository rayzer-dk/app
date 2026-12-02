plugins { id("com.android.application"); id("com.google.devtools.ksp") }
val sdk = providers.gradleProperty("musicdaySdk").map(String::toInt).orElse(37)
android {
 namespace="dk.musicday.app"
 compileSdk=sdk.get()
 defaultConfig { applicationId="dk.musicday.app"; minSdk=26; targetSdk=sdk.get(); versionCode=3; versionName="0.1.2" }
 compileOptions { sourceCompatibility=JavaVersion.VERSION_17; targetCompatibility=JavaVersion.VERSION_17 }
 buildTypes { release { isMinifyEnabled=false } }
}
dependencies {
 implementation("com.google.android.material:material:1.14.0")
 implementation("androidx.recyclerview:recyclerview:1.4.0")
 implementation("androidx.media3:media3-exoplayer:1.11.1")
 implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
 implementation("androidx.media3:media3-session:1.11.1")
 implementation("androidx.room:room-runtime:2.8.5")
 ksp("androidx.room:room-compiler:2.8.5")
 implementation("com.squareup.okhttp3:okhttp:5.5.1")
 implementation("io.coil-kt.coil3:coil:3.6.3")
 implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
 testImplementation("junit:junit:4.13.2")
}
