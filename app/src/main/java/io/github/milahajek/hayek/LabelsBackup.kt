package io.github.milahajek.hayek

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Záloha štítků (BIP-329). Část WalletViewModelu vytažená beze změny chování:
 * ViewModel ji drží a jeho stejnojmenné funkce a vlastnosti sem jen přeposílají.
 * Uložení a načtení dál běží ve ViewModelu přes run { } (příznak busy a hlášení chyb), sem se
 * přesunula jen jejich těla [exportLabels] a [importLabels].
 *
 * Soubory zobrazené peněženky (poznámky, značky, nastavení peněženky) a její mince se čtou přes funkce
 * až při použití. Klíče zůstávají doslova stejné: „label_changes“, „labels_backup_at“ (soubor peněženky),
 * „contacts“ (soubor „settings“), poznámky a značky „a:“ / „c:“.
 */
class LabelsBackup(
    /** Soubor „settings“ (společný pro všechny peněženky). */
    private val settings: Settings,
    /** Soubor nastavení zobrazené peněženky. */
    private val wPrefs: () -> SharedPreferences,
    private val notesPrefs: () -> SharedPreferences,
    private val tagPrefs: () -> SharedPreferences,
    private val labels: LabelsModel,
    private val contactsModel: ContactsModel,
    private val coins: () -> List<CoinItem>,
    private val setCoins: (List<CoinItem>) -> Unit,
    private val stateAddress: () -> String?,
    private val core: () -> WalletCore?,
    /** Zámek spojení s uzlem sdílený s ViewModelem. */
    private val lock: Mutex,
    /** Zahodí připravenou platbu (jako dřív `prepared = null`). */
    private val clearPrepared: () -> Unit,
    private val readUri: suspend (android.net.Uri) -> ByteArray,
    private val writeUri: suspend (android.net.Uri, ByteArray) -> Unit,
    private val setMessage: (String) -> Unit,
) {
    /** Po obnově ze slov nabídnout načtení zálohy štítků. */
    var offerLabelsImport by mutableStateOf(false)
    /** Počet změn štítků od poslední zálohy (poznámky, značky, zmrazení). */
    var labelChanges by mutableIntStateOf(wPrefs().getInt("label_changes", 0))
    val lastLabelsBackup: Long get() { labelChanges; return wPrefs().getLong("labels_backup_at", 0) }
    fun labelChanged() { labelChanges++; wPrefs().edit().putInt("label_changes", labelChanges).apply() }

    /** Sestaví zálohu: poznámky, značky adres, značky a zmrazení současných mincí. */
    fun labelsForExport(): Bip329.Labels {
        val notes = notesPrefs().all.mapNotNull { (k, v) -> (v as? String)?.takeIf { it.isNotBlank() }?.let { k to it } }
            .toMap()
        val addrs = tagPrefs().all.mapNotNull { (k, v) ->
            if (k.startsWith("a:")) CoinTag.of(v as? String)?.let { k.removePrefix("a:") to it } else null
        }.toMap()
        val outs = coins().mapNotNull { c ->
            val t = labels.coinTag(c)
            if (t == null && !c.frozen) null else c.id to Bip329.Output(t, if (c.frozen) false else null)
        }.toMap()
        return Bip329.Labels(notes, outs, addrs, contactsModel.contacts.associate { it.address to it.name })
    }

    /** Tělo ViewModelového exportLabels (to ho spouští přes run { }). */
    suspend fun exportLabels(uri: android.net.Uri, password: String) {
        val text = Bip329.toJsonl(labelsForExport())
        val bytes = withContext(Dispatchers.Default) {
            if (password.isEmpty()) text.toByteArray() else Bip329.encrypt(text, password)
        }
        writeUri(uri, bytes)
        labelChanges = 0
        wPrefs().edit().putInt("label_changes", 0).putLong("labels_backup_at", System.currentTimeMillis()).apply()
        setMessage(
            L("Štítky uloženy ✔\n", "Labels saved ✔\n", "Labels gespeichert ✔\n", "Etiquetas guardadas ✔\n", "Etiquetas salvas ✔\n", "Etichette salvate ✔\n", "Etykiety zapisane ✔\n", "Étiquettes enregistrées ✔\n") + (
                if (password.isEmpty()) L(
                    "Soubor není šifrovaný – uložte ho na bezpečné místo.",
                    "The file is not encrypted – keep it somewhere safe.",
                    "Die Datei ist nicht verschlüsselt – bewahre sie sicher auf.",
                    "El archivo no está cifrado: guárdalo en un lugar seguro.",
                    "O arquivo não está criptografado: guarde-o em um lugar seguro.",
                    "Il file non è cifrato – conservalo in un posto sicuro.",
                    "Plik nie jest zaszyfrowany – przechowuj go w bezpiecznym miejscu.",
                    "Le fichier n'est pas chiffré – conservez-le en lieu sûr."
                )
                else L(
                    "Soubor je zašifrovaný heslem. Bez hesla ho nikdo nepřečte.",
                    "The file is encrypted with a password. Without the password nobody can read it.",
                    "Die Datei ist mit einem Passwort verschlüsselt. Ohne das Passwort kann sie niemand lesen.",
                    "El archivo está cifrado con contraseña. Sin la contraseña nadie puede leerlo.",
                    "O arquivo está criptografado com senha. Sem a senha ninguém consegue lê-lo.",
                    "Il file è cifrato con una password. Senza la password nessuno può leggerlo.",
                    "Plik jest zaszyfrowany hasłem. Bez hasła nikt go nie odczyta.",
                    "Le fichier est chiffré par un mot de passe. Sans le mot de passe, personne ne peut le lire."
                )
                )
        )
    }

    var labelsImportNeedsPassword by mutableStateOf<android.net.Uri?>(null)

    /** Tělo ViewModelového importLabels (to ho spouští přes run { }). U šifrovaného souboru bez hesla si o heslo řekne. */
    suspend fun importLabels(uri: android.net.Uri, password: String?) {
        val data = readUri(uri)
        val text = if (Bip329.isEncrypted(data)) {
            if (password == null) { labelsImportNeedsPassword = uri; return }
            withContext(Dispatchers.Default) { Bip329.decrypt(data, password) }
        } else String(data)
        labelsImportNeedsPassword = null; offerLabelsImport = false
        val l = Bip329.parse(text)
        require(l.size > 0) {
            L(
                "V souboru nejsou žádné štítky, které by Hayek Wallet znala.",
                "The file contains no labels Hayek Wallet understands.",
                "Die Datei enthält keine Labels, die Hayek Wallet versteht.",
                "El archivo no contiene etiquetas que Hayek Wallet entienda.",
                "O arquivo não contém etiquetas que a Hayek Wallet entenda.",
                "Il file non contiene etichette comprensibili per Hayek Wallet.",
                "Plik nie zawiera etykiet, które Hayek Wallet rozumie.",
                "Le fichier ne contient aucune étiquette que Hayek Wallet comprend."
            )
        }
        // Soubor jen doplňuje, co chybí: existující poznámky a značky (KYC / Bez KYC) nepřepíše. Jinak by cizí
        // „záloha“ potichu přeznačila mince a příští platba by propojila obě skupiny.
        val np = notesPrefs()
        // Kolik toho soubor opravdu přidal – při opakovaném načtení stejné zálohy to musí být nula.
        var newNotes = 0
        np.edit().apply { l.notes.forEach { (k, v) -> if (!np.contains(k)) { putString(k, v); newNotes++ } } }.apply()
        labels.notesVersion++
        // Kontakty ze souboru nesmí podvrhnout adresu známému jménu („Brácha“ s cizí adresou) ani přejmenovat
        // existující kontakt – takové se přeskočí. Nové kontakty se vypíšou, aby je šlo zkontrolovat.
        val added = mutableListOf<String>(); var skipped = 0
        if (l.contacts.isNotEmpty()) {
            val ownAddrs = coins().map { it.address }.toSet() + listOfNotNull(stateAddress())
            val merged = l.contacts.entries.fold(contactsModel.contacts) { acc, (a, n) ->
                val addr = Contacts.normalize(a) ?: return@fold acc
                val name = n.trim().take(60)
                val existing = acc.find { it.address == addr }
                when {
                    name.isEmpty() || addr in ownAddrs -> { skipped++; acc }
                    existing != null -> { if (existing.name != name) skipped++; acc }
                    acc.any { it.name.trim().equals(name, ignoreCase = true) } -> { skipped++; acc }
                    else -> { added += name; Contacts.upsert(acc, Contact(name, addr, System.currentTimeMillis())) }
                }
            }
            contactsModel.contacts = merged; settings.setContactsJson(Contacts.toJson(merged))
        }
        val tp = tagPrefs()
        var newAddrTags = 0; var newCoinTags = 0
        tp.edit().apply {
            l.addresses.forEach { (a, t) -> if (!tp.contains("a:$a")) { putString("a:$a", t.key); newAddrTags++ } }
            l.outputs.forEach { (id, o) -> o.tag?.let { if (!tp.contains("c:$id")) { putString("c:$id", it.key); newCoinTags++ } } }
        }.apply(); labels.tagsVersion++
        var frozen = 0
        val c = core()
        // Soubor smí mince jen zmrazit, nikdy rozmrazit – rozmrazit třeba prachovou minci (dust útok) jde jen ručně.
        if (c != null) l.outputs.filter { it.value.spendable == false }.forEach { (id, _) ->
            val coin = coins().find { it.id == id } ?: return@forEach
            if (!coin.frozen) {
                lock.withLock { withContext(Dispatchers.IO) { c.setFrozen(coin.txid, coin.vout, true) } }
                frozen++
            }
        }
        if (frozen > 0 && c != null) setCoins(lock.withLock { withContext(Dispatchers.IO) { c.coins() } })
        clearPrepared()
        val fileCoinTags = l.outputs.count { it.value.tag != null }
        val nothingNew = newNotes + newCoinTags + newAddrTags + added.size + frozen == 0
        setMessage(
            L(
                "Štítky načteny ✔\nV souboru – poznámky: ${l.notes.size} · značky mincí: $fileCoinTags · značky adres: ${l.addresses.size} · kontakty: ${l.contacts.size}",
                "Labels imported ✔\nIn the file – notes: ${l.notes.size} · coin tags: $fileCoinTags · address tags: ${l.addresses.size} · contacts: ${l.contacts.size}",
                "Labels importiert ✔\nIn der Datei – Notizen: ${l.notes.size} · Coin-Markierungen: $fileCoinTags · Adress-Markierungen: ${l.addresses.size} · Kontakte: ${l.contacts.size}",
                "Etiquetas importadas ✔\nEn el archivo – notas: ${l.notes.size} · etiquetas de monedas: $fileCoinTags · etiquetas de direcciones: ${l.addresses.size} · contactos: ${l.contacts.size}",
                "Etiquetas importadas ✔\nNo arquivo – notas: ${l.notes.size} · etiquetas de moedas: $fileCoinTags · etiquetas de endereços: ${l.addresses.size} · contatos: ${l.contacts.size}",
                "Etichette importate ✔\nNel file – note: ${l.notes.size} · etichette delle monete: $fileCoinTags · etichette degli indirizzi: ${l.addresses.size} · contatti: ${l.contacts.size}",
                "Etykiety zaimportowane ✔\nW pliku – notatki: ${l.notes.size} · oznaczenia monet: $fileCoinTags · oznaczenia adresów: ${l.addresses.size} · kontakty: ${l.contacts.size}",
                "Étiquettes importées ✔\nDans le fichier – notes : ${l.notes.size} · étiquettes de pièces : $fileCoinTags · étiquettes d'adresses : ${l.addresses.size} · contacts : ${l.contacts.size}"
            ) +
                (if (nothingNew) L(
                    "\nNic nového – všechno už v peněžence bylo.",
                    "\nNothing new – the wallet already had all of it.",
                    "\nNichts Neues – alles war schon in der Wallet.",
                    "\nNada nuevo: la billetera ya lo tenía todo.",
                    "\nNada novo: a carteira já tinha tudo.",
                    "\nNiente di nuovo – il portafoglio aveva già tutto.",
                    "\nNic nowego – portfel miał już wszystko.",
                    "\nRien de nouveau – le portefeuille avait déjà tout."
                ) else L(
                    "\nNově přidáno – poznámky: $newNotes · značky mincí: $newCoinTags · značky adres: $newAddrTags · kontakty: ${added.size}",
                    "\nNewly added – notes: $newNotes · coin tags: $newCoinTags · address tags: $newAddrTags · contacts: ${added.size}",
                    "\nNeu hinzugefügt – Notizen: $newNotes · Coin-Markierungen: $newCoinTags · Adress-Markierungen: $newAddrTags · Kontakte: ${added.size}",
                    "\nNuevo – notas: $newNotes · etiquetas de monedas: $newCoinTags · etiquetas de direcciones: $newAddrTags · contactos: ${added.size}",
                    "\nNovo – notas: $newNotes · etiquetas de moedas: $newCoinTags · etiquetas de endereços: $newAddrTags · contatos: ${added.size}",
                    "\nAggiunti – note: $newNotes · etichette delle monete: $newCoinTags · etichette degli indirizzi: $newAddrTags · contatti: ${added.size}",
                    "\nNowo dodane – notatki: $newNotes · oznaczenia monet: $newCoinTags · oznaczenia adresów: $newAddrTags · kontakty: ${added.size}",
                    "\nNouvellement ajoutés – notes : $newNotes · étiquettes de pièces : $newCoinTags · étiquettes d'adresses : $newAddrTags · contacts : ${added.size}"
                )) +
                (if (frozen > 0) L(" · zmrazeno mincí: $frozen", " · coins frozen: $frozen", " · eingefrorene Coins: $frozen", " · monedas congeladas: $frozen", " · moedas congeladas: $frozen", " · monete congelate: $frozen", " · zamrożone monety: $frozen", " · pièces gelées : $frozen") else "") +
                (if (added.isNotEmpty()) L(
                    "\n\nNové kontakty – zkontrolujte jejich adresy: ", "\n\nNew contacts – check their addresses: ",
                    "\n\nNeue Kontakte – prüfe ihre Adressen: ",
                    "\n\nContactos nuevos; comprueba sus direcciones: ",
                    "\n\nContatos novos; confira os endereços deles: ",
                    "\n\nNuovi contatti – controlla i loro indirizzi: ",
                    "\n\nNowe kontakty – sprawdź ich adresy: ",
                    "\n\nNouveaux contacts – vérifiez leurs adresses : "
                ) + added.joinToString(", ") else "") +
                (if (skipped > 0) L(
                    "\n⚠ Přeskočeno kontaktů: $skipped (stejné jméno s jinou adresou, nebo by přejmenovaly existující kontakt).",
                    "\n⚠ Contacts skipped: $skipped (same name with a different address, or they would rename an existing contact).",
                    "\n⚠ Übersprungene Kontakte: $skipped (gleicher Name mit anderer Adresse, oder sie würden einen bestehenden Kontakt umbenennen).",
                    "\n⚠ Contactos omitidos: $skipped (mismo nombre con otra dirección, o cambiarían el nombre de un contacto existente).",
                    "\n⚠ Contatos ignorados: $skipped (mesmo nome com outro endereço, ou renomeariam um contato existente).",
                    "\n⚠ Contatti saltati: $skipped (stesso nome con un indirizzo diverso, oppure rinominerebbero un contatto esistente).",
                    "\n⚠ Pominięte kontakty: $skipped (ta sama nazwa z innym adresem albo zmieniłyby nazwę istniejącego kontaktu).",
                    "\n⚠ Contacts ignorés : $skipped (même nom avec une autre adresse, ou ils renommeraient un contact existant)."
                ) else "")
        )
    }
}
