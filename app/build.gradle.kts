plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.eqra.lee"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.eqra.lee"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "0.4.0"
    }
}

dependencies {
    implementation("com.rmtheis:tess-two:9.1.0")
}
