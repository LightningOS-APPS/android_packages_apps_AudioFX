// LightningOS: temporary Gradle build for testing the redesign.
// The ROM still builds from Android.bp.
plugins {
    alias(libs.plugins.android.application)
}

val srcManifest = rootProject.file("AndroidManifest.xml")
val devManifest = file("build-manifest/AndroidManifest.xml")
devManifest.parentFile.mkdirs()
devManifest.writeText(
    srcManifest.readText()
        .replace(Regex("\\s+package=\"[^\"]+\""), "")
        .replace(Regex("<uses-sdk[^>]*/>"), "")
)

android {
    namespace = "org.lineageos.audiofx"
    compileSdk = 36
    defaultConfig {
        applicationId = "org.lineageos.audiofx"
        minSdk = 31
        targetSdk = 35
        versionCode = 20200
        versionName = "2.2.0-lightning"
    }
    buildTypes {
        getByName("debug") { applicationIdSuffix = ".dev" }
    }
    sourceSets.getByName("main") {
        java.srcDir("../src")
        res.srcDir("../res")
        manifest.srcFile(devManifest)
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.localbroadcastmanager:localbroadcastmanager:1.1.0")
    implementation("androidx.viewpager:viewpager:1.0.0")
    implementation("com.google.android.material:material:1.12.0")
}
