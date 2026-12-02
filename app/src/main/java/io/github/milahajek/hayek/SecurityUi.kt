package io.github.milahajek.hayek

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity

/**
 * V telefonu se změnily otisky prstů (někdo mohl přidat vlastní – stačí mu k tomu znát PIN).
 * Než peněženka otisku znovu uvěří, musí uživatel prokázat, že zná svá slova.
 */
@Composable
fun FingerprintCheckDialog(vm: WalletViewModel, act: FragmentActivity) {
    val words = vm.checkWords?.split(" ")
    val idx = remember { (words?.indices?.shuffled()?.take(3)?.sorted()) ?: emptyList() }
    val answers = remember { mutableStateMapOf<Int, String>() }
    var wrong by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf(idx.firstOrNull() ?: 0) }
    AlertDialog(
        onDismissRequest = { vm.cancelFingerprintCheck() },
        icon = { Icon(Icons.Default.Fingerprint, null) },
        title = { Text(L("V telefonu se změnily otisky prstů", "The fingerprints on this phone changed")) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    L(
                        "Od posledního použití někdo přidal nebo odebral otisk prstu. Kdo zná váš PIN, mohl by si tak přidat vlastní otisk (nebo otisky smazat) a odesílat vaše peníze.",
                        "Since the last use someone added or removed a fingerprint. Whoever knows your PIN could add their own fingerprint this way (or delete the fingerprints) and send your money."
                    ),
                    fontSize = 14.sp
                )
                if (words != null) {
                    Text(
                        L(
                            "Pokud jste otisk měnil vy, potvrďte to zadáním těchto slov ze své zálohy:",
                            "If you changed the fingerprint yourself, confirm it by entering these words from your backup:"
                        ),
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp
                    )
                    if (vm.wallets.size > 1) vm.checkWalletId?.let { id ->
                        Text(
                            L(
                                "Slova peněženky „${vm.walletName(id)}“.",
                                "Words of the wallet „${vm.walletName(id)}“."
                            ),
                            fontSize = 13.sp
                        )
                    }
                    // Vlastní klávesnice aplikace: slova se nedostanou do klávesnice telefonu.
                    idx.forEach { i ->
                        WordField(
                            L("${i + 1}. slovo", "Word ${i + 1}"), answers[i] ?: "", Modifier.fillMaxWidth(),
                            active = i == current, onClick = { current = i }
                        )
                    }
                    WordHints(answers[current] ?: "") { w ->
                        answers[current] = w
                        wrong = false
                        idx.firstOrNull { answers[it].isNullOrBlank() }?.let { current = it }
                    }
                    WordKeyboard(
                        onLetter = {
                            if ((answers[current] ?: "").length < 8) {
                                answers[current] = (answers[current] ?: "") + it
                                wrong = false
                            }
                        },
                        onBackspace = {
                            answers[current] = (answers[current] ?: "").dropLast(1)
                            wrong = false
                        },
                        onNext = { idx.getOrNull(idx.indexOf(current) + 1)?.let { current = it } },
                        nextEnabled = idx.indexOf(current) < idx.size - 1, keyHeight = 40.dp,
                    )
                    if (wrong) Text(L("Slova nesouhlasí.", "The words don't match."), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(
                        L(
                            "Sledovací peněženka nemá slova. Pokud jste otisk měnil vy, potvrďte to PINem telefonu.",
                            "A watch-only wallet has no words. If you changed the fingerprint yourself, confirm with the phone PIN."
                        ),
                        fontSize = 14.sp
                    )
                    if (vm.lnConfigured) Text(
                        L(
                            "Z bezpečnosti se přitom odpojí Lightning uzel – pak ho znovu naskenujete ze svého uzlu.",
                            "For safety this disconnects the Lightning node – then scan it again from your node."
                        ),
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (words != null) {
                    if (!vm.confirmFingerprintCheck(idx.associateWith { answers[it] ?: "" })) wrong = true
                } else {
                    authenticate(
                        act, L("Potvrdit změnu otisků", "Confirm fingerprint change"), strong = false,
                        onOk = {
                            // PIN mohl odkoukat i ten, kdo otisk přidal –
                            // Lightning (jde z něj platit) proto odpojíme.
                            if (vm.lnConfigured) vm.lnRemove()
                            vm.store.resetBioCanary()
                            val next = vm.fingerprintCheck
                            vm.fingerprintCheck = null
                            next?.invoke()
                        },
                        onFail = { vm.message = L("Ověření se nezdařilo: $it", "Verification failed: $it") }
                    )
                }
            }, enabled = words == null || idx.all { !answers[it].isNullOrBlank() }) { Text(L("Potvrdit", "Confirm")) }
        },
        dismissButton = { TextButton(onClick = { vm.cancelFingerprintCheck() }) { Text(L("Zrušit", "Cancel")) } }
    )
}

