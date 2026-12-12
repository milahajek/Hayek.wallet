package io.github.milahajek.hayek

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity

// ---------------- Zámek ----------------

@Composable
fun LockedScreen(vm: WalletViewModel, act: FragmentActivity) {
    LaunchedEffect(Unit) { act.auth(vm, L("Odemknout peněženku", "Unlock wallet", "Wallet entsperren", "Desbloquear billetera", "Desbloquear carteira")) { vm.unlocked() } }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(96.dp))
        Spacer(Modifier.height(16.dp))
        Text(L("Peněženka je zamčená", "The wallet is locked", "Die Wallet ist gesperrt", "La billetera está bloqueada", "A carteira está bloqueada"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(24.dp))
        HayekButton(
            onClick = { act.auth(vm, L("Odemknout peněženku", "Unlock wallet", "Wallet entsperren", "Desbloquear billetera", "Desbloquear carteira")) { vm.unlocked() } },
            enabled = !vm.busy, modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Default.Fingerprint, null)
            Spacer(Modifier.width(8.dp))
            Text(L("Odemknout", "Unlock", "Entsperren", "Desbloquear", "Desbloquear"))
        }
        if (vm.keyLost) {
            var confirm by remember { mutableStateOf(false) }
            Spacer(Modifier.height(16.dp))
            GlassButton(
                onClick = { confirm = true }, Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(L("Smazat z telefonu a obnovit ze slov", "Delete from phone and restore from words", "Vom Telefon löschen und aus Wörtern wiederherstellen", "Eliminar del teléfono y restaurar con las palabras", "Excluir do telefone e restaurar com as palavras"))
            }
            if (confirm) AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text(L("Smazat peněženky z telefonu?", "Delete the wallets from the phone?", "Wallets vom Telefon löschen?", "¿Eliminar las billeteras del teléfono?", "Excluir as carteiras do telefone?")) },
                text = {
                    Text(
                        L(
                            "Uložená data už nejde otevřít. Peníze zůstávají na vašich slovech – po smazání peněženku obnovíte volbou „Obnovit ze slov“. Ztratí se poznámky, kontakty a štítky, které nemáte zálohované.",
                            "The stored data can no longer be opened. Your money stays on your words – after deleting, restore the wallet with „Restore from words“. Notes, contacts and labels you haven't backed up will be lost.",
                            "Die gespeicherten Daten lassen sich nicht mehr öffnen. Dein Geld hängt an deinen Wörtern – stelle die Wallet nach dem Löschen mit „Aus Wörtern wiederherstellen“ wieder her. Notizen, Kontakte und Labels, die du nicht gesichert hast, gehen verloren.",
                            "Los datos guardados ya no se pueden abrir. Tu dinero sigue en tus palabras: después de eliminar, restaura la billetera con „Restaurar con palabras“. Las notas, los contactos y las etiquetas de los que no tengas copia se perderán.",
                            "Os dados salvos não podem mais ser abertos. O seu dinheiro continua nas suas palavras: depois de excluir, restaure a carteira com „Restaurar com palavras“. Notas, contatos e etiquetas sem backup serão perdidos."
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirm = false
                            act.auth(vm, L("Smazat peněženky", "Delete wallets", "Wallets löschen", "Eliminar billeteras", "Excluir carteiras")) { vm.wipeAfterKeyLoss() }
                        }
                    ) { Text(L("Smazat", "Delete", "Löschen", "Eliminar", "Excluir")) }
                },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar")) } },
            )
        }
    }
}

// ---------------- Založení ----------------

