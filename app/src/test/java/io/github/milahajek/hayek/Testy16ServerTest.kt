package io.github.milahajek.hayek

// POZNÁMKA (1.30.9): test pochází z ověřovací kontroly č. 27 (Claude Code). Nález N3b je od verze 1.30.9 opravený,
// takže test označený níže „SELŽE“ teď MÁ PROJÍT.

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

// ===========================================================================================
// KONTROLA 27 (zadání 15, ověření verze 1.30.8), bod 2 – OPRAVA NÁLEZU N3 PLATÍ JEN PRO PRVNÍ POKUS.
// Stejné prostředí jako Testy15ServerTest (skutečná knihovna BDK, místní falešný Electrum server, žádná síť
// mimo tento počítač); pomocné funkce jsou opsané odtamtud. Slova jsou veřejně známá zkušební věta BIP39.
// Soubor stačí zkopírovat do app/src/test/java/io/github/milahajek/hayek/.
// TEST NIKDO NESPUSTIL – výsledek níže je očekávání.
//
// Očekávaný výsledek:
//   NALEZ_N3b_druhyPokusVeStejnemBehu_… SELŽE ve verzi 1.30.8 – po opravě (viz hlavička testu) má projít.
// ===========================================================================================
class Testy16ServerTest {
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
     * NÁLEZ N3b – WalletCore.kt:458–462 (markUnsure) a :934 (broadcastAndApply), verze 1.30.8.
     * Když se záznam pojistky nepodaří zapsat do souboru, zůstane v paměti. Při dalším pokusu o platbu ze
     * stejných mincí ho markUnsure v paměti najde („group in unsure“), vrátí „v pořádku“ a do souboru už nic
     * nezkouší zapsat. Druhý pokus tedy odejde na server bez záznamu na disku – přesně stav z nálezu N3.
     * A že druhý pokus použije stejné mince, zařídí pojistka sama: záznam v paměti dělá z mince prvního pokusu
     * minci povinnou.
     * Postup: úložiště je plné (test: na místě souboru pojistky je složka, zápis tak selže stejně jako na plném
     * disku). Uživatel potvrdí platbu → hláška „nebyla odeslána, uvolněte místo a zkuste to znovu“. Uživatel to
     * zkusí znovu (stejná aplikace, stejný běh).
     * DOKAZUJE: druhý pokus se dostane na server, přestože záznam pojistky na disku není.
     * OČEKÁVÁM: SELŽE na poslední kontrole. První dvě kontroly (první pokus skončí správnou hláškou a server
     * nedostane nic) mají projít – kdyby neprošly, oprava N3 nefunguje vůbec.
     * Po opravě (když se zápis nepodaří, záznam z paměti zase odebrat – nic neodešlo, není co hlídat; druhý
     * pokus pak zápis zkusí znovu a znovu skončí hláškou) má projít celý.
     * Závažnost: velmi nízká – stejná jako N3 (plné úložiště, lživý server a ukončení aplikace zároveň).
     */
    @Test fun NALEZ_N3b_druhyPokusVeStejnemBehu_odejdeBezZaznamuNaDisku() {
        val db = tmp.newFile()
        assertTrue("příprava: na místě souboru pojistky je složka", File(db.path + ".unsure").mkdir())
        val w = walletWith(2, db)
        val taken = CopyOnWriteArrayList<String>()
        server.cheat = { m, p, _ ->
            if (m == "blockchain.transaction.broadcast") { taken += p.getString(0); FakeElectrum.Err("rejected") }
            else null
        }

        // První pokus: oprava N3 ho zastaví dřív, než cokoli opustí telefon.
        val first = w.prepare(payee, 50_000, 2, false)
        val e1 = runCatching { w.signAndBroadcast(first) }.exceptionOrNull()
        val text = e1?.message.orEmpty()
        assertTrue(
            "první pokus má skončit hláškou o nezapsaném záznamu, skončil: $e1",
            e1 is IllegalStateException && (text.contains("nebyla odeslána") || text.contains("was not sent"))
        )
        assertTrue("první pokus: server nesmí dostat nic", taken.isEmpty())

        // Druhý pokus ve stejném běhu – úložiště je pořád plné.
        // Úprava po opravě N3b (1.30.9): záznam už v paměti nezůstává, takže minci nic nevynucuje a výběr je
        // náhodný – stejné mince se proto pro druhý pokus vyberou ručně.
        val second = w.prepare(payee, 50_000, 2, false, selected = first.inputIds.toSet())
        assertEquals("příprava: druhý pokus použije stejné mince jako první", first.inputIds.toSet(), second.inputIds.toSet())
        runCatching { w.signAndBroadcast(second) }
        assertTrue(
            "NÁLEZ N3b – záznam pojistky se nepodařilo zapsat ani napodruhé, a druhý pokus přesto odešel na server " +
                "(server dostal ${taken.size} transakci)", taken.isEmpty()
        )
    }
}
