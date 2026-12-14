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
                            Text(L("Nastavte svůj uzel", "Set up your node", "Richte deine Node ein", "Configura tu nodo", "Configure o seu nó", "Configura il tuo nodo", "Skonfiguruj swój węzeł", "Configurez votre nœud"), fontWeight = FontWeight.Bold)
                            Text(
                                L(
                                    "Zadejte v Nastavení adresu svého Electrum serveru (Fulcrum, ElectRS). Kdo vlastní uzel nemá, může si tam vybrat veřejný server.",
                                    "Enter your Electrum server address (Fulcrum, ElectRS) in Settings. Without your own node you can choose a public server there.",
                                    "Gib in den Einstellungen die Adresse deines Electrum-Servers (Fulcrum, ElectRS) ein. Ohne eigene Node kannst du dort einen öffentlichen Server wählen.",
                                    "Introduce la dirección de tu servidor Electrum (Fulcrum, ElectRS) en Ajustes. Si no tienes nodo propio, allí puedes elegir un servidor público.",
                                    "Digite o endereço do seu servidor Electrum (Fulcrum, ElectRS) em Configurações. Sem um nó próprio, você pode escolher um servidor público lá.",
                                    "Inserisci l'indirizzo del tuo server Electrum (Fulcrum, ElectRS) nelle Impostazioni. Senza un tuo nodo lì puoi scegliere un server pubblico.",
                                    "Wpisz adres swojego serwera Electrum (Fulcrum, ElectRS) w Ustawieniach. Bez własnego węzła możesz tam wybrać serwer publiczny.",
                                    "Saisissez l'adresse de votre serveur Electrum (Fulcrum, ElectRS) dans les Réglages. Sans votre propre nœud, vous pouvez y choisir un serveur public."
                                ),
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            HayekButton(onClick = { vm.screen = Screen.Settings }, Modifier.fillMaxWidth()) {
                                Text(L("Otevřít Nastavení", "Open Settings", "Einstellungen öffnen", "Abrir Ajustes", "Abrir Configurações", "Apri le Impostazioni", "Otwórz Ustawienia", "Ouvrir les Réglages"))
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
                                    Text(L("Zůstatek", "Balance", "Guthaben", "Saldo", "Saldo", "Saldo", "Saldo", "Solde"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(vm.amount(st?.totalSat ?: 0), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (vm.hideBalance) L("skryto · podržením zobrazíte", "hidden · hold to show", "verborgen · zum Anzeigen halten", "oculto · mantén pulsado para ver", "oculto · segure para mostrar", "nascosto · tieni premuto per mostrare", "ukryte · przytrzymaj, aby pokazać", "masqué · maintenir pour afficher")
                                        else formatBtc(st?.totalSat ?: 0),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        L("Všechny transakce ›", "All transactions ›", "Alle Transaktionen ›", "Todas las transacciones ›", "Todas as transações ›", "Tutte le transazioni ›", "Wszystkie transakcje ›", "Toutes les transactions ›"),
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
                                            "dos quais não confirmados: ${formatSat(pending)}",
                                            "di cui non confermati: ${formatSat(pending)}",
                                            "w tym niepotwierdzone: ${formatSat(pending)}",
                                            "dont non confirmés : ${formatSat(pending)}"
                                        ),
                                        color = HayekOrange, fontSize = 13.sp
                                    )
                                }
                                TagBalances(vm)
                            }
                            IconButton(onClick = { vm.toggleHideBalance() }, Modifier.align(Alignment.TopEnd)) {
                                Icon(
                                    if (vm.hideBalance) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    if (vm.hideBalance) L("Zobrazit zůstatek", "Show balance", "Guthaben anzeigen", "Mostrar saldo", "Mostrar saldo", "Mostra il saldo", "Pokaż saldo", "Afficher le solde")
                                    else L("Skrýt zůstatek", "Hide balance", "Guthaben verbergen", "Ocultar saldo", "Ocultar saldo", "Nascondi il saldo", "Ukryj saldo", "Masquer le solde"),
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
                                "⚠ A detecção de mudança de impressão digital não funciona neste telefone. Qualquer pessoa que saiba o PIN do telefone pode adicionar a própria impressão digital e a carteira não vai perceber. Não compartilhe o PIN e guarde valores maiores em outro lugar.",
                                "⚠ Il rilevamento del cambio di impronta non funziona su questo telefono. Chi conosce il PIN del telefono può aggiungere la propria impronta e il portafoglio non se ne accorgerà. Non condividere il PIN e tieni gli importi più grandi altrove.",
                                "⚠ Wykrywanie zmiany odcisku palca nie działa w tym telefonie. Kto zna PIN telefonu, może dodać własny odcisk, a portfel tego nie zauważy. Nie zdradzaj PIN-u i większe kwoty trzymaj gdzie indziej.",
                                "⚠ La détection des changements d'empreinte ne fonctionne pas sur ce téléphone. Quiconque connaît le PIN du téléphone peut ajouter sa propre empreinte sans que le portefeuille le remarque. Ne communiquez pas le PIN et gardez les montants importants ailleurs."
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
                                "⚠ O servidor mostra um pagamento confirmado em um bloco que não confere com a cadeia real de blocos do Bitcoin. Não confie no saldo e conecte-se a outro servidor (de preferência o seu próprio nó).",
                                "⚠ Il server mostra un pagamento confermato in un blocco che non corrisponde alla vera catena di blocchi Bitcoin. Non fidarti del saldo e connettiti a un altro server (meglio il tuo nodo).",
                                "⚠ Serwer pokazuje potwierdzoną płatność w bloku, który nie zgadza się z prawdziwym łańcuchem bloków Bitcoina. Nie ufaj saldu i połącz się z innym serwerem (najlepiej własnym węzłem).",
                                "⚠ Le serveur affiche un paiement confirmé dans un bloc qui ne correspond pas à la vraie chaîne de blocs Bitcoin. Ne vous fiez pas au solde et connectez-vous à un autre serveur (idéalement votre propre nœud)."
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
                                "⚠ Não foi possível verificar com a cadeia de blocos a confirmação de alguns pagamentos recebidos. Até serem verificados, trate-os como não confirmados. Tente atualizar (deslize para baixo).",
                                "⚠ Per alcuni pagamenti in arrivo non è stato possibile verificare la conferma rispetto alla catena di blocchi. Finché non sono verificati, considerali non confermati. Prova ad aggiornare (trascina in basso).",
                                "⚠ Dla niektórych płatności przychodzących nie udało się zweryfikować potwierdzenia względem łańcucha bloków. Dopóki nie zostaną zweryfikowane, traktuj je jako niepotwierdzone. Spróbuj odświeżyć (przeciągnij w dół).",
                                "⚠ Pour certains paiements entrants, la confirmation n'a pas pu être vérifiée par rapport à la chaîne de blocs. Tant qu'ils ne sont pas vérifiés, considérez-les comme non confirmés. Essayez d'actualiser (tirer vers le bas)."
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
                            "Somente leitura: o telefone não guarda chaves privadas. Ele prepara os pagamentos e você os assina com uma carteira de hardware (Coldcard por NFC ou cartão de memória).",
                            "Sola lettura: il telefono non contiene chiavi private. Prepara i pagamenti e tu li firmi con un portafoglio hardware (Coldcard tramite NFC o scheda di memoria).",
                            "Tylko podgląd: telefon nie ma kluczy prywatnych. Przygotowuje płatności, a ty podpisujesz je portfelem sprzętowym (Coldcard przez NFC lub kartę pamięci).",
                            "Lecture seule : le téléphone ne détient aucune clé privée. Il prépare les paiements et vous les signez avec un portefeuille matériel (Coldcard via NFC ou carte mémoire)."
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
                                    vm.lnError != null -> L("nedostupný", "unreachable", "nicht erreichbar", "inaccesible", "inacessível", "irraggiungibile", "nieosiągalna", "injoignable")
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
                        L("Poslední transakce", "Latest transactions", "Letzte Transaktionen", "Últimas transacciones", "Últimas transações", "Ultime transazioni", "Ostatnie transakcje", "Dernières transactions"), fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                    )
                }
                if (txs.isEmpty()) item {
                    Text(
                        if (vm.busy) L("Načítám z vašeho uzlu…", "Loading from your node…", "Lade von deiner Node…", "Cargando desde tu nodo…", "Carregando do seu nó…", "Caricamento dal tuo nodo…", "Wczytywanie z twojego węzła…", "Chargement depuis votre nœud…")
                        else L("Zatím žádné transakce.", "No transactions yet.", "Noch keine Transaktionen.", "Aún no hay transacciones.", "Ainda não há transações.", "Ancora nessuna transazione.", "Jeszcze brak transakcji.", "Aucune transaction pour l'instant."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(recent, key = { it.txid }) { tx -> TxRow(tx, vm) { vm.openTxDetail(tx) } }
                if (txs.size > recent.size) item {
                    TextButton(onClick = { vm.openHistory(null) }, Modifier.fillMaxWidth()) {
                        Text(L("Všechny transakce (${txs.size}) ›", "All transactions (${txs.size}) ›", "Alle Transaktionen (${txs.size}) ›", "Todas las transacciones (${txs.size}) ›", "Todas as transações (${txs.size}) ›", "Tutte le transazioni (${txs.size}) ›", "Wszystkie transakcje (${txs.size}) ›", "Toutes les transactions (${txs.size}) ›"))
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
                Text(L("Přijmout", "Receive", "Empfangen", "Recibir", "Receber", "Ricevi", "Odbierz", "Recevoir"), fontSize = 16.sp)
            }
            HayekButton(onClick = { vm.openSend() }, Modifier.weight(1f).height(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.CallMade, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Odeslat", "Send", "Senden", "Enviar", "Enviar", "Invia", "Wyślij", "Envoyer"), fontSize = 16.sp)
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
                        ConfirmState.CONFIRMED -> L("Potvrzeno$when_", "Confirmed$when_", "Bestätigt$when_", "Confirmada$when_", "Confirmada$when_", "Confermata$when_", "Potwierdzona$when_", "Confirmée$when_")
                        ConfirmState.CHECKING -> L("Potvrzeno podle serveru · ověřuji blok…", "Confirmed per server · verifying block…", "Laut Server bestätigt · prüfe Block…", "Confirmada según el servidor · verificando el bloque…", "Confirmada segundo o servidor · verificando o bloco…", "Confermata secondo il server · verifica del blocco…", "Potwierdzona według serwera · weryfikuję blok…", "Confirmée selon le serveur · vérification du bloc…")
                        ConfirmState.REJECTED -> L("⚠ Blok neodpovídá řetězu – nevěřte", "⚠ Block doesn't match the chain – don't trust", "⚠ Block passt nicht zur Kette – nicht vertrauen", "⚠ El bloque no coincide con la cadena: no te fíes", "⚠ O bloco não confere com a cadeia: não confie", "⚠ Il blocco non corrisponde alla catena – non fidarti", "⚠ Blok nie zgadza się z łańcuchem – nie ufaj", "⚠ Le bloc ne correspond pas à la chaîne – ne pas s'y fier")
                        ConfirmState.SERVER_ONLY -> L("⚠ Potvrzení neověřeno – tvrdí ho jen server", "⚠ Confirmation unverified – only the server claims it", "⚠ Bestätigung ungeprüft – nur der Server behauptet sie", "⚠ Confirmación sin verificar: solo la afirma el servidor", "⚠ Confirmação não verificada: só o servidor a afirma", "⚠ Conferma non verificata – lo afferma solo il server", "⚠ Potwierdzenie niezweryfikowane – twierdzi tak tylko serwer", "⚠ Confirmation non vérifiée – seul le serveur l'affirme")
                        ConfirmState.PENDING -> L("Čeká na potvrzení", "Waiting for confirmation", "Wartet auf Bestätigung", "Esperando confirmación", "Aguardando confirmação", "In attesa di conferma", "Czeka na potwierdzenie", "En attente de confirmation") +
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
                    if (vm.hideBalance) L("Poplatek •••", "Fee •••", "Gebühr •••", "Comisión •••", "Taxa •••", "Commissione •••", "Opłata •••", "Frais •••")
                    else L("Poplatek ${formatSat(tx.feeSat)}", "Fee ${formatSat(tx.feeSat)}", "Gebühr ${formatSat(tx.feeSat)}", "Comisión ${formatSat(tx.feeSat)}", "Taxa ${formatSat(tx.feeSat)}", "Commissione ${formatSat(tx.feeSat)}", "Opłata ${formatSat(tx.feeSat)}", "Frais ${formatSat(tx.feeSat)}") +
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
        Text(L("Přijmout bitcoiny", "Receive bitcoin", "Bitcoin empfangen", "Recibir bitcoin", "Receber bitcoin", "Ricevi bitcoin", "Odbierz bitcoiny", "Recevoir des bitcoins"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        if (vm.watchOnly && !vm.watchAddrConfirmed) {
            Spacer(Modifier.height(10.dp))
            Text(
                L(
                    "⚠ Tahle sledovací peněženka ještě není porovnaná s Coldcardem. Než sem pošlete peníze, porovnejte první adresu na hlavní obrazovce.",
                    "⚠ This watch-only wallet hasn't been checked against the Coldcard yet. Before sending money here, compare the first address on the home screen.",
                    "⚠ Diese Watch-only-Wallet wurde noch nicht mit der Coldcard abgeglichen. Bevor du Geld hierher sendest, vergleiche die erste Adresse auf dem Startbildschirm.",
                    "⚠ Esta billetera de solo lectura aún no se ha comparado con la Coldcard. Antes de enviar dinero aquí, compara la primera dirección en la pantalla principal.",
                    "⚠ Esta carteira somente leitura ainda não foi comparada com a Coldcard. Antes de enviar dinheiro para cá, compare o primeiro endereço na tela inicial.",
                    "⚠ Questo portafoglio in sola lettura non è ancora stato confrontato con la Coldcard. Prima di inviare denaro qui, confronta il primo indirizzo nella schermata principale.",
                    "⚠ Ten portfel tylko do podglądu nie został jeszcze porównany z Coldcard. Zanim wyślesz tu pieniądze, porównaj pierwszy adres na ekranie głównym.",
                    "⚠ Ce portefeuille en lecture seule n'a pas encore été comparé avec la Coldcard. Avant d'y envoyer de l'argent, comparez la première adresse sur l'écran d'accueil."
                ),
                fontSize = 13.sp, color = HayekOrange, textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(16.dp))
        bmp?.let {
            Image(
                it.asImageBitmap(), L("QR kód adresy", "Address QR code", "QR-Code der Adresse", "Código QR de la dirección", "Código QR do endereço", "Codice QR dell'indirizzo", "Kod QR adresu", "Code QR de l'adresse"),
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
                        Text(L("Požadovat částku", "Request an amount", "Betrag anfordern", "Solicitar un importe", "Solicitar um valor", "Richiedi un importo", "Poproś o kwotę", "Demander un montant"), fontWeight = FontWeight.SemiBold)
                        Text(
                            L(
                                "QR kód bude obsahovat částku a popis – plátce je nemusí přepisovat.",
                                "The QR code will include the amount and description – the payer doesn't have to type them.",
                                "Der QR-Code enthält dann Betrag und Beschreibung – der Zahler muss sie nicht eintippen.",
                                "El código QR incluirá el importe y la descripción: quien paga no tiene que escribirlos.",
                                "O código QR vai incluir o valor e a descrição: quem paga não precisa digitá-los.",
                                "Il codice QR conterrà importo e descrizione – chi paga non deve digitarli.",
                                "Kod QR będzie zawierał kwotę i opis – płacący nie musi ich wpisywać.",
                                "Le code QR contiendra le montant et la description – le payeur n'aura pas à les saisir."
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
                        label = { Text(L("Částka v satoshi", "Amount in satoshi", "Betrag in Satoshi", "Importe en satoshis", "Valor em satoshis", "Importo in satoshi", "Kwota w satoshi", "Montant en satoshis")) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = {
                            Text(
                                if (sat != null) formatBtc(sat)
                                else L("1 BTC = 100 000 000 sat", "1 BTC = 100,000,000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100 000 000 sat", "1 BTC = 100 000 000 sat")
                            )
                        }
                    )
                    OutlinedTextField(
                        value = label, onValueChange = { label = it.take(100) },
                        label = { Text(L("Popis (nepovinný)", "Description (optional)", "Beschreibung (optional)", "Descripción (opcional)", "Descrição (opcional)", "Descrizione (facoltativa)", "Opis (opcjonalnie)", "Description (facultative)")) },
                        placeholder = { Text(L("např. Oběd s bráchou", "e.g. Lunch with my brother", "z. B. Mittagessen mit dem Bruder", "p. ej. Comida con mi hermano", "ex.: Almoço com meu irmão", "es. Pranzo con mio fratello", "np. Obiad z bratem", "p. ex. Déjeuner avec mon frère")) },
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
                                    "Depois de recebido, a descrição é salva automaticamente como nota do pagamento.",
                                    "Una volta ricevuto, la descrizione viene salvata automaticamente come nota del pagamento.",
                                    "Po otrzymaniu opis zapisze się automatycznie jako notatka płatności.",
                                    "Une fois reçu, la description est enregistrée automatiquement comme note du paiement."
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
            vm.message = if (isRequest) L("Žádost o platbu zkopírována.", "Payment request copied.", "Zahlungsanforderung kopiert.", "Solicitud de pago copiada.", "Solicitação de pagamento copiada.", "Richiesta di pagamento copiata.", "Skopiowano prośbę o płatność.", "Demande de paiement copiée.")
            else L("Adresa zkopírována.", "Address copied.", "Adresse kopiert.", "Dirección copiada.", "Endereço copiado.", "Indirizzo copiato.", "Skopiowano adres.", "Adresse copiée.")
        }, Modifier.fillMaxWidth().height(52.dp)) {
            Icon(Icons.Default.ContentCopy, null)
            Spacer(Modifier.width(6.dp))
            Text(if (isRequest) L("Kopírovat žádost", "Copy request", "Anforderung kopieren", "Copiar solicitud", "Copiar solicitação", "Copia la richiesta", "Kopiuj prośbę", "Copier la demande") else L("Kopírovat adresu", "Copy address", "Adresse kopieren", "Copiar dirección", "Copiar endereço", "Copia l'indirizzo", "Kopiuj adres", "Copier l'adresse"))
        }
        GlassButton(onClick = {
            if (lbl != null) vm.rememberRequest(addr, lbl)
            ctx.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText),
                    if (isRequest) L("Sdílet žádost o platbu", "Share payment request", "Zahlungsanforderung teilen", "Compartir solicitud de pago", "Compartilhar solicitação de pagamento", "Condividi la richiesta di pagamento", "Udostępnij prośbę o płatność", "Partager la demande de paiement")
                    else L("Sdílet adresu", "Share address", "Adresse teilen", "Compartir dirección", "Compartilhar endereço", "Condividi l'indirizzo", "Udostępnij adres", "Partager l'adresse")
                )
            )
        }, Modifier.fillMaxWidth()) { Text(L("Sdílet", "Share", "Teilen", "Compartir", "Compartilhar", "Condividi", "Udostępnij", "Partager")) }
        if (lbl != null) LaunchedEffect(lbl, addr) {
            kotlinx.coroutines.delay(800)
            vm.rememberRequest(addr, lbl)
        }
        TextButton(onClick = { vm.newAddress() }, enabled = !vm.busy) {
            Text(L("Vygenerovat novou adresu", "Generate a new address", "Neue Adresse erzeugen", "Generar una dirección nueva", "Gerar um novo endereço", "Genera un nuovo indirizzo", "Wygeneruj nowy adres", "Générer une nouvelle adresse"))
        }
        Text(
            L(
                "Pro každou platbu je lepší nová adresa (soukromí). Staré adresy ale fungují dál.",
                "A new address for each payment is better (privacy). Old addresses still work.",
                "Eine neue Adresse für jede Zahlung ist besser (Privatsphäre). Alte Adressen funktionieren weiterhin.",
                "Es mejor una dirección nueva para cada pago (privacidad). Las direcciones antiguas siguen funcionando.",
                "Um endereço novo para cada pagamento é melhor (privacidade). Os endereços antigos continuam funcionando.",
                "Un nuovo indirizzo per ogni pagamento è meglio (privacy). I vecchi indirizzi funzionano comunque.",
                "Nowy adres dla każdej płatności jest lepszy (prywatność). Stare adresy nadal działają.",
                "Une nouvelle adresse pour chaque paiement, c'est mieux (confidentialité). Les anciennes adresses fonctionnent toujours."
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
        L("Načíst adresu příjemce", "Scan recipient address", "Empfängeradresse scannen", "Escanear dirección del destinatario", "Escanear endereço do destinatário", "Scansiona l'indirizzo del destinatario", "Zeskanuj adres odbiorcy", "Scanner l'adresse du destinataire"),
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
                    "Este é um pagamento Lightning. Conecte o seu nó Lightning (LND) em ⚙ Configurações e depois pague por ⚡ Lightning.",
                    "Questo è un pagamento Lightning. Collega il tuo nodo Lightning (LND) in ⚙ Impostazioni e poi pagalo tramite ⚡ Lightning.",
                    "To jest płatność Lightning. Połącz swój węzeł Lightning (LND) w ⚙ Ustawieniach, a potem zapłać ją przez ⚡ Lightning.",
                    "C'est un paiement Lightning. Connectez votre nœud Lightning (LND) dans ⚙ Réglages, puis payez-le via ⚡ Lightning."
                )
            else L(
                "QR kód neobsahuje bitcoinovou adresu:\n\n${raw.take(200)}",
                "The QR code doesn't contain a bitcoin address:\n\n${raw.take(200)}",
                "Der QR-Code enthält keine Bitcoin-Adresse:\n\n${raw.take(200)}",
                "El código QR no contiene una dirección de bitcoin:\n\n${raw.take(200)}",
                "O código QR não contém um endereço de bitcoin:\n\n${raw.take(200)}",
                "Il codice QR non contiene un indirizzo bitcoin:\n\n${raw.take(200)}",
                "Kod QR nie zawiera adresu bitcoin:\n\n${raw.take(200)}",
                "Le code QR ne contient pas d'adresse bitcoin :\n\n${raw.take(200)}"
            )
        } else {
            to = req.address
            req.amountSat?.let {
                amount = it.toString()
                all = false
            }
            note = listOfNotNull(
                req.label?.let { L("Popis: $it", "Description: $it", "Beschreibung: $it", "Descripción: $it", "Descrição: $it", "Descrizione: $it", "Opis: $it", "Description : $it") },
                req.amountSat?.let {
                    L(
                        "Částka převzata z QR kódu – zkontrolujte ji.",
                        "Amount taken from the QR code – please check it.",
                        "Betrag aus dem QR-Code übernommen – bitte prüfe ihn.",
                        "Importe tomado del código QR: revísalo.",
                        "Valor obtido do código QR: confira, por favor.",
                        "Importo preso dal codice QR – controllalo.",
                        "Kwota pobrana z kodu QR – sprawdź ją.",
                        "Montant repris du code QR – vérifiez-le."
                    )
                }
            ).joinToString("\n").ifEmpty { null }
            vm.prepared = null
        }
    })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Odeslat", "Send", "Senden", "Enviar", "Enviar", "Invia", "Wyślij", "Envoyer"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Text(
            L(
                "K dispozici: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Available: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Verfügbar: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Disponible: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Disponível: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Disponibile: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Dostępne: ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}",
                "Disponible : ${formatSat(vm.coins.filter { !it.frozen }.sumOf { it.valueSat })}"
            ) +
                if (vm.coins.any { it.frozen }) L(" (bez zmrazených)", " (excluding frozen)", " (ohne eingefrorene)", " (sin las congeladas)", " (sem as congeladas)", " (escluse le congelate)", " (bez zamrożonych)", " (hors pièces gelées)") else "",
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
                        "A solicitação de pagamento colada não pode ser lida com segurança (endereço inválido, valor pouco claro ou um campo obrigatório desconhecido). Nada foi colado. Peça ao destinatário uma nova solicitação ou apenas o endereço.",
                        "La richiesta di pagamento incollata non si può leggere in modo sicuro (indirizzo non valido, importo poco chiaro o un campo obbligatorio sconosciuto). Non è stato incollato nulla. Chiedi al destinatario una nuova richiesta o solo l'indirizzo.",
                        "Wklejonej prośby o płatność nie da się bezpiecznie odczytać (nieprawidłowy adres, niejasna kwota albo nieznane wymagane pole). Nic nie wklejono. Poproś odbiorcę o nową prośbę albo sam adres.",
                        "La demande de paiement collée ne peut pas être lue de façon sûre (adresse invalide, montant ambigu ou champ obligatoire inconnu). Rien n'a été collé. Demandez au destinataire une nouvelle demande ou seulement l'adresse."
                    ) else {
                        to = req.address
                        req.amountSat?.let { amount = it.toString(); all = false }
                        note = req.amountSat?.let {
                            L("Částka převzata z platební žádosti – zkontrolujte ji.", "Amount taken from the payment request – please check it.", "Betrag aus der Zahlungsanforderung übernommen – bitte prüfe ihn.", "Importe tomado de la solicitud de pago: revísalo.", "Valor obtido da solicitação de pagamento: confira, por favor.", "Importo preso dalla richiesta di pagamento – controllalo.", "Kwota pobrana z prośby o płatność – sprawdź ją.", "Montant repris de la demande de paiement – vérifiez-le.")
                        }
                    }
                } else {
                    to = typed.filterNot { c -> c.isWhitespace() }.substringBefore("?")
                        .let { if (it.startsWith("bitcoin:", ignoreCase = true)) it.substring(8) else it }
                    note = null
                }
            },
            label = { Text(L("Adresa příjemce", "Recipient address", "Empfängeradresse", "Dirección del destinatario", "Endereço do destinatário", "Indirizzo del destinatario", "Adres odbiorcy", "Adresse du destinataire")) }, placeholder = { Text("bc1… / 1… / 3…") },
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                Row {
                    IconButton(onClick = { pickContact = true }) {
                        Icon(Icons.Default.Person, L("Adresář", "Address book", "Adressbuch", "Libreta de direcciones", "Agenda de endereços", "Rubrica", "Książka adresowa", "Carnet d'adresses"))
                    }
                    IconButton(onClick = { scanning = true }) {
                        Icon(Icons.Default.QrCodeScanner, L("Načíst QR kód", "Scan QR code", "QR-Code scannen", "Escanear código QR", "Escanear código QR", "Scansiona codice QR", "Zeskanuj kod QR", "Scanner un code QR"))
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
                                    "A área de transferência contém uma solicitação de pagamento que a carteira não consegue ler com segurança (endereço inválido, valor pouco claro ou um campo obrigatório desconhecido). Nada foi colado. Peça ao destinatário uma nova solicitação ou apenas o endereço.",
                                    "Negli appunti c'è una richiesta di pagamento che il portafoglio non può leggere in modo sicuro (indirizzo non valido, importo poco chiaro o un campo obbligatorio sconosciuto). Non è stato incollato nulla. Chiedi al destinatario una nuova richiesta o solo l'indirizzo.",
                                    "W schowku jest prośba o płatność, której portfel nie może bezpiecznie odczytać (nieprawidłowy adres, niejasna kwota albo nieznane wymagane pole). Nic nie wklejono. Poproś odbiorcę o nową prośbę albo sam adres.",
                                    "Le presse-papiers contient une demande de paiement que le portefeuille ne peut pas lire de façon sûre (adresse invalide, montant ambigu ou champ obligatoire inconnu). Rien n'a été collé. Demandez au destinataire une nouvelle demande ou seulement l'adresse."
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
                                "Colado da área de transferência: compare o início e o fim do endereço com o que o destinatário enviou a você.",
                                "Incollato dagli appunti – confronta l'inizio e la fine dell'indirizzo con quello che ti ha inviato il destinatario.",
                                "Wklejono ze schowka – porównaj początek i koniec adresu z tym, co przysłał ci odbiorca.",
                                "Collé depuis le presse-papiers – comparez le début et la fin de l'adresse avec ce que le destinataire vous a envoyé."
                            )
                        }
                    }) { Icon(Icons.Default.ContentPaste, L("Vložit", "Paste", "Einfügen", "Pegar", "Colar", "Incolla", "Wklej", "Coller")) }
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
            label = { Text(L("Částka v satoshi", "Amount in satoshi", "Betrag in Satoshi", "Importe en satoshis", "Valor em satoshis", "Importo in satoshi", "Kwota w satoshi", "Montant en satoshis")) }, enabled = !all,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = {
                Text(
                    if (all) (allTotal?.let { formatBtc(it) + " · " } ?: "") + L(
                        "Odejde vše. Poplatek se odečte z této částky – přesnou částku pro příjemce uvidíte v dalším kroku.",
                        "Everything will be sent. The fee is taken from this amount – you will see the exact amount for the recipient in the next step.",
                        "Alles wird gesendet. Die Gebühr wird von diesem Betrag abgezogen – den genauen Betrag für den Empfänger siehst du im nächsten Schritt.",
                        "Se enviará todo. La comisión se descuenta de este importe; verás el importe exacto para el destinatario en el siguiente paso.",
                        "Tudo será enviado. A taxa sai deste valor; você verá o valor exato para o destinatário na próxima etapa.",
                        "Verrà inviato tutto. La commissione viene tolta da questo importo – l'importo esatto per il destinatario lo vedrai nel passaggio successivo.",
                        "Zostanie wysłane wszystko. Opłata zostanie odjęta od tej kwoty – dokładną kwotę dla odbiorcy zobaczysz w następnym kroku.",
                        "Tout sera envoyé. Les frais sont prélevés sur ce montant – vous verrez le montant exact pour le destinataire à l'étape suivante."
                    )
                    else if (amount.isNotEmpty()) formatBtc(amount.toLongOrNull() ?: 0)
                    else L("1 BTC = 100 000 000 sat", "1 BTC = 100,000,000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100.000.000 sat", "1 BTC = 100 000 000 sat", "1 BTC = 100 000 000 sat")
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
            Text(L("Poslat vše", "Send all", "Alles senden", "Enviar todo", "Enviar tudo", "Invia tutto", "Wyślij wszystko", "Tout envoyer"))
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
                        L("Mince k utracení (coin control)", "Coins to spend (coin control)", "Coins zum Ausgeben (Coin Control)", "Monedas a gastar (coin control)", "Moedas a gastar (coin control)", "Monete da spendere (coin control)", "Monety do wydania (coin control)", "Pièces à dépenser (coin control)"),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (sel.isEmpty()) L(
                            "Automaticky (zmrazené se nepoužijí)",
                            "Automatic (frozen coins are not used)",
                            "Automatisch (eingefrorene Coins werden nicht verwendet)",
                            "Automático (las monedas congeladas no se usan)",
                            "Automático (moedas congeladas não são usadas)",
                            "Automatico (le monete congelate non vengono usate)",
                            "Automatycznie (zamrożone monety nie są używane)",
                            "Automatique (les pièces gelées ne sont pas utilisées)"
                        )
                        else L(
                            "Ručně: ${sel.size} ${if (sel.size == 1) "mince" else "mincí"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manual: ${sel.size} ${if (sel.size == 1) "coin" else "coins"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manuell: ${sel.size} ${if (sel.size == 1) "Coin" else "Coins"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manual: ${sel.size} ${if (sel.size == 1) "moneda" else "monedas"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manual: ${sel.size} ${if (sel.size == 1) "moeda" else "moedas"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manuale: ${sel.size} ${if (sel.size == 1) "moneta" else "monete"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Ręcznie: ${sel.size} ${if (sel.size == 1) "moneta" else "monet(y)"} · ${formatSat(sel.sumOf { it.valueSat })}",
                            "Manuel : ${sel.size} ${if (sel.size == 1) "pièce" else "pièces"} · ${formatSat(sel.sumOf { it.valueSat })}"
                        ),
                        fontSize = 13.sp
                    )
                }
                Text(L("Vybrat", "Choose", "Wählen", "Elegir", "Escolher", "Scegli", "Wybierz", "Choisir"), color = HayekOrange)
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
                modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(L("Zkontrolovat platbu", "Review payment", "Zahlung prüfen", "Revisar pago", "Revisar pagamento", "Controlla il pagamento", "Sprawdź płatność", "Vérifier le paiement")) }
            Text(
                if (vm.requireCoinControl && vm.selected.isEmpty())
                    L("Máte zapnutý ruční výběr mincí – nejdřív v Mincích vyberte, ze kterých platit.", "Manual coin choice is on – first pick in Coins which coins to pay from.", "Die manuelle Coin-Auswahl ist an – wähle zuerst unter Coins, mit welchen Coins du bezahlen willst.", "La elección manual de monedas está activada: primero elige en Monedas con qué monedas pagar.", "A escolha manual de moedas está ativada: primeiro escolha em Moedas com quais moedas pagar.", "La scelta manuale delle monete è attiva – prima scegli in Monete da quali monete pagare.", "Ręczny wybór monet jest włączony – najpierw wybierz w Monetach, z których monet zapłacić.", "Le choix manuel des pièces est activé – choisissez d'abord dans Pièces avec quelles pièces payer.")
                else if (!ready) L("Nejdřív zadejte adresu a částku.", "Enter the address and amount first.", "Gib zuerst Adresse und Betrag ein.", "Introduce primero la dirección y el importe.", "Digite primeiro o endereço e o valor.", "Inserisci prima indirizzo e importo.", "Najpierw wpisz adres i kwotę.", "Saisissez d'abord l'adresse et le montant.")
                else L(
                    "Zatím se nic neodešle – v dalším kroku platbu zkontrolujete a podepíšete.",
                    "Nothing is sent yet – in the next step you check and sign the payment.",
                    "Noch wird nichts gesendet – im nächsten Schritt prüfst und signierst du die Zahlung.",
                    "Todavía no se envía nada: en el siguiente paso revisas y firmas el pago.",
                    "Nada é enviado ainda: na próxima etapa você confere e assina o pagamento.",
                    "Non viene ancora inviato nulla – nel passaggio successivo controlli e firmi il pagamento.",
                    "Nic jeszcze nie zostało wysłane – w następnym kroku sprawdzisz i podpiszesz płatność.",
                    "Rien n'est encore envoyé – à l'étape suivante, vous vérifiez et signez le paiement."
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
                        L("Zkontrolujte platbu – nejde vrátit!", "Check the payment – it can't be reversed!", "Prüfe die Zahlung – sie lässt sich nicht rückgängig machen!", "Revisa el pago: ¡no se puede revertir!", "Confira o pagamento: ele não pode ser revertido!", "Controlla il pagamento – non si può annullare!", "Sprawdź płatność – nie da się jej cofnąć!", "Vérifiez le paiement – il est irréversible !"),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L("Komu:", "To:", "An:", "Para:", "Para:", "A:", "Do:", "À :") + (vm.contactFor(p.to)?.let { " 👤 ${it.name}" } ?: ""),
                        fontWeight = if (vm.contactFor(p.to) != null) FontWeight.SemiBold else null
                    )
                    if (vm.contactFor(p.to)?.isNew() == true) Text(
                        L(
                            "⚠ Kontakt byl přidán v posledních 7 dnech. Zkontrolujte adresu.",
                            "⚠ This contact was added in the last 7 days. Check the address.",
                            "⚠ Dieser Kontakt wurde in den letzten 7 Tagen hinzugefügt. Prüfe die Adresse.",
                            "⚠ Este contacto se añadió en los últimos 7 días. Revisa la dirección.",
                            "⚠ Este contato foi adicionado nos últimos 7 dias. Confira o endereço.",
                            "⚠ Questo contatto è stato aggiunto negli ultimi 7 giorni. Controlla l'indirizzo.",
                            "⚠ Ten kontakt dodano w ciągu ostatnich 7 dni. Sprawdź adres.",
                            "⚠ Ce contact a été ajouté au cours des 7 derniers jours. Vérifiez l'adresse."
                        ),
                        color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                    )
                    Text(p.to.chunked(4).joinToString(" "), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(L("Částka: ${formatSat(p.amountSat)}", "Amount: ${formatSat(p.amountSat)}", "Betrag: ${formatSat(p.amountSat)}", "Importe: ${formatSat(p.amountSat)}", "Valor: ${formatSat(p.amountSat)}", "Importo: ${formatSat(p.amountSat)}", "Kwota: ${formatSat(p.amountSat)}", "Montant : ${formatSat(p.amountSat)}"))
                    Text(
                        L(
                            "Poplatek: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Fee: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Gebühr: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Comisión: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Taxa: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Commissione: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Opłata: ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)",
                            "Frais : ${formatSat(p.feeSat)} (${p.feeRate} sat/vB)"
                        )
                    )
                    Text(L("Použité mince: ${p.inputs}", "Coins used: ${p.inputs}", "Verwendete Coins: ${p.inputs}", "Monedas usadas: ${p.inputs}", "Moedas usadas: ${p.inputs}", "Monete usate: ${p.inputs}", "Użyte monety: ${p.inputs}", "Pièces utilisées : ${p.inputs}"))
                    MixWarning(inputTags, mixAck) { mixAck = it }
                    Text(
                        L(
                            "Celkem: ${formatSat(p.amountSat + p.feeSat)}",
                            "Total: ${formatSat(p.amountSat + p.feeSat)}",
                            "Gesamt: ${formatSat(p.amountSat + p.feeSat)}",
                            "Total: ${formatSat(p.amountSat + p.feeSat)}",
                            "Total: ${formatSat(p.amountSat + p.feeSat)}",
                            "Totale: ${formatSat(p.amountSat + p.feeSat)}",
                            "Razem: ${formatSat(p.amountSat + p.feeSat)}",
                            "Total : ${formatSat(p.amountSat + p.feeSat)}"
                        ),
                        fontWeight = FontWeight.Bold
                    )
                    if (p.feeSat > p.amountSat / 10) Text(
                        L("⚠ Poplatek je přes 10 % částky.", "⚠ The fee is over 10 % of the amount.", "⚠ Die Gebühr beträgt mehr als 10 % des Betrags.", "⚠ La comisión supera el 10 % del importe.", "⚠ A taxa passa de 10 % do valor.", "⚠ La commissione supera il 10 % dell'importo.", "⚠ Opłata przekracza 10 % kwoty.", "⚠ Les frais dépassent 10 % du montant."),
                        color = MaterialTheme.colorScheme.error
                    )
                    else if (p.feeSat > 100_000) Text(
                        L(
                            "⚠ Poplatek je nezvykle vysoký (${formatSat(p.feeSat)}). Zkontrolujte ho.",
                            "⚠ The fee is unusually high (${formatSat(p.feeSat)}). Please check it.",
                            "⚠ Die Gebühr ist ungewöhnlich hoch (${formatSat(p.feeSat)}). Bitte prüfe sie.",
                            "⚠ La comisión es inusualmente alta (${formatSat(p.feeSat)}). Revísala.",
                            "⚠ A taxa está alta demais (${formatSat(p.feeSat)}). Confira, por favor.",
                            "⚠ La commissione è insolitamente alta (${formatSat(p.feeSat)}). Controllala.",
                            "⚠ Opłata jest nietypowo wysoka (${formatSat(p.feeSat)}). Sprawdź ją.",
                            "⚠ Les frais sont anormalement élevés (${formatSat(p.feeSat)}). Vérifiez-les."
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                    else if (p.feeRate > 100) Text(
                        L(
                            "⚠ Sazba ${p.feeRate} sat/vB je nezvykle vysoká. Běžně stačí jednotky až desítky.",
                            "⚠ A rate of ${p.feeRate} sat/vB is unusually high. Usually single digits to tens are enough.",
                            "⚠ Ein Satz von ${p.feeRate} sat/vB ist ungewöhnlich hoch. Meist reichen einstellige bis zweistellige Werte.",
                            "⚠ Una tarifa de ${p.feeRate} sat/vB es inusualmente alta. Normalmente bastan unidades o decenas.",
                            "⚠ Uma taxa de ${p.feeRate} sat/vB é alta demais. Normalmente bastam unidades ou dezenas.",
                            "⚠ Una tariffa di ${p.feeRate} sat/vB è insolitamente alta. Di solito bastano unità o decine.",
                            "⚠ Stawka ${p.feeRate} sat/vB jest nietypowo wysoka. Zwykle wystarczają jednostki lub dziesiątki.",
                            "⚠ Un taux de ${p.feeRate} sat/vB est anormalement élevé. En général, quelques unités à quelques dizaines suffisent."
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                    if (highFee) Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { feeAck = !feeAck }
                    ) {
                        Checkbox(feeAck, { feeAck = it })
                        Text(L("Rozumím, poplatek je vysoký", "I understand the fee is high", "Ich verstehe, dass die Gebühr hoch ist", "Entiendo que la comisión es alta", "Entendo que a taxa é alta", "Ho capito che la commissione è alta", "Rozumiem, że opłata jest wysoka", "Je comprends que les frais sont élevés"), fontSize = 14.sp)
                    }
                    if (p.untrustedInputs > 0) Text(
                        L(
                            "⚠ Platíte i z nepotvrzené příchozí platby. Když ji odesílatel zruší, zmizí i tahle platba.",
                            "⚠ You're also paying from an unconfirmed incoming payment. If the sender cancels it, this payment disappears too.",
                            "⚠ Du bezahlst auch aus einer unbestätigten eingehenden Zahlung. Zieht der Absender sie zurück, verschwindet auch diese Zahlung.",
                            "⚠ También estás pagando con un pago entrante sin confirmar. Si el remitente lo cancela, este pago también desaparece.",
                            "⚠ Você também está pagando com um pagamento recebido ainda não confirmado. Se o remetente o cancelar, este pagamento também desaparece.",
                            "⚠ Stai pagando anche da un pagamento in arrivo non confermato. Se il mittente lo annulla, sparisce anche questo pagamento.",
                            "⚠ Płacisz też z niepotwierdzonej płatności przychodzącej. Jeśli nadawca ją anuluje, zniknie również ta płatność.",
                            "⚠ Vous payez aussi à partir d'un paiement entrant non confirmé. Si l'expéditeur l'annule, ce paiement disparaît aussi."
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
                        "⚠ Esta carteira somente leitura foi importada sem a impressão digital da carteira de hardware (apenas zpub). A Coldcard pode rejeitar a transação: importe o descritor da Coldcard em vez disso.",
                        "⚠ Questo portafoglio in sola lettura è stato importato senza l'impronta del portafoglio hardware (solo zpub). La Coldcard potrebbe rifiutare la transazione – importa invece il descrittore dalla Coldcard.",
                        "⚠ Ten portfel tylko do podglądu zaimportowano bez odcisku portfela sprzętowego (tylko zpub). Coldcard może odrzucić transakcję – zaimportuj zamiast tego deskryptor z Coldcard.",
                        "⚠ Ce portefeuille en lecture seule a été importé sans l'empreinte du portefeuille matériel (zpub seulement). La Coldcard pourrait refuser la transaction – importez plutôt le descripteur depuis la Coldcard."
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
                    Text(L("Podepsat Coldcardem", "Sign with Coldcard", "Mit Coldcard signieren", "Firmar con Coldcard", "Assinar com Coldcard", "Firma con la Coldcard", "Podpisz Coldcardem", "Signer avec la Coldcard"))
                }
            } else HayekButton(
                onClick = {
                    act.withSeed(
                        vm, L("Potvrdit platbu ${formatSat(p.amountSat)}", "Confirm payment ${formatSat(p.amountSat)}", "Zahlung ${formatSat(p.amountSat)} bestätigen", "Confirmar pago de ${formatSat(p.amountSat)}", "Confirmar pagamento de ${formatSat(p.amountSat)}", "Conferma il pagamento di ${formatSat(p.amountSat)}", "Potwierdź płatność ${formatSat(p.amountSat)}", "Confirmer le paiement de ${formatSat(p.amountSat)}")
                    ) {
                        vm.broadcast(it)
                    }
                },
                enabled = !vm.busy && (!mixesNoKyc(inputTags) || mixAck) && (!highFee || feeAck),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Default.Fingerprint, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Podepsat a odeslat", "Sign and send", "Signieren und senden", "Firmar y enviar", "Assinar e enviar", "Firma e invia", "Podpisz i wyślij", "Signer et envoyer"))
            }
            TextButton(onClick = { vm.prepared = null }, Modifier.fillMaxWidth()) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler")) }
        }
    }
}

@Composable
fun SeedScreen(vm: WalletViewModel, act: FragmentActivity) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Obnovovací fráze", "Recovery phrase", "Wiederherstellungswörter", "Frase de recuperación", "Frase de recuperação", "Frase di recupero", "Fraza odzyskiwania", "Phrase de récupération"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Text(
            L(
                "Nikomu ji neukazujte. Nikdo (ani podpora) ji po vás nikdy nepotřebuje.",
                "Don't show it to anyone. Nobody (not even support) will ever need it from you.",
                "Zeige sie niemandem. Niemand (auch kein Support) wird sie je von dir brauchen.",
                "No se la enseñes a nadie. Nadie (ni siquiera el soporte) la necesitará jamás de ti.",
                "Não a mostre a ninguém. Ninguém (nem mesmo o suporte) jamais vai precisar dela.",
                "Non mostrarla a nessuno. Nessuno (nemmeno l'assistenza) ne avrà mai bisogno da te.",
                "Nikomu jej nie pokazuj. Nikt (nawet wsparcie) nigdy nie będzie jej od ciebie potrzebował.",
                "Ne la montrez à personne. Personne (pas même le support) n'en aura jamais besoin."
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
                            Text(L("Heslo navíc (passphrase)", "Passphrase", "Passphrase", "Passphrase", "Passphrase", "Passphrase", "Passphrase", "Phrase secrète"), fontWeight = FontWeight.SemiBold)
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
                    L("Otisk peněženky: $fp", "Wallet fingerprint: $fp", "Wallet-Fingerabdruck: $fp", "Huella de la billetera: $fp", "Impressão digital da carteira: $fp", "Impronta del portafoglio: $fp", "Odcisk portfela: $fp", "Empreinte du portefeuille : $fp") +
                        if (vm.seedPassphrase != null) L(
                            " – při obnově se slovy a heslem musí vyjít stejný.",
                            " – restoring with the words and passphrase must give the same one.",
                            " – die Wiederherstellung mit Wörtern und Passphrase muss denselben ergeben.",
                            " – al restaurar con las palabras y la passphrase debe salir la misma.",
                            " – restaurar com as palavras e a passphrase precisa dar a mesma.",
                            " – il ripristino con parole e passphrase deve dare la stessa.",
                            " – odtworzenie ze słów i passphrase musi dać ten sam.",
                            " – une restauration avec les mots et la phrase secrète doit donner la même."
                        ) else "",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        else HayekButton(
            onClick = { act.withSeed(vm, L("Zobrazit obnovovací frázi", "Show recovery phrase", "Wiederherstellungswörter anzeigen", "Mostrar la frase de recuperación", "Mostrar frase de recuperação", "Mostra la frase di recupero", "Pokaż frazę odzyskiwania", "Afficher la phrase de récupération")) { vm.showSeed(it) } },
            Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Fingerprint, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Zobrazit slova", "Show words", "Wörter anzeigen", "Mostrar palabras", "Mostrar palavras", "Mostra le parole", "Pokaż słowa", "Afficher les mots"))
        }
    }
}

@Composable
fun CoinsScreen(vm: WalletViewModel) {
    val ctx = LocalContext.current
    val sel = vm.coins.filter { it.id in vm.selected }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(L("Mince (UTXO)", "Coins (UTXO)", "Coins (UTXO)", "Monedas (UTXO)", "Moedas (UTXO)", "Monete (UTXO)", "Monety (UTXO)", "Pièces (UTXO)"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                (if (false) ""
                else L(
                    "Zaškrtněte mince, které se mají v příští platbě utratit. ❄ zmrazí minci – nikdy se nepoužije, dokud ji nerozmrazíte.",
                    "Tick the coins to spend in the next payment. ❄ freezes a coin – it's never used until you unfreeze it.",
                    "Hake die Coins an, die in der nächsten Zahlung ausgegeben werden sollen. ❄ friert einen Coin ein – er wird nie verwendet, bis du ihn auftaust.",
                    "Marca las monedas que quieres gastar en el próximo pago. ❄ congela una moneda: no se usa nunca hasta que la descongeles.",
                    "Marque as moedas a gastar no próximo pagamento. ❄ congela uma moeda: ela nunca é usada até você descongelá-la.",
                    "Spunta le monete da spendere nel prossimo pagamento. ❄ congela una moneta – non viene mai usata finché non la scongeli.",
                    "Zaznacz monety do wydania w następnej płatności. ❄ zamraża monetę – nie zostanie użyta, dopóki jej nie odmrozisz.",
                    "Cochez les pièces à dépenser lors du prochain paiement. ❄ gèle une pièce – elle n'est jamais utilisée tant que vous ne la dégelez pas."
                )) +
                    L(
                        " Štítkem označíte původ mince (Bez KYC / KYC), aby se omylem nesmíchaly.",
                        " The tag marks a coin's origin (No KYC / KYC) so they don't get mixed by accident.",
                        " Die Markierung zeigt die Herkunft eines Coins (No-KYC / KYC), damit sie nicht versehentlich vermischt werden.",
                        " La etiqueta marca el origen de una moneda (Sin KYC / KYC) para que no se mezclen por accidente.",
                        " A etiqueta marca a origem de uma moeda (Sem KYC / KYC) para que elas não se misturem por engano.",
                        " L'etichetta indica l'origine di una moneta (Senza KYC / KYC), così non si mescolano per sbaglio.",
                        " Oznaczenie wskazuje pochodzenie monety (Bez KYC / KYC), żeby się przypadkiem nie wymieszały.",
                        " L'étiquette indique l'origine d'une pièce (Sans KYC / KYC) pour qu'elles ne se mélangent pas par accident."
                    ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (vm.coins.isEmpty()) Text(L("Žádné mince.", "No coins.", "Keine Coins.", "No hay monedas.", "Nenhuma moeda.", "Nessuna moneta.", "Brak monet.", "Aucune pièce."), Modifier.padding(16.dp))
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
                                    ConfirmState.REJECTED -> L("⚠ Blok ${c.height} neodpovídá řetězu", "⚠ Block ${c.height} doesn't match the chain", "⚠ Block ${c.height} passt nicht zur Kette", "⚠ El bloque ${c.height} no coincide con la cadena", "⚠ O bloco ${c.height} não confere com a cadeia", "⚠ Il blocco ${c.height} non corrisponde alla catena", "⚠ Blok ${c.height} nie zgadza się z łańcuchem", "⚠ Le bloc ${c.height} ne correspond pas à la chaîne")
                                    ConfirmState.SERVER_ONLY -> L("⚠ V bloku ${c.height} – tvrdí jen server", "⚠ In block ${c.height} – only the server claims it", "⚠ In Block ${c.height} – nur der Server behauptet es", "⚠ En el bloque ${c.height}: solo lo afirma el servidor", "⚠ No bloco ${c.height}: só o servidor afirma", "⚠ Nel blocco ${c.height} – lo afferma solo il server", "⚠ W bloku ${c.height} – twierdzi tak tylko serwer", "⚠ Dans le bloc ${c.height} – seul le serveur l'affirme")
                                    ConfirmState.CHECKING -> L("V bloku ${c.height} · ověřuji…", "In block ${c.height} · verifying…", "In Block ${c.height} · prüfe…", "En el bloque ${c.height} · verificando…", "No bloco ${c.height} · verificando…", "Nel blocco ${c.height} · verifica…", "W bloku ${c.height} · weryfikuję…", "Dans le bloc ${c.height} · vérification…")
                                    ConfirmState.CONFIRMED -> L("Potvrzeno v bloku ${c.height}", "Confirmed in block ${c.height}", "Bestätigt in Block ${c.height}", "Confirmada en el bloque ${c.height}", "Confirmada no bloco ${c.height}", "Confermata nel blocco ${c.height}", "Potwierdzona w bloku ${c.height}", "Confirmée dans le bloc ${c.height}")
                                    ConfirmState.PENDING -> L("Čeká na potvrzení", "Waiting for confirmation", "Wartet auf Bestätigung", "Esperando confirmación", "Aguardando confirmação", "In attesa di conferma", "Czeka na potwierdzenie", "En attente de confirmation")
                                }) +
                                    (if (c.change) L(" · drobné", " · change", " · Wechselgeld", " · cambio", " · troco", " · resto", " · reszta", " · monnaie rendue") else "") +
                                    if (c.frozen) L(" · ZMRAZENO", " · FROZEN", " · EINGEFROREN", " · CONGELADA", " · CONGELADA", " · CONGELATA", " · ZAMROŻONA", " · GELÉE") else "",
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
                                    if (c.frozen) L("Rozmrazit", "Unfreeze", "Auftauen", "Descongelar", "Descongelar", "Scongela", "Odmroź", "Dégeler") else L("Zmrazit", "Freeze", "Einfrieren", "Congelar", "Congelar", "Congela", "Zamroź", "Geler"),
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
                        "Nada selecionado: o pagamento escolhe as moedas automaticamente.",
                        "Nessuna selezione – il pagamento sceglie le monete automaticamente.",
                        "Nic nie wybrano – płatność wybierze monety automatycznie.",
                        "Rien de sélectionné – le paiement choisit les pièces automatiquement."
                    )
                    else L(
                        "Vybráno ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Selected ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Ausgewählt ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Seleccionadas ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Selecionadas ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Selezionate ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Wybrano ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}",
                        "Sélection : ${sel.size} · ${formatSat(sel.sumOf { it.valueSat })}"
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
                            "⚠ A seleção mistura moedas Sem KYC com outras.",
                            "⚠ La selezione mescola monete Senza KYC con altre.",
                            "⚠ Wybór miesza monety Bez KYC z innymi.",
                            "⚠ La sélection mélange des pièces Sans KYC avec d'autres."
                        ),
                        color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                    )
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(L("Označit vybrané:", "Tag selected:", "Auswahl markieren:", "Etiquetar las seleccionadas:", "Etiquetar as selecionadas:", "Etichetta le selezionate:", "Oznacz wybrane:", "Étiqueter la sélection :"), fontSize = 13.sp)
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
                    ) { Text(L("Zrušit výběr", "Clear selection", "Auswahl aufheben", "Quitar selección", "Limpar seleção", "Annulla la selezione", "Wyczyść wybór", "Effacer la sélection")) }
                    HayekButton(
                        onClick = {
                            vm.prepared = null
                            vm.screen = Screen.Send
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(L("K platbě", "To payment", "Zur Zahlung", "Al pago", "Para o pagamento", "Al pagamento", "Do płatności", "Vers le paiement")) }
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
        Text(L("Veřejný klíč pro sledování", "Public key for watching", "Öffentlicher Schlüssel zum Beobachten", "Clave pública para solo lectura", "Chave pública para somente leitura", "Chiave pubblica per la sola lettura", "Klucz publiczny do podglądu", "Clé publique pour la lecture seule"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Spacer(Modifier.height(6.dp))
        Text(
            L(
                "Tento deskriptor vložte do jiné aplikace (Sparrow, tato aplikace v režimu sledování…) a uvidíte tam zůstatek bez možnosti utrácet. ",
                "Paste this descriptor into another app (Sparrow, this app in watch mode…) to see the balance there without being able to spend. ",
                "Füge diesen Deskriptor in eine andere App ein (Sparrow, diese App im Beobachtungsmodus…), um dort das Guthaben zu sehen, ohne es ausgeben zu können. ",
                "Pega este descriptor en otra app (Sparrow, esta app en modo de solo lectura…) para ver allí el saldo sin poder gastar. ",
                "Cole este descritor em outro app (Sparrow, este app no modo somente leitura…) para ver o saldo lá sem poder gastar. ",
                "Incolla questo descrittore in un'altra app (Sparrow, questa app in modalità sola lettura…) per vedere lì il saldo senza poter spendere. ",
                "Wklej ten deskryptor do innej aplikacji (Sparrow, ta aplikacja w trybie podglądu…), aby widzieć tam saldo bez możliwości wydawania. ",
                "Collez ce descripteur dans une autre appli (Sparrow, cette appli en mode lecture seule…) pour y voir le solde sans pouvoir dépenser. "
            ) +
                L(
                    "Bitcoiny s ním nikdo neukradne, ale kdo ho má, vidí všechny vaše adresy a transakce – sdílejte ho jen se svými zařízeními.",
                    "Nobody can steal bitcoin with it, but whoever has it sees all your addresses and transactions – share it only with your own devices.",
                    "Niemand kann damit Bitcoin stehlen, aber wer ihn hat, sieht alle deine Adressen und Transaktionen – teile ihn nur mit deinen eigenen Geräten.",
                    "Nadie puede robar bitcoin con él, pero quien lo tenga ve todas tus direcciones y transacciones: compártelo solo con tus propios dispositivos.",
                    "Ninguém consegue roubar bitcoin com ele, mas quem o tiver vê todos os seus endereços e transações: compartilhe-o apenas com os seus próprios dispositivos.",
                    "Con esso nessuno può rubare bitcoin, ma chi lo ha vede tutti i tuoi indirizzi e le transazioni – condividilo solo con i tuoi dispositivi.",
                    "Nikt nie ukradnie nim bitcoinów, ale kto go ma, widzi wszystkie twoje adresy i transakcje – udostępniaj go tylko własnym urządzeniom.",
                    "Personne ne peut voler de bitcoins avec, mais celui qui l'a voit toutes vos adresses et transactions – ne le partagez qu'avec vos propres appareils."
                ),
            fontSize = 13.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        bmp?.let {
            Image(
                it.asImageBitmap(), L("QR deskriptoru", "Descriptor QR", "Deskriptor-QR", "QR del descriptor", "QR do descritor", "QR del descrittore", "QR deskryptora", "QR du descripteur"),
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
                    "Descritor copiado (será removido da área de transferência em um minuto).",
                    "Descrittore copiato (verrà tolto dagli appunti tra un minuto).",
                    "Skopiowano deskryptor (za minutę zostanie usunięty ze schowka).",
                    "Descripteur copié (il sera retiré du presse-papiers dans une minute)."
                )
            },
            Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Default.ContentCopy, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Kopírovat", "Copy", "Kopieren", "Copiar", "Copiar", "Copia", "Kopiuj", "Copier"))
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
        Text(L("Transakce", "Transactions", "Transaktionen", "Transacciones", "Transações", "Transazioni", "Transakcje", "Transactions"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        WalletBadge(vm)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = filter == null, onClick = { vm.openHistory(null) }, label = { Text(L("Vše", "All", "Alle", "Todas", "Todas", "Tutte", "Wszystkie", "Toutes")) })
            listOf(CoinTag.NOKYC.key, CoinTag.KYC.key, CoinTag.NONE)
                .filter { k -> k == filter || k in groups || (k != CoinTag.NONE && TX_MIXED in groups) }
                .forEach { k -> TagPill(k, selected = filter == k) { vm.openHistory(if (filter == k) null else k) } }
        }
        Text(
            when (shown.size) {
                1 -> L("1 transakce", "1 transaction", "1 Transaktion", "1 transacción", "1 transação", "1 transazione", "1 transakcja", "1 transaction")
                in 2..4 -> L("${shown.size} transakce", "${shown.size} transactions", "${shown.size} Transaktionen", "${shown.size} transacciones", "${shown.size} transações", "Transazioni: ${shown.size}", "Transakcje: ${shown.size}", "Transactions : ${shown.size}")
                else -> L("${shown.size} transakcí", "${shown.size} transactions", "${shown.size} Transaktionen", "${shown.size} transacciones", "${shown.size} transações", "Transazioni: ${shown.size}", "Transakcje: ${shown.size}", "Transactions : ${shown.size}")
            } +
                if (filter != null && !vm.hideBalance) {
                    val sum = shown.sumOf { it.deltaSat }
                    L(" · celkem ${vm.amount(sum, sign = true)}", " · total ${vm.amount(sum, sign = true)}", " · gesamt ${vm.amount(sum, sign = true)}", " · total ${vm.amount(sum, sign = true)}", " · total ${vm.amount(sum, sign = true)}", " · totale ${vm.amount(sum, sign = true)}", " · razem ${vm.amount(sum, sign = true)}", " · total ${vm.amount(sum, sign = true)}")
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
                    "Pagamentos que usaram moedas com etiquetas diferentes aparecem nos dois grupos.",
                    "I pagamenti che hanno usato monete con etichette diverse compaiono in entrambi i gruppi.",
                    "Płatności, które użyły monet z różnymi oznaczeniami, pojawiają się w obu grupach.",
                    "Les paiements qui ont utilisé des pièces aux étiquettes différentes apparaissent dans les deux groupes."
                ),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        if (shown.isEmpty()) Text(
            L("Žádné transakce.", "No transactions.", "Keine Transaktionen.", "No hay transacciones.", "Nenhuma transação.", "Nessuna transazione.", "Brak transakcji.", "Aucune transaction."), color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    L("Mince · ${coins.size} ›", "Coins · ${coins.size} ›", "Coins · ${coins.size} ›", "Monedas · ${coins.size} ›", "Moedas · ${coins.size} ›", "Monete · ${coins.size} ›", "Monety · ${coins.size} ›", "Pièces · ${coins.size} ›"),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            if (coins.isEmpty()) Text(L("žádné", "none", "keine", "ninguna", "nenhuma", "nessuna", "brak", "aucune"), fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                    if (dust > 0) L("$dust se nevyplatí utratit", "$dust not worth spending", "$dust nicht lohnend auszugeben", "$dust no compensa gastar", "$dust não compensa gastar", "$dust non convengono", "$dust nie opłaca się wydawać", "$dust ne valent pas la peine")
                    else L(
                        "utratit ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "to spend ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "Ausgeben ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "gastar ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "gastar ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "spenderle ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "wydanie ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}",
                        "à dépenser ≈ ${if (vm.hideBalance) "•••" else formatSat(cost)}"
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
                    "Compara la dirección con tu Coldcard", "Compare o endereço com a sua Coldcard", "Confronta l'indirizzo con la tua Coldcard", "Porównaj adres ze swoim Coldcardem", "Comparez l'adresse avec votre Coldcard"),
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
                    "O telefone conhece só a chave pública. Na Coldcard, abra o Address Explorer, escolha os endereços que começam com „$p“ e compare o primeiro endereço da lista com este. Ele precisa conferir por completo, caractere por caractere.",
                    "Il telefono conosce solo la chiave pubblica. Sulla Coldcard apri Address Explorer, scegli gli indirizzi che iniziano con «$p» e confronta il primo indirizzo dell'elenco con questo. Deve corrispondere del tutto, carattere per carattere.",
                    "Telefon zna tylko klucz publiczny. Na Coldcard otwórz Address Explorer, wybierz adresy zaczynające się od „$p” i porównaj pierwszy adres na liście z tym. Musi się zgadzać w całości, znak po znaku.",
                    "Le téléphone ne connaît que la clé publique. Sur la Coldcard, ouvrez Address Explorer, choisissez les adresses commençant par « $p » et comparez la première adresse de la liste avec celle-ci. Elle doit correspondre entièrement, caractère par caractère."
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
                    Text(L("Neshoduje se", "Doesn't match", "Stimmt nicht", "No coincide", "Não confere", "Non corrisponde", "Nie zgadza się", "Ne correspond pas"))
                }
                HayekButton(onClick = { vm.confirmWatchAddress() }, Modifier.weight(1f)) {
                    Text(L("Shoduje se", "Matches", "Stimmt", "Coincide", "Confere", "Corrisponde", "Zgadza się", "Correspond"))
                }
            }
        }
    }
}