@Composable
fun WelcomeScreen(vm: WalletViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(112.dp))
        Spacer(Modifier.height(12.dp))
        Text(buildAnnotatedString {
            withStyle(SpanStyle(color = HayekOrange, fontWeight = FontWeight.ExtraBold)) { append("Hayek") }
            withStyle(SpanStyle(fontWeight = FontWeight.Light)) { append(" Wallet") }
        }, fontSize = 30.sp)
        Spacer(Modifier.height(8.dp))
        if (vm.adding) {
            Text(L("Přidat další peněženku", "Add another wallet", "Weitere Wallet hinzufügen", "Añadir otra billetera", "Adicionar outra carteira"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                L(
                    "Kapesní peněženka: nová z kostek nebo obnova ze slov – klíče budou v telefonu.\nChlaďák (úspory na Coldcardu): „Jen sledovat“ a načtěte veřejný klíč z Coldcardu přes NFC – klíče zůstanou na Coldcardu, telefon jen připravuje platby k podpisu.",
                    "Pocket wallet: new from dice or restore from words – the keys will be on the phone.\nCold storage (savings on a Coldcard): „Watch-only“ and load the public key from your Coldcard via NFC – the keys stay on the Coldcard, the phone only prepares payments for signing.",
                    "Wallet für unterwegs: neu aus Würfeln oder aus Wörtern wiederherstellen – die Schlüssel liegen auf dem Telefon.\nCold Storage (Ersparnisse auf einer Coldcard): „Watch-only“ wählen und den öffentlichen Schlüssel per NFC von deiner Coldcard laden – die Schlüssel bleiben auf der Coldcard, das Telefon bereitet nur Zahlungen zum Signieren vor.",
                    "Billetera de bolsillo: nueva con dados o restaurada con palabras; las claves estarán en el teléfono.\nAlmacenamiento en frío (ahorros en una Coldcard): „Solo lectura“ y carga la clave pública de tu Coldcard por NFC; las claves se quedan en la Coldcard y el teléfono solo prepara los pagos para firmarlos.",
                    "Carteira de bolso: nova a partir de dados ou restaurada com palavras; as chaves ficarão no telefone.\nArmazenamento a frio (economias em uma Coldcard): „Somente leitura“ e carregue a chave pública da sua Coldcard por NFC; as chaves ficam na Coldcard e o telefone só prepara os pagamentos para assinatura."
                ),
                textAlign = TextAlign.Center, fontSize = 14.sp
            )
        } else Text(
            L(
                "Pracuje se skutečnými bitcoiny. Připojuje se jen tam, kam ji sami pošlete – k vašemu uzlu, nebo k veřejnému serveru, který si vyberete. Používejte ji jen na malé částky.",
                "It works with real bitcoin. It connects only where you send it – to your own node, or to a public server you choose. Use it only for small amounts.",
                "Sie arbeitet mit echten Bitcoin. Sie verbindet sich nur dorthin, wohin du sie schickst – zu deiner eigenen Node oder zu einem öffentlichen Server deiner Wahl. Verwende sie nur für kleine Beträge.",
                "Funciona con bitcoin real. Solo se conecta a donde tú la envíes: a tu propio nodo o a un servidor público que elijas. Úsala solo para cantidades pequeñas.",
                "Funciona com bitcoin de verdade. Só se conecta aonde você mandar: ao seu próprio nó ou a um servidor público que você escolher. Use apenas para valores pequenos."
            ),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
        HayekButton(onClick = { vm.startDice() }, Modifier.fillMaxWidth().height(56.dp)) {
            Icon(Icons.Default.Casino, null)
            Spacer(Modifier.width(8.dp))
            Text(L("Nová peněženka z hodů kostkou", "New wallet from dice rolls", "Neue Wallet aus Würfelwürfen", "Nueva billetera con tiradas de dados", "Nova carteira com jogadas de dados"))
        }
        Spacer(Modifier.height(12.dp))
        GlassButton(onClick = { vm.screen = Screen.Restore }, Modifier.fillMaxWidth().height(52.dp)) {
            Text(L("Obnovit z 24 (12) slov", "Restore from 24 (12) words", "Aus 24 (12) Wörtern wiederherstellen", "Restaurar con 24 (12) palabras", "Restaurar com 24 (12) palavras"))
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { vm.screen = Screen.WatchImport }, Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Visibility, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Jen sledovat peněženku (zpub / deskriptor)", "Watch-only wallet (zpub / descriptor)", "Watch-only-Wallet (zpub / Deskriptor)", "Billetera de solo lectura (zpub / descriptor)", "Carteira somente leitura (zpub / descritor)"))
        }
        if (vm.adding) TextButton(onClick = { vm.cancelAddWallet() }, Modifier.fillMaxWidth()) {
            Text(L("Zpět do peněženky", "Back to wallet", "Zurück zur Wallet", "Volver a la billetera", "Voltar para a carteira"))
        }
        else TextButton(onClick = { vm.screen = Screen.Intro(Screen.Welcome) }, Modifier.fillMaxWidth()) {
            Icon(Icons.Default.School, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Průvodce – proč kostky a jak na to", "Guide – why dice and how it works", "Anleitung – warum Würfel und wie es funktioniert", "Guía: por qué dados y cómo funciona", "Guia: por que dados e como funciona"))
        }
        Spacer(Modifier.height(12.dp))
        if (!vm.adding) {
            if (vm.serverUrl.isBlank()) TextButton(onClick = { vm.screen = Screen.ServerSetup }) {
                Text(L("Server zatím není nastaven – nastavit", "No server set yet – set it up", "Noch kein Server eingestellt – jetzt einrichten", "Aún no hay servidor configurado: configúralo", "Nenhum servidor configurado ainda: configure"))
            }
            else Text(
                L("Server: ${vm.serverUrl}", "Server: ${vm.serverUrl}", "Server: ${vm.serverUrl}", "Servidor: ${vm.serverUrl}", "Servidor: ${vm.serverUrl}") +
                    if (isPublicServer(vm.serverUrl)) L(" (veřejný)", " (public)", " (öffentlich)", " (público)", " (público)") else "",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun DiceFace(n: Int, onClick: () -> Unit, modifier: Modifier) {
    val dots = when (n) {
        1 -> listOf(4)
        2 -> listOf(0, 8)
        3 -> listOf(0, 4, 8)
        4 -> listOf(0, 2, 6, 8)
        5 -> listOf(0, 2, 4, 6, 8)
        else -> listOf(0, 2, 3, 5, 6, 8)
    }
    Box(
        modifier.aspectRatio(1f)
            .shadow(
                8.dp, RoundedCornerShape(18.dp),
                ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f)
            )
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(Color.White, Color(0xFFF1F1F1), Color(0xFFD9D9D9))))
            .border(
                1.dp, Brush.verticalGradient(listOf(Color.White, Color.Black.copy(alpha = 0.15f))),
                RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick).padding(14.dp)
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            for (r in 0..2) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (c in 0..2) Box(
                    Modifier.size(14.dp).background(
                        if (r * 3 + c in dots) Brush.radialGradient(listOf(Color(0xFF555555), Color(0xFF111111)))
                        else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)), CircleShape)
                )
            }
        }
    }
}

