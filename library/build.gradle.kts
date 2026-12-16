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
        unitTests.all {
            // Nombres de archivo con tildes, como en Android (UTF-8).
            it.environment("LC_ALL", "C.UTF-8")
            it.systemProperty("sun.jnu.encoding", "UTF-8")
            // NetFsTest corre en su propia JVM (tarea netFsTest, más abajo), nunca junto a Robolectric.
            it.exclude("**/NetFsTest*")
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

val netFsTestServers: Configuration by configurations.creating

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
    // Servidores FTP y SFTP de NetFsTest: para compilar las pruebas, pero fuera del classpath de las de Robolectric.
    testCompileOnly(libs.ftpserver.core)
    testCompileOnly(libs.sshd.sftp)
    netFsTestServers(libs.ftpserver.core)
    netFsTestServers(libs.sshd.sftp)
}

/*
 * Las carpetas de red (D-135) se prueban contra servidores reales (Apache FtpServer y MINA SSHD) en una JVM
 * aparte. En la misma JVM que Robolectric se rompen las dos cosas:
 * - sshd-sftp se registra como FileSystemProvider de java.nio. Cuando Robolectric extrae las fuentes de su
 *   runtime nativo (con /tmp vacío, como en CI) abre un jar con FileSystems.newFileSystem dentro de su sandbox;
 *   el JDK crea entonces el proveedor de SSHD, que carga sus clases con el classloader del sandbox y falla
 *   (ServiceConfigurationError). El runtime nativo queda a medias y todo SQLite da UnsatisfiedLinkError.
 * - Robolectric deja Conscrypt como primer proveedor de seguridad de la JVM, y SSHD guarda en estáticos las
 *   fábricas de claves que encontró: el servidor mezcla Conscrypt y SunEC en curve25519 y corta la conexión.
 */
val netFsTest = tasks.register<Test>("netFsTest") {
    description = "Carpetas de red (FTP y SFTP) contra servidores de prueba, en su propia JVM."
    group = "verification"
    val unitTest = tasks.named<Test>("testDebugUnitTest").get()
    testClassesDirs = unitTest.testClassesDirs
    classpath = unitTest.classpath + netFsTestServers
    include("**/NetFsTest*")
    useJUnit()
    // Nombres de archivo con tildes, como en Android (UTF-8).
    environment("LC_ALL", "C.UTF-8")
    systemProperty("sun.jnu.encoding", "UTF-8")
}
tasks.matching { it.name == "testDebugUnitTest" }.configureEach { dependsOn(netFsTest) }
