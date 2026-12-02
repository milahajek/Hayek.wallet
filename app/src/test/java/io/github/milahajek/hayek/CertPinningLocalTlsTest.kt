package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileInputStream
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket

// ===========================================================================================
// Návrh testu (audit, část 3, F) – připnutí certifikátu (TOFU) a relé.
//
// V app/src/test dnes NENÍ žádný test, který by spustil verifyServerCert ani PinnedRelay
// (jediný test neshody je LightningTest.livePinMismatch, ten běží jen s živým LND v proměnných
// prostředí, jinak se přeskočí). Proto přežijí mutace:
//   M-C1 K/CertPinning.kt:75  `pinned != fp -> throw CertMismatchException` → smazaná větev
//   M-C2 K/CertPinning.kt:237 `store.get(hostPort) ?: throw ...` → `?: return` (nepřipnutý projde)
//   M-C3 K/CertPinning.kt:238 `if (!pinned.equals(fp, true))` → `if (false)` (relé pustí cizí certifikát)
//
// Test si vyrobí dva self-signed certifikáty nástrojem keytool z JDK (ProcessBuilder, jen do
// dočasné složky) a spustí místní TLS server na 127.0.0.1, který vrací zpět, co dostane.
// Neověřeno: dostupnost `keytool` v JDK, na kterém autor testy pouští (běžně je v java.home/bin).
//
// Očekávaný výsledek: dnes PROJDE. S mutací M-C1 selže firstConnectPinsThenMismatchThrows,
// s M-C2/M-C3 selže relayRefusesWrongCertificate (klient dostane ozvěnu místo zavřeného spojení).
// ===========================================================================================
class CertPinningLocalTlsTest {
    @get:Rule val tmp = TemporaryFolder()

    private class MemPins : PinStore {
        val m = HashMap<String, String>()
        override fun get(hostPort: String) = m[hostPort]
        override fun set(hostPort: String, fingerprint: String) { m[hostPort] = fingerprint }
    }

    private fun keystore(name: String): File {
        val f = File(tmp.root, "$name.p12")
        val keytool = File(System.getProperty("java.home"), "bin/keytool" + if (File.separatorChar == '\\') ".exe" else "")
        val p = ProcessBuilder(keytool.path, "-genkeypair", "-alias", "k", "-keyalg", "EC", "-groupname", "secp256r1",
            "-dname", "CN=$name", "-validity", "2", "-storetype", "PKCS12", "-keystore", f.path,
            "-storepass", "changeit", "-keypass", "changeit").redirectErrorStream(true).start()
        assertEquals(0, p.waitFor())
        return f
    }

    private fun context(ks: File): SSLContext {
        val store = KeyStore.getInstance("PKCS12").apply { FileInputStream(ks).use { load(it, "changeit".toCharArray()) } }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, "changeit".toCharArray()) }
        return SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, null, null) }
    }

    /** TLS server s vyměnitelným certifikátem; každé spojení vrací přijaté bajty zpět. */
    private inner class EchoTls(@Volatile var ctx: SSLContext) {
        private val plain = java.net.ServerSocket(0, 8, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
        val port get() = plain.localPort
        init {
            Thread {
                while (!plain.isClosed) {
                    val s = runCatching { plain.accept() }.getOrNull() ?: break
                    Thread {
                        runCatching {
                            val tls = ctx.socketFactory.createSocket(s, "127.0.0.1", s.port, true) as javax.net.ssl.SSLSocket
                            tls.useClientMode = false
                            tls.use { t -> val b = ByteArray(64); val n = t.inputStream.read(b); if (n > 0) { t.outputStream.write(b, 0, n); t.outputStream.flush() } }
                        }
                    }.apply { isDaemon = true }.start()
                }
            }.apply { isDaemon = true }.start()
        }
        fun close() = plain.close()
    }

    @Test fun firstConnectPinsThenMismatchThrows() {
        val a = context(keystore("a")); val b = context(keystore("b"))
        val srv = EchoTls(a); val pins = MemPins()
        try {
            val fp = verifyServerCert("127.0.0.1", srv.port, pins)
            assertEquals("první spojení otisk připne", fp, pins.get("127.0.0.1:${srv.port}"))
            assertEquals(fp, verifyServerCert("127.0.0.1", srv.port, pins))
            srv.ctx = b   // útočník se vydává za uzel jiným certifikátem
            val e = assertThrows(CertMismatchException::class.java) { verifyServerCert("127.0.0.1", srv.port, pins) }
            assertEquals(fp, e.expected)
            assertEquals("připnutý otisk se nesmí přepsat", fp, pins.get("127.0.0.1:${srv.port}"))
        } finally { srv.close() }
    }

    private fun roundTrip(port: Int): Int = Socket("127.0.0.1", port).use { s ->
        s.soTimeout = 5_000
        s.getOutputStream().write("ping\n".toByteArray()); s.getOutputStream().flush()
        runCatching { s.getInputStream().read() }.getOrDefault(-1)
    }

    @Test fun relayRefusesWrongCertificate() {
        val a = context(keystore("a")); val b = context(keystore("b"))
        val srv = EchoTls(a); val pins = MemPins()
        try {
            verifyServerCert("127.0.0.1", srv.port, pins)
            val relay = PinnedRelay.forServer("127.0.0.1", srv.port, pins)
            assertEquals("správný certifikát: relé data propustí", 'p'.code, roundTrip(relay.localPort))
            srv.ctx = b
            assertEquals("cizí certifikát: relé spojení zavře", -1, roundTrip(relay.localPort))
            assertNotNull(relay.lastMismatch)
            // nepřipnutý uzel: relé nepustí nic
            val srv2 = EchoTls(a)
            try { assertEquals(-1, roundTrip(PinnedRelay.forServer("127.0.0.1", srv2.port, MemPins()).localPort)) } finally { srv2.close() }
        } finally { PinnedRelay.forget("127.0.0.1:${srv.port}"); srv.close() }
    }
}
