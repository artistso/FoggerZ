plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.foggerz.engine.gl"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-model"))
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
}
