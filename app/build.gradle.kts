plugins {
    id("com.android.application")
}

android {
    namespace = "id.droidsudo"
    compileSdk = 37

    defaultConfig {
        applicationId = "id.droidsudo"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.biometric:biometric:1.1.0")
}
