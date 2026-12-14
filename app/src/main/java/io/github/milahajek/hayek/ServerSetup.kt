package io.github.milahajek.hayek

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Výběr veřejného serveru: nejdřív jasně, co jeho provozovatel uvidí, a teprve po souhlasu seznam.
 * Společné pro Nastavení i první spuštění.
 */
@Composable
fun PublicServerPicker(vm: WalletViewModel, onUse: (name: String, url: String) -> Unit) {
    var understood by remember { mutableStateOf(false) }
    Text(
        L(
            "Server cizího provozovatele uvidí:\n• všechny adresy této peněženky a že patří k sobě,\n• zůstatek a celou historii plateb,\n• vaši IP adresu.\n\n",
            "The operator of a foreign server will see:\n• all addresses of this wallet and that they belong together,\n• the balance and full payment history,\n• your IP address.\n\n",
            "Der Betreiber eines fremden Servers sieht:\n• alle Adressen dieser Wallet und dass sie zusammengehören,\n• das Guthaben und den gesamten Zahlungsverlauf,\n• deine IP-Adresse.\n\n",
            "El operador de un servidor ajeno verá:\n• todas las direcciones de esta billetera y que van juntas,\n• el saldo y el historial completo de pagos,\n• tu dirección IP.\n\n",
            "O operador de um servidor de terceiros verá:\n• todos os endereços desta carteira e que eles pertencem ao mesmo dono,\n• o saldo e o histórico completo de pagamentos,\n• o seu endereço IP.\n\n",
            "Il gestore di un server altrui vedrà:\n• tutti gli indirizzi di questo portafoglio e che appartengono insieme,\n• il saldo e l'intera cronologia dei pagamenti,\n• il tuo indirizzo IP.\n\n",
            "Operator obcego serwera zobaczy:\n• wszystkie adresy tego portfela i to, że należą do siebie,\n• saldo i całą historię płatności,\n• twój adres IP.\n\n",
            "L'exploitant d'un serveur tiers verra :\n• toutes les adresses de ce portefeuille et le fait qu'elles vont ensemble,\n• le solde et tout l'historique des paiements,\n• votre adresse IP.\n\n"
        ) +
            L(
                "Nedostane se ke klíčům ani ke slovům a nemůže nic utratit. Mohl by ale zatajit transakci nebo ukázat nesprávný zůstatek.\n\n",
                "They can't reach the keys or words and can't spend anything. But they could hide a transaction or show a wrong balance.\n\n",
                "An Schlüssel oder Wörter kommt er nicht heran und kann nichts ausgeben. Er könnte aber eine Transaktion verschweigen oder ein falsches Guthaben anzeigen.\n\n",
                "No puede acceder a las claves ni a las palabras y no puede gastar nada. Pero podría ocultar una transacción o mostrar un saldo incorrecto.\n\n",
                "Ele não consegue chegar às chaves nem às palavras e não pode gastar nada. Mas poderia esconder uma transação ou mostrar um saldo errado.\n\n",
                "Non può raggiungere le chiavi né le parole e non può spendere nulla. Ma potrebbe nascondere una transazione o mostrare un saldo sbagliato.\n\n",
                "Nie dosięgnie kluczy ani słów i nie może niczego wydać. Ale mógłby ukryć transakcję albo pokazać złe saldo.\n\n",
                "Il ne peut accéder ni aux clés ni aux mots et ne peut rien dépenser. Mais il pourrait cacher une transaction ou afficher un mauvais solde.\n\n"
            ) +
            L("Seznam serverů je převzatý z peněženky Sparrow.", "The server list is taken from Sparrow wallet.", "Die Serverliste stammt aus der Sparrow Wallet.", "La lista de servidores está tomada de Sparrow Wallet.", "A lista de servidores vem da Sparrow Wallet.", "L'elenco dei server è preso dal portafoglio Sparrow.", "Lista serwerów pochodzi z portfela Sparrow.", "La liste des serveurs provient du portefeuille Sparrow."),
        fontSize = 14.sp
    )
    Row(
        Modifier.fillMaxWidth().clickable { understood = !understood },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = understood, onCheckedChange = { understood = it })
        Text(L("Rozumím a přesto chci veřejný server", "I understand and still want a public server", "Ich verstehe und will trotzdem einen öffentlichen Server", "Lo entiendo y aun así quiero un servidor público", "Entendo e mesmo assim quero um servidor público", "Ho capito e voglio comunque un server pubblico", "Rozumiem i mimo to chcę serwer publiczny", "J'ai compris et je veux quand même un serveur public"), fontSize = 14.sp)
    }
    if (understood) {
        Spacer(Modifier.height(4.dp))
        Text(
            L(
                "„Vyzkoušet“ server jen otestuje (neposílá mu vaše adresy). „Použít“ ho uloží.",
                "„Test“ only tests the server (doesn't send it your addresses). „Use“ saves it.",
                "„Testen“ prüft nur den Server (sendet ihm deine Adressen nicht). „Verwenden“ speichert ihn.",
                "„Probar“ solo prueba el servidor (no le envía tus direcciones). „Usar“ lo guarda.",
                "„Testar“ apenas testa o servidor (não envia os seus endereços a ele). „Usar“ salva o servidor.",
                "«Prova» verifica solo il server (non gli invia i tuoi indirizzi). «Usa» lo salva.",
                "„Sprawdź” tylko testuje serwer (nie wysyła mu twoich adresów). „Użyj” go zapisuje.",
                "« Tester » teste seulement le serveur (sans lui envoyer vos adresses). « Utiliser » l'enregistre."
            ),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        PUBLIC_SERVERS.forEach { (name, u) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(u.removePrefix("ssl://"), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                TextButton(onClick = { vm.testServer(u) }, enabled = !vm.busy) { Text(L("Vyzkoušet", "Test", "Testen", "Probar", "Testar", "Prova", "Sprawdź", "Tester")) }
                TextButton(onClick = { onUse(name, u) }) { Text(L("Použít", "Use", "Verwenden", "Usar", "Usar", "Usa", "Użyj", "Utiliser")) }
            }
        }
    }
}