@Composable
fun DiceScreen(vm: WalletViewModel) {
    val count = vm.rolls.length
    val done = count >= MIN_ROLLS
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(L("Házení kostkou", "Dice rolls", "Würfelwürfe", "Tiradas de dados", "Jogadas de dados"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            L(
                "Házejte skutečnou šestistěnnou kostkou (nejlépe víc kostek najednou, na rovné ploše) a po každém hodu klepněte na číslo, které padlo. Nic si nevymýšlejte – lidé nejsou dobrý zdroj náhody.",
                "Roll a real six-sided die (ideally several at once, on a flat surface) and after each roll tap the number that came up. Don't make anything up – humans are a poor source of randomness.",
                "Wirf einen echten sechsseitigen Würfel (am besten mehrere gleichzeitig, auf einer ebenen Fläche) und tippe nach jedem Wurf die gefallene Zahl an. Denk dir nichts aus – Menschen sind eine schlechte Zufallsquelle.",
                "Tira un dado real de seis caras (lo ideal son varios a la vez, sobre una superficie plana) y después de cada tirada toca el número que haya salido. No te inventes nada: las personas somos una mala fuente de aleatoriedad.",
                "Jogue um dado de verdade de seis faces (o ideal são vários de uma vez, em uma superfície plana) e, depois de cada jogada, toque no número que saiu. Não invente nada: pessoas são uma fonte ruim de aleatoriedade."
            ),
            fontSize = 14.sp
        )
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { (count / MIN_ROLLS.toFloat()).coerceAtMost(1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp)
        )
        Text(
            if (done) L("$count hodů – hotovo (můžete přidat další)", "$count rolls – done (you can add more)", "$count Würfe – fertig (du kannst weitere hinzufügen)", "$count tiradas: listo (puedes añadir más)", "$count jogadas: pronto (você pode adicionar mais)")
            else L("$count / $MIN_ROLLS hodů", "$count / $MIN_ROLLS rolls", "$count / $MIN_ROLLS Würfe", "$count / $MIN_ROLLS tiradas", "$count / $MIN_ROLLS jogadas"),
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp)
        )
        val diceProblem = remember(vm.rolls) { DiceCheck.problem(vm.rolls) }
        if (diceProblem != null) {
            GlassCard(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        L("Tyhle hody nevypadají náhodně", "These rolls don't look random", "Diese Würfe sehen nicht zufällig aus", "Estas tiradas no parecen aleatorias", "Estas jogadas não parecem aleatórias"),
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(diceProblem, fontSize = 13.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(
                        L(
                            "Z takových hodů slova nevytvořím – útočník by je mohl uhodnout. Smažte je a házejte znovu.",
                            "I won't create words from rolls like these – an attacker could guess them. Delete them and roll again.",
                            "Aus solchen Würfen erstelle ich keine Wörter – ein Angreifer könnte sie erraten. Lösche sie und würfle neu.",
                            "No voy a crear palabras con tiradas así: un atacante podría adivinarlas. Bórralas y tira de nuevo.",
                            "Não vou criar palavras com jogadas assim: um atacante poderia adivinhá-las. Apague-as e jogue de novo."
                        ),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    TextButton(onClick = { vm.clearRolls() }) { Text(L("Smazat všechny hody", "Delete all rolls", "Alle Würfe löschen", "Borrar todas las tiradas", "Apagar todas as jogadas")) }
                }
            }
        }
        for (row in listOf(listOf(1, 2, 3), listOf(4, 5, 6))) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { n -> DiceFace(n, { vm.addRoll(n) }, Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(onClick = { vm.undoRoll() }, enabled = count > 0, modifier = Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Filled.Backspace, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Smazat poslední", "Delete last", "Letzten löschen", "Borrar la última", "Apagar a última"))
            }
            HayekButton(
                onClick = { vm.finishDice() }, enabled = done && diceProblem == null,
                modifier = Modifier.weight(1f)
            ) { Text(L("Vytvořit slova", "Create words", "Wörter erstellen", "Crear palabras", "Criar palavras")) }
        }
        Spacer(Modifier.height(12.dp))
        if (count > 0) {
            Text(L("Zadané hody (pro kontrolu):", "Rolls entered (for checking):", "Eingegebene Würfe (zur Kontrolle):", "Tiradas introducidas (para comprobar):", "Jogadas digitadas (para conferência):"), fontSize = 13.sp)
            Text(
                vm.rolls.chunked(5).joinToString(" "),
                fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(8.dp)
            )
        }
    }
}

@Composable
fun SeedGrid(words: String) {
    val list = words.split(" ")
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        list.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth()) {
                pair.forEachIndexed { col, w ->
                    Text(
                        "${row * 2 + col + 1}. $w", Modifier.weight(1f).padding(5.dp),
                        fontFamily = FontFamily.Monospace, fontSize = 16.sp
                    )
                }
            }
        }
    }
}

