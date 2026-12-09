package io.github.milahajek.hayek

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity

private fun short(a: String) = a.take(10) + "…" + a.takeLast(6)

/** Výběr příjemce z adresáře (onPick = null → jen správa). */
@Composable
fun ContactsDialog(
    vm: WalletViewModel, onDismiss: () -> Unit, onPick: ((Contact) -> Unit)? = null
) {
    val ctx = LocalContext.current
    var edit by remember { mutableStateOf<Contact?>(null) }
    var adding by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Contact?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Person, null) },
        title = {
            Text(if (onPick != null) L("Vybrat příjemce", "Choose recipient", "Empfänger wählen") else L("Adresář", "Address book", "Adressbuch"))
        },
        text = {
            if (vm.contacts.isEmpty()) Text(
                L(
                    "Adresář je prázdný. Adresu uložíte při odesílání tlačítkem „Uložit do adresáře“, nebo ji přidejte tady.",
                    "The address book is empty. Save an address when sending with „Save to address book“, or add it here.",
                    "Das Adressbuch ist leer. Speichere eine Adresse beim Senden mit „Im Adressbuch speichern“ oder füge sie hier hinzu."
                ),
                fontSize = 14.sp
            )
            else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(vm.contacts, key = { it.address }) { c ->
                    ListItem(
                        colors = ListItemDefaults.colors(
                            containerColor = androidx.compose.ui.graphics.Color.Transparent
                        ),
                        // Na kontakt s neplatnou adresou se platit nesmí: klepnutí ho otevře k opravě, nevybere ho.
                        modifier = Modifier.clickable { if (onPick != null && c.valid) onPick(c) else edit = c },
                        headlineContent = { Text(c.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = {
                            Column {
                                if (!c.valid) Text(
                                    L("Neplatná adresa", "Invalid address", "Ungültige Adresse"), fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error
                                )
                                Text(short(c.address), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                            }
                        },
                        trailingContent = if (onPick == null) {
                            {
                                IconButton(onClick = { confirmDelete = c }) {
                                    Icon(Icons.Default.Delete, L("Smazat", "Delete", "Löschen"))
                                }
                            }
                        } else null,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(L("Zavřít", "Close", "Schließen")) } },
        dismissButton = { TextButton(onClick = { adding = true }) { Text(L("Přidat kontakt", "Add contact", "Kontakt hinzufügen")) } },
    )
    if (adding || edit != null) SaveContactDialog(
        vm, edit?.address ?: "", edit?.name ?: "", editing = edit != null, replacing = edit?.takeIf { !it.valid }
    ) {
        adding = false
        edit = null
    }
    confirmDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(L("Smazat kontakt?", "Delete contact?", "Kontakt löschen?")) },
            text = { Text("${c.name}\n${short(c.address)}") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    (ctx as? FragmentActivity)?.auth(vm, L("Smazat kontakt", "Delete contact", "Kontakt löschen"), strong = true) {
                        vm.removeContact(c)
                    }
                }) { Text(L("Smazat", "Delete", "Löschen")) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(L("Zrušit", "Cancel", "Abbrechen")) } },
        )
    }
}

/**
 * Uložení / přejmenování kontaktu. [replacing] = kontakt s neplatnou adresou: adresu jde opravit
 * a po uložení (jen s platnou adresou) nahradí původní kontakt.
 */
@Composable
fun SaveContactDialog(
    vm: WalletViewModel, address: String, name: String = "", editing: Boolean = false, replacing: Contact? = null,
    onDone: () -> Unit
) {
    val addressEditable = !editing || replacing != null
    val ctx = LocalContext.current
    var n by remember { mutableStateOf(name) }
    var a by remember { mutableStateOf(address) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDone,
        title = {
            Text(if (editing) L("Upravit kontakt", "Edit contact", "Kontakt bearbeiten") else L("Uložit do adresáře", "Save to address book", "Im Adressbuch speichern"))
        },
        text = {
            Column {
                OutlinedTextField(
                    n,
                    {
                        n = it.take(60)
                        err = null
                    },
                    label = { Text(L("Jméno", "Name", "Name")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    a,
                    {
                        a = it.trim()
                        err = null
                    },
                    label = { Text(L("Bitcoinová adresa", "Bitcoin address", "Bitcoin-Adresse")) }, enabled = addressEditable,
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = if (addressEditable) {
                        {
                            IconButton(onClick = {
                                paste(ctx)?.let { p -> a = parsePaymentQr(p)?.address ?: p.trim() }
                            }) {
                                Icon(Icons.Default.ContentPaste, L("Vložit", "Paste", "Einfügen"))
                            }
                        }
                    } else null
                )
                if (replacing != null && err == null) Text(
                    L(
                        "Adresa tohoto kontaktu je neplatná (překlep, jiná síť nebo nepovolený znak). Opravte ji podle příjemce, nebo kontakt smažte.",
                        "This contact's address is invalid (typo, another network or a disallowed character). Correct it with the recipient, or delete the contact.",
                        "Die Adresse dieses Kontakts ist ungültig (Tippfehler, anderes Netzwerk oder unzulässiges Zeichen). Korrigiere sie mit dem Empfänger oder lösche den Kontakt."
                    ),
                    color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)
                )
                err?.let {
                    Text(
                        it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (!editing) Text(
                    L(
                        "Adresu si před uložením ověřte s příjemcem – adresář ji pak bude nabízet při každé platbě.",
                        "Verify the address with the recipient before saving – the address book will offer it for every payment.",
                        "Prüfe die Adresse vor dem Speichern mit dem Empfänger – das Adressbuch bietet sie bei jeder Zahlung an."
                    ),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // Adresář určuje, kam půjdou peníze – změna jen s otiskem (stejně jako platba).
                val act = ctx as? FragmentActivity
                if (act == null) err = L("Nelze ověřit.", "Can't verify.", "Prüfung nicht möglich.")
                else act.auth(
                    vm, if (editing) L("Upravit kontakt", "Edit contact", "Kontakt bearbeiten") else L("Uložit kontakt", "Save contact", "Kontakt speichern"),
                    strong = true
                ) {
                    err = vm.saveContact(n, a, replacing)
                    if (err == null) onDone()
                }
            }) { Text(L("Uložit", "Save", "Speichern")) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(L("Zrušit", "Cancel", "Abbrechen")) } },
    )
}

/** Jméno kontaktu pod adresou příjemce (nebo nabídka uložení). */
@Composable
fun ContactHint(vm: WalletViewModel, address: String) {
    if (Contacts.normalize(address) == null) return
    val c = vm.contactFor(address)
    var save by remember { mutableStateOf(false) }
    if (c != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        Icon(Icons.Default.Person, null, Modifier.size(18.dp), tint = HayekOrange)
        Spacer(Modifier.width(6.dp))
        Text(c.name, fontWeight = FontWeight.SemiBold)
        Text(
            L("  · z adresáře", "  · from address book", "  · aus dem Adressbuch"), fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else TextButton(onClick = { save = true }) { Text(L("+ Uložit do adresáře", "+ Save to address book", "+ Im Adressbuch speichern")) }
    if (save) SaveContactDialog(vm, address) { save = false }
}
