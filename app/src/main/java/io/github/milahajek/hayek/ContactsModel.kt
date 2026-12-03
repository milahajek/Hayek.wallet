package io.github.milahajek.hayek

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Adresář a žádosti o platbu. Část WalletViewModelu vytažená beze změny chování:
 * ViewModel ji drží a jeho stejnojmenné funkce a vlastnosti sem jen přeposílají.
 * Klíče v souboru „settings“ zůstávají doslova stejné: „contacts“ a „rq:<adresa>“.
 * Stav peněženky (adresa, mince, poznámky) se čte přes funkce až při použití.
 */
class ContactsModel(
    /** Soubor „settings“ (společný pro všechny peněženky). */
    private val prefs: SharedPreferences,
    private val stateAddress: () -> String?,
    private val coins: () -> List<CoinItem>,
    private val note: (String) -> String,
    private val setNote: (String, String) -> Unit,
    private val labelChanged: () -> Unit,
) {
    // ---------- Adresář ----------
    var contacts by mutableStateOf(Contacts.fromJson(prefs.getString("contacts", null)))
    private fun saveContacts(list: List<Contact>) {
        contacts = list; prefs.edit().putString("contacts", Contacts.toJson(list)).apply(); labelChanged()
    }
    fun contactFor(address: String): Contact? =
        Contacts.normalize(address)?.let { a -> contacts.find { it.address == a } }
    /** Vrací chybovou hlášku, nebo null při úspěchu. */
    fun saveContact(name: String, address: String): String? {
        val a = Contacts.normalize(address) ?: return L("Neplatná bitcoinová adresa.", "Invalid bitcoin address.")
        val n = name.trim().takeIf { it.isNotEmpty() } ?: return L("Zadejte jméno.", "Enter a name.")
        if (stateAddress() == a || coins().any { it.address == a }) return L(
            "Tohle je adresa vaší vlastní peněženky.", "This is an address of your own wallet."
        )
        if (Contacts.nameTaken(contacts, n, a)) return L(
            "Kontakt „$n“ už máte s jinou adresou. Zvolte jiné jméno.",
            "You already have a contact „$n“ with a different address. Choose another name."
        )
        val existing = contacts.find { it.address == a }
        saveContacts(Contacts.upsert(contacts, Contact(n.take(60), a, existing?.added ?: System.currentTimeMillis())))
        return null
    }
    fun removeContact(c: Contact) = saveContacts(contacts - c)

    // ---------- Žádost o platbu ----------
    /** Popis z žádosti o platbu se po příchodu peněz sám zapíše jako poznámka k transakci. */
    fun rememberRequest(address: String, label: String) {
        val l = label.trim()
        prefs.edit().apply { if (l.isEmpty()) remove("rq:$address") else putString("rq:$address", l.take(200)) }.apply()
    }
    fun applyRequestNotes() {
        coins().forEach { c ->
            val l = prefs.getString("rq:${c.address}", null) ?: return@forEach
            if (note(c.txid).isBlank()) setNote(c.txid, l)
        }
    }
}
