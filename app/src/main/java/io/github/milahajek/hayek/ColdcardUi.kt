package io.github.milahajek.hayek

import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Zapne čtení NFC (reader mode), dokud je composable na obrazovce. onTag běží mimo hlavní vlákno. */
@Composable
fun NfcReader(enabled: Boolean, onTag: (Tag) -> Unit) {
    val act = androidx.activity.compose.LocalActivity.current ?: return
    val adapter = remember { NfcAdapter.getDefaultAdapter(act) } ?: return
    val cb by rememberUpdatedState(onTag)
    DisposableEffect(enabled) {
        if (enabled) adapter.enableReaderMode(act, { t -> cb(t) },
            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS, null)
        onDispose { runCatching { adapter.disableReaderMode(act) } }
    }
}

@Composable
fun nfcState(): String {   // "ok", "off", "none"
    val ctx = LocalContext.current
    val a = remember { NfcAdapter.getDefaultAdapter(ctx) }
    return if (a == null) "none" else if (a.isEnabled) "ok" else "off"
}

/** Podepsání připravené platby Coldcardem: NFC (přiložit, potvrdit, přiložit) nebo paměťová karta. */
@Composable
fun ColdcardSignDialog(vm: WalletViewModel, onDismiss: () -> Unit) {
    val psbt = remember(vm.prepared) { runCatching { vm.psbtForSigning() }.getOrNull() }
    var step by remember { mutableIntStateOf(1) }       // 1 = zapsat PSBT, 2 = načíst podpis, 3 = hotovo
    var signed by remember { mutableStateOf<ByteArray?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    // NFC běží mimo hlavní vlákno – pojistka proti dvěma současným přiložením.
    val working = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val nfc = nfcState()
    val tooBig = (psbt?.size ?: 0) > ColdcardNfc.MAX_NFC

    val saveFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) vm.savePsbtFile(uri)
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onDismiss()
            vm.loadSignedFile(uri)
        }
    }

    NfcReader(enabled = nfc == "ok" && psbt != null && !tooBig && step < 3) { tag ->
        if (!working.compareAndSet(false, true)) return@NfcReader
        try {
            if (step == 1) {
                ColdcardNfc.writePsbt(tag, psbt!!)
                main.post {
                    err = null
                    step = 2
                }
            } else {
                val got = ColdcardNfc.signedFrom(ColdcardNfc.readRecords(tag), psbt)
                main.post {
                    if (got != null) {
                        signed = got
                        err = null
                        step = 3
                    }
                }
            }
        } catch (e: Exception) {
            main.post { err = e.message ?: e::class.simpleName }
        } finally { working.set(false) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(if (step == 3) Icons.Default.CheckCircle else Icons.Default.Contactless, null, tint = HayekOrange)
        },
        title = {
            Text(
                when (step) {
                    1 -> L("Podepsat Coldcardem", "Sign with Coldcard", "Mit Coldcard signieren", "Firmar con Coldcard", "Assinar com Coldcard", "Firma con la Coldcard", "Podpisz Coldcardem", "Signer avec la Coldcard")
                    2 -> L("Potvrďte na Coldcardu", "Confirm on the Coldcard", "Auf der Coldcard bestätigen", "Confirma en la Coldcard", "Confirme na Coldcard", "Conferma sulla Coldcard", "Potwierdź na Coldcard", "Confirmez sur la Coldcard")
                    else -> L("Podepsáno ✔", "Signed ✔", "Signiert ✔", "Firmada ✔", "Assinada ✔", "Firmata ✔", "Podpisano ✔", "Signée ✔")
                }
            )
        },
        text = {
            Column {
                val p = vm.prepared
                if (psbt != null && p != null && step < 3) ColdcardSignSummary(p)
                when {
                    psbt == null -> Text(L("Platba není připravená.", "The payment isn't prepared.", "Die Zahlung ist nicht vorbereitet.", "El pago no está preparado.", "O pagamento não está preparado.", "Il pagamento non è preparato.", "Płatność nie jest przygotowana.", "Le paiement n'est pas préparé."))
                    nfc == "none" -> Text(
                        L("Telefon nemá NFC – použijte paměťovou kartu.", "This phone has no NFC – use the memory card.", "Dieses Telefon hat kein NFC – verwende die Speicherkarte.", "Este teléfono no tiene NFC: usa la tarjeta de memoria.", "Este telefone não tem NFC: use o cartão de memória.", "Questo telefono non ha NFC – usa la scheda di memoria.", "Ten telefon nie ma NFC – użyj karty pamięci.", "Ce téléphone n'a pas de NFC – utilisez la carte mémoire."),
                        fontSize = 14.sp
                    )
                    nfc == "off" -> Text(
                        L(
                            "Zapněte NFC v nastavení telefonu, nebo použijte paměťovou kartu.",
                            "Turn on NFC in the phone settings, or use the memory card.",
                            "Schalte NFC in den Telefoneinstellungen ein oder verwende die Speicherkarte.",
                            "Activa NFC en los ajustes del teléfono o usa la tarjeta de memoria.",
                            "Ative o NFC nas configurações do telefone ou use o cartão de memória.",
                            "Attiva NFC nelle impostazioni del telefono, oppure usa la scheda di memoria.",
                            "Włącz NFC w ustawieniach telefonu albo użyj karty pamięci.",
                            "Activez le NFC dans les réglages du téléphone, ou utilisez la carte mémoire."
                        ),
                        fontSize = 14.sp
                    )
                    tooBig -> Text(
                        L(
                            "Transakce je na NFC moc velká – použijte paměťovou kartu.",
                            "The transaction is too large for NFC – use the memory card.",
                            "Die Transaktion ist zu groß für NFC – verwende die Speicherkarte.",
                            "La transacción es demasiado grande para NFC: usa la tarjeta de memoria.",
                            "A transação é grande demais para NFC: use o cartão de memória.",
                            "La transazione è troppo grande per NFC – usa la scheda di memoria.",
                            "Transakcja jest za duża dla NFC – użyj karty pamięci.",
                            "La transaction est trop grande pour le NFC – utilisez la carte mémoire."
                        ),
                        fontSize = 14.sp
                    )
                    step == 1 -> Text(
                        L(
                            "1. Na Coldcardu zvolte Advanced/Tools → NFC Tools → Sign PSBT.\n2. Přiložte telefon zády ke Coldcardu a chvíli držte.",
                            "1. On the Coldcard choose Advanced/Tools → NFC Tools → Sign PSBT.\n2. Hold the back of the phone to the Coldcard for a moment.",
                            "1. Wähle auf der Coldcard Advanced/Tools → NFC Tools → Sign PSBT.\n2. Halte die Rückseite des Telefons kurz an die Coldcard.",
                            "1. En la Coldcard elige Advanced/Tools → NFC Tools → Sign PSBT.\n2. Acerca un momento la parte trasera del teléfono a la Coldcard.",
                            "1. Na Coldcard escolha Advanced/Tools → NFC Tools → Sign PSBT.\n2. Encoste a parte de trás do telefone na Coldcard por um momento.",
                            "1. Sulla Coldcard scegli Advanced/Tools → NFC Tools → Sign PSBT.\n2. Appoggia per un attimo il retro del telefono alla Coldcard.",
                            "1. Na Coldcard wybierz Advanced/Tools → NFC Tools → Sign PSBT.\n2. Przyłóż na chwilę tył telefonu do Coldcard.",
                            "1. Sur la Coldcard, choisissez Advanced/Tools → NFC Tools → Sign PSBT.\n2. Posez un instant le dos du téléphone contre la Coldcard."
                        ),
                        fontSize = 14.sp
                    )
                    step == 2 -> Text(
                        L(
                            "Na displeji Coldcardu zkontrolujte adresu příjemce a částku – to je ta pravá kontrola. Každý další výstup musí Coldcard ukázat jako výdavek, který se vrací k vám (change back); jinou adresu neschvalujte. Pak potvrďte.\n\nColdcard pak nabídne podepsanou transakci přes NFC: přiložte telefon znovu.",
                            "Check the recipient address and amount on the Coldcard's screen – that's the real check. Any other output must be shown by the Coldcard as change coming back to you; don't approve any other address. Then approve.\n\nThe Coldcard then offers the signed transaction via NFC: hold the phone to it again.",
                            "Prüfe Empfängeradresse und Betrag auf dem Display der Coldcard – das ist die eigentliche Kontrolle. Jede weitere Ausgabe muss die Coldcard als Wechselgeld anzeigen, das zu dir zurückgeht (change back); bestätige keine andere Adresse. Dann bestätige.\n\nDie Coldcard bietet danach die signierte Transaktion per NFC an: Halte das Telefon noch einmal daran.",
                            "Comprueba la dirección del destinatario y el importe en la pantalla de la Coldcard: esa es la comprobación real. Cualquier otra salida debe aparecer en la Coldcard como cambio que vuelve a ti (change back); no apruebes ninguna otra dirección. Después aprueba.\n\nLa Coldcard ofrecerá entonces la transacción firmada por NFC: vuelve a acercar el teléfono.",
                            "Confira o endereço do destinatário e o valor na tela da Coldcard: essa é a verificação real. Qualquer outra saída deve aparecer na Coldcard como troco que volta para você (change back); não aprove nenhum outro endereço. Depois aprove.\n\nA Coldcard então oferece a transação assinada por NFC: encoste o telefone nela de novo.",
                            "Controlla l'indirizzo del destinatario e l'importo sullo schermo della Coldcard – quello è il vero controllo. Ogni altro output deve comparire sulla Coldcard come resto che torna a te (change back); non approvare nessun altro indirizzo. Poi approva.\n\nLa Coldcard offrirà poi la transazione firmata tramite NFC: avvicina di nuovo il telefono.",
                            "Sprawdź adres odbiorcy i kwotę na ekranie Coldcard – to jest prawdziwa kontrola. Każde inne wyjście Coldcard musi pokazać jako resztę wracającą do ciebie (change back); nie zatwierdzaj żadnego innego adresu. Potem zatwierdź.\n\nColdcard udostępni potem podpisaną transakcję przez NFC: przyłóż do niej telefon jeszcze raz.",
                            "Vérifiez l'adresse du destinataire et le montant sur l'écran de la Coldcard – c'est le vrai contrôle. Toute autre sortie doit apparaître sur la Coldcard comme monnaie qui vous revient (change back) ; n'approuvez aucune autre adresse. Puis approuvez.\n\nLa Coldcard propose ensuite la transaction signée via NFC : approchez à nouveau le téléphone."
                        ),
                        fontSize = 14.sp
                    )
                    else -> Text(
                        L(
                            "Transakce je podepsaná. Před odesláním aplikace ověří, že je přesně ta, kterou jste připravili.",
                            "The transaction is signed. Before sending, the app verifies it's exactly the one you prepared.",
                            "Die Transaktion ist signiert. Vor dem Senden prüft die App, dass es genau die ist, die du vorbereitet hast.",
                            "La transacción está firmada. Antes de enviarla, la app verifica que es exactamente la que preparaste.",
                            "A transação está assinada. Antes de enviar, o app verifica se é exatamente a que você preparou.",
                            "La transazione è firmata. Prima dell'invio l'app verifica che sia esattamente quella che hai preparato.",
                            "Transakcja jest podpisana. Przed wysłaniem aplikacja sprawdza, czy to dokładnie ta, którą przygotowałeś.",
                            "La transaction est signée. Avant l'envoi, l'appli vérifie que c'est exactement celle que vous avez préparée."
                        ),
                        fontSize = 14.sp
                    )
                }
                err?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
                if (step < 3) {
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text(L("Paměťová karta", "Memory card", "Speicherkarte", "Tarjeta de memoria", "Cartão de memória", "Scheda di memoria", "Karta pamięci", "Carte mémoire"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        L(
                            "I s kartou: příjemce, částku a výdavek zkontrolujte na displeji Coldcardu.",
                            "With a card too: check the recipient, amount and change on the Coldcard's screen.",
                            "Auch mit Karte: Empfänger, Betrag und Wechselgeld auf dem Display der Coldcard prüfen.",
                            "También con tarjeta: comprueba destinatario, importe y cambio en la pantalla de la Coldcard.",
                            "Também com cartão: confira destinatário, valor e troco na tela da Coldcard.",
                            "Anche con la scheda: controlla destinatario, importo e resto sullo schermo della Coldcard.",
                            "Także z kartą: sprawdź odbiorcę, kwotę i resztę na ekranie Coldcard.",
                            "Avec la carte aussi : vérifiez destinataire, montant et monnaie rendue sur l'écran de la Coldcard."
                        ),
                        fontSize = 13.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                vm.pickerOpen = true
                                saveFile.launch("hayek-${System.currentTimeMillis() / 1000}.psbt")
                            },
                            enabled = psbt != null
                        ) { Text(L("Uložit PSBT", "Save PSBT", "PSBT speichern", "Guardar PSBT", "Salvar PSBT", "Salva PSBT", "Zapisz PSBT", "Enregistrer le PSBT")) }
                        TextButton(onClick = {
                            vm.pickerOpen = true
                            openFile.launch(arrayOf("*/*"))
                        }) { Text(L("Načíst podepsaný", "Load signed", "Signierte laden", "Cargar firmada", "Carregar assinada", "Carica firmata", "Wczytaj podpisaną", "Charger la signée")) }
                    }
                }
            }
        },
        confirmButton = {
            if (step == 3) TextButton(onClick = {
                val s = signed
                onDismiss()
                if (s != null) vm.broadcastSigned(s)
            }) { Text(L("Odeslat přes můj uzel", "Send via my node", "Über meine Node senden", "Enviar a través de mi nodo", "Enviar pelo meu nó", "Invia tramite il mio nodo", "Wyślij przez mój węzeł", "Envoyer via mon nœud")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler")) } },
    )
}

/** Načtení veřejného popisu peněženky z Coldcardu přes NFC (export deskriptoru). */
@Composable
fun ColdcardImportDialog(onDismiss: () -> Unit, onResult: (String) -> Unit) {
    var err by remember { mutableStateOf<String?>(null) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val nfc = nfcState()
    NfcReader(enabled = nfc == "ok") { tag ->
        try {
            val recs = ColdcardNfc.readRecords(tag)
            val texts = recs.map { (t, p) ->
                if (t == "text") ColdcardNfc.textPayload(p) else String(p, Charsets.UTF_8)
            }
            val src = texts.firstNotNullOfOrNull { ColdcardNfc.watchSource(it) }
            main.post {
                if (src != null) onResult(src) else err = L(
                    "Ve štítku není popis peněženky. Na Coldcardu zvolte export deskriptoru přes NFC.",
                    "No wallet descriptor on the tag. On the Coldcard export the descriptor via NFC.",
                    "Kein Wallet-Deskriptor auf dem Tag. Exportiere den Deskriptor auf der Coldcard per NFC.",
                    "No hay descriptor de billetera en la etiqueta NFC. En la Coldcard exporta el descriptor por NFC.",
                    "Não há descritor de carteira na tag NFC. Na Coldcard, exporte o descritor por NFC.",
                    "Nessun descrittore del portafoglio sul tag. Sulla Coldcard esporta il descrittore tramite NFC.",
                    "Na tagu nie ma deskryptora portfela. Na Coldcard wyeksportuj deskryptor przez NFC.",
                    "Aucun descripteur de portefeuille sur le tag. Sur la Coldcard, exportez le descripteur via NFC."
                )
            }
        } catch (e: Exception) { main.post { err = e.message } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Contactless, null, tint = HayekOrange) },
        title = { Text(L("Načíst z Coldcardu", "Import from Coldcard", "Von Coldcard importieren", "Importar desde Coldcard", "Importar da Coldcard", "Importa dalla Coldcard", "Import z Coldcard", "Importer depuis la Coldcard")) },
        text = {
            Column {
                Text(when (nfc) {
                    "none" -> L("Telefon nemá NFC.", "This phone has no NFC.", "Dieses Telefon hat kein NFC.", "Este teléfono no tiene NFC.", "Este telefone não tem NFC.", "Questo telefono non ha NFC.", "Ten telefon nie ma NFC.", "Ce téléphone n'a pas de NFC.")
                    "off" -> L("Zapněte NFC v nastavení telefonu.", "Turn on NFC in the phone settings.", "Schalte NFC in den Telefoneinstellungen ein.", "Activa NFC en los ajustes del teléfono.", "Ative o NFC nas configurações do telefone.", "Attiva NFC nelle impostazioni del telefono.", "Włącz NFC w ustawieniach telefonu.", "Activez le NFC dans les réglages du téléphone.")
                    else -> L(
                        "1. Na Coldcardu: Advanced/Tools → Export Wallet → Descriptor (segwit), a sdílejte přes NFC (klávesa 3).\n2. Přiložte telefon ke Coldcardu.\n\nPřenáší se jen veřejný klíč – utrácet z telefonu nepůjde bez Coldcardu.",
                        "1. On the Coldcard: Advanced/Tools → Export Wallet → Descriptor (segwit), and share via NFC (key 3).\n2. Hold the phone to the Coldcard.\n\nOnly the public key is transferred – the phone can't spend without the Coldcard.",
                        "1. Auf der Coldcard: Advanced/Tools → Export Wallet → Descriptor (segwit), und per NFC teilen (Taste 3).\n2. Halte das Telefon an die Coldcard.\n\nÜbertragen wird nur der öffentliche Schlüssel – ohne die Coldcard kann das Telefon nichts ausgeben.",
                        "1. En la Coldcard: Advanced/Tools → Export Wallet → Descriptor (segwit), y compártelo por NFC (tecla 3).\n2. Acerca el teléfono a la Coldcard.\n\nSolo se transfiere la clave pública: el teléfono no puede gastar sin la Coldcard.",
                        "1. Na Coldcard: Advanced/Tools → Export Wallet → Descriptor (segwit), e compartilhe por NFC (tecla 3).\n2. Encoste o telefone na Coldcard.\n\nSó a chave pública é transferida: o telefone não consegue gastar sem a Coldcard.",
                        "1. Sulla Coldcard: Advanced/Tools → Export Wallet → Descriptor (segwit) e condividi tramite NFC (tasto 3).\n2. Avvicina il telefono alla Coldcard.\n\nViene trasferita solo la chiave pubblica – il telefono non può spendere senza la Coldcard.",
                        "1. Na Coldcard: Advanced/Tools → Export Wallet → Descriptor (segwit) i udostępnij przez NFC (klawisz 3).\n2. Przyłóż telefon do Coldcard.\n\nPrzenoszony jest tylko klucz publiczny – telefon nie może wydawać bez Coldcard.",
                        "1. Sur la Coldcard : Advanced/Tools → Export Wallet → Descriptor (segwit), puis partagez via NFC (touche 3).\n2. Approchez le téléphone de la Coldcard.\n\nSeule la clé publique est transférée – le téléphone ne peut rien dépenser sans la Coldcard."
                    )
                }, fontSize = 14.sp)
                err?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(L("Zavřít", "Close", "Schließen", "Cerrar", "Fechar", "Chiudi", "Zamknij", "Fermer")) } },
    )
}

/** Co musí ukázat displej Coldcardu – aby bylo s čím porovnat (příjemce, částka, výdavek, poplatek). */
@Composable
private fun ColdcardSignSummary(p: PreparedTx) {
    val mono = androidx.compose.ui.text.font.FontFamily.Monospace
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(
            L("Na Coldcardu musí sedět:", "The Coldcard must show:", "Auf der Coldcard muss stehen:", "La Coldcard debe mostrar:", "A Coldcard deve mostrar:", "La Coldcard deve mostrare:", "Coldcard musi pokazać:", "La Coldcard doit afficher\u00A0:"),
            fontWeight = FontWeight.SemiBold, fontSize = 14.sp
        )
        Text(
            L("Příjemce", "Recipient", "Empfänger", "Destinatario", "Destinatário", "Destinatario", "Odbiorca", "Destinataire"),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)
        )
        val shown = p.to.filterNot { it.isWhitespace() }.let { if (it.startsWith("bc1", ignoreCase = true)) it.lowercase() else it }
        Text(shown.chunked(4).joinToString(" "), fontFamily = mono, fontSize = 13.sp)
        val changeLabel = L("Výdavek zpět (change back)", "Change back", "Wechselgeld zurück (change back)", "Cambio de vuelta (change back)", "Troco de volta (change back)", "Resto che torna (change back)", "Reszta wraca (change back)", "Monnaie rendue (change back)")
        if (p.toSelf) {
            // Coldcard pozná i adresu příjemce jako svou, takže celou částku ukáže jako výdavek zpět.
            Text(
                L(
                    "Platba do vlastní peněženky: Coldcard ukáže všechno jako výdavek zpět.",
                    "Payment to your own wallet: the Coldcard shows everything as change back.",
                    "Zahlung an die eigene Wallet: Die Coldcard zeigt alles als Wechselgeld (change back).",
                    "Pago a tu propia billetera: la Coldcard lo muestra todo como cambio de vuelta (change back).",
                    "Pagamento para a própria carteira: a Coldcard mostra tudo como troco de volta (change back).",
                    "Pagamento al tuo portafoglio: la Coldcard mostra tutto come resto che torna (change back).",
                    "Płatność do własnego portfela: Coldcard pokaże wszystko jako resztę wracającą (change back).",
                    "Paiement vers votre propre portefeuille\u00A0: la Coldcard affiche tout comme monnaie rendue (change back)."
                ),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)
            )
            SummaryRow(changeLabel, formatBtc(p.amountSat + p.changeSat))
        } else {
            SummaryRow(L("Částka", "Amount", "Betrag", "Importe", "Valor", "Importo", "Kwota", "Montant"), formatBtc(p.amountSat))
            SummaryRow(
                changeLabel,
                if (p.changeSat > 0) formatBtc(p.changeSat)
                else L("žádný", "none", "keins", "ninguno", "nenhum", "nessuno", "brak", "aucune")
            )
        }
        SummaryRow(L("Poplatek", "Fee", "Gebühr", "Comisión", "Taxa", "Commissione", "Opłata", "Frais"), formatBtc(p.feeSat))
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 13.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
    }
}
