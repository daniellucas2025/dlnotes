plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.daniellucas.dlnotes"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.daniellucas.dlnotes"
        minSdk = 29
        targetSdk = 36
        versionCode = 111
        versionName = "1.0.27"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"https://github.com/daniellucas2025/dlnotes-releases/releases/latest/download/version.json\"")
        buildConfigField("String", "LICENSE_SERVER_URL", "\"https://kleusodcbivacifzlffp.supabase.co\"")
        buildConfigField("String", "LICENSE_SERVER_KEY", "\"sb_publishable_FT0RV-Rv8R_KCAU-YgkZkA_DvEt4SVA\"")
    }

    signingConfigs {
        create("fixed") {
            storeFile = file("../keystore/dlnotes-release.jks")
            storePassword = System.getenv("DLNOTES_STORE_PASS") ?: "dlnotes2026"
            keyAlias = "dlnotes"
            keyPassword = System.getenv("DLNOTES_KEY_PASS") ?: "dlnotes2026"
        }
    }

    flavorDimensions += "tier"
    productFlavors {
        create("full") {
            dimension = "tier"
            resValue("string", "app_name", "DL Notes")
            manifestPlaceholders["launcherFullEnabled"] = true
            manifestPlaceholders["launcherTestEnabled"] = false
            buildConfigField("boolean", "IS_LIMITED_TEST", "false")
        }
        create("limited") {
            dimension = "tier"
            applicationIdSuffix = ".teste"
            resValue("string", "app_name", "DL Notes")
            manifestPlaceholders["launcherFullEnabled"] = false
            manifestPlaceholders["launcherTestEnabled"] = true
            buildConfigField("boolean", "IS_LIMITED_TEST", "true")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("fixed")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.navigation:navigation-compose:2.9.5")
    implementation("androidx.browser:browser:1.9.0")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    // Editor de texto rico (Apache-2.0) — https://github.com/MohamedRejeb/compose-rich-editor
    implementation("com.mohamedrejeb.richeditor:richeditor-compose:1.0.0-rc13")
    // Extração e busca de texto em PDF (Apache-2.0)
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // Reconhecimento de escrita à mão offline (OCR)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Digitalizador de documentos (ML Kit Document Scanner)
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0-beta1")

    // Google Sign-In (Credential Manager) + Autorização Drive
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.android.gms:play-services-auth:21.3.0")

    implementation("androidx.room:room-runtime:2.8.2")
    implementation("androidx.room:room-ktx:2.8.2")
    ksp("androidx.room:room-compiler:2.8.2")
    // Suporte nativo a JPEG XL (.jxl)
    implementation("io.github.awxkee:jxl-coder:2.5.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
    testImplementation("org.json:json:20240303")
}
