plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.foggerz.core.common"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.coroutines.core)
    testImplementation(libs.junit)
}
