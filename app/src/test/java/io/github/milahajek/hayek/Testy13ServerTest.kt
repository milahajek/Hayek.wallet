package io.github.milahajek.hayek

// POZNÁMKA (1.30.7): testy pocházejí z ověřovací kontroly č. 25 (Claude Code). Nálezy C2, G1, G2, G3 jsou od verze
// 1.30.7 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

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
// KONTROLA 25 (ověření oprav ve verzi 1.30.6), bod 3 – POJISTKA PO NEJISTÉM ODESLÁNÍ (nález G ze zprávy 24).
// Stejné prostředí jako Testy12ServerTest: skutečná knihovna BDK, místní falešný Electrum server FakeElectrum,
// žádná síť mimo tento počítač. Pomocné funkce jsou opsané z Testy12ServerTest (tam jsou soukromé).
// Slova jsou veřejně známá zkušební věta BIP39, adresa příjemce je zkušební adresa ze stávajících testů.
//
// Co už hlídají převzaté testy (neopakuji): automatický výběr po jednom zapřeném odeslání, ruční výběr bez
// povinné mince, jiná skupina, zmrazení, „poslat vše“, nové otevření peněženky (Testy12ServerTest).
//
// Očekávaný výsledek:
//   NALEZ_G1_*  SELŽE – po DVOU zapřených odesláních jde ručním výběrem postavit třetí platbu, která s tou
//                       první nemá společnou minci (pojistka si pamatuje mince, ne transakce).
//   NALEZ_G2_*  SELŽE – po nejistém „poslat vše“ přibere i malá platba VŠECHNY mince té nejisté transakce
//                       (stačila by jedna); vyšší poplatek a spojení mincí.
//   NALEZ_G3_*  SELŽE – když aplikace skončí ve chvíli, kdy čeká na odpověď serveru, pojistka se nezapíše.
//   pojistka_povinnaMinceNestaci_*  PROJDE – povinná mince + automatický doplněk, zakázané mince se nepřiberou.
//   OTAZKA_*    výsledek neumím předpovědět (záleží na knihovně BDK); PROJDE = drží, SELŽE = další cesta
//               kolem pojistky. Viz komentář u testu.
// ===========================================================================================
class Testy13ServerTest {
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

    /** Lživý server: podepsanou transakci převezme, peněžence odpoví chybou a na dotaz ji nezná. */
    private fun denyBroadcast(taken: MutableList<String>) {
        server.cheat = { m, p, _ ->
            if (m == "blockchain.transaction.broadcast") { taken += p.getString(0); FakeElectrum.Err("rejected") } else null
        }
    }

    /**
     * NÁLEZ G1 – WalletCore.kt:449–465 (unsure, unsureStill) a :764–770 (prepare).
     * Pojistka si pamatuje jednu společnou množinu MINCÍ ze všech nejistých odeslání a nové platbě stačí
     * kterákoli z nich. Správně by měla mít společnou minci s KAŽDOU nejistou transakcí zvlášť.
     * Postup:
     *   1. Peněženka má mince A a B. Platba č. 1 utratí A. Server ji převezme a zapře.
     *   2. Uživatel to zkusí znovu s ručním výběrem obou mincí: platba č. 2 utratí A + B (s č. 1 se vylučuje –
     *      pojistka tu funguje). Server ji také převezme a zapře. Pojistka teď zná mince {A, B}.
     *   3. Třetí pokus s ručním výběrem jen mince B: pojistka ho pustí, protože B je „mince z nejistého odeslání“.
     *      Platba č. 3 se ale vylučuje jen s č. 2, ne s č. 1 (ta utrácí jen A).
     *   4. Server rozešle č. 1 a č. 3: obě platí, příjemce má peníze dvakrát.
     * DOKAZUJE: třetí platba vznikne a s první nemá společnou minci.
     * OČEKÁVÁM: SELŽE. Po opravě (pamatovat si mince po transakcích a vyžadovat společnou minci s každou z nich,
     * dokud jsou její mince vidět jako neutracené) má projít.
     * Kdo by to musel udělat: stejně jako u nálezu G provozovatel serveru domluvený s příjemcem; navíc uživatel
     * musí dvakrát po sobě zkusit platbu znovu a potřetí vybrat mince ručně.
     */
    @Test fun NALEZ_G1_dveNejistaOdeslani_rucniVyberMineMinciPrvniho() {
        val w = walletWith(2, tmp.newFile())
        denyBroadcast(CopyOnWriteArrayList())

        val first = w.prepare(payee, 50_000, 2, false)
        assertEquals(1, first.inputIds.size)
        assertThrows(Exception::class.java) { w.signAndBroadcast(first) }
        w.sync()
        val a = first.inputIds.single()
        val b = w.coins().map { it.id }.single { it != a }

        val second = w.prepare(payee, 50_000, 2, false, selected = setOf(a, b))
        assertEquals("druhá platba utrácí obě mince", setOf(a, b), second.inputIds.toSet())
        assertThrows(Exception::class.java) { w.signAndBroadcast(second) }
        w.sync()
        assertEquals("server zapírá obě platby, peněženka vidí obě mince jako neutracené", 2, w.coins().size)

        val third = runCatching { w.prepare(payee, 50_000, 2, false, selected = setOf(b)) }.getOrNull()
        assertTrue(
            "NÁLEZ G1 – třetí platba vznikla z mince ${b.take(12)}… a s první (zapřenou) platbou nemá společnou " +
                "minci; obě by pak platily současně",
            third == null || third.inputIds.any { it in first.inputIds }
        )
    }