/**
 * První spuštění: kam se má peněženka připojit. Vlastní uzel (doporučeno), nebo vědomě zvolený veřejný server –
 * aplikace se sama od sebe k žádnému cizímu serveru nepřipojí.
 */
@Composable
fun ServerSetupScreen(vm: WalletViewModel) {
    var mode by remember { mutableStateOf(0) }   // 0 = nevybráno, 1 = vlastní uzel, 2 = veřejný server
    var url by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(
            L("Kam se má peněženka připojit?", "Where should the wallet connect?", "Womit soll sich die Wallet verbinden?", "¿A dónde debe conectarse la billetera?", "Onde a carteira deve se conectar?", "A cosa deve connettersi il portafoglio?", "Z czym ma się łączyć portfel?", "À quoi le portefeuille doit-il se connecter ?"),
            fontSize = 22.sp, fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            L(
                "Peněženka potřebuje server, který jí řekne zůstatek a rozešle vaše platby do sítě. Klíče ani slova mu nikdy neposílá.",
                "The wallet needs a server that tells it the balance and relays your payments to the network. It never sends it your keys or words.",
                "Die Wallet braucht einen Server, der ihr das Guthaben mitteilt und deine Zahlungen ans Netzwerk weitergibt. Deine Schlüssel oder Wörter sendet sie ihm nie.",
                "La billetera necesita un servidor que le diga el saldo y transmita tus pagos a la red. Nunca le envía tus claves ni tus palabras.",
                "A carteira precisa de um servidor que informe o saldo e transmita os seus pagamentos à rede. Ela nunca envia a ele as suas chaves ou palavras.",
                "Il portafoglio ha bisogno di un server che gli comunichi il saldo e inoltri i tuoi pagamenti alla rete. Non gli invia mai le tue chiavi né le parole.",
                "Portfel potrzebuje serwera, który poda mu saldo i przekaże twoje płatności do sieci. Nigdy nie wysyła mu twoich kluczy ani słów.",
                "Le portefeuille a besoin d'un serveur qui lui indique le solde et transmet vos paiements au réseau. Il ne lui envoie jamais vos clés ni vos mots."
            )
        )
        Spacer(Modifier.height(16.dp))

        GlassCard(Modifier.fillMaxWidth().clickable { mode = 1 }) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Home, null, tint = HayekOrange)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            L("Mám vlastní uzel", "I have my own node", "Ich habe eine eigene Node", "Tengo mi propio nodo", "Tenho meu próprio nó", "Ho un mio nodo", "Mam własny węzeł", "J'ai mon propre nœud"),
                            fontWeight = FontWeight.Bold, fontSize = 17.sp
                        )
                        Text(
                            L("Doporučeno · nejvíc soukromí", "Recommended · most private", "Empfohlen · am privatesten", "Recomendado · lo más privado", "Recomendado · mais privado", "Consigliato · il più privato", "Zalecane · najbardziej prywatne", "Recommandé · le plus confidentiel"),
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    RadioButton(selected = mode == 1, onClick = { mode = 1 })
                }
                if (mode == 1) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        L(
                            "Zadejte adresu svého Electrum serveru. Na RaspiBlitzu: Fulcrum ssl://IP:50022, ElectRS ssl://IP:50002. Telefon musí být ve stejné síti jako uzel, nebo připojený domů přes VPN.",
                            "Enter your Electrum server address. On RaspiBlitz: Fulcrum ssl://IP:50022, ElectRS ssl://IP:50002. The phone must be on the same network as the node, or connected home via VPN.",
                            "Gib die Adresse deines Electrum-Servers ein. Auf dem RaspiBlitz: Fulcrum ssl://IP:50022, ElectRS ssl://IP:50002. Das Telefon muss im selben Netz wie die Node sein oder per VPN nach Hause verbunden.",
                            "Introduce la dirección de tu servidor Electrum. En RaspiBlitz: Fulcrum ssl://IP:50022, ElectRS ssl://IP:50002. El teléfono debe estar en la misma red que el nodo o conectado a casa por VPN.",
                            "Digite o endereço do seu servidor Electrum. No RaspiBlitz: Fulcrum ssl://IP:50022, ElectRS ssl://IP:50002. O telefone precisa estar na mesma rede do nó ou conectado à sua casa por VPN.",
                            "Inserisci l'indirizzo del tuo server Electrum. Su RaspiBlitz: Fulcrum ssl://IP:50022, ElectRS ssl://IP:50002. Il telefono deve essere nella stessa rete del nodo, oppure collegato a casa tramite VPN.",
                            "Wpisz adres swojego serwera Electrum. Na RaspiBlitz: Fulcrum ssl://IP:50022, ElectRS ssl://IP:50002. Telefon musi być w tej samej sieci co węzeł albo połączony z domem przez VPN.",
                            "Saisissez l'adresse de votre serveur Electrum. Sur RaspiBlitz : Fulcrum ssl://IP:50022, ElectRS ssl://IP:50002. Le téléphone doit être sur le même réseau que le nœud, ou connecté à la maison via VPN."
                        ),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = url, onValueChange = { url = it.trim() },
                        label = { Text(L("Adresa serveru", "Server address", "Serveradresse", "Dirección del servidor", "Endereço do servidor", "Indirizzo del server", "Adres serwera", "Adresse du serveur")) },
                        placeholder = { Text("ssl://IP-uzlu:50002") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GlassButton(
                            onClick = { vm.testServer(url) }, enabled = url.isNotBlank() && !vm.busy,
                            modifier = Modifier.weight(1f)
                        ) { Text(L("Vyzkoušet", "Test", "Testen", "Probar", "Testar", "Prova", "Sprawdź", "Tester")) }
                        HayekButton(
                            onClick = { vm.chooseServer(url) }, enabled = url.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) { Text(L("Použít", "Use", "Verwenden", "Usar", "Usar", "Usa", "Użyj", "Utiliser")) }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth().clickable { mode = 2 }) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Public, null, tint = HayekOrange)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            L("Nemám uzel – veřejný server", "No node – public server", "Keine Node – öffentlicher Server", "Sin nodo: servidor público", "Sem nó: servidor público", "Nessun nodo – server pubblico", "Bez węzła – serwer publiczny", "Pas de nœud – serveur public"),
                            fontWeight = FontWeight.Bold, fontSize = 17.sp
                        )
                        Text(
                            L(
                                "Funguje hned · méně soukromí · bez Lightningu",
                                "Works right away · less private · no Lightning",
                                "Funktioniert sofort · weniger privat · kein Lightning",
                                "Funciona al instante · menos privado · sin Lightning",
                                "Funciona na hora · menos privado · sem Lightning",
                                "Funziona subito · meno privato · senza Lightning",
                                "Działa od razu · mniej prywatnie · bez Lightning",
                                "Fonctionne tout de suite · moins confidentiel · sans Lightning"
                            ),
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    RadioButton(selected = mode == 2, onClick = { mode = 2 })
                }
                if (mode == 2) {
                    Spacer(Modifier.height(8.dp))
                    PublicServerPicker(vm) { name, u ->
                        vm.chooseServer(u)
                        vm.message = L(
                            "Peněženka bude používat veřejný server $name.\nNa vlastní uzel můžete kdykoli přejít v ⚙ Nastavení.",
                            "The wallet will use the public server $name.\nYou can switch to your own node anytime in ⚙ Settings.",
                            "Die Wallet verwendet den öffentlichen Server $name.\nZur eigenen Node kannst du jederzeit unter ⚙ Einstellungen wechseln.",
                            "La billetera usará el servidor público $name.\nPuedes cambiar a tu propio nodo cuando quieras en ⚙ Ajustes.",
                            "A carteira vai usar o servidor público $name.\nVocê pode mudar para o seu próprio nó a qualquer momento em ⚙ Configurações.",
                            "Il portafoglio userà il server pubblico $name.\nPuoi passare al tuo nodo in qualsiasi momento in ⚙ Impostazioni.",
                            "Portfel użyje serwera publicznego $name.\nNa własny węzeł możesz przejść w każdej chwili w ⚙ Ustawieniach.",
                            "Le portefeuille utilisera le serveur public $name.\nVous pouvez passer à votre propre nœud à tout moment dans ⚙ Réglages."
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = { vm.skipServerSetup() }, Modifier.fillMaxWidth()) {
            Text(L("Nastavím později", "I'll set it up later", "Ich richte es später ein", "Lo configuraré más tarde", "Vou configurar depois", "Lo configuro più tardi", "Ustawię to później", "Je le configurerai plus tard"))
        }
    }
}
