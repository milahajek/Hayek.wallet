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
        null, L("Vítejte v Hayek Wallet", "Welcome to Hayek Wallet", "Willkommen bei Hayek Wallet", "Te damos la bienvenida a Hayek Wallet", "Boas-vindas à Hayek Wallet", "Benvenuto in Hayek Wallet", "Witaj w Hayek Wallet", "Bienvenue dans Hayek Wallet"),
        L(
            "Bitcoinová peněženka, ve které peníze opravdu patří jen vám. Žádný účet, žádná firma, žádný server, který by je mohl zablokovat.",
            "A bitcoin wallet where the money truly belongs only to you. No account, no company, no server that could block it.",
            "Eine Bitcoin-Wallet, bei der das Geld wirklich nur dir gehört. Kein Konto, keine Firma, kein Server, der es sperren könnte.",
            "Una billetera de bitcoin en la que el dinero es de verdad solo tuyo. Sin cuenta, sin empresa, sin servidor que pueda bloquearlo.",
            "Uma carteira de bitcoin em que o dinheiro realmente pertence só a você. Sem conta, sem empresa, sem servidor que possa bloqueá-lo.",
            "Un portafoglio bitcoin in cui il denaro appartiene davvero solo a te. Nessun account, nessuna azienda, nessun server che possa bloccarlo.",
            "Portfel bitcoin, w którym pieniądze naprawdę należą tylko do ciebie. Bez konta, bez firmy, bez serwera, który mógłby je zablokować.",
            "Un portefeuille bitcoin où l'argent n'appartient vraiment qu'à vous. Pas de compte, pas d'entreprise, pas de serveur qui pourrait le bloquer."
        ),
        listOf(
            L(
                "Klíče k penězům vznikají a zůstávají jen ve vašem telefonu.",
                "The keys to your money are created and stay only in your phone.",
                "Die Schlüssel zu deinem Geld entstehen und bleiben nur in deinem Telefon.",
                "Las claves de tu dinero se crean y permanecen únicamente en tu teléfono.",
                "As chaves do seu dinheiro são criadas e ficam somente no seu telefone.",
                "Le chiavi del tuo denaro nascono e restano solo nel tuo telefono.",
                "Klucze do twoich pieniędzy powstają i zostają tylko w twoim telefonie.",
                "Les clés de votre argent sont créées et restent uniquement dans votre téléphone."
            ),
            L(
                "Nikdo – ani autor aplikace – k nim nemá přístup.",
                "Nobody – not even the app's author – has access to them.",
                "Niemand – auch nicht der Autor der App – hat Zugriff darauf.",
                "Nadie, ni siquiera el autor de la app, tiene acceso a ellas.",
                "Ninguém, nem mesmo o autor do app, tem acesso a elas.",
                "Nessuno – nemmeno l'autore dell'app – vi ha accesso.",
                "Nikt – nawet autor aplikacji – nie ma do nich dostępu.",
                "Personne – pas même l'auteur de l'appli – n'y a accès."
            ),
            L(
                "Za to ale nesete odpovědnost: když o klíče přijdete, nikdo vám je neobnoví.",
                "But you carry the responsibility: if you lose the keys, nobody can restore them for you.",
                "Aber du trägst die Verantwortung: Verlierst du die Schlüssel, kann sie dir niemand wiederherstellen.",
                "Pero la responsabilidad es tuya: si pierdes las claves, nadie podrá recuperarlas por ti.",
                "Mas a responsabilidade é sua: se você perder as chaves, ninguém poderá recuperá-las para você.",
                "Ma la responsabilità è tua: se perdi le chiavi, nessuno può ripristinarle per te.",
                "Ale to ty ponosisz odpowiedzialność: jeśli zgubisz klucze, nikt ich za ciebie nie odtworzy.",
                "Mais la responsabilité vous revient : si vous perdez les clés, personne ne pourra les restaurer pour vous."
            ),
        )
    ),
    IntroPage(
        Icons.Default.Casino, L("Proč házet kostkou?", "Why roll dice?", "Warum würfeln?", "¿Por qué tirar dados?", "Por que jogar dados?", "Perché lanciare i dadi?", "Po co rzucać kostką?", "Pourquoi lancer des dés ?"),
        L(
            "Celá bezpečnost peněženky stojí na jednom náhodném čísle. Kdo by ho uhodl, má vaše peníze.",
            "The whole security of the wallet rests on one random number. Whoever guessed it would have your money.",
            "Die ganze Sicherheit der Wallet beruht auf einer Zufallszahl. Wer sie errät, hat dein Geld.",
            "Toda la seguridad de la billetera descansa en un único número aleatorio. Quien lo adivinara tendría tu dinero.",
            "Toda a segurança da carteira depende de um único número aleatório. Quem o adivinhasse ficaria com o seu dinheiro.",
            "Tutta la sicurezza del portafoglio si basa su un solo numero casuale. Chi lo indovinasse avrebbe il tuo denaro.",
            "Całe bezpieczeństwo portfela opiera się na jednej losowej liczbie. Kto by ją odgadł, miałby twoje pieniądze.",
            "Toute la sécurité du portefeuille repose sur un seul nombre aléatoire. Qui le devinerait aurait votre argent."
        ),
        listOf(
            L(
                "Generátor náhody v telefonu nevidíte. Chyba v něm (už se to v minulosti stalo) nebo škodlivý software by mohly čísla oslabit – a nikdy byste se to nedozvěděli.",
                "You can't see the phone's random number generator. A bug in it (it has happened before) or malware could weaken the numbers – and you would never find out.",
                "In den Zufallsgenerator des Telefons kannst du nicht hineinsehen. Ein Fehler darin (das ist schon vorgekommen) oder Schadsoftware könnte die Zahlen schwächen – und du würdest es nie erfahren.",
                "No puedes ver el generador de números aleatorios del teléfono. Un fallo en él (ya ha ocurrido) o un malware podrían debilitar los números, y nunca te enterarías.",
                "Você não consegue ver o gerador de números aleatórios do telefone. Uma falha nele (já aconteceu antes) ou um malware poderia enfraquecer os números, e você nunca ficaria sabendo.",
                "Il generatore di numeri casuali del telefono non lo vedi. Un suo difetto (è già successo) o un malware potrebbe indebolire i numeri – e non lo sapresti mai.",
                "Generatora liczb losowych w telefonie nie widzisz. Jego błąd (już się zdarzył) albo złośliwe oprogramowanie mogłyby osłabić liczby – i nigdy byś się o tym nie dowiedział.",
                "Vous ne voyez pas le générateur de nombres aléatoires du téléphone. Un défaut (c'est déjà arrivé) ou un logiciel malveillant pourrait affaiblir les nombres – et vous ne le sauriez jamais."
            ),
            L(
                "Kostka je fyzická náhoda, kterou máte pod kontrolou. Nikdo ji nemůže na dálku ovlivnit.",
                "A die is physical randomness under your control. Nobody can influence it remotely.",
                "Ein Würfel ist physischer Zufall unter deiner Kontrolle. Niemand kann ihn aus der Ferne beeinflussen.",
                "Un dado es aleatoriedad física bajo tu control. Nadie puede influir en él a distancia.",
                "Um dado é aleatoriedade física sob o seu controle. Ninguém consegue influenciá-lo à distância.",
                "Un dado è casualità fisica sotto il tuo controllo. Nessuno può influenzarlo da remoto.",
                "Kostka to fizyczna losowość pod twoją kontrolą. Nikt nie może na nią wpłynąć zdalnie.",
                "Un dé, c'est du hasard physique sous votre contrôle. Personne ne peut l'influencer à distance."
            ),
            L(
                "99 hodů = téměř 256 bitů náhody. To je víc možností, než je atomů ve viditelném vesmíru – uhodnout je nelze.",
                "99 rolls = almost 256 bits of randomness. That's more possibilities than atoms in the visible universe – impossible to guess.",
                "99 Würfe = fast 256 Bit Zufall. Das sind mehr Möglichkeiten als Atome im sichtbaren Universum – unmöglich zu erraten.",
                "99 tiradas = casi 256 bits de aleatoriedad. Son más posibilidades que átomos en el universo visible: imposible de adivinar.",
                "99 jogadas = quase 256 bits de aleatoriedade. São mais possibilidades do que átomos no universo visível: impossível de adivinhar.",
                "99 lanci = quasi 256 bit di casualità. Sono più possibilità degli atomi nell'universo visibile – impossibile da indovinare.",
                "99 rzutów = prawie 256 bitów losowości. To więcej możliwości niż atomów w widzialnym wszechświecie – nie do odgadnięcia.",
                "99 lancers = près de 256 bits de hasard. C'est plus de possibilités que d'atomes dans l'univers visible – impossible à deviner."
            ),
            L(
                "Stejný postup používají hardwarové peněženky Coldcard a SeedSigner, takže výsledek si můžete ověřit i jinde.",
                "Coldcard and SeedSigner hardware wallets use the same method, so you can verify the result elsewhere too.",
                "Die Hardware-Wallets Coldcard und SeedSigner verwenden dieselbe Methode, du kannst das Ergebnis also auch anderswo überprüfen.",
                "Las billeteras de hardware Coldcard y SeedSigner usan el mismo método, así que también puedes verificar el resultado en otro sitio.",
                "As carteiras de hardware Coldcard e SeedSigner usam o mesmo método, então você também pode verificar o resultado em outro lugar.",
                "I portafogli hardware Coldcard e SeedSigner usano lo stesso metodo, quindi puoi verificare il risultato anche altrove.",
                "Portfele sprzętowe Coldcard i SeedSigner używają tej samej metody, więc wynik możesz sprawdzić także gdzie indziej.",
                "Les portefeuilles matériels Coldcard et SeedSigner utilisent la même méthode, vous pouvez donc vérifier le résultat ailleurs aussi."
            ),
        )
    ),
    IntroPage(
        Icons.Default.EditNote, L("24 slov = vaše peníze", "24 words = your money", "24 Wörter = dein Geld", "24 palabras = tu dinero", "24 palavras = seu dinheiro", "24 parole = il tuo denaro", "24 słowa = twoje pieniądze", "24 mots = votre argent"),
        L(
            "Z hodů vznikne 24 slov (záloha, „seed“). Kdokoli je zná, může vaše bitcoiny utratit – odkudkoli na světě.",
            "The rolls produce 24 words (backup, „seed“). Anyone who knows them can spend your bitcoin – from anywhere in the world.",
            "Aus den Würfen entstehen 24 Wörter (Backup, „Seed“). Wer sie kennt, kann deine Bitcoin ausgeben – von überall auf der Welt.",
            "De las tiradas salen 24 palabras (copia de seguridad, „seed“). Cualquiera que las conozca puede gastar tus bitcoins, desde cualquier lugar del mundo.",
            "As jogadas geram 24 palavras (backup, „seed“). Qualquer pessoa que as conheça pode gastar seus bitcoins, de qualquer lugar do mundo.",
            "Dai lanci nascono 24 parole (backup, «seed»). Chi le conosce può spendere i tuoi bitcoin – da qualsiasi parte del mondo.",
            "Z rzutów powstają 24 słowa (kopia zapasowa, „seed”). Kto je zna, może wydać twoje bitcoiny – z dowolnego miejsca na świecie.",
            "Les lancers produisent 24 mots (sauvegarde, « seed »). Quiconque les connaît peut dépenser vos bitcoins – de n'importe où dans le monde."
        ),
        listOf(
            L(
                "Opište je ručně na papír. Nikdy je nefoťte, neukládejte do počítače, cloudu ani nikomu neposílejte.",
                "Write them down by hand on paper. Never photograph them, store them on a computer or in the cloud, or send them to anyone.",
                "Schreibe sie von Hand auf Papier. Fotografiere sie nie, speichere sie nie auf einem Computer oder in der Cloud und schicke sie niemandem.",
                "Escríbelas a mano en papel. Nunca las fotografíes, ni las guardes en un ordenador o en la nube, ni se las envíes a nadie.",
                "Escreva-as à mão em papel. Nunca as fotografe, não as guarde em um computador ou na nuvem, nem as envie a ninguém.",
                "Scrivile a mano su carta. Non fotografarle mai, non salvarle sul computer o nel cloud e non mandarle a nessuno.",
                "Zapisz je ręcznie na papierze. Nigdy ich nie fotografuj, nie zapisuj w komputerze ani w chmurze i nikomu nie wysyłaj.",
                "Écrivez-les à la main sur papier. Ne les photographiez jamais, ne les enregistrez pas sur un ordinateur ni dans le cloud, et ne les envoyez à personne."
            ),
            L(
                "Papír schovejte na bezpečné místo (ideálně dvě kopie na různých místech).",
                "Keep the paper somewhere safe (ideally two copies in different places).",
                "Bewahre das Papier an einem sicheren Ort auf (am besten zwei Kopien an verschiedenen Orten).",
                "Guarda el papel en un lugar seguro (lo ideal son dos copias en sitios distintos).",
                "Guarde o papel em um lugar seguro (o ideal são duas cópias em lugares diferentes).",
                "Conserva il foglio in un posto sicuro (meglio due copie in luoghi diversi).",
                "Przechowuj kartkę w bezpiecznym miejscu (najlepiej dwie kopie w różnych miejscach).",
                "Gardez la feuille dans un endroit sûr (idéalement deux copies à des endroits différents)."
            ),
            L(
                "Ztratíte-li telefon, ze slov peněženku obnovíte v jakékoli peněžence (BIP39).",
                "If you lose your phone, you can restore the wallet from the words in any wallet (BIP39).",
                "Verlierst du dein Telefon, kannst du die Wallet aus den Wörtern in jeder Wallet wiederherstellen (BIP39).",
                "Si pierdes el teléfono, puedes restaurar la billetera a partir de las palabras en cualquier billetera (BIP39).",
                "Se você perder o telefone, pode restaurar a carteira a partir das palavras em qualquer carteira (BIP39).",
                "Se perdi il telefono, puoi ripristinare il portafoglio dalle parole in qualsiasi wallet (BIP39).",
                "Jeśli zgubisz telefon, odtworzysz portfel ze słów w dowolnym portfelu (BIP39).",
                "Si vous perdez votre téléphone, vous pouvez restaurer le portefeuille à partir des mots dans n'importe quel portefeuille (BIP39)."
            ),
            L(
                "Nikdo seriózní se vás na ně nikdy nezeptá. Kdo o ně žádá, je podvodník.",
                "No legitimate person will ever ask you for them. Anyone who does is a scammer.",
                "Kein seriöser Mensch wird dich je danach fragen. Wer es tut, ist ein Betrüger.",
                "Ninguna persona legítima te las pedirá jamás. Quien lo haga es un estafador.",
                "Nenhuma pessoa legítima jamais vai pedi-las a você. Quem pedir é golpista.",
                "Nessuna persona onesta te le chiederà mai. Chi lo fa è un truffatore.",
                "Żadna uczciwa osoba nigdy cię o nie nie poprosi. Kto to robi, jest oszustem.",
                "Aucune personne honnête ne vous les demandera jamais. Celui qui le fait est un escroc."
            ),
        )
    ),
    IntroPage(
        Icons.Default.Dns, L("Váš vlastní uzel", "Your own node", "Deine eigene Node", "Tu propio nodo", "Seu próprio nó", "Il tuo nodo", "Własny węzeł", "Votre propre nœud"),
        L(
            "Peněženka potřebuje zjistit, co se děje na blockchainu. Ptá se jen vašeho vlastního uzlu (např. RaspiBlitz s Fulcrumem).",
            "The wallet needs to know what's happening on the blockchain. It asks only your own node (e.g. RaspiBlitz with Fulcrum).",
            "Die Wallet muss wissen, was auf der Blockchain passiert. Sie fragt nur deine eigene Node (z. B. RaspiBlitz mit Fulcrum).",
            "La billetera necesita saber qué ocurre en la blockchain. Solo pregunta a tu propio nodo (p. ej. RaspiBlitz con Fulcrum).",
            "A carteira precisa saber o que acontece na blockchain. Ela pergunta apenas ao seu próprio nó (ex.: RaspiBlitz com Fulcrum).",
            "Il portafoglio deve sapere cosa succede sulla blockchain. Lo chiede solo al tuo nodo (es. RaspiBlitz con Fulcrum).",
            "Portfel musi wiedzieć, co dzieje się w blockchainie. Pyta wyłącznie twój własny węzeł (np. RaspiBlitz z Fulcrum).",
            "Le portefeuille doit savoir ce qui se passe sur la blockchain. Il interroge uniquement votre propre nœud (p. ex. RaspiBlitz avec Fulcrum)."
        ),
        listOf(
            L(
                "Cizí server by viděl všechny vaše adresy a zůstatek – a mohl by vám lhát.",
                "A foreign server would see all your addresses and balance – and could lie to you.",
                "Ein fremder Server würde alle deine Adressen und dein Guthaben sehen – und könnte dich belügen.",
                "Un servidor ajeno vería todas tus direcciones y tu saldo, y podría mentirte.",
                "Um servidor de terceiros veria todos os seus endereços e o seu saldo, e poderia mentir para você.",
                "Un server altrui vedrebbe tutti i tuoi indirizzi e il saldo – e potrebbe mentirti.",
                "Obcy serwer widziałby wszystkie twoje adresy i saldo – i mógłby cię okłamywać.",
                "Un serveur tiers verrait toutes vos adresses et votre solde – et pourrait vous mentir."
            ),
            L(
                "Váš uzel si vše ověřuje sám: „Don't trust, verify.“",
                "Your node verifies everything itself: „Don't trust, verify.“",
                "Deine Node prüft alles selbst: „Don't trust, verify.“",
                "Tu nodo lo verifica todo por sí mismo: „Don't trust, verify.“",
                "O seu nó verifica tudo sozinho: „Don't trust, verify.“",
                "Il tuo nodo verifica tutto da sé: «Don't trust, verify.»",
                "Twój węzeł sprawdza wszystko sam: „Don't trust, verify.”",
                "Votre nœud vérifie tout lui-même : « Don't trust, verify. »"
            ),
            L(
                "Kdo uzel nemá, může použít veřejný server – s vědomím, že ten vidí jeho adresy.",
                "Without a node you can use a public server – knowing that it sees your addresses.",
                "Ohne Node kannst du einen öffentlichen Server verwenden – im Wissen, dass er deine Adressen sieht.",
                "Sin nodo puedes usar un servidor público, sabiendo que ve tus direcciones.",
                "Sem um nó você pode usar um servidor público, sabendo que ele vê os seus endereços.",
                "Senza nodo puoi usare un server pubblico – sapendo che vede i tuoi indirizzi.",
                "Bez węzła możesz użyć publicznego serwera – wiedząc, że widzi twoje adresy.",
                "Sans nœud, vous pouvez utiliser un serveur public – en sachant qu'il voit vos adresses."
            ),
            L(
                "Volitelně: Lightning přes LND na stejném uzlu pro rychlé a levné platby.",
                "Optional: Lightning via LND on the same node for fast, cheap payments.",
                "Optional: Lightning über LND auf derselben Node für schnelle, günstige Zahlungen.",
                "Opcional: Lightning mediante LND en el mismo nodo para pagos rápidos y baratos.",
                "Opcional: Lightning via LND no mesmo nó para pagamentos rápidos e baratos.",
                "Facoltativo: Lightning tramite LND sullo stesso nodo per pagamenti veloci ed economici.",
                "Opcjonalnie: Lightning przez LND na tym samym węźle do szybkich i tanich płatności.",
                "En option : Lightning via LND sur le même nœud pour des paiements rapides et bon marché."
            ),
        )
    ),
    IntroPage(
        Icons.Default.Shield, L("Začněte s malými částkami", "Start with small amounts", "Beginne mit kleinen Beträgen", "Empieza con cantidades pequeñas", "Comece com valores pequenos", "Inizia con piccoli importi", "Zacznij od małych kwot", "Commencez par de petits montants"),
        L(
            "Hayek Wallet je experimentální software s otevřeným kódem, bez bezpečnostního auditu.",
            "Hayek Wallet is experimental open-source software without a security audit.",
            "Hayek Wallet ist experimentelle Open-Source-Software ohne Sicherheitsaudit.",
            "Hayek Wallet es software experimental de código abierto sin auditoría de seguridad.",
            "A Hayek Wallet é um software experimental de código aberto sem auditoria de segurança.",
            "Hayek Wallet è software open source sperimentale senza audit di sicurezza.",
            "Hayek Wallet to eksperymentalne oprogramowanie open source bez audytu bezpieczeństwa.",
            "Hayek Wallet est un logiciel open source expérimental sans audit de sécurité."
        ),
        listOf(
            L(
                "Používejte ji na drobné částky, na úspory patří hardwarová peněženka.",
                "Use it for small amounts; savings belong on a hardware wallet.",
                "Verwende sie für kleine Beträge; Ersparnisse gehören auf eine Hardware-Wallet.",
                "Úsala para cantidades pequeñas; los ahorros deben estar en una billetera de hardware.",
                "Use-a para valores pequenos; as economias devem ficar em uma carteira de hardware.",
                "Usalo per piccoli importi; i risparmi vanno su un portafoglio hardware.",
                "Używaj go do małych kwot; oszczędności trzymaj w portfelu sprzętowym.",
                "Utilisez-le pour de petits montants ; l'épargne a sa place sur un portefeuille matériel."
            ),
            L(
                "Platby v bitcoinu nejde vrátit – vždy zkontrolujte adresu a částku.",
                "Bitcoin payments can't be reversed – always check the address and amount.",
                "Bitcoin-Zahlungen lassen sich nicht rückgängig machen – prüfe immer Adresse und Betrag.",
                "Los pagos en bitcoin no se pueden revertir: comprueba siempre la dirección y el importe.",
                "Pagamentos em bitcoin não podem ser revertidos: sempre confira o endereço e o valor.",
                "I pagamenti in bitcoin non si possono annullare – controlla sempre indirizzo e importo.",
                "Płatności w bitcoinie nie da się cofnąć – zawsze sprawdzaj adres i kwotę.",
                "Les paiements en bitcoin sont irréversibles – vérifiez toujours l'adresse et le montant."
            ),
            L(
                "Telefon chraňte zámkem obrazovky; peněženka navíc vyžaduje otisk prstu.",
                "Protect your phone with a screen lock; the wallet also requires your fingerprint.",
                "Schütze dein Telefon mit einer Bildschirmsperre; die Wallet verlangt zusätzlich deinen Fingerabdruck.",
                "Protege tu teléfono con un bloqueo de pantalla; la billetera además exige tu huella dactilar.",
                "Proteja seu telefone com um bloqueio de tela; a carteira também exige a sua impressão digital.",
                "Proteggi il telefono con il blocco schermo; il portafoglio richiede anche l'impronta digitale.",
                "Zabezpiecz telefon blokadą ekranu; portfel wymaga też odcisku palca.",
                "Protégez votre téléphone par un verrouillage d'écran ; le portefeuille demande aussi votre empreinte digitale."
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
            if (!last) TextButton(onClick = { vm.finishIntro(back) }) { Text(L("Přeskočit", "Skip", "Überspringen", "Omitir", "Pular", "Salta", "Pomiń", "Passer")) }
            Spacer(Modifier.weight(1f))
            HayekButton(onClick = {
                if (last) vm.finishIntro(back) else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }, Modifier.height(52.dp)) {
                Text(if (last) L("Rozumím, pojďme na to", "Got it, let's go", "Verstanden, los geht's", "Entendido, vamos", "Entendi, vamos lá", "Capito, iniziamo", "Rozumiem, zaczynamy", "Compris, c'est parti") else L("Další", "Next", "Weiter", "Siguiente", "Avançar", "Avanti", "Dalej", "Suivant"))
                if (!last) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.ChevronRight, null)
                }
            }
        }
    }
}
