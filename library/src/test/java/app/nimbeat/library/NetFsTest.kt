package app.nimbeat.library

import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.net.FtpFs
import app.nimbeat.library.net.NetAddress
import app.nimbeat.library.net.NetAuthException
import app.nimbeat.library.net.NetFile
import app.nimbeat.library.net.RemoteFs
import app.nimbeat.library.net.SftpFs
import app.nimbeat.library.net.SmbFs
import org.junit.Assume.assumeTrue
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.apache.ftpserver.FtpServerFactory
import org.apache.ftpserver.listener.ListenerFactory
import org.apache.ftpserver.usermanager.PropertiesUserManagerFactory
import org.apache.ftpserver.usermanager.impl.BaseUser
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Carpetas de red (D-135) contra servidores de prueba reales: FTP (Apache FtpServer) y SFTP (Apache MINA SSHD). */
class NetFsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val song = ByteArray(200_000) { (it * 13 % 241).toByte() }
    private val other = ByteArray(5_000) { 7 }

    private fun all(fs: RemoteFs): List<NetFile> = ArrayList<NetFile>().also { out -> fs.walk { out += it } }.sortedBy { it.path }

    private fun streamed(fs: RemoteFs, path: String, offset: Long) = ByteArrayOutputStream().also { o -> fs.stream(path, offset) { it.copyTo(o) } }.toByteArray()

    /** Lo mismo para todos: recorre subcarpetas, salta las ocultas, lee trozos y lee desde una posición. */
    private fun checkFs(fs: RemoteFs) {
        val files = all(fs)
        assertEquals(listOf("Rock/Soda Stereo/01 - Prófugos.flac", "Rock/cover.jpg", "suelto.mp3"), files.map { it.path })
        assertEquals(song.size.toLong(), files[0].size)
        val (folders, audioHere) = fs.folders("")
        assertEquals(listOf("Rock"), folders.map { it.name })
        assertEquals(1, audioHere)
        assertEquals(listOf("Rock/Soda Stereo"), fs.folders("Rock").first.map { it.path })
        assertArrayEquals(song.copyOfRange(0, 4096), fs.read("Rock/Soda Stereo/01 - Prófugos.flac", 0, 4096))
        assertArrayEquals(song.copyOfRange(150_000, 160_000), fs.read("Rock/Soda Stereo/01 - Prófugos.flac", 150_000, 10_000))
        // Leer de nuevo en la misma conexión (las lecturas de etiquetas cortan antes del final).
        assertArrayEquals(song.copyOfRange(10, 20), fs.read("Rock/Soda Stereo/01 - Prófugos.flac", 10, 10))
        assertArrayEquals(song.copyOfRange(123_456, song.size), streamed(fs, "Rock/Soda Stereo/01 - Prófugos.flac", 123_456))
    }

    /** La misma carpeta para los dos servidores, con una carpeta oculta que no debe aparecer. */
    private fun musicTree(): File {
        val root = tmp.newFolder("raiz")
        File(root, "musica/Rock/Soda Stereo").mkdirs()
        File(root, "musica/.oculta").mkdirs()
        File(root, "musica/Rock/Soda Stereo/01 - Prófugos.flac").writeBytes(song)
        File(root, "musica/Rock/cover.jpg").writeBytes(other)
        File(root, "musica/suelto.mp3").writeBytes(other)
        File(root, "musica/.oculta/nada.flac").writeBytes(other)
        return root
    }

    @Test fun ftp() {
        val root = musicTree()
        val factory = FtpServerFactory()
        val listener = ListenerFactory().apply { port = 0 }.createListener()
        factory.addListener("default", listener)
        factory.userManager = PropertiesUserManagerFactory().apply { file = File(tmp.root, "users.properties").apply { createNewFile() } }.createUserManager().apply {
            save(BaseUser().apply { name = "ana"; password = "clave"; homeDirectory = root.path })
        }
        val ftp = factory.createServer()
        ftp.start()
        try {
            val address = NetAddress.parse("ftp://127.0.0.1:${listener.port}/musica")
            assertEquals(SourceKind.FTP, address.kind)
            FtpFs(address, "ana", "clave").use(::checkFs)
            try { FtpFs(address, "ana", "mala").use { it.folders("") }; fail() } catch (e: NetAuthException) { }
        } finally {
            ftp.stop()
        }
    }

    @Test fun sftpChecksTheHostKeyBeforeSendingThePassword() {
        val root = musicTree()
        val attempts = AtomicInteger()
        // El servidor SSH de prueba busca los algoritmos con JCA directo (org.apache.sshd.security.registrars=none, en
        // build.gradle.kts): en la CI, con el envoltorio de SunJCE de sshd no veía ningún intercambio de claves.
        val moved = java.security.Security.getProviders().withIndex().filter { it.value.name.contains("conscrypt", ignoreCase = true) }
        moved.forEach { java.security.Security.removeProvider(it.value.name) }
        val sshd = SshServer.setUpDefaultServer().apply {
            port = 0
            keyPairProvider = SimpleGeneratorHostKeyProvider(File(tmp.root, "host.ser").toPath())
            setPasswordAuthenticator { u, p, _ -> attempts.incrementAndGet(); u == "ana" && p == "clave" }
            subsystemFactories = listOf(SftpSubsystemFactory())
            fileSystemFactory = VirtualFileSystemFactory(root.toPath())
        }
        // Solo intercambios que no dependen de X25519: en la CI, con BouncyCastle registrado, las claves X25519 salían de
        // dos proveedores distintos y el servidor respondía "Unsupported key type".
        sshd.keyExchangeFactories = sshd.keyExchangeFactories.filter { it.name == "ecdh-sha2-nistp256" || it.name == "diffie-hellman-group14-sha256" }
        // Lo que falle del lado del servidor, para el mensaje de error (sshd no deja registro en las pruebas).
        val serverErrors = java.util.concurrent.CopyOnWriteArrayList<String>()
        sshd.addSessionListener(object : org.apache.sshd.common.session.SessionListener {
            override fun sessionException(session: org.apache.sshd.common.session.Session, t: Throwable) {
                serverErrors += t.toString() + " ← " + (t.cause?.toString() ?: "")
            }
            override fun sessionNegotiationEnd(session: org.apache.sshd.common.session.Session, c: MutableMap<org.apache.sshd.common.kex.KexProposalOption, String>?,
                s: MutableMap<org.apache.sshd.common.kex.KexProposalOption, String>?, n: MutableMap<org.apache.sshd.common.kex.KexProposalOption, String>?, r: Throwable?) {
                if (r != null) serverErrors += "negociación: $r"
            }
        })
        if (sshd.keyExchangeFactories.isNullOrEmpty()) {
            // Diagnóstico para la CI: qué proveedores hay y qué intercambios ve como disponibles el servidor de prueba.
            val providers = java.security.Security.getProviders().joinToString { it.name }
            val dh = org.apache.sshd.common.kex.BuiltinDHFactories.VALUES.joinToString { "${it.name}=${it.isSupported}" }
            fail("Sin intercambios de claves. Proveedores: $providers. DH: $dh. Registrados por sshd: " +
                org.apache.sshd.common.util.security.SecurityUtils.getRegisteredProviders())
        }
        sshd.start()
        try {
            val address = NetAddress.parse("sftp://127.0.0.1:${sshd.port}/musica")
            var seen: String? = null
            try {
                SftpFs(address, "ana", "clave", null) { seen = it }.use(::checkFs)
            } catch (e: java.io.IOException) {
                throw AssertionError("${e.message} · servidor: $serverErrors · KEX: ${sshd.keyExchangeFactories.map { it.name }}", e)
            }
            assertNotNull(seen)
            // Con la huella guardada conecta igual.
            SftpFs(address, "ana", "clave", seen).use { assertEquals(1, it.folders("").second) }
            // Otra huella (otro equipo): no conecta y la clave no se llega a enviar.
            val before = attempts.get()
            try { SftpFs(address, "ana", "clave", "SHA256:otra").use { it.folders("") }; fail() } catch (e: NetAuthException) { }
            assertEquals(before, attempts.get())
            try { SftpFs(address, "ana", "mala", seen).use { it.folders("") }; fail() } catch (e: NetAuthException) { }
        } finally {
            sshd.stop(true)
            moved.forEach { java.security.Security.insertProviderAt(it.value, it.index + 1) }
        }
    }

    /**
     * SMB contra un Samba real, si hay uno en 127.0.0.1:4445 con la carpeta "Musica" (usuario ana, clave clave) y el
     * mismo árbol que [musicTree]. En la nube de desarrollo se levanta a mano; en otros equipos la prueba se salta.
     */
    @Test fun smbAgainstLocalSamba() {
        val up = runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", 4445), 500) } }.isSuccess
        assumeTrue("Sin Samba local en el puerto 4445", up)
        val address = NetAddress.parse("smb://127.0.0.1:4445/Musica")
        assertEquals("Musica", address.share)
        SmbFs(address, "ana", "clave").use(::checkFs)
        SmbFs(NetAddress.parse("smb://127.0.0.1:4445/Musica/Rock"), "WORKGROUP\\ana", "clave").use {
            assertEquals(listOf("Soda Stereo"), it.folders("").first.map { f -> f.name })
        }
        try { SmbFs(address, "ana", "mala").use { it.folders("") }; fail() } catch (e: NetAuthException) { }
        try { SmbFs(NetAddress.parse("smb://127.0.0.1:4445/NoExiste"), "ana", "clave").use { it.folders("") }; fail() } catch (e: java.io.IOException) { }
    }

    @Test fun parsesAddresses() {
        NetAddress.parse("\\\\NAS\\Musica\\Rock y Pop").let {
            assertEquals(SourceKind.SMB, it.kind); assertEquals("NAS", it.host); assertEquals("Musica", it.share); assertEquals("Rock y Pop", it.inShare)
            assertEquals("smb://NAS/Musica/Rock y Pop", it.toString())
        }
        NetAddress.parse("192.168.1.10/Musica", SourceKind.SMB).let { assertEquals(445, it.port); assertEquals("Musica", it.share) }
        NetAddress.parse("sftp://nas:2222/home/ana/M%C3%BAsica").let { assertEquals(2222, it.port); assertEquals("home/ana/Música", it.path) }
        NetAddress.parse("nas.local/musica", SourceKind.FTP).let { assertEquals("ftp", it.scheme); assertEquals(21, it.port) }
        NetAddress.parse("ftps://nas/musica").let { assertEquals(true, it.secure); assertEquals(SourceKind.FTP, it.kind) }
        NetAddress.parse("davs://nube.casa/remote.php/dav/files/ana").let { assertEquals("https", it.scheme); assertEquals(SourceKind.WEBDAV, it.kind) }
        NetAddress.parse("https://nube.casa:8443/dav").let { assertEquals("https://nube.casa:8443/dav", it.toString()) }
        try { NetAddress.parse("smb://nas"); fail() } catch (e: java.io.IOException) { }
        try { NetAddress.parse("nas/musica"); fail() } catch (e: java.io.IOException) { }
    }
}
