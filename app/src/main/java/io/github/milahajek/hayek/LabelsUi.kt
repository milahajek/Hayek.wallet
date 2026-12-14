package io.github.milahajek.hayek

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Nastavení → záloha poznámek, značek KYC a zmrazení mincí (BIP-329). */
@Composable
fun LabelsSection(vm: WalletViewModel, act: androidx.fragment.app.FragmentActivity) {
    var askExport by remember { mutableStateOf(false) }
    var exportPw by remember { mutableStateOf("") }
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) vm.exportLabels(uri, exportPw)
        exportPw = ""
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLabels(uri)
    }

    Text(L("Štítky a poznámky", "Labels and notes", "Labels und Notizen", "Etiquetas y notas", "Etiquetas e notas", "Etichette e note", "Etykiety i notatki", "Étiquettes et notes"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text(
        L(
            "Poznámky k transakcím, značky Bez KYC / KYC a zmrazené mince jsou jen v tomto telefonu – obnovovací slova je neobsahují. ",
            "Transaction notes, No-KYC / KYC tags and frozen coins exist only on this phone – the recovery words don't contain them. ",
            "Notizen zu Transaktionen, No-KYC-/KYC-Markierungen und eingefrorene Coins existieren nur auf diesem Telefon – die Wiederherstellungswörter enthalten sie nicht. ",
            "Las notas de las transacciones, las etiquetas Sin KYC / KYC y las monedas congeladas existen solo en este teléfono: las palabras de recuperación no las contienen. ",
            "As notas das transações, as etiquetas Sem KYC / KYC e as moedas congeladas existem apenas neste telefone: as palavras de recuperação não as contêm. ",
            "Le note delle transazioni, le etichette Senza KYC / KYC e le monete congelate esistono solo su questo telefono – le parole di recupero non le contengono. ",
            "Notatki do transakcji, oznaczenia Bez KYC / KYC i zamrożone monety istnieją tylko w tym telefonie – słowa odzyskiwania ich nie zawierają. ",
            "Les notes de transaction, les étiquettes Sans KYC / KYC et les pièces gelées n'existent que sur ce téléphone – les mots de récupération ne les contiennent pas. "
        ) +
            L(
                "Zálohujte je do souboru (standard BIP-329, umí ho i Sparrow Wallet).",
                "Back them up to a file (BIP-329 standard, Sparrow Wallet supports it too).",
                "Sichere sie in einer Datei (Standard BIP-329, den auch Sparrow Wallet unterstützt).",
                "Haz una copia en un archivo (estándar BIP-329, Sparrow Wallet también lo admite).",
                "Faça backup delas em um arquivo (padrão BIP-329, a Sparrow Wallet também suporta).",
                "Salvale in un file di backup (standard BIP-329, lo supporta anche Sparrow Wallet).",
                "Zapisz je w pliku kopii zapasowej (standard BIP-329, obsługuje go też Sparrow Wallet).",
                "Sauvegardez-les dans un fichier (norme BIP-329, également prise en charge par Sparrow Wallet)."
            ),
        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (vm.wallets.size > 1) Text(
        L(
            "Platí pro zobrazenou peněženku „${vm.walletName(vm.activeId)}“ – každá peněženka se zálohuje zvlášť.",
            "Applies to the shown wallet „${vm.walletName(vm.activeId)}“ – each wallet is backed up separately.",
            "Gilt für die angezeigte Wallet „${vm.walletName(vm.activeId)}“ – jede Wallet wird getrennt gesichert.",
            "Se aplica a la billetera mostrada „${vm.walletName(vm.activeId)}“; cada billetera se respalda por separado.",
            "Vale para a carteira exibida „${vm.walletName(vm.activeId)}“; o backup de cada carteira é feito separadamente.",
            "Vale per il portafoglio mostrato «${vm.walletName(vm.activeId)}» – ogni portafoglio ha il proprio backup.",
            "Dotyczy wyświetlanego portfela „${vm.walletName(vm.activeId)}” – każdy portfel ma osobną kopię.",
            "Concerne le portefeuille affiché « ${vm.walletName(vm.activeId)} » – chaque portefeuille est sauvegardé séparément."
        ),
        fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp)
    )
    val last = vm.lastLabelsBackup
    val status = when {
        vm.labelChanges > 0 -> L(
            "● Od poslední zálohy: ${vm.labelChanges} ${changesWord(vm.labelChanges)}",
            "● Since last backup: ${vm.labelChanges} ${changesWord(vm.labelChanges)}",
            "● Seit dem letzten Backup: ${vm.labelChanges} ${changesWord(vm.labelChanges)}",
            "● Desde la última copia: ${vm.labelChanges} ${changesWord(vm.labelChanges)}",
            "● Desde o último backup: ${vm.labelChanges} ${changesWord(vm.labelChanges)}",
            "● Dall'ultimo backup: ${vm.labelChanges} ${changesWord(vm.labelChanges)}",
            "● Od ostatniej kopii: ${vm.labelChanges} ${changesWord(vm.labelChanges)}",
            "● Depuis la dernière sauvegarde : ${vm.labelChanges} ${changesWord(vm.labelChanges)}"
        ) + if (last == 0L) L(" (zatím nezálohováno)", " (not backed up yet)", " (noch nicht gesichert)", " (aún sin copia de seguridad)", " (ainda sem backup)", " (non ancora salvate)", " (jeszcze bez kopii)", " (pas encore sauvegardées)") else ""
        last > 0 -> L("✔ Zálohováno ", "✔ Backed up ", "✔ Gesichert ", "✔ Copia hecha ", "✔ Backup feito ", "✔ Backup fatto ", "✔ Kopia zrobiona ", "✔ Sauvegardé ") + fmtDate(last)
        else -> null
    }
    status?.let {
        Text(
            it, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp),
            color = if (vm.labelChanges > 0) HayekOrange else androidx.compose.ui.graphics.Color(0xFF2E9E5B)
        )
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Štítky prozrazují historii, kontakty a poznámky – ven jen po silném ověření,
        // ne po pouhém odemčení PINem.
        GlassButton(
            onClick = { act.auth(vm, L("Zálohovat štítky", "Back up labels", "Labels sichern", "Copia de seguridad de etiquetas", "Backup das etiquetas", "Backup delle etichette", "Kopia etykiet", "Sauvegarder les étiquettes"), strong = true) { askExport = true } },
            Modifier.weight(1f), enabled = !vm.busy
        ) {
            Icon(Icons.Default.Upload, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Zálohovat", "Back up", "Sichern", "Hacer copia", "Fazer backup", "Fai il backup", "Zrób kopię", "Sauvegarder"))
        }
        GlassButton(
            onClick = {
                act.auth(vm, L("Načíst štítky", "Import labels", "Labels importieren", "Importar etiquetas", "Importar etiquetas", "Importa etichette", "Import etykiet", "Importer des étiquettes"), strong = true) {
                    vm.pickerOpen = true
                    openLauncher.launch(arrayOf("*/*"))
                }
            },
            Modifier.weight(1f), enabled = !vm.busy
        ) {
            Icon(Icons.Default.Download, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Načíst", "Import", "Importieren", "Importar", "Importar", "Importa", "Importuj", "Importer"))
        }
    }

    if (askExport) ExportLabelsDialog(
        count = vm.labelsForExport().size,
        onDismiss = { askExport = false },
        onConfirm = { pw ->
            askExport = false
            exportPw = pw
            val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            vm.pickerOpen = true
            saveLauncher.launch(
                (if (vm.wallets.size > 1) "hayek-stitky-${fileSafe(vm.walletName(vm.activeId))}-$day"
                else "hayek-stitky-$day") + if (pw.isEmpty()) ".jsonl" else ".hayek"
            )
        },
    )
    vm.labelsImportNeedsPassword?.let { uri ->
        PasswordDialog(
            title = L("Zašifrovaná záloha", "Encrypted backup", "Verschlüsseltes Backup", "Copia de seguridad cifrada", "Backup criptografado", "Backup cifrato", "Zaszyfrowana kopia zapasowa", "Sauvegarde chiffrée"),
            text = L(
                "Zadejte heslo, kterým jste zálohu zašifroval.",
                "Enter the password you encrypted the backup with.",
                "Gib das Passwort ein, mit dem du das Backup verschlüsselt hast.",
                "Introduce la contraseña con la que cifraste la copia.",
                "Digite a senha com a qual você criptografou o backup.",
                "Inserisci la password con cui hai cifrato il backup.",
                "Wpisz hasło, którym zaszyfrowałeś kopię.",
                "Saisissez le mot de passe avec lequel vous avez chiffré la sauvegarde."
            ),
            confirm = L("Načíst", "Import", "Importieren", "Importar", "Importar", "Importa", "Importuj", "Importer"),
            onDismiss = { vm.labelsImportNeedsPassword = null },
            onConfirm = { vm.importLabels(uri, it) },
        )
    }
}

@Composable
internal fun ExportLabelsDialog(count: Int, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var encrypt by remember { mutableStateOf(true) }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    val pwOk = !encrypt || (pw.length >= 8 && pw == pw2)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L("Zálohovat štítky", "Back up labels", "Labels sichern", "Copia de seguridad de etiquetas", "Backup das etiquetas", "Backup delle etichette", "Kopia etykiet", "Sauvegarder les étiquettes")) },
        text = {
            Column {
                Text(
                    L(
                        "Položek k uložení: $count. Soubor neobsahuje klíče, ale prozrazuje historii vašich plateb.",
                        "Items to save: $count. The file contains no keys, but reveals your payment history.",
                        "Zu speichernde Einträge: $count. Die Datei enthält keine Schlüssel, verrät aber deinen Zahlungsverlauf.",
                        "Elementos que se guardarán: $count. El archivo no contiene claves, pero revela tu historial de pagos.",
                        "Itens a salvar: $count. O arquivo não contém chaves, mas revela o seu histórico de pagamentos.",
                        "Elementi da salvare: $count. Il file non contiene chiavi, ma rivela la cronologia dei pagamenti.",
                        "Pozycje do zapisania: $count. Plik nie zawiera kluczy, ale zdradza historię płatności.",
                        "Éléments à enregistrer : $count. Le fichier ne contient aucune clé, mais révèle votre historique de paiements."
                    ),
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.clickable { encrypt = true }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(encrypt, { encrypt = true })
                    Text(L("Zašifrovat heslem (doporučeno)", "Encrypt with a password (recommended)", "Mit Passwort verschlüsseln (empfohlen)", "Cifrar con contraseña (recomendado)", "Criptografar com senha (recomendado)", "Cifra con una password (consigliato)", "Zaszyfruj hasłem (zalecane)", "Chiffrer avec un mot de passe (recommandé)"), fontSize = 14.sp)
                }
                Row(Modifier.clickable { encrypt = false }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(!encrypt, { encrypt = false })
                    Text(
                        L("Nešifrovaně – pro Sparrow a jiné peněženky", "Unencrypted – for Sparrow and other wallets", "Unverschlüsselt – für Sparrow und andere Wallets", "Sin cifrar: para Sparrow y otras billeteras", "Sem criptografia: para a Sparrow e outras carteiras", "Non cifrato – per Sparrow e altri portafogli", "Bez szyfrowania – dla Sparrow i innych portfeli", "Non chiffré – pour Sparrow et d'autres portefeuilles"),
                        fontSize = 14.sp
                    )
                }
                if (encrypt) {
                    OutlinedTextField(
                        pw, { pw = it }, label = { Text(L("Heslo (aspoň 8 znaků)", "Password (at least 8 characters)", "Passwort (mindestens 8 Zeichen)", "Contraseña (mínimo 8 caracteres)", "Senha (no mínimo 8 caracteres)", "Password (almeno 8 caratteri)", "Hasło (co najmniej 8 znaków)", "Mot de passe (au moins 8 caractères)")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        pw2, { pw2 = it }, label = { Text(L("Heslo znovu", "Password again", "Passwort wiederholen", "Repite la contraseña", "Repita a senha", "Ripeti la password", "Powtórz hasło", "Mot de passe à nouveau")) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = pw2.isNotEmpty() && pw != pw2, modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        L(
                            "Heslo si zapamatujte – bez něj zálohu nikdo neotevře, ani vy.",
                            "Remember the password – without it nobody can open the backup, not even you.",
                            "Merke dir das Passwort – ohne es kann niemand das Backup öffnen, auch du nicht.",
                            "Recuerda la contraseña: sin ella nadie puede abrir la copia, ni siquiera tú.",
                            "Lembre-se da senha: sem ela ninguém consegue abrir o backup, nem mesmo você.",
                            "Ricorda la password – senza di essa nessuno può aprire il backup, nemmeno tu.",
                            "Zapamiętaj hasło – bez niego nikt nie otworzy kopii, nawet ty.",
                            "Retenez le mot de passe – sans lui, personne ne peut ouvrir la sauvegarde, pas même vous."
                        ),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(if (encrypt) pw else "") }, enabled = pwOk && count > 0) {
                Text(L("Vybrat místo uložení", "Choose where to save", "Speicherort wählen", "Elegir dónde guardar", "Escolher onde salvar", "Scegli dove salvare", "Wybierz, gdzie zapisać", "Choisir où enregistrer"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler")) } },
    )
}

@Composable
private fun PasswordDialog(
    title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit
) {
    var pw by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(text, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    pw, { pw = it }, label = { Text(L("Heslo", "Password", "Passwort", "Contraseña", "Senha", "Password", "Hasło", "Mot de passe")) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(pw) }, enabled = pw.isNotEmpty()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler")) } },
    )
}

fun changesWord(n: Int) = when {
    n == 1 -> L("změna", "change", "Änderung", "cambio", "alteração", "modifica", "zmiana", "modification")
    n in 2..4 -> L("změny", "changes", "Änderungen", "cambios", "alterações", "modifiche", "zmiany", "modifications")
    else -> L("změn", "changes", "Änderungen", "cambios", "alterações", "modifiche", "zmian", "modifications")
}

/** Po obnově ze slov: nabídka načíst zálohu štítků. */
@Composable
fun OfferLabelsImportDialog(vm: WalletViewModel) {
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLabels(uri) else vm.offerLabelsImport = false
    }
    if (vm.labelsImportNeedsPassword == null) AlertDialog(
        onDismissRequest = { vm.offerLabelsImport = false },
        icon = { Icon(Icons.Default.Download, null) },
        title = { Text(L("Peněženka obnovena ✔", "Wallet restored ✔", "Wallet wiederhergestellt ✔", "Billetera restaurada ✔", "Carteira restaurada ✔", "Portafoglio ripristinato ✔", "Portfel odtworzony ✔", "Portefeuille restauré ✔")) },
        text = {
            Text(
                L(
                    "Máte zálohu štítků (poznámky, značky Bez KYC / KYC, zmrazené mince)? Načtěte ji teď. ",
                    "Do you have a label backup (notes, No-KYC / KYC tags, frozen coins)? Import it now. ",
                    "Hast du ein Label-Backup (Notizen, No-KYC-/KYC-Markierungen, eingefrorene Coins)? Importiere es jetzt. ",
                    "¿Tienes una copia de seguridad de etiquetas (notas, etiquetas Sin KYC / KYC, monedas congeladas)? Impórtala ahora. ",
                    "Você tem um backup das etiquetas (notas, etiquetas Sem KYC / KYC, moedas congeladas)? Importe-o agora. ",
                    "Hai un backup delle etichette (note, etichette Senza KYC / KYC, monete congelate)? Importalo ora. ",
                    "Masz kopię etykiet (notatki, oznaczenia Bez KYC / KYC, zamrożone monety)? Zaimportuj ją teraz. ",
                    "Avez-vous une sauvegarde des étiquettes (notes, étiquettes Sans KYC / KYC, pièces gelées) ? Importez-la maintenant. "
                ) +
                    L(
                        "Později to jde i v Nastavení → Štítky a poznámky.",
                        "You can also do it later in Settings → Labels and notes.",
                        "Das geht auch später unter Einstellungen → Labels und Notizen.",
                        "También puedes hacerlo más tarde en Ajustes → Etiquetas y notas.",
                        "Você também pode fazer isso depois em Configurações → Etiquetas e notas.",
                        "Puoi farlo anche più tardi in Impostazioni → Etichette e note.",
                        "Możesz to zrobić też później w Ustawienia → Etykiety i notatki.",
                        "Vous pouvez aussi le faire plus tard dans Réglages → Étiquettes et notes."
                    ),
                fontSize = 14.sp
            )
        },
        confirmButton = {
            TextButton(onClick = {
                vm.pickerOpen = true
                openLauncher.launch(arrayOf("*/*"))
            }) { Text(L("Načíst zálohu", "Import backup", "Backup importieren", "Importar copia", "Importar backup", "Importa backup", "Importuj kopię", "Importer la sauvegarde")) }
        },
        dismissButton = {
            TextButton(onClick = { vm.offerLabelsImport = false }) { Text(L("Nemám / teď ne", "I don't have one / not now", "Habe ich nicht / nicht jetzt", "No tengo / ahora no", "Não tenho / agora não", "Non ce l'ho / non ora", "Nie mam / nie teraz", "Je n'en ai pas / pas maintenant")) }
        },
    )
    vm.labelsImportNeedsPassword?.let { uri ->
        PasswordDialog(
            L("Zašifrovaná záloha", "Encrypted backup", "Verschlüsseltes Backup", "Copia de seguridad cifrada", "Backup criptografado", "Backup cifrato", "Zaszyfrowana kopia zapasowa", "Sauvegarde chiffrée"),
            L("Zadejte heslo, kterým jste zálohu zašifroval.", "Enter the password you encrypted the backup with.", "Gib das Passwort ein, mit dem du das Backup verschlüsselt hast.", "Introduce la contraseña con la que cifraste la copia.", "Digite a senha com a qual você criptografou o backup.", "Inserisci la password con cui hai cifrato il backup.", "Wpisz hasło, którym zaszyfrowałeś kopię.", "Saisissez le mot de passe avec lequel vous avez chiffré la sauvegarde."),
            L("Načíst", "Import", "Importieren", "Importar", "Importar", "Importa", "Importuj", "Importer"),
            onDismiss = { vm.labelsImportNeedsPassword = null }, onConfirm = { vm.importLabels(uri, it) }
        )
    }
}

/** Nastavení → upozornění na příchozí platby. */
@Composable
fun NotifySection(vm: WalletViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setNotify(true)
        else vm.message = L(
            "Bez povolení oznámení nemůže aplikace upozorňovat. Povolíte ho v Nastavení telefonu → Aplikace → Hayek Wallet → Oznámení.",
            "Without notification permission the app can't alert you. Allow it in phone Settings → Apps → Hayek Wallet → Notifications.",
            "Ohne Benachrichtigungsberechtigung kann dich die App nicht informieren. Erlaube sie in den Telefoneinstellungen → Apps → Hayek Wallet → Benachrichtigungen.",
            "Sin permiso de notificaciones la app no puede avisarte. Permítelo en Ajustes del teléfono → Aplicaciones → Hayek Wallet → Notificaciones.",
            "Sem a permissão de notificações o app não consegue avisar você. Permita em Configurações do telefone → Apps → Hayek Wallet → Notificações.",
            "Senza il permesso per le notifiche l'app non può avvisarti. Consentilo in Impostazioni del telefono → App → Hayek Wallet → Notifiche.",
            "Bez zgody na powiadomienia aplikacja nie może cię ostrzec. Zezwól na nie w Ustawieniach telefonu → Aplikacje → Hayek Wallet → Powiadomienia.",
            "Sans l'autorisation des notifications, l'appli ne peut pas vous avertir. Autorisez-la dans Réglages du téléphone → Applications → Hayek Wallet → Notifications."
        )
    }
    Text(L("Upozornění na platby", "Payment alerts", "Zahlungsbenachrichtigungen", "Avisos de pagos", "Alertas de pagamento", "Avvisi di pagamento", "Powiadomienia o płatnościach", "Alertes de paiement"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            L(
                "Dát vědět, když přijdou bitcoiny – i když je aplikace zavřená. Telefon se asi každých 15 minut podívá na váš uzel ",
                "Let me know when bitcoin arrives – even when the app is closed. About every 15 minutes the phone checks your node ",
                "Sag mir Bescheid, wenn Bitcoin ankommen – auch bei geschlossener App. Etwa alle 15 Minuten fragt das Telefon deine Node ab ",
                "Avísame cuando llegue bitcoin, incluso con la app cerrada. Aproximadamente cada 15 minutos el teléfono consulta tu nodo ",
                "Avise-me quando chegar bitcoin, mesmo com o app fechado. A cada 15 minutos, aproximadamente, o telefone consulta o seu nó ",
                "Avvisami quando arrivano bitcoin – anche ad app chiusa. Circa ogni 15 minuti il telefono interroga il tuo nodo ",
                "Daj znać, gdy przyjdą bitcoiny – nawet przy zamkniętej aplikacji. Mniej więcej co 15 minut telefon pyta twój węzeł ",
                "Prévenez-moi quand des bitcoins arrivent – même appli fermée. Environ toutes les 15 minutes, le téléphone interroge votre nœud "
            ) +
                L(
                    "(jen veřejná data, bez klíčů). Mimo domov jen se zapnutou VPN.",
                    "(public data only, no keys). Away from home only with VPN on.",
                    "(nur öffentliche Daten, keine Schlüssel). Unterwegs nur mit eingeschaltetem VPN.",
                    "(solo datos públicos, sin claves). Fuera de casa solo con la VPN activada.",
                    "(apenas dados públicos, sem chaves). Fora de casa, só com a VPN ligada.",
                    "(solo dati pubblici, nessuna chiave). Fuori casa solo con VPN attiva.",
                    "(tylko dane publiczne, bez kluczy). Poza domem tylko z włączonym VPN.",
                    "(données publiques uniquement, aucune clé). Hors de chez vous, seulement avec le VPN activé."
                ),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Switch(checked = vm.notifyEnabled, enabled = !vm.busy, onCheckedChange = { on ->
            if (on && android.os.Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            else vm.setNotify(on)
        })
    }
}

/** Název peněženky do jména souboru (bez diakritiky a zvláštních znaků). */
fun fileSafe(name: String): String =
    java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "penezenka" }
