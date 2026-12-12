package io.github.milahajek.hayek

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity

@Composable
fun SettingsScreen(vm: WalletViewModel, act: FragmentActivity) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf(vm.serverUrl) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(
            L("Server (váš uzel nebo veřejný)", "Server (your node or a public one)", "Server (deine Node oder ein öffentlicher)", "Servidor (tu nodo o uno público)", "Servidor (seu nó ou um público)"),
            fontSize = 20.sp, fontWeight = FontWeight.Bold
        )
        Text(
            L(
                "Na RaspiBlitzu: Fulcrum ssl://IP:50022 (tcp 50021), ElectRS ssl://IP:50002 (tcp 50001).",
                "On RaspiBlitz: Fulcrum ssl://IP:50022 (tcp 50021), ElectRS ssl://IP:50002 (tcp 50001).",
                "Auf dem RaspiBlitz: Fulcrum ssl://IP:50022 (tcp 50021), ElectRS ssl://IP:50002 (tcp 50001).",
                "En RaspiBlitz: Fulcrum ssl://IP:50022 (tcp 50021), ElectRS ssl://IP:50002 (tcp 50001).",
                "No RaspiBlitz: Fulcrum ssl://IP:50022 (tcp 50021), ElectRS ssl://IP:50002 (tcp 50001)."
            ),
            fontSize = 14.sp
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = url, onValueChange = { url = it.trim() }, label = { Text(L("Adresa serveru", "Server address", "Serveradresse", "Dirección del servidor", "Endereço do servidor")) },
            placeholder = { Text("ssl://IP-uzlu:50002") },
            trailingIcon = {
                if (url.isNotEmpty()) IconButton(onClick = { url = "" }) {
                    Icon(Icons.Default.Close, L("Vymazat", "Clear", "Leeren", "Borrar", "Limpar"))
                }
            },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false)
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(onClick = { vm.testServer(url) }, enabled = !vm.busy, modifier = Modifier.weight(1f)) {
                Text(L("Vyzkoušet", "Test", "Testen", "Probar", "Testar"))
            }
            HayekButton(
                onClick = {
                    if (vm.hasWallet) act.auth(vm, L("Změnit server", "Change server", "Server ändern", "Cambiar servidor", "Trocar servidor"), strong = true) {
                        vm.saveServer(url)
                    }
                    else vm.saveServer(url)
                },
                modifier = Modifier.weight(1f)
            ) { Text(L("Uložit", "Save", "Speichern", "Guardar", "Salvar")) }
        }
        Spacer(Modifier.height(8.dp))
        if (!isPublicServer(url)) Text(
            L(
                "Telefon musí být ve stejné síti jako uzel, nebo připojený domů přes VPN (např. WireGuard). Aplikace se sama od sebe nikdy nepřipojí k cizímu serveru.",
                "The phone must be on the same network as the node, or connected home via VPN (e.g. WireGuard). The app never connects to a foreign server on its own.",
                "Das Telefon muss im selben Netz wie die Node sein oder per VPN (z. B. WireGuard) nach Hause verbunden. Die App verbindet sich nie von sich aus mit einem fremden Server.",
                "El teléfono debe estar en la misma red que el nodo o conectado a casa por VPN (p. ej. WireGuard). La app nunca se conecta por su cuenta a un servidor ajeno.",
                "O telefone precisa estar na mesma rede do nó ou conectado à sua casa por VPN (ex.: WireGuard). O app nunca se conecta sozinho a um servidor de terceiros."
            ),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Certifikát uzlu (připnutí)
        @Suppress("UNUSED_VARIABLE") val pv = vm.pinVersion
        val fp = vm.pinnedFingerprint(url)
        var confirmForget by remember { mutableStateOf(false) }
        Spacer(Modifier.height(10.dp))
        var pickPublic by remember { mutableStateOf(false) }
        when {
            isPublicServer(url) -> GlassCard(
                Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = HayekOrange)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Public, null, tint = HayekOrange)
                        Spacer(Modifier.width(8.dp))
                        Text(L("Veřejný server", "Public server", "Öffentlicher Server", "Servidor público", "Servidor público"), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        L(
                            "Provozovatel serveru vidí všechny adresy této peněženky, její zůstatek, historii a vaši IP adresu. ",
                            "The server operator sees all addresses of this wallet, its balance, history and your IP address. ",
                            "Der Betreiber des Servers sieht alle Adressen dieser Wallet, ihr Guthaben, den Verlauf und deine IP-Adresse. ",
                            "El operador del servidor ve todas las direcciones de esta billetera, su saldo, su historial y tu dirección IP. ",
                            "O operador do servidor vê todos os endereços desta carteira, o saldo, o histórico e o seu endereço IP. "
                        ) +
                            L(
                                "Ke klíčům se nedostane a nic utratit nemůže. Pro soukromí doporučujeme vlastní uzel.",
                                "They can't reach the keys and can't spend anything. For privacy we recommend your own node.",
                                "An die Schlüssel kommt er nicht heran und kann nichts ausgeben. Für die Privatsphäre empfehlen wir eine eigene Node.",
                                "No puede acceder a las claves ni gastar nada. Para tener privacidad recomendamos tu propio nodo.",
                                "Ele não consegue chegar às chaves e não pode gastar nada. Para ter privacidade, recomendamos o seu próprio nó."
                            ),
                        fontSize = 12.sp
                    )
                }
            }
            url.startsWith("tcp://") -> Text(
                L(
                    "⚠ tcp:// je nešifrované spojení – kdokoli ve stejné síti vidí, na které adresy se peněženka ptá, a může podvrhnout i zůstatky a poplatky. Jde jen v domácí síti a na pozadí se přes něj nic nekontroluje. Doporučujeme ssl://.",
                    "⚠ tcp:// is an unencrypted connection – anyone on the same network can see which addresses the wallet asks about and can also fake balances and fees. It only works on a home network and nothing is checked over it in the background. We recommend ssl://.",
                    "⚠ tcp:// ist eine unverschlüsselte Verbindung – jeder im selben Netz kann sehen, nach welchen Adressen die Wallet fragt, und kann auch Guthaben und Gebühren fälschen. Sie funktioniert nur im Heimnetz, und im Hintergrund wird darüber nichts abgefragt. Wir empfehlen ssl://.",
                    "⚠ tcp:// es una conexión sin cifrar: cualquiera en la misma red puede ver por qué direcciones pregunta la billetera y también falsear saldos y comisiones. Solo funciona en una red doméstica y por ella no se comprueba nada en segundo plano. Recomendamos ssl://.",
                    "⚠ tcp:// é uma conexão sem criptografia: qualquer pessoa na mesma rede pode ver sobre quais endereços a carteira pergunta e também falsificar saldos e taxas. Só funciona em uma rede doméstica e nada é verificado por ela em segundo plano. Recomendamos ssl://."
                ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.error
            )
            fp != null -> GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.VerifiedUser, null, tint = Color(0xFF2E9E4F))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            L("Certifikát uzlu je připnutý", "The node certificate is pinned", "Das Zertifikat der Node ist gepinnt", "El certificado del nodo está fijado", "O certificado do nó está fixado"),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        L(
                            "Peněženka se připojí jen k serveru s tímto certifikátem. Kdyby se někdo vydával za váš uzel, spojení odmítne.",
                            "The wallet only connects to a server with this certificate. If someone impersonated your node, the connection would be refused.",
                            "Die Wallet verbindet sich nur mit einem Server mit diesem Zertifikat. Gäbe sich jemand als deine Node aus, würde die Verbindung abgelehnt.",
                            "La billetera solo se conecta a un servidor con este certificado. Si alguien suplantara tu nodo, la conexión se rechazaría.",
                            "A carteira só se conecta a um servidor com este certificado. Se alguém se passasse pelo seu nó, a conexão seria recusada."
                        ),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "SHA-256: " + fp.chunked(24).joinToString("\n"),
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    GlassButton(onClick = { confirmForget = true }, Modifier.fillMaxWidth()) {
                        Text(L("Zapomenout certifikát", "Forget certificate", "Zertifikat vergessen", "Olvidar certificado", "Esquecer certificado"))
                    }
                }
            }
            url.startsWith("ssl://") -> Text(
                L(
                    "Certifikát uzlu se uloží (připne) při prvním spojení. Pak už peněženka jiný nepřijme.",
                    "The node certificate is saved (pinned) on the first connection. After that the wallet won't accept another one.",
                    "Das Zertifikat der Node wird bei der ersten Verbindung gespeichert (gepinnt). Danach akzeptiert die Wallet kein anderes.",
                    "El certificado del nodo se guarda (se fija) en la primera conexión. Después la billetera no aceptará otro.",
                    "O certificado do nó é salvo (fixado) na primeira conexão. Depois disso a carteira não aceita outro."
                ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // Návrat k vlastnímu uzlu jedním klepnutím (např. po vyzkoušení veřejného serveru).
        vm.lastOwnServer?.takeIf { it != normalizeServerUrl(url) && it != vm.serverUrl }?.let { own ->
            Spacer(Modifier.height(8.dp))
            HayekButton(
                onClick = {
                    url = own
                    if (vm.hasWallet) act.auth(vm, L("Změnit server", "Change server", "Server ändern", "Cambiar servidor", "Trocar servidor"), strong = true) {
                        vm.saveServer(own)
                    }
                    else vm.saveServer(own)
                },
                Modifier.fillMaxWidth()
            ) {
                Text(
                    L(
                        "Zpět na vlastní uzel (${own.substringAfter("://")})",
                        "Back to my own node (${own.substringAfter("://")})",
                        "Zurück zur eigenen Node (${own.substringAfter("://")})",
                        "Volver a mi propio nodo (${own.substringAfter("://")})",
                        "Voltar para o meu próprio nó (${own.substringAfter("://")})"
                    )
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        GlassButton(onClick = { pickPublic = true }, Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Public, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Nemám vlastní uzel – veřejný server", "I have no node – public server", "Ich habe keine Node – öffentlicher Server", "No tengo nodo: servidor público", "Não tenho nó: servidor público"))
        }
        if (pickPublic) {
            AlertDialog(
                onDismissRequest = { pickPublic = false },
                title = { Text(L("Veřejný server", "Public server", "Öffentlicher Server", "Servidor público", "Servidor público")) },
                text = {
                    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                        PublicServerPicker(vm) { name, u ->
                            url = u
                            pickPublic = false
                            if (vm.hasWallet) act.auth(vm, L("Změnit server", "Change server", "Server ändern", "Cambiar servidor", "Trocar servidor"), strong = true) {
                                vm.saveServer(u)
                            }
                            else vm.saveServer(u)
                            vm.message = L(
                                "Peněženka teď používá veřejný server $name.\nNa svůj uzel se vrátíte zadáním jeho adresy a Uložit.",
                                "The wallet now uses the public server $name.\nTo return to your node, enter its address and Save.",
                                "Die Wallet verwendet jetzt den öffentlichen Server $name.\nUm zu deiner Node zurückzukehren, gib ihre Adresse ein und tippe auf Speichern.",
                                "La billetera usa ahora el servidor público $name.\nPara volver a tu nodo, introduce su dirección y pulsa Guardar.",
                                "A carteira agora usa o servidor público $name.\nPara voltar ao seu nó, digite o endereço dele e toque em Salvar."
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { pickPublic = false }) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar")) } }
            )
        }
        if (confirmForget) AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(L("Zapomenout certifikát?", "Forget certificate?", "Zertifikat vergessen?", "¿Olvidar certificado?", "Esquecer certificado?")) },
            text = {
                Text(
                    L(
                        "Udělejte to jen tehdy, když jste certifikát na uzlu sami změnili (reinstalace, aktualizace). Při příštím spojení se uloží nový certifikát – ať je jakýkoli.",
                        "Only do this if you changed the certificate on the node yourself (reinstall, update). On the next connection a new certificate will be saved – whatever it is.",
                        "Tu das nur, wenn du das Zertifikat auf der Node selbst geändert hast (Neuinstallation, Update). Bei der nächsten Verbindung wird ein neues Zertifikat gespeichert – egal welches.",
                        "Hazlo solo si has cambiado tú el certificado en el nodo (reinstalación, actualización). En la próxima conexión se guardará un certificado nuevo, sea cual sea.",
                        "Faça isso apenas se você mesmo trocou o certificado no nó (reinstalação, atualização). Na próxima conexão um novo certificado será salvo, seja ele qual for."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmForget = false
                        if (vm.hasWallet) act.auth(
                            vm, L("Zapomenout certifikát", "Forget certificate", "Zertifikat vergessen", "Olvidar certificado", "Esquecer certificado"), strong = true
                        ) {
                            vm.forgetPin(url)
                        } else vm.forgetPin(url)
                    }
                ) { Text(L("Zapomenout", "Forget", "Vergessen", "Olvidar", "Esquecer")) }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar")) } }
        )

        if (vm.isOpen) {
            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            LnSettingsSection(vm, act)
        }

        HorizontalDivider(Modifier.padding(vertical = 20.dp))
        Text(
            L("Prohlížeč bloků (váš Mempool)", "Block explorer (your Mempool)", "Block-Explorer (dein Mempool)", "Explorador de bloques (tu Mempool)", "Explorador de blocos (seu Mempool)"),
            fontSize = 20.sp, fontWeight = FontWeight.Bold
        )
        Text(
            L(
                "Klepnutí na transakci ji otevře v Mempoolu na vašem RaspiBlitzu – nikam jinam se nic neposílá. Prázdné pole = odkazy vypnuté.",
                "Tapping a transaction opens it in Mempool on your RaspiBlitz – nothing is sent anywhere else. Empty field = links off.",
                "Ein Tipp auf eine Transaktion öffnet sie in Mempool auf deinem RaspiBlitz – nirgendwo sonst wird etwas hingesendet. Leeres Feld = Links aus.",
                "Al tocar una transacción se abre en Mempool en tu RaspiBlitz; no se envía nada a ningún otro sitio. Campo vacío = enlaces desactivados.",
                "Tocar em uma transação a abre no Mempool do seu RaspiBlitz; nada é enviado a nenhum outro lugar. Campo vazio = links desativados."
            ),
            fontSize = 14.sp
        )
        Spacer(Modifier.height(8.dp))
        var exp by remember { mutableStateOf(vm.explorerUrl) }
        val expFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        // Příchod z hlášky „Odkazy jsou vypnuté“: kurzor rovnou do políčka (Compose k němu sám odroluje).
        LaunchedEffect(Unit) {
            if (vm.focusExplorerSetting) {
                vm.focusExplorerSetting = false
                kotlinx.coroutines.delay(300)   // až se obrazovka rozloží
                runCatching { expFocus.requestFocus() }
            }
        }
        OutlinedTextField(
            value = exp, onValueChange = { exp = it.trim() }, label = { Text(L("Adresa Mempoolu", "Mempool address", "Mempool-Adresse", "Dirección de Mempool", "Endereço do Mempool")) },
            placeholder = { Text("http://IP-uzlu:4080") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().focusRequester(expFocus),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false)
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(
                onClick = { if (exp.isNotBlank()) openUrl(ctx, exp) }, enabled = exp.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) { Text(L("Otevřít", "Open", "Öffnen", "Abrir", "Abrir")) }
            HayekButton(onClick = {
                if (exp.isNotBlank() && !isWebUrl(exp)) {
                    vm.message = L(
                        "Adresa musí začínat http:// nebo https://",
                        "The address must start with http:// or https://",
                        "Die Adresse muss mit http:// oder https:// beginnen",
                        "La dirección debe empezar por http:// o https://",
                        "O endereço deve começar com http:// ou https://"
                    )
                    return@HayekButton
                }
                val save = {
                    vm.setExplorer(exp)
                    vm.message = if (exp.isBlank()) L("Odkazy na transakce vypnuty.", "Transaction links off.", "Transaktionslinks aus.", "Enlaces de transacciones desactivados.", "Links de transações desativados.")
                    else L("Uloženo.", "Saved.", "Gespeichert.", "Guardado.", "Salvo.")
                }
                if (vm.hasWallet) act.auth(vm, L("Změnit průzkumník", "Change explorer", "Explorer ändern", "Cambiar explorador", "Trocar explorador"), strong = true) {
                    save()
                } else save()
            }, modifier = Modifier.weight(1f)) { Text(L("Uložit", "Save", "Speichern", "Guardar", "Salvar")) }
        }
        Text(
            L(
                "RaspiBlitz: http://IP:4080, nebo https://IP:4081 (prohlížeč upozorní na vlastní certifikát).",
                "RaspiBlitz: http://IP:4080, or https://IP:4081 (the browser will warn about the self-signed certificate).",
                "RaspiBlitz: http://IP:4080 oder https://IP:4081 (der Browser warnt vor dem selbstsignierten Zertifikat).",
                "RaspiBlitz: http://IP:4080 o https://IP:4081 (el navegador avisará del certificado autofirmado).",
                "RaspiBlitz: http://IP:4080 ou https://IP:4081 (o navegador vai avisar sobre o certificado autoassinado)."
            ),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider(Modifier.padding(vertical = 20.dp))
        Text(L("Vzhled", "Appearance", "Erscheinungsbild", "Apariencia", "Aparência"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(L("Podle telefonu", "System", "System", "Sistema", "Sistema"), L("Světlý", "Light", "Hell", "Claro", "Claro"), L("Tmavý", "Dark", "Dunkel", "Oscuro", "Escuro"), L("Černý", "Black", "Schwarz", "Negro", "Preto")).forEachIndexed { i, label ->
                FilterChip(
                    selected = vm.theme == i, onClick = { vm.setThemeMode(i) }, label = { Text(label) },
                    leadingIcon = if (vm.theme == i) {
                        { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
                    } else null
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Jazyk / Language / Sprache / Idioma", fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("auto" to L("Podle telefonu", "System", "System", "Sistema", "Sistema"), "cs" to "Čeština", "en" to "English", "de" to "Deutsch",
                "es" to "Español", "pt" to "Português").forEach {
                    (m, label) ->
                FilterChip(
                    selected = Lang.mode == m, onClick = { Lang.set(ctx, m) }, label = { Text(label) },
                    leadingIcon = if (Lang.mode == m) {
                        { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
                    } else null
                )
            }
        }

        if (vm.isOpen) {
            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            WalletsSection(vm, act)
            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            var showContacts by remember { mutableStateOf(false) }
            GlassButton(onClick = { showContacts = true }, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Person, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Adresář (${vm.contacts.size})", "Address book (${vm.contacts.size})", "Adressbuch (${vm.contacts.size})", "Libreta de direcciones (${vm.contacts.size})", "Agenda de endereços (${vm.contacts.size})"))
            }
            if (showContacts) ContactsDialog(vm, onDismiss = { showContacts = false })
            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            LabelsSection(vm, act)
            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            NotifySection(vm)
            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            DustSection(vm)
            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            MinersSection(vm)
            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            Text(L("Bezpečnost", "Security", "Sicherheit", "Seguridad", "Segurança"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            vm.keyLevel?.let { lvl ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    Icon(
                        Icons.Default.Shield, null,
                        tint = if (lvl == "STRONGBOX") Color(0xFF2E9E5B) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(when (lvl) {
                        "STRONGBOX" -> L(
                            "Klíč peněženky je ve StrongBoxu – samostatném bezpečnostním čipu telefonu.",
                            "The wallet key is in StrongBox – the phone's separate security chip.",
                            "Der Wallet-Schlüssel liegt in StrongBox – dem separaten Sicherheitschip des Telefons.",
                            "La clave de la billetera está en StrongBox, el chip de seguridad independiente del teléfono.",
                            "A chave da carteira está no StrongBox, o chip de segurança separado do telefone."
                        )
                        "TEE" -> L(
                            "Klíč peněženky je v chráněné části procesoru (TEE). Telefon StrongBox nemá.",
                            "The wallet key is in the processor's protected area (TEE). This phone has no StrongBox.",
                            "Der Wallet-Schlüssel liegt im geschützten Bereich des Prozessors (TEE). Dieses Telefon hat keine StrongBox.",
                            "La clave de la billetera está en la zona protegida del procesador (TEE). Este teléfono no tiene StrongBox.",
                            "A chave da carteira está na área protegida do processador (TEE). Este telefone não tem StrongBox."
                        )
                        else -> L(
                            "Klíč peněženky je chráněn jen softwarově.",
                            "The wallet key is protected by software only.",
                            "Der Wallet-Schlüssel ist nur durch Software geschützt.",
                            "La clave de la billetera está protegida solo por software.",
                            "A chave da carteira é protegida apenas por software."
                        )
                    }, fontSize = 13.sp)
                }
            }
            if (vm.wallets.any { !it.isWatch }) {
                if (vm.allSealed) Text(
                    L(
                        "🔐 Slova jsou zamčená klíčem v čipu telefonu – rozšifrují se jen na okamžik podpisu nebo zobrazení.",
                        "🔐 The words are locked with a key in the phone's chip – decrypted only for the moment of signing or showing them.",
                        "🔐 Die Wörter sind mit einem Schlüssel im Chip des Telefons eingeschlossen – entschlüsselt nur für den Moment des Signierens oder Anzeigens.",
                        "🔐 Las palabras están bloqueadas con una clave del chip del teléfono; solo se descifran en el momento de firmar o de mostrarlas.",
                        "🔐 As palavras estão trancadas com uma chave no chip do telefone; só são descriptografadas no momento de assinar ou de mostrá-las."
                    ),
                    fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp)
                )
                else {
                    vm.store.sealError?.let {
                        Text(
                            L(
                                "Zamčení slov do čipu se minule nepovedlo: $it",
                                "Locking the words in the chip failed last time: $it",
                                "Das Einschließen der Wörter im Chip ist beim letzten Mal fehlgeschlagen: $it",
                                "El bloqueo de las palabras en el chip falló la última vez: $it",
                                "A tranca das palavras no chip falhou da última vez: $it"
                            ),
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.error
                        )
                    }
                    GlassButton(onClick = { act.sealWallets(vm) }, Modifier.fillMaxWidth()) {
                        Text(
                            L("Zamknout slova do čipu (silnější ochrana)", "Lock the words in the chip (stronger protection)", "Wörter im Chip einschließen (stärkerer Schutz)", "Bloquear las palabras en el chip (mayor protección)", "Trancar as palavras no chip (proteção mais forte)")
                        )
                    }
                }
            }
            vm.store.canaryProblem()?.let { err ->
                Text(
                    L(
                        "⚠ Hlídání změny otisků prstů v tomhle telefonu nefunguje ($err). Odeslání stále chce otisk, ale přidaný cizí otisk appka nepozná.",
                        "⚠ Fingerprint-change detection doesn't work on this phone ($err). Sending still needs a fingerprint, but the app won't notice an added foreign fingerprint.",
                        "⚠ Die Erkennung geänderter Fingerabdrücke funktioniert auf diesem Telefon nicht ($err). Zum Senden ist weiterhin ein Fingerabdruck nötig, aber die App bemerkt einen hinzugefügten fremden Fingerabdruck nicht.",
                        "⚠ La detección de cambios de huella no funciona en este teléfono ($err). Para enviar se sigue necesitando la huella, pero la app no notará si se añade una huella ajena.",
                        "⚠ A detecção de mudança de impressão digital não funciona neste telefone ($err). Enviar ainda exige a impressão digital, mas o app não vai perceber se uma impressão digital de outra pessoa for adicionada."
                    ),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            if (!vm.watchOnly) GlassButton(onClick = { vm.screen = Screen.Seed }, Modifier.fillMaxWidth()) {
                Text(L("Zobrazit obnovovací frázi", "Show recovery phrase", "Wiederherstellungswörter anzeigen", "Mostrar la frase de recuperación", "Mostrar frase de recuperação"))
            }
            GlassButton(
                onClick = {
                    act.auth(vm, L("Zobrazit veřejný klíč", "Show public key", "Öffentlichen Schlüssel anzeigen", "Mostrar la clave pública", "Mostrar chave pública"), strong = true) { vm.screen = Screen.Export }
                },
                Modifier.fillMaxWidth()
            ) { Text(L("Veřejný klíč pro sledování (export)", "Public key for watching (export)", "Öffentlicher Schlüssel zum Beobachten (Export)", "Clave pública para solo lectura (exportar)", "Chave pública para somente leitura (exportar)")) }
            GlassButton(onClick = { vm.lockApp() }, Modifier.fillMaxWidth()) { Text(L("Zamknout teď", "Lock now", "Jetzt sperren", "Bloquear ahora", "Bloquear agora")) }
            var askShots by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(L("Povolit snímky obrazovky", "Allow screenshots", "Screenshots erlauben", "Permitir capturas de pantalla", "Permitir capturas de tela"), fontWeight = FontWeight.SemiBold)
                    Text(
                        L(
                            "Slova, hody kostkou a přístupové klíče zůstávají chráněné vždy.",
                            "Words, dice rolls and access keys always stay protected.",
                            "Wörter, Würfe und Zugangsschlüssel bleiben immer geschützt.",
                            "Las palabras, las tiradas de dados y las claves de acceso siempre permanecen protegidas.",
                            "As palavras, as jogadas de dados e as chaves de acesso ficam sempre protegidas."
                        ),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = vm.allowScreenshots,
                    onCheckedChange = { on -> if (on) askShots = true else vm.setScreenshots(false) }
                )
            }
            if (askShots) AlertDialog(
                onDismissRequest = { askShots = false },
                title = { Text(L("Povolit snímky obrazovky?", "Allow screenshots?", "Screenshots erlauben?", "¿Permitir capturas de pantalla?", "Permitir capturas de tela?")) },
                text = {
                    Text(
                        L(
                            "Na snímcích a nahrávkách obrazovky pak bude vidět váš zůstatek, adresy a transakce. Uvidí je i aplikace, které obrazovku nahrávají nebo sdílejí, a náhled v přehledu spuštěných aplikací.\n\nObrazovky se slovy, hody kostkou a klíči zůstanou chráněné.",
                            "Your balance, addresses and transactions will then be visible in screenshots and screen recordings. Apps that record or share the screen will see them too, as will the preview in recent apps.\n\nScreens with words, dice rolls and keys stay protected.",
                            "Dein Guthaben, deine Adressen und Transaktionen sind dann in Screenshots und Bildschirmaufnahmen sichtbar. Apps, die den Bildschirm aufzeichnen oder teilen, sehen sie ebenfalls, ebenso die Vorschau in den zuletzt verwendeten Apps.\n\nBildschirme mit Wörtern, Würfen und Schlüsseln bleiben geschützt.",
                            "Tu saldo, tus direcciones y tus transacciones se verán entonces en las capturas y grabaciones de pantalla. Las apps que graban o comparten la pantalla también los verán, igual que la vista previa de apps recientes.\n\nLas pantallas con palabras, tiradas de dados y claves siguen protegidas.",
                            "O seu saldo, os seus endereços e as suas transações ficarão visíveis em capturas e gravações de tela. Apps que gravam ou compartilham a tela também vão vê-los, assim como a prévia nos apps recentes.\n\nAs telas com palavras, jogadas de dados e chaves continuam protegidas."
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            askShots = false
                            act.auth(vm, L("Povolit snímky obrazovky", "Allow screenshots", "Screenshots erlauben", "Permitir capturas de pantalla", "Permitir capturas de tela"), strong = true) {
                                vm.setScreenshots(true)
                            }
                        }
                    ) { Text(L("Povolit", "Allow", "Erlauben", "Permitir", "Permitir")) }
                },
                dismissButton = { TextButton(onClick = { askShots = false }) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar")) } },
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(L("Při zamčení smazat schránku", "Clear clipboard on lock", "Zwischenablage beim Sperren leeren", "Vaciar el portapapeles al bloquear", "Limpar a área de transferência ao bloquear"), fontWeight = FontWeight.SemiBold)
                    Text(
                        L(
                            "Co v aplikaci zkopírujete (adresu, TXID, fakturu), při zamčení ze schránky zmizí. Když se aplikace zamkne až na pozadí, nemůže schránku zkontrolovat a smaže ji celou – i to, co jste mezitím zkopírovali jinde. Když aplikaci úplně zavřete, uklidí po sobě při příštím otevření – cizí obsah přitom nechá. Vlastní historii schránky v klávesnici (Samsung, Gboard) aplikace smazat neumí – tu mažete v klávesnici.",
                            "Anything you copy in the app (address, TXID, invoice) is removed from the clipboard on lock. If the app locks while in the background, it can't check the clipboard and clears it entirely – including anything you copied elsewhere in the meantime. If you close the app completely, it cleans up after itself the next time you open it, leaving other content alone. The keyboard's own clipboard history (Samsung, Gboard) can't be cleared by the app – clear it in the keyboard.",
                            "Alles, was du in der App kopierst (Adresse, TXID, Rechnung), wird beim Sperren aus der Zwischenablage entfernt. Sperrt sich die App im Hintergrund, kann sie die Zwischenablage nicht prüfen und leert sie ganz – auch das, was du inzwischen woanders kopiert hast. Schließt du die App vollständig, räumt sie beim nächsten Öffnen hinter sich auf und lässt andere Inhalte in Ruhe. Den eigenen Zwischenablage-Verlauf der Tastatur (Samsung, Gboard) kann die App nicht leeren – leere ihn in der Tastatur.",
                            "Todo lo que copies en la app (dirección, TXID, factura) se elimina del portapapeles al bloquear. Si la app se bloquea estando en segundo plano, no puede revisar el portapapeles y lo vacía por completo, incluido lo que hayas copiado en otro sitio mientras tanto. Si cierras la app del todo, limpia lo suyo la próxima vez que la abras y deja el resto intacto. El historial del portapapeles del propio teclado (Samsung, Gboard) no lo puede vaciar la app: vacíalo en el teclado.",
                            "Tudo o que você copiar no app (endereço, TXID, fatura) é removido da área de transferência ao bloquear. Se o app for bloqueado em segundo plano, ele não consegue verificar a área de transferência e a limpa por completo, inclusive o que você tiver copiado em outro lugar nesse meio-tempo. Se você fechar o app completamente, ele limpa o que é dele na próxima vez que for aberto e deixa o resto como está. O histórico da área de transferência do próprio teclado (Samsung, Gboard) não pode ser limpo pelo app: limpe-o no teclado."
                        ),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = vm.clearClipboard, onCheckedChange = { vm.setClearClipboard(it) })
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(L("Vždy vybírat mince ručně", "Always choose coins manually", "Coins immer manuell wählen", "Elegir siempre las monedas a mano", "Sempre escolher as moedas manualmente"), fontWeight = FontWeight.SemiBold)
                    Text(
                        L(
                            "Platba odejde jen z mincí, které sami vyberete v Mincích. Chrání před nechtěným spojením mincí KYC a Bez KYC.",
                            "A payment only uses coins you pick yourself in Coins. Protects against accidentally mixing KYC and No-KYC coins.",
                            "Eine Zahlung verwendet nur Coins, die du selbst unter Coins auswählst. Schützt vor versehentlichem Mischen von KYC- und No-KYC-Coins.",
                            "Un pago solo usa las monedas que eliges tú en Monedas. Protege contra mezclar por accidente monedas KYC y Sin KYC.",
                            "Um pagamento só usa as moedas que você mesmo escolher em Moedas. Protege contra misturar por engano moedas KYC e Sem KYC."
                        ),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = vm.requireCoinControl,
                    // Vypnutí ochrany soukromí chce otisk, zapnutí ne.
                    onCheckedChange = { on ->
                        if (on) vm.setRequireCoinControl(true)
                        else act.auth(vm, L("Vypnout ruční výběr mincí", "Turn off manual coin choice", "Manuelle Coin-Auswahl ausschalten", "Desactivar la elección manual de monedas", "Desativar a escolha manual de moedas"), strong = true) { vm.setRequireCoinControl(false) }
                    }
                )
            }
            Spacer(Modifier.height(20.dp))
            GlassButton(
                onClick = { confirmDelete = true }, Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(
                    if (vm.wallets.size > 1) L(
                        "Smazat peněženku „${vm.walletName(vm.activeId)}“ z telefonu",
                        "Delete wallet „${vm.walletName(vm.activeId)}“ from phone",
                        "Wallet „${vm.walletName(vm.activeId)}“ vom Telefon löschen",
                        "Eliminar la billetera „${vm.walletName(vm.activeId)}“ del teléfono",
                        "Excluir a carteira „${vm.walletName(vm.activeId)}“ do telefone"
                    ) else L("Smazat peněženku z telefonu", "Delete wallet from phone", "Wallet vom Telefon löschen", "Eliminar la billetera del teléfono", "Excluir a carteira do telefone")
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 20.dp))
        GlassButton(onClick = { vm.screen = Screen.Intro(Screen.Settings) }, Modifier.fillMaxWidth()) {
            Icon(Icons.Default.School, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Průvodce: proč kostky, slova a vlastní uzel", "Guide: why dice, words and your own node", "Anleitung: Warum Würfel, Wörter und eigene Node", "Guía: por qué dados, palabras y tu propio nodo", "Guia: por que dados, palavras e o seu próprio nó"))
        }

        // Podpora vývoje – adresa pro dary
        HorizontalDivider(Modifier.padding(vertical = 20.dp))
        Text(L("Podpořit vývoj", "Support development", "Entwicklung unterstützen", "Apoyar el desarrollo", "Apoiar o desenvolvimento"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            L(
                "Hayek Wallet je zdarma a s otevřeným kódem. Pokud vám je užitečná, můžete přispět libovolnou částkou v bitcoinech.",
                "Hayek Wallet is free and open source. If you find it useful, you can contribute any amount in bitcoin.",
                "Hayek Wallet ist kostenlos und Open Source. Wenn sie dir nützt, kannst du einen beliebigen Betrag in Bitcoin beitragen.",
                "Hayek Wallet es gratuita y de código abierto. Si te resulta útil, puedes aportar cualquier cantidad en bitcoin.",
                "A Hayek Wallet é gratuita e de código aberto. Se ela for útil para você, é possível contribuir com qualquer valor em bitcoin."
            ),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        val donateQr = remember { qrBitmap("bitcoin:$DONATION_ADDRESS?label=Hayek%20Wallet") }
        Image(donateQr.asImageBitmap(), L("QR kód adresy pro dary", "Donation address QR code", "QR-Code der Spendenadresse", "Código QR de la dirección de donación", "Código QR do endereço de doação"),
            Modifier.size(200.dp).align(Alignment.CenterHorizontally).background(Color.White).padding(6.dp))
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.text.selection.SelectionContainer(Modifier.align(Alignment.CenterHorizontally)) {
            Text(
                DONATION_ADDRESS.chunked(4).joinToString(" "),
                fontFamily = FontFamily.Monospace, fontSize = 13.sp, textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(
                onClick = {
                    copy(ctx, DONATION_ADDRESS)
                    vm.message = L("Adresa pro dary zkopírována. Děkujeme!", "Donation address copied. Thank you!", "Spendenadresse kopiert. Danke!", "Dirección de donación copiada. ¡Gracias!", "Endereço de doação copiado. Obrigado!")
                },
                Modifier.weight(1f)
            ) {
                Icon(Icons.Default.ContentCopy, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Kopírovat", "Copy", "Kopieren", "Copiar", "Copiar"))
            }
            // Na Google Play jen QR kód a adresa – tlačítko, které by platbu vývojáři rovnou připravilo, tam být nesmí.
            if (!BuildConfig.PLAY && vm.isOpen && !vm.watchOnly) HayekButton(
                onClick = {
                    vm.sendPrefill = DONATION_ADDRESS
                    vm.openSend()
                },
                Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Favorite, null)
                Spacer(Modifier.width(6.dp))
                Text(L("Přispět", "Donate", "Spenden", "Donar", "Doar"))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            L(
                "Aplikace nesbírá žádné údaje – nemá účty, analytiku ani reklamy.",
                "The app collects no data – no accounts, analytics or ads.",
                "Die App sammelt keine Daten – keine Konten, keine Analytik, keine Werbung.",
                "La app no recoge ningún dato: sin cuentas, analíticas ni anuncios.",
                "O app não coleta nenhum dado: sem contas, análises ou anúncios."
            ),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally), textAlign = TextAlign.Center
        )
        TextButton(onClick = { openUrl(ctx, PRIVACY_URL) }, Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(L("Zásady ochrany soukromí", "Privacy policy", "Datenschutzerklärung", "Política de privacidad", "Política de privacidade"))
        }
        // Verze a původ instalace – hodí se při hlášení chyb.
        Text(
            "Hayek Wallet ${BuildConfig.VERSION_NAME} · " + if (BuildConfig.PLAY) "Google Play" else "GitHub",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(24.dp))
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = {
                Text(
                    if (vm.wallets.size > 1) L(
                        "Smazat peněženku „${vm.walletName(vm.activeId)}“?",
                        "Delete wallet „${vm.walletName(vm.activeId)}“?",
                        "Wallet „${vm.walletName(vm.activeId)}“ löschen?",
                        "¿Eliminar la billetera „${vm.walletName(vm.activeId)}“?",
                        "Excluir a carteira „${vm.walletName(vm.activeId)}“?"
                    ) else L("Smazat peněženku?", "Delete wallet?", "Wallet löschen?", "¿Eliminar la billetera?", "Excluir a carteira?")
                )
            },
            text = { Text(
                (if (vm.watchOnly) L(
                    "Sledovací peněženka zmizí z telefonu. Klíče zůstávají na hardwarové peněžence (Coldcardu), sledování obnovíte novým načtením veřejného klíče.",
                    "The watch-only wallet will disappear from the phone. The keys stay on the hardware wallet (Coldcard); you can watch it again by loading the public key.",
                    "Die Watch-only-Wallet verschwindet vom Telefon. Die Schlüssel bleiben auf der Hardware-Wallet (Coldcard); du kannst sie wieder beobachten, indem du den öffentlichen Schlüssel lädst.",
                    "La billetera de solo lectura desaparecerá del teléfono. Las claves siguen en la billetera de hardware (Coldcard); puedes volver a verla cargando la clave pública.",
                    "A carteira somente leitura vai desaparecer do telefone. As chaves continuam na carteira de hardware (Coldcard); você pode voltar a acompanhá-la carregando a chave pública."
                )
                else L(
                    "Peněženka zmizí z telefonu. Bitcoiny zůstanou na blockchainu, ale dostanete se k nim JEN pomocí zapsaných slov. Máte je opravdu zapsaná?",
                    "The wallet will disappear from the phone. The bitcoin stays on the blockchain, but you can reach it ONLY with the written words. Do you really have them written down?",
                    "Die Wallet verschwindet vom Telefon. Die Bitcoin bleiben auf der Blockchain, aber du kommst NUR mit den aufgeschriebenen Wörtern daran. Hast du sie wirklich aufgeschrieben?",
                    "La billetera desaparecerá del teléfono. Los bitcoins siguen en la blockchain, pero SOLO podrás acceder a ellos con las palabras escritas. ¿De verdad las tienes anotadas?",
                    "A carteira vai desaparecer do telefone. Os bitcoins continuam na blockchain, mas você SÓ consegue acessá-los com as palavras anotadas. Você realmente as tem anotadas?"
                )) +
                    if (vm.wallets.size > 1) L(
                        "\n\nOstatní peněženky zůstanou beze změny.",
                        "\n\nThe other wallets stay unchanged.",
                        "\n\nDie anderen Wallets bleiben unverändert.",
                        "\n\nLas demás billeteras no cambian.",
                        "\n\nAs outras carteiras não mudam."
                    ) else ""
            ) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        act.auth(vm, L("Smazat peněženku", "Delete wallet", "Wallet löschen", "Eliminar billetera", "Excluir carteira"), strong = true) { vm.deleteWallet() }
                    }
                ) { Text(L("Smazat", "Delete", "Löschen", "Eliminar", "Excluir")) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar")) } }
        )
    }
}

/** Těžaři v domácí síti: přidat / odebrat adresu. Výkon se pak ukazuje ve Stavu sítě a na widgetu. */
@Composable
private fun MinersSection(vm: WalletViewModel) {
    Text(L("Těžaři", "Miners", "Miner", "Mineros", "Mineradores"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text(
        L(
            "Bitaxe, NerdAxe, NerdQAxe nebo Avalon v domácí síti (i přes VPN domů). Zadejte jejich IP adresu (v routeru jim nastavte pevnou). Hayek z nich jen čte výkon a teplotu, nic nemění a nic neposílá do internetu.",
            "Bitaxe, NerdAxe, NerdQAxe or Avalon on your home network. Enter their IP address (give them a fixed one in your router). Hayek only reads hashrate and temperature, changes nothing and sends nothing to the internet.",
            "Bitaxe, NerdAxe, NerdQAxe oder Avalon in deinem Heimnetz. Gib ihre IP-Adresse ein (vergib im Router eine feste). Hayek liest nur Hashrate und Temperatur, ändert nichts und sendet nichts ins Internet.",
            "Bitaxe, NerdAxe, NerdQAxe o Avalon en tu red doméstica. Introduce su dirección IP (asígnales una fija en el router). Hayek solo lee el hashrate y la temperatura, no cambia nada y no envía nada a internet.",
            "Bitaxe, NerdAxe, NerdQAxe ou Avalon na sua rede doméstica. Digite o endereço IP deles (defina um fixo no roteador). A Hayek só lê o hashrate e a temperatura, não altera nada e não envia nada para a internet."
        ),
        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(8.dp))
    vm.minerHosts.forEach { h ->
        val m = vm.miners?.firstOrNull { it.host == h }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m?.name?.takeIf { it.isNotBlank() && it != h } ?: h, fontWeight = FontWeight.Medium)
                Text(when {
                    m == null -> h
                    !m.online -> L("$h · nedostupný", "$h · unreachable", "$h · nicht erreichbar", "$h · inaccesible", "$h · inacessível") + (m.error?.let { " – $it" } ?: "")
                    else -> "$h · " + MinerMath.rate(m.hashrateGh)
                }, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { vm.removeMiner(h) }) { Icon(Icons.Default.Delete, L("Odebrat", "Remove", "Entfernen", "Quitar", "Remover")) }
        }
    }
    var input by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = input,
            onValueChange = {
                input = it.filter { c -> c.isDigit() || c == '.' || c == ':' }
                err = false
            },
            label = { Text(L("IP adresa těžaře", "Miner IP address", "IP-Adresse des Miners", "Dirección IP del minero", "Endereço IP do minerador")) }, placeholder = { Text("192.168.1.50") },
            singleLine = true, isError = err, modifier = Modifier.weight(1f),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri
            ),
        )
        Spacer(Modifier.width(8.dp))
        GlassButton(onClick = { if (vm.addMiner(input)) input = "" else err = true }) { Text(L("Přidat", "Add", "Hinzufügen", "Añadir", "Adicionar")) }
    }
    if (err) Text(
        L(
            "Zadejte adresu z domácí sítě, např. 192.168.1.50 (10.x, 172.16–31.x nebo 192.168.x).",
            "Enter a home-network address, e.g. 192.168.1.50 (10.x, 172.16–31.x or 192.168.x).",
            "Gib eine Adresse aus dem Heimnetz ein, z. B. 192.168.1.50 (10.x, 172.16–31.x oder 192.168.x).",
            "Introduce una dirección de red doméstica, p. ej. 192.168.1.50 (10.x, 172.16–31.x o 192.168.x).",
            "Digite um endereço de rede doméstica, ex.: 192.168.1.50 (10.x, 172.16–31.x ou 192.168.x)."
        ),
        fontSize = 12.sp, color = MaterialTheme.colorScheme.error
    )
    if (vm.minerHosts.isNotEmpty()) TextButton(onClick = { vm.refreshMiners() }) {
        Text(if (vm.minersLoading) L("Ptám se těžařů…", "Asking miners…", "Frage Miner ab…", "Consultando los mineros…", "Consultando os mineradores…") else L("Načíst stav těžařů", "Check miners", "Miner prüfen", "Comprobar mineros", "Verificar mineradores"))
    }
}
