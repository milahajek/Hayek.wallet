package io.github.milahajek.hayek

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Adresář a žádosti o platbu. Část WalletViewModelu vytažená beze změny chování:
 * ViewModel ji drží a jeho stejnojmenné funkce a vlastnosti sem jen přeposílají.
 * Soubor „settings“ čte a zapisuje přes Settings (klíče doslova stejné: „contacts“ a „rq:<adresa>“).
 * Stav peněženky (adresa, mince, poznámky) se čte přes funkce až při použití.
 */
class ContactsModel(
    /** Soubor „settings“ (společný pro všechny peněženky). */
    private val settings: Settings,
    private val stateAddress: () -> String?,
    private val coins: () -> List<CoinItem>,
    private val note: (String) -> String,
    private val setNote: (String, String) -> Unit,
    private val labelChanged: () -> Unit,
) {
    // ---------- Adresář ----------
    var contacts by mutableStateOf(Contacts.fromJson(settings.contactsJson()))
    private fun saveContacts(list: List<Contact>) {
        contacts = list; settings.setContactsJson(Contacts.toJson(list)); labelChanged()
    }
    /** Kontakt s touto adresou – jen s platnou adresou (na neplatný kontakt se platit nesmí). */
    fun contactFor(address: String): Contact? =
        Contacts.normalize(address)?.let { a -> contacts.find { it.address == a && it.valid } }
    /**
     * Vrací chybovou hlášku, nebo null při úspěchu. Adresa musí projít kontrolou – kontakt s neplatnou adresou
     * se nově neuloží. [replacing] = opravovaný kontakt s neplatnou adresou: po uložení se nahradí novým.
     */
    fun saveContact(name: String, address: String, replacing: Contact? = null): String? {
        val a = Contacts.normalize(address) ?: return L("Neplatná bitcoinová adresa.", "Invalid bitcoin address.", "Ungültige Bitcoin-Adresse.", "Dirección de bitcoin no válida.", "Endereço de bitcoin inválido.", "Indirizzo bitcoin non valido.", "Nieprawidłowy adres bitcoin.", "Adresse bitcoin invalide.")
        val n = name.trim().takeIf { it.isNotEmpty() } ?: return L("Zadejte jméno.", "Enter a name.", "Gib einen Namen ein.", "Introduce un nombre.", "Digite um nome.", "Inserisci un nome.", "Wpisz nazwę.", "Saisissez un nom.")
        if (stateAddress() == a || coins().any { it.address == a }) return L(
            "Tohle je adresa vaší vlastní peněženky.", "This is an address of your own wallet.",
            "Das ist eine Adresse deiner eigenen Wallet.",
            "Esta es una dirección de tu propia billetera.",
            "Este é um endereço da sua própria carteira.",
            "Questo è un indirizzo di un tuo portafoglio.",
            "To jest adres twojego własnego portfela.",
            "C'est une adresse de l'un de vos portefeuilles."
        )
        val others = if (replacing != null) contacts - replacing else contacts
        if (Contacts.nameTaken(others, n, a)) return L(
            "Kontakt „$n“ už máte s jinou adresou. Zvolte jiné jméno.",
            "You already have a contact „$n“ with a different address. Choose another name.",
            "Du hast bereits einen Kontakt „$n“ mit einer anderen Adresse. Wähle einen anderen Namen.",
            "Ya tienes un contacto „$n“ con otra dirección. Elige otro nombre.",
            "Você já tem um contato „$n“ com outro endereço. Escolha outro nome.",
            "Hai già un contatto «$n» con un indirizzo diverso. Scegli un altro nome.",
            "Masz już kontakt „$n” z innym adresem. Wybierz inną nazwę.",
            "Vous avez déjà un contact « $n » avec une autre adresse. Choisissez un autre nom."
        )
        val existing = others.find { it.address == a }
        saveContacts(Contacts.upsert(others, Contact(n.take(60), a, existing?.added ?: System.currentTimeMillis())))
        return null
    }
    fun removeContact(c: Contact) = saveContacts(contacts - c)

    // ---------- Žádost o platbu ----------
    /** Popis z žádosti o platbu se po příchodu peněz sám zapíše jako poznámka k transakci. */
    fun rememberRequest(address: String, label: String) {
        val l = label.trim()
        settings.setRequest(address, if (l.isEmpty()) null else l.take(200))
    }
    fun applyRequestNotes() {
        coins().forEach { c ->
            val l = settings.request(c.address) ?: return@forEach
            if (note(c.txid).isBlank()) setNote(c.txid, l)
        }
    }
}
