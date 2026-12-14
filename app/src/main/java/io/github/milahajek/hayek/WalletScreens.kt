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
                            Text(L("Nastavte svůj uzel", "Set up your node", "Richte deine Node ein", "Configura tu nodo", "Configure o seu nó"), fontWeight = FontWeight.Bold)
                            Text(
                                L(
                                    "Zadejte v Nastavení adresu svého Electrum serveru (Fulcrum, ElectRS). Kdo vlastní uzel nemá, může si tam vybrat veřejný server.",
                                    "Enter your Electrum server address (Fulcrum, ElectRS) in Settings. Without your own node you can choose a public server there.",
                                    "Gib in den Einstellungen die Adresse deines Electrum-Servers (Fulcrum, ElectRS) ein. Ohne eigene Node kannst du dort einen öffentlichen Server wählen.",
                                    "Introduce la dirección de tu servidor Electrum (Fulcrum, ElectRS) en Ajustes. Si no tienes nodo propio, allí puedes elegir un servidor público.",
                                    "Digite o endereço do seu servidor Electrum (Fulcrum, ElectRS) em Configurações. Sem um nó próprio, você pode escolher um servidor público lá."
                                ),
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            HayekButton(onClick = { vm.screen = Screen.Settings }, Modifier.fillMaxWidth()) {
                                Text(L("Otevřít Nastavení", "Open Settings", "Einstellungen öffnen", "Abrir Ajustes", "Abrir Configurações"))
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
                                    Text(L("Zůstatek", "Balance", "Guthaben", "Saldo", "Saldo"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(vm.amount(st?.totalSat ?: 0), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (vm.hideBalance) L("skryto · podržením zobrazíte", "hidden · hold to show", "verborgen · zum Anzeigen halten", "oculto · mantén pulsado para ver", "oculto · segure para mostrar")
                                        else formatBtc(st?.totalSat ?: 0),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        L("Všechny transakce ›", "All transactions ›", "Alle Transaktionen ›", "Todas las transacciones ›", "Todas as transações ›"),
                                        fontSize = 12.sp, color = HayekOrange
                                    )
                                }
                                val pending = st?.pendingSat ?: 0
                                if (pending > 0 && !vm.hideBalance) {
                                    Text(
                                        L(
                                            "z toho čeká na potvrzení: ${formatSat(pending)}",
                                            "of which unconfirmed: ${formatSat(pending)}",
                                            "davon unbestätigt: ${formatSat(pending)}",
                                            "de ello sin confirmar: ${formatSat(pending)}",
                                            "dos quais não confirmados: ${formatSat(pending)}"
                                        ),
                                        color = HayekOrange, fontSize = 13.sp
                                    )
                                }
                                TagBalances(vm)
                            }
                            IconButton(onClick = { vm.toggleHideBalance() }, Modifier.align(Alignment.TopEnd)) {
                                Icon(
                                    if (vm.hideBalance) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    if (vm.hideBalance) L("Zobrazit zůstatek", "Show balance", "Guthaben anzeigen", "Mostrar saldo", "Mostrar saldo")
                                    else L("Skrýt zůstatek", "Hide balance", "Guthaben verbergen", "Ocultar saldo", "Ocultar saldo"),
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
                                "⚠ Die Erkennung geänderter Fingerabdrücke funktioniert auf diesem Telefon nicht. Wer die PIN des Telefons kennt, kann seinen eigenen Fingerabdruck hinzufügen, ohne dass die Wallet es bemerkt. Gib die PIN nicht weiter und bewahre größere Beträge woanders auf.",
                                "⚠ La detección de cambios de huella no funciona en este teléfono. Cualquiera que conozca el PIN del teléfono puede añadir su propia huella y la billetera no lo notará. No compartas el PIN y guarda las cantidades grandes en otro sitio.",
                                "⚠ A detecção de mudança de impressão digital não funciona neste telefone. Qualquer pessoa que saiba o PIN do telefone pode adicionar a própria impressão digital e a carteira não vai perceber. Não compartilhe o PIN e guarde valores maiores em outro lugar."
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
                                "⚠ Der Server zeigt eine bestätigte Zahlung in einem Block, der nicht zur echten Kette der Bitcoin-Blöcke passt. Vertraue dem Guthaben nicht und verbinde dich mit einem anderen Server (am besten deiner eigenen Node).",
                                "⚠ El servidor muestra un pago confirmado en un bloque que no coincide con la cadena real de bloques de Bitcoin. No te fíes del saldo y conéctate a otro servidor (lo ideal es tu propio nodo).",
                                "⚠ O servidor mostra um pagamento confirmado em um bloco que não confere com a cadeia real de blocos do Bitcoin. Não confie no saldo e conecte-se a outro servidor (de preferência o seu próprio nó)."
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
                                "⚠ Bei einigen eingehenden Zahlungen ließ sich die Bestätigung nicht gegen die Blockkette prüfen. Behandle sie bis zur Prüfung als unbestätigt. Versuche zu aktualisieren (nach unten ziehen).",
                                "⚠ La confirmación de algunos pagos entrantes no se pudo verificar con la cadena de bloques. Hasta que se verifiquen, trátalos como no confirmados. Prueba a actualizar (desliza hacia abajo).",
                                "⚠ Não foi possível verificar com a cadeia de blocos a confirmação de alguns pagamentos recebidos. Até serem verificados, trate-os como não confirmados. Tente atualizar (deslize para baixo)."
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
                            "Watch-only: Das Telefon hält keine privaten Schlüssel. Es bereitet Zahlungen vor, und du signierst sie mit einer Hardware-Wallet (Coldcard per NFC oder Speicherkarte).",
                            "Solo lectura: el teléfono no guarda claves privadas. Prepara los pagos y tú los firmas con una billetera de hardware (Coldcard por NFC o tarjeta de memoria).",
                            "Somente leitura: o telefone não guarda chaves privadas. Ele prepara os pagamentos e você os assina com uma carteira de hardware (Coldcard por NFC ou cartão de memória)."
                        ),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                vm.watchFirstAddress?.let { first ->
                    if (!vm.watchAddrConfirmed) item { WatchCheckCard(vm, first) }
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
                                    vm.lnError != null -> L("nedostupný", "unreachable", "nicht erreichbar", "inaccesible", "inacessível")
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
                        L("Poslední transakce", "Latest transactions", "Letzte Transaktionen", "Últimas transacciones", "Últimas transações"), fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                    )
                }
                if (txs.isEmpty()) item {
                    Text(
                        if (vm.busy) L("Načítám z vašeho uzlu…", "Loading from your node…", "Lade von deiner Node…", "Cargando desde tu nodo…", "Carregando do seu nó…")
                        else L("Zatím žádné transakce.", "No transactions yet.", "Noch keine Transaktionen.", "Aún no hay transacciones.", "Ainda não há transações."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(recent, key = { it.txid }) { tx -> TxRow(tx, vm) { vm.openTxDetail(tx) } }
                if (txs.size > recent.size) item {
                    TextButton(onClick = { vm.openHistory(null) }, Modifier.fillMaxWidth()) {
                        Text(L("Všechny transakce (${txs.size}) ›", "All transactions (${txs.size}) ›", "Alle Transaktionen (${txs.size}) ›", "Todas las transacciones (${txs.size}) ›", "Todas as transações (${txs.size}) ›"))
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
                Text(L("Přijmout", "Receive", "Empfangen", "Recibir", "Receber"), fontSize = 16.sp)
            }
            HayekButton(onClick = { vm.openSend() }, Modifier.weight(1f).height(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.CallMade, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Odeslat", "Send", "Senden", "Enviar", "Enviar"), fontSize = 16.sp)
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
                        ConfirmState.CONFIRMED -> L("Potvrzeno$when_", "Confirmed$when_", "Bestätigt$when_", "Confirmada$when_", "Confirmada$when_")
                        ConfirmState.CHECKING -> L("Potvrzeno podle serveru · ověřuji blok…", "Confirmed per server · verifying block…", "Laut Server bestätigt · prüfe Block…", "Confirmada según el servidor · verificando el bloque…", "Confirmada segundo o servidor · verificando o bloco…")
                        ConfirmState.REJECTED -> L("⚠ Blok neodpovídá řetězu – nevěřte", "⚠ Block doesn't match the chain – don't trust", "⚠ Block passt nicht zur Kette – nicht vertrauen", "⚠ El bloque no coincide con la cadena: no te fíes", "⚠ O bloco não confere com a cadeia: não confie")
                        ConfirmState.SERVER_ONLY -> L("⚠ Potvrzení neověřeno – tvrdí ho jen server", "⚠ Confirmation unverified – only the server claims it", "⚠ Bestätigung ungeprüft – nur der Server behauptet sie", "⚠ Confirmación sin verificar: solo la afirma el servidor", "⚠ Confirmação não verificada: só o servidor a afirma")
                        ConfirmState.PENDING -> L("Čeká na potvrzení", "Waiting for confirmation", "Wartet auf Bestätigung", "Esperando confirmación", "Aguardando confirmação") +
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
                    if (vm.hideBalance) L("Poplatek •••", "Fee •••", "Gebühr •••", "Comisión •••", "Taxa •••")
                    else L("Poplatek ${formatSat(tx.feeSat)}", "Fee ${formatSat(tx.feeSat)}", "Gebühr ${formatSat(tx.feeSat)}", "Comisión ${formatSat(tx.feeSat)}", "Taxa ${formatSat(tx.feeSat)}") +
                        // Nedělitelná mezera: číslo sazby se při zalomení nesmí odtrhnout od jednotky.
                        (tx.feeRate?.let { " · $it\u00A0sat/vB" } ?: ""),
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
        Text(L("Přijmout bitcoiny", "Receive bitcoin", "Bitcoin empfangen", "Recibir bitcoin", "Receber bitcoin"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        if (vm.watchOnly && !vm.watchAddrConfirmed) {
            Spacer(Modifier.height(10.dp))
            Text(
                L(
                    "⚠ Tahle sledovací peněženka ještě není porovnaná s Coldcardem. Než sem pošlete peníze, porovnejte první adresu na hlavní obrazovce.",
                    "⚠ This watch-only wallet hasn't been checked against the Coldcard yet. Before sending money here, compare the first address on the home screen.",
                    "⚠ Diese Watch-only-Wallet wurde noch nicht mit der Coldcard abgeglichen. Bevor du Geld hierher sendest, vergleiche die erste Adresse auf dem Startbildschirm.",
                    "⚠ Esta billetera de solo lectura aún no se ha comparado con la Coldcard. Antes de enviar dinero aquí, compara la primera dirección en la pantalla principal.",
                    "⚠ Esta carteira somente leitura ainda não foi comparada com a Coldcard. Antes de enviar dinheiro para cá, compare o primeiro endereço na tela inicial."
                ),
                fontSize = 13.sp, color = HayekOrange, textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(16.dp))
        bmp?.let {
            Image(
                it.asImageBitmap(), L("QR kód adresy", "Address QR code", "QR-Code der Adresse", "Código QR de la dirección", "Código QR do endereço"),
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
                        Text(L("Požadovat částku", "Request an amount", "Betrag anfordern", "Solicitar un importe", "Solicitar um valor"), fontWeight = FontWeight.SemiBold)
                        Text(
                            L(
                                "QR kód bude obsahovat částku a popis – plátce je nemusí přepisovat.",
                                "The QR code will include the amount and description – the payer doesn't have to type them.",
                                "Der QR-Code enthält dann Betrag und Beschreibung – der Zahler muss sie nicht eintippen.",
                                "El código QR incluirá el importe y la descripción: quien paga no tiene que escribirlos.",
                                "O código QR vai incluir o valor e a descrição: quem paga não precisa digitá-los."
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
                        label = { Text(L("Částka v satoshi", "Amount in satoshi", "Betrag in Satoshi", "Importe en satoshis", "Valor em satoshis")) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = {
                            Text(
                                if (sat != null) formatBtc(sat)
                                else L("1 BTC = 100 000 000 sat", "1 BTC = 100,000,000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat")
                            )
                        }
                    )
                    OutlinedTextField(
                        value = label, onValueChange = { label = it.take(100) },
                        label = { Text(L("Popis (nepovinný)", "Description (optional)", "Beschreibung (optional)", "Descripción (opcional)", "Descrição (opcional)")) },
                        placeholder = { Text(L("např. Oběd s bráchou", "e.g. Lunch with my brother", "z. B. Mittagessen mit dem Bruder", "p. ej. Comida con mi hermano", "ex.: Almoço com meu irmão")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        supportingText = {
                            Text(
                                L(
                                    "Po přijetí se popis sám uloží jako poznámka k platbě.",
                                    "Once received, the description is saved as the payment's note automatically.",
                                    "Nach dem Empfang wird die Beschreibung automatisch als Notiz der Zahlung gespeichert.",
                                    "Una vez recibido el pago, la descripción se guarda automáticamente como su nota.",
                                    "Depois de recebido, a descrição é salva automaticamente como nota do pagamento."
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
            vm.message = if (isRequest) L("Žádost o platbu zkopírována.", "Payment request copied.", "Zahlungsanforderung kopiert.", "Solicitud de pago copiada.", "Solicitação de pagamento copiada.")
            else L("Adresa zkopírována.", "Address copied.", "Adresse kopiert.", "Dirección copiada.", "Endereço copiado.")
        }, Modifier.fillMaxWidth().height(52.dp)) {
            Icon(Icons.Default.ContentCopy, null)
            Spacer(Modifier.width(6.dp))
            Text(if (isRequest) L("Kopírovat žádost", "Copy request", "Anforderung kopieren", "Copiar solicitud", "Copiar solicitação") else L("Kopírovat adresu", "Copy address", "Adresse kopieren", "Copiar dirección", "Copiar endereço"))
        }
        GlassButton(onClick = {
            if (lbl != null) vm.rememberRequest(addr, lbl)
            ctx.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText),
                    if (isRequest) L("Sdílet žádost o platbu", "Share payment request", "Zahlungsanforderung teilen", "Compartir solicitud de pago", "Compartilhar solicitação de pagamento")
                    else L("Sdílet adresu", "Share address", "Adresse teilen", "Compartir dirección", "Compartilhar endereço")
                )
            )
        }, Modifier.fillMaxWidth()) { Text(L("Sdílet", "Share", "Teilen", "Compartir", "Compartilhar")) }
        if (lbl != null) LaunchedEffect(lbl, addr) {
            kotlinx.coroutines.delay(800)
            vm.rememberRequest(addr, lbl)
        }
        TextButton(onClick = { vm.newAddress() }, enabled = !vm.busy) {
            Text(L("Vygenerovat novou adresu", "Generate a new address", "Neue Adresse erzeugen", "Generar una dirección nueva", "Gerar um novo endereço"))
        }
        Text(
            L(
                "Pro každou platbu je lepší nová adresa (soukromí). Staré adresy ale fungují dál.",
                "A new address for each payment is better (privacy). Old addresses still work.",
                "Eine neue Adresse für jede Zahlung ist besser (Privatsphäre). Alte Adressen funktionieren weiterhin.",
                "Es mejor una dirección nueva para cada pago (privacidad). Las direcciones antiguas siguen funcionando.",
                "Um endereço novo para cada pagamento é melhor (privacidade). Os endereços antigos continuam funcionando."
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
        L("Načíst adresu příjemce", "Scan recipient address", "Empfängeradresse scannen", "Escanear dirección del destinatario", "Escanear endereço do destinatário"),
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
                    "Das ist eine Lightning-Zahlung. Verbinde deine Lightning-Node (LND) unter ⚙ Einstellungen und bezahle sie dann über ⚡ Lightning.",
                    "Este es un pago Lightning. Conecta tu nodo Lightning (LND) en ⚙ Ajustes y después págalo desde ⚡ Lightning.",
                    "Este é um pagamento Lightning. Conecte o seu nó Lightning (LND) em ⚙ Configurações e depois pague por ⚡ Lightning."
                )
            else L(
                "QR kód neobsahuje bitcoinovou adresu:\n\n${raw.take(200)}",
                "The QR code doesn't contain a bitcoin address:\n\n${raw.take(200)}",
                "Der QR-Code enthält keine Bitcoin-Adresse:\n\n${raw.take(200)}",
                "El código QR no contiene una dirección de bitcoin:\n\n${raw.take(200)}",
                "O código QR não contém um endereço de bitcoin:\n\n${raw.take(200)}"
            )
        } else {
            to = req.address
            req.amountSat?.let {
                amount = it.toString()
                all = false
            }
            note = listOfNotNull(
                req.label?.let { L("Popis: $it", "Description: $it", "Beschreibung: $it", "Descripción: $it", "Descrição: $it") },
                req.amountSat?.let {
                    L(
                        "Částka převzata z QR kódu – zkontrolujte ji.",
                        "Amount taken from the QR code – please check it.",
                        "Betrag aus dem QR-Code übernommen – bitte prüfe ihn.",
                        "Importe tomado del código QR: revísalo.",
                        "Valor obtido do código QR: confira, por favor."
                    )
                }
            ).joinToString("\n").ifEmpty { null }
            vm.prepared = null
        }
    })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Odeslat", "Send", "Senden", "Enviar", "Enviar"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Text(
            L(
                "K dispozici: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Available: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Verfügbar: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Disponible: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Disponível: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}"
            ) +
                if (vm.coins.any { it.frozen }) L(" (bez zmrazených)", " (excluding frozen)", " (ohne eingefrorene)", " (sin las congeladas)", " (sem as congeladas)") else "",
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
                        "Die eingefügte Zahlungsanforderung lässt sich nicht sicher lesen (ungültige Adresse, unklarer Betrag oder ein unbekanntes Pflichtfeld). Es wurde nichts eingefügt. Bitte den Empfänger um eine neue Anforderung oder nur um die Adresse.",
                        "La solicitud de pago pegada no se puede leer de forma segura (dirección no válida, importe poco claro o un campo obligatorio desconocido). No se ha pegado nada. Pide al destinatario una solicitud nueva o solo la dirección.",
                        "A solicitação de pagamento colada não pode ser lida com segurança (endereço inválido, valor pouco claro ou um campo obrigatório desconhecido). Nada foi colado. Peça ao destinatário uma nova solicitação ou apenas o endereço."
                    ) else {
                        to = req.address
                        req.amountSat?.let { amount = it.toString(); all = false }
                        note = req.amountSat?.let {
                            L("Částka převzata z platební žádosti – zkontrolujte ji.", "Amount taken from the payment request – please check it.", "Betrag aus der Zahlungsanforderung übernommen – bitte prüfe ihn.", "Importe tomado de la solicitud de pago: revísalo.", "Valor obtido da solicitação de pagamento: confira, por favor.")
                        }
                    }
                } else {
                    to = typed.filterNot { c -> c.isWhitespace() }.substringBefore("?")
                        .let { if (it.startsWith("bitcoin:", ignoreCase = true)) it.substring(8) else it }
                    note = null
                }
            },
            label = { Text(L("Adresa příjemce", "Recipient address", "Empfängeradresse", "Dirección del destinatario", "Endereço do destinatário")) }, placeholder = { Text("bc1… / 1… / 3…") },
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                Row {
                    IconButton(onClick = { pickContact = true }) {
                        Icon(Icons.Default.Person, L("Adresář", "Address book", "Adressbuch", "Libreta de direcciones", "Agenda de endereços"))
                    }
                    IconButton(onClick = { scanning = true }) {
                        Icon(Icons.Default.QrCodeScanner, L("Načíst QR kód", "Scan QR code", "QR-Code scannen", "Escanear código QR", "Escanear código QR"))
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
                                    "Die Zwischenablage enthält eine Zahlungsanforderung, die die Wallet nicht sicher lesen kann (ungültige Adresse, unklarer Betrag oder ein unbekanntes Pflichtfeld). Es wurde nichts eingefügt. Bitte den Empfänger um eine neue Anforderung oder nur um die Adresse.",
                                    "El portapapeles contiene una solicitud de pago que la billetera no puede leer de forma segura (dirección no válida, importe poco claro o un campo obligatorio desconocido). No se ha pegado nada. Pide al destinatario una solicitud nueva o solo la dirección.",
                                    "A área de transferência contém uma solicitação de pagamento que a carteira não consegue ler com segurança (endereço inválido, valor pouco claro ou um campo obrigatório desconhecido). Nada foi colado. Peça ao destinatário uma nova solicitação ou apenas o endereço."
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
                                "Aus der Zwischenablage eingefügt – vergleiche Anfang und Ende der Adresse mit dem, was dir der Empfänger geschickt hat.",
                                "Pegado desde el portapapeles: compara el principio y el final de la dirección con lo que te envió el destinatario.",
                                "Colado da área de transferência: compare o início e o fim do endereço com o que o destinatário enviou a você."
                            )
                        }
                    }) { Icon(Icons.Default.ContentPaste, L("Vložit", "Paste", "Einfügen", "Pegar", "Colar")) }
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
            label = { Text(L("Částka v satoshi", "Amount in satoshi", "Betrag in Satoshi", "Importe en satoshis", "Valor em satoshis")) }, enabled = !all,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = {
                Text(
                    if (all) (allTotal?.let { formatBtc(it) + " · " } ?: "") + L(
                        "Odejde vše. Poplatek se odečte z této částky – přesnou částku pro příjemce uvidíte v dalším kroku.",
                        "Everything will be sent. The fee is taken from this amount – you will see the exact amount for the recipient in the next step.",
                        "Alles wird gesendet. Die Gebühr wird von diesem Betrag abgezogen – den genauen Betrag für den Empfänger siehst du im nächsten Schritt.",
                        "Se enviará todo. La comisión se descuenta de este importe; verás el importe exacto para el destinatario en el siguiente paso.",
                        "Tudo será enviado. A taxa sai deste valor; você verá o valor exato para o destinatário na próxima etapa."
                    )
                    else if (amount.isNotEmpty()) formatBtc(amount.toLongOrNull() ?: 0)
                    else L("1 BTC = 100 000 000 sat", "1 BTC = 100,000,000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat")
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
            Text(L("Poslat vše", "Send all", "Alles senden", "Enviar todo", "Enviar tudo"))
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
                        L("Mince k utracení (coin control)", "Coins to spend (coin control)", "Coins zum Ausgeben (Coin Control)", "Monedas a gastar (coin control)", "Moedas a gastar (coin control)"),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (sel.isEmpty()) L(
                            "Automaticky (zmrazené se nepoužijí)",
                            "Automatic (frozen coins are not used)",
                            "Automatisch (eingefrorene Coins werden nicht verwendet)",
                            "Automático (las monedas congeladas no se usan)",
                            "Automático (moedas congeladas não são usadas)"
                        )
                        else L(
                            "Ručně: ${sel.size} ${if (sel.size == 1) "mince" else "mincí"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manual: ${sel.size} ${if (sel.size == 1) "coin" else "coins"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manuell: ${sel.size} ${if (sel.size == 1) "Coin" else "Coins"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manual: ${sel.size} ${if (sel.size == 1) "moneda" else "monedas"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manual: ${sel.size} ${if (sel.size == 1) "moeda" else "moedas"} · ${formatSat(sel.sumOf { it.valueSat })}"
                        ),
                        fontSize = 13.sp
                    )
                }
                Text(L("Vybrat", "Choose", "Wählen", "Elegir", "Escolher"), color = HayekOrange)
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
                modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(L("Zkontrolovat platbu", "Review payment", "Zahlung prüfen", "Revisar pago", "Revisar pagamento")) }
            Text(
                if (vm.requireCoinControl && vm.selected.isEmpty())
                    L("Máte zapnutý ruční výběr mincí – nejdřív v Mincích vyberte, ze kterých platit.", "Manual coin choice is on – first pick in Coins which coins to pay from.", "Die manuelle Coin-Auswahl ist an – wähle zuerst unter Coins, mit welchen Coins du bezahlen willst.", "La elección manual de monedas está activada: primero elige en Monedas con qué monedas pagar.", "A escolha manual de moedas está ativada: primeiro escolha em Moedas com quais moedas pagar.")
                else if (!ready) L("Nejdřív zadejte adresu a částku.", "Enter the address and amount first.", "Gib zuerst Adresse und Betrag ein.", "Introduce primero la dirección y el importe.", "Digite primeiro o endereço e o valor.")
                else L(
                    "Zatím se nic neodešle – v dalším kroku platbu zkontrolujete a podepíšete.",
                    "Nothing is sent yet – in the next step you check and sign the payment.",
                    "Noch wird nichts gesendet – im nächsten Schritt prüfst und signierst du die Zahlung.",
                    "Todavía no se envía nada: en el siguiente paso revisas y firmas el pago.",
                    "Nada é enviado ainda: na próxima etapa você confere e assina o pagamento."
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
                        L("Zkontrolujte platbu – nejde vrátit!", "Check the payment – it can't be reversed!", "Prüfe die Zahlung – sie lässt sich nicht rückgängig machen!", "Revisa el pago: ¡no se puede revertir!", "Confira o pagamento: ele não pode ser revertido!"),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L("Komu:", "To:", "An:", "Para:", "Para:") + (vm.contactFor(p.to)?.let { " 👤 ${it.name}" } ?: ""),
                        fontWeight = if (vm.contactFor(p.to) != null) FontWeight.SemiBold else null
                    )
                    if (vm.contactFor(p.to)?.isNew() == true) Text(
                        L(
                            "⚠ Kontakt byl přidán v posledních 7 dnech. Zkontrolujte adresu.",
                            "⚠ This contact was added in the last 7 days. Check the address.",
                            "⚠ Dieser Kontakt wurde in den letzten 7 Tagen hinzugefügt. Prüfe die Adresse.",
                            "⚠ Este contacto se añadió en los últimos 7 días. Revisa la dirección.",
                            "⚠ Este contato foi adicionado nos últimos 7 dias. Confira o endereço."
                        ),
                        color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                    )
                    Text(p.to.chunked(4).joinToString(" "), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(L("Částka: ${formatSat(p.amountSat)}", "Amount: ${formatSat(p.amountSat)}", "Betrag: ${formatSat(p.amountSat)}", "Importe: ${formatSat(p.amountSat)}", "Valor: ${formatSat(p.amountSat)}"))
                    Text(
                        L(
                            "Poplatek: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Fee: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Gebühr: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Comisión: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Taxa: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)"
                        )
                    )
                    Text(L("Použité mince: ${p.inputs}", "Coins used: ${p.inputs}", "Verwendete Coins: ${p.inputs}", "Monedas usadas: ${p.inputs}", "Moedas usadas: ${p.inputs}"))
                    MixWarning(inputTags, mixAck) { mixAck = it }
                    Text(
                        L(
                            "Celkem: ${formatSat(p.amountSat + p.feeSat)}",
                            "Total: ${formatSat(p.amountSat + p.feeSat)}",
                            "Gesamt: ${formatSat(p.amountSat + p.feeSat)}",
                            "Total: ${formatSat(p.amountSat + p.feeSat)}",
                            "Total: ${formatSat(p.amountSat + p.feeSat)}"
                        ),
                        fontWeight = FontWeight.Bold
                    )
                    if (p.feeSat > p.amountSat / 10) Text(
                        L("⚠ Poplatek je přes 10 % částky.", "⚠ The fee is over 10 % of the amount.", "⚠ Die Gebühr beträgt mehr als 10 % des Betrags.", "⚠ La comisión supera el 10 % del importe.", "⚠ A taxa passa de 10 % do valor."),
                        color = MaterialTheme.colorScheme.error
                    )
                    else if (p.feeSat > 100_000) Text(
                        L(
                            "⚠ Poplatek je nezvykle vysoký (${formatSat(p.feeSat)}). Zkontrolujte ho.",
                            "⚠ The fee is unusually high (${formatSat(p.feeSat)}). Please check it.",
                            "⚠ Die Gebühr ist ungewöhnlich hoch (${formatSat(p.feeSat)}). Bitte prüfe sie.",
                            "⚠ La comisión es inusualmente alta (${formatSat(p.feeSat)}). Revísala.",
                            "⚠ A taxa está alta demais (${formatSat(p.feeSat)}). Confira, por favor."
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                    else if (p.feeRate > 100) Text(
                        L(
                            "⚠ Sazba ${p.feeRate} sat/vB je nezvykle vysoká. Běžně stačí jednotky až desítky.",
                            "⚠ A rate of ${p.feeRate} sat/vB is unusually high. Usually single digits to tens are enough.",
                            "⚠ Ein Satz von ${p.feeRate} sat/vB ist ungewöhnlich hoch. Meist reichen einstellige bis zweistellige Werte.",
                            "⚠ Una tarifa de ${p.feeRate} sat/vB es inusualmente alta. Normalmente bastan unidades o decenas.",
                            "⚠ Uma taxa de ${p.feeRate} sat/vB é alta demais. Normalmente bastam unidades ou dezenas."
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                    if (highFee) Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { feeAck = !feeAck }
                    ) {
                        Checkbox(feeAck, { feeAck = it })
                        Text(L("Rozumím, poplatek je vysoký", "I understand the fee is high", "Ich verstehe, dass die Gebühr hoch ist", "Entiendo que la comisión es alta", "Entendo que a taxa é alta"), fontSize = 14.sp)
                    }
                    if (p.untrustedInputs > 0) Text(
                        L(
                            "⚠ Platíte i z nepotvrzené příchozí platby. Když ji odesílatel zruší, zmizí i tahle platba.",
                            "⚠ You're also paying from an unconfirmed incoming payment. If the sender cancels it, this payment disappears too.",
                            "⚠ Du bezahlst auch aus einer unbestätigten eingehenden Zahlung. Zieht der Absender sie zurück, verschwindet auch diese Zahlung.",
                            "⚠ También estás pagando con un pago entrante sin confirmar. Si el remitente lo cancela, este pago también desaparece.",
                            "⚠ Você também está pagando com um pagamento recebido ainda não confirmado. Se o remetente o cancelar, este pagamento também desaparece."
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
                        "⚠ Diese Watch-only-Wallet wurde ohne den Fingerabdruck der Hardware-Wallet importiert (nur zpub). Die Coldcard lehnt die Transaktion womöglich ab – importiere stattdessen den Deskriptor von der Coldcard.",
                        "⚠ Esta billetera de solo lectura se importó sin la huella de la billetera de hardware (solo zpub). La Coldcard puede rechazar la transacción: importa mejor el descriptor desde la Coldcard.",
                        "⚠ Esta carteira somente leitura foi importada sem a impressão digital da carteira de hardware (apenas zpub). A Coldcard pode rejeitar a transação: importe o descritor da Coldcard em vez disso."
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
                    Text(L("Podepsat Coldcardem", "Sign with Coldcard", "Mit Coldcard signieren", "Firmar con Coldcard", "Assinar com Coldcard"))
                }
            } else HayekButton(
                onClick = {
                    act.withSeed(
                        vm, L("Potvrdit platbu ${formatSat(p.amountSat)}", "Confirm payment ${formatSat(p.amountSat)}", "Zahlung ${formatSat(p.amountSat)} bestätigen", "Confirmar pago de ${formatSat(p.amountSat)}", "Confirmar pagamento de ${formatSat(p.amountSat)}")
                    ) {
                        vm.broadcast(it)
                    }
                },
                enabled = !vm.busy && (!mixesNoKyc(inputTags) || mixAck) && (!highFee || feeAck),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Default.Fingerprint, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Podepsat a odeslat", "Sign and send", "Signieren und senden", "Firmar y enviar", "Assinar e enviar"))
            }
            TextButton(onClick = { vm.prepared = null }, Modifier.fillMaxWidth()) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar")) }
        }
    }
}

@Composable
fun SeedScreen(vm: WalletViewModel, act: FragmentActivity) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Obnovovací fráze", "Recovery phrase", "Wiederherstellungswörter", "Frase de recuperación", "Frase de recuperação"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Text(
            L(
                "Nikomu ji neukazujte. Nikdo (ani podpora) ji po vás nikdy nepotřebuje.",
                "Don't show it to anyone. Nobody (not even support) will ever need it from you.",
                "Zeige sie niemandem. Niemand (auch kein Support) wird sie je von dir brauchen.",
                "No se la enseñes a nadie. Nadie (ni siquiera el soporte) la necesitará jamás de ti.",
                "Não a mostre a ninguém. Ninguém (nem mesmo o suporte) jamais vai precisar dela."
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
                            Text(L("Heslo navíc (passphrase)", "Passphrase", "Passphrase", "Passphrase", "Passphrase"), fontWeight = FontWeight.SemiBold)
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
                    L("Otisk peněženky: $fp", "Wallet fingerprint: $fp", "Wallet-Fingerabdruck: $fp", "Huella de la billetera: $fp", "Impressão digital da carteira: $fp") +
                        if (vm.seedPassphrase != null) L(
                            " – při obnově se slovy a heslem musí vyjít stejný.",
                            " – restoring with the words and passphrase must give the same one.",
                            " – die Wiederherstellung mit Wörtern und Passphrase muss denselben ergeben.",
                            " – al restaurar con las palabras y la passphrase debe salir la misma.",
                            " – restaurar com as palavras e a passphrase precisa dar a mesma."
                        ) else "",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        else HayekButton(
            onClick = { act.withSeed(vm, L("Zobrazit obnovovací frázi", "Show recovery phrase", "Wiederherstellungswörter anzeigen", "Mostrar la frase de recuperación", "Mostrar frase de recuperação")) { vm.showSeed(it) } },
            Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Fingerprint, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Zobrazit slova", "Show words", "Wörter anzeigen", "Mostrar palabras", "Mostrar palavras"))
        }
    }
}

@Composable
fun CoinsScreen(vm: WalletViewModel) {
    val ctx = LocalContext.current
    val sel = vm.coins.filter { it.id in vm.selected }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(L("Mince (UTXO)", "Coins (UTXO)", "Coins (UTXO)", "Monedas (UTXO)", "Moedas (UTXO)"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                (if (false) ""
                else L(
                    "Zaškrtněte mince, které se mají v příští platbě utratit. ❄ zmrazí minci – nikdy se nepoužije, dokud ji nerozmrazíte.",
                    "Tick the coins to spend in the next payment. ❄ freezes a coin – it's never used until you unfreeze it.",
                    "Hake die Coins an, die in der nächsten Zahlung ausgegeben werden sollen. ❄ friert einen Coin ein – er wird nie verwendet, bis du ihn auftaust.",
                    "Marca las monedas que quieres gastar en el próximo pago. ❄ congela una moneda: no se usa nunca hasta que la descongeles.",
                    "Marque as moedas a gastar no próximo pagamento. ❄ congela uma moeda: ela nunca é usada até você descongelá-la."
                )) +
                    L(
                        " Štítkem označíte původ mince (Bez KYC / KYC), aby se omylem nesmíchaly.",
                        " The tag marks a coin's origin (No KYC / KYC) so they don't get mixed by accident.",
                        " Die Markierung zeigt die Herkunft eines Coins (No-KYC / KYC), damit sie nicht versehentlich vermischt werden.",
                        " La etiqueta marca el origen de una moneda (Sin KYC / KYC) para que no se mezclen por accidente.",
                        " A etiqueta marca a origem de uma moeda (Sem KYC / KYC) para que elas não se misturem por engano."
                    ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (vm.coins.isEmpty()) Text(L("Žádné mince.", "No coins.", "Keine Coins.", "No hay monedas.", "Nenhuma moeda."), Modifier.padding(16.dp))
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
                                    ConfirmState.REJECTED -> L("⚠ Blok ${c.height} neodpovídá řetězu", "⚠ Block ${c.height} doesn't match the chain", "⚠ Block ${c.height} passt nicht zur Kette", "⚠ El bloque ${c.height} no coincide con la cadena", "⚠ O bloco ${c.height} não confere com a cadeia")
                                    ConfirmState.SERVER_ONLY -> L("⚠ V bloku ${c.height} – tvrdí jen server", "⚠ In block ${c.height} – only the server claims it", "⚠ In Block ${c.height} – nur der Server behauptet es", "⚠ En el bloque ${c.height}: solo lo afirma el servidor", "⚠ No bloco ${c.height}: só o servidor afirma")
                                    ConfirmState.CHECKING -> L("V bloku ${c.height} · ověřuji…", "In block ${c.height} · verifying…", "In Block ${c.height} · prüfe…", "En el bloque ${c.height} · verificando…", "No bloco ${c.height} · verificando…")
                                    ConfirmState.CONFIRMED -> L("Potvrzeno v bloku ${c.height}", "Confirmed in block ${c.height}", "Bestätigt in Block ${c.height}", "Confirmada en el bloque ${c.height}", "Confirmada no bloco ${c.height}")
                                    ConfirmState.PENDING -> L("Čeká na potvrzení", "Waiting for confirmation", "Wartet auf Bestätigung", "Esperando confirmación", "Aguardando confirmação")
                                }) +
                                    (if (c.change) L(" · drobné", " · change", " · Wechselgeld", " · cambio", " · troco") else "") +
                                    if (c.frozen) L(" · ZMRAZENO", " · FROZEN", " · EINGEFROREN", " · CONGELADA", " · CONGELADA") else "",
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
                                    if (c.frozen) L("Rozmrazit", "Unfreeze", "Auftauen", "Descongelar", "Descongelar") else L("Zmrazit", "Freeze", "Einfrieren", "Congelar", "Congelar"),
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
                        "Nichts ausgewählt – die Zahlung wählt die Coins automatisch.",
                        "Nada seleccionado: el pago elige las monedas automáticamente.",
                        "Nada selecionado: o pagamento escolhe as moedas automaticamente."
                    )
                    else L(
                        "Vybráno ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Selected ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Ausgewählt ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Seleccionadas ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Selecionadas ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}"
                    ),
                    fontWeight = FontWeight.SemiBold
                )
                if (sel.isNotEmpty()) {
                    val selTags = sel.map { vm.coinTag(it) }
                    if (mixesNoKyc(selTags)) Text(
                        L(
                            "⚠ Výběr míchá mince Bez KYC s ostatními.",
                            "⚠ The selection mixes No-KYC coins with others.",
                            "⚠ Die Auswahl mischt No-KYC-Coins mit anderen.",
                            "⚠ La selección mezcla monedas Sin KYC con otras.",
                            "⚠ A seleção mistura moedas Sem KYC com outras."
                        ),
                        color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                    )
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(L("Označit vybrané:", "Tag selected:", "Auswahl markieren:", "Etiquetar las seleccionadas:", "Etiquetar as selecionadas:"), fontSize = 13.sp)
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
                    ) { Text(L("Zrušit výběr", "Clear selection", "Auswahl aufheben", "Quitar selección", "Limpar seleção")) }
                    HayekButton(
                        onClick = {
                            vm.prepared = null
                            vm.screen = Screen.Send
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(L("K platbě", "To payment", "Zur Zahlung", "Al pago", "Para o pagamento")) }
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
        Text(L("Veřejný klíč pro sledování", "Public key for watching", "Öffentlicher Schlüssel zum Beobachten", "Clave pública para solo lectura", "Chave pública para somente leitura"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Spacer(Modifier.height(6.dp))
        Text(
            L(
                "Tento deskriptor vložte do jiné aplikace (Sparrow, tato aplikace v režimu sledování…) a uvidíte tam zůstatek bez možnosti utrácet. ",
                "Paste this descriptor into another app (Sparrow, this app in watch mode…) to see the balance there without being able to spend. ",
                "Füge diesen Deskriptor in eine andere App ein (Sparrow, diese App im Beobachtungsmodus…), um dort das Guthaben zu sehen, ohne es ausgeben zu können. ",
                "Pega este descriptor en otra app (Sparrow, esta app en modo de solo lectura…) para ver allí el saldo sin poder gastar. ",
                "Cole este descritor em outro app (Sparrow, este app no modo somente leitura…) para ver o saldo lá sem poder gastar. "
            ) +
                L(
                    "Bitcoiny s ním nikdo neukradne, ale kdo ho má, vidí všechny vaše adresy a transakce – sdílejte ho jen se svými zařízeními.",
                    "Nobody can steal bitcoin with it, but whoever has it sees all your addresses and transactions – share it only with your own devices.",
                    "Niemand kann damit Bitcoin stehlen, aber wer ihn hat, sieht alle deine Adressen und Transaktionen – teile ihn nur mit deinen eigenen Geräten.",
                    "Nadie puede robar bitcoin con él, pero quien lo tenga ve todas tus direcciones y transacciones: compártelo solo con tus propios dispositivos.",
                    "Ninguém consegue roubar bitcoin com ele, mas quem o tiver vê todos os seus endereços e transações: compartilhe-o apenas com os seus próprios dispositivos."
                ),
            fontSize = 13.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        bmp?.let {
            Image(
                it.asImageBitmap(), L("QR deskriptoru", "Descriptor QR", "Deskriptor-QR", "QR del descriptor", "QR do descritor"),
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
                    "Deskriptor kopiert (er wird in einer Minute aus der Zwischenablage gelöscht).",
                    "Descriptor copiado (se borrará del portapapeles en un minuto).",
                    "Descritor copiado (será removido da área de transferência em um minuto)."
                )
            },
            Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Default.ContentCopy, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Kopírovat", "Copy", "Kopieren", "Copiar", "Copiar"))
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
        Text(L("Transakce", "Transactions", "Transaktionen", "Transacciones", "Transações"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = filter == null, onClick = { vm.openHistory(null) }, label = { Text(L("Vše", "All", "Alle", "Todas", "Todas")) })
            listOf(CoinTag.NOKYC.key, CoinTag.KYC.key, CoinTag.NONE)
                .filter { k -> k == filter || k in groups || (k != CoinTag.NONE && TX_MIXED in groups) }
                .forEach { k -> TagPill(k, selected = filter == k) { vm.openHistory(if (filter == k) null else k) } }
        }
        Text(
            when (shown.size) {
                1 -> L("1 transakce", "1 transaction", "1 Transaktion", "1 transacción", "1 transação")
                in 2..4 -> L("${shown.size} transakce", "${shown.size} transactions", "${shown.size} Transaktionen", "${shown.size} transacciones", "${shown.size} transações")
                else -> L("${shown.size} transakcí", "${shown.size} transactions", "${shown.size} Transaktionen", "${shown.size} transacciones", "${shown.size} transações")
            } +
                if (filter != null && !vm.hideBalance) {
                    val sum = shown.sumOf { it.deltaSat }
                    L(" · celkem ${vm.amount(sum, sign = true)}", " · total ${vm.amount(sum, sign = true)}", " · gesamt ${vm.amount(sum, sign = true)}", " · total ${vm.amount(sum, sign = true)}", " · total ${vm.amount(sum, sign = true)}")
                } else "",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
        )
        if (filter != null && TX_MIXED in groups && filter != CoinTag.NONE)
            Text(
                L(
                    "Platby, které použily mince s různými značkami, jsou v obou skupinách.",
                    "Payments that used coins with different tags appear in both groups.",
                    "Zahlungen, die Coins mit unterschiedlichen Markierungen verwendet haben, erscheinen in beiden Gruppen.",
                    "Los pagos que usaron monedas con etiquetas distintas aparecen en ambos grupos.",
                    "Pagamentos que usaram moedas com etiquetas diferentes aparecem nos dois grupos."
                ),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        if (shown.isEmpty()) Text(
            L("Žádné transakce.", "No transactions.", "Keine Transaktionen.", "No hay transacciones.", "Nenhuma transação."), color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    L("Mince · ${coins.size} ›", "Coins · ${coins.size} ›", "Coins · ${coins.size} ›", "Monedas · ${coins.size} ›", "Moedas · ${coins.size} ›"),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            if (coins.isEmpty()) Text(L("žádné", "none", "keine", "ninguna", "nenhuma"), fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                    if (dust > 0) L("$dust se nevyplatí utratit", "$dust not worth spending", "$dust nicht lohnend auszugeben", "$dust no compensa gastar", "$dust não compensa gastar")
                    else L(
                        "utratit ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "to spend ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "Ausgeben ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "gastar ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "gastar ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}"
                    ),
                    fontSize = 11.sp, maxLines = 1,
                    color = if (dust > 0) SpendCost.Level.DUST.color else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}


/** Výzva porovnat první adresu sledovací peněženky s displejem Coldcardu (dokud ji uživatel nepotvrdí). */
@Composable
private fun WatchCheckCard(vm: WalletViewModel, first: String) {
    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(
                L("Porovnejte adresu s Coldcardem", "Compare the address with your Coldcard", "Vergleiche die Adresse mit deiner Coldcard",
                    "Compara la dirección con tu Coldcard", "Compare o endereço com a sua Coldcard"),
                fontWeight = FontWeight.SemiBold, color = HayekOrange
            )
            Spacer(Modifier.height(6.dp))
            val p = WatchCheck.prefix(first)
            Text(
                L(
                    "Telefon zná jen veřejný klíč. Na Coldcardu otevřete Address Explorer, vyberte adresy začínající „$p“ a porovnejte první adresu v seznamu s touto. Musí sedět celá, znak po znaku.",
                    "The phone only knows the public key. On the Coldcard, open Address Explorer, choose the addresses starting with „$p“ and compare the first address in the list with this one. It must match completely, character by character.",
                    "Das Telefon kennt nur den öffentlichen Schlüssel. Öffne auf der Coldcard den Address Explorer, wähle die Adressen, die mit „$p“ beginnen, und vergleiche die erste Adresse der Liste mit dieser. Sie muss vollständig übereinstimmen, Zeichen für Zeichen.",
                    "El teléfono solo conoce la clave pública. En la Coldcard, abre Address Explorer, elige las direcciones que empiezan por „$p“ y compara la primera dirección de la lista con esta. Debe coincidir por completo, carácter por carácter.",
                    "O telefone conhece só a chave pública. Na Coldcard, abra o Address Explorer, escolha os endereços que começam com „$p“ e compare o primeiro endereço da lista com este. Ele precisa conferir por completo, caractere por caractere."
                ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    first.chunked(4).joinToString(" "),
                    Modifier.fillMaxWidth(),
                    fontFamily = FontFamily.Monospace, fontSize = 15.sp, textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(onClick = { vm.rejectWatchAddress() }, Modifier.weight(1f)) {
                    Text(L("Neshoduje se", "Doesn't match", "Stimmt nicht", "No coincide", "Não confere"))
                }
                HayekButton(onClick = { vm.confirmWatchAddress() }, Modifier.weight(1f)) {
                    Text(L("Shoduje se", "Matches", "Stimmt", "Coincide", "Confere"))
                }
            }
        }
    }
}
