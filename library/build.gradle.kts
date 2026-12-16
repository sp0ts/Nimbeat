plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
}

// Biblioteca (fase 2): etiquetas, base de datos (D-50, D-51) y fuentes. Sin interfaz.
android {
    namespace = "app.nimbeat.library"
    compileSdk = 36

    defaultConfig {
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
    }

    // Los esquemas exportados sirven para probar las migraciones.
    sourceSets.getByName("test").assets.srcDir("$projectDir/schemas")

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Nombres de archivo con tildes en las pruebas de carpetas de red, como en Android (UTF-8).
        // SQLite de Robolectric en modo LEGACY (sqlite4java): el nativo falla con UnsatisfiedLinkError desde dev32 (en CI y aquí).
        unitTests.all {
            it.environment("LC_ALL", "C.UTF-8"); it.systemProperty("sun.jnu.encoding", "UTF-8")
            it.systemProperty("robolectric.sqliteMode", "LEGACY")
            // Servidor SFTP de prueba (sshd): algoritmos por JCA directo, sin sus envoltorios de proveedores.
            it.systemProperty("org.apache.sshd.security.registrars", "none")
            // En la CI, el error completo (con el mensaje y la línea) en el registro.
            it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL; events("failed") }
        }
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

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    api(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)
    api(libs.okhttp)
    // Carpetas de red (D-135): SMB, SFTP y FTP. Licencias Apache 2.0 y BSD (ver README).
    implementation(libs.smbj)
    implementation(libs.jsch)
    implementation(libs.commons.net)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.ftpserver.core)
    testImplementation(libs.sshd.sftp)
}