@Composable
fun ShowSeedScreen(words: String, vm: WalletViewModel) {
    var saved by remember { mutableStateOf(false) }
    var pp by remember { mutableStateOf<String?>("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Vaše obnovovací fráze", "Your recovery phrase", "Deine Wiederherstellungswörter", "Tu frase de recuperación", "Sua frase de recuperação"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            L(
                "Opište si 24 slov ve správném pořadí na papír (ne do mobilu, ne fotit). Kdo tato slova zná, může vzít všechny bitcoiny. Když ztratíte telefon, obnovíte jimi peněženku – i v jiné aplikaci (standard BIP39/BIP84).",
                "Write the 24 words down on paper in the correct order (not into the phone, no photos). Whoever knows these words can take all the bitcoin. If you lose your phone, you'll restore the wallet with them – even in another app (BIP39/BIP84 standard).",
                "Schreibe die 24 Wörter in der richtigen Reihenfolge auf Papier (nicht ins Telefon, keine Fotos). Wer diese Wörter kennt, kann alle Bitcoin nehmen. Verlierst du dein Telefon, stellst du die Wallet damit wieder her – auch in einer anderen App (Standard BIP39/BIP84).",
                "Escribe las 24 palabras en papel en el orden correcto (no en el teléfono, sin fotos). Quien conozca estas palabras puede llevarse todos los bitcoins. Si pierdes el teléfono, restaurarás la billetera con ellas, incluso en otra app (estándar BIP39/BIP84).",
                "Escreva as 24 palavras em papel na ordem correta (não no telefone, sem fotos). Quem souber estas palavras pode levar todos os bitcoins. Se você perder o telefone, vai restaurar a carteira com elas, até em outro app (padrão BIP39/BIP84)."
            ),
        )
        Spacer(Modifier.height(16.dp))
        SeedGrid(words)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().clickable { saved = !saved }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = saved, onCheckedChange = { saved = it })
            Text(L("Všech 24 slov mám zapsaných na papíře", "I have written all 24 words on paper", "Ich habe alle 24 Wörter auf Papier geschrieben", "He escrito las 24 palabras en papel", "Escrevi todas as 24 palavras em papel"))
        }
        Spacer(Modifier.height(8.dp))
        PassphraseSection(confirm = true) { pp = it }
        Spacer(Modifier.height(12.dp))
        HayekButton(
            onClick = {
                vm.newPassphrase = pp?.ifEmpty { null }
                vm.goVerify(words)
            },
            enabled = saved && pp != null, modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text(L("Pokračovat ke kontrole", "Continue to check", "Weiter zur Kontrolle", "Continuar con la comprobación", "Continuar para a conferência"))
        }
    }
}

