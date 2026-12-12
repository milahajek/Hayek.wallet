package io.github.milahajek.hayek

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity

@Composable
fun TxDetailDialog(tx: TxItem, vm: WalletViewModel, act: FragmentActivity) {
    val ctx = LocalContext.current
    var note by remember(tx.txid) { mutableStateOf(vm.note(tx.txid)) }
    var bumping by remember(tx.txid) { mutableStateOf(false) }
    var rate by remember(tx.txid) { mutableStateOf("") }
    var bumpChoice by remember(tx.txid) { mutableStateOf(FeeChoice.FAST) }
    LaunchedEffect(vm.bumpSuggested) {
        val sug = vm.bumpSuggested ?: return@LaunchedEffect
        if (rate.isBlank()) {
            val fast = vm.feeEstimates?.fast
            val normal = vm.feeEstimates?.normal
            if (normal != null && normal >= sug) {
                bumpChoice = FeeChoice.NORMAL
                rate = normal.toString()
            }
            else {
                bumpChoice = FeeChoice.CUSTOM
                rate = sug.toString()
            }
        }
    }
    val incoming = tx.deltaSat >= 0
    val b = vm.bumpPrepared
    fun close() {
        vm.setNote(tx.txid, note)
        vm.txDetail = null
        vm.bumpPrepared = null
    }
    // „Otevřít nastavení“ z hlášky o vypnutých odkazech: zavřít detail stejně jako tlačítkem Hotovo (uloží poznámku).
    LaunchedEffect(vm.leaveForExplorerSettings) {
        if (vm.leaveForExplorerSettings) {
            close()
            vm.openExplorerSettings()
        }
    }

    KeyboardSafeDialog(onDismiss = { close() }) {
        Text(
            if (incoming) L("Přijatá platba", "Received payment", "Empfangene Zahlung", "Pago recibido", "Pagamento recebido") else L("Odeslaná platba", "Sent payment", "Gesendete Zahlung", "Pago enviado", "Pagamento enviado"),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(vm.amount(tx.deltaSat, sign = true), fontSize = 26.sp, fontWeight = FontWeight.Bold)
        val date = tx.time?.let { fmtDate(it * 1000, time = true) }
        Text(
            // U odmítnutého bloku nadpis netvrdí „Potvrzeno“ (kontrola 18, N-3) – varování je hned pod ním.
            if (tx.confirmed && vm.blockRejected(tx.txid))
                L("Server tvrdí: v bloku ${tx.height}", "The server claims: in block ${tx.height}", "Der Server behauptet: in Block ${tx.height}", "El servidor afirma: en el bloque ${tx.height}", "O servidor afirma: no bloco ${tx.height}") + (date?.let { " · $it" } ?: "")
            else if (tx.confirmed) L("Potvrzeno v bloku ${tx.height}", "Confirmed in block ${tx.height}", "Bestätigt in Block ${tx.height}", "Confirmada en el bloque ${tx.height}", "Confirmada no bloco ${tx.height}") +
                (date?.let { " · $it" } ?: "")
            else L("Čeká na potvrzení", "Waiting for confirmation", "Wartet auf Bestätigung", "Esperando confirmación", "Aguardando confirmação") +
                (date?.let { L(" · odesláno $it", " · sent $it", " · gesendet $it", " · enviado $it", " · enviado $it") } ?: ""),
            fontSize = 14.sp, color = if (tx.confirmed) MaterialTheme.colorScheme.onSurface else HayekOrange
        )
        // Peněženka se synchronizuje přes Electrum a stav bloků neověřuje sama – věří serveru.
        // U vlastního uzlu je to v pořádku, u cizího serveru to musí uživatel vědět dřív, než vydá zboží.
        val proof = vm.chainProof[tx.txid]
        if (tx.confirmed && proof == false) Text(
            L(
                "⚠ Blok s touto platbou NEODPOVÍDÁ skutečnému řetězu bitcoinových bloků. Server možná ukazuje platbu, která neexistuje. Nevěřte jí, dokud ji neověříte jinde (vlastní uzel, jiný server).",
                "⚠ The block with this payment does NOT match the real chain of Bitcoin blocks. The server may be showing a payment that doesn't exist. Don't trust it until you verify it elsewhere (your own node, another server).",
                "⚠ Der Block mit dieser Zahlung passt NICHT zur echten Kette der Bitcoin-Blöcke. Der Server zeigt möglicherweise eine Zahlung, die es nicht gibt. Vertraue ihr nicht, bis du sie anderswo geprüft hast (eigene Node, anderer Server).",
                "⚠ El bloque con este pago NO coincide con la cadena real de bloques de Bitcoin. Puede que el servidor esté mostrando un pago que no existe. No te fíes hasta verificarlo en otro sitio (tu propio nodo, otro servidor).",
                "⚠ O bloco com este pagamento NÃO confere com a cadeia real de blocos do Bitcoin. O servidor pode estar mostrando um pagamento que não existe. Não confie nele até verificar em outro lugar (seu próprio nó, outro servidor)."
            ),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold
        )
        else if (tx.confirmed && proof == true) Text(
            L(
                "✓ Blok ověřila peněženka sama (návaznost a proof-of-work).",
                "✓ The wallet verified the block itself (chain link and proof-of-work).",
                "✓ Die Wallet hat den Block selbst geprüft (Verkettung und Proof-of-Work).",
                "✓ La billetera verificó el bloque por sí misma (enlace con la cadena y prueba de trabajo).",
                "✓ A carteira verificou o bloco por conta própria (ligação com a cadeia e prova de trabalho)."
            ),
            fontSize = 12.sp, color = androidx.compose.ui.graphics.Color(0xFF2E9E4F)
        )
        else if (tx.confirmed && vm.proofDone) Text(
            // Ověření neproběhlo (server neposlal hlavičky bloků, síť…). Zlý server to umí zařídit schválně,
            // proto to není jen „chybějící zelená fajfka“, ale výslovné upozornění.
            L(
                "⚠ Potvrzení se NEPODAŘILO ověřit proti řetězu bloků – tvrdí ho jen server. Dokud se neověří, berte platbu jako nepotvrzenou. Zkuste obnovit (stáhnout dolů), případně jiný server.",
                "⚠ The confirmation could NOT be verified against the block chain – only the server claims it. Until it is verified, treat the payment as unconfirmed. Try refreshing (pull down) or another server.",
                "⚠ Die Bestätigung ließ sich NICHT gegen die Blockkette prüfen – nur der Server behauptet sie. Behandle die Zahlung bis zur Prüfung als unbestätigt. Versuche zu aktualisieren (nach unten ziehen) oder einen anderen Server.",
                "⚠ La confirmación NO se pudo verificar con la cadena de bloques; solo la afirma el servidor. Hasta que se verifique, trata el pago como no confirmado. Prueba a actualizar (desliza hacia abajo) o con otro servidor.",
                "⚠ NÃO foi possível verificar a confirmação com a cadeia de blocos; apenas o servidor a afirma. Até que seja verificada, trate o pagamento como não confirmado. Tente atualizar (deslize para baixo) ou outro servidor."
            ),
            fontSize = 13.sp, color = HayekOrange, fontWeight = FontWeight.SemiBold
        )
        else if (tx.confirmed) Text(
            L("Ověřuji blok…", "Verifying the block…", "Prüfe den Block…", "Verificando el bloque…", "Verificando o bloco…"), fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        else if (incoming && (isPublicServer(vm.serverUrl) || vm.serverUrl.startsWith("tcp://"))) Text(
            L(
                "Stav platby hlásí server, ke kterému jste připojeni – peněženka ho sama neověřuje. U velké částky si platbu ověřte na svém uzlu nebo v průzkumníku bloků.",
                "The payment status is reported by the server you're connected to – the wallet doesn't verify it itself. For a large amount, check it on your own node or in a block explorer.",
                "Den Status der Zahlung meldet der Server, mit dem du verbunden bist – die Wallet prüft ihn nicht selbst. Kontrolliere größere Beträge auf deiner eigenen Node oder in einem Block-Explorer.",
                "El estado del pago lo comunica el servidor al que estás conectado; la billetera no lo verifica por sí misma. Para una cantidad grande, compruébalo en tu propio nodo o en un explorador de bloques.",
                "O status do pagamento é informado pelo servidor ao qual você está conectado; a carteira não o verifica por conta própria. Para um valor alto, confira no seu próprio nó ou em um explorador de blocos."
            ),
            fontSize = 12.sp, color = HayekOrange
        )
        if (tx.feeSat != null && !incoming) Text(
            L("Poplatek: ${formatSat(tx.feeSat)}", "Fee: ${formatSat(tx.feeSat)}", "Gebühr: ${formatSat(tx.feeSat)}", "Comisión: ${formatSat(tx.feeSat)}", "Taxa: ${formatSat(tx.feeSat)}") +
                (tx.feeRate?.let { " ($it sat/vB)" } ?: ""),
            fontSize = 14.sp
        )
        // Ať lidé neurychlují zbytečně: poplatek proti doporučení sítě pro rychlé potvrzení.
        // Bez odhadu (nebo bez známé sazby) zůstane jen řádek s poplatkem. Tlačítko Urychlit se tím neskrývá.
        txFeeAdvice(tx, vm.feeEstimates)?.let { a ->
            Text(a.recommendation(), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                a.text(), fontSize = 13.sp,
                color = if (a.enough) androidx.compose.ui.graphics.Color(0xFF2E9E4F) else HayekOrange
            )
        }
        Spacer(Modifier.height(8.dp))
        SelectionContainer { Text(tx.txid, fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = note, onValueChange = { note = it.take(200) },
            label = { Text(L("Poznámka (jen v tomto telefonu)", "Note (only on this phone)", "Notiz (nur auf diesem Telefon)", "Nota (solo en este teléfono)", "Nota (apenas neste telefone)")) },
            placeholder = { Text(L("např. nájem, od bráchy…", "e.g. rent, from my brother…", "z. B. Miete, vom Bruder…", "p. ej. alquiler, de mi hermano…", "ex.: aluguel, do meu irmão…")) },
            modifier = Modifier.fillMaxWidth(), maxLines = 3
        )

        if (tx.hasChild) {
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) { Text(CHILD_BUMP, Modifier.padding(14.dp), fontSize = 13.sp) }
        }
        if (tx.canBump && !bumping && b == null) {
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        L("Visí transakce dlouho?", "Transaction stuck for long?", "Transaktion hängt schon lange?", "¿La transacción lleva mucho tiempo atascada?", "Transação parada há muito tempo?"),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        L(
                            "Můžete ji urychlit vyšším poplatkem. Příjemce i adresa zůstanou stejné, původní transakce se nahradí novou.",
                            "You can speed it up with a higher fee. The recipient and address stay the same, the original transaction is replaced by a new one.",
                            "Du kannst sie mit einer höheren Gebühr beschleunigen. Empfänger und Adresse bleiben gleich, die ursprüngliche Transaktion wird durch eine neue ersetzt.",
                            "Puedes acelerarla con una comisión más alta. El destinatario y la dirección no cambian; la transacción original se sustituye por una nueva.",
                            "Você pode acelerá-la com uma taxa mais alta. O destinatário e o endereço continuam os mesmos; a transação original é substituída por uma nova."
                        ),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    HayekButton(onClick = { bumping = true }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Speed, null)
                        Spacer(Modifier.width(6.dp))
                        Text(L("Urychlit (zvýšit poplatek)", "Speed up (raise fee)", "Beschleunigen (Gebühr erhöhen)", "Acelerar (subir comisión)", "Acelerar (aumentar taxa)"))
                    }
                }
            }
        }
        if (tx.bumpForeign) {
            Spacer(Modifier.height(12.dp))
            Text(
                FOREIGN_BUMP + L(
                    " Pokud ji opravdu znáte, počkejte na potvrzení.",
                    " If you really recognise it, wait for confirmation.",
                    " Wenn du sie wirklich kennst, warte auf die Bestätigung.",
                    " Si de verdad lo reconoces, espera a la confirmación.",
                    " Se você realmente o reconhece, aguarde a confirmação."
                ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (bumping && b == null) {
            Spacer(Modifier.height(12.dp))
            Text(
                L(
                    "Teď zaplaceno: ${tx.feeRate ?: "?"} sat/vB. Nový poplatek musí být vyšší.",
                    "Paid now: ${tx.feeRate ?: "?"} sat/vB. The new fee must be higher.",
                    "Jetzt bezahlt: ${tx.feeRate ?: "?"} sat/vB. Die neue Gebühr muss höher sein.",
                    "Pagado ahora: ${tx.feeRate ?: "?"} sat/vB. La nueva comisión debe ser más alta.",
                    "Pago agora: ${tx.feeRate ?: "?"} sat/vB. A nova taxa precisa ser mais alta."
                ),
                fontSize = 13.sp
            )
            Spacer(Modifier.height(8.dp))
            val minRate = (tx.feeRate ?: 1) + 1
            FeePicker(
                estimates = vm.feeEstimates, choice = bumpChoice, rate = rate, minRate = minRate,
                onChoice = { c ->
                    bumpChoice = c
                    vm.feeEstimates?.rate(c)?.let { rate = it.toString() }
                },
                onCustomRate = { rate = it },
                onRejected = { vm.message = FEE_RATE_HINT },
                loading = vm.bumpSuggested == null
            )
            Spacer(Modifier.height(8.dp))
            HayekButton(
                onClick = { vm.prepareBump(rate) }, enabled = rate.isNotBlank() && !vm.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(L("Spočítat", "Calculate", "Berechnen", "Calcular", "Calcular")) }
        }
        if (b != null) {
            Spacer(Modifier.height(12.dp))
            GlassCard(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(L("Zkontrolujte urychlení", "Review the speed-up", "Beschleunigung prüfen", "Revisa la aceleración", "Revise a aceleração"), fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        L("Nahrazuje transakci:", "Replaces transaction:", "Ersetzt Transaktion:", "Sustituye a la transacción:", "Substitui a transação:"), fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SelectionContainer { Text(b.oldTxid, fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
                    Spacer(Modifier.height(4.dp))
                    b.recipients.forEach { (addr, sat) ->
                        Text(
                            L("Příjemce: ${formatSat(sat)}", "Recipient: ${formatSat(sat)}", "Empfänger: ${formatSat(sat)}", "Destinatario: ${formatSat(sat)}", "Destinatário: ${formatSat(sat)}"),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SelectionContainer {
                            Text(
                                addr, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        L(
                            "Příjemce dostane: ${formatSat(b.recipientSat)}",
                            "Recipient gets: ${formatSat(b.recipientSat)}",
                            "Empfänger erhält: ${formatSat(b.recipientSat)}",
                            "El destinatario recibe: ${formatSat(b.recipientSat)}",
                            "O destinatário recebe: ${formatSat(b.recipientSat)}"
                        )
                    )
                    if (b.recipientSat < b.oldRecipientSat) Text(
                        L(
                            "⚠ Posílali jste všechno, takže poplatek navíc se strhne z částky pro příjemce (dříve ${formatSat(b.oldRecipientSat)}).",
                            "⚠ You sent everything, so the extra fee comes out of the recipient's amount (before ${formatSat(b.oldRecipientSat)}).",
                            "⚠ Du hast alles gesendet, die zusätzliche Gebühr geht also vom Betrag des Empfängers ab (vorher ${formatSat(b.oldRecipientSat)}).",
                            "⚠ Enviaste todo, así que la comisión extra se descuenta del importe del destinatario (antes ${formatSat(b.oldRecipientSat)}).",
                            "⚠ Você enviou tudo, então a taxa extra sai do valor do destinatário (antes ${formatSat(b.oldRecipientSat)})."
                        ),
                        color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                    )
                    Text(
                        L(
                            "Poplatek: ${formatSat(b.oldFeeSat)} → ${formatSat(b.newFeeSat)} (${b.feeRate} sat/vB)",
                            "Fee: ${formatSat(b.oldFeeSat)} → ${formatSat(b.newFeeSat)} (${b.feeRate} sat/vB)",
                            "Gebühr: ${formatSat(b.oldFeeSat)} → ${formatSat(b.newFeeSat)} (${b.feeRate} sat/vB)",
                            "Comisión: ${formatSat(b.oldFeeSat)} → ${formatSat(b.newFeeSat)} (${b.feeRate} sat/vB)",
                            "Taxa: ${formatSat(b.oldFeeSat)} → ${formatSat(b.newFeeSat)} (${b.feeRate} sat/vB)"
                        )
                    )
                    Text(
                        L(
                            "Zaplatíte navíc: ${formatSat(b.newFeeSat - b.oldFeeSat)}",
                            "You pay extra: ${formatSat(b.newFeeSat - b.oldFeeSat)}",
                            "Du zahlst zusätzlich: ${formatSat(b.newFeeSat - b.oldFeeSat)}",
                            "Pagas de más: ${formatSat(b.newFeeSat - b.oldFeeSat)}",
                            "Você paga a mais: ${formatSat(b.newFeeSat - b.oldFeeSat)}"
                        ),
                        fontWeight = FontWeight.SemiBold
                    )
                    if (b.highFee) Text(
                        L(
                            "⚠ Poplatek je nezvykle vysoký vzhledem k platbě. Zkontrolujte ho.",
                            "⚠ The fee is unusually high compared to the payment. Please check it.",
                            "⚠ Die Gebühr ist im Verhältnis zur Zahlung ungewöhnlich hoch. Bitte prüfe sie.",
                            "⚠ La comisión es inusualmente alta en comparación con el pago. Revísala.",
                            "⚠ A taxa está alta demais em comparação com o pagamento. Confira, por favor."
                        ),
                        color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                    )
                    if (b.mixedInputIds.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            L(
                                "⚠ Na vyšší poplatek nestačí drobné z této platby ani mince stejné skupiny. Přibere se ${b.mixedInputIds.size}× mince z JINÉ skupiny (KYC / bez KYC) – tím se obě skupiny na blockchainu propojí. Když to nechcete, zvolte nižší poplatek nebo urychlení zrušte.",
                                "⚠ The change from this payment and coins of the same group aren't enough for the higher fee. ${b.mixedInputIds.size} coin(s) from a DIFFERENT group (KYC / no KYC) will be added – this links both groups on the blockchain. If you don't want that, choose a lower fee or cancel the speed-up.",
                                "⚠ Das Wechselgeld dieser Zahlung und die Coins derselben Gruppe reichen nicht für die höhere Gebühr. ${b.mixedInputIds.size} Coin(s) aus einer ANDEREN Gruppe (KYC / No-KYC) kommen hinzu – das verknüpft beide Gruppen auf der Blockchain. Wenn du das nicht willst, wähle eine niedrigere Gebühr oder brich die Beschleunigung ab.",
                                "⚠ El cambio de este pago y las monedas del mismo grupo no bastan para la comisión más alta. Se añadirán ${b.mixedInputIds.size} moneda(s) de OTRO grupo (KYC / sin KYC), lo que vincula ambos grupos en la blockchain. Si no quieres eso, elige una comisión más baja o cancela la aceleración.",
                                "⚠ O troco deste pagamento e as moedas do mesmo grupo não bastam para a taxa mais alta. ${b.mixedInputIds.size} moeda(s) de OUTRO grupo (KYC / sem KYC) serão adicionadas, o que liga os dois grupos na blockchain. Se você não quer isso, escolha uma taxa menor ou cancele a aceleração."
                            ),
                            color = MaterialTheme.colorScheme.error, fontSize = 13.sp
                        )
                    }
                }
            }
            // Stejně jako u platby: nezvyklý poplatek nebo propojení skupin je potřeba výslovně odkliknout.
            var bumpAck by remember(b) { mutableStateOf(false) }
            val needAck = b.highFee || b.mixedInputIds.isNotEmpty()
            if (needAck) Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                modifier = Modifier.clickable { bumpAck = !bumpAck }
            ) {
                Checkbox(bumpAck, { bumpAck = it })
                Text(
                    L(
                        "Rozumím varování výše a chci pokračovat",
                        "I understand the warning above and want to continue",
                        "Ich verstehe die Warnung oben und will fortfahren",
                        "Entiendo la advertencia anterior y quiero continuar",
                        "Entendo o aviso acima e quero continuar"
                    ),
                    fontSize = 14.sp
                )
            }
            Spacer(Modifier.height(8.dp))
            HayekButton(
                onClick = {
                    vm.setNote(tx.txid, note)
                    act.withSeed(vm, L("Urychlit transakci", "Speed up transaction", "Transaktion beschleunigen", "Acelerar transacción", "Acelerar transação")) {
                        vm.broadcastBump(it)
                    }
                },
                enabled = !vm.busy && (!needAck || bumpAck), modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Default.Fingerprint, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Podepsat a odeslat", "Sign and send", "Signieren und senden", "Firmar y enviar", "Assinar e enviar"))
            }
            Text(
                L(
                    "Zatím se nic nezměnilo. Poplatek se zvýší až po podpisu.",
                    "Nothing has changed yet. The fee is raised only after you sign.",
                    "Noch hat sich nichts geändert. Die Gebühr wird erst erhöht, wenn du signierst.",
                    "Todavía no ha cambiado nada. La comisión solo sube después de que firmes.",
                    "Nada mudou ainda. A taxa só aumenta depois que você assinar."
                ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            )
            TextButton(onClick = { vm.bumpPrepared = null }, Modifier.fillMaxWidth()) {
                Text(L("Změnit poplatek", "Change fee", "Gebühr ändern", "Cambiar comisión", "Alterar taxa"))
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(onClick = { openTx(ctx, vm, vm.txLink(tx.txid)) }, Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null)
                Spacer(Modifier.width(6.dp))
                Text("Mempool")
            }
            // Rozdělané urychlení: oranžové „Hotovo“ vypadalo jako potvrzení,
            // ale jen zavíralo okno a nic neodeslalo.
            if (bumping || b != null) GlassButton(onClick = {
                close()
                vm.message = L(
                    "Urychlení zrušeno – poplatek se nezměnil.",
                    "Speed-up cancelled – the fee was not changed.",
                    "Beschleunigung abgebrochen – die Gebühr wurde nicht geändert.",
                    "Aceleración cancelada: la comisión no se ha cambiado.",
                    "Aceleração cancelada: a taxa não foi alterada."
                )
            }, Modifier.weight(1f)) { Text(L("Zrušit urychlení", "Cancel speed-up", "Beschleunigung abbrechen", "Cancelar aceleración", "Cancelar aceleração")) }
            else HayekButton(onClick = { close() }, Modifier.weight(1f)) { Text(L("Hotovo", "Done", "Fertig", "Listo", "Concluído")) }
        }
    }
}

/**
 * Okno přes celou šířku s rolovacím obsahem, které se při otevřené klávesnici zmenší o její výšku. Dialog kreslí
 * pod systémové lišty sám (decorFitsSystemWindows = false), takže chování nezávisí na verzi Androidu ani na tom,
 * jestli systém okno dialogu s klávesnicí zmenší: o lišty i klávesnici (safeDrawing obsahuje ime) odsadí obsah
 * peněženka. Zaměřené pole – třeba „Vlastní poplatek“ při urychlení platby – i s nápovědou pod ním pak jde
 * odrolovat nad klávesnici.
 */
@Composable
fun KeyboardSafeDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        // Odsazení je přímo na kartě (ne na ploše přes celé okno), aby klepnutí vedle karty okno dál zavíralo.
        Card(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).fillMaxWidth(0.94f).padding(vertical = 24.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), content = content)
        }
    }
}
