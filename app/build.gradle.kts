import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
}
android {
    namespace = "com.dani.nocturne"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.dani.nocturne"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "1.2-notif-test"
    }
    buildTypes {\n        getByName("debug") {\n            applicationIdSuffix = ".test"\n        }\n    }\n    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
dependencies {
    implementation(project(":innertube"))
    implementation("androidx.media3:media3-session:1.6.1")
    implementation("androidx.media3:media3-common:1.6.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.jakewharton.timber:timber:5.0.1")
}