@Composable
fun VerifyScreen(s: Screen.Verify, vm: WalletViewModel, act: FragmentActivity) {
    val list = s.words.split(" ")
    // Slova se ptáme v náhodném pořadí: nejde je jen mechanicky opsat, je potřeba je na papíře opravdu najít.
    val order = remember(s) { list.indices.shuffled() }
    var step by remember(s) { mutableIntStateOf(0) }
    val idx = order.getOrElse(step) { 0 }
    val dictionary = Bip39Words.load(LocalContext.current)
    var input by remember(s) { mutableStateOf("") }
    val pass = vm.newPassphrase
    var passAgain by remember(s) { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    val done = step >= list.size
    var wrong by remember(s) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    // Slovo se potvrzuje mezerou nebo klávesou Další: teprve pak se porovná
    // (nic se nepotvrdí předčasně ani „nepřeteče“ do dalšího pole).
    fun confirm() {
        if (step >= list.size || input.isBlank()) return
        if (wordMatches(input, list[idx]) == true) {
            step++
            input = ""
            wrong = false
        } else wrong = true
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Kontrola zálohy", "Backup check", "Backup-Kontrolle", "Comprobación de la copia", "Conferência do backup"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            L(
                "Najděte na svém papíře slovo s daným číslem a napište ho. Ptám se na všech ${list.size} slov v náhodném pořadí. Stačí pár písmen a vybrat z nabídky.",
                "Find the word with the given number on your paper and type it. I ask for all ${list.size} words in random order. A few letters and a tap on a suggestion are enough.",
                "Suche auf deinem Papier das Wort mit der angegebenen Nummer und tippe es ein. Ich frage alle ${list.size} Wörter in zufälliger Reihenfolge ab. Ein paar Buchstaben und ein Tipp auf den Vorschlag genügen.",
                "Busca en tu papel la palabra con el número indicado y escríbela. Te pido las ${list.size} palabras en orden aleatorio. Bastan unas letras y tocar una sugerencia.",
                "Encontre no seu papel a palavra com o número indicado e digite-a. Vou pedir todas as ${list.size} palavras em ordem aleatória. Algumas letras e um toque em uma sugestão bastam."
            )
        )
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(progress = { step / list.size.toFloat() }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        if (!done) {
            Text(
                L("Hotovo ${step} z ${list.size}", "Done ${step} of ${list.size}", "${step} von ${list.size} erledigt", "Hecho ${step} de ${list.size}", "Feito ${step} de ${list.size}"),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Text(
                L("Napište slovo č. ${idx + 1}", "Type word #${idx + 1}", "Wort Nr. ${idx + 1} eingeben", "Escribe la palabra n.º ${idx + 1}", "Digite a palavra nº ${idx + 1}"),
                fontSize = 20.sp, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            // Slova se píšou vlastní klávesnicí aplikace – klávesnice telefonu je vůbec neuvidí.
            WordField(L("Slovo č. ${idx + 1}", "Word #${idx + 1}", "Wort Nr. ${idx + 1}", "Palabra n.º ${idx + 1}", "Palavra nº ${idx + 1}"), input, Modifier.fillMaxWidth(), error = wrong)
            WordHints(input) { w ->
                input = w
                confirm()
            }
            WordKeyboard(
                onLetter = {
                    if (input.length < 8) {
                        input += it
                        wrong = false
                    }
                },
                onBackspace = {
                    input = input.dropLast(1)
                    wrong = false
                },
                onNext = { confirm() }, nextEnabled = input.isNotBlank(),
            )
            if (wrong) {
                Spacer(Modifier.height(6.dp))
                Text(
                    L(
                        "Tohle nesedí se slovem č. ${idx + 1}. Porovnejte ho se svým papírem – chyba v záloze by se jinak ukázala až při obnově.",
                        "This doesn't match word #${idx + 1}. Compare it with your paper – a mistake in the backup would otherwise show up only when restoring.",
                        "Das stimmt nicht mit Wort Nr. ${idx + 1} überein. Vergleiche es mit deinem Papier – ein Fehler im Backup würde sich sonst erst beim Wiederherstellen zeigen.",
                        "No coincide con la palabra n.º ${idx + 1}. Compárala con tu papel: un error en la copia solo se descubriría al restaurar.",
                        "Isso não confere com a palavra nº ${idx + 1}. Compare com o seu papel: um erro no backup só apareceria na hora de restaurar."
                    ),
                    color = MaterialTheme.colorScheme.error, fontSize = 14.sp
                )
                TextButton(onClick = { vm.screen = Screen.ShowSeed(s.words) }) {
                    Text(L("Zobrazit slova znovu", "Show the words again", "Wörter noch einmal anzeigen", "Mostrar las palabras de nuevo", "Mostrar as palavras de novo"))
                }
            }
        } else {
            Text(
                L("✔ Všech ${list.size} slov sedí.", "✔ All ${list.size} words match.", "✔ Alle ${list.size} Wörter stimmen.", "✔ Las ${list.size} palabras coinciden.", "✔ Todas as ${list.size} palavras conferem."),
                fontWeight = FontWeight.SemiBold, color = Color(0xFF2E9E5B)
            )
            Spacer(Modifier.height(12.dp))
            if (pass != null) {
                Text(
                    L("A heslo navíc (passphrase) podle svého papíru:", "And the passphrase from your paper:", "Und die Passphrase von deinem Papier:", "Y la passphrase de tu papel:", "E a passphrase do seu papel:"),
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = passAgain, onValueChange = { passAgain = it }, label = { Text(L("Heslo", "Passphrase", "Passphrase", "Passphrase", "Passphrase")) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password
                    ),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
            }
            HayekButton(onClick = {
                if (pass != null && passAgain != pass) vm.message = L(
                    "Heslo nesedí s tím, které jste zadali. Zkontrolujte zápis včetně velkých písmen a mezer.",
                    "The passphrase doesn't match the one you entered. Check your note including capitals and spaces.",
                    "Die Passphrase stimmt nicht mit der eingegebenen überein. Prüfe deine Notiz samt Großbuchstaben und Leerzeichen.",
                    "La passphrase no coincide con la que introdujiste. Revisa tu nota, incluidas mayúsculas y espacios.",
                    "A passphrase não confere com a que você digitou. Confira a sua anotação, incluindo maiúsculas e espaços."
                )
                else act.auth(vm, L("Uložit peněženku", "Save wallet", "Wallet speichern", "Guardar billetera", "Salvar carteira"), strong = vm.isOpen) {
                    vm.saveAndOpen(Passphrase.pack(s.words, pass))
                }
            }, enabled = (pass == null || passAgain.isNotEmpty()) && !vm.busy,
                modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(L("Uložit peněženku", "Save wallet", "Wallet speichern", "Guardar billetera", "Salvar carteira"))
            }
        }
    }
}

@Composable
fun RestoreScreen(vm: WalletViewModel, act: FragmentActivity) {
    val entered = remember { mutableStateListOf<String>() }
    var input by remember { mutableStateOf("") }
    var unknown by remember { mutableStateOf(false) }
    val dictionary = Bip39Words.load(LocalContext.current)
    val text = entered.joinToString(" ")
    var pp by remember { mutableStateOf<String?>("") }
    // Napsaná slova nesmí zůstat v paměti po odchodu z obrazovky (ani po zamčení).
    DisposableEffect(Unit) {
        onDispose {
            entered.clear()
            input = ""
            pp = ""
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Obnovit peněženku", "Restore wallet", "Wallet wiederherstellen", "Restaurar billetera", "Restaurar carteira"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            L(
                "Zadejte 24 (nebo 12) slov jedno po druhém. Stačí pár písmen a vybrat z nabídky. Píšete klávesnicí aplikace – klávesnice telefonu slova neuvidí.",
                "Enter the 24 (or 12) words one by one. A few letters and a tap on a suggestion are enough. You type on the app's own keyboard – the phone's keyboard never sees the words.",
                "Gib die 24 (oder 12) Wörter nacheinander ein. Ein paar Buchstaben und ein Tipp auf den Vorschlag genügen. Du tippst auf der eigenen Tastatur der App – die Tastatur des Telefons sieht die Wörter nie.",
                "Introduce las 24 (o 12) palabras una a una. Bastan unas letras y tocar una sugerencia. Escribes en el teclado propio de la app: el teclado del teléfono nunca ve las palabras.",
                "Digite as 24 (ou 12) palavras uma a uma. Algumas letras e um toque em uma sugestão bastam. Você digita no teclado do próprio app: o teclado do telefone nunca vê as palavras."
            )
        )
        Spacer(Modifier.height(10.dp))
        if (entered.isNotEmpty()) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                entered.forEachIndexed { i, w ->
                    Text("${i + 1}. $w", fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (entered.size < 24) {
            WordField(
                L("Slovo č. ${entered.size + 1}", "Word #${entered.size + 1}", "Wort Nr. ${entered.size + 1}", "Palabra n.º ${entered.size + 1}", "Palavra nº ${entered.size + 1}"), input, Modifier.fillMaxWidth(),
                error = unknown
            )
            WordHints(input) { w ->
                entered.add(w)
                input = ""
                unknown = false
            }
            if (unknown) Text(
                L(
                    "Takové slovo ve slovníku není. Vyberte z nabídky.",
                    "No such word in the dictionary. Pick from the suggestions.",
                    "Dieses Wort steht nicht in der Wortliste. Wähle aus den Vorschlägen.",
                    "Esa palabra no está en el diccionario. Elige entre las sugerencias.",
                    "Essa palavra não existe no dicionário. Escolha entre as sugestões."
                ),
                color = MaterialTheme.colorScheme.error, fontSize = 13.sp
            )
            WordKeyboard(
                onLetter = {
                    if (input.length < 8) {
                        input += it
                        unknown = false
                    }
                },
                onBackspace = {
                    if (input.isEmpty()) entered.removeLastOrNull() else input = input.dropLast(1)
                    unknown = false
                },
                onNext = {
                    if (input in dictionary) {
                        entered.add(input)
                        input = ""
                        unknown = false
                    } else unknown = true
                },
                nextEnabled = input.isNotBlank(), nextLabel = L("Přidat slovo", "Add word", "Wort hinzufügen", "Añadir palabra", "Adicionar palavra"),
            )
        } else TextButton(onClick = { entered.removeLastOrNull() }) {
            Text(L("Opravit poslední slovo", "Fix the last word", "Letztes Wort korrigieren", "Corregir la última palabra", "Corrigir a última palavra"))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            L(
                "Měli jste u peněženky heslo navíc? Zadejte ho přesně (velká/malá písmena, mezery). Kdo ho neměl, nechá vypnuté.",
                "Did the wallet have a passphrase? Enter it exactly (upper/lower case, spaces). If it didn't, leave this off.",
                "Hatte die Wallet eine Passphrase? Gib sie exakt ein (Groß-/Kleinschreibung, Leerzeichen). Wenn nicht, lass das ausgeschaltet.",
                "¿La billetera tenía passphrase? Introdúcela exactamente (mayúsculas y minúsculas, espacios). Si no tenía, deja esto desactivado.",
                "A carteira tinha passphrase? Digite-a exatamente (maiúsculas e minúsculas, espaços). Se não tinha, deixe isto desativado."
            ),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        PassphraseSection(confirm = false) { pp = it }
        Spacer(Modifier.height(16.dp))
        HayekButton(onClick = {
            vm.checkRestore(text)?.let { w ->
                act.auth(vm, L("Uložit peněženku", "Save wallet", "Wallet speichern", "Guardar billetera", "Salvar carteira"), strong = vm.isOpen) {
                    vm.saveAndOpen(Passphrase.pack(w, pp), restored = true)
                }
            }
        }, enabled = (entered.size == 12 || entered.size == 24) && pp != null && !vm.busy,
            modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(L("Obnovit", "Restore", "Wiederherstellen", "Restaurar", "Restaurar")) }
    }
}


// ---------------- Sledování, mince, export ----------------

@Composable
fun WatchImportScreen(vm: WalletViewModel, act: FragmentActivity) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var nfcImport by remember { mutableStateOf(false) }
    if (nfcImport) ColdcardImportDialog(onDismiss = { nfcImport = false }) {
        text = it
        nfcImport = false
    }
    if (scanning) QrScanDialog(
        L("Načíst veřejný klíč", "Scan public key", "Öffentlichen Schlüssel scannen", "Escanear clave pública", "Escanear chave pública"),
        onDismiss = { scanning = false },
        onResult = { raw ->
            scanning = false
            if (raw.trim().lowercase().startsWith("ur:")) vm.message =
                L(
                    "Tohle je animovaný QR kód (formát UR), ten zatím neumím. V druhé peněžence zvolte export jako text / xpub, nebo klíč zkopírujte.",
                    "This is an animated QR code (UR format), which isn't supported yet. In the other wallet choose export as text / xpub, or copy the key.",
                    "Das ist ein animierter QR-Code (UR-Format), der noch nicht unterstützt wird. Wähle in der anderen Wallet den Export als Text / xpub oder kopiere den Schlüssel.",
                    "Este es un código QR animado (formato UR), que aún no se admite. En la otra billetera elige exportar como texto / xpub, o copia la clave.",
                    "Este é um código QR animado (formato UR), que ainda não é suportado. Na outra carteira, escolha exportar como texto / xpub, ou copie a chave."
                )
            else text = raw.trim()
        }
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Jen sledovat peněženku", "Watch a wallet", "Wallet beobachten", "Ver una billetera", "Acompanhar uma carteira"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            L(
                "Vložte veřejný klíč (zpub, ypub, xpub) nebo deskriptor z jiné peněženky – třeba z hardwarové peněženky nebo ze Sparrow. ",
                "Paste a public key (zpub, ypub, xpub) or a descriptor from another wallet – e.g. a hardware wallet or Sparrow. ",
                "Füge einen öffentlichen Schlüssel (zpub, ypub, xpub) oder einen Deskriptor aus einer anderen Wallet ein – z. B. von einer Hardware-Wallet oder aus Sparrow. ",
                "Pega una clave pública (zpub, ypub, xpub) o un descriptor de otra billetera, p. ej. una billetera de hardware o Sparrow. ",
                "Cole uma chave pública (zpub, ypub, xpub) ou um descritor de outra carteira, ex.: uma carteira de hardware ou a Sparrow. "
            ) +
                L(
                    "Uvidíte zůstatek, transakce a mince a můžete vytvářet přijímací adresy. V telefonu nebudou žádné soukromé klíče – platby podepíšete Coldcardem.",
                    "You'll see the balance, transactions and coins and can create receive addresses. The phone holds no private keys – you sign payments with the Coldcard.",
                    "Du siehst Guthaben, Transaktionen und Coins und kannst Empfangsadressen erstellen. Das Telefon hält keine privaten Schlüssel – Zahlungen signierst du mit der Coldcard.",
                    "Verás el saldo, las transacciones y las monedas, y podrás crear direcciones para recibir. El teléfono no guarda claves privadas: los pagos los firmas con la Coldcard.",
                    "Você verá o saldo, as transações e as moedas e poderá criar endereços de recebimento. O telefone não guarda chaves privadas: você assina os pagamentos com a Coldcard."
                ),
            fontSize = 14.sp
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = text, onValueChange = { text = it },
            label = { Text(L("zpub… nebo wpkh([…]xpub…/0/*)", "zpub… or wpkh([…]xpub…/0/*)", "zpub… oder wpkh([…]xpub…/0/*)", "zpub… o wpkh([…]xpub…/0/*)", "zpub… ou wpkh([…]xpub…/0/*)")) },
            modifier = Modifier.fillMaxWidth().height(170.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            trailingIcon = {
                Row {
                    IconButton(onClick = { scanning = true }) {
                        Icon(Icons.Default.QrCodeScanner, L("Načíst QR kód", "Scan QR code", "QR-Code scannen", "Escanear código QR", "Escanear código QR"))
                    }
                    IconButton(onClick = { paste(ctx)?.let { text = it.trim() } }) {
                        Icon(Icons.Default.ContentPaste, L("Vložit", "Paste", "Einfügen", "Pegar", "Colar"))
                    }
                }
            }
        )
        GlassButton(onClick = { nfcImport = true }, Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Icon(Icons.Default.Contactless, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Načíst z Coldcardu (NFC)", "Import from Coldcard (NFC)", "Von Coldcard importieren (NFC)", "Importar desde Coldcard (NFC)", "Importar da Coldcard (NFC)"))
        }
        Text(
            L(
                "Pro podepisování Coldcardem použijte deskriptor z Coldcardu (obsahuje otisk [xxxxxxxx/84h/0h/0h]), ne samotný zpub.",
                "For signing with a Coldcard use the descriptor from the Coldcard (it includes the fingerprint [xxxxxxxx/84h/0h/0h]), not just the zpub.",
                "Zum Signieren mit einer Coldcard verwende den Deskriptor von der Coldcard (er enthält den Fingerabdruck [xxxxxxxx/84h/0h/0h]), nicht nur den zpub.",
                "Para firmar con una Coldcard usa el descriptor de la Coldcard (incluye la huella [xxxxxxxx/84h/0h/0h]), no solo el zpub.",
                "Para assinar com uma Coldcard, use o descritor da Coldcard (ele inclui a impressão digital [xxxxxxxx/84h/0h/0h]), não apenas o zpub."
            ),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
        Spacer(Modifier.height(16.dp))
        HayekButton(onClick = {
            vm.checkWatch(text)?.let { secret ->
                act.auth(vm, L("Uložit sledovací peněženku", "Save watch-only wallet", "Watch-only-Wallet speichern", "Guardar billetera de solo lectura", "Salvar carteira somente leitura"), strong = vm.isOpen) {
                    vm.saveAndOpen(secret)
                }
            }
        }, enabled = text.isNotBlank() && !vm.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(L("Sledovat", "Watch", "Beobachten", "Ver", "Acompanhar"))
        }
    }
}
