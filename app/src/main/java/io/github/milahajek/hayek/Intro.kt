package io.github.milahajek.hayek

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private data class IntroPage(
    val icon: ImageVector?, val title: String, val text: String, val points: List<String> = emptyList()
)

private fun pages() = listOf(
    IntroPage(
        null, L("Vítejte v Hayek Wallet", "Welcome to Hayek Wallet", "Willkommen bei Hayek Wallet"),
        L(
            "Bitcoinová peněženka, ve které peníze opravdu patří jen vám. Žádný účet, žádná firma, žádný server, který by je mohl zablokovat.",
            "A bitcoin wallet where the money truly belongs only to you. No account, no company, no server that could block it.",
            "Eine Bitcoin-Wallet, bei der das Geld wirklich nur dir gehört. Kein Konto, keine Firma, kein Server, der es sperren könnte."
        ),
        listOf(
            L(
                "Klíče k penězům vznikají a zůstávají jen ve vašem telefonu.",
                "The keys to your money are created and stay only in your phone.",
                "Die Schlüssel zu deinem Geld entstehen und bleiben nur in deinem Telefon."
            ),
            L(
                "Nikdo – ani autor aplikace – k nim nemá přístup.",
                "Nobody – not even the app's author – has access to them.",
                "Niemand – auch nicht der Autor der App – hat Zugriff darauf."
            ),
            L(
                "Za to ale nesete odpovědnost: když o klíče přijdete, nikdo vám je neobnoví.",
                "But you carry the responsibility: if you lose the keys, nobody can restore them for you.",
                "Aber du trägst die Verantwortung: Verlierst du die Schlüssel, kann sie dir niemand wiederherstellen."
            ),
        )
    ),
    IntroPage(
        Icons.Default.Casino, L("Proč házet kostkou?", "Why roll dice?", "Warum würfeln?"),
        L(
            "Celá bezpečnost peněženky stojí na jednom náhodném čísle. Kdo by ho uhodl, má vaše peníze.",
            "The whole security of the wallet rests on one random number. Whoever guessed it would have your money.",
            "Die ganze Sicherheit der Wallet beruht auf einer Zufallszahl. Wer sie errät, hat dein Geld."
        ),
        listOf(
            L(
                "Generátor náhody v telefonu nevidíte. Chyba v něm (už se to v minulosti stalo) nebo škodlivý software by mohly čísla oslabit – a nikdy byste se to nedozvěděli.",
                "You can't see the phone's random number generator. A bug in it (it has happened before) or malware could weaken the numbers – and you would never find out.",
                "In den Zufallsgenerator des Telefons kannst du nicht hineinsehen. Ein Fehler darin (das ist schon vorgekommen) oder Schadsoftware könnte die Zahlen schwächen – und du würdest es nie erfahren."
            ),
            L(
                "Kostka je fyzická náhoda, kterou máte pod kontrolou. Nikdo ji nemůže na dálku ovlivnit.",
                "A die is physical randomness under your control. Nobody can influence it remotely.",
                "Ein Würfel ist physischer Zufall unter deiner Kontrolle. Niemand kann ihn aus der Ferne beeinflussen."
            ),
            L(
                "99 hodů = téměř 256 bitů náhody. To je víc možností, než je atomů ve viditelném vesmíru – uhodnout je nelze.",
                "99 rolls = almost 256 bits of randomness. That's more possibilities than atoms in the visible universe – impossible to guess.",
                "99 Würfe = fast 256 Bit Zufall. Das sind mehr Möglichkeiten als Atome im sichtbaren Universum – unmöglich zu erraten."
            ),
            L(
                "Stejný postup používají hardwarové peněženky Coldcard a SeedSigner, takže výsledek si můžete ověřit i jinde.",
                "Coldcard and SeedSigner hardware wallets use the same method, so you can verify the result elsewhere too.",
                "Die Hardware-Wallets Coldcard und SeedSigner verwenden dieselbe Methode, du kannst das Ergebnis also auch anderswo überprüfen."
            ),
        )
    ),
    IntroPage(
        Icons.Default.EditNote, L("24 slov = vaše peníze", "24 words = your money", "24 Wörter = dein Geld"),
        L(
            "Z hodů vznikne 24 slov (záloha, „seed“). Kdokoli je zná, může vaše bitcoiny utratit – odkudkoli na světě.",
            "The rolls produce 24 words (backup, „seed“). Anyone who knows them can spend your bitcoin – from anywhere in the world.",
            "Aus den Würfen entstehen 24 Wörter (Backup, „Seed“). Wer sie kennt, kann deine Bitcoin ausgeben – von überall auf der Welt."
        ),
        listOf(
            L(
                "Opište je ručně na papír. Nikdy je nefoťte, neukládejte do počítače, cloudu ani nikomu neposílejte.",
                "Write them down by hand on paper. Never photograph them, store them on a computer or in the cloud, or send them to anyone.",
                "Schreibe sie von Hand auf Papier. Fotografiere sie nie, speichere sie nie auf einem Computer oder in der Cloud und schicke sie niemandem."
            ),
            L(
                "Papír schovejte na bezpečné místo (ideálně dvě kopie na různých místech).",
                "Keep the paper somewhere safe (ideally two copies in different places).",
                "Bewahre das Papier an einem sicheren Ort auf (am besten zwei Kopien an verschiedenen Orten)."
            ),
            L(
                "Ztratíte-li telefon, ze slov peněženku obnovíte v jakékoli peněžence (BIP39).",
                "If you lose your phone, you can restore the wallet from the words in any wallet (BIP39).",
                "Verlierst du dein Telefon, kannst du die Wallet aus den Wörtern in jeder Wallet wiederherstellen (BIP39)."
            ),
            L(
                "Nikdo seriózní se vás na ně nikdy nezeptá. Kdo o ně žádá, je podvodník.",
                "No legitimate person will ever ask you for them. Anyone who does is a scammer.",
                "Kein seriöser Mensch wird dich je danach fragen. Wer es tut, ist ein Betrüger."
            ),
        )
    ),
    IntroPage(
        Icons.Default.Dns, L("Váš vlastní uzel", "Your own node", "Deine eigene Node"),
        L(
            "Peněženka potřebuje zjistit, co se děje na blockchainu. Ptá se jen vašeho vlastního uzlu (např. RaspiBlitz s Fulcrumem).",
            "The wallet needs to know what's happening on the blockchain. It asks only your own node (e.g. RaspiBlitz with Fulcrum).",
            "Die Wallet muss wissen, was auf der Blockchain passiert. Sie fragt nur deine eigene Node (z. B. RaspiBlitz mit Fulcrum)."
        ),
        listOf(
            L(
                "Cizí server by viděl všechny vaše adresy a zůstatek – a mohl by vám lhát.",
                "A foreign server would see all your addresses and balance – and could lie to you.",
                "Ein fremder Server würde alle deine Adressen und dein Guthaben sehen – und könnte dich belügen."
            ),
            L(
                "Váš uzel si vše ověřuje sám: „Don't trust, verify.“",
                "Your node verifies everything itself: „Don't trust, verify.“",
                "Deine Node prüft alles selbst: „Don't trust, verify.“"
            ),
            L(
                "Kdo uzel nemá, může použít veřejný server – s vědomím, že ten vidí jeho adresy.",
                "Without a node you can use a public server – knowing that it sees your addresses.",
                "Ohne Node kannst du einen öffentlichen Server verwenden – im Wissen, dass er deine Adressen sieht."
            ),
            L(
                "Volitelně: Lightning přes LND na stejném uzlu pro rychlé a levné platby.",
                "Optional: Lightning via LND on the same node for fast, cheap payments.",
                "Optional: Lightning über LND auf derselben Node für schnelle, günstige Zahlungen."
            ),
        )
    ),
    IntroPage(
        Icons.Default.Shield, L("Začněte s malými částkami", "Start with small amounts", "Beginne mit kleinen Beträgen"),
        L(
            "Hayek Wallet je experimentální software s otevřeným kódem, bez bezpečnostního auditu.",
            "Hayek Wallet is experimental open-source software without a security audit.",
            "Hayek Wallet ist experimentelle Open-Source-Software ohne Sicherheitsaudit."
        ),
        listOf(
            L(
                "Používejte ji na drobné částky, na úspory patří hardwarová peněženka.",
                "Use it for small amounts; savings belong on a hardware wallet.",
                "Verwende sie für kleine Beträge; Ersparnisse gehören auf eine Hardware-Wallet."
            ),
            L(
                "Platby v bitcoinu nejde vrátit – vždy zkontrolujte adresu a částku.",
                "Bitcoin payments can't be reversed – always check the address and amount.",
                "Bitcoin-Zahlungen lassen sich nicht rückgängig machen – prüfe immer Adresse und Betrag."
            ),
            L(
                "Telefon chraňte zámkem obrazovky; peněženka navíc vyžaduje otisk prstu.",
                "Protect your phone with a screen lock; the wallet also requires your fingerprint.",
                "Schütze dein Telefon mit einer Bildschirmsperre; die Wallet verlangt zusätzlich deinen Fingerabdruck."
            ),
        )
    ),
)

