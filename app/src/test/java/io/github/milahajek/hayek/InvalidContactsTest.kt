package io.github.milahajek.hayek

import android.content.Context
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Oprava 1 – kontakty uložené starší verzí s adresou, kterou dnešní kontrola odmítne (překlep, jiná síť, ne-ASCII
 * znak). Při načtení se nesmí ztratit (ani po dalším uložení adresáře), v seznamu jsou označené „Neplatná adresa“,
 * platit na ně nejde a dají se opravit nebo smazat. Nový kontakt s neplatnou adresou se dál neuloží.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1100dp-xxhdpi")
class InvalidContactsTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val good1 = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
    private val good2 = "bc1qnjg0jd8228aq7egyzacy8cys3knf9xvrerkf9g"
    private val typo = good1.dropLast(1) + "v"                                    // špatný kontrolní součet
    // Testnet P2WPKH, Bitcoin Core src/test/data/key_io_valid.json (chain „test“).
    private val testnet = "tb1qw508d6qejxtdg4y5r3zarvary0c5xw7kxpjzsx"
    private val cyrillic = good2.replace("a", "а")                         // cyrilské „а“ místo latinského
    private val invalid = listOf(typo, testnet, cyrillic)

    private fun stored(vararg c: Triple<String, String, Long>) = JSONArray().apply {
        c.forEach { (n, a, t) -> put(org.json.JSONObject().put("name", n).put("address", a).put("added", t)) }
    }.toString()
    private val oldBook = stored(Triple("Překlep", typo, 111L), Triple("Testnet", testnet, 222L),
                                 Triple("Cyrilice", cyrillic, 333L), Triple("Brácha", good2, 444L))

    private fun prefs() = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences(Settings.FILE, Context.MODE_PRIVATE)
    private fun savedJson() = prefs().getString("contacts", null)

    /** ViewModel nad adresářem uloženým starší verzí (ViewModel adresář čte při vytvoření). */
    private fun vmWith(json: String): WalletViewModel {
        prefs().edit().putString("contacts", json).commit()
        return WalletViewModel(ApplicationProvider.getApplicationContext())
    }

    // ------------------------------------------------------------------ načtení a uložení

    @Test fun inputAddressesReallyFailTheCheck() {
        for (a in invalid) assertNull(a, Contacts.normalize(a))
        assertEquals(good2, Contacts.normalize(good2))
        assertNotEquals(good2, cyrillic)
    }

    @Test fun contactsWithInvalidAddressSurviveLoading() {
        val l = Contacts.fromJson(oldBook)
        assertEquals(listOf("Překlep", "Testnet", "Cyrilice", "Brácha"), l.map { it.name })
        assertEquals(listOf(typo, testnet, cyrillic, good2), l.map { it.address })   // adresa beze změny
        assertEquals(listOf(111L, 222L, 333L, 444L), l.map { it.added })
        assertEquals(listOf(false, false, false, true), l.map { it.valid })
    }

    @Test fun invalidContactsSurviveSaveAndReload() {
        val l = Contacts.fromJson(oldBook)
        assertEquals(l, Contacts.fromJson(Contacts.toJson(l)))
        assertEquals(l.map { it.valid }, Contacts.fromJson(Contacts.toJson(l)).map { it.valid })
    }

    /** Uložení adresáře (nový kontakt, přejmenování, smazání jiného) neplatné kontakty nezahodí. */
    @Test fun invalidContactsSurviveEveryAddressBookWrite() {
        val vm = vmWith(oldBook)
        assertEquals(4, vm.contacts.size)
        assertNull(vm.saveContact("Petr", good1))                                  // přidání
        assertNull(vm.saveContact("Brácha Pavel", good2))                          // přejmenování
        vm.removeContact(vm.contacts.single { it.name == "Petr" })                 // smazání jiného
        for (book in listOf(vm.contacts, Contacts.fromJson(savedJson()))) {
            assertEquals(setOf(typo, testnet, cyrillic, good2), book.map { it.address }.toSet())
            assertEquals(setOf("Překlep", "Testnet", "Cyrilice"), book.filter { !it.valid }.map { it.name }.toSet())
        }
        // Po „restartu“ aplikace (nový ViewModel nad uloženým souborem) jsou tam pořád.
        val again = WalletViewModel(ApplicationProvider.getApplicationContext())
        assertEquals(setOf(typo, testnet, cyrillic, good2), again.contacts.map { it.address }.toSet())
    }

    @Test fun newContactWithInvalidAddressIsNotSaved() {
        val vm = vmWith("[]")
        for (a in invalid + listOf("bitcoin:$typo", typo.uppercase(), "nesmysl")) {
            assertEquals(a, L2("Neplatná bitcoinová adresa.", "Invalid bitcoin address."), vm.saveContact("X", a))
        }
        assertTrue(vm.contacts.isEmpty())
        assertTrue(Contacts.fromJson(savedJson()).isEmpty())
    }

    /** Na neplatný kontakt se platit nesmí: při zadání (téměř) stejné adresy ho peněženka nenabídne jako příjemce. */
    @Test fun invalidContactIsNeverOfferedAsRecipient() {
        val vm = vmWith(oldBook)
        for (a in invalid) assertNull(a, vm.contactFor(a))
        assertEquals("Brácha", vm.contactFor(good2)?.name)
        assertEquals("Brácha", vm.contactFor(good2.uppercase())?.name)
        // „Opravená“ cyrilice (= good2) patří platnému kontaktu, ne tomu neplatnému.
        assertNotEquals("Cyrilice", vm.contactFor(good2)?.name)
    }

    // ------------------------------------------------------------------ oprava a smazání

    @Test fun invalidContactCanBeCorrected() {
        val vm = vmWith(oldBook)
        val bad = vm.contacts.single { it.name == "Překlep" }
        // Oprava na stále neplatnou adresu neprojde a nic nezmění.
        assertNotNull(vm.saveContact("Překlep", testnet, replacing = bad))
        assertEquals(4, vm.contacts.size)
        assertTrue(vm.contacts.contains(bad))
        // Oprava na platnou adresu nahradí původní kontakt (stejné jméno, žádný duplikát).
        assertNull(vm.saveContact("Překlep", good1, replacing = bad))
        assertFalse(vm.contacts.contains(bad))
        assertEquals(good1, vm.contacts.single { it.name == "Překlep" }.address)
        assertTrue(vm.contacts.single { it.name == "Překlep" }.valid)
        assertEquals(4, Contacts.fromJson(savedJson()).size)
        assertEquals("Překlep", vm.contactFor(good1)?.name)
    }

    @Test fun correctingKeepsNameRulesAgainstOtherContacts() {
        val vm = vmWith(oldBook)
        val bad = vm.contacts.single { it.name == "Testnet" }
        // Jméno jiného (platného) kontaktu s jinou adresou nejde převzít.
        assertNotNull(vm.saveContact("brácha", good1, replacing = bad))
        // Oprava na adresu jiného kontaktu ho přejmenuje (jako běžné uložení) a neplatný kontakt nahradí.
        assertNull(vm.saveContact("Testnet", good2, replacing = bad))
        assertEquals(listOf(good2), vm.contacts.filter { it.name == "Testnet" }.map { it.address })
        assertEquals(3, vm.contacts.size)
    }

    @Test fun invalidContactCanBeDeleted() {
        val vm = vmWith(oldBook)
        vm.removeContact(vm.contacts.single { it.name == "Cyrilice" })
        assertEquals(setOf(typo, testnet, good2), vm.contacts.map { it.address }.toSet())
        assertEquals(setOf(typo, testnet, good2), Contacts.fromJson(savedJson()).map { it.address }.toSet())
    }

    // ------------------------------------------------------------------ seznam v UI

    private fun showDialog(vm: WalletViewModel, onPick: ((Contact) -> Unit)?) {
        rule.runOnUiThread { rule.activity.setContent { ContactsDialog(vm, onDismiss = {}, onPick = onPick) } }
        rule.waitForIdle()
    }

    private fun uiVm(): WalletViewModel {
        prefs().edit().putString("contacts", oldBook).commit()
        return ViewModelProvider(rule.activity)[WalletViewModel::class.java].also {
            // ViewModel aktivity mohl adresář načíst dřív, než se do souboru zapsal: přečíst ho znovu.
            if (it.contacts.size != 4) return WalletViewModel(ApplicationProvider.getApplicationContext())
        }
    }

    @Test fun listMarksInvalidContacts() {
        val vm = uiVm()
        showDialog(vm, onPick = null)
        rule.onAllNodesWithText(L2("Neplatná adresa", "Invalid address")).assertCountEquals(3)
        rule.onNodeWithText("Brácha").assertExists()
    }

    /**
     * Klepnutí na neplatný kontakt při výběru příjemce ho nevybere, ale otevře k opravě. Dialog úprav má zaměřené
     * textové pole s blikajícím kurzorem, takže Compose v Robolectricu nikdy „neusne“ (platí i pro platný kontakt,
     * ne kvůli opravě) – hodiny a hlavní smyčka se proto posouvají ručně.
     */
    @Test fun pickingInvalidContactOpensEditInsteadOfPaying() {
        val vm = uiVm()
        val picked = mutableListOf<Contact>()
        showDialog(vm) { picked += it }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Překlep").performClick()
        repeat(10) { rule.mainClock.advanceTimeBy(100); shadowOf(Looper.getMainLooper()).idle() }
        assertTrue("na neplatný kontakt se dá zaplatit", picked.isEmpty())
        rule.onNodeWithText(L2("Upravit kontakt", "Edit contact")).assertExists()
        rule.onNodeWithText(L2("Adresa tohoto kontaktu je neplatná", "This contact's address is invalid"), substring = true).assertExists()
    }

    @Test fun validContactCanStillBePicked() {
        val vm = uiVm()
        val picked = mutableListOf<Contact>()
        showDialog(vm) { picked += it }
        rule.onNodeWithText("Brácha").performClick()
        rule.waitForIdle()
        assertEquals(listOf(good2), picked.map { it.address })
    }
}
