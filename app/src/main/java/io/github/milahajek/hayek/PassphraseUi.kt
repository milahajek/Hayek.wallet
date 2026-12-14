package io.github.milahajek.hayek

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Srozumitelné vysvětlení hesla navíc (passphrase). */
@Composable
fun PassphraseInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Key, null) },
        title = { Text(L("Co je heslo navíc (passphrase)?", "What is a passphrase?", "Was ist eine Passphrase?", "¿Qué es una passphrase?", "O que é uma passphrase?", "Che cos'è una passphrase?", "Czym jest passphrase?", "Qu'est-ce qu'une phrase secrète ?")) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    L(
                        "Je to „25. slovo“, které si vymyslíte sami. Slova + heslo dohromady tvoří ÚPLNĚ JINOU peněženku než samotná slova.",
                        "It's a „25th word“ you make up yourself. Words + passphrase together make a COMPLETELY DIFFERENT wallet than the words alone.",
                        "Sie ist ein „25. Wort“, das du dir selbst ausdenkst. Wörter + Passphrase ergeben zusammen eine VÖLLIG ANDERE Wallet als die Wörter allein.",
                        "Es una „palabra n.º 25“ que te inventas tú. Las palabras + la passphrase juntas forman una billetera COMPLETAMENTE DISTINTA a la de las palabras solas.",
                        "É uma „25ª palavra“ que você mesmo inventa. As palavras + a passphrase juntas formam uma carteira COMPLETAMENTE DIFERENTE daquela das palavras sozinhas.",
                        "È una «25ª parola» che inventi tu. Parole + passphrase insieme formano un portafoglio COMPLETAMENTE DIVERSO rispetto alle sole parole.",
                        "To „25. słowo”, które wymyślasz sam. Słowa + passphrase razem tworzą CAŁKIEM INNY portfel niż same słowa.",
                        "C'est un « 25e mot » que vous inventez vous-même. Mots + phrase secrète forment ensemble un portefeuille COMPLÈTEMENT DIFFÉRENT de celui des mots seuls."
                    ),
                    fontWeight = FontWeight.SemiBold
                )
                Text(L("✔ K čemu je dobré", "✔ What it's good for", "✔ Wozu sie gut ist", "✔ Para qué sirve", "✔ Para que serve", "✔ A cosa serve", "✔ Do czego służy", "✔ À quoi ça sert"), fontWeight = FontWeight.Bold)
                Text(
                    L(
                        "• Kdo najde nebo vyfotí váš papír se slovy, bez hesla nic nevezme.\n• „Návnada“: slova bez hesla otevřou jinou peněženku – můžete v ní nechat malou částku pro případ, že vás někdo donutí slova vydat.",
                        "• Whoever finds or photographs your paper with the words can't take anything without the passphrase.\n• „Decoy“: the words without the passphrase open a different wallet – you can keep a small amount there in case someone forces you to give up the words.",
                        "• Wer dein Papier mit den Wörtern findet oder fotografiert, kann ohne die Passphrase nichts nehmen.\n• „Köder“: Die Wörter ohne Passphrase öffnen eine andere Wallet – dort kannst du einen kleinen Betrag halten, falls dich jemand zwingt, die Wörter herauszugeben.",
                        "• Quien encuentre o fotografíe tu papel con las palabras no podrá llevarse nada sin la passphrase.\n• „Señuelo“: las palabras sin la passphrase abren otra billetera; puedes dejar allí una cantidad pequeña por si alguien te obliga a entregar las palabras.",
                        "• Quem encontrar ou fotografar o seu papel com as palavras não consegue levar nada sem a passphrase.\n• „Isca“: as palavras sem a passphrase abrem outra carteira; você pode deixar ali um valor pequeno caso alguém force você a entregar as palavras.",
                        "• Chi trova o fotografa il tuo foglio con le parole non può prendere nulla senza la passphrase.\n• «Esca»: le parole senza passphrase aprono un altro portafoglio – puoi tenerci una piccola somma nel caso qualcuno ti costringa a consegnare le parole.",
                        "• Kto znajdzie lub sfotografuje twoją kartkę ze słowami, bez passphrase niczego nie zabierze.\n• „Przynęta”: słowa bez passphrase otwierają inny portfel – możesz trzymać w nim niewielką kwotę na wypadek, gdyby ktoś zmusił cię do wydania słów.",
                        "• Quiconque trouve ou photographie votre feuille avec les mots ne peut rien prendre sans la phrase secrète.\n• « Leurre » : les mots sans la phrase secrète ouvrent un autre portefeuille – vous pouvez y garder une petite somme au cas où quelqu'un vous forcerait à livrer les mots."
                    ),
                    fontSize = 14.sp
                )
                Text(L("⚠ Riziko", "⚠ The risk", "⚠ Das Risiko", "⚠ El riesgo", "⚠ O risco", "⚠ Il rischio", "⚠ Ryzyko", "⚠ Le risque"), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                Text(
                    L(
                        "• Když heslo zapomenete, peníze jsou NENÁVRATNĚ pryč. Nikdo je neobnoví – ani autor aplikace, ani nikdo jiný.\n• Záleží na každém znaku: velká/malá písmena, mezery, diakritika. Heslo s překlepem neukáže chybu – otevře jinou, prázdnou peněženku.",
                        "• If you forget the passphrase, the money is gone FOREVER. Nobody can recover it – not the app's author, not anyone.\n• Every character matters: upper/lower case, spaces, accents. A passphrase with a typo shows no error – it opens a different, empty wallet.",
                        "• Vergisst du die Passphrase, ist das Geld FÜR IMMER weg. Niemand kann es wiederherstellen – nicht der Autor der App, niemand.\n• Jedes Zeichen zählt: Groß-/Kleinschreibung, Leerzeichen, Akzente. Eine Passphrase mit Tippfehler zeigt keinen Fehler – sie öffnet eine andere, leere Wallet.",
                        "• Si olvidas la passphrase, el dinero se pierde PARA SIEMPRE. Nadie puede recuperarlo: ni el autor de la app ni nadie.\n• Cada carácter cuenta: mayúsculas y minúsculas, espacios, acentos. Una passphrase con una errata no muestra ningún error: abre otra billetera, vacía.",
                        "• Se você esquecer a passphrase, o dinheiro está perdido PARA SEMPRE. Ninguém consegue recuperá-lo: nem o autor do app, nem ninguém.\n• Cada caractere importa: maiúsculas e minúsculas, espaços, acentos. Uma passphrase com erro de digitação não mostra erro nenhum: ela abre outra carteira, vazia.",
                        "• Se dimentichi la passphrase, il denaro è perso PER SEMPRE. Nessuno può recuperarlo – né l'autore dell'app né nessun altro.\n• Conta ogni carattere: maiuscole/minuscole, spazi, accenti. Una passphrase con un errore non dà alcun errore – apre un altro portafoglio, vuoto.",
                        "• Jeśli zapomnisz passphrase, pieniądze przepadną NA ZAWSZE. Nikt ich nie odzyska – ani autor aplikacji, ani nikt inny.\n• Liczy się każdy znak: wielkie/małe litery, spacje, znaki diakrytyczne. Passphrase z literówką nie pokazuje błędu – otwiera inny, pusty portfel.",
                        "• Si vous oubliez la phrase secrète, l'argent est perdu POUR TOUJOURS. Personne ne peut le récupérer – ni l'auteur de l'appli, ni personne.\n• Chaque caractère compte : majuscules/minuscules, espaces, accents. Une phrase secrète avec une faute n'affiche aucune erreur – elle ouvre un autre portefeuille, vide."
                    ),
                    fontSize = 14.sp
                )
                Text(L("📝 Jak na to", "📝 How to do it", "📝 So geht's", "📝 Cómo hacerlo", "📝 Como fazer", "📝 Come fare", "📝 Jak to zrobić", "📝 Comment faire"), fontWeight = FontWeight.Bold)
                Text(
                    L(
                        "• Heslo si zapište a uložte JINDE než slova (jinak ztrácí smysl).\n• Zapište si i „otisk peněženky“ (8 znaků), který vám aplikace ukáže – podle něj při obnově poznáte, že heslo sedí.\n• V telefonu se heslo uloží zašifrované spolu se slovy, takže ho nebudete psát při každém otevření. Chrání hlavně papírovou zálohu, ne telefon.\n• Při obnově (i v jiné aplikaci – Sparrow, Coldcard…) zadáte stejná slova a stejné heslo.",
                        "• Write the passphrase down and keep it SOMEWHERE ELSE than the words (otherwise it's pointless).\n• Also write down the „wallet fingerprint“ (8 characters) the app shows you – it tells you the passphrase is right when restoring.\n• On the phone the passphrase is stored encrypted together with the words, so you won't type it every time. It mainly protects the paper backup, not the phone.\n• When restoring (also in another app – Sparrow, Coldcard…) enter the same words and the same passphrase.",
                        "• Schreibe die Passphrase auf und bewahre sie WOANDERS auf als die Wörter (sonst ist sie sinnlos).\n• Schreibe auch den „Wallet-Fingerabdruck“ (8 Zeichen) auf, den dir die App zeigt – daran erkennst du beim Wiederherstellen, dass die Passphrase stimmt.\n• Auf dem Telefon wird die Passphrase verschlüsselt zusammen mit den Wörtern gespeichert, du tippst sie also nicht jedes Mal. Sie schützt vor allem das Papier-Backup, nicht das Telefon.\n• Gib beim Wiederherstellen (auch in einer anderen App – Sparrow, Coldcard…) dieselben Wörter und dieselbe Passphrase ein.",
                        "• Anota la passphrase y guárdala EN OTRO LUGAR que las palabras (si no, no sirve de nada).\n• Anota también la „huella de la billetera“ (8 caracteres) que te muestra la app: al restaurar te indica que la passphrase es correcta.\n• En el teléfono la passphrase se guarda cifrada junto con las palabras, así que no la escribirás cada vez. Protege sobre todo la copia en papel, no el teléfono.\n• Al restaurar (también en otra app: Sparrow, Coldcard…) introduce las mismas palabras y la misma passphrase.",
                        "• Anote a passphrase e guarde-a EM OUTRO LUGAR, longe das palavras (senão não adianta).\n• Anote também a „impressão digital da carteira“ (8 caracteres) que o app mostra: ao restaurar, ela indica que a passphrase está certa.\n• No telefone, a passphrase fica guardada criptografada junto com as palavras, então você não vai digitá-la toda vez. Ela protege principalmente o backup em papel, não o telefone.\n• Ao restaurar (também em outro app: Sparrow, Coldcard…) digite as mesmas palavras e a mesma passphrase.",
                        "• Scrivi la passphrase e conservala ALTROVE rispetto alle parole (altrimenti non ha senso).\n• Annota anche l'«impronta del portafoglio» (8 caratteri) che l'app ti mostra – al ripristino ti dice che la passphrase è giusta.\n• Sul telefono la passphrase è salvata cifrata insieme alle parole, quindi non la digiterai ogni volta. Protegge soprattutto il backup su carta, non il telefono.\n• Al ripristino (anche in un'altra app – Sparrow, Coldcard…) inserisci le stesse parole e la stessa passphrase.",
                        "• Zapisz passphrase i przechowuj ją GDZIE INDZIEJ niż słowa (inaczej nie ma to sensu).\n• Zapisz też „odcisk portfela” (8 znaków), który pokaże aplikacja – przy odtwarzaniu powie ci, że passphrase jest poprawna.\n• W telefonie passphrase jest zapisana zaszyfrowana razem ze słowami, więc nie będziesz jej wpisywać za każdym razem. Chroni głównie papierową kopię, nie telefon.\n• Przy odtwarzaniu (także w innej aplikacji – Sparrow, Coldcard…) wpisz te same słowa i tę samą passphrase.",
                        "• Notez la phrase secrète et gardez-la AILLEURS que les mots (sinon cela ne sert à rien).\n• Notez aussi l'« empreinte du portefeuille » (8 caractères) affichée par l'appli – lors d'une restauration, elle vous indique que la phrase secrète est correcte.\n• Sur le téléphone, la phrase secrète est enregistrée chiffrée avec les mots, vous n'aurez donc pas à la taper à chaque fois. Elle protège surtout la sauvegarde papier, pas le téléphone.\n• Lors d'une restauration (aussi dans une autre appli – Sparrow, Coldcard…), saisissez les mêmes mots et la même phrase secrète."
                    ),
                    fontSize = 14.sp
                )
                Text(
                    L(
                        "Nejste si jistí? Heslo nepřidávejte – peněženka je bezpečná i bez něj.",
                        "Not sure? Don't add a passphrase – the wallet is secure without it too.",
                        "Unsicher? Füge keine Passphrase hinzu – die Wallet ist auch ohne sie sicher.",
                        "¿No lo tienes claro? No añadas passphrase: la billetera también es segura sin ella.",
                        "Em dúvida? Não adicione passphrase: a carteira também é segura sem ela.",
                        "Non sei sicuro? Non aggiungere la passphrase – il portafoglio è sicuro anche senza.",
                        "Nie masz pewności? Nie dodawaj passphrase – portfel jest bezpieczny i bez niej.",
                        "Pas sûr ? N'ajoutez pas de phrase secrète – le portefeuille est sûr sans elle aussi."
                    ),
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(L("Rozumím", "Got it", "Verstanden", "Entendido", "Entendi", "Ho capito", "Rozumiem", "Compris")) } }
    )
}

