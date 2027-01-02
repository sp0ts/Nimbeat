import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// App keys públicas (D-84): gradle.properties, o local.properties si se quiere usar otra sin tocar el repositorio.
val localProps = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }
val dropboxAppKey = localProps.getProperty("nimbeat.dropboxAppKey") ?: providers.gradleProperty("nimbeat.dropboxAppKey").get()
// Tidal (D-132): claves de cliente fuera del repositorio. local.properties en el PC, o variables de entorno
// (secretos de GitHub Actions). Sin ellas la app compila igual, con Tidal desactivado.
fun tidalKey(name: String, env: String): String =
    (localProps.getProperty("nimbeat.tidal.$name")?.takeIf { it.isNotBlank() } ?: System.getenv(env)).orEmpty().trim()
val tidalKeys = mapOf(
    "TIDAL_DEVICE_CLIENT_ID" to tidalKey("deviceClientId", "NIMBEAT_TIDAL_DEVICE_CLIENT_ID"),
    "TIDAL_DEVICE_CLIENT_SECRET" to tidalKey("deviceClientSecret", "NIMBEAT_TIDAL_DEVICE_CLIENT_SECRET"),
    "TIDAL_PKCE_CLIENT_ID" to tidalKey("pkceClientId", "NIMBEAT_TIDAL_PKCE_CLIENT_ID"),
    "TIDAL_PKCE_CLIENT_SECRET" to tidalKey("pkceClientSecret", "NIMBEAT_TIDAL_PKCE_CLIENT_SECRET"),
)

// Firma fija de los APK (D-350): un almacén de claves fuera del repositorio. local.properties en el PC, o variables de
// entorno (GitHub Actions). Sin él se usa la clave de depuración, que es distinta en cada máquina.
val keystoreFile = (localProps.getProperty("nimbeat.keystore.file") ?: System.getenv("NIMBEAT_KEYSTORE_FILE")).orEmpty().trim()
val keystorePassword = (localProps.getProperty("nimbeat.keystore.password") ?: System.getenv("NIMBEAT_KEYSTORE_PASSWORD")).orEmpty().trim()

fun tidalMethod(method: String): String =
    if (tidalKeys.getValue("TIDAL_${method}_CLIENT_ID").isNotBlank() &&
        tidalKeys.getValue("TIDAL_${method}_CLIENT_SECRET").isNotBlank()) "configurado" else "sin configurar"

logger.lifecycle("Tidal · código: ${tidalMethod("DEVICE")} · acceso web: ${tidalMethod("PKCE")}")

android {
    namespace = "app.nimbeat"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "app.nimbeat"   // D-04
        minSdk = 28
        targetSdk = 36
        versionCode = 60
        versionName = "0.1.0-dev60"
        buildConfigField("String", "DROPBOX_APP_KEY", "\"$dropboxAppKey\"")
        tidalKeys.forEach { (name, value) -> buildConfigField("String", name, "\"$value\"") }
        manifestPlaceholders["dropboxScheme"] = "db-$dropboxAppKey"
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
            // La firma de publicación en Play se decide aparte (fase 8).
            signingConfig = signingConfigs.findByName("nimbeat") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Los 512 MB de fábrica no alcanzan desde que hay pruebas en varias versiones de Android.
        unitTests.all { it.maxHeapSize = "2g" }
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
    implementation(project(":library"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.hiddenapibypass)
    // Descargas sin conexión que siguen con la app cerrada (D-141).
    implementation(libs.work.runtime)   // códec Bluetooth (D-139): llegar a las funciones no públicas de Android
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.media3.session)   // solo la sesión multimedia (D-16)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    // D-176: desenfoque real del fondo solo en barra, mini y hojas. En Android 9–11 se usa vidrio más opaco sin blur.
    implementation(libs.haze)
    // Chromecast (fase 4c, D-124): el framework de Cast de Google (no es de código abierto; necesita Google Play Services).
    implementation(libs.play.services.cast.framework)
    implementation(libs.androidx.mediarouter)

    // Pruebas de la interfaz en el PC (Robolectric): la nube no tiene emulador.
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.okhttp.mockwebserver)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
