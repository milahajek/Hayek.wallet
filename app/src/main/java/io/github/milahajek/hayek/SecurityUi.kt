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
        title = { Text(L("V telefonu se změnily otisky prstů", "The fingerprints on this phone changed", "Die Fingerabdrücke auf diesem Telefon haben sich geändert", "Las huellas dactilares de este teléfono han cambiado", "As impressões digitais deste telefone mudaram", "Le impronte su questo telefono sono cambiate", "Odciski palców w tym telefonie się zmieniły", "Les empreintes digitales de ce téléphone ont changé")) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    L(
                        "Od posledního použití někdo přidal nebo odebral otisk prstu. Kdo zná váš PIN, mohl by si tak přidat vlastní otisk (nebo otisky smazat) a odesílat vaše peníze.",
                        "Since the last use someone added or removed a fingerprint. Whoever knows your PIN could add their own fingerprint this way (or delete the fingerprints) and send your money.",
                        "Seit der letzten Nutzung hat jemand einen Fingerabdruck hinzugefügt oder entfernt. Wer deine PIN kennt, könnte so seinen eigenen Fingerabdruck hinzufügen (oder die Fingerabdrücke löschen) und dein Geld senden.",
                        "Desde el último uso alguien añadió o eliminó una huella. Quien conozca tu PIN podría añadir así su propia huella (o borrar las huellas) y enviar tu dinero.",
                        "Desde o último uso alguém adicionou ou removeu uma impressão digital. Quem souber o seu PIN poderia adicionar a própria impressão digital desse jeito (ou apagar as impressões digitais) e enviar o seu dinheiro.",
                        "Dall'ultimo utilizzo qualcuno ha aggiunto o rimosso un'impronta. Chi conosce il tuo PIN potrebbe in questo modo aggiungere la propria impronta (o cancellare le impronte) e inviare il tuo denaro.",
                        "Od ostatniego użycia ktoś dodał lub usunął odcisk palca. Kto zna twój PIN, mógłby w ten sposób dodać własny odcisk (albo usunąć odciski) i wysłać twoje pieniądze.",
                        "Depuis la dernière utilisation, quelqu'un a ajouté ou supprimé une empreinte. Quiconque connaît votre PIN pourrait ainsi ajouter sa propre empreinte (ou supprimer les empreintes) et envoyer votre argent."
                    ),
                    fontSize = 14.sp
                )
                if (words != null) {
                    Text(
                        L(
                            "Pokud jste otisk měnil vy, potvrďte to zadáním těchto slov ze své zálohy:",
                            "If you changed the fingerprint yourself, confirm it by entering these words from your backup:",
                            "Wenn du den Fingerabdruck selbst geändert hast, bestätige es mit diesen Wörtern aus deinem Backup:",
                            "Si cambiaste la huella tú, confírmalo introduciendo estas palabras de tu copia de seguridad:",
                            "Se foi você quem mudou a impressão digital, confirme digitando estas palavras do seu backup:",
                            "Se hai cambiato tu l'impronta, confermalo inserendo queste parole dal tuo backup:",
                            "Jeśli to ty zmieniłeś odcisk, potwierdź to, wpisując te słowa ze swojej kopii:",
                            "Si c'est vous qui avez changé l'empreinte, confirmez-le en saisissant ces mots de votre sauvegarde :"
                        ),
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp
                    )
                    if (vm.wallets.size > 1) vm.checkWalletId?.let { id ->
                        Text(
                            L(
                                "Slova peněženky „${vm.walletName(id)}“.",
                                "Words of the wallet „${vm.walletName(id)}“.",
                                "Wörter der Wallet „${vm.walletName(id)}“.",
                                "Palabras de la billetera „${vm.walletName(id)}“.",
                                "Palavras da carteira „${vm.walletName(id)}“.",
                                "Parole del portafoglio «${vm.walletName(id)}».",
                                "Słowa portfela „${vm.walletName(id)}”.",
                                "Mots du portefeuille « ${vm.walletName(id)} »."
                            ),
                            fontSize = 13.sp
                        )
                    }
                    // Vlastní klávesnice aplikace: slova se nedostanou do klávesnice telefonu.
                    idx.forEach { i ->
                        WordField(
                            L("${i + 1}. slovo", "Word ${i + 1}", "Wort ${i + 1}", "Palabra ${i + 1}", "Palavra ${i + 1}", "Parola ${i + 1}", "Słowo ${i + 1}", "Mot ${i + 1}"), answers[i] ?: "", Modifier.fillMaxWidth(),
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
                    if (wrong) Text(L("Slova nesouhlasí.", "The words don't match.", "Die Wörter stimmen nicht.", "Las palabras no coinciden.", "As palavras não conferem.", "Le parole non coincidono.", "Słowa się nie zgadzają.", "Les mots ne correspondent pas."), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(
                        L(
                            "Sledovací peněženka nemá slova. Pokud jste otisk měnil vy, potvrďte to PINem telefonu.",
                            "A watch-only wallet has no words. If you changed the fingerprint yourself, confirm with the phone PIN.",
                            "Eine Watch-only-Wallet hat keine Wörter. Wenn du den Fingerabdruck selbst geändert hast, bestätige mit der PIN des Telefons.",
                            "Una billetera de solo lectura no tiene palabras. Si cambiaste la huella tú, confírmalo con el PIN del teléfono.",
                            "Uma carteira somente leitura não tem palavras. Se foi você quem mudou a impressão digital, confirme com o PIN do telefone.",
                            "Un portafoglio in sola lettura non ha parole. Se hai cambiato tu l'impronta, conferma con il PIN del telefono.",
                            "Portfel tylko do podglądu nie ma słów. Jeśli to ty zmieniłeś odcisk, potwierdź PIN-em telefonu.",
                            "Un portefeuille en lecture seule n'a pas de mots. Si c'est vous qui avez changé l'empreinte, confirmez avec le PIN du téléphone."
                        ),
                        fontSize = 14.sp
                    )
                    if (vm.lnConfigured) Text(
                        L(
                            "Z bezpečnosti se přitom odpojí Lightning uzel – pak ho znovu naskenujete ze svého uzlu.",
                            "For safety this disconnects the Lightning node – then scan it again from your node.",
                            "Zur Sicherheit wird dabei die Lightning-Node getrennt – scanne sie danach erneut von deiner Node.",
                            "Por seguridad, esto desconecta el nodo Lightning; después escanéalo de nuevo desde tu nodo.",
                            "Por segurança, isso desconecta o nó Lightning; depois escaneie-o de novo a partir do seu nó.",
                            "Per sicurezza questo scollega il nodo Lightning – poi scansionalo di nuovo dal tuo nodo.",
                            "Dla bezpieczeństwa to odłączy węzeł Lightning – potem zeskanuj go ponownie ze swojego węzła.",
                            "Par sécurité, cela déconnecte le nœud Lightning – scannez-le ensuite à nouveau depuis votre nœud."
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
                        act, L("Potvrdit změnu otisků", "Confirm fingerprint change", "Änderung der Fingerabdrücke bestätigen", "Confirmar cambio de huella", "Confirmar mudança de impressão digital", "Conferma il cambio dell'impronta", "Potwierdź zmianę odcisku palca", "Confirmer le changement d'empreinte"), strong = false,
                        onOk = {
                            // PIN mohl odkoukat i ten, kdo otisk přidal –
                            // Lightning (jde z něj platit) proto odpojíme.
                            if (vm.lnConfigured) vm.lnRemove()
                            vm.store.resetBioCanary()
                            val next = vm.fingerprintCheck
                            vm.fingerprintCheck = null
                            next?.invoke()
                        },
                        onFail = { vm.message = L("Ověření se nezdařilo: $it", "Verification failed: $it", "Prüfung fehlgeschlagen: $it", "La verificación ha fallado: $it", "A verificação falhou: $it", "Verifica non riuscita: $it", "Weryfikacja nie powiodła się: $it", "Vérification échouée : $it") }
                    )
                }
            }, enabled = words == null || idx.all { !answers[it].isNullOrBlank() }) { Text(L("Potvrdit", "Confirm", "Bestätigen", "Confirmar", "Confirmar", "Conferma", "Potwierdź", "Confirmer")) }
        },
        dismissButton = { TextButton(onClick = { vm.cancelFingerprintCheck() }) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler")) } }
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
        title = { Text(L("Nový certifikát uzlu", "New node certificate", "Neues Zertifikat der Node", "Nuevo certificado del nodo", "Novo certificado do nó", "Nuovo certificato del nodo", "Nowy certyfikat węzła", "Nouveau certificat du nœud")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    L(
                        "První spojení s uzlem $hostPort. Zatím se mu nic neposlalo. Když certifikát potvrdíte, peněženka si ho zapamatuje a od teď se připojí jen k němu.",
                        "First connection to the node $hostPort. Nothing has been sent to it yet. If you confirm the certificate, the wallet remembers it and from now on connects only to it.",
                        "Erste Verbindung zur Node $hostPort. Es wurde noch nichts an sie gesendet. Bestätigst du das Zertifikat, merkt es sich die Wallet und verbindet sich künftig nur noch damit.",
                        "Primera conexión con el nodo $hostPort. Todavía no se le ha enviado nada. Si confirmas el certificado, la billetera lo recordará y a partir de ahora solo se conectará a él.",
                        "Primeira conexão com o nó $hostPort. Nada foi enviado a ele ainda. Se você confirmar o certificado, a carteira vai lembrá-lo e, a partir de agora, só se conecta a ele.",
                        "Prima connessione al nodo $hostPort. Non gli è stato ancora inviato nulla. Se confermi il certificato, il portafoglio lo ricorda e da ora in poi si connette solo a esso.",
                        "Pierwsze połączenie z węzłem $hostPort. Nic jeszcze do niego nie wysłano. Jeśli potwierdzisz certyfikat, portfel go zapamięta i od teraz będzie łączyć się tylko z nim.",
                        "Première connexion au nœud $hostPort. Rien ne lui a encore été envoyé. Si vous confirmez le certificat, le portefeuille le retient et ne se connectera désormais qu'à lui."
                    ),
                    fontSize = 14.sp
                )
                Text(
                    L("Otisk (SHA-256):", "Fingerprint (SHA-256):", "Fingerabdruck (SHA-256):", "Huella (SHA-256):", "Impressão digital (SHA-256):", "Impronta (SHA-256):", "Odcisk (SHA-256):", "Empreinte (SHA-256) :"),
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
                        "Are you at home on your own network? Then all is fine. To be completely sure, compare the fingerprint with the node – run this on it over SSH:",
                        "Bist du zu Hause in deinem eigenen Netz? Dann ist alles in Ordnung. Um ganz sicherzugehen, vergleiche den Fingerabdruck mit der Node – führe dort per SSH aus:",
                        "¿Estás en casa, en tu propia red? Entonces todo está bien. Para estar completamente seguro, compara la huella con el nodo; ejecuta esto en él por SSH:",
                        "Você está em casa, na sua própria rede? Então está tudo certo. Para ter certeza absoluta, compare a impressão digital com o nó; execute isto nele por SSH:",
                        "Sei a casa nella tua rete? Allora va tutto bene. Per esserne del tutto certo, confronta l'impronta con il nodo – esegui questo comando su di esso tramite SSH:",
                        "Jesteś w domu, we własnej sieci? Wtedy wszystko w porządku. Dla całkowitej pewności porównaj odcisk z węzłem – uruchom na nim przez SSH:",
                        "Êtes-vous chez vous, sur votre propre réseau ? Alors tout va bien. Pour en être tout à fait sûr, comparez l'empreinte avec le nœud – lancez ceci dessus via SSH :"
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
                Text(L("Důvěřovat a připojit", "Trust and connect", "Vertrauen und verbinden", "Confiar y conectar", "Confiar e conectar", "Fidati e connetti", "Ufam i łączę", "Faire confiance et connecter"))
            }
        },
        dismissButton = { TextButton(onClick = { vm.rejectPin(hostPort) }) { Text(L("Nepřipojovat", "Don't connect", "Nicht verbinden", "No conectar", "Não conectar", "Non connettere", "Nie łącz", "Ne pas connecter")) } }
    )
}

