package io.github.milahajek.hayek

import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Zlý (nebo poctivý) Electrum server pro testy. Mluví skutečným protokolem přes TCP, takže proti němu běží
 * opravdová knihovna BDK i náš stahovač hlaviček. Každou odpověď jde podvrhnout – tak, jak by to udělal útočník.
 */
class FakeElectrum : Closeable {
    companion object {
        const val GENESIS = "0100000000000000000000000000000000000000000000000000000000000000000000003ba3edfd7a7b12b27ac72c3e67768f617fc81bc3888a51323a9fb8aa4b1e5e4a29ab5f49ffff001d1dac2b7c"
        const val GENESIS_HASH = "000000000019d6689c085ae165831e934ff763ae46a2a6c172b3f1b60a8ce26f"
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
        fun scripthash(script: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(script).reversedArray())
    }

    /** Řetěz hlaviček, který server podává (index = výška). */
    @Volatile var headers: List<ByteArray> = emptyList()
    /** scripthash → [(výška, txid)]; výška 0 = nepotvrzená. */
    val history = ConcurrentHashMap<String, List<Pair<Int, String>>>()
    /** txid → surová transakce. */
    val txs = ConcurrentHashMap<String, ByteArray>()
    /** Záznam všech dotazů (metoda), pro kontrolu a ladění. */
    val log = CopyOnWriteArrayList<String>()
    /** Jméno klienta ohlášené v server.version na daném spojení (útočník podle něj může odpovídat různě). */
    private val clientName = ThreadLocal<String>()

    /**
     * Podvrh: (metoda, parametry, jméno klienta) → odpověď, nebo null = odpovědět poctivě.
     * Vrácená hodnota typu [Err] se pošle jako chyba, [Raw] jako surový řádek.
     */
    @Volatile var cheat: (String, JSONArray, String?) -> Any? = { _, _, _ -> null }
    class Err(val message: String)
    class Raw(val line: String)

    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url get() = "tcp://127.0.0.1:${server.localPort}"
    private val sockets = CopyOnWriteArrayList<Socket>()

    init {
        Thread {
            while (!server.isClosed) {
                val s = try { server.accept() } catch (e: Exception) { break }
                sockets += s
                Thread { runCatching { serve(s) }; runCatching { s.close() } }.apply { isDaemon = true }.start()
            }
        }.apply { isDaemon = true }.start()
    }

    private fun serve(s: Socket) {
        val inp = s.getInputStream().bufferedReader()
        val out = s.getOutputStream()
        while (true) {
            val line = inp.readLine() ?: return
            val req = JSONObject(line)
            val method = req.getString("method")
            val params = req.optJSONArray("params") ?: JSONArray()
            log += method
            if (method == "server.version") clientName.set(params.optString(0))
            val res = cheat(method, params, clientName.get()) ?: honest(method, params)
            if (res is Raw) { out.write((res.line + "\n").toByteArray()); out.flush(); continue }
            val o = JSONObject().put("jsonrpc", "2.0").put("id", req.get("id"))
            if (res is Err) o.put("error", JSONObject().put("code", 1).put("message", res.message)) else o.put("result", res)
            out.write((o.toString() + "\n").toByteArray()); out.flush()
        }
    }

    fun honest(method: String, p: JSONArray): Any = when (method) {
        "server.version" -> JSONArray(listOf("FakeElectrum 1.0", "1.4"))
        "server.ping" -> JSONObject.NULL
        "server.banner" -> ""
        "server.features" -> JSONObject().put("genesis_hash", GENESIS_HASH).put("hash_function", "sha256").put("server_version", "FakeElectrum 1.0")
            .put("protocol_max", "1.4").put("protocol_min", "1.4").put("pruning", JSONObject.NULL).put("hosts", JSONObject())
        "blockchain.headers.subscribe" -> JSONObject().put("height", headers.size - 1).put("hex", hex(headers.last()))
        "blockchain.block.header" -> headers.getOrNull(p.getInt(0))?.let { hex(it) } ?: Err("height out of range")
        "blockchain.block.headers" -> {
            val start = p.getInt(0); val n = minOf(p.getInt(1), 2016, maxOf(0, headers.size - start))
            JSONObject().put("count", n).put("max", 2016).put("hex", (start until start + n).joinToString("") { hex(headers[it]) })
        }
        "blockchain.scripthash.get_history" -> JSONArray(history[p.getString(0)].orEmpty().map { (h, t) ->
            JSONObject().put("height", h).put("tx_hash", t).apply { if (h <= 0) put("fee", 200) } })
        "blockchain.scripthash.subscribe" -> JSONObject.NULL
        "blockchain.transaction.get" -> txs[p.getString(0)]?.let { hex(it) } ?: Err("No such mempool or blockchain transaction")
        "blockchain.transaction.get_merkle" -> JSONObject().put("block_height", p.getInt(1)).put("merkle", JSONArray()).put("pos", 0)
        "blockchain.estimatefee" -> 0.00002
        "blockchain.relayfee" -> 0.00001
        "blockchain.transaction.broadcast" -> Err("broadcast disabled in tests")
        else -> Err("unknown method $method")
    }

    override fun close() { runCatching { server.close() }; sockets.forEach { runCatching { it.close() } } }
}
