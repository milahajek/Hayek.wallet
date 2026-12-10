package io.github.milahajek.hayek

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity

// ---------------- Peněženka ----------------

@Composable
fun HomeScreen(vm: WalletViewModel, act: FragmentActivity) {
    val st = vm.state
    val view = androidx.compose.ui.platform.LocalView.current
    val txs = st?.txs.orEmpty()
    // Na hlavní stránce jen čekající platby a poslední potvrzená; celá historie je za zůstatkem.
    val recent = txs.filter { !it.confirmed } + txs.filter { it.confirmed }.take(2)
    Column(Modifier.fillMaxSize()) {
        // Obnovení stažením dolů (místo ikony v horním rohu, kam se na velkém telefonu špatně dosahuje).
        PullToRefreshBox(isRefreshing = vm.busy, onRefresh = { vm.sync() }, modifier = Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                item { Spacer(Modifier.height(12.dp)) }
                if (vm.serverUrl.isBlank()) item {
                    GlassCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(L("Nastavte svůj uzel", "Set up your node", "Richte deine Node ein"), fontWeight = FontWeight.Bold)
                            Text(
                                L(
                                    "Zadejte v Nastavení adresu svého Electrum serveru (Fulcrum, ElectRS). Kdo vlastní uzel nemá, může si tam vybrat veřejný server.",
                                    "Enter your Electrum server address (Fulcrum, ElectRS) in Settings. Without your own node you can choose a public server there.",
                                    "Gib in den Einstellungen die Adresse deines Electrum-Servers (Fulcrum, ElectRS) ein. Ohne eigene Node kannst du dort einen öffentlichen Server wählen."
                                ),
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            HayekButton(onClick = { vm.screen = Screen.Settings }, Modifier.fillMaxWidth()) {
                                Text(L("Otevřít Nastavení", "Open Settings", "Einstellungen öffnen"))
                            }
                        }
                    }
                }
                if (vm.wallets.size > 1) item {
                    WalletSwitcher(vm)
                    Spacer(Modifier.height(10.dp))
                }
                item {
                    // Zůstatek bez karty – na stejném tmavém pozadí jako zbytek obrazovky.
                    Box(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.padding(top = 12.dp).fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                // Klepnutí = všechny transakce, podržení = skrýt / zobrazit částky.
                                @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).combinedClickable(
                                    onClick = { vm.openHistory(null) },
                                    onLongClick = {
                                        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                        vm.toggleHideBalance()
                                    },
                                ), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(L("Zůstatek", "Balance", "Guthaben"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(vm.amount(st?.totalSat ?: 0), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (vm.hideBalance) L("skryto · podržením zobrazíte", "hidden · hold to show", "verborgen · zum Anzeigen halten")
                                        else formatBtc(st?.totalSat ?: 0),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        L("Všechny transakce ›", "All transactions ›", "Alle Transaktionen ›"),
                                        fontSize = 12.sp, color = HayekOrange
                                    )
                                }
                                val pending = st?.pendingSat ?: 0
                                if (pending > 0 && !vm.hideBalance) {
                                    Text(
                                        L(
                                            "z toho čeká na potvrzení: ${formatSat(pending)}",
                                            "of which unconfirmed: ${formatSat(pending)}",
                                            "davon unbestätigt: ${formatSat(pending)}"
                                        ),
                                        color = HayekOrange, fontSize = 13.sp
                                    )
                                }
                                TagBalances(vm)
                            }
                            IconButton(onClick = { vm.toggleHideBalance() }, Modifier.align(Alignment.TopEnd)) {
                                Icon(
                                    if (vm.hideBalance) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    if (vm.hideBalance) L("Zobrazit zůstatek", "Show balance", "Guthaben anzeigen")
                                    else L("Skrýt zůstatek", "Hide balance", "Guthaben verbergen"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                    }
                }
                if (!vm.watchOnly && vm.store.canaryProblem() != null) item {
                    GlassCard(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text(
                            L(
                                "⚠ Hlídání změny otisků prstů v tomhle telefonu nefunguje. Kdo zná PIN telefonu, může si přidat vlastní otisk a peněženka to nepozná. Nedávejte PIN nikomu a větší částky držte jinde.",
                                "⚠ Fingerprint-change detection doesn't work on this phone. Anyone who knows the phone's PIN can add their own fingerprint and the wallet won't notice. Don't share the PIN and keep larger amounts elsewhere.",
                                "⚠ Die Erkennung geänderter Fingerabdrücke funktioniert auf diesem Telefon nicht. Wer die PIN des Telefons kennt, kann seinen eigenen Fingerabdruck hinzufügen, ohne dass die Wallet es bemerkt. Gib die PIN nicht weiter und bewahre größere Beträge woanders auf."
                            ),
                            Modifier.padding(14.dp), fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                if (vm.chainProof.values.any { !it }) item {
                    GlassCard(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text(
                            L(
                                "⚠ Server ukazuje potvrzenou platbu v bloku, který neodpovídá skutečnému řetězu bitcoinových bloků. Zůstatku nevěřte a připojte se k jinému serveru (nejlépe vlastnímu uzlu).",
                                "⚠ The server shows a confirmed payment in a block that doesn't match the real chain of Bitcoin blocks. Don't trust the balance and connect to another server (ideally your own node).",
                                "⚠ Der Server zeigt eine bestätigte Zahlung in einem Block, der nicht zur echten Kette der Bitcoin-Blöcke passt. Vertraue dem Guthaben nicht und verbinde dich mit einem anderen Server (am besten deiner eigenen Node)."
                            ),
                            Modifier.padding(14.dp), fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                else if (
                    vm.proofDone &&
                        (vm.state?.txs.orEmpty()).any { it.confirmed && it.deltaSat > 0 && it.txid !in vm.chainProof }
                ) item {
                    GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        Text(
                            L(
                                "⚠ U některých příchozích plateb se nepodařilo ověřit potvrzení proti řetězu bloků. Dokud se neověří, berte je jako nepotvrzené. Zkuste obnovit (stáhnout dolů).",
                                "⚠ For some incoming payments the confirmation couldn't be verified against the block chain. Until verified, treat them as unconfirmed. Try refreshing (pull down).",
                                "⚠ Bei einigen eingehenden Zahlungen ließ sich die Bestätigung nicht gegen die Blockkette prüfen. Behandle sie bis zur Prüfung als unbestätigt. Versuche zu aktualisieren (nach unten ziehen)."
                            ),
                            Modifier.padding(14.dp), fontSize = 13.sp, color = HayekOrange
                        )
                    }
                }
                if (vm.watchOnly) item {
                    Text(
                        L(
                            "Jen sledování: telefon nemá soukromé klíče. Platby připraví a podepíšete je hardwarovou peněženkou (Coldcard přes NFC nebo kartu).",
                            "Watch-only: the phone holds no private keys. It prepares payments and you sign them with a hardware wallet (Coldcard via NFC or memory card).",
                            "Watch-only: Das Telefon hält keine privaten Schlüssel. Es bereitet Zahlungen vor, und du signierst sie mit einer Hardware-Wallet (Coldcard per NFC oder Speicherkarte)."
                        ),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                // Mince a Lightning vedle sebe – uvolní místo pro transakce.
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp).height(homeTileHeight()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CoinsTile(vm, Modifier.weight(1f).fillMaxHeight())
                        if (vm.lnConfig != null) {
                            @Suppress("UNUSED_VARIABLE") val bv = vm.lnBackupVersion
                            val b = vm.lnBalance
                            HomeTile(
                                icon = {
                                    Icon(
                                        Icons.Default.Bolt, null, tint = Color(0xFFF2B705),
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                title = "Lightning",
                                value = when {
                                    b != null -> vm.amount(b.canSendSat)
                                    vm.lnError != null -> L("nedostupný", "unreachable", "nicht erreichbar")
                                    else -> "…"
                                },
                                warning = vm.lnBackupNeeded,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            ) { vm.openLightning() }
                        }
                    }
                }
                item {
                    Text(
                        L("Poslední transakce", "Latest transactions", "Letzte Transaktionen"), fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                    )
                }
                if (txs.isEmpty()) item {
                    Text(
                        if (vm.busy) L("Načítám z vašeho uzlu…", "Loading from your node…", "Lade von deiner Node…")
                        else L("Zatím žádné transakce.", "No transactions yet.", "Noch keine Transaktionen."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(recent, key = { it.txid }) { tx -> TxRow(tx, vm) { vm.openTxDetail(tx) } }
                if (txs.size > recent.size) item {
                    TextButton(onClick = { vm.openHistory(null) }, Modifier.fillMaxWidth()) {
                        Text(L("Všechny transakce (${txs.size}) ›", "All transactions (${txs.size}) ›", "Alle Transaktionen (${txs.size}) ›"))
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
        // Hlavní akce dole v dosahu palce.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HayekButton(onClick = { vm.screen = Screen.Receive }, Modifier.weight(1f).height(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.CallReceived, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Přijmout", "Receive", "Empfangen"), fontSize = 16.sp)
            }
            HayekButton(onClick = { vm.openSend() }, Modifier.weight(1f).height(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.CallMade, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Odeslat", "Send", "Senden"), fontSize = 16.sp)
            }
        }
    }
    vm.txDetail?.let { TxDetailDialog(it, vm, act) }
    if (vm.offerLabelsImport) OfferLabelsImportDialog(vm)
}

@Composable
fun TxRow(tx: TxItem, vm: WalletViewModel, onClick: () -> Unit) {
    val incoming = tx.deltaSat >= 0
    val date = tx.time?.let { fmtDate(it * 1000, time = true) }
    vm.notesVersion   // čtení verze: po změně poznámky se řádek překreslí
    val note = vm.note(tx.txid)
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            Icon(
                if (incoming) Icons.AutoMirrored.Filled.CallReceived else Icons.AutoMirrored.Filled.CallMade, null,
                tint = if (incoming) Color(0xFF2E9E4F) else HayekOrange, modifier = Modifier.pendingPulse(!tx.confirmed)
            )
        },
        headlineContent = { Text(vm.amount(tx.deltaSat, sign = true), fontWeight = FontWeight.SemiBold) },
        supportingContent = {
            Column {
                if (note.isNotBlank()) Text(note, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                // Řádek nesmí tvrdit „Potvrzeno“, když blok neprošel vlastní kontrolou peněženky (kontrola 17, nález 2).
                val cs = vm.confirmState(tx)
                val when_ = date?.let { " · $it" } ?: ""
                Text(
                    when (cs) {
                        ConfirmState.CONFIRMED -> L("Potvrzeno$when_", "Confirmed$when_", "Bestätigt$when_")
                        ConfirmState.CHECKING -> L("Potvrzeno podle serveru · ověřuji blok…", "Confirmed per server · verifying block…", "Laut Server bestätigt · prüfe Block…")
                        ConfirmState.REJECTED -> L("⚠ Blok neodpovídá řetězu – nevěřte", "⚠ Block doesn't match the chain – don't trust", "⚠ Block passt nicht zur Kette – nicht vertrauen")
                        ConfirmState.SERVER_ONLY -> L("⚠ Potvrzení neověřeno – tvrdí ho jen server", "⚠ Confirmation unverified – only the server claims it", "⚠ Bestätigung ungeprüft – nur der Server behauptet sie")
                        ConfirmState.PENDING -> L("Čeká na potvrzení", "Waiting for confirmation", "Wartet auf Bestätigung") +
                            pendingSuffix(tx.canBump, vm.isBumped(tx.txid))
                    },
                    fontSize = 13.sp,
                    color = when (cs) {
                        ConfirmState.REJECTED -> MaterialTheme.colorScheme.error
                        ConfirmState.SERVER_ONLY -> HayekOrange
                        ConfirmState.CHECKING -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> Color.Unspecified
                    },
                    fontWeight = if (cs == ConfirmState.REJECTED) FontWeight.SemiBold else null
                )
                // U odchozí platby je v částce i poplatek – ať je vidět, kolik z ní spolkla síť.
                if (!incoming && tx.feeSat != null) Text(
                    // Při skrytých částkách se neukazuje ani poplatek (u převodu mezi vlastními adresami je to celý úbytek).
                    if (vm.hideBalance) L("Poplatek •••", "Fee •••", "Gebühr •••")
                    else L("Poplatek ${formatSat(tx.feeSat)}", "Fee ${formatSat(tx.feeSat)}", "Gebühr ${formatSat(tx.feeSat)}") +
                        (tx.feeRate?.let { " · $it sat/vB" } ?: ""),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (vm.txHasDust(tx.txid)) Box(Modifier.padding(top = 4.dp)) {
                    DustPill(vm.coins.any { it.txid == tx.txid && it.frozen })
                }
                else TxTagChip(vm, tx.txid, incoming)
            }
        },
        trailingContent = { Text(tx.txid.take(8) + "…", fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
    )
    HorizontalDivider()
}

@Composable
fun ReceiveScreen(vm: WalletViewModel, preview: Triple<Boolean, String, String>? = null) {
    val ctx = LocalContext.current
    val addr = vm.state?.address ?: ""
    var withAmount by remember(addr) { mutableStateOf(preview?.first ?: false) }
    var amount by remember(addr) { mutableStateOf(preview?.second ?: "") }
    var label by remember(addr) { mutableStateOf(preview?.third ?: "") }
    val sat = amount.toLongOrNull()?.takeIf { withAmount && it > 0 }
    val lbl = label.trim().takeIf { withAmount && it.isNotEmpty() }
    val uri = buildPaymentUri(addr, sat, lbl)
    val isRequest = sat != null || lbl != null
    val bmp = remember(uri) { if (addr.isNotEmpty()) qrBitmap(uri) else null }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(L("Přijmout bitcoiny", "Receive bitcoin", "Bitcoin empfangen"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Spacer(Modifier.height(16.dp))
        bmp?.let {
            Image(
                it.asImageBitmap(), L("QR kód adresy", "Address QR code", "QR-Code der Adresse"),
                Modifier.size(260.dp).background(Color.White).padding(8.dp)
            )
        }
        if (isRequest) {
            Spacer(Modifier.height(10.dp))
            Text(
                listOfNotNull(sat?.let { formatSat(it) }, lbl).joinToString(" · "),
                fontWeight = FontWeight.SemiBold, fontSize = 17.sp, textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(12.dp))
        androidx.compose.foundation.text.selection.SelectionContainer {
            Text(
                addr.chunked(4).joinToString(" "),
                fontFamily = FontFamily.Monospace, fontSize = 16.sp, textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable { withAmount = !withAmount },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(L("Požadovat částku", "Request an amount", "Betrag anfordern"), fontWeight = FontWeight.SemiBold)
                        Text(
                            L(
                                "QR kód bude obsahovat částku a popis – plátce je nemusí přepisovat.",
                                "The QR code will include the amount and description – the payer doesn't have to type them.",
                                "Der QR-Code enthält dann Betrag und Beschreibung – der Zahler muss sie nicht eintippen."
                            ),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = withAmount, onCheckedChange = { withAmount = it })
                }
                if (withAmount) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { wholeNumberInput(it)?.let { v -> amount = v } ?: run { vm.message = WHOLE_NUMBER_HINT } },
                        label = { Text(L("Částka v satoshi", "Amount in satoshi", "Betrag in Satoshi")) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = {
                            Text(
                                if (sat != null) formatBtc(sat)
                                else L("1 BTC = 100 000 000 sat", "1 BTC = 100,000,000 sat", "1 BTC = 100.000.000 sat")
                            )
                        }
                    )
                    OutlinedTextField(
                        value = label, onValueChange = { label = it.take(100) },
                        label = { Text(L("Popis (nepovinný)", "Description (optional)", "Beschreibung (optional)")) },
                        placeholder = { Text(L("např. Oběd s bráchou", "e.g. Lunch with my brother", "z. B. Mittagessen mit dem Bruder")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        supportingText = {
                            Text(
                                L(
                                    "Po přijetí se popis sám uloží jako poznámka k platbě.",
                                    "Once received, the description is saved as the payment's note automatically.",
                                    "Nach dem Empfang wird die Beschreibung automatisch als Notiz der Zahlung gespeichert."
                                )
                            )
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val shareText = if (isRequest) uri else addr
        HayekButton(onClick = {
            if (lbl != null) vm.rememberRequest(addr, lbl)
            copy(ctx, shareText)
            vm.message = if (isRequest) L("Žádost o platbu zkopírována.", "Payment request copied.", "Zahlungsanforderung kopiert.")
            else L("Adresa zkopírována.", "Address copied.", "Adresse kopiert.")
        }, Modifier.fillMaxWidth().height(52.dp)) {
            Icon(Icons.Default.ContentCopy, null)
            Spacer(Modifier.width(6.dp))
            Text(if (isRequest) L("Kopírovat žádost", "Copy request", "Anforderung kopieren") else L("Kopírovat adresu", "Copy address", "Adresse kopieren"))
        }
        GlassButton(onClick = {
            if (lbl != null) vm.rememberRequest(addr, lbl)
            ctx.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText),
                    if (isRequest) L("Sdílet žádost o platbu", "Share payment request", "Zahlungsanforderung teilen")
                    else L("Sdílet adresu", "Share address", "Adresse teilen")
                )
            )
        }, Modifier.fillMaxWidth()) { Text(L("Sdílet", "Share", "Teilen")) }
        if (lbl != null) LaunchedEffect(lbl, addr) {
            kotlinx.coroutines.delay(800)
            vm.rememberRequest(addr, lbl)
        }
        TextButton(onClick = { vm.newAddress() }, enabled = !vm.busy) {
            Text(L("Vygenerovat novou adresu", "Generate a new address", "Neue Adresse erzeugen"))
        }
        Text(
            L(
                "Pro každou platbu je lepší nová adresa (soukromí). Staré adresy ale fungují dál.",
                "A new address for each payment is better (privacy). Old addresses still work.",
                "Eine neue Adresse für jede Zahlung ist besser (Privatsphäre). Alte Adressen funktionieren weiterhin."
            ),
            fontSize = 13.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ReceiveTagPicker(vm, addr)
    }
}

@Composable
fun SendScreen(vm: WalletViewModel, act: FragmentActivity) {
    val ctx = LocalContext.current
    // Rozepsaná platba odložená při odskoku do výběru mincí (viz níže) – po návratu se pole vyplní znovu.
    val draft = remember { vm.sendDraft.also { vm.sendDraft = null } }
    var to by remember { mutableStateOf(vm.sendPrefill.also { vm.sendPrefill = "" }.ifBlank { draft?.to.orEmpty() }) }
    var amount by remember { mutableStateOf(draft?.amount.orEmpty()) }
    var all by remember { mutableStateOf(draft?.all ?: false) }
    var scanning by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf(draft?.note) }
    var pickContact by remember { mutableStateOf(false) }
    val p = vm.prepared
    if (pickContact) ContactsDialog(
        vm,
        onDismiss = { pickContact = false },
        onPick = { c ->
            to = c.address
            note = null
            vm.prepared = null
            pickContact = false
        }
    )
    if (scanning) QrScanDialog(
        L("Načíst adresu příjemce", "Scan recipient address", "Empfängeradresse scannen"),
        onDismiss = { scanning = false },
        onResult = { raw ->
        scanning = false
        val req = parsePaymentQr(raw)
        if (req == null) {
            if (LndClient.looksLikeInvoice(raw) && vm.lnConfig != null) vm.openLnPay(raw)
            else vm.message = if (
                raw.trim().lowercase().let {
                    it.startsWith("lightning:") || it.startsWith("lnbc") || it.startsWith("lnurl")
                }
            )
                L(
                    "Tohle je Lightning platba. Připojte v ⚙ Nastavení svůj Lightning uzel (LND) a pak ji zaplatíte přes ⚡ Lightning.",
                    "This is a Lightning payment. Connect your Lightning node (LND) in ⚙ Settings and then pay it via ⚡ Lightning.",
                    "Das ist eine Lightning-Zahlung. Verbinde deine Lightning-Node (LND) unter ⚙ Einstellungen und bezahle sie dann über ⚡ Lightning."
                )
            else L(
                "QR kód neobsahuje bitcoinovou adresu:\n\n${raw.take(200)}",
                "The QR code doesn't contain a bitcoin address:\n\n${raw.take(200)}",
                "Der QR-Code enthält keine Bitcoin-Adresse:\n\n${raw.take(200)}"
            )
        } else {
            to = req.address
            req.amountSat?.let {
                amount = it.toString()
                all = false
            }
            note = listOfNotNull(
                req.label?.let { L("Popis: $it", "Description: $it", "Beschreibung: $it") },
                req.amountSat?.let {
                    L(
                        "Částka převzata z QR kódu – zkontrolujte ji.",
                        "Amount taken from the QR code – please check it.",
                        "Betrag aus dem QR-Code übernommen – bitte prüfe ihn."
                    )
                }
            ).joinToString("\n").ifEmpty { null }
            vm.prepared = null
        }
    })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Odeslat", "Send", "Senden"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Text(
            L(
                "K dispozici: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Available: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Verfügbar: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}"
            ) +
                if (vm.coins.any { it.frozen }) L(" (bez zmrazených)", " (excluding frozen)", " (ohne eingefrorene)") else "",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = to,
            onValueChange = { typed ->
                vm.prepared = null
                // Platební žádost vložená přímo do pole (podržení prstu → Vložit) se zpracuje stejně jako tlačítkem
                // „Vložit“ nebo QR kódem: buď celá, nebo vůbec – nikdy potichu jen adresa (kontrola 18, N-2).
                // Vložení = cokoli jiného než jeden napsaný nebo smazaný znak (i vložení přes označený text).
                // Při psaní znak po znaku by hláška vyskakovala u každého písmene.
                val pasted = !isSingleKeystroke(to, typed)
                if (pasted && looksLikePaymentRequest(typed)) {
                    val req = parsePaymentQr(typed)
                    if (req == null) vm.message = L(
                        "Vložená platební žádost se nedá bezpečně přečíst (neplatná adresa, nejasná částka nebo neznámý povinný údaj). Nic se nevložilo. Požádejte příjemce o novou žádost nebo o samotnou adresu.",
                        "The pasted payment request can't be read safely (invalid address, unclear amount or an unknown required field). Nothing was pasted. Ask the recipient for a new request or just the address.",
                        "Die eingefügte Zahlungsanforderung lässt sich nicht sicher lesen (ungültige Adresse, unklarer Betrag oder ein unbekanntes Pflichtfeld). Es wurde nichts eingefügt. Bitte den Empfänger um eine neue Anforderung oder nur um die Adresse."
                    ) else {
                        to = req.address
                        req.amountSat?.let { amount = it.toString(); all = false }
                        note = req.amountSat?.let {
                            L("Částka převzata z platební žádosti – zkontrolujte ji.", "Amount taken from the payment request – please check it.", "Betrag aus der Zahlungsanforderung übernommen – bitte prüfe ihn.")
                        }
                    }
                } else {
                    to = typed.filterNot { c -> c.isWhitespace() }.substringBefore("?")
                        .let { if (it.startsWith("bitcoin:", ignoreCase = true)) it.substring(8) else it }
                    note = null
                }
            },
            label = { Text(L("Adresa příjemce", "Recipient address", "Empfängeradresse")) }, placeholder = { Text("bc1… / 1… / 3…") },
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                Row {
                    IconButton(onClick = { pickContact = true }) {
                        Icon(Icons.Default.Person, L("Adresář", "Address book", "Adressbuch"))
                    }
                    IconButton(onClick = { scanning = true }) {
                        Icon(Icons.Default.QrCodeScanner, L("Načíst QR kód", "Scan QR code", "QR-Code scannen"))
                    }
                    IconButton(onClick = {
                        paste(ctx)?.let { raw ->
                            val req = parsePaymentQr(raw)
                            vm.prepared = null
                            // Odmítnutá platební žádost (dvě částky, neznámý povinný údaj…) se nesmí „zachránit“
                            // tím, že se z ní vezme jen adresa – stejně jako u QR kódu (kontrola 17, nález 5).
                            val bare = if (req == null) bareAddressFromPaste(raw) else null
                            if (req == null && bare == null) {
                                vm.message = L(
                                    "Ve schránce je platební žádost, kterou peněženka neumí bezpečně přečíst (neplatná adresa, nejasná částka nebo neznámý povinný údaj). Nic se nevložilo. Požádejte příjemce o novou žádost nebo o samotnou adresu.",
                                    "The clipboard holds a payment request the wallet can't read safely (invalid address, unclear amount or an unknown required field). Nothing was pasted. Ask the recipient for a new request or just the address.",
                                    "Die Zwischenablage enthält eine Zahlungsanforderung, die die Wallet nicht sicher lesen kann (ungültige Adresse, unklarer Betrag oder ein unbekanntes Pflichtfeld). Es wurde nichts eingefügt. Bitte den Empfänger um eine neue Anforderung oder nur um die Adresse."
                                )
                                return@let
                            }
                            to = req?.address ?: bare!!
                            req?.amountSat?.let {
                                amount = it.toString()
                                all = false
                            }
                            note = L(
                                "Vloženo ze schránky – porovnejte začátek i konec adresy s tím, co vám příjemce poslal.",
                                "Pasted from the clipboard – compare the start and end of the address with what the recipient sent you.",
                                "Aus der Zwischenablage eingefügt – vergleiche Anfang und Ende der Adresse mit dem, was dir der Empfänger geschickt hat."
                            )
                        }
                    }) { Icon(Icons.Default.ContentPaste, L("Vložit", "Paste", "Einfügen")) }
                }
            },
            supportingText = note?.let { n -> { Text(n) } }
        )
        ContactHint(vm, to)
        OwnWalletHint(vm, to)
        if (to.isEmpty()) OwnWalletChips(vm) { a ->
            to = a
            note = null
            vm.prepared = null
        }
        Spacer(Modifier.height(8.dp))
        // "Send all": the field shows what will leave the wallet instead of staying blank (or keeping an old number).
        val allTotal = if (all) vm.sendAllTotal()?.takeIf { it > 0 } else null
        OutlinedTextField(
            value = if (all) allTotal?.toString().orEmpty() else amount,
            onValueChange = {
                vm.prepared = null
                // Desetinný oddělovač nebo znaménko se nesmí potichu zahodit („0.0015“ → 15, „1 234,00“ → 123 400).
                wholeNumberInput(it)?.let { v -> amount = v } ?: run { vm.message = WHOLE_NUMBER_HINT }
            },
            label = { Text(L("Částka v satoshi", "Amount in satoshi", "Betrag in Satoshi")) }, enabled = !all,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = {
                Text(
                    if (all) (allTotal?.let { formatBtc(it) + " · " } ?: "") + L(
                        "Odejde vše. Poplatek se odečte z této částky – přesnou částku pro příjemce uvidíte v dalším kroku.",
                        "Everything will be sent. The fee is taken from this amount – you will see the exact amount for the recipient in the next step.",
                        "Alles wird gesendet. Die Gebühr wird von diesem Betrag abgezogen – den genauen Betrag für den Empfänger siehst du im nächsten Schritt."
                    )
                    else if (amount.isNotEmpty()) formatBtc(amount.toLongOrNull() ?: 0)
                    else L("1 BTC = 100 000 000 sat", "1 BTC = 100,000,000 sat", "1 BTC = 100.000.000 sat")
                )
            }
        )
        Row(
            Modifier.clickable {
                all = !all
                if (all) amount = ""
                vm.prepared = null
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = all,
                onCheckedChange = {
                    all = it
                    if (it) amount = ""
                    vm.prepared = null
                }
            )
            Text(L("Poslat vše", "Send all", "Alles senden"))
        }
        val sel = vm.coins.filter { it.id in vm.selected }
        GlassCard(Modifier.fillMaxWidth().clickable {
            // Výběr mincí je jiná obrazovka; adresa a částka by se po návratu ztratily, proto se odloží.
            vm.sendDraft = SendDraft(to, amount, all, note)
            vm.openCoins(Screen.Send)
        }) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Toll, null, tint = HayekOrange)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        L("Mince k utracení (coin control)", "Coins to spend (coin control)", "Coins zum Ausgeben (Coin Control)"),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (sel.isEmpty()) L(
                            "Automaticky (zmrazené se nepoužijí)",
                            "Automatic (frozen coins are not used)",
                            "Automatisch (eingefrorene Coins werden nicht verwendet)"
                        )
                        else L(
                            "Ručně: ${sel.size} ${if (sel.size == 1) "mince" else "mincí"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manual: ${sel.size} ${if (sel.size == 1) "coin" else "coins"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manuell: ${sel.size} ${if (sel.size == 1) "Coin" else "Coins"} · ${formatSat(sel.sumOf { it.valueSat })}"
                        ),
                        fontSize = 13.sp
                    )
                }
                Text(L("Vybrat", "Choose", "Wählen"), color = HayekOrange)
            }
        }
        PayFromPicker(vm)
        Spacer(Modifier.height(8.dp))
        FeePicker(
            estimates = vm.feeEstimates, choice = vm.feeChoice, rate = vm.feeRate,
            onChoice = { vm.chooseFee(it) },
            onCustomRate = {
                vm.feeRate = it
                vm.prepared = null
            },
            onRejected = { vm.message = FEE_RATE_HINT },
            loading = vm.feeEstimates == null && vm.connected != false
        )
        Spacer(Modifier.height(16.dp))
        if (p == null) {
            val ready = to.isNotBlank() && (all || amount.isNotBlank())
            HayekButton(onClick = { vm.prepare(to, amount, all) },
                enabled = ready && !vm.busy && !(vm.requireCoinControl && vm.selected.isEmpty()),
                modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(L("Zkontrolovat platbu", "Review payment", "Zahlung prüfen")) }
            Text(
                if (vm.requireCoinControl && vm.selected.isEmpty())
                    L("Máte zapnutý ruční výběr mincí – nejdřív v Mincích vyberte, ze kterých platit.", "Manual coin choice is on – first pick in Coins which coins to pay from.", "Die manuelle Coin-Auswahl ist an – wähle zuerst unter Coins, mit welchen Coins du bezahlen willst.")
                else if (!ready) L("Nejdřív zadejte adresu a částku.", "Enter the address and amount first.", "Gib zuerst Adresse und Betrag ein.")
                else L(
                    "Zatím se nic neodešle – v dalším kroku platbu zkontrolujete a podepíšete.",
                    "Nothing is sent yet – in the next step you check and sign the payment.",
                    "Noch wird nichts gesendet – im nächsten Schritt prüfst und signierst du die Zahlung."
                ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            )
        } else {
            @Suppress("UNUSED_VARIABLE") val tv = vm.tagsVersion
            val inputTags = remember(p, vm.tagsVersion) { vm.inputTags(p) }
            var mixAck by remember(p) { mutableStateOf(false) }
            // Vysoký poplatek (může ho nadiktovat i server odhadem) – nestačí červený text, musí se odkliknout.
            val highFee = p.highFee
            var feeAck by remember(p) { mutableStateOf(false) }
            GlassCard(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        L("Zkontrolujte platbu – nejde vrátit!", "Check the payment – it can't be reversed!", "Prüfe die Zahlung – sie lässt sich nicht rückgängig machen!"),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L("Komu:", "To:", "An:") + (vm.contactFor(p.to)?.let { " 👤 ${it.name}" } ?: ""),
                        fontWeight = if (vm.contactFor(p.to) != null) FontWeight.SemiBold else null
                    )
                    if (vm.contactFor(p.to)?.isNew() == true) Text(
                        L(
                            "⚠ Kontakt byl přidán v posledních 7 dnech. Zkontrolujte adresu.",
                            "⚠ This contact was added in the last 7 days. Check the address.",
                            "⚠ Dieser Kontakt wurde in den letzten 7 Tagen hinzugefügt. Prüfe die Adresse."
                        ),
                        color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                    )
                    Text(p.to.chunked(4).joinToString(" "), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(L("Částka: ${formatSat(p.amountSat)}", "Amount: ${formatSat(p.amountSat)}", "Betrag: ${formatSat(p.amountSat)}"))
                    Text(
                        L(
                            "Poplatek: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Fee: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Gebühr: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)"
                        )
                    )
                    Text(L("Použité mince: ${p.inputs}", "Coins used: ${p.inputs}", "Verwendete Coins: ${p.inputs}"))
                    MixWarning(inputTags, mixAck) { mixAck = it }
                    Text(
                        L(
                            "Celkem: ${formatSat(p.amountSat + p.feeSat)}",
                            "Total: ${formatSat(p.amountSat + p.feeSat)}",
                            "Gesamt: ${formatSat(p.amountSat + p.feeSat)}"
                        ),
                        fontWeight = FontWeight.Bold
                    )
                    if (p.feeSat > p.amountSat / 10) Text(
                        L("⚠ Poplatek je přes 10 % částky.", "⚠ The fee is over 10 % of the amount.", "⚠ Die Gebühr beträgt mehr als 10 % des Betrags."),
                        color = MaterialTheme.colorScheme.error
                    )
                    else if (p.feeSat > 100_000) Text(
                        L(
                            "⚠ Poplatek je nezvykle vysoký (${formatSat(p.feeSat)}). Zkontrolujte ho.",
                            "⚠ The fee is unusually high (${formatSat(p.feeSat)}). Please check it.",
                            "⚠ Die Gebühr ist ungewöhnlich hoch (${formatSat(p.feeSat)}). Bitte prüfe sie."
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                    else if (p.feeRate > 100) Text(
                        L(
                            "⚠ Sazba ${p.feeRate} sat/vB je nezvykle vysoká. Běžně stačí jednotky až desítky.",
                            "⚠ A rate of ${p.feeRate} sat/vB is unusually high. Usually single digits to tens are enough.",
                            "⚠ Ein Satz von ${p.feeRate} sat/vB ist ungewöhnlich hoch. Meist reichen einstellige bis zweistellige Werte."
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                    if (highFee) Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { feeAck = !feeAck }
                    ) {
                        Checkbox(feeAck, { feeAck = it })
                        Text(L("Rozumím, poplatek je vysoký", "I understand the fee is high", "Ich verstehe, dass die Gebühr hoch ist"), fontSize = 14.sp)
                    }
                    if (p.untrustedInputs > 0) Text(
                        L(
                            "⚠ Platíte i z nepotvrzené příchozí platby. Když ji odesílatel zruší, zmizí i tahle platba.",
                            "⚠ You're also paying from an unconfirmed incoming payment. If the sender cancels it, this payment disappears too.",
                            "⚠ Du bezahlst auch aus einer unbestätigten eingehenden Zahlung. Zieht der Absender sie zurück, verschwindet auch diese Zahlung."
                        ),
                        color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            var coldcard by remember { mutableStateOf(false) }
            if (coldcard) ColdcardSignDialog(vm) { coldcard = false }
            if (vm.watchOnly) {
                if (!vm.hasKeyOrigin) Text(
                    L(
                        "⚠ Sledovací peněženka byla načtena bez otisku hardwarové peněženky (jen zpub). Coldcard takovou transakci nemusí přijmout – načtěte raději deskriptor z Coldcardu.",
                        "⚠ This watch-only wallet was imported without the hardware wallet fingerprint (zpub only). The Coldcard may reject the transaction – import the descriptor from the Coldcard instead.",
                        "⚠ Diese Watch-only-Wallet wurde ohne den Fingerabdruck der Hardware-Wallet importiert (nur zpub). Die Coldcard lehnt die Transaktion womöglich ab – importiere stattdessen den Deskriptor von der Coldcard."
                    ),
                    color = MaterialTheme.colorScheme.error, fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                HayekButton(
                    onClick = { coldcard = true },
                    enabled = !vm.busy && (!mixesNoKyc(inputTags) || mixAck) && (!highFee || feeAck),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Icon(Icons.Default.Contactless, null)
                    Spacer(Modifier.width(6.dp))
                    Text(L("Podepsat Coldcardem", "Sign with Coldcard", "Mit Coldcard signieren"))
                }
            } else HayekButton(
                onClick = {
                    act.withSeed(
                        vm, L("Potvrdit platbu ${formatSat(p.amountSat)}", "Confirm payment ${formatSat(p.amountSat)}", "Zahlung ${formatSat(p.amountSat)} bestätigen")
                    ) {
                        vm.broadcast(it)
                    }
                },
                enabled = !vm.busy && (!mixesNoKyc(inputTags) || mixAck) && (!highFee || feeAck),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Default.Fingerprint, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Podepsat a odeslat", "Sign and send", "Signieren und senden"))
            }
            TextButton(onClick = { vm.prepared = null }, Modifier.fillMaxWidth()) { Text(L("Zrušit", "Cancel", "Abbrechen")) }
        }
    }
}

@Composable
fun SeedScreen(vm: WalletViewModel, act: FragmentActivity) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Obnovovací fráze", "Recovery phrase", "Wiederherstellungswörter"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Text(
            L(
                "Nikomu ji neukazujte. Nikdo (ani podpora) ji po vás nikdy nepotřebuje.",
                "Don't show it to anyone. Nobody (not even support) will ever need it from you.",
                "Zeige sie niemandem. Niemand (auch kein Support) wird sie je von dir brauchen."
            )
        )
        Spacer(Modifier.height(12.dp))
        if (vm.revealSeed) {
            SeedGrid(vm.seedWords ?: "")
            vm.seedPassphrase?.let { p ->
                var showP by remember { mutableStateOf(false) }
                Spacer(Modifier.height(12.dp))
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Key, null, tint = HayekOrange)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(L("Heslo navíc (passphrase)", "Passphrase", "Passphrase"), fontWeight = FontWeight.SemiBold)
                            Text(
                                if (showP) "„$p“" else "•".repeat(minOf(p.length, 16)),
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        IconButton(onClick = { showP = !showP }) {
                            Icon(if (showP) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                        }
                    }
                }
            }
            vm.walletFingerprint?.let { fp ->
                Spacer(Modifier.height(8.dp))
                Text(
                    L("Otisk peněženky: $fp", "Wallet fingerprint: $fp", "Wallet-Fingerabdruck: $fp") +
                        if (vm.seedPassphrase != null) L(
                            " – při obnově se slovy a heslem musí vyjít stejný.",
                            " – restoring with the words and passphrase must give the same one.",
                            " – die Wiederherstellung mit Wörtern und Passphrase muss denselben ergeben."
                        ) else "",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        else HayekButton(
            onClick = { act.withSeed(vm, L("Zobrazit obnovovací frázi", "Show recovery phrase", "Wiederherstellungswörter anzeigen")) { vm.showSeed(it) } },
            Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Fingerprint, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Zobrazit slova", "Show words", "Wörter anzeigen"))
        }
    }
}

@Composable
fun CoinsScreen(vm: WalletViewModel) {
    val ctx = LocalContext.current
    val sel = vm.coins.filter { it.id in vm.selected }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(L("Mince (UTXO)", "Coins (UTXO)", "Coins (UTXO)"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                (if (false) ""
                else L(
                    "Zaškrtněte mince, které se mají v příští platbě utratit. ❄ zmrazí minci – nikdy se nepoužije, dokud ji nerozmrazíte.",
                    "Tick the coins to spend in the next payment. ❄ freezes a coin – it's never used until you unfreeze it.",
                    "Hake die Coins an, die in der nächsten Zahlung ausgegeben werden sollen. ❄ friert einen Coin ein – er wird nie verwendet, bis du ihn auftaust."
                )) +
                    L(
                        " Štítkem označíte původ mince (Bez KYC / KYC), aby se omylem nesmíchaly.",
                        " The tag marks a coin's origin (No KYC / KYC) so they don't get mixed by accident.",
                        " Die Markierung zeigt die Herkunft eines Coins (No-KYC / KYC), damit sie nicht versehentlich vermischt werden."
                    ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (vm.coins.isEmpty()) Text(L("Žádné mince.", "No coins.", "Keine Coins."), Modifier.padding(16.dp))
        @Suppress("UNUSED_VARIABLE") val tv = vm.tagsVersion
        val spendRate = vm.spendRate()
        LazyColumn(Modifier.weight(1f)) {
            item(key = "spend-cost") { SpendCostCard(vm) }
            items(vm.coins, key = { it.id }) { c ->
                val tag = vm.coinTag(c)
                ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(enabled = !c.frozen) { vm.toggleSelect(c.id) },
                    leadingContent = {
                        Checkbox(
                            checked = c.id in vm.selected, enabled = !c.frozen,
                            onCheckedChange = { vm.toggleSelect(c.id) }
                        )
                    },
                    headlineContent = {
                        Text(
                            formatSat(c.valueSat), fontWeight = FontWeight.SemiBold,
                            color = if (c.frozen) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    supportingContent = {
                        Column {
                            Text(
                                c.address.take(14) + "…" + c.address.takeLast(6),
                                fontFamily = FontFamily.Monospace, fontSize = 12.sp
                            )
                            Text(
                                (when (vm.coinConfirmState(c)) {
                                    ConfirmState.REJECTED -> L("⚠ Blok ${c.height} neodpovídá řetězu", "⚠ Block ${c.height} doesn't match the chain", "⚠ Block ${c.height} passt nicht zur Kette")
                                    ConfirmState.SERVER_ONLY -> L("⚠ V bloku ${c.height} – tvrdí jen server", "⚠ In block ${c.height} – only the server claims it", "⚠ In Block ${c.height} – nur der Server behauptet es")
                                    ConfirmState.CHECKING -> L("V bloku ${c.height} · ověřuji…", "In block ${c.height} · verifying…", "In Block ${c.height} · prüfe…")
                                    ConfirmState.CONFIRMED -> L("Potvrzeno v bloku ${c.height}", "Confirmed in block ${c.height}", "Bestätigt in Block ${c.height}")
                                    ConfirmState.PENDING -> L("Čeká na potvrzení", "Waiting for confirmation", "Wartet auf Bestätigung")
                                }) +
                                    (if (c.change) L(" · drobné", " · change", " · Wechselgeld") else "") +
                                    if (c.frozen) L(" · ZMRAZENO", " · FROZEN", " · EINGEFROREN") else "",
                                fontSize = 12.sp,
                                color = if (c.frozen) Color(0xFF3B8ED6) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!c.frozen) CoinSpendCost(c.valueSat, spendRate)
                            if (tag != null || vm.isDust(c)) Row(Modifier.padding(top = 4.dp)) {
                                tag?.let {
                                    TagPill(it.key)
                                    Spacer(Modifier.width(6.dp))
                                }
                                if (vm.isDust(c)) DustPill(c.frozen)
                            }
                        }
                    },
                    trailingContent = {
                        Row {
                            TagMenu(tag) { vm.setCoinTag(listOf(c.id), it) }
                            IconButton(onClick = { openTx(ctx, vm, vm.txLink(c.txid, c.vout)) }) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, "Detail", Modifier.size(20.dp))
                            }
                            IconButton(onClick = { vm.setFrozen(c, !c.frozen) }, enabled = !vm.busy) {
                                Icon(
                                    Icons.Default.AcUnit,
                                    if (c.frozen) L("Rozmrazit", "Unfreeze", "Auftauen") else L("Zmrazit", "Freeze", "Einfrieren"),
                                    tint = if (c.frozen) Color(0xFF3B8ED6) else MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                )
                HorizontalDivider()
            }
        }
        GlassCard(Modifier.padding(10.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    if (sel.isEmpty()) L(
                        "Nic nevybráno – platba vybere mince automaticky.",
                        "Nothing selected – the payment picks coins automatically.",
                        "Nichts ausgewählt – die Zahlung wählt die Coins automatisch."
                    )
                    else L(
                        "Vybráno ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Selected ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Ausgewählt ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}"
                    ),
                    fontWeight = FontWeight.SemiBold
                )
                if (sel.isNotEmpty()) {
                    val selTags = sel.map { vm.coinTag(it) }
                    if (mixesNoKyc(selTags)) Text(
                        L(
                            "⚠ Výběr míchá mince Bez KYC s ostatními.",
                            "⚠ The selection mixes No-KYC coins with others.",
                            "⚠ Die Auswahl mischt No-KYC-Coins mit anderen."
                        ),
                        color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                    )
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(L("Označit vybrané:", "Tag selected:", "Auswahl markieren:"), fontSize = 13.sp)
                        Spacer(Modifier.width(8.dp))
                        TagPill(CoinTag.NOKYC.key, selected = selTags.all { it == CoinTag.NOKYC }) {
                            vm.setCoinTag(sel.map { it.id }, CoinTag.NOKYC)
                        }
                        Spacer(Modifier.width(6.dp))
                        TagPill(CoinTag.KYC.key, selected = selTags.all { it == CoinTag.KYC }) {
                            vm.setCoinTag(sel.map { it.id }, CoinTag.KYC)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassButton(
                        onClick = {
                            vm.selected = emptySet()
                            vm.prepared = null
                        },
                        enabled = sel.isNotEmpty(), modifier = Modifier.weight(1f)
                    ) { Text(L("Zrušit výběr", "Clear selection", "Auswahl aufheben")) }
                    HayekButton(
                        onClick = {
                            vm.prepared = null
                            vm.screen = Screen.Send
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(L("K platbě", "To payment", "Zur Zahlung")) }
                }
            }
        }
    }
}

@Composable
fun ExportScreen(vm: WalletViewModel) {
    val ctx = LocalContext.current
    val desc = vm.publicDescriptor ?: ""
    val bmp = remember(desc) { if (desc.isNotEmpty()) qrBitmap(desc, 800) else null }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(L("Veřejný klíč pro sledování", "Public key for watching", "Öffentlicher Schlüssel zum Beobachten"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Spacer(Modifier.height(6.dp))
        Text(
            L(
                "Tento deskriptor vložte do jiné aplikace (Sparrow, tato aplikace v režimu sledování…) a uvidíte tam zůstatek bez možnosti utrácet. ",
                "Paste this descriptor into another app (Sparrow, this app in watch mode…) to see the balance there without being able to spend. ",
                "Füge diesen Deskriptor in eine andere App ein (Sparrow, diese App im Beobachtungsmodus…), um dort das Guthaben zu sehen, ohne es ausgeben zu können. "
            ) +
                L(
                    "Bitcoiny s ním nikdo neukradne, ale kdo ho má, vidí všechny vaše adresy a transakce – sdílejte ho jen se svými zařízeními.",
                    "Nobody can steal bitcoin with it, but whoever has it sees all your addresses and transactions – share it only with your own devices.",
                    "Niemand kann damit Bitcoin stehlen, aber wer ihn hat, sieht alle deine Adressen und Transaktionen – teile ihn nur mit deinen eigenen Geräten."
                ),
            fontSize = 13.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        bmp?.let {
            Image(
                it.asImageBitmap(), L("QR deskriptoru", "Descriptor QR", "Deskriptor-QR"),
                Modifier.size(280.dp).background(Color.White).padding(8.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        androidx.compose.foundation.text.selection.SelectionContainer {
            Text(desc, fontFamily = FontFamily.Monospace, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(12.dp))
        HayekButton(
            onClick = {
                copy(ctx, desc, sensitive = true)
                vm.message = L(
                    "Deskriptor zkopírován (ze schránky se za minutu smaže).",
                    "Descriptor copied (it will be cleared from the clipboard in a minute).",
                    "Deskriptor kopiert (er wird in einer Minute aus der Zwischenablage gelöscht)."
                )
            },
            Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Default.ContentCopy, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Kopírovat", "Copy", "Kopieren"))
        }
    }
}

/** Celá historie transakcí s filtrem podle značky (KYC / bez KYC / neoznačené). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(vm: WalletViewModel, act: FragmentActivity, filter: String?) {
    @Suppress("UNUSED_VARIABLE") val v = vm.tagsVersion
    val all = vm.state?.txs.orEmpty()
    val groups = remember(all, v) { all.map { vm.txGroup(it) }.toSet() }
    val shown = remember(all, filter, v) { all.filter { vm.txMatches(it, filter) } }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        Text(L("Transakce", "Transactions", "Transaktionen"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = filter == null, onClick = { vm.openHistory(null) }, label = { Text(L("Vše", "All", "Alle")) })
            listOf(CoinTag.NOKYC.key, CoinTag.KYC.key, CoinTag.NONE)
                .filter { k -> k == filter || k in groups || (k != CoinTag.NONE && TX_MIXED in groups) }
                .forEach { k -> TagPill(k, selected = filter == k) { vm.openHistory(if (filter == k) null else k) } }
        }
        Text(
            when (shown.size) {
                1 -> L("1 transakce", "1 transaction", "1 Transaktion")
                in 2..4 -> L("${shown.size} transakce", "${shown.size} transactions", "${shown.size} Transaktionen")
                else -> L("${shown.size} transakcí", "${shown.size} transactions", "${shown.size} Transaktionen")
            } +
                if (filter != null && !vm.hideBalance) {
                    val sum = shown.sumOf { it.deltaSat }
                    L(" · celkem ${vm.amount(sum, sign = true)}", " · total ${vm.amount(sum, sign = true)}", " · gesamt ${vm.amount(sum, sign = true)}")
                } else "",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
        )
        if (filter != null && TX_MIXED in groups && filter != CoinTag.NONE)
            Text(
                L(
                    "Platby, které použily mince s různými značkami, jsou v obou skupinách.",
                    "Payments that used coins with different tags appear in both groups.",
                    "Zahlungen, die Coins mit unterschiedlichen Markierungen verwendet haben, erscheinen in beiden Gruppen."
                ),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        if (shown.isEmpty()) Text(
            L("Žádné transakce.", "No transactions.", "Keine Transaktionen."), color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.txid }) { tx -> TxRow(tx, vm) { vm.openTxDetail(tx) } }
        }
    }
    vm.txDetail?.let { TxDetailDialog(it, vm, act) }
}

/**
 * Výška všech čtyř dlaždic na hlavní stránce (Bez KYC, KYC, Mince, Lightning).
 * Roste s velikostí písma v systému, jinak by se při větším písmu text uřízl.
 */
@Composable
fun homeTileHeight() = 84.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 2f) + 6.dp

/** Neutrální barva vystouplých dlaždic Mince a Lightning. */
private val TileTint = Color(0xFF9AA0AA)

/** Malá dlaždice na hlavní stránce (Lightning) – stejný vystouplý styl jako Bez KYC / KYC. */
@Composable
private fun HomeTile(
    icon: @Composable () -> Unit,
    title: String,
    value: String,
    modifier: Modifier,
    warning: Boolean = false,
    onClick: () -> Unit
) {
    RaisedTile(TileTint, onClick, modifier, horizontalAlignment = Alignment.Start, glow = 0.5f) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon()
            Spacer(Modifier.width(6.dp))
            Text("$title ›", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (warning) {
                Spacer(Modifier.width(4.dp))
                Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(HayekOrange))
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            value, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

/**
 * Dlaždice Mince: tečka za každou minci v barvě značky (zmrazené modře, nepotvrzené průhledně)
 * a cena utracení všech mincí při běžném poplatku.
 */
@Composable
private fun CoinsTile(vm: WalletViewModel, modifier: Modifier) {
    @Suppress("UNUSED_VARIABLE") val tv = vm.tagsVersion
    val coins = vm.coins.sortedByDescending { it.valueSat }
    val active = coins.filter { !it.frozen }
    val rate = vm.feeEstimates?.normal ?: vm.netStats?.normalFee
    val maxDots = 11
    RaisedTile(TileTint, { vm.openCoins(Screen.Home) }, modifier, horizontalAlignment = Alignment.Start, glow = 0.5f) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Toll, null, tint = HayekOrange, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    L("Mince · ${coins.size} ›", "Coins · ${coins.size} ›", "Coins · ${coins.size} ›"),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            if (coins.isEmpty()) Text(L("žádné", "none", "keine"), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            else Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                coins.take(maxDots).forEach { c ->
                    val color = if (c.frozen) Color(0xFF3B8ED6) else vm.coinTag(c)?.color ?: CoinTag.UNTAGGED_COLOR
                    Box(
                        Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(color.copy(alpha = if (c.confirmed) 1f else 0.45f))
                    )
                }
                if (coins.size > maxDots) Text(
                    "+${coins.size - maxDots}", fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            if (active.isNotEmpty() && rate != null) {
                val cost = SpendCost.cost(rate) * active.size
                val dust = active.count { SpendCost.level(it.valueSat, rate) == SpendCost.Level.DUST }
                Text(
                    if (dust > 0) L("$dust se nevyplatí utratit", "$dust not worth spending", "$dust nicht lohnend auszugeben")
                    else L(
                        "utratit ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "to spend ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "Ausgeben ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}"
                    ),
                    fontSize = 11.sp, maxLines = 1,
                    color = if (dust > 0) SpendCost.Level.DUST.color else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
