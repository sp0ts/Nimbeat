plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// La misma firma fija que la app (D-350), solo en GitHub Actions.
val keystoreFile = System.getenv("NIMBEAT_KEYSTORE_FILE").orEmpty().trim()
val keystorePassword = System.getenv("NIMBEAT_KEYSTORE_PASSWORD").orEmpty().trim()

android {
    namespace = "app.nimbeat.lab"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        // Fase 0: app de laboratorio. Usa un ID propio para no ocupar app.nimbeat (D-04).
        applicationId = "app.nimbeat.lab"
        minSdk = 28
        targetSdk = 36
        versionCode = 6
        versionName = "0.0.6-lab"
    }

    signingConfigs {
        if (keystoreFile.isNotEmpty()) create("nimbeat") {
            storeFile = file(keystoreFile)
            storePassword = keystorePassword
            keyAlias = "nimbeat"
            keyPassword = keystorePassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("nimbeat") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":engine"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
}
