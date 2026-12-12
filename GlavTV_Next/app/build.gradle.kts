plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
val privatePhpJni = providers.gradleProperty("privatePhpJni").orNull
android {
    if (privatePhpJni != null) {
        val staged = file(privatePhpJni)
        require(staged.isDirectory) { "Run legacy-runtime/stage-native-probe.py first" }
        sourceSets.getByName("debug").jniLibs.srcDir(staged)
        packaging.jniLibs.useLegacyPackaging = true
    }
    namespace = "com.glavtvnext.player"
    compileSdk = providers.gradleProperty("androidCompileSdk").orNull?.toInt() ?: 36
    defaultConfig { applicationId = "com.glavtvnext.player"; minSdk = 26; targetSdk = providers.gradleProperty("androidTargetSdk").orNull?.toInt() ?: 36; versionCode = 31; versionName = "0.3.8"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-exoplayer-hls:1.8.0")
    implementation("androidx.media3:media3-exoplayer-dash:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.8.0")
    implementation("androidx.media3:media3-exoplayer-smoothstreaming:1.8.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    implementation("org.jsoup:jsoup:1.21.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