/** Jednorázová nabídka: zamknout slova klíčem v čipu, aby po odemčení aplikace nebyla v paměti. */
@Composable
fun SealOfferDialog(vm: WalletViewModel, act: FragmentActivity) {
    AlertDialog(
        onDismissRequest = { vm.sealPending = false },
        icon = { Icon(Icons.Default.Fingerprint, null) },
        title = { Text(L("Silnější ochrana slov", "Stronger protection of the words", "Stärkerer Schutz der Wörter", "Mayor protección de las palabras", "Proteção mais forte das palavras", "Protezione più forte delle parole", "Silniejsza ochrona słów", "Protection renforcée des mots")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    L(
                        "Slova peněženky se zamknou klíčem v bezpečnostním čipu telefonu. Rozšifrují se pak jen na okamžik podpisu platby nebo zobrazení slov – ne už při každém odemčení aplikace.",
                        "The wallet's words get locked with a key in the phone's security chip. They are then decrypted only for the moment of signing a payment or showing the words – no longer on every unlock of the app.",
                        "Die Wörter der Wallet werden mit einem Schlüssel im Sicherheitschip des Telefons eingeschlossen. Entschlüsselt werden sie dann nur für den Moment, in dem eine Zahlung signiert oder die Wörter angezeigt werden – nicht mehr bei jedem Entsperren der App.",
                        "Las palabras de la billetera se bloquean con una clave del chip de seguridad del teléfono. Después solo se descifran en el momento de firmar un pago o de mostrar las palabras, ya no en cada desbloqueo de la app.",
                        "As palavras da carteira são trancadas com uma chave no chip de segurança do telefone. Depois disso, elas só são descriptografadas no momento de assinar um pagamento ou de mostrar as palavras, e não mais a cada desbloqueio do app.",
                        "Le parole del portafoglio vengono bloccate con una chiave nel chip di sicurezza del telefono. Poi vengono decifrate solo nel momento in cui firmi un pagamento o mostri le parole – non più a ogni sblocco dell'app.",
                        "Słowa portfela zostaną zablokowane kluczem w chipie bezpieczeństwa telefonu. Potem są odszyfrowywane tylko na chwilę podpisywania płatności lub wyświetlania słów – już nie przy każdym odblokowaniu aplikacji.",
                        "Les mots du portefeuille sont verrouillés par une clé dans la puce de sécurité du téléphone. Ils ne sont ensuite déchiffrés qu'au moment de signer un paiement ou d'afficher les mots – plus à chaque déverrouillage de l'appli."
                    ),
                    fontSize = 14.sp
                )
                Text(
                    if (vm.store.hasDek()) L("Potvrdíte to jedním ověřením.", "You confirm it with one verification.", "Du bestätigst es mit einer Prüfung.", "Lo confirmas con una sola verificación.", "Você confirma com uma verificação.", "Lo confermi con una verifica.", "Potwierdzasz to jedną weryfikacją.", "Vous le confirmez par une vérification.")
                    else L(
                        "Potvrdíte to dvěma ověřeními hned po sobě (zamčení a kontrola).",
                        "You confirm it with two verifications in a row (locking and a check).",
                        "Du bestätigst es mit zwei Prüfungen hintereinander (Einschließen und Kontrolle).",
                        "Lo confirmas con dos verificaciones seguidas (el bloqueo y una comprobación).",
                        "Você confirma com duas verificações seguidas (a tranca e uma conferência).",
                        "Lo confermi con due verifiche di seguito (blocco e controllo).",
                        "Potwierdzasz to dwiema weryfikacjami z rzędu (zablokowanie i sprawdzenie).",
                        "Vous le confirmez par deux vérifications d'affilée (verrouillage et contrôle)."
                    ),
                    fontSize = 14.sp
                )
                Text(
                    L("Mějte po ruce zálohu slov na papíře – jako vždy.", "Keep your paper backup of the words at hand – as always.", "Halte dein Papier-Backup der Wörter bereit – wie immer.", "Ten a mano tu copia en papel de las palabras, como siempre.", "Mantenha à mão o seu backup em papel das palavras, como sempre.", "Tieni a portata di mano il backup cartaceo delle parole – come sempre.", "Trzymaj papierową kopię słów pod ręką – jak zawsze.", "Gardez à portée de main votre sauvegarde papier des mots – comme toujours."),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.sealPending = false
                act.sealWallets(vm)
            }) { Text(L("Zapnout", "Turn on", "Einschalten", "Activar", "Ativar", "Attiva", "Włącz", "Activer")) }
        },
        dismissButton = { TextButton(onClick = { vm.sealPending = false }) { Text(L("Později", "Later", "Später", "Más tarde", "Depois", "Più tardi", "Później", "Plus tard")) } }
    )
}
