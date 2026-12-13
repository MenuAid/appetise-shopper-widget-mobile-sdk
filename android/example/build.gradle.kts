plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.appetise.example"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.appetise.tester"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // A partner app adds the published SDK instead: implementation("io.appetise:shopper:0.2.0")
    // Local module by default; `-PsdkVersion=0.2.0` builds against the published artifact.
    val sdkVersion = providers.gradleProperty("sdkVersion").orNull
    if (sdkVersion != null) implementation("io.appetise:shopper:$sdkVersion") else implementation(project(":sdk"))
}
