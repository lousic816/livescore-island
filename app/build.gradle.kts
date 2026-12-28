plugins { id("com.android.application") }
android {
    namespace = "com.livescoreisland.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.livescoreisland.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.3"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
}