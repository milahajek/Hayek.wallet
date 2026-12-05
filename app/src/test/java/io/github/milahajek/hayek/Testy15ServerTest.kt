package io.github.milahajek.hayek

// POZNÁMKA (1.30.8): testy pocházejí z ověřovací kontroly č. 26 (Claude Code). Nálezy N1, N2, N3 jsou od verze 1.30.8
// opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import org.bitcoindevkit.Address
import org.bitcoindevkit.Network
import org.bitcoindevkit.Transaction
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// ===========================================================================================
// KONTROLA 26 (zadání 14, ověření verze 1.30.7), bod 2 – POJISTKA PROTI DVOJÍ PLATBĚ PO OPRAVÁCH G1, G2, G3.
// Stejné prostředí jako Testy13ServerTest: skutečná knihovna BDK, místní falešný Electrum server FakeElectrum,
// žádná síť mimo tento počítač. Pomocné funkce jsou opsané z Testy13ServerTest (tam jsou soukromé).
// Slova jsou veřejně známá zkušební věta BIP39, adresa příjemce je zkušební adresa ze stávajících testů.
// TESTY NIKDO NESPUSTIL – výsledky níže jsou očekávání.
//
// Očekávaný výsledek:
//   staryFormatSouboru_…        PROJDE – soubor pojistky z verze 1.30.6 (jedna mince na řádek) se čte bezpečně:
//                               každá mince je vlastní „odeslání“, pravidlo je tedy přísnější, ne slabší.
//   NALEZ_N3_zapisPojistkySelze SELŽE – když se záznam před odesláním nepodaří zapsat, odeslání přesto proběhne;
//                               skončí-li pak aplikace během čekání, pojistka o platbě neví (zbytek nálezu G3).
//                               Chce to plné nebo poškozené úložiště a zároveň lživý server – velmi nízká.
// ===========================================================================================
class Testy15ServerTest {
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

    /** Peněženka s [n] potvrzenými mincemi po 150 000 sat, načtená ze serveru. */
    private fun walletWith(n: Int, db: File): WalletCore {
        repeat(4) { mine() }
        val w = WalletCore(db, words, server.url, noPins)
        val address = w.state().address
        for (i in 1..n) confirmedPayment(address, 150_000, i)
        repeat(6) { mine() }
        server.headers = chain
        w.sync()
        assertEquals(n, w.coins().size)
        return w
    }

    /**
     * Bod 2, poslední otázka zadání: je čtení souboru pojistky z verze 1.30.6 (jeden outpoint na řádek, všechny
     * mince jedné nejisté transakce pod sebou) bezpečné?
     * Verze 1.30.7 bere každý řádek jako samostatné nejisté odeslání. Dvě mince téže staré transakce jsou tedy
     * dvě skupiny a nová platba musí použít OBĚ (ve verzi 1.30.6 stačila kterákoli). Přísnější = bezpečné.
     * DOKAZUJE (mince A, B, C; starý soubor obsahuje A a B):
     *   - ruční výběr jen C nebo jen A neprojde,
     *   - ruční výběr A + B projde,
     *   - automatický výběr malé platby použije A i B.
     * OČEKÁVÁM: projde.
     */
    @Test fun staryFormatSouboru_jedenOutpointNaRadek_pojistkaDrziProKazdouMinci() {
        val db = tmp.newFile()
        val first = walletWith(3, db)
        val (a, b, c) = first.coins().map { it.id }
        File(db.path + ".unsure").writeText("$a\n$b\n")           // podoba souboru z verze 1.30.6

        val w = WalletCore(db, words, server.url, noPins)        // „start aplikace po aktualizaci“
        w.sync()
        assertEquals(3, w.coins().size)
        assertThrows(Exception::class.java) { w.prepare(payee, 20_000, 2, false, selected = setOf(c)) }
        assertThrows(Exception::class.java) { w.prepare(payee, 20_000, 2, false, selected = setOf(a)) }
        assertEquals(setOf(a, b), w.prepare(payee, 20_000, 2, false, selected = setOf(a, b)).inputIds.toSet())
        repeat(8) {
            val ids = w.prepare(payee, 20_000, 2, false).inputIds
            assertTrue("automatický výběr použije obě mince ze starého záznamu", a in ids && b in ids)
        }
    }

    /**
     * NÁLEZ N3 – WalletCore.kt:457–462 (markUnsure): neúspěšný zápis souboru pojistky se potichu ignoruje
     * (runCatching) a odeslání pokračuje. Záznam je pak jen v paměti.
     * Postup: úložiště telefonu je plné nebo poškozené (test to napodobuje tím, že na místě souboru pojistky je
     * složka – zápis tak selže stejně jako na plném disku). Uživatel potvrdí platbu, lživý server transakci
     * převezme a mlčí, uživatel aplikaci zavře. Po novém startu peněženka o platbě neví a pojistka mlčí –
     * přesně stav z nálezu G3, který oprava jinak odstranila.
     * DOKAZUJE: z 24 příprav platby v „novém startu“ aspoň jedna nepoužije minci čekající transakce.
     * OČEKÁVÁM: SELŽE (ve verzi 1.30.6 to u G3 bylo 14 z 24). Po opravě (když se záznam nepodaří zapsat,
     * transakci neodesílat a říct „uvolněte místo“) má projít – odeslání skončí chybou dřív, než server
     * cokoli dostane, a test pak selže na řádku „server podepsanou transakci dostal“; ten je potom potřeba
     * nahradit kontrolou, že server nedostal nic.
     * Závažnost: velmi nízká – plné úložiště a lživý server zároveň.
     */
    @Test fun NALEZ_N3_zapisPojistkySelze_odeslaniPresToProbehne() {
        val db = tmp.newFile()
        assertTrue("příprava: na místě souboru pojistky je složka", File(db.path + ".unsure").mkdir())
        val w = walletWith(2, db)
        val taken = CopyOnWriteArrayList<String>()
        val release = CountDownLatch(1)
        server.cheat = { m, p, _ ->
            if (m == "blockchain.transaction.broadcast") {
                taken += p.getString(0)
                release.await(30, TimeUnit.SECONDS)              // server mlčí
                FakeElectrum.Err("rejected")
            } else null
        }
        val first = w.prepare(payee, 50_000, 2, false)
        val sending = Thread { runCatching { w.signAndBroadcast(first) } }.apply { isDaemon = true; start() }
        try {
            val until = System.currentTimeMillis() + 3_000
            while (taken.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(50)
            // Úprava po opravě N3 (1.30.8), jak ji popisuje hlavička testu: odeslání skončí chybou dřív, než
            // server cokoli dostane.
            sending.join(10_000)
            assertTrue("server nesmí dostat nic, když se pojistka nepodařila zapsat", taken.isEmpty())

            // Nic neodešlo, takže není co hlídat: po novém startu jde platit z kterékoli mince.
            val again = WalletCore(db, words, server.url, noPins)     // „nový start aplikace“
            again.sync()
            assertEquals("po novém startu peněženka vidí obě mince jako neutracené", 2, again.coins().size)
            assertEquals(1, again.prepare(payee, 50_000, 2, false).inputIds.size)
        } finally {
            release.countDown()
            sending.join(20_000)
        }
    }
}
