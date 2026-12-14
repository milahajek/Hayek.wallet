package io.github.milahajek.hayek

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Barva a ikona druhu peněženky: kapesní (klíče v telefonu) = oranžová, trezor (jen sledování) = modrá se zámkem. */
val VaultBlue = Color(0xFF3B7DDD)
fun walletColor(w: WalletInfo?): Color = if (w?.isWatch == true) VaultBlue else HayekOrange
fun walletIcon(w: WalletInfo?): ImageVector =
    if (w?.isWatch == true) Icons.Default.Lock else Icons.Default.PhoneAndroid
fun walletKindText(w: WalletInfo): String =
    if (w.isWatch) L("jen sledování · podpis Coldcardem", "watch-only · signed by Coldcard", "Watch-only · signiert die Coldcard", "solo lectura · firma la Coldcard", "somente leitura · assinado pela Coldcard", "sola lettura · firma la Coldcard", "tylko podgląd · podpisuje Coldcard", "lecture seule · signé par la Coldcard")
    else L("klíče v telefonu", "keys on this phone", "Schlüssel auf diesem Telefon", "claves en este teléfono", "chaves neste telefone", "chiavi su questo telefono", "klucze w tym telefonie", "clés sur ce téléphone")

/** Přepínač peněženek nahoře na hlavní obrazovce (jen když jich je víc). */
@Composable
fun WalletSwitcher(vm: WalletViewModel) {
    val list = vm.wallets
    if (list.size < 2) return
    val many = list.size > 3
    Row(
        Modifier.fillMaxWidth().then(if (many) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        list.forEach { w ->
            val active = w.id == vm.activeId
            val c = walletColor(w)
            val shape = RoundedCornerShape(18.dp)
            Column(
                (if (many) Modifier.width(150.dp) else Modifier.weight(1f))
                    .clip(shape)
                    .background(if (active) c.copy(alpha = 0.16f) else Color.Transparent)
                    .border(
                        if (active) 2.dp else 1.dp, if (active) c else MaterialTheme.colorScheme.outlineVariant,
                        shape
                    )
                    .clickable(role = Role.Tab) { vm.switchWallet(w.id) }
                    .semantics { selected = active; contentDescription = vm.walletName(w) }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(walletIcon(w), null, Modifier.size(16.dp), tint = c)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        vm.walletName(w),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    vm.balances[w.id]?.let { vm.amount(it) }
                        ?: if (vm.isBroken(w.id)) L("nejde otevřít", "can't open", "lässt sich nicht öffnen", "no se puede abrir", "não abre", "non si apre", "nie da się otworzyć", "impossible à ouvrir") else "…",
                    fontSize = 13.sp,
                    color = if (active) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
    Text(
        L("Celkem ve všech peněženkách: ", "Total in all wallets: ", "Gesamt in allen Wallets: ", "Total en todas las billeteras: ", "Total em todas as carteiras: ", "Totale in tutti i portafogli: ", "Razem we wszystkich portfelach: ", "Total de tous les portefeuilles : ") + vm.amount(vm.totalAll),
        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
    )
}

/** Malý štítek „ve které peněžence jsem“ – na obrazovkách Přijmout / Odeslat. */
@Composable
fun WalletBadge(vm: WalletViewModel) {
    if (vm.wallets.size < 2) return
    val w = vm.activeWallet ?: return
    val c = walletColor(w)
    Row(
        Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f))
            .border(1.dp, c, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(walletIcon(w), null, Modifier.size(14.dp), tint = c)
        Spacer(Modifier.width(6.dp))
        Text(vm.walletName(w), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Odeslat: rychlá volba „do mé jiné peněženky“ (vyplní její další volnou adresu). */
@Composable
fun OwnWalletChips(vm: WalletViewModel, onPick: (String) -> Unit) {
    val others = vm.wallets.filter { it.id != vm.activeId && vm.balances.containsKey(it.id) }
    if (others.isEmpty()) return
    Text(L("Do mé peněženky:", "To my wallet:", "An meine Wallet:", "A mi billetera:", "Para a minha carteira:", "Al mio portafoglio:", "Do mojego portfela:", "Vers mon portefeuille :"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        others.forEach { w ->
            val c = walletColor(w)
            AssistChip(
                onClick = { vm.ownAddress(w.id)?.let(onPick) },
                label = { Text(vm.walletName(w)) },
                leadingIcon = { Icon(walletIcon(w), null, Modifier.size(16.dp), tint = c) },
                border = AssistChipDefaults.assistChipBorder(true, borderColor = c)
            )
        }
    }
}

/** Upozornění pod adresou, když jde platba do vlastní peněženky. */
@Composable
fun OwnWalletHint(vm: WalletViewModel, address: String) {
    val id = vm.ownWalletOf(address) ?: return
    val w = vm.wallets.find { it.id == id } ?: return
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(walletColor(w)))
        Spacer(Modifier.width(6.dp))
        Text(
            L(
                "Vaše peněženka „${vm.walletName(w)}“ – značka KYC / bez KYC i poznámka se přenesou.",
                "Your wallet „${vm.walletName(w)}“ – the KYC / no-KYC tag and note will carry over.",
                "Deine Wallet „${vm.walletName(w)}“ – KYC-/No-KYC-Markierung und Notiz werden übernommen.",
                "Tu billetera „${vm.walletName(w)}“: la etiqueta KYC / sin KYC y la nota se conservarán.",
                "Sua carteira „${vm.walletName(w)}“: a etiqueta KYC / sem KYC e a nota serão mantidas.",
                "Il tuo portafoglio «${vm.walletName(w)}» – l'etichetta KYC / senza KYC e la nota verranno trasferite.",
                "Twój portfel „${vm.walletName(w)}” – oznaczenie KYC / bez KYC i notatka zostaną przeniesione.",
                "Votre portefeuille « ${vm.walletName(w)} » – l'étiquette KYC / sans KYC et la note seront reprises."
            ),
            fontSize = 13.sp
        )
    }
}

/** Nastavení → Peněženky: seznam, přejmenování, přidání. */
@Composable
fun WalletsSection(vm: WalletViewModel, act: androidx.fragment.app.FragmentActivity) {
    var rename by remember { mutableStateOf<WalletInfo?>(null) }
    var remove by remember { mutableStateOf<WalletInfo?>(null) }
    Text(L("Peněženky", "Wallets", "Wallets", "Billeteras", "Carteiras", "Portafogli", "Portfele", "Portefeuilles"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text(
        L(
            "Můžete mít víc peněženek – např. Kapesní na běžné placení a Chlaďák jen pro sledování úspor na Coldcardu. Každá má svá slova, adresy, poznámky i značky.",
            "You can have several wallets – e.g. Pocket for everyday spending and a Cold storage that only watches savings on your Coldcard. Each has its own words, addresses, notes and tags.",
            "Du kannst mehrere Wallets haben – z. B. Unterwegs für den Alltag und ein Cold Storage, das nur die Ersparnisse auf deiner Coldcard beobachtet. Jede hat eigene Wörter, Adressen, Notizen und Markierungen.",
            "Puedes tener varias billeteras, p. ej. Bolsillo para el gasto diario y un Almacenamiento en frío que solo vigila los ahorros de tu Coldcard. Cada una tiene sus propias palabras, direcciones, notas y etiquetas.",
            "Você pode ter várias carteiras, ex.: Bolso para os gastos do dia a dia e um Armazenamento a frio que só acompanha as economias na sua Coldcard. Cada uma tem as próprias palavras, endereços, notas e etiquetas.",
            "Puoi avere più portafogli – es. Tascabile per le spese di ogni giorno e una Cassaforte che osserva soltanto i risparmi sulla tua Coldcard. Ognuno ha le proprie parole, indirizzi, note ed etichette.",
            "Możesz mieć kilka portfeli – np. Kieszonkowy na codzienne wydatki i Skarbiec, który tylko obserwuje oszczędności na twoim Coldcardzie. Każdy ma własne słowa, adresy, notatki i oznaczenia.",
            "Vous pouvez avoir plusieurs portefeuilles – p. ex. Poche pour les dépenses courantes et un Coffre qui suit uniquement l'épargne sur votre Coldcard. Chacun a ses propres mots, adresses, notes et étiquettes."
        ),
        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(8.dp))
    vm.wallets.forEach { w ->
        val active = w.id == vm.activeId
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !active) { vm.switchWallet(w.id) }
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(walletIcon(w), null, tint = walletColor(w))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    vm.walletName(w) + if (active && vm.wallets.size > 1) L(" · zobrazená", " · shown", " · angezeigt", " · mostrada", " · exibida", " · mostrato", " · wyświetlany", " · affiché") else "",
                    fontWeight = FontWeight.SemiBold
                )
                if (vm.isBroken(w.id)) Text(
                    L("⚠ nejde otevřít", "⚠ can't be opened", "⚠ lässt sich nicht öffnen", "⚠ no se puede abrir", "⚠ não pode ser aberta", "⚠ non si può aprire", "⚠ nie da się otworzyć", "⚠ impossible à ouvrir"), fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error
                )
                else Text(
                    walletKindText(w) + (vm.balances[w.id]?.let { " · " + vm.amount(it) } ?: ""),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (vm.isBroken(w.id)) IconButton(onClick = { remove = w }) {
                Icon(Icons.Default.Delete, L("Odebrat", "Remove", "Entfernen", "Quitar", "Remover", "Rimuovi", "Usuń", "Retirer"), tint = MaterialTheme.colorScheme.error)
            }
            else IconButton(onClick = { rename = w }) { Icon(Icons.Default.Edit, L("Přejmenovat", "Rename", "Umbenennen", "Cambiar nombre", "Renomear", "Rinomina", "Zmień nazwę", "Renommer")) }
        }
    }
    GlassButton(onClick = { vm.startAddWallet() }, Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Icon(Icons.Default.Add, null)
        Spacer(Modifier.width(6.dp))
        Text(L("Přidat peněženku", "Add wallet", "Hinzufügen", "Añadir billetera", "Adicionar carteira", "Aggiungi portafoglio", "Dodaj portfel", "Ajouter un portefeuille"))
    }
    remove?.let { w ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text(L("Odebrat „${vm.walletName(w)}“?", "Remove „${vm.walletName(w)}“?", "„${vm.walletName(w)}“ entfernen?", "¿Quitar „${vm.walletName(w)}“?", "Remover „${vm.walletName(w)}“?", "Rimuovere «${vm.walletName(w)}»?", "Usunąć „${vm.walletName(w)}”?", "Retirer « ${vm.walletName(w)} » ?")) },
            text = {
                Text(
                    L(
                        "Peněženku nejde otevřít, a tak ji z telefonu odeberu. Peníze na ní zůstanou – obnovíte ji ze svých slov (u Chlaďáku novým načtením z Coldcardu).",
                        "The wallet can't be opened, so it will be removed from the phone. The funds stay – restore it from your words (for a Cold storage wallet, load it again from the Coldcard).",
                        "Die Wallet lässt sich nicht öffnen und wird daher vom Telefon entfernt. Das Guthaben bleibt – stelle sie aus deinen Wörtern wieder her (eine Cold-Storage-Wallet lädst du erneut von der Coldcard).",
                        "La billetera no se puede abrir, así que se quitará del teléfono. Los fondos se conservan: restáurala con tus palabras (si es una billetera de Almacenamiento en frío, cárgala de nuevo desde la Coldcard).",
                        "A carteira não pode ser aberta, então será removida do telefone. Os fundos continuam: restaure-a com as suas palavras (no caso de uma carteira de Armazenamento a frio, carregue-a de novo da Coldcard).",
                        "Il portafoglio non si può aprire, quindi verrà rimosso dal telefono. I fondi restano – ripristinalo dalle tue parole (per una Cassaforte caricala di nuovo dalla Coldcard).",
                        "Portfela nie da się otworzyć, więc zostanie usunięty z telefonu. Środki zostają – odtwórz go ze swoich słów (Skarbiec wczytaj ponownie z Coldcard).",
                        "Le portefeuille ne peut pas être ouvert, il sera donc retiré du téléphone. Les fonds restent – restaurez-le à partir de vos mots (pour un Coffre, rechargez-le depuis la Coldcard)."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    remove = null
                    act.auth(vm, L("Odebrat peněženku", "Remove wallet", "Wallet entfernen", "Quitar billetera", "Remover carteira", "Rimuovi portafoglio", "Usuń portfel", "Retirer le portefeuille"), strong = true) { vm.removeWallet(w.id) }
                }) { Text(L("Odebrat", "Remove", "Entfernen", "Quitar", "Remover", "Rimuovi", "Usuń", "Retirer")) }
            },
            dismissButton = { TextButton(onClick = { remove = null }) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler")) } }
        )
    }
    rename?.let { w ->
        var name by remember(w.id) { mutableStateOf(vm.walletName(w)) }
        var err by remember(w.id) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text(L("Název peněženky", "Wallet name", "Wallet-Name", "Nombre de la billetera", "Nome da carteira", "Nome del portafoglio", "Nazwa portfela", "Nom du portefeuille")) },
            text = { Column {
                OutlinedTextField(
                    name,
                    {
                        name = it.take(30)
                        err = null
                    },
                    singleLine = true, label = { Text(L("Název", "Name", "Name", "Nombre", "Nome", "Nome", "Nazwa", "Nom")) }
                )
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            } },
            confirmButton = { TextButton(onClick = {
                act.auth(vm, L("Přejmenovat peněženku", "Rename wallet", "Wallet umbenennen", "Cambiar nombre de la billetera", "Renomear carteira", "Rinomina portafoglio", "Zmień nazwę portfela", "Renommer le portefeuille"), strong = true) {
                    err = vm.renameWallet(w.id, name)
                    if (err == null) rename = null
                }
            }, enabled = name.isNotBlank()) { Text(L("Uložit", "Save", "Speichern", "Guardar", "Salvar", "Salva", "Zapisz", "Enregistrer")) } },
            dismissButton = { TextButton(onClick = { rename = null }) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler")) } }
        )
    }
}