    /**
     * NÁLEZ G2 – WalletCore.kt:766–770: při automatickém výběru se do nové platby přidají VŠECHNY dostupné mince
     * nejistého odeslání („forced = usable“). K tomu, aby se transakce vylučovaly, stačí jedna.
     * Postup (poctivý uživatel, žádný útočník): telefon je bez spojení, uživatel zkusí „poslat vše“ (4 mince),
     * odeslání selže. Později pošle malou částku jinému příjemci – transakce použije všechny 4 mince.
     * Co hrozí: vyšší poplatek (platí se za každou minci) a spojení mincí, které chtěl uživatel možná držet
     * odděleně. Počet mincí a poplatek jsou před podpisem vidět, ale důvod ne.
     * DOKAZUJE: malá platba po nejistém „poslat vše“ má tolik vstupů, kolik mincí mělo nejisté odeslání.
     * OČEKÁVÁM: SELŽE (4 místo 1). Po opravě (přidat jednu minci za každou nejistou transakci) má projít.
     */
    @Test fun NALEZ_G2_poNejistemPoslatVse_malaPlatbaPribereVsechnyMince() {
        val w = walletWith(4, tmp.newFile())
        denyBroadcast(CopyOnWriteArrayList())

        val all = w.prepare(payee, 0, 2, true)
        assertEquals(4, all.inputIds.size)
        assertThrows(Exception::class.java) { w.signAndBroadcast(all) }
        w.sync()
        assertEquals(4, w.coins().size)

        val small = w.prepare(payee, 20_000, 2, false)
        assertTrue("pojistka má držet: společná mince s nejistou platbou", small.inputIds.any { it in all.inputIds })
        assertEquals(
            "NÁLEZ G2 – platba 20 000 sat (stačila by jedna mince 150 000 sat) použila ${small.inputIds.size} mincí",
            1, small.inputIds.size
        )
    }

