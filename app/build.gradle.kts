plugins {
    id("com.android.application")
}

android {
    namespace = "id.mychnlan.takeapict"
    compileSdk = 36

    defaultConfig {
        applicationId = "id.mychnlan.takeapict"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
}

dependencies {
    implementation("com.garmin.connectiq:ciq-companion-app-sdk:2.4.0")
}
