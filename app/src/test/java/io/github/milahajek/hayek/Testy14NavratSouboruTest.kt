package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test

// ===========================================================================================
// Verze 1.30.7, nález P1 z kontroly č. 25: krátce po úspěšném zápisu může telefon při náhlém výpadku napájení
// vrátit PŘEDCHOZÍ podobu souboru s tajemstvími. Testy to napodobují tak, že po kroku vrátí na disk starší
// snímek souboru, ale klíče v čipu nechají v novém stavu – a peněženka se musí otevřít.
// Běží nad modelem telefonu z Testy12Model.kt. Všechny mají projít.
// ===========================================================================================
class Testy14NavratSouboruTest : Testy12Base() {

    private fun install(alias: String, recordAlias: Boolean): Expect {
        chip.createKey(alias, false)
        phone.legacyRecord(alias, "seed", SEED)
        phone.legacyRecord(alias, "pub_seed", PUB)
        if (recordAlias) phone.disk.raw { it["key_alias"] = alias }
        return Expect(seed = SEED, extras = mapOf("pub_seed" to PUB))
    }

    /** Disk se vrátí do stavu [older], klíče v čipu zůstanou, jak jsou; aplikace startuje znovu. */
    private fun diskRevertsTo(older: Snap): SecureStore {
        val keysNow = LinkedHashMap(chip.keys)
        phone.restartFrom(older)
        chip.keys.clear(); chip.keys.putAll(keysNow)
        return phone.restart()
    }

    /** Po úspěšném přesunu se disk vrátí před přesun: otevře ho starý klíč, který se proto nesmí mazat. */
    @Test fun poUspesnemPresunuSeVratiStarySoubor_penezenkaSeOtevre() {
        assumeLevelsWork()
        for ((alias, rec) in listOf("seed_key_v1" to true, "seed_key_v1" to false, "seed_key_sb1" to true, "seed_key_sb2" to true)) {
            phone.reset()
            val x = install(alias, rec)
            val s = phone.restart()
            val before = phone.snapshot("před přesunem")
            assertTrue("$alias: přesun proběhne", unlock(s))
            assertTrue("$alias: starý klíč zůstal", alias in chip.keys)
            val back = diskRevertsTo(before)
            assertOpens(back, x, "$alias (jméno uložené: $rec) – po návratu starého souboru")
            // Další odemčení hned potom nic nepokazí; později se přesun v klidu zopakuje.
            assertFalse(unlock(back)); assertOpens(back, x, "$alias – po dalším odemčení")
            val l = later()
            assertTrue("$alias: o dvě hodiny později se přesune znovu", unlock(l))
            assertOpens(phone.restart(), x, "$alias – po zopakovaném přesunu")
        }
    }

    /** Přesun se zapíše, kontrolní čtení selže, návrat se zapíše – a pak se na disk vrátí NOVÁ generace. */
    @Test fun poNavratuSeVratiNovaGenerace_penezenkaSeOtevre() {
        assumeLevelsWork()
        val x = install("seed_key_v1", true)
        val s = phone.restart()
        var writes = 0
        var gen2: Snap? = null
        phone.trap = { _, e ->
            if (e.startsWith("write:")) {
                writes++
                if (writes == 2) chip.authenticated = false          // po zápisu přesunu vyprší okno ověření
                if (writes == 3) gen2 = phone.snapshot("nová generace na disku")   // těsně před zápisem návratu
            }
        }
        assertFalse(runCatching { s.migrateToStrongBox(true) }.getOrDefault(false))
        phone.trap = null; chip.clearFaults()
        assertNotNull(gen2)
        assertEquals("seed_key_sb1", gen2!!.disk["key_alias"])
        assertOpens(s, x, "běžící aplikace po návratu")
        assertTrue("nový klíč se po návratu nemaže", "seed_key_sb1" in chip.keys)
        assertOpens(diskRevertsTo(gen2!!), x, "po návratu nové generace na disk")
    }

    /** Zápis přesunu selže: nový klíč zůstane ležet, nic se nerozbije a přesun se později dokončí. */
    @Test fun neuspesnyZapisPresunu_klicSeNemazeHned_aPozdejiSeDokonci() {
        assumeLevelsWork()
        val x = install("seed_key_v1", true)
        val s = phone.restart()
        var writes = 0
        phone.trap = { _, e -> if (e.startsWith("write:") && ++writes == 2) phone.disk.failWrites = true }
        assertFalse(runCatching { s.migrateToStrongBox(true) }.getOrDefault(false))
        phone.trap = null; phone.disk.failWrites = false
        assertOpens(s, x, "běžící aplikace")
        assertFalse("ve stejném běhu znovu ne", unlock(s))
        assertFalse("hned po restartu také ne", unlock(phone.restart()))
        assertTrue("o dvě hodiny později ano", unlock(later()))
        assertOpens(phone.restart(), x, "po dokončení")
    }

    /** Hodiny posunuté dozadu nesmí úklid uspíšit. */
    @Test fun hodinyDozadu_uklidNeuspisi() {
        assumeLevelsWork()
        val x = install("seed_key_v1", true)
        chip.createKey("seed_key_sb1", true)                       // zbytek po cizím pokusu
        assertFalse(unlock(phone.restart()))
        nowMs -= 5 * 60 * 60 * 1000L
        assertFalse(unlock(phone.restart()))
        assertTrue("seed_key_sb1" in chip.keys)
        assertOpens(phone.restart(), x, "po posunu hodin")
    }
}
