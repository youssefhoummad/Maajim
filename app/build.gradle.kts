plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.temzit.maajim"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.temzit.maajim"
        minSdk = 26
        targetSdk = 35
        versionCode = 53
        versionName = "0.1.53"
    }
    signingConfigs {
        create("release") {
            val ks = System.getenv("MAAJIM_KEYSTORE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("MAAJIM_STORE_PASS")
                keyAlias = "maajim"
                keyPassword = System.getenv("MAAJIM_KEY_PASS")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (System.getenv("MAAJIM_KEYSTORE") != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    // A second build of the same app with no packs inside, for a download that is a few megabytes: the
    // workflow passes -PnoPacks and the assets come from an empty directory instead.
    sourceSets["main"].assets.srcDir(rootProject.file(if (project.hasProperty("noPacks")) "build-packs-empty" else "build-packs"))
    androidResources { noCompress += "maj" }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin", "kotlin-tooling-metadata.json") }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