@Composable
private fun SecretField(
    value: String, onChange: (String) -> Unit, label: String, show: Boolean, onToggle: () -> Unit
) {
    OutlinedTextField(
        value = value, onValueChange = { if (it.length <= Passphrase.MAX + 5) onChange(it) }, label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password
        ),
        trailingIcon = {
            IconButton(onClick = onToggle) {
                Icon(
                    if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    if (show) L("Skrýt", "Hide", "Verbergen", "Ocultar", "Ocultar", "Nascondi", "Ukryj", "Masquer") else L("Zobrazit", "Show", "Anzeigen", "Mostrar", "Mostrar", "Mostra", "Pokaż", "Afficher")
                )
            }
        },
        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
    )
}

/**
 * Volitelné heslo navíc. Vrací přes [onResult] platné heslo, prázdný řetězec = bez hesla, null = rozpracované/neplatné.
 * [confirm] = zadat dvakrát a potvrdit zápis (nová peněženka); při obnově stačí jednou.
 */
@Composable
fun PassphraseSection(confirm: Boolean, preview: String? = null, onResult: (String?) -> Unit) {
    var on by remember { mutableStateOf(preview != null) }
    var p1 by remember { mutableStateOf(preview ?: "") }
    var p2 by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var written by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    if (info) PassphraseInfoDialog { info = false }

    val problem = if (on) Passphrase.problem(p1) else null
    val mismatch = on && confirm && p2.isNotEmpty() && p1 != p2
    val result: String? = when {
        !on -> ""
        problem != null -> null
        confirm && (p1 != p2 || !written) -> null
        else -> p1
    }
    LaunchedEffect(result) { onResult(result) }

    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable {
                    on = !on
                    if (!on) {
                        p1 = ""
                        p2 = ""
                        written = false
                    }
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Switch(checked = on, onCheckedChange = {
                    on = it
                    if (!it) {
                        p1 = ""
                        p2 = ""
                        written = false
                    }
                })
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(L("Heslo navíc (passphrase)", "Passphrase", "Passphrase", "Passphrase", "Passphrase", "Passphrase", "Passphrase", "Phrase secrète"), fontWeight = FontWeight.SemiBold)
                    Text(
                        L("Volitelné, pro pokročilé", "Optional, for advanced users", "Optional, für Fortgeschrittene", "Opcional, para usuarios avanzados", "Opcional, para usuários avançados", "Facoltativa, per utenti esperti", "Opcjonalnie, dla zaawansowanych", "Facultative, pour utilisateurs avancés"),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { info = true }) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, L("Co to je?", "What is it?", "Was ist das?", "¿Qué es?", "O que é isso?", "Che cos'è?", "Co to jest?", "Qu'est-ce que c'est ?"))
                }
            }
            if (on) {
                Spacer(Modifier.height(6.dp))
                Text(
                    L(
                        "Zapomenuté heslo = ztracené peníze. Překlep = jiná, prázdná peněženka.",
                        "Forgotten passphrase = lost money. A typo = a different, empty wallet.",
                        "Vergessene Passphrase = verlorenes Geld. Ein Tippfehler = eine andere, leere Wallet.",
                        "Passphrase olvidada = dinero perdido. Una errata = otra billetera, vacía.",
                        "Passphrase esquecida = dinheiro perdido. Um erro de digitação = outra carteira, vazia.",
                        "Passphrase dimenticata = denaro perso. Un errore di battitura = un altro portafoglio, vuoto.",
                        "Zapomniana passphrase = stracone pieniądze. Literówka = inny, pusty portfel.",
                        "Phrase secrète oubliée = argent perdu. Une faute de frappe = un autre portefeuille, vide."
                    ),
                    color = MaterialTheme.colorScheme.error, fontSize = 13.sp, fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(8.dp))
                SecretField(p1, { p1 = it }, L("Heslo", "Passphrase", "Passphrase", "Passphrase", "Passphrase", "Passphrase", "Passphrase", "Phrase secrète"), show) { show = !show }
                if (confirm) {
                    Spacer(Modifier.height(6.dp))
                    SecretField(p2, { p2 = it }, L("Heslo znovu", "Passphrase again", "Passphrase wiederholen", "Repite la passphrase", "Repita a passphrase", "Ripeti la passphrase", "Powtórz passphrase", "Phrase secrète à nouveau"), show) { show = !show }
                }
                val note = when {
                    p1.isNotEmpty() && problem != null -> problem
                    mismatch -> L("Hesla se neshodují.", "The passphrases don't match.", "Die Passphrasen stimmen nicht überein.", "Las passphrases no coinciden.", "As passphrases não conferem.", "Le passphrase non coincidono.", "Passphrase się nie zgadzają.", "Les phrases secrètes ne correspondent pas.")
                    p1.isNotEmpty() -> Passphrase.warning(p1)
                    else -> null
                }
                note?.let {
                    Text(
                        it, fontSize = 13.sp,
                        color = if (problem != null || mismatch) MaterialTheme.colorScheme.error else HayekOrange,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (confirm) Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp).clickable { written = !written },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(written, { written = it })
                    Text(
                        L(
                            "Heslo mám zapsané na papíře, uložené jinde než slova",
                            "I have the passphrase written on paper, stored apart from the words",
                            "Ich habe die Passphrase auf Papier, getrennt von den Wörtern aufbewahrt",
                            "Tengo la passphrase escrita en papel, guardada aparte de las palabras",
                            "Tenho a passphrase escrita em papel, guardada separada das palavras",
                            "Ho la passphrase scritta su carta, conservata separata dalle parole",
                            "Mam passphrase zapisaną na papierze, przechowywaną osobno od słów",
                            "J'ai noté la phrase secrète sur papier, conservée à part des mots"
                        ),
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
