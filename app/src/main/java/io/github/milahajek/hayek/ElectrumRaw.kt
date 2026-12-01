package io.github.milahajek.hayek

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.Closeable
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Malý vlastní klient protokolu Electrum jen pro stahování hlaviček bloků po dávkách (knihovna BDK umí jen po jedné).
 * Stažené hlavičky se nikdy neberou na slovo – ověřuje je [HeaderChain].
 * Spojení jde stejnou cestou jako u BDK: vlastní uzel přes relay s připnutým certifikátem, veřejný server přes TLS
 * ověřené certifikační autoritou, tcp:// jen v domácí síti.
 */
class ElectrumRaw private constructor(private val socket: Socket) : Closeable {
    private val out = socket.getOutputStream()
    private val inp = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII), 1 shl 16)
    private var id = 0

    private fun call(method: String, vararg params: Any): Any {
        val my = ++id
        out.write((JSONObject().put("id", my).put("method", method).put("params", JSONArray(params.toList())).toString() + "\n").toByteArray())
        out.flush()
        while (true) {
            val line = inp.readLine() ?: throw java.io.IOException("spojení se serverem skončilo")
            val o = JSONObject(line)
            if (o.optInt("id", -1) != my) continue   // oznámení od serveru přeskočit
            if (o.has("error") && !o.isNull("error")) throw java.io.IOException("server: " + o.get("error").toString().take(200))
            return o.get("result")
        }
    }

    /** Výška posledního bloku podle serveru (jen údaj, kam až stahovat – ověřuje se až řetěz hlaviček). */
    fun tipHeight(): Int = (call("blockchain.headers.subscribe") as JSONObject).getInt("height")

    /** [count] hlaviček od výšky [start], surově po 80 bajtech. */
    fun headers(start: Int, count: Int): ByteArray {
        val r = call("blockchain.block.headers", start, count) as JSONObject
        val hex = if (r.has("hex")) r.getString("hex")
            else r.optJSONArray("headers")?.let { a -> (0 until a.length()).joinToString("") { a.getString(it) } } ?: ""
        require(hex.length % 2 == 0 && hex.length <= count * 160)
        return ByteArray(hex.length / 2) { i -> hex.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
    }

    override fun close() { runCatching { socket.close() } }

    companion object {
        fun open(url: String, pins: PinStore): ElectrumRaw {
            if (url.isBlank()) throw IllegalStateException(NO_SERVER)
            val addr = ServerAddr.parse(url)
            val socket: Socket = when {
                addr.ssl && !isPublicServer(url) -> {
                    verifyServerCert(addr.host, addr.port, pins)
                    val relay = PinnedRelay.forServer(addr.host, addr.port, pins)
                    Socket().apply { connect(InetSocketAddress("127.0.0.1", relay.localPort), 10_000) }
                }
                addr.ssl -> {
                    val raw = Socket().apply { connect(InetSocketAddress(addr.host, addr.port), 10_000) }
                    (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, addr.host, addr.port, true).let { s ->
                        (s as SSLSocket).sslParameters = SSLParameters().apply { endpointIdentificationAlgorithm = "HTTPS" }.also { p ->
                            p.protocols = s.sslParameters.protocols; p.cipherSuites = s.sslParameters.cipherSuites
                        }
                        s.startHandshake(); s
                    }
                }
                else -> Socket().apply { connect(InetSocketAddress(addr.host, addr.port), 10_000) }
            }
            socket.soTimeout = 30_000
            return ElectrumRaw(socket).also { c ->
                try { c.call("server.version", "hayek", "1.4") } catch (e: Exception) { c.close(); throw e }
            }
        }
    }
}