@Composable
fun IntroScreen(vm: WalletViewModel, back: Screen) {
    val pager = rememberPagerState { pages().size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages().lastIndex
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Image(
            painterResource(R.drawable.ic_logo), "Logo Hayek Wallet",
            Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 4.dp).size(56.dp)
        )
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            val p = pages()[i]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                p.icon?.let { icon ->
                    Box(
                        Modifier.size(84.dp).clip(CircleShape).background(HayekOrange.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, null, tint = HayekOrange, modifier = Modifier.size(46.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                }
                Text(p.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(p.text, fontSize = 16.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                if (p.points.isNotEmpty()) GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        p.points.forEach { t ->
                            Row {
                                Text(
                                    "•", color = HayekOrange, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(16.dp)
                                )
                                Text(t, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            repeat(pages().size) { i ->
                Box(Modifier.padding(4.dp).size(if (i == pager.currentPage) 10.dp else 8.dp).clip(CircleShape)
                    .background(if (i == pager.currentPage) HayekOrange else MaterialTheme.colorScheme.outlineVariant))
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!last) TextButton(onClick = { vm.finishIntro(back) }) { Text(L("Přeskočit", "Skip", "Überspringen")) }
            Spacer(Modifier.weight(1f))
            HayekButton(onClick = {
                if (last) vm.finishIntro(back) else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }, Modifier.height(52.dp)) {
                Text(if (last) L("Rozumím, pojďme na to", "Got it, let's go", "Verstanden, los geht's") else L("Další", "Next", "Weiter"))
                if (!last) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.ChevronRight, null)
                }
            }
        }
    }
}
