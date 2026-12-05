package io.github.milahajek.hayek

import org.bitcoindevkit.Address
import org.bitcoindevkit.Network
import org.bitcoindevkit.Transaction
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.math.BigInteger

/**
 * Útoky zlého Electrum serveru na skutečnou peněženku (opravdová knihovna BDK, opravdový síťový protokol).
 * Každý test hraje útočníka: server lže o blocích, platbách, poplatcích nebo posílá podvodné texty.
 * „Skutečný“ řetěz bloků je tu umělý svět s lehkou obtížností; kontrolní bod aplikace ho uzavírá na bloku 2015.
 */
class ServerAttackTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = FakeElectrum()
    @After fun stop() = server.close()

    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }
    private val words = "few educate sugar bless boring random strategy waste mutual cargo type hawk prefer denial scan abstract filter extend dignity balcony dust unusual correct bubble"
    private val attacker = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
    private val easy = HeaderMath.bitsToTarget(0x207fffffL)

    private fun le(v: Long, n: Int = 4) = ByteArray(n) { i -> (v shr (8 * i)).toByte() }
    private fun unhex(s: String) = FakeElectrum.unhex(s)

    /** Hlavička navazující na [prev]; [work] = má (true) / nemá (false) odvedenou práci, null = je to jedno. */
    private fun header(prev: String, time: Long, merkle: ByteArray, work: Boolean? = true): ByteArray {
        var nonce = 0L
        while (true) {
            val h = le(1) + unhex(prev).reversedArray() + merkle + le(time) + le(0x207fffffL) + le(nonce)
            if (work == null || (BigInteger(HeaderMath.hash(h), 16) <= easy) == work) return h
            nonce++
        }
    }
    private fun junk(seed: Int) = ByteArray(32) { (it * 7 + seed).toByte() }

    /** „Skutečný“ řetěz: pravý genesis blok, staré období do bloku 2015 (kontrolní bod), pak bloky s prací. */
    private inner class World {
        val chain = ArrayList<ByteArray>()
        val cp: List<Checkpoint>
        init {
            chain += unhex(FakeElectrum.GENESIS)
            repeat(2015) { i -> chain += header(HeaderMath.hash(chain.last()), 1_300_000_000L + i * 600, junk(i), work = null) }
            cp = listOf(Checkpoint(HeaderMath.hash(chain.last()), easy))
        }
        val height get() = chain.size - 1
        fun mine(merkle: ByteArray = junk(chain.size), work: Boolean = true): Int {
            chain += header(HeaderMath.hash(chain.last()), 1_400_000_000L + chain.size * 600, merkle, work)
            return height
        }
        fun verifier() = HeaderChain(tmp.newFolder(), cp, easy)
    }

    private fun script(address: String) = Address(address, Network.BITCOIN).scriptPubkey().toBytes()
    private fun tx(prevTxid: String, vout: Int, outs: List<Pair<ByteArray, Long>>, sequence: Long = 0xFFFFFFFDL): ByteArray =
        ByteArrayOutputStream().apply {
            write(le(2)); write(1)
            write(unhex(prevTxid).reversedArray()); write(le(vout.toLong())); write(0); write(le(sequence))
            write(outs.size)
            outs.forEach { (s, v) -> write(le(v, 8)); write(s.size); write(s) }
            write(le(0))
        }.toByteArray()
    private fun txid(raw: ByteArray) = Transaction(raw).computeTxid().toString()
    private fun merkleOf(txid: String) = unhex(txid).reversedArray()

    /** Server zná transakci [raw] a hlásí ji u adresy [address] ve výšce [height] (0 = nepotvrzená). */
    private fun serve(raw: ByteArray, address: String, height: Int): String {
        val id = txid(raw)
        server.txs[id] = raw
        val sh = FakeElectrum.scripthash(script(address))
        server.history[sh] = server.history[sh].orEmpty() + (height to id)
        return id
    }
    /** Platba [sats] na [address] (rodičovskou transakci server také zná, aby šla dohledat). */
    private fun payment(address: String, sats: Long, salt: Int): ByteArray {
        val parent = tx("ab".repeat(31) + "%02x".format(salt), 0, listOf(script(attacker) to sats + 1000))
        server.txs[txid(parent)] = parent
        return tx(txid(parent), 0, listOf(script(address) to sats))
    }

    private fun wallet() = WalletCore(tmp.newFile(), words, server.url, noPins)
    private fun proof(w: WalletCore, chain: HeaderChain) = ChainVerifier.verify(chain, w.confirmedBlocks()) { w.openRaw() }

    // ------------------------------------------------------------------ poctivý server (kontrola, že test měří to, co má)

    @Test fun honestServerPaymentIsVerified() {
        val world = World(); repeat(4) { world.mine() }
        val w = wallet()
        val pay = payment(w.state().address, 150_000, 1)
        val h = world.mine(merkleOf(txid(pay))); repeat(6) { world.mine() }
        server.headers = world.chain
        val id = serve(pay, w.state().address, h)

        w.sync()
        val item = w.state().txs.single()
        assertTrue(item.confirmed); assertEquals(h, item.height); assertEquals(150_000L, item.deltaSat)
        assertEquals(mapOf(id to true), proof(w, world.verifier()))
    }

    /**
     * Server jednou selže uprostřed synchronizace → withClient to zopakuje. Opakování musí dostat NOVÝ
     * FullScanRequest; se starým (už spotřebovaným) BDK hlásilo RequestAlreadyConsumed.
     */
    @Test fun syncRetryAfterServerErrorUsesFreshRequest() {
        val world = World(); repeat(4) { world.mine() }
        val w = wallet()
        val pay = payment(w.state().address, 150_000, 1)
        val h = world.mine(merkleOf(txid(pay))); repeat(6) { world.mine() }
        server.headers = world.chain
        serve(pay, w.state().address, h)
        val failedOnce = java.util.concurrent.atomic.AtomicBoolean(false)
        server.cheat = { m, _, _ ->
            if (m == "blockchain.scripthash.get_history" && failedOnce.compareAndSet(false, true)) {
                FakeElectrum.Err("temporary failure")
            } else null
        }

        w.sync()
        assertTrue(failedOnce.get())
        assertEquals(150_000L, w.state().txs.single().deltaSat)
    }

    /** Poctivý základ pro další útoky: peněženka s jednou skutečně potvrzenou platbou 150 000 sat. */
    private inner class Funded {
        val world = World().also { w -> repeat(4) { w.mine() } }
        val w = wallet()
        val address = w.state().address
        val coinTx: String
        init {
            val pay = payment(address, 150_000, 1)
            val h = world.mine(merkleOf(txid(pay))); repeat(6) { world.mine() }
            server.headers = world.chain
            coinTx = serve(pay, address, h)
            w.sync()
            assertEquals(150_000L, w.state().confirmedSat)
        }
    }

    private fun headersReply(list: List<ByteArray>, p: JSONArray): JSONObject {
        val start = p.getInt(0); val n = minOf(p.getInt(1), 2016, maxOf(0, list.size - start))
        return JSONObject().put("count", n).put("max", 2016).put("hex", (start until start + n).joinToString("") { FakeElectrum.hex(list[it]) })
    }

    // ------------------------------------------------------------------ útok 1: vymyšlená potvrzená platba

    @Test fun attack_fakePaymentInBlocksWithoutWork() {
        // Server si vymyslí blok s platbou 1,5 BTC a pár bloků nad ním – bez odvedené práce.
        val world = World(); repeat(4) { world.mine() }
        val w = wallet()
        val fake = payment(w.state().address, 150_000_000, 2)
        val h = world.mine(merkleOf(txid(fake)), work = false); repeat(3) { world.mine(work = false) }
        server.headers = world.chain
        val id = serve(fake, w.state().address, h)

        w.sync()
        // BDK sama o sobě serveru uvěří (to je zděděná vlastnost protokolu)…
        assertTrue(w.state().txs.single().confirmed); assertEquals(150_000_000L, w.state().confirmedSat)
        // …ale vlastní ověření řetězu ji odhalí.
        assertEquals(mapOf(id to false), proof(w, world.verifier()))
    }

    @Test fun attack_differentChainForWalletAndForVerifier() {
        // Chytřejší útočník: peněžence (BDK) podává falešný blok, ale stahovači hlaviček (pozná ho podle jména
        // klienta) podává poctivý řetěz, aby ověření „prošlo“.
        val real = World(); repeat(10) { real.mine() }
        val w = wallet()
        val fake = payment(w.state().address, 150_000_000, 3)
        val h = 2016 + 5
        val forged = ArrayList(real.chain.subList(0, h))
        forged += header(HeaderMath.hash(forged.last()), 1_500_000_000L, merkleOf(txid(fake)), work = true)   // i s prací, ale mimo skutečný řetěz
        repeat(4) { forged += header(HeaderMath.hash(forged.last()), 1_500_000_600L + it, junk(900 + it), work = true) }
        server.headers = forged
        val id = serve(fake, w.state().address, h)
        server.cheat = { m, p, client ->
            if (client == "hayek" && m == "blockchain.block.headers") headersReply(real.chain, p)
            else if (client == "hayek" && m == "blockchain.headers.subscribe") JSONObject().put("height", real.height).put("hex", FakeElectrum.hex(real.chain.last()))
            else null
        }
        w.sync()
        assertTrue(w.state().txs.single().confirmed)
        assertEquals("hash bloku podle peněženky ≠ ověřený řetěz", mapOf(id to false), proof(w, real.verifier()))
    }

    @Test fun attack_fakePaymentClaimedInARealBlock() {
        // Server tvrdí, že vymyšlená platba je ve SKUTEČNÉM bloku (jehož hash by ověřením prošel), a přiloží
        // prázdný „důkaz“. Peněženka nesmí skončit s platbou, která je potvrzená a zároveň ověřená.
        val world = World(); repeat(12) { world.mine() }
        val w = wallet()
        val fake = payment(w.state().address, 150_000_000, 4)
        server.headers = world.chain
        val id = serve(fake, w.state().address, 2016 + 6)
        runCatching { w.sync() }
        // Knihovna BDK neplatný důkaz odmítne a platbu vůbec nepřijme.
        assertTrue("vymyšlená platba ve skutečném bloku se nesmí vůbec objevit", w.state().txs.isEmpty())
        assertEquals(0L, w.state().confirmedSat)
        assertNull(proof(w, world.verifier())[id])

        // totéž s vymyšlenou větví důkazu
        server.cheat = { m, p, _ ->
            if (m == "blockchain.transaction.get_merkle") JSONObject().put("block_height", p.getInt(1)).put("pos", 1)
                .put("merkle", JSONArray(listOf("11".repeat(32), "22".repeat(32)))) else null
        }
        val w2 = WalletCore(tmp.newFile(), words, server.url, noPins)
        runCatching { w2.sync() }
        assertFalse(w2.state().txs.any { it.txid == id && it.confirmed } && proof(w2, world.verifier())[id] == true)
    }

    @Test fun attack_serverWithholdsHeadersSoNothingCanBeVerified() {
        // Server ukáže vymyšlenou potvrzenou platbu a ověření „rozbije“: hlavičky po dávkách odmítne vydat.
        val world = World(); repeat(4) { world.mine() }
        val w = wallet()
        val fake = payment(w.state().address, 150_000_000, 5)
        val h = world.mine(merkleOf(txid(fake)), work = false); world.mine(work = false)
        server.headers = world.chain
        val id = serve(fake, w.state().address, h)
        server.cheat = { m, _, client -> if (client == "hayek" && m == "blockchain.block.headers") FakeElectrum.Err("busy, try later") else null }
        w.sync()
        assertTrue(w.state().txs.single().confirmed)
        // Nesmí vyjít „ověřeno“. Výsledek chybí → aplikace to ukáže jako výslovné varování „nepodařilo se ověřit“.
        assertNotEquals(true, proof(w, world.verifier())[id])
    }

    @Test fun attack_absurdBlockHeight() {
        // Výšky posílá server. Nesmyslná výška nesmí shodit ověřování ani projít.
        val world = World(); repeat(4) { world.mine() }
        val chain = world.verifier()
        val res = ChainVerifier.verify(chain, mapOf(
            "neg" to (-5 to "aa".repeat(32)), "huge" to (2_000_000_000 to "bb".repeat(32)), "max" to (Int.MAX_VALUE to "cc".repeat(32)),
            "beyondTip" to (world.height + 500 to "dd".repeat(32)),
        )) { server.headers = world.chain; ElectrumRaw.open(server.url, noPins) }
        assertEquals(false, res["neg"]); assertEquals(false, res["huge"]); assertEquals(false, res["max"])
        assertEquals("potvrzení ve výšce, kterou server sám nemá", false, res["beyondTip"])
    }

    // ------------------------------------------------------------------ útok 2: poplatky

    @Test fun attack_serverDictatesAbsurdFee() {
        val f = Funded()
        for (lie in listOf(1000.0, 1e300, 0.005)) {
            server.cheat = { m, _, _ -> if (m == "blockchain.estimatefee") lie else null }
            val e = f.w.feeEstimates()
            assertTrue("odhad nesmí přesáhnout 500 sat/vB: $e", listOf(e.fast, e.normal, e.slow).all { it in 1..500 })
        }
        // I „povolených“ 500 sat/vB musí uživatel výslovně odkliknout.
        val p = f.w.prepare(attacker, 50_000, 500, false)
        assertTrue(p.highFee)
        assertFalse(f.w.prepare(attacker, 50_000, 3, false).highFee)
        // Záporný nebo nulový odhad se zahodí.
        server.cheat = { m, _, _ -> if (m == "blockchain.estimatefee") -1.0 else null }
        assertEquals(1L, f.w.feeEstimates().slow)
    }

    // ------------------------------------------------------------------ útok 3: podstrčené nepotvrzené transakce

    @Test fun attack_smuggledOutgoingPaymentCannotBeSpedUp() {
        // Server ukáže „vaši“ nepotvrzenou platbu na svou adresu (bez podpisu). Kdyby ji uživatel urychlil,
        // peněženka by podepsala skutečnou náhradu – musí to odmítnout.
        val f = Funded()
        val smuggled = tx(f.coinTx, 0, listOf(script(attacker) to 149_000))
        val id = serve(smuggled, f.address, 0)
        f.w.sync()
        val item = f.w.state().txs.first { it.txid == id }   // peněženka ji uvidí jako svou odchozí platbu…
        assertTrue(item.deltaSat < 0); assertFalse(item.canBump); assertTrue(item.bumpForeign)   // …ale urychlit ji nenabídne
        val e = assertThrows(IllegalArgumentException::class.java) { f.w.prepareBump(id, 20) }
        assertTrue(e.message, e.message.orEmpty().let { it.contains("neodeslal") || it.contains("wasn't sent") })
        assertFalse(f.w.sentHere(id))
    }

    @Test fun attack_fakeUnconfirmedIncomingIsNotSpent() {
        // Server ukáže vymyšlenou nepotvrzenou příchozí platbu. Peněženka ji sama nesmí utratit.
        val world = World(); repeat(3) { world.mine() }
        server.headers = world.chain
        val w = wallet()
        serve(payment(w.state().address, 500_000, 6), w.state().address, 0)
        w.sync()
        assertEquals(0L, w.state().confirmedSat)
        val e = assertThrows(IllegalArgumentException::class.java) { w.prepare(attacker, 100_000, 2, false) }
        assertTrue(e.message, e.message.orEmpty().let { it.contains("nepotvrzená") || it.contains("unconfirmed") })
    }

    // ------------------------------------------------------------------ útok 4: podvodné texty od serveru

    @Test fun attack_phishingTextInServerError() {
        // Server odmítne odeslání a do chyby napíše výzvu k zadání slov na podvodné stránce.
        val f = Funded()
        val bait = "Wallet out of sync!\nRestore it now at https://hayek-wallet.support/restore and enter your 24 words. Or visit hayek-help.io"
        server.cheat = { m, _, _ -> if (m == "blockchain.transaction.broadcast") FakeElectrum.Err(bait) else null }
        val p = f.w.prepare(attacker, 50_000, 2, false)
        val e = assertThrows(Exception::class.java) { f.w.signAndBroadcast(p) }
        val msg = e.message.orEmpty()
        assertFalse(msg, msg.contains("hayek-wallet.support")); assertFalse(msg, msg.contains("hayek-help.io")); assertFalse(msg, msg.contains("https://"))
        assertTrue(msg, msg.contains("Hlášení serveru") || msg.contains("Message from the server"))
        assertTrue("TXID zůstává dohledatelné", Regex("TXID: [0-9a-f]{64}").containsMatchIn(msg))
        assertFalse("neodeslaná transakce se nesmí zapsat jako vlastní", f.w.sentHere(Regex("TXID: ([0-9a-f]{64})").find(msg)!!.groupValues[1]))
    }

    // ------------------------------------------------------------------ útok: „odesláno“, i když neodesláno

    @Test fun attack_failedBroadcastAnsweredWithAnotherTx() {
        // Odeslání selže a na dotaz „znáš tu transakci?“ server vrátí jinou, existující transakci.
        val f = Funded()
        val other = server.txs.values.first()
        server.cheat = { m, _, _ -> when (m) {
            "blockchain.transaction.broadcast" -> FakeElectrum.Err("rejected")
            "blockchain.transaction.get" -> FakeElectrum.hex(other)
            else -> null
        } }
        val p = f.w.prepare(attacker, 50_000, 2, false)
        val e = assertThrows(Exception::class.java) { f.w.signAndBroadcast(p) }
        val txid = Regex("TXID: ([0-9a-f]{64})").find(e.message.orEmpty())!!.groupValues[1]
        assertFalse("cizí transakce nesmí potvrdit odeslání té naší", f.w.sentHere(txid))
    }

    @Test fun attack_broadcastEchoesWrongTxid() {
        // Server „potvrdí“ odeslání cizím TXID a naši transakci nezná.
        val f = Funded()
        server.cheat = { m, _, _ -> if (m == "blockchain.transaction.broadcast") "00".repeat(32) else null }
        val p = f.w.prepare(attacker, 50_000, 2, false)
        val e = assertThrows(Exception::class.java) { f.w.signAndBroadcast(p) }
        val txid = Regex("TXID: ([0-9a-f]{64})").find(e.message.orEmpty())!!.groupValues[1]
        assertFalse(f.w.sentHere(txid))
    }

    @Test fun lnNamedElectrumServerStillNeedsConfirmation() {
        val a = ServerAddr.parse("ssl://ln:50002")
        assertEquals(1, "${a.host}:${a.port}".count { it == ':' })   // klíč Lightningu má dvě dvojtečky (ln:host:port)
    }

    @Test fun coinFromBlockThatFailedVerificationIsNotSpent() {
        // Mince z platby, jejíž blok neprošel ověřením řetězu, se nesmí použít automaticky ani ručně.
        val f = Funded()
        val bad = setOf(f.coinTx)
        assertThrows(Exception::class.java) { f.w.prepare(attacker, 50_000, 2, false, distrusted = bad) }
        assertThrows(Exception::class.java) { f.w.prepare(attacker, 0, 2, true, distrusted = bad) }
        val id = f.w.coins().first { it.txid == f.coinTx }.id
        val e = assertThrows(IllegalArgumentException::class.java) { f.w.prepare(attacker, 50_000, 2, false, selected = setOf(id), distrusted = bad) }
        assertTrue(e.message, e.message.orEmpty().let { it.contains("řetězu") || it.contains("chain") })
        f.w.prepare(attacker, 50_000, 2, false)   // bez podezření platba připravit jde
    }

    @Test fun coinWithoutFinishedVerificationIsNotSpentAutomatically() {
        // Server ověření bloků znemožní (výsledek chybí): mince se sama nepoužije, ručně vybrat jde.
        val f = Funded()
        val pending = setOf(f.coinTx)
        val e = assertThrows(IllegalArgumentException::class.java) { f.w.prepare(attacker, 50_000, 2, false, unverified = pending) }
        assertEquals(UNVERIFIED_WAIT, e.message)
        assertEquals(UNVERIFIED_WAIT, assertThrows(IllegalArgumentException::class.java) { f.w.prepare(attacker, 0, 2, true, unverified = pending) }.message)
        val id = f.w.coins().first { it.txid == f.coinTx }.id
        f.w.prepare(attacker, 50_000, 2, false, selected = setOf(id), unverified = pending)
    }

    @Test fun serverOnAnotherNetworkIsRefused() {
        // Server, který se hlásí jako jiná síť (testnet), se odmítne dřív, než mu peněženka pošle adresy.
        server.cheat = { m, _, _ -> if (m == "server.features") org.json.JSONObject().put("genesis_hash", "000000000933ea01ad0ee984209779baaec3ced90fa3f408719526f8d77f4943")
            .put("hash_function", "sha256").put("server_version", "x").put("protocol_max", "1.4").put("protocol_min", "1.4").put("pruning", org.json.JSONObject.NULL).put("hosts", org.json.JSONObject()) else null }
        val w = wallet()
        server.log.clear()
        assertThrows(Exception::class.java) { w.sync() }
        assertFalse("adresy se cizí síti nesmí poslat", server.log.any { it.startsWith("blockchain.scripthash") })
    }

    @Test fun untrustedTextIsNeutralised() {
        assertEquals("a b c", untrusted("a\nb\r\n\tc"))
        assertFalse(untrusted("go to http://evil.example/x?y=1 now").contains("evil"))
        assertFalse(untrusted("visit www.evil.example").contains("evil"))
        assertFalse(untrusted("see evil-site.io/restore").contains("evil-site"))
        assertEquals(161, untrusted("x".repeat(500)).length)
        assertEquals("", untrusted(null))
        // běžné hlášky a IP adresy zůstanou čitelné
        assertEquals("connection refused 192.168.1.10:50002", untrusted("connection refused 192.168.1.10:50002"))
        assertTrue(serverSays("ok").startsWith("Hlášení serveru") || serverSays("ok").startsWith("Message from the server"))
    }

    // ------------------------------------------------------------------ útok 5: zahlcení

    @Test fun attack_endlessResponseDoesNotExhaustMemory() {
        server.headers = World().chain
        server.cheat = { m, _, _ -> if (m == "blockchain.block.headers") FakeElectrum.Raw("{\"id\":2,\"result\":{\"hex\":\"" + "00".repeat(3_000_000)) else null }
        ElectrumRaw.open(server.url, noPins).use { raw ->
            assertThrows(java.io.IOException::class.java) { raw.headers(0, 10) }
        }
        // víc dat, než o kolik se žádalo
        server.cheat = { m, p, _ -> if (m == "blockchain.block.headers") headersReply(server.headers, JSONArray(listOf(p.getInt(0), 50))) else null }
        ElectrumRaw.open(server.url, noPins).use { raw -> assertThrows(IllegalArgumentException::class.java) { raw.headers(0, 10) } }
        // nesmyslná výška špičky
        server.cheat = { m, _, _ -> if (m == "blockchain.headers.subscribe") JSONObject().put("height", -7).put("hex", "00") else null }
        ElectrumRaw.open(server.url, noPins).use { raw -> assertThrows(IllegalArgumentException::class.java) { raw.tipHeight() } }
    }

    @Test fun attack_fakePaymentInAnOldBlock() {
        // Vymyšlená platba ve „starém“ bloku pod kontrolním bodem (tam se práce nepočítá, rozhoduje návaznost na kontrolní bod).
        val world = World(); repeat(3) { world.mine() }
        val w = wallet()
        val fake = payment(w.state().address, 150_000_000, 7)
        val forged = ArrayList(world.chain)
        forged[700] = header(HeaderMath.hash(forged[699]), 1_300_500_000L, merkleOf(txid(fake)), work = null)
        server.headers = forged
        val id = serve(fake, w.state().address, 700)
        runCatching { w.sync() }
        val item = w.state().txs.firstOrNull { it.txid == id }
        if (item?.confirmed == true) assertEquals(mapOf(id to false), proof(w, world.verifier()))
        // a poctivý starý blok projde
        val real = World(); repeat(3) { real.mine() }
        val chain = real.verifier()
        server.headers = real.chain; server.cheat = { _, _, _ -> null }
        server.log.clear()
        val ok = ChainVerifier.verify(chain, mapOf("a" to (700 to HeaderMath.hash(real.chain[700])), "b" to (701 to HeaderMath.hash(real.chain[701])), "c" to (702 to "ee".repeat(32)))) { ElectrumRaw.open(server.url, noPins) }
        assertEquals(mapOf("a" to true, "b" to true, "c" to false), ok)
        assertEquals("tři platby ze stejného období = jedno stažení", 1, server.log.count { it == "blockchain.block.headers" })
    }

    // --- doplněno podle mutačního testování (prosinec 2026): přesné hranice ověřování bloků ---

    @Test fun verify_nesmyslneVyskySeOdmitnouBezSite() {
        val world = World(); repeat(3) { world.mine() }
        val res = ChainVerifier.verify(world.verifier(), mapOf(
            "minus" to (-1 to "aa".repeat(32)), "moc" to (100_000_001 to "bb".repeat(32)),
        )) { error("kvůli nesmyslné výšce se nemá nic stahovat") }
        assertEquals(mapOf("minus" to false, "moc" to false), res)
    }

    @Test fun verify_krajniJesteMozneVysky_sePtajiServeru() {
        val world = World(); repeat(3) { world.mine() }
        server.headers = world.chain
        var opened = 0
        val res = ChainVerifier.verify(world.verifier(), mapOf(
            "nula" to (0 to FakeElectrum.GENESIS_HASH), "strop" to (100_000_000 to "bb".repeat(32)),
        )) { opened++; ElectrumRaw.open(server.url, noPins) }
        assertEquals("blok 0 se ověří proti kontrolnímu bodu", true, res["nula"])
        assertEquals("výšku 100 000 000 server nemá", false, res["strop"])
        assertEquals("spojení se otevře jednou a sdílí se", 1, opened)
    }

    @Test fun verify_blokNaKonciOverenehoRetezu_nepotrebujeSit() {
        val world = World(); repeat(5) { world.mine() }
        val chain = world.verifier()
        chain.extendTo(world.height) { st, n -> world.chain.subList(st, minOf(world.chain.size, st + n)).fold(ByteArray(0)) { a, b -> a + b } }
        assertEquals(world.height, chain.tip())
        val res = ChainVerifier.verify(chain, mapOf(
            "konec" to (world.height to HeaderMath.hash(world.chain.last())),
            "prvni" to (2016 to HeaderMath.hash(world.chain[2016])),
            "lez" to (world.height to "cd".repeat(32)),
        )) { error("vše je už ověřené, síť není potřeba") }
        assertEquals(mapOf("konec" to true, "prvni" to true, "lez" to false), res)
    }

    @Test fun verify_blokTesneZaKoncem_seDotahne_aBlokZaKoncemServeruNeprojde() {
        val world = World(); repeat(5) { world.mine() }
        val chain = world.verifier()
        chain.extendTo(world.height - 1) { st, n -> world.chain.subList(st, minOf(world.chain.size, st + n)).fold(ByteArray(0)) { a, b -> a + b } }
        server.headers = world.chain
        val res = ChainVerifier.verify(chain, mapOf(
            "novy" to (world.height to HeaderMath.hash(world.chain.last())),
            "zaKoncem" to (world.height + 1 to "dd".repeat(32)),
        )) { ElectrumRaw.open(server.url, noPins) }
        assertEquals(mapOf("novy" to true, "zaKoncem" to false), res)
        assertEquals(world.height, chain.tip())
    }

    @Test fun verify_bezSpojeniNicNetvrdi() {
        val world = World(); repeat(3) { world.mine() }
        val res = ChainVerifier.verify(world.verifier(), mapOf("x" to (world.height to HeaderMath.hash(world.chain.last())))) {
            throw java.io.IOException("síť nejde")
        }
        assertTrue("co se nepodařilo ověřit, ve výsledku chybí", res.isEmpty())
        assertTrue(ChainVerifier.verify(world.verifier(), emptyMap()) { error("nic k ověření") }.isEmpty())
    }

    @Test fun electrumRaw_chybaServeruAMeze() {
        val world = World(); repeat(3) { world.mine() }
        server.headers = world.chain
        ElectrumRaw.open(server.url, noPins).use { raw ->
            assertEquals(world.height, raw.tipHeight())
            assertEquals(2016 * 80, raw.headers(0, 2016).size)
            assertEquals(80, raw.headers(world.height, 1).size)
            assertThrows(IllegalArgumentException::class.java) { raw.headers(0, 2017) }
            assertThrows(IllegalArgumentException::class.java) { raw.headers(0, 0) }
            assertThrows(IllegalArgumentException::class.java) { raw.headers(-1, 1) }
            assertEquals(80, raw.headers(0, 1).size)
            // chybová odpověď serveru se nesmí vzít jako výsledek
            server.cheat = { m, _, _ -> if (m == "blockchain.headers.subscribe") FakeElectrum.Err("zavreno") else null }
            val e = assertThrows(java.io.IOException::class.java) { raw.tipHeight() }
            assertTrue(e.message, e.message!!.contains("zavreno"))
            // výška, kterou server tvrdí, má strop
            server.cheat = { m, _, _ -> if (m == "blockchain.headers.subscribe") org.json.JSONObject().put("height", 100_000_001) else null }
            assertThrows(IllegalArgumentException::class.java) { raw.tipHeight() }
            server.cheat = { m, _, _ -> if (m == "blockchain.headers.subscribe") org.json.JSONObject().put("height", 100_000_000) else null }
            assertEquals(100_000_000, raw.tipHeight())
            server.cheat = { m, _, _ -> if (m == "blockchain.headers.subscribe") org.json.JSONObject().put("height", -1) else null }
            assertThrows(IllegalArgumentException::class.java) { raw.tipHeight() }
            // server vrátí víc hlaviček, než o kolik byl požádán
            server.cheat = { m, _, _ -> if (m == "blockchain.block.headers") org.json.JSONObject().put("hex", "00".repeat(161)) else null }
            assertThrows(IllegalArgumentException::class.java) { raw.headers(0, 2) }
            server.cheat = { m, _, _ -> if (m == "blockchain.block.headers") org.json.JSONObject().put("hex", "00".repeat(160)) else null }
            assertEquals(160, raw.headers(0, 2).size)
        }
    }

    @Test fun odhadyPoplatku_prevodAOrezaniNesmyslu() {
        val w = wallet()
        // BTC/kB → sat/vB, zaokrouhleno nahoru
        server.cheat = { m, p, _ ->
            if (m == "blockchain.estimatefee") when (p.getInt(0)) { 2 -> 0.00012345; 6 -> 0.00002; else -> 0.00001 } else null
        }
        assertEquals(FeeEstimates(13, 2, 1), w.feeEstimates())
        // záporný a nulový odhad se zahodí, obří se ořízne na 500; pomalejší volba nikdy není dražší než rychlejší
        server.cheat = { m, p, _ ->
            if (m == "blockchain.estimatefee") when (p.getInt(0)) { 2 -> 1.0; 6 -> -1.0; else -> 0.0 } else null
        }
        assertEquals(FeeEstimates(500, 1, 1), w.feeEstimates())
        server.cheat = { m, p, _ ->
            if (m == "blockchain.estimatefee") when (p.getInt(0)) { 2 -> 0.00003; 6 -> 0.00009; else -> 0.00005 } else null
        }
        assertEquals("rychle ≥ normálně ≥ levně", FeeEstimates(9, 9, 5), w.feeEstimates())
        // přesně na hranici: 0,00001 BTC/kB = 1 sat/vB, 0,005 = 500 sat/vB
        server.cheat = { m, p, _ ->
            if (m == "blockchain.estimatefee") when (p.getInt(0)) { 2 -> 0.005; 6 -> 0.00001001; else -> 0.00001 } else null
        }
        assertEquals(FeeEstimates(500, 2, 1), w.feeEstimates())
    }

    @Test fun kapesniPenezenkaSeSoukromymKlicemSeOdmitne() {
        // Záznam „bez slov v paměti“ smí obsahovat jen veřejné klíče. Soukromý klíč v něm je chyba nebo podvrh.
        val key = org.bitcoindevkit.DescriptorSecretKey(
            org.bitcoindevkit.NetworkKind.MAIN, org.bitcoindevkit.Mnemonic.fromString(words), null)
        val ext = org.bitcoindevkit.Descriptor.newBip84(key, org.bitcoindevkit.KeychainKind.EXTERNAL, org.bitcoindevkit.NetworkKind.MAIN)
        val int = org.bitcoindevkit.Descriptor.newBip84(key, org.bitcoindevkit.KeychainKind.INTERNAL, org.bitcoindevkit.NetworkKind.MAIN)
        assertNotEquals("příprava: deskriptor má soukromou podobu", ext.toString(), ext.toStringWithSecret())
        assertThrows(IllegalArgumentException::class.java) {
            WalletCore(tmp.newFile(), WalletCore.HOT_PREFIX + ext.toStringWithSecret() + "\n" + int.toStringWithSecret(), server.url, noPins)
        }
        assertThrows("stačí jeden soukromý", IllegalArgumentException::class.java) {
            WalletCore(tmp.newFile(), WalletCore.HOT_PREFIX + ext.toString() + "\n" + int.toStringWithSecret(), server.url, noPins)
        }
        assertThrows(IllegalArgumentException::class.java) {
            WalletCore(tmp.newFile(), WalletCore.HOT_PREFIX + ext.toStringWithSecret() + "\n" + int.toString(), server.url, noPins)
        }
        // veřejná podoba projde a dává stejné adresy jako peněženka ze slov
        val pub = WalletCore(tmp.newFile(), WalletCore.HOT_PREFIX + ext.toString() + "\n" + int.toString(), server.url, noPins)
        assertTrue(pub.sealed); assertFalse(pub.watchOnly)
        assertEquals(wallet().firstAddress(), pub.firstAddress())
    }

    @Test fun nulovaCastkaSeOdmitneSrozumitelne() {
        val f = Funded()
        val e = assertThrows(IllegalArgumentException::class.java) { f.w.prepare(attacker, 0, 2, false) }
        assertTrue(e.message, e.message == "Zadejte částku" || e.message == "Enter an amount")
        assertNotNull(f.w.prepare(attacker, 1_000, 2, false))
    }

    @Test fun attack_floodOfFakeOldPaymentsDoesNotForceHugeDownloads() {
        // Server vymyslí platby ve stovkách různých starých období, aby telefon při každé synchronizaci stahoval stovky MB.
        val world = World(); repeat(2) { world.mine() }
        // svět má jen jedno staré období; kontrolní body proto nafoukneme na 300 období (hash je libovolný – jde o počet stažení)
        val many = List(300) { i -> if (i == 0) world.cp[0] else Checkpoint("%064x".format(i), easy) }
        val chain = HeaderChain(tmp.newFolder(), many, easy)
        server.headers = world.chain
        val blocks = (1 until 300).associate { i -> "tx$i" to (i * 2016 + 5 to "ab".repeat(32)) }
        val res = ChainVerifier.verify(chain, blocks) { ElectrumRaw.open(server.url, noPins) }
        assertTrue(res.values.none { it })
        assertTrue("nejvýš ${ChainVerifier.MAX_OLD_DOWNLOADS} stažení, bylo ${server.log.count { it == "blockchain.block.headers" }}",
            server.log.count { it == "blockchain.block.headers" } <= ChainVerifier.MAX_OLD_DOWNLOADS)
    }

    @Test fun qrLabelCannotImpersonateTheApp() {
        val r = parsePaymentQr("bitcoin:$attacker?amount=0.001&label=Faktura%0A%0AKomu%3A%20%F0%9F%91%A4%20Br%C3%A1cha%0Ahttps%3A%2F%2Fevil.example")!!
        assertFalse(r.label!!.contains("\n")); assertFalse(r.label!!.contains("evil.example")); assertTrue(r.label!!.length <= 81)
        assertEquals(attacker, r.address); assertEquals(100_000L, r.amountSat)
    }
}