    /**
     * NÁLEZ G3 – WalletCore.kt:906–925 (broadcastAndApply): mince nejisté platby se zapisují až PO odpovědi
     * serveru (v obsluze chyby). Lživý server nemusí odpovědět chybou – stačí, když neodpoví vůbec.
     * Postup:
     *   1. Uživatel potvrdí platbu. Server podepsanou transakci převezme a mlčí; aplikace ukazuje, že pracuje.
     *   2. Uživatel aplikaci po chvíli zavře (nebo ji Android ukončí). Do souboru pojistky se nic nezapsalo
     *      a transakce není ani v databázi peněženky.
     *   3. Po novém startu peněženka o platbě neví, mince vidí jako neutracené a pojistka mlčí. Nová platba
     *      může utratit jinou minci → obě platí.
     * Test „ukončení aplikace“ napodobuje tím, že nad stejnými soubory otevře novou peněženku ve chvíli, kdy
     * první odeslání ještě čeká na odpověď (na disku je přesně to, co by tam bylo po ukončení).
     * DOKAZUJE: z 24 příprav platby v „novém startu“ aspoň jedna nepoužije minci čekající transakce.
     * OČEKÁVÁM: SELŽE. Po opravě (zapsat mince do pojistky PŘED odesláním; po úspěchu jsou utracené a záznam
     * nevadí) má projít.
     */
    @Test fun NALEZ_G3_aplikaceSkonciBehemCekaniNaOdpoved_pojistkaSeNezapise() {
        val db = tmp.newFile()
        val w = walletWith(2, db)
        val taken = CopyOnWriteArrayList<String>()
        val release = CountDownLatch(1)
        server.cheat = { m, p, _ ->
            if (m == "blockchain.transaction.broadcast") {
                taken += p.getString(0)
                release.await(30, TimeUnit.SECONDS)          // server mlčí
                FakeElectrum.Err("rejected")
            } else null
        }
        val first = w.prepare(payee, 50_000, 2, false)
        val sending = Thread { runCatching { w.signAndBroadcast(first) } }.apply { isDaemon = true; start() }
        try {
            val until = System.currentTimeMillis() + 15_000
            while (taken.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(50)
            assertTrue("server podepsanou transakci dostal", taken.isNotEmpty())

            val again = WalletCore(db, words, server.url, noPins)     // „nový start aplikace“
            again.sync()
            assertEquals("po novém startu peněženka vidí obě mince jako neutracené", 2, again.coins().size)
            val independent =
                (1..24).count { again.prepare(payee, 50_000, 2, false).inputIds.none { it in first.inputIds } }
            assertEquals(
                "NÁLEZ G3 – z 24 nových příprav platby jich $independent nepoužilo minci transakce, kterou má " +
                    "server v ruce; pojistka o ní neví", 0, independent
            )
        } finally {
            release.countDown()
            sending.join(20_000)
        }
    }

    /**
     * Bod 3, poslední otázka zadání: chová se knihovna BDK podle očekávání, když se povinná mince přidá přes
     * addUtxos BEZ manuallySelectedOnly()?
     * DOKAZUJE (tři mince A, B, C po 150 000 sat; nejisté odeslání utratilo A):
     *   - platba 200 000 sat: použije A (povinná) a jednu další minci doplní automatický výběr,
     *   - totéž se zákazem mince C (jiná skupina): použije přesně A + B, zakázanou minci nepřibere,
     *   - když je navíc B zmrazená, platba nevznikne (A sama nestačí) – nepřibere se ani zakázaná, ani zmrazená.
     * OČEKÁVÁM: projde.
     */
    @Test fun pojistka_povinnaMinceNestaci_zbytekDoplniVyberAVynechaZakazane() {
        val w = walletWith(3, tmp.newFile())
        denyBroadcast(CopyOnWriteArrayList())
        val first = w.prepare(payee, 50_000, 2, false)
        assertEquals(1, first.inputIds.size)
        assertThrows(Exception::class.java) { w.signAndBroadcast(first) }
        w.sync()
        val a = first.inputIds.single()
        val (b, c) = w.coins().map { it.id }.filter { it != a }

        repeat(8) {
            val ids = w.prepare(payee, 200_000, 2, false).inputIds
            assertTrue("povinná mince je použita", a in ids)
            assertEquals("doplněna právě jedna další mince", 2, ids.size)
        }
        repeat(8) {
            assertEquals(setOf(a, b), w.prepare(payee, 200_000, 2, false, avoid = setOf(c)).inputIds.toSet())
        }
        w.setFrozen(b.substringBefore(':'), b.substringAfter(':').toInt(), true)
        assertThrows(Exception::class.java) { w.prepare(payee, 200_000, 2, false, avoid = setOf(c)) }
        w.setFrozen(b.substringBefore(':'), b.substringAfter(':').toInt(), false)
    }

    /**
     * OTÁZKA – server odeslání POTVRDÍ (vrátí správné TXID) a teprve potom transakci zapírá (v historii adres ji
     * nehlásí, na dotaz ji nezná). Pojistka se v tomto případě nezapisuje vůbec (zapisuje se jen při chybě).
     * Záleží tedy na knihovně BDK: buď si peněženka vlastní odeslanou transakci drží, dokud neuvidí jinou, která
     * utrácí tytéž mince (pak je vše v pořádku), nebo ji po načtení ze serveru „zapomene“ a mince nabídne znovu
     * (pak jde o další cestu kolem pojistky – stejnou situaci umí vyvolat i poctivý server, který transakci
     * s nízkým poplatkem vyhodí z fronty a někdo ji později rozešle znovu).
     * VÝSLEDEK NEUMÍM PŘEDPOVĚDĚT (bez spuštění to z kódu peněženky poznat nejde):
     *   PROJDE = peněženka si transakci drží, nebo aspoň každá nová platba použije její minci → drží.
     *   SELŽE  = nový nález: po „zmizení“ potvrzeně odeslané transakce jde postavit nezávislou platbu.
     */
    @Test fun OTAZKA_odeslaniServerPotvrdiAPakTransakciZapre() {
        val w = walletWith(2, tmp.newFile())
        val taken = CopyOnWriteArrayList<String>()
        server.cheat = { m, p, _ ->
            if (m == "blockchain.transaction.broadcast") { taken += p.getString(0); txid(unhex(p.getString(0))) } else null
        }
        val first = w.prepare(payee, 50_000, 2, false)
        w.signAndBroadcast(first)
        assertTrue("server podepsanou transakci dostal", taken.isNotEmpty())
        assertTrue("hned po odeslání je mince utracená", w.coins().none { it.id in first.inputIds })

        repeat(3) { w.sync() }                               // server o transakci „neví“
        val back = w.coins().any { it.id in first.inputIds }
        if (!back) return                                    // peněženka si odeslanou transakci drží → v pořádku

        val independent = (1..24).count { w.prepare(payee, 50_000, 2, false).inputIds.none { it in first.inputIds } }
        assertEquals(
            "OTÁZKA zodpovězena záporně – peněženka po načtení ze serveru vrátila minci odeslané transakce mezi " +
                "neutracené a z 24 nových příprav platby jich $independent tu minci nepoužilo", 0, independent
        )
    }
}