/**
 * První spojení s uzlem: jeho certifikátu aplikace uvěřila, aniž ho měla s čím porovnat (od teď přijme jen tento).
 * Ukážeme otisk, aby šel porovnat s uzlem – kdo by byl v síti právě při prvním spojení, mohl by se za uzel vydávat.
 */
@Composable
fun PinNoticeDialog(vm: WalletViewModel, hostPort: String, fingerprint: String) {
    AlertDialog(
        onDismissRequest = { vm.pinNotice = null },
        title = { Text(L("Nový certifikát uzlu", "New node certificate")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    L(
                        "První spojení s uzlem $hostPort. Zatím se mu nic neposlalo. Když certifikát potvrdíte, peněženka si ho zapamatuje a od teď se připojí jen k němu.",
                        "First connection to the node $hostPort. Nothing has been sent to it yet. If you confirm the certificate, the wallet remembers it and from now on connects only to it."
                    ),
                    fontSize = 14.sp
                )
                Text(
                    L("Otisk (SHA-256):", "Fingerprint (SHA-256):"),
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp
                )
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        fingerprint.chunked(24).joinToString("\n"),
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 12.sp
                    )
                }
                Text(
                    L(
                        "Jste doma ve vlastní síti? Pak je vše v pořádku. Pro úplnou jistotu můžete otisk porovnat s uzlem – přes SSH na něm spusťte:",
                        "Are you at home on your own network? Then all is fine. To be completely sure, compare the fingerprint with the node – run this on it over SSH:"
                    ),
                    fontSize = 13.sp
                )
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        "openssl s_client -connect localhost:${hostPort.substringAfterLast(':')} </dev/null 2>/dev/null | openssl x509 -noout -fingerprint -sha256",
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 11.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.acceptPin(hostPort, fingerprint) }) {
                Text(L("Důvěřovat a připojit", "Trust and connect"))
            }
        },
        dismissButton = { TextButton(onClick = { vm.rejectPin(hostPort) }) { Text(L("Nepřipojovat", "Don't connect")) } }
    )
}

/** Jednorázová nabídka: zamknout slova klíčem v čipu, aby po odemčení aplikace nebyla v paměti. */
@Composable
fun SealOfferDialog(vm: WalletViewModel, act: FragmentActivity) {
    AlertDialog(
        onDismissRequest = { vm.sealPending = false },
        icon = { Icon(Icons.Default.Fingerprint, null) },
        title = { Text(L("Silnější ochrana slov", "Stronger protection of the words")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    L(
                        "Slova peněženky se zamknou klíčem v bezpečnostním čipu telefonu. Rozšifrují se pak jen na okamžik podpisu platby nebo zobrazení slov – ne už při každém odemčení aplikace.",
                        "The wallet's words get locked with a key in the phone's security chip. They are then decrypted only for the moment of signing a payment or showing the words – no longer on every unlock of the app."
                    ),
                    fontSize = 14.sp
                )
                Text(
                    if (vm.store.hasDek()) L("Potvrdíte to jedním ověřením.", "You confirm it with one verification.")
                    else L(
                        "Potvrdíte to dvěma ověřeními hned po sobě (zamčení a kontrola).",
                        "You confirm it with two verifications in a row (locking and a check)."
                    ),
                    fontSize = 14.sp
                )
                Text(
                    L("Mějte po ruce zálohu slov na papíře – jako vždy.", "Keep your paper backup of the words at hand – as always."),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.sealPending = false
                act.sealWallets(vm)
            }) { Text(L("Zapnout", "Turn on")) }
        },
        dismissButton = { TextButton(onClick = { vm.sealPending = false }) { Text(L("Později", "Later")) } }
    )
}
