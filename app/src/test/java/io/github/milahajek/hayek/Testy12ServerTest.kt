package io.github.milahajek.hayek

// POZNÁMKA (1.30.6): testy pocházejí z kontroly s důkazy č. 24 (Claude Code). Nálezy A, B, C, E, F, G, H, I, J jsou od
// verze 1.30.6 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import org.bitcoindevkit.Address
import org.bitcoindevkit.Network
import org.bitcoindevkit.Transaction
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.math.BigInteger

// ===========================================================================================
// KONTROLA 24, část 2, bod 2 – LŽIVÝ SERVER: „přimět k opakovanému odeslání“.
// Stejné prostředí jako ServerAttackTest (skutečná knihovna BDK, místní falešný Electrum server FakeElectrum,
// žádná síť mimo tento počítač). Pomocné funkce jsou z ServerAttackTest opsané, protože tam jsou soukromé.
//
// Co už hlídají stávající testy (neopakuji): vymyšlený potvrzený příjem (attack_fakePaymentInBlocksWithoutWork,
// attack_fakePaymentClaimedInARealBlock, attack_fakePaymentInAnOldBlock), nesmyslný poplatek
// (attack_serverDictatesAbsurdFee), falešné „odesláno“ (attack_failedBroadcastAnsweredWithAnotherTx,
// attack_broadcastEchoesWrongTxid).
//
// Očekávaný výsledek:
//   NALEZ_G_*  SELŽE – po odeslání, které server zapře, peněženka sestaví další platbu z JINÉ mince;
//                      obě platby jsou pak platné současně a příjemce dostane peníze dvakrát.
// ===========================================================================================
class Testy12ServerTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = FakeElectrum()
    @After fun stop() = server.close()

    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }
    // Veřejně známá zkušební věta BIP39 – žádná skutečná peněženka.
    private val words = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
    private val payee = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"   // stejná zkušební adresa jako v ServerAttackTest
    private val easy = HeaderMath.bitsToTarget(0x207fffffL)

    private fun le(v: Long, n: Int = 4) = ByteArray(n) { i -> (v shr (8 * i)).toByte() }
    private fun unhex(s: String) = FakeElectrum.unhex(s)
    private fun header(prev: String, time: Long, merkle: ByteArray, work: Boolean? = true): ByteArray {
        var nonce = 0L
        while (true) {
            val h = le(1) + unhex(prev).reversedArray() + merkle + le(time) + le(0x207fffffL) + le(nonce)
            if (work == null || (BigInteger(HeaderMath.hash(h), 16) <= easy) == work) return h
            nonce++
        }
    }
    private fun junk(seed: Int) = ByteArray(32) { (it * 7 + seed).toByte() }
    private val chain = ArrayList<ByteArray>().also { c ->
        c += unhex(FakeElectrum.GENESIS)
        repeat(2015) { i -> c += header(HeaderMath.hash(c.last()), 1_300_000_000L + i * 600, junk(i), work = null) }
    }
    private fun mine(merkle: ByteArray = junk(chain.size)): Int {
        chain += header(HeaderMath.hash(chain.last()), 1_400_000_000L + chain.size * 600, merkle, true)
        return chain.size - 1
    }
    private fun script(address: String) = Address(address, Network.BITCOIN).scriptPubkey().toBytes()
    private fun tx(prevTxid: String, vout: Int, outs: List<Pair<ByteArray, Long>>): ByteArray =
        ByteArrayOutputStream().apply {
            write(le(2)); write(1)
            write(unhex(prevTxid).reversedArray()); write(le(vout.toLong())); write(0); write(le(0xFFFFFFFDL))
            write(outs.size)
            outs.forEach { (s, v) -> write(le(v, 8)); write(s.size); write(s) }
            write(le(0))
        }.toByteArray()
    private fun txid(raw: ByteArray) = Transaction(raw).computeTxid().toString()
    /** Potvrzená platba [sats] na [address] v novém bloku; server ji zná a hlásí. */
    private fun confirmedPayment(address: String, sats: Long, salt: Int) {
        val parent = tx("ab".repeat(31) + "%02x".format(salt), 0, listOf(script(payee) to sats + 1000))
        server.txs[txid(parent)] = parent
        val pay = tx(txid(parent), 0, listOf(script(address) to sats))
        val id = txid(pay)
        val h = mine(unhex(id).reversedArray())
        server.txs[id] = pay
        val sh = FakeElectrum.scripthash(script(address))
        server.history[sh] = server.history[sh].orEmpty() + (h to id)
    }

    /**
     * NÁLEZ G – WalletCore.kt:851–874 (broadcastAndApply) + WalletViewModel.kt:1265–1296 (sendWith).
     * Postup:
     *   1. Peněženka má dvě mince. Uživatel pošle 50 000 sat.
     *   2. Lživý (nebo jen rozbitý) server podepsanou transakci převezme – může ji rozeslat do sítě – ale
     *      peněžence odpoví chybou a na dotaz „znáš ji?“ řekne ne. Peněženka správně ohlásí „nepodařilo se odeslat,
     *      nebo to nejde ověřit… nic znovu neposílejte, dokud se peněženka nenačte z uzlu“.
     *   3. Peněženka se z uzlu načte (sendWith to dělá hned sám) – server platbu dál zapírá, zůstatek je beze změny.
     *      Podepsanou transakci ani mince, které použila, si peněženka nepamatuje.
     *   4. Uživatel platbu připraví znovu. Výběr mincí je náhodný, takže nová transakce může utratit DRUHOU minci.
     *      Pak jsou obě transakce platné zároveň a příjemce dostane 2× 50 000 sat.
     * DOKAZUJE: z 24 opakovaných příprav platby aspoň jedna nepoužije žádnou minci první transakce (není s ní
     * tedy v konfliktu). Kdyby peněženka mince „nejisté“ platby pro další pokus povinně použila, druhá platba by
     * tu první jen nahradila a dvakrát zaplatit by nešlo.
     * OČEKÁVÁM: SELŽE (pravděpodobnost náhodného projití je 1 : 16 milionům). Kdyby test prošel, vybírá tato
     * verze BDK mince pokaždé stejně a z nálezu zbývá jen doporučení.
     * Kdo by to musel udělat: provozovatel serveru, ke kterému je peněženka připojená (u vlastního uzlu majitel
     * sám). Zisk z toho má jen ten, komu se platí.
     */
    @Test fun NALEZ_G_poZapreneOdeslaneSeDalsiPlatbaPostaviZJineMince() {
        repeat(4) { mine() }
        val w = WalletCore(tmp.newFile(), words, server.url, noPins)
        val address = w.state().address
        confirmedPayment(address, 150_000, 1)
        confirmedPayment(address, 150_000, 2)
        repeat(6) { mine() }
        server.headers = chain
        w.sync()
        assertEquals(300_000L, w.state().confirmedSat)
        assertEquals(2, w.coins().size)

        val taken = ArrayList<String>()
        server.cheat = { m, p, _ ->
            if (m == "blockchain.transaction.broadcast") { taken += p.getString(0); FakeElectrum.Err("rejected") } else null
        }
        val first = w.prepare(payee, 50_000, 2, false)
        assertEquals(1, first.inputIds.size)
        val e = assertThrows(Exception::class.java) { w.signAndBroadcast(first) }
        assertTrue("server podepsanou transakci dostal", taken.isNotEmpty() && taken.distinct().size == 1)
        assertTrue("peněženka má varovat, ne tvrdit odesláno", e.message.orEmpty().contains("TXID"))
        w.sync()                                           // „načtení z uzlu“ – server platbu zapírá
        assertEquals(300_000L, w.state().confirmedSat)

        val independent = (1..24).count { w.prepare(payee, 50_000, 2, false).inputIds.none { it in first.inputIds } }
        assertEquals(
            "NÁLEZ G – z 24 nových příprav platby jich $independent nepoužilo minci první (zapřené) transakce; " +
                "obě platby by pak platily současně", 0, independent
        )
    }

    /**
     * Doplněno při opravě nálezu G (1.30.6). DOKAZUJE, že pojistka po nejistém odeslání:
     *  - odmítne ruční výběr, který minci nejisté platby neobsahuje, a přijme výběr, který ji obsahuje,
     *  - odmítne platbu, když je ta mince ve skupině, ze které se platit nemá (avoid), nebo je zmrazená,
     *  - nevadí u „poslat vše“ a přežije zavření a nové otevření peněženky (je uložená v souboru),
     *  - sama zmizí, jakmile peněženka vidí minci jako utracenou (zde: server platbu přestane zapírat).
     * OČEKÁVÁM: projde.
     */
    @Test fun pojistkaPoNejistemOdeslani_rucniVyberSkupinyAZmrazeni() {
        repeat(4) { mine() }
        val db = tmp.newFile()
        var w = WalletCore(db, words, server.url, noPins)
        val address = w.state().address
        confirmedPayment(address, 150_000, 1)
        confirmedPayment(address, 150_000, 2)
        repeat(6) { mine() }
        server.headers = chain
        w.sync()
        val sentRaw = ArrayList<String>()
        server.cheat = { m, p, _ ->
            if (m == "blockchain.transaction.broadcast") { sentRaw += p.getString(0); FakeElectrum.Err("rejected") } else null
        }
        val first = w.prepare(payee, 50_000, 2, false)
        assertThrows(Exception::class.java) { w.signAndBroadcast(first) }
        val used = first.inputIds.single()
        val other = w.coins().map { it.id }.single { it != used }

        // ruční výběr
        val e1 = assertThrows(Exception::class.java) { w.prepare(payee, 50_000, 2, false, selected = setOf(other)) }
        assertTrue(e1.message.orEmpty(), e1.message.orEmpty().contains(used.take(12)))
        assertTrue(used in w.prepare(payee, 50_000, 2, false, selected = setOf(used)).inputIds)
        assertTrue(used in w.prepare(payee, 50_000, 2, false, selected = setOf(used, other)).inputIds)
        // jiná skupina
        assertThrows(Exception::class.java) { w.prepare(payee, 50_000, 2, false, avoid = setOf(used)) }
        assertThrows(Exception::class.java) { w.prepare(payee, 0, 2, true, avoid = setOf(used)) }
        // zmrazená
        w.setFrozen(used.substringBefore(':'), used.substringAfter(':').toInt(), true)
        assertThrows(Exception::class.java) { w.prepare(payee, 50_000, 2, false) }
        assertThrows(Exception::class.java) { w.prepare(payee, 0, 2, true) }
        w.setFrozen(used.substringBefore(':'), used.substringAfter(':').toInt(), false)
        // poslat vše
        assertEquals(setOf(used, other), w.prepare(payee, 0, 2, true).inputIds.toSet())

        // nové otevření peněženky: pojistka je uložená
        w = WalletCore(db, words, server.url, noPins)
        w.sync()
        repeat(12) { assertTrue(used in w.prepare(payee, 50_000, 2, false).inputIds) }
        assertThrows(Exception::class.java) { w.prepare(payee, 50_000, 2, false, selected = setOf(other)) }

        // server přestane zapírat: transakce je v mempoolu, mince je utracená, omezení zmizí
        server.cheat = { _, _, _ -> null }
        val raw = unhex(sentRaw.first())
        val id = txid(raw)
        server.txs[id] = raw
        val sh = FakeElectrum.scripthash(script(address))
        server.history[sh] = server.history[sh].orEmpty() + (0 to id)
        w.sync()
        assertTrue("mince nejisté platby je teď utracená", w.coins().none { it.id == used })
        assertTrue(other in w.prepare(payee, 20_000, 2, false, selected = setOf(other)).inputIds)
    }

    /**
     * Doplněno podle mutačního testování (prosinec 2026): po POTVRZENÉM odeslání se záznam pojistky smaže, platba
     * se zapíše mezi odeslané a další platbu už nic neomezuje.
     */
    @Test fun poPotvrzenemOdeslaniPojistkaZmizi() {
        repeat(4) { mine() }
        val db = tmp.newFile()
        val w = WalletCore(db, words, server.url, noPins)
        val address = w.state().address
        confirmedPayment(address, 150_000, 1)
        confirmedPayment(address, 150_000, 2)
        repeat(6) { mine() }
        server.headers = chain
        w.sync()
        val unsure = java.io.File(db.path + ".unsure")
        // server transakci přijme a vrátí její txid
        server.cheat = { m, p, _ ->
            if (m == "blockchain.transaction.broadcast") txid(unhex(p.getString(0))) else null
        }
        val first = w.prepare(payee, 50_000, 2, false)
        val used = first.inputIds.single()
        val id = w.signAndBroadcast(first)
        assertEquals(64, id.length)
        assertTrue("platba je zapsaná mezi odeslanými z tohoto telefonu", w.sentHere(id))
        assertFalse("záznam pojistky po potvrzeném odeslání nezůstává", unsure.exists() && unsure.readText().isNotBlank())
        val other = w.coins().map { it.id }.single { it != used && !it.startsWith(id) }
        assertEquals(listOf(other), w.prepare(payee, 20_000, 2, false, selected = setOf(other)).inputIds)
        // a po novém otevření také ne
        val again = WalletCore(db, words, server.url, noPins)
        assertTrue(again.sentHere(id))
        assertEquals(listOf(other), again.prepare(payee, 20_000, 2, false, selected = setOf(other)).inputIds)
    }

    /** Dvě nejistá odeslání a jedno potvrzené: potvrzené smaže jen svůj záznam, druhý platí dál. */
    @Test fun potvrzeneOdeslaniSmazeJenSvujZaznam() {
        repeat(4) { mine() }
        val db = tmp.newFile()
        val w = WalletCore(db, words, server.url, noPins)
        val address = w.state().address
        for (i in 1..3) confirmedPayment(address, 150_000, i)
        repeat(6) { mine() }
        server.headers = chain
        w.sync()
        val ids = w.coins().map { it.id }
        server.cheat = { m, _, _ -> if (m == "blockchain.transaction.broadcast") FakeElectrum.Err("rejected") else null }
        assertThrows(Exception::class.java) { w.signAndBroadcast(w.prepare(payee, 50_000, 2, false, selected = setOf(ids[0]))) }
        // druhá platba (mince 0 + 1) projde
        server.cheat = { m, p, _ -> if (m == "blockchain.transaction.broadcast") txid(unhex(p.getString(0))) else null }
        w.signAndBroadcast(w.prepare(payee, 200_000, 2, false, selected = setOf(ids[0], ids[1])))
        val lines = java.io.File(db.path + ".unsure").takeIf { it.exists() }?.readLines().orEmpty().filter { it.isNotBlank() }
        assertEquals("zůstal jen záznam o prvním (nejistém) odeslání", listOf(ids[0]), lines)
    }
}
