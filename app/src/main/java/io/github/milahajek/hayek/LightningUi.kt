package io.github.milahajek.hayek

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bolt = Color(0xFFF7B500)
private val Green = Color(0xFF2E9E4F)

@Composable
fun LightningScreen(vm: WalletViewModel) {
    val ctx = LocalContext.current
    val b = vm.lnBalance
    val i = vm.lnInfo
    var help by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Spacer(Modifier.height(8.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Bolt, null, tint = Bolt)
                        Text(
                            "Lightning · ${i?.alias ?: vm.lnConfig?.hostPort ?: ""}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(vm.amount(b?.canSendSat ?: 0), fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text(
                        L("můžete poslat", "you can send", "kannst du senden", "puedes enviar", "você pode enviar", "puoi inviare", "możesz wysłać", "vous pouvez envoyer"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L(
                            "Můžete přijmout: ${vm.amount(b?.canReceiveSat ?: 0)}",
                            "You can receive: ${vm.amount(b?.canReceiveSat ?: 0)}",
                            "Du kannst empfangen: ${vm.amount(b?.canReceiveSat ?: 0)}",
                            "Puedes recibir: ${vm.amount(b?.canReceiveSat ?: 0)}",
                            "Você pode receber: ${vm.amount(b?.canReceiveSat ?: 0)}",
                            "Puoi ricevere: ${vm.amount(b?.canReceiveSat ?: 0)}",
                            "Możesz odebrać: ${vm.amount(b?.canReceiveSat ?: 0)}",
                            "Vous pouvez recevoir : ${vm.amount(b?.canReceiveSat ?: 0)}"
                        ),
                        fontSize = 13.sp
                    )
                }
            }
            vm.lnError?.let {
                Text(
                    it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HayekButton(onClick = { vm.openLnReceive() }, Modifier.weight(1f).height(52.dp)) {
                    Icon(Icons.AutoMirrored.Filled.CallReceived, null)
                    Spacer(Modifier.width(6.dp))
                    Text(L("Přijmout", "Receive", "Empfangen", "Recibir", "Receber", "Ricevi", "Odbierz", "Recevoir"))
                }
                HayekButton(onClick = { vm.openLnPay() }, Modifier.weight(1f).height(52.dp)) {
                    Icon(Icons.Default.Bolt, null)
                    Spacer(Modifier.width(6.dp))
                    Text(L("Zaplatit", "Pay", "Bezahlen", "Pagar", "Pagar", "Paga", "Zapłać", "Payer"))
                }
            }
            LnBackupCard(vm)
            val chans = vm.lnChannels
            Row(Modifier.padding(top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    L("Kanály", "Channels", "Kanäle", "Canales", "Canais", "Canali", "Kanały", "Canaux") + (chans?.let { " (${it.size})" } ?: ""),
                    fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { help = true }) {
                    Icon(
                        Icons.AutoMirrored.Filled.HelpOutline, L("Co je kanál?", "What is a channel?", "Was ist ein Kanal?", "¿Qué es un canal?", "O que é um canal?", "Che cos'è un canale?", "Czym jest kanał?", "Qu'est-ce qu'un canal ?"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { vm.lnRefresh() }, enabled = !vm.busy) {
                    Icon(Icons.Default.Refresh, L("Obnovit", "Refresh", "Aktualisieren", "Actualizar", "Atualizar", "Aggiorna", "Odśwież", "Actualiser"))
                }
            }
            when {
                chans == null -> Text(
                    if (vm.busy) L("Načítám kanály…", "Loading channels…", "Lade Kanäle…", "Cargando canales…", "Carregando canais…", "Caricamento canali…", "Wczytywanie kanałów…", "Chargement des canaux…")
                    else L("Kanály se nepodařilo načíst.", "Couldn't load the channels.", "Die Kanäle konnten nicht geladen werden.", "No se pudieron cargar los canales.", "Não foi possível carregar os canais.", "Impossibile caricare i canali.", "Nie udało się wczytać kanałów.", "Impossible de charger les canaux."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                chans.isEmpty() -> GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            L("Uzel zatím nemá žádný kanál", "The node has no channel yet", "Die Node hat noch keinen Kanal", "El nodo aún no tiene ningún canal", "O nó ainda não tem nenhum canal", "Il nodo non ha ancora alcun canale", "Węzeł nie ma jeszcze kanału", "Le nœud n'a encore aucun canal"),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            L(
                                "Bez kanálu nejde přes Lightning platit. Kanál se otevírá na RaspiBlitzu (lncli openchannel …).",
                                "Without a channel you can't pay over Lightning. Channels are opened on RaspiBlitz (lncli openchannel …).",
                                "Ohne Kanal kannst du nicht über Lightning bezahlen. Kanäle werden auf dem RaspiBlitz geöffnet (lncli openchannel …).",
                                "Sin un canal no puedes pagar por Lightning. Los canales se abren en RaspiBlitz (lncli openchannel …).",
                                "Sem um canal você não pode pagar pela Lightning. Os canais são abertos no RaspiBlitz (lncli openchannel …).",
                                "Senza un canale non puoi pagare tramite Lightning. I canali si aprono su RaspiBlitz (lncli openchannel …).",
                                "Bez kanału nie zapłacisz przez Lightning. Kanały otwiera się na RaspiBlitz (lncli openchannel …).",
                                "Sans canal, vous ne pouvez pas payer via Lightning. Les canaux s'ouvrent sur RaspiBlitz (lncli openchannel …)."
                            ),
                            fontSize = 13.sp
                        )
                    }
                }
                else -> chans.forEach {
                    ChannelCard(it, vm) { url -> openTx(ctx, vm, url) }
                    Spacer(Modifier.height(10.dp))
                }
            }
            Text(
                L("Historie", "History", "Verlauf", "Historial", "Histórico", "Cronologia", "Historia", "Historique"), fontWeight = FontWeight.Bold, fontSize = 17.sp,
                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
            )
            if (vm.lnHistory.isEmpty()) Text(
                if (vm.busy) L("Načítám z vašeho uzlu…", "Loading from your node…", "Lade von deiner Node…", "Cargando desde tu nodo…", "Carregando do seu nó…", "Caricamento dal tuo nodo…", "Wczytywanie z twojego węzła…", "Chargement depuis votre nœud…")
                else L("Zatím žádné Lightning platby.", "No Lightning payments yet.", "Noch keine Lightning-Zahlungen.", "Aún no hay pagos Lightning.", "Ainda não há pagamentos Lightning.", "Ancora nessun pagamento Lightning.", "Jeszcze brak płatności Lightning.", "Aucun paiement Lightning pour l'instant."),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(vm.lnHistory, key = { it.id }) { h ->
            val date = fmtDate(h.time * 1000, time = true)
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = {
                    Icon(
                        if (h.incoming) Icons.AutoMirrored.Filled.CallReceived else Icons.Default.Bolt, null,
                        tint = if (h.incoming) Green else Bolt
                    )
                },
                headlineContent = {
                    Text(
                        if (vm.hideBalance) "••••• sat" else (if (h.incoming) "+" else "−") + formatSat(h.amountSat),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                supportingContent = {
                    Text(
                        date +
                            (if (h.feeSat > 0) L(" · poplatek ${h.feeSat} sat", " · fee ${h.feeSat} sat", " · Gebühr ${h.feeSat} sat", " · comisión ${h.feeSat} sat", " · taxa ${h.feeSat} sat", " · commissione ${h.feeSat} sat", " · opłata ${h.feeSat} sat", " · frais ${h.feeSat} sat") else "") +
                            (if (h.memo.isNotBlank()) " · ${untrusted(h.memo, 60)}" else ""),
                        fontSize = 12.sp
                    )
                }
            )
            HorizontalDivider()
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (help) AlertDialog(
        onDismissRequest = { help = false },
        confirmButton = { TextButton(onClick = { help = false }) { Text(L("Rozumím", "Got it", "Verstanden", "Entendido", "Entendi", "Ho capito", "Rozumiem", "Compris")) } },
        title = { Text(L("Jak fungují kanály", "How channels work", "Wie Kanäle funktionieren", "Cómo funcionan los canales", "Como os canais funcionam", "Come funzionano i canali", "Jak działają kanały", "Comment fonctionnent les canaux")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    L(
                        "Kanál je společná „kasička“ vašeho uzlu a jednoho protějšku, zajištěná transakcí na blockchainu. Platby se pak jen přesouvají mezi oběma stranami – okamžitě a skoro zdarma.",
                        "A channel is a shared „piggy bank“ of your node and one peer, secured by a transaction on the blockchain. Payments then just move between the two sides – instantly and almost for free.",
                        "Ein Kanal ist eine gemeinsame „Spardose“ deiner Node und einer Gegenstelle, abgesichert durch eine Transaktion auf der Blockchain. Zahlungen wandern dann nur zwischen den beiden Seiten hin und her – sofort und fast kostenlos.",
                        "Un canal es una „hucha“ compartida entre tu nodo y un par, asegurada por una transacción en la blockchain. Los pagos simplemente se mueven entre los dos lados: al instante y casi gratis.",
                        "Um canal é um „cofrinho“ compartilhado entre o seu nó e um par, garantido por uma transação na blockchain. Os pagamentos simplesmente se movem entre os dois lados: na hora e quase de graça.",
                        "Un canale è un «salvadanaio» condiviso tra il tuo nodo e un peer, garantito da una transazione sulla blockchain. I pagamenti poi si spostano solo tra i due lati – all'istante e quasi gratis.",
                        "Kanał to wspólna „skarbonka” twojego węzła i jednego partnera, zabezpieczona transakcją w blockchainie. Płatności przesuwają się potem tylko między obiema stronami – natychmiast i prawie za darmo.",
                        "Un canal est une « tirelire » commune à votre nœud et à un pair, garantie par une transaction sur la blockchain. Les paiements passent ensuite simplement d'un côté à l'autre – instantanément et presque gratuitement."
                    )
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(LocalSide))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        L("Vaše strana – to můžete poslat.", "Your side – this much you can send.", "Deine Seite – so viel kannst du senden.", "Tu lado: esto es lo que puedes enviar.", "O seu lado: é quanto você pode enviar.", "Il tuo lato – questo puoi inviare.", "Twoja strona – tyle możesz wysłać.", "Votre côté – c'est ce que vous pouvez envoyer."),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(RemoteSide))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        L("Strana protějšku – tolik můžete přijmout.", "The peer's side – this much you can receive.", "Seite der Gegenstelle – so viel kannst du empfangen.", "El lado del par: esto es lo que puedes recibir.", "O lado do par: é quanto você pode receber.", "Il lato del peer – questo puoi ricevere.", "Strona partnera – tyle możesz odebrać.", "Le côté du pair – c'est ce que vous pouvez recevoir."),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    L(
                        "Když platíte, posouvá se hranice doleva (vaše strana ubývá, protějšku přibývá). Když přijímáte, posouvá se doprava. Velikost kanálu zůstává stejná.",
                        "When you pay, the boundary moves left (your side shrinks, the peer's grows). When you receive, it moves right. The channel size stays the same.",
                        "Wenn du bezahlst, wandert die Grenze nach links (deine Seite schrumpft, die der Gegenstelle wächst). Wenn du empfängst, wandert sie nach rechts. Die Größe des Kanals bleibt gleich.",
                        "Cuando pagas, el límite se mueve a la izquierda (tu lado se reduce y el del par crece). Cuando recibes, se mueve a la derecha. El tamaño del canal no cambia.",
                        "Quando você paga, a divisa se move para a esquerda (o seu lado diminui e o do par cresce). Quando você recebe, ela se move para a direita. O tamanho do canal não muda.",
                        "Quando paghi, il confine si sposta a sinistra (il tuo lato si riduce, quello del peer cresce). Quando ricevi, si sposta a destra. La dimensione del canale resta la stessa.",
                        "Gdy płacisz, granica przesuwa się w lewo (twoja strona maleje, strona partnera rośnie). Gdy odbierasz, przesuwa się w prawo. Rozmiar kanału pozostaje taki sam.",
                        "Quand vous payez, la limite se déplace vers la gauche (votre côté diminue, celui du pair augmente). Quand vous recevez, elle se déplace vers la droite. La taille du canal reste la même."
                    )
                )
                Text(
                    L(
                        "Kanál, který otevřete vy, je zezačátku celý na vaší straně – proto zatím nemůžete přijímat. Místo pro příjem vznikne, jakmile něco zaplatíte.",
                        "A channel you open is entirely on your side at first – that's why you can't receive yet. Room to receive appears once you pay something.",
                        "Ein Kanal, den du öffnest, liegt anfangs ganz auf deiner Seite – deshalb kannst du noch nichts empfangen. Platz zum Empfangen entsteht, sobald du etwas bezahlst.",
                        "Un canal que abres tú está al principio entero en tu lado; por eso todavía no puedes recibir. El espacio para recibir aparece cuando pagas algo.",
                        "Um canal que você abre fica, no início, inteiro do seu lado; por isso você ainda não consegue receber. O espaço para receber aparece depois que você paga algo.",
                        "Un canale aperto da te all'inizio è tutto dalla tua parte – per questo non puoi ancora ricevere. Lo spazio per ricevere compare quando paghi qualcosa.",
                        "Kanał otwarty przez ciebie jest na początku cały po twojej stronie – dlatego nie możesz jeszcze odbierać. Miejsce na odbiór pojawi się, gdy coś zapłacisz.",
                        "Un canal que vous ouvrez est d'abord entièrement de votre côté – c'est pourquoi vous ne pouvez pas encore recevoir. La place pour recevoir apparaît dès que vous payez quelque chose."
                    )
                )
                Text(
                    L(
                        "Malá část (rezerva, obvykle 1 %) musí na vaší straně zůstat jako pojistka a nejde utratit. Peníze v kanálu jsou pořád vaše – zavřením kanálu se vrátí na uzel.",
                        "A small part (the reserve, usually 1 %) must stay on your side as a safeguard and can't be spent. The money in the channel is still yours – closing the channel returns it to the node.",
                        "Ein kleiner Teil (die Reserve, meist 1 %) muss als Absicherung auf deiner Seite bleiben und kann nicht ausgegeben werden. Das Geld im Kanal gehört weiterhin dir – beim Schließen des Kanals geht es an die Node zurück.",
                        "Una pequeña parte (la reserva, normalmente el 1 %) debe quedarse en tu lado como garantía y no se puede gastar. El dinero del canal sigue siendo tuyo: al cerrar el canal vuelve al nodo.",
                        "Uma pequena parte (a reserva, normalmente 1 %) precisa ficar do seu lado como garantia e não pode ser gasta. O dinheiro no canal continua sendo seu: ao fechar o canal, ele volta para o nó.",
                        "Una piccola parte (la riserva, di solito l'1 %) deve restare dalla tua parte come garanzia e non si può spendere. Il denaro nel canale resta tuo – chiudendo il canale torna al nodo.",
                        "Niewielka część (rezerwa, zwykle 1 %) musi zostać po twojej stronie jako zabezpieczenie i nie można jej wydać. Pieniądze w kanale nadal są twoje – zamknięcie kanału zwraca je do węzła.",
                        "Une petite partie (la réserve, en général 1 %) doit rester de votre côté par sécurité et ne peut pas être dépensée. L'argent du canal reste à vous – fermer le canal le rend au nœud."
                    ),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

private val LocalSide = Color(0xFFF7931A)
private val RemoteSide = Color(0xFF5B8DEF)

private fun parseColor(hex: String?): Color? = runCatching {
    val h = hex!!.removePrefix("#")
    require(h.length == 6)
    Color(0xFF000000 or h.toLong(16))
}.getOrNull()

@Composable
fun ChannelCard(ch: LnChannel, vm: WalletViewModel, openUrl: (String?) -> Unit) {
    val ctx = LocalContext.current
    var expanded by remember(ch.channelPoint) { mutableStateOf(false) }
    val (statusText, statusColor) = when {
        ch.pending -> L("Otevírá se", "Opening", "Wird geöffnet", "Abriéndose", "Abrindo", "In apertura", "Otwieranie", "Ouverture") to HayekOrange
        ch.active -> L("Aktivní · ", "Active · ", "Aktiv · ", "Activo · ", "Ativo · ", "Attivo · ", "Aktywny · ", "Actif · ") +
            (if (ch.private) L("soukromý", "private", "privat", "privado", "privado", "privato", "prywatny", "privé") else L("veřejný", "public", "öffentlich", "público", "público", "pubblico", "publiczny", "public")) to Green
        else -> "Offline" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val usable = ch.active && !ch.pending
    val dim = if (usable) 1f else 0.4f
    GlassCard(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val avatar = parseColor(ch.peerColor)?.takeIf { it != Color.Black } ?: RemoteSide
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(avatar.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (ch.peerAlias.isNullOrBlank()) Icon(Icons.Default.Bolt, null, tint = avatar)
                    else Text(
                        ch.title.take(1).uppercase(), fontWeight = FontWeight.Bold, color = avatar, fontSize = 18.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(ch.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                        Spacer(Modifier.width(6.dp))
                        Text(statusText, fontSize = 12.sp, color = statusColor, maxLines = 1)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(vm.amount(ch.capacitySat), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        L("velikost", "capacity", "Kapazität", "capacidad", "capacidade", "capacità", "pojemność", "capacité"), fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            // Pruh: vaše strana vs. strana protějšku
            val total = (ch.localSat + ch.remoteSat).coerceAtLeast(1)
            val localFrac = (ch.localSat.toFloat() / total).coerceIn(0f, 1f)
            Box(
                Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))
                    .background(RemoteSide.copy(alpha = (if (ch.remoteSat > 0) 0.85f else 0.18f) * dim))
            ) {
                if (localFrac > 0f) Box(
                    Modifier.fillMaxHeight().fillMaxWidth(localFrac).clip(RoundedCornerShape(7.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFFFFB347).copy(alpha = dim), LocalSide.copy(alpha = dim))
                            )
                        )
                )
            }
            Spacer(Modifier.height(6.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (ch.pending) L("Vaše strana", "Your side", "Deine Seite", "Tu lado", "Seu lado", "Il tuo lato", "Twoja strona", "Votre côté") else L("↑ Můžete poslat", "↑ You can send", "↑ Du kannst senden", "↑ Puedes enviar", "↑ Você pode enviar", "↑ Puoi inviare", "↑ Możesz wysłać", "↑ Vous pouvez envoyer"),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        vm.amount(if (ch.pending) ch.localSat else ch.canSendSat),
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        color = LocalSide.copy(alpha = maxOf(dim, 0.7f))
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (ch.pending) L("Strana protějšku", "Peer's side", "Seite der Gegenstelle", "Lado del par", "Lado do par", "Lato del peer", "Strona partnera", "Côté du pair")
                        else L("Můžete přijmout ↓", "You can receive ↓", "Du kannst empfangen ↓", "Puedes recibir ↓", "Você pode receber ↓", "Puoi ricevere ↓", "Możesz odebrać ↓", "Vous pouvez recevoir ↓"),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        vm.amount(ch.canReceiveSat), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        color = RemoteSide.copy(alpha = maxOf(dim, 0.7f))
                    )
                }
            }
            val hint = when {
                ch.pending -> L(
                    "Kanál čeká na potvrzení v blockchainu (obvykle 3–6 bloků, do hodiny). Pak se zapne sám.",
                    "The channel is waiting for confirmation on the blockchain (usually 3–6 blocks, within an hour). Then it activates by itself.",
                    "Der Kanal wartet auf die Bestätigung in der Blockchain (meist 3–6 Blöcke, innerhalb einer Stunde). Dann wird er von selbst aktiv.",
                    "El canal espera la confirmación en la blockchain (normalmente 3–6 bloques, menos de una hora). Después se activa solo.",
                    "O canal aguarda a confirmação na blockchain (normalmente 3–6 blocos, em até uma hora). Depois ele se ativa sozinho.",
                    "Il canale attende la conferma sulla blockchain (di solito 3–6 blocchi, entro un'ora). Poi si attiva da solo.",
                    "Kanał czeka na potwierdzenie w blockchainie (zwykle 3–6 bloków, w ciągu godziny). Potem aktywuje się sam.",
                    "Le canal attend sa confirmation sur la blockchain (généralement 3–6 blocs, en moins d'une heure). Il s'active ensuite tout seul."
                )
                !ch.active -> L(
                    "Protějšek je teď nedostupný, kanálem nejde platit. Peníze jsou v bezpečí – spojení se obvykle obnoví samo.",
                    "The peer is unreachable right now, so the channel can't be used. Your money is safe – the connection usually comes back by itself.",
                    "Die Gegenstelle ist gerade nicht erreichbar, der Kanal kann daher nicht genutzt werden. Dein Geld ist sicher – die Verbindung kommt meist von selbst zurück.",
                    "El par no está accesible ahora mismo, así que el canal no se puede usar. Tu dinero está a salvo: la conexión suele volver sola.",
                    "O par está inacessível no momento, então o canal não pode ser usado. Seu dinheiro está seguro: a conexão costuma voltar sozinha.",
                    "Il peer al momento non è raggiungibile, quindi il canale non si può usare. Il tuo denaro è al sicuro – di solito la connessione torna da sola.",
                    "Partner jest teraz nieosiągalny, więc kanału nie można używać. Twoje pieniądze są bezpieczne – połączenie zwykle wraca samo.",
                    "Le pair est injoignable pour le moment, le canal ne peut donc pas être utilisé. Votre argent est en sécurité – la connexion revient généralement d'elle-même."
                )
                ch.canReceiveSat == 0L -> L(
                    "Na příjem zatím není místo. Uvolní se, jakmile přes tento kanál něco zaplatíte.",
                    "No room to receive yet. It frees up once you pay something through this channel.",
                    "Noch kein Platz zum Empfangen. Er entsteht, sobald du etwas über diesen Kanal bezahlst.",
                    "Aún no hay espacio para recibir. Se libera cuando pagas algo por este canal.",
                    "Ainda não há espaço para receber. Ele é liberado quando você paga algo por este canal.",
                    "Ancora nessuno spazio per ricevere. Si libera quando paghi qualcosa tramite questo canale.",
                    "Jeszcze brak miejsca na odbiór. Zwolni się, gdy coś zapłacisz przez ten kanał.",
                    "Pas encore de place pour recevoir. Elle se libère dès que vous payez quelque chose via ce canal."
                )
                else -> null
            }
            if (hint != null) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    if (ch.pending) Icons.Default.HourglassTop else Icons.Default.Info, null, Modifier.size(16.dp),
                    tint = if (ch.pending) HayekOrange else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(top = 12.dp)) {
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    DetailRow(L("Otevřel", "Opened by", "Geöffnet von", "Abierto por", "Aberto por", "Aperto da", "Otworzył", "Ouvert par"), if (ch.initiator) "vy" else L("protějšek", "peer", "Gegenstelle", "el par", "o par", "peer", "partner", "le pair"))
                    if (!ch.pending) DetailRow(
                        L("Rezerva (nelze utratit)", "Reserve (can't be spent)", "Reserve (nicht ausgebbar)", "Reserva (no se puede gastar)", "Reserva (não pode ser gasta)", "Riserva (non spendibile)", "Rezerwa (nie do wydania)", "Réserve (non dépensable)"), vm.amount(ch.reserveSat)
                    )
                    if (ch.sentSat > 0 || ch.receivedSat > 0) {
                        DetailRow(L("Odesláno celkem", "Sent in total", "Insgesamt gesendet", "Enviado en total", "Total enviado", "Inviato in totale", "Wysłano łącznie", "Envoyé au total"), vm.amount(ch.sentSat))
                        DetailRow(L("Přijato celkem", "Received in total", "Insgesamt empfangen", "Recibido en total", "Total recebido", "Ricevuto in totale", "Odebrano łącznie", "Reçu au total"), vm.amount(ch.receivedSat))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L("Protějšek (veřejný klíč uzlu)", "Peer (node public key)", "Gegenstelle (öffentlicher Schlüssel der Node)", "Par (clave pública del nodo)", "Par (chave pública do nó)", "Peer (chiave pubblica del nodo)", "Partner (klucz publiczny węzła)", "Pair (clé publique du nœud)"),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        ch.peerPubkey.chunked(22).joinToString("\n"),
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(
                            onClick = {
                                copy(ctx, ch.peerPubkey)
                                vm.message = L("Klíč protějšku zkopírován.", "Peer key copied.", "Schlüssel der Gegenstelle kopiert.", "Clave del par copiada.", "Chave do par copiada.", "Chiave del peer copiata.", "Skopiowano klucz partnera.", "Clé du pair copiée.")
                            },
                            Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(L("Klíč", "Key", "Schlüssel", "Clave", "Chave", "Chiave", "Klucz", "Clé"), fontSize = 13.sp)
                        }
                        GlassButton(onClick = { openUrl(vm.txLink(ch.fundingTxid)) }, Modifier.weight(1f)) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(L("Transakce", "Transactions", "Transaktionen", "Transacciones", "Transações", "Transazioni", "Transakcje", "Transactions"), fontSize = 13.sp)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    if (expanded) L("Méně", "Less", "Weniger", "Menos", "Menos", "Meno", "Mniej", "Moins") else L("Podrobnosti", "Details", "Details", "Detalles", "Detalhes", "Dettagli", "Szczegóły", "Détails"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun LnPayScreen(vm: WalletViewModel, act: FragmentActivity) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(vm.lnPrefill.also { vm.lnPrefill = "" }) }
    var amount by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    val d = vm.lnDecoded
    LaunchedEffect(Unit) { if (text.isNotBlank() && d == null) vm.lnDecode(text) }
    if (scanning) QrScanDialog(
        L("Načíst Lightning fakturu", "Scan Lightning invoice", "Lightning-Rechnung scannen", "Escanear factura Lightning", "Escanear fatura Lightning", "Scansiona fattura Lightning", "Zeskanuj fakturę Lightning", "Scanner une facture Lightning"),
        onDismiss = { scanning = false },
        onResult = { raw ->
            scanning = false
            if (LndClient.looksLikeInvoice(raw)) {
                text = raw
                vm.lnDecode(raw)
            }
            else vm.message = L(
                "QR kód neobsahuje Lightning fakturu (lnbc…).\n\n${raw.take(200)}",
                "The QR code doesn't contain a Lightning invoice (lnbc…).\n\n${raw.take(200)}",
                "Der QR-Code enthält keine Lightning-Rechnung (lnbc…).\n\n${raw.take(200)}",
                "El código QR no contiene una factura Lightning (lnbc…).\n\n${raw.take(200)}",
                "O código QR não contém uma fatura Lightning (lnbc…).\n\n${raw.take(200)}",
                "Il codice QR non contiene una fattura Lightning (lnbc…).\n\n${raw.take(200)}",
                "Kod QR nie zawiera faktury Lightning (lnbc…).\n\n${raw.take(200)}",
                "Le code QR ne contient pas de facture Lightning (lnbc…).\n\n${raw.take(200)}"
            )
        }
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Zaplatit přes Lightning", "Pay over Lightning", "Über Lightning bezahlen", "Pagar por Lightning", "Pagar pela Lightning", "Paga tramite Lightning", "Zapłać przez Lightning", "Payer via Lightning"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            L(
                "Platí váš uzel ze svého kanálu. Limit na jednu platbu: ${formatSat(vm.lnLimit)}.",
                "Your node pays from its channel. Limit per payment: ${formatSat(vm.lnLimit)}.",
                "Deine Node bezahlt aus ihrem Kanal. Limit pro Zahlung: ${formatSat(vm.lnLimit)}.",
                "Tu nodo paga desde su canal. Límite por pago: ${formatSat(vm.lnLimit)}.",
                "O seu nó paga a partir do canal dele. Limite por pagamento: ${formatSat(vm.lnLimit)}.",
                "Il tuo nodo paga dal suo canale. Limite per pagamento: ${formatSat(vm.lnLimit)}.",
                "Twój węzeł płaci ze swojego kanału. Limit na płatność: ${formatSat(vm.lnLimit)}.",
                "Votre nœud paie depuis son canal. Limite par paiement : ${formatSat(vm.lnLimit)}."
            ),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it.trim()
                vm.lnDecoded = null
            },
            label = { Text(L("Faktura (lnbc…)", "Invoice (lnbc…)", "Rechnung (lnbc…)", "Factura (lnbc…)", "Fatura (lnbc…)", "Fattura (lnbc…)", "Faktura (lnbc…)", "Facture (lnbc…)")) },
            modifier = Modifier.fillMaxWidth(), maxLines = 4,
            trailingIcon = {
                Row {
                    IconButton(onClick = { scanning = true }) {
                        Icon(Icons.Default.QrCodeScanner, L("Načíst QR kód", "Scan QR code", "QR-Code scannen", "Escanear código QR", "Escanear código QR", "Scansiona codice QR", "Zeskanuj kod QR", "Scanner un code QR"))
                    }
                    IconButton(
                        onClick = {
                            paste(ctx)?.let {
                                text = it.trim()
                                vm.lnDecode(text)
                            }
                        }
                    ) { Icon(Icons.Default.ContentPaste, L("Vložit", "Paste", "Einfügen", "Pegar", "Colar", "Incolla", "Wklej", "Coller")) }
                }
            }
        )
        Spacer(Modifier.height(12.dp))
        if (d == null) {
            HayekButton(
                onClick = { vm.lnDecode(text) }, enabled = text.isNotBlank() && !vm.busy,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Text(L("Načíst fakturu", "Load invoice", "Rechnung laden", "Cargar factura", "Carregar fatura", "Carica fattura", "Wczytaj fakturę", "Charger la facture"))
            }
        } else {
            val needAmount = d.amountSat == 0L
            val amt = if (needAmount) amount.toLongOrNull() ?: 0 else d.amountSat
            if (needAmount) {
                OutlinedTextField(
                    value = amount,
                onValueChange = { wholeNumberInput(it)?.let { v -> amount = v } ?: run { vm.message = WHOLE_NUMBER_HINT } },
                    label = {
                        Text(L("Částka v satoshi (faktura ji neobsahuje)", "Amount in satoshi (the invoice has none)", "Betrag in Satoshi (die Rechnung enthält keinen)", "Importe en satoshis (la factura no lo indica)", "Valor em satoshis (a fatura não informa)", "Importo in satoshi (la fattura non lo indica)", "Kwota w satoshi (faktura jej nie podaje)", "Montant en satoshis (la facture n'en indique pas)"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(Modifier.height(8.dp))
            }
            GlassCard(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        L("Zkontrolujte platbu – nejde vrátit!", "Check the payment – it can't be reversed!", "Prüfe die Zahlung – sie lässt sich nicht rückgängig machen!", "Revisa el pago: ¡no se puede revertir!", "Confira o pagamento: ele não pode ser revertido!", "Controlla il pagamento – non si può annullare!", "Sprawdź płatność – nie da się jej cofnąć!", "Vérifiez le paiement – il est irréversible !"),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L("Částka: ${formatSat(amt)}", "Amount: ${formatSat(amt)}", "Betrag: ${formatSat(amt)}", "Importe: ${formatSat(amt)}", "Valor: ${formatSat(amt)}", "Importo: ${formatSat(amt)}", "Kwota: ${formatSat(amt)}", "Montant : ${formatSat(amt)}"),
                        fontSize = 18.sp, fontWeight = FontWeight.SemiBold
                    )
                    if (d.description.isNotBlank()) untrusted(d.description, 120).let { desc ->
                        Text(L("Popis od příjemce: $desc", "Description from the payee: $desc", "Beschreibung vom Empfänger: $desc", "Descripción del beneficiario: $desc", "Descrição do recebedor: $desc", "Descrizione del beneficiario: $desc", "Opis od odbiorcy: $desc", "Description du bénéficiaire : $desc"))
                    }
                    Text(
                        L(
                            "Max. poplatek: ${formatSat(vm.lnFeeLimit(amt))}",
                            "Max. fee: ${formatSat(vm.lnFeeLimit(amt))}",
                            "Max. Gebühr: ${formatSat(vm.lnFeeLimit(amt))}",
                            "Comisión máx.: ${formatSat(vm.lnFeeLimit(amt))}",
                            "Taxa máx.: ${formatSat(vm.lnFeeLimit(amt))}",
                            "Commissione max.: ${formatSat(vm.lnFeeLimit(amt))}",
                            "Maks. opłata: ${formatSat(vm.lnFeeLimit(amt))}",
                            "Frais max. : ${formatSat(vm.lnFeeLimit(amt))}"
                        ),
                        fontSize = 13.sp
                    )
                    val mins = (d.expiresAt - System.currentTimeMillis() / 1000) / 60
                    Text(
                        L("Platnost faktury: ještě ${mins} min", "Invoice valid for another ${mins} min", "Rechnung noch ${mins} Min. gültig", "La factura es válida ${mins} min más", "A fatura vale por mais ${mins} min", "Fattura valida ancora per ${mins} min", "Faktura ważna jeszcze ${mins} min", "Facture encore valable ${mins} min"),
                        fontSize = 13.sp
                    )
                    Text(
                        L(
                            "Příjemce: ${d.destination.take(12)}…${d.destination.takeLast(6)}",
                            "Recipient: ${d.destination.take(12)}…${d.destination.takeLast(6)}",
                            "Empfänger: ${d.destination.take(12)}…${d.destination.takeLast(6)}",
                            "Destinatario: ${d.destination.take(12)}…${d.destination.takeLast(6)}",
                            "Destinatário: ${d.destination.take(12)}…${d.destination.takeLast(6)}",
                            "Destinatario: ${d.destination.take(12)}…${d.destination.takeLast(6)}",
                            "Odbiorca: ${d.destination.take(12)}…${d.destination.takeLast(6)}",
                            "Destinataire : ${d.destination.take(12)}…${d.destination.takeLast(6)}"
                        ),
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp
                    )
                    if (amt > vm.lnLimit) Text(
                        L(
                            "⚠ Nad vaším limitem ${formatSat(vm.lnLimit)} – změníte ho v Nastavení.",
                            "⚠ Above your limit of ${formatSat(vm.lnLimit)} – change it in Settings.",
                            "⚠ Über deinem Limit von ${formatSat(vm.lnLimit)} – ändere es in den Einstellungen.",
                            "⚠ Supera tu límite de ${formatSat(vm.lnLimit)}; cámbialo en Ajustes.",
                            "⚠ Acima do seu limite de ${formatSat(vm.lnLimit)}; altere-o em Configurações.",
                            "⚠ Oltre il tuo limite di ${formatSat(vm.lnLimit)} – modificalo nelle Impostazioni.",
                            "⚠ Powyżej twojego limitu ${formatSat(vm.lnLimit)} – zmień go w Ustawieniach.",
                            "⚠ Au-delà de votre limite de ${formatSat(vm.lnLimit)} – modifiez-la dans les Réglages."
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                    vm.lnBalance?.let {
                        if (amt > it.canSendSat) Text(
                            L(
                                "⚠ Na kanálu je jen ${formatSat(it.canSendSat)}.",
                                "⚠ The channel only has ${formatSat(it.canSendSat)}.",
                                "⚠ Der Kanal hat nur ${formatSat(it.canSendSat)}.",
                                "⚠ El canal solo tiene ${formatSat(it.canSendSat)}.",
                                "⚠ O canal só tem ${formatSat(it.canSendSat)}.",
                                "⚠ Il canale ha solo ${formatSat(it.canSendSat)}.",
                                "⚠ Kanał ma tylko ${formatSat(it.canSendSat)}.",
                                "⚠ Le canal ne dispose que de ${formatSat(it.canSendSat)}."
                            ),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            HayekButton(
                onClick = {
                    act.auth(
                        vm, L("Zaplatit ${formatSat(amt)} přes Lightning", "Pay ${formatSat(amt)} over Lightning", "${formatSat(amt)} über Lightning bezahlen", "Pagar ${formatSat(amt)} por Lightning", "Pagar ${formatSat(amt)} pela Lightning", "Paga ${formatSat(amt)} tramite Lightning", "Zapłać ${formatSat(amt)} przez Lightning", "Payer ${formatSat(amt)} via Lightning"),
                        strong = true
                    ) {
                        vm.lnPay(if (needAmount) amt else null)
                    }
                },
                enabled = !vm.busy && amt > 0 && amt <= vm.lnLimit, modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Default.Fingerprint, null)
                Spacer(Modifier.width(6.dp))
                Text(if (vm.busy) L("Platím…", "Paying…", "Bezahle…", "Pagando…", "Pagando…", "Pagamento in corso…", "Płacenie…", "Paiement en cours…") else L("Zaplatit", "Pay", "Bezahlen", "Pagar", "Pagar", "Paga", "Zapłać", "Payer"))
            }
            TextButton(
                onClick = {
                    vm.lnDecoded = null
                    text = ""
                },
                Modifier.fillMaxWidth()
            ) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler")) }
        }
    }
}

@Composable
fun LnReceiveScreen(vm: WalletViewModel) {
    val ctx = LocalContext.current
    var amount by remember { mutableStateOf("") }
    var memo by remember { mutableStateOf("") }
    val inv = vm.lnInvoice
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(L("Přijmout přes Lightning", "Receive over Lightning", "Über Lightning empfangen", "Recibir por Lightning", "Receber pela Lightning", "Ricevi tramite Lightning", "Odbierz przez Lightning", "Recevoir via Lightning"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        if (inv == null) {
            val canReceive = vm.lnBalance?.canReceiveSat
            OutlinedTextField(
                value = amount,
                onValueChange = { wholeNumberInput(it)?.let { v -> amount = v } ?: run { vm.message = WHOLE_NUMBER_HINT } },
                label = { Text(L("Částka v satoshi", "Amount in satoshi", "Betrag in Satoshi", "Importe en satoshis", "Valor em satoshis", "Importo in satoshi", "Kwota w satoshi", "Montant en satoshis")) }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = memo, onValueChange = { memo = it.take(100) },
                label = { Text(L("Popis (nepovinné)", "Description (optional)", "Beschreibung (optional)", "Descripción (opcional)", "Descrição (opcional)", "Descrizione (facoltativa)", "Opis (opcjonalnie)", "Description (facultative)")) },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )
            Spacer(Modifier.height(8.dp))
            if (canReceive != null) {
                val a = amount.toLongOrNull() ?: 0
                Text(
                    if (canReceive == 0L) L(
                        "⚠ Váš kanál zatím neumí přijímat – nejdřív je potřeba přes Lightning něco zaplatit (uvolní se tím místo pro příjem).",
                        "⚠ Your channel can't receive yet – first pay something over Lightning (that frees up room to receive).",
                        "⚠ Dein Kanal kann noch nichts empfangen – bezahle zuerst etwas über Lightning (das schafft Platz zum Empfangen).",
                        "⚠ Tu canal aún no puede recibir: primero paga algo por Lightning (eso libera espacio para recibir).",
                        "⚠ O seu canal ainda não pode receber: primeiro pague algo pela Lightning (isso libera espaço para receber).",
                        "⚠ Il tuo canale non può ancora ricevere – prima paga qualcosa tramite Lightning (così si libera spazio per ricevere).",
                        "⚠ Twój kanał nie może jeszcze odbierać – najpierw zapłać coś przez Lightning (to zwolni miejsce na odbiór).",
                        "⚠ Votre canal ne peut pas encore recevoir – payez d'abord quelque chose via Lightning (cela libère de la place pour recevoir)."
                    )
                    else L(
                        "Kanál teď umí přijmout až ${formatSat(canReceive)}.",
                        "The channel can now receive up to ${formatSat(canReceive)}.",
                        "Der Kanal kann jetzt bis zu ${formatSat(canReceive)} empfangen.",
                        "El canal puede recibir ahora hasta ${formatSat(canReceive)}.",
                        "O canal agora pode receber até ${formatSat(canReceive)}.",
                        "Ora il canale può ricevere fino a ${formatSat(canReceive)}.",
                        "Kanał może teraz odebrać do ${formatSat(canReceive)}.",
                        "Le canal peut maintenant recevoir jusqu'à ${formatSat(canReceive)}."
                    ),
                    fontSize = 13.sp, textAlign = TextAlign.Center,
                    color = if (canReceive == 0L || a > canReceive) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))
            HayekButton(
                onClick = { vm.lnCreateInvoice(amount.toLong(), memo.trim()) },
                enabled = (amount.toLongOrNull() ?: 0) > 0 && !vm.busy, modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(L("Vytvořit fakturu", "Create invoice", "Rechnung erstellen", "Crear factura", "Criar fatura", "Crea fattura", "Utwórz fakturę", "Créer une facture")) }
        } else if (vm.lnInvoicePaid) {
            Icon(Icons.Default.CheckCircle, null, tint = Green, modifier = Modifier.size(96.dp))
            Text(
                L("Přijato ⚡ ${formatSat(inv.amountSat)}", "Received ⚡ ${formatSat(inv.amountSat)}", "Empfangen ⚡ ${formatSat(inv.amountSat)}", "Recibido ⚡ ${formatSat(inv.amountSat)}", "Recebido ⚡ ${formatSat(inv.amountSat)}", "Ricevuto ⚡ ${formatSat(inv.amountSat)}", "Odebrano ⚡ ${formatSat(inv.amountSat)}", "Reçu ⚡ ${formatSat(inv.amountSat)}"),
                fontSize = 22.sp, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(16.dp))
            HayekButton(onClick = { vm.openLightning() }, Modifier.fillMaxWidth()) { Text(L("Hotovo", "Done", "Fertig", "Listo", "Concluído", "Fatto", "Gotowe", "Terminé")) }
        } else {
            val bmp = remember(inv) { qrBitmap("lightning:" + inv.paymentRequest.uppercase(), 720) }
            Image(
                bmp.asImageBitmap(), L("QR kód faktury", "Invoice QR code", "QR-Code der Rechnung", "Código QR de la factura", "Código QR da fatura", "Codice QR della fattura", "Kod QR faktury", "Code QR de la facture"),
                Modifier.size(280.dp).background(Color.White).padding(8.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(formatSat(inv.amountSat), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (inv.memo.isNotBlank()) Text(inv.memo)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.HourglassTop, null, Modifier.size(18.dp), tint = HayekOrange)
                Spacer(Modifier.width(8.dp))
                Text(
                    L("Čekám na zaplacení… (platnost 1 hodina)", "Waiting for payment… (valid for 1 hour)", "Warte auf Zahlung… (1 Stunde gültig)", "Esperando el pago… (válida durante 1 hora)", "Aguardando o pagamento… (válida por 1 hora)", "In attesa del pagamento… (valida 1 ora)", "Czekam na płatność… (ważna 1 godzinę)", "En attente du paiement… (valable 1 heure)"),
                    fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassButton(
                    onClick = {
                        copy(ctx, inv.paymentRequest)
                        vm.message = L("Faktura zkopírována.", "Invoice copied.", "Rechnung kopiert.", "Factura copiada.", "Fatura copiada.", "Fattura copiata.", "Skopiowano fakturę.", "Facture copiée.")
                    },
                    Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, null)
                    Spacer(Modifier.width(6.dp))
                    Text(L("Kopírovat", "Copy", "Kopieren", "Copiar", "Copiar", "Copia", "Kopiuj", "Copier"))
                }
                GlassButton(onClick = {
                    ctx.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, inv.paymentRequest),
                            L("Sdílet fakturu", "Share invoice", "Rechnung teilen", "Compartir factura", "Compartilhar fatura", "Condividi fattura", "Udostępnij fakturę", "Partager la facture")
                        )
                    )
                }, Modifier.weight(1f)) { Text(L("Sdílet", "Share", "Teilen", "Compartir", "Compartilhar", "Condividi", "Udostępnij", "Partager")) }
            }
            TextButton(onClick = { vm.openLnReceive() }) { Text(L("Nová faktura", "New invoice", "Neue Rechnung", "Nueva factura", "Nova fatura", "Nuova fattura", "Nowa faktura", "Nouvelle facture")) }
        }
    }
}

@Composable
fun LnSetupScreen(vm: WalletViewModel, act: FragmentActivity) {
    val ctx = LocalContext.current
    val defaultHost = remember {
        runCatching { ServerAddr.parse(vm.serverUrl).host }.getOrNull()
            ?.takeIf { !isPublicServer(vm.serverUrl) }?.let { "$it:8080" } ?: ""
    }
    var host by remember { mutableStateOf(defaultHost) }
    var mac by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var tested by remember { mutableStateOf<Pair<LndConfig, LnInfo>?>(null) }
    var confirmFp by remember { mutableStateOf<Pair<LndConfig, String>?>(null) }
    fun tryConnect(raw: String, h: String) {
        val cfg = try {
            parseLndConnect(raw, h)
        } catch (e: Exception) {
            vm.message = e.message
            return
        }
        host = cfg.hostPort
        tested = null
        confirmFp = null
        vm.lnProbe(cfg, onNeedConfirm = { fp -> confirmFp = cfg to fp }, onOk = { info -> tested = cfg to info })
    }
    if (scanning) QrScanDialog(
        L("Načíst QR z RaspiBlitzu", "Scan QR from RaspiBlitz", "QR vom RaspiBlitz scannen", "Escanear QR de RaspiBlitz", "Escanear QR do RaspiBlitz", "Scansiona il QR da RaspiBlitz", "Zeskanuj QR z RaspiBlitz", "Scanner le QR de RaspiBlitz"),
        onDismiss = { scanning = false },
        onResult = { raw ->
            scanning = false
            if (raw.trim().startsWith("lndconnect://", true)) {
                mac = raw.trim()
                tryConnect(raw, host)
            }
            else vm.message = L(
                "Tohle není QR kód „lndconnect“. Zkontrolujte příkaz na uzlu.",
                "This is not an „lndconnect“ QR code. Check the command on the node.",
                "Das ist kein „lndconnect“-QR-Code. Prüfe den Befehl auf der Node.",
                "Este no es un código QR „lndconnect“. Revisa el comando en el nodo.",
                "Este não é um código QR „lndconnect“. Confira o comando no nó.",
                "Questo non è un codice QR «lndconnect». Controlla il comando sul nodo.",
                "To nie jest kod QR „lndconnect”. Sprawdź polecenie na węźle.",
                "Ce n'est pas un code QR « lndconnect ». Vérifiez la commande sur le nœud."
            )
        }
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(L("Připojit Lightning uzel", "Connect Lightning node", "Lightning-Node verbinden", "Conectar nodo Lightning", "Conectar nó Lightning", "Collega il nodo Lightning", "Połącz węzeł Lightning", "Connecter un nœud Lightning"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            L(
                "Peněženka bude ovládat LND na vašem RaspiBlitzu. Telefon dostane omezený klíč: umí platit z kanálů a vytvářet faktury, ",
                "The wallet will control LND on your RaspiBlitz. The phone gets a restricted key: it can pay from channels and create invoices, ",
                "Die Wallet steuert LND auf deinem RaspiBlitz. Das Telefon bekommt einen eingeschränkten Schlüssel: Es kann aus Kanälen bezahlen und Rechnungen erstellen, ",
                "La billetera controlará LND en tu RaspiBlitz. El teléfono recibe una clave restringida: puede pagar desde los canales y crear facturas, ",
                "A carteira vai controlar o LND no seu RaspiBlitz. O telefone recebe uma chave restrita: ela pode pagar a partir dos canais e criar faturas, ",
                "Il portafoglio controllerà LND sul tuo RaspiBlitz. Il telefono riceve una chiave limitata: può pagare dai canali e creare fatture, ",
                "Portfel będzie sterował LND na twoim RaspiBlitz. Telefon dostaje ograniczony klucz: może płacić z kanałów i tworzyć faktury, ",
                "Le portefeuille pilotera LND sur votre RaspiBlitz. Le téléphone reçoit une clé restreinte : il peut payer depuis les canaux et créer des factures, "
            ) +
                L(
                    "ale nemůže poslat bitcoiny z uzlu na blockchain, otevírat ani zavírat kanály. Prostředky v kanálech utratit umí – proto je tu limit na jednu platbu.",
                    "but it can't send bitcoin from the node on-chain, or open or close channels. It can spend the funds in the channels – hence the per-payment limit.",
                    "aber es kann keine Bitcoin on-chain von der Node senden und keine Kanäle öffnen oder schließen. Das Guthaben in den Kanälen kann es ausgeben – daher das Limit pro Zahlung.",
                    "pero no puede enviar bitcoin on-chain desde el nodo, ni abrir o cerrar canales. Sí puede gastar los fondos de los canales; de ahí el límite por pago.",
                    "mas não pode enviar bitcoin on-chain a partir do nó, nem abrir ou fechar canais. Ela pode gastar os fundos dos canais; por isso existe o limite por pagamento.",
                    "ma non può inviare bitcoin on-chain dal nodo, né aprire o chiudere canali. Può spendere i fondi nei canali – da qui il limite per pagamento.",
                    "ale nie może wysyłać bitcoinów z węzła on-chain ani otwierać czy zamykać kanałów. Może wydawać środki w kanałach – stąd limit na płatność.",
                    "mais il ne peut pas envoyer de bitcoins on-chain depuis le nœud, ni ouvrir ou fermer des canaux. Il peut dépenser les fonds des canaux – d'où la limite par paiement."
                ),
            fontSize = 14.sp
        )
        Spacer(Modifier.height(12.dp))
        Text(
            L("1. Na RaspiBlitzu (SSH, mimo menu) spusťte:", "1. On RaspiBlitz (SSH, outside the menu) run:", "1. Führe auf dem RaspiBlitz (SSH, außerhalb des Menüs) aus:", "1. En RaspiBlitz (SSH, fuera del menú) ejecuta:", "1. No RaspiBlitz (SSH, fora do menu) execute:", "1. Su RaspiBlitz (SSH, fuori dal menu) esegui:", "1. Na RaspiBlitz (SSH, poza menu) uruchom:", "1. Sur RaspiBlitz (SSH, hors du menu), lancez :"),
            fontWeight = FontWeight.SemiBold
        )
        val cmd = lndSetupCommand(host.ifBlank { "IP-UZLU:8080" })
        GlassCard(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(cmd, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(12.dp))
            }
        }
        TextButton(
            onClick = {
                copy(ctx, cmd)
                vm.message = L("Příkaz zkopírován.", "Command copied.", "Befehl kopiert.", "Comando copiado.", "Comando copiado.", "Comando copiato.", "Skopiowano polecenie.", "Commande copiée.")
            }
        ) {
            Icon(Icons.Default.ContentCopy, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Kopírovat příkaz", "Copy command", "Befehl kopieren", "Copiar comando", "Copiar comando", "Copia comando", "Kopiuj polecenie", "Copier la commande"))
        }
        Text(
            L("2. Naskenujte QR kód, který se objeví:", "2. Scan the QR code that appears:", "2. Scanne den QR-Code, der erscheint:", "2. Escanea el código QR que aparece:", "2. Escaneie o código QR que aparecer:", "2. Scansiona il codice QR che appare:", "2. Zeskanuj kod QR, który się pojawi:", "2. Scannez le code QR qui s'affiche :"),
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))
        HayekButton(
            onClick = { scanning = true }, enabled = !vm.busy,
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Default.QrCodeScanner, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Naskenovat QR z uzlu", "Scan QR from the node", "QR von der Node scannen", "Escanear QR del nodo", "Escanear QR do nó", "Scansiona il QR dal nodo", "Zeskanuj QR z węzła", "Scanner le QR du nœud"))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            L("…nebo zadejte ručně:", "…or enter manually:", "…oder manuell eingeben:", "…o introdúcelo a mano:", "…ou digite manualmente:", "…oppure inserisci a mano:", "…albo wpisz ręcznie:", "…ou saisir manuellement :"),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = host,
            onValueChange = {
                host = it.trim()
                tested = null
            },
            label = { Text(L("Adresa uzlu", "Node address", "Adresse der Node", "Dirección del nodo", "Endereço do nó", "Indirizzo del nodo", "Adres węzła", "Adresse du nœud")) },
            placeholder = { Text("192.168.1.10:8080") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false)
        )
        OutlinedTextField(
            value = mac,
            onValueChange = {
                mac = it.trim()
                tested = null
            },
            label = { Text(L("Macaroon (hex) nebo lndconnect://…", "Macaroon (hex) or lndconnect://…", "Macaroon (hex) oder lndconnect://…", "Macaroon (hex) o lndconnect://…", "Macaroon (hex) ou lndconnect://…", "Macaroon (hex) o lndconnect://…", "Macaroon (hex) lub lndconnect://…", "Macaroon (hex) ou lndconnect://…")) },
            modifier = Modifier.fillMaxWidth(), maxLines = 3,
            trailingIcon = {
                IconButton(
                    onClick = {
                        paste(ctx)?.let {
                            mac = it.trim()
                            tested = null
                        }
                    }
                ) { Icon(Icons.Default.ContentPaste, L("Vložit", "Paste", "Einfügen", "Pegar", "Colar", "Incolla", "Wklej", "Coller")) }
            }
        )
        Spacer(Modifier.height(8.dp))
        GlassButton(
            onClick = { tryConnect(mac, host) }, enabled = mac.isNotBlank() && !vm.busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(L("Vyzkoušet spojení", "Test connection", "Verbindung testen", "Probar conexión", "Testar conexão", "Prova la connessione", "Sprawdź połączenie", "Tester la connexion")) }

        confirmFp?.let { (cfg, fp) ->
            Spacer(Modifier.height(12.dp))
            GlassCard(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(L("Ověřte certifikát uzlu", "Verify the node certificate", "Zertifikat der Node prüfen", "Verifica el certificado del nodo", "Verifique o certificado do nó", "Verifica il certificato del nodo", "Sprawdź certyfikat węzła", "Vérifier le certificat du nœud"), fontWeight = FontWeight.Bold)
                    Text(
                        L(
                            "QR kód neobsahoval otisk certifikátu. Přístupový klíč zatím nebyl odeslán. Porovnejte otisk se svým uzlem:",
                            "The QR code didn't include the certificate fingerprint. The access key hasn't been sent yet. Compare the fingerprint with your node:",
                            "Der QR-Code enthielt keinen Fingerabdruck des Zertifikats. Der Zugangsschlüssel wurde noch nicht gesendet. Vergleiche den Fingerabdruck mit deiner Node:",
                            "El código QR no incluía la huella del certificado. La clave de acceso aún no se ha enviado. Compara la huella con tu nodo:",
                            "O código QR não incluía a impressão digital do certificado. A chave de acesso ainda não foi enviada. Compare a impressão digital com o seu nó:",
                            "Il codice QR non conteneva l'impronta del certificato. La chiave di accesso non è ancora stata inviata. Confronta l'impronta con il tuo nodo:",
                            "Kod QR nie zawierał odcisku certyfikatu. Klucz dostępu nie został jeszcze wysłany. Porównaj odcisk ze swoim węzłem:",
                            "Le code QR ne contenait pas l'empreinte du certificat. La clé d'accès n'a pas encore été envoyée. Comparez l'empreinte avec votre nœud :"
                        ),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(fp.chunked(24).joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L(
                            "Na RaspiBlitzu: openssl x509 -in ~/.lnd/tls.cert -noout -fingerprint -sha256",
                            "On RaspiBlitz: openssl x509 -in ~/.lnd/tls.cert -noout -fingerprint -sha256",
                            "Auf dem RaspiBlitz: openssl x509 -in ~/.lnd/tls.cert -noout -fingerprint -sha256",
                            "En RaspiBlitz: openssl x509 -in ~/.lnd/tls.cert -noout -fingerprint -sha256",
                            "No RaspiBlitz: openssl x509 -in ~/.lnd/tls.cert -noout -fingerprint -sha256",
                            "Su RaspiBlitz: openssl x509 -in ~/.lnd/tls.cert -noout -fingerprint -sha256",
                            "Na RaspiBlitz: openssl x509 -in ~/.lnd/tls.cert -noout -fingerprint -sha256",
                            "Sur RaspiBlitz : openssl x509 -in ~/.lnd/tls.cert -noout -fingerprint -sha256"
                        ),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    HayekButton(
                        onClick = {
                            confirmFp = null
                            vm.lnTrustAndTest(cfg, fp) { info -> tested = cfg to info }
                        },
                        enabled = !vm.busy, modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(L("Otisk souhlasí – připojit", "Fingerprint matches – connect", "Fingerabdruck stimmt – verbinden", "La huella coincide: conectar", "A impressão digital confere: conectar", "L'impronta corrisponde – collega", "Odcisk się zgadza – połącz", "L'empreinte correspond – connecter"))
                    }
                    TextButton(onClick = { confirmFp = null }, Modifier.fillMaxWidth()) {
                        Text(L("Nesouhlasí – zrušit", "Doesn't match – cancel", "Stimmt nicht – abbrechen", "No coincide: cancelar", "Não confere: cancelar", "Non corrisponde – annulla", "Nie zgadza się – anuluj", "Ne correspond pas – annuler"))
                    }
                }
            }
        }

        tested?.let { (cfg, info) ->
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.VerifiedUser, null, tint = Green)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            L("Spojeno s uzlem „${info.alias}“", "Connected to node „${info.alias}“", "Verbunden mit Node „${info.alias}“", "Conectado al nodo „${info.alias}“", "Conectado ao nó „${info.alias}“", "Collegato al nodo «${info.alias}»", "Połączono z węzłem „${info.alias}”", "Connecté au nœud « ${info.alias} »"),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        L(
                            "LND ${info.version} · aktivní kanály: ${info.activeChannels}",
                            "LND ${info.version} · active channels: ${info.activeChannels}",
                            "LND ${info.version} · aktive Kanäle: ${info.activeChannels}",
                            "LND ${info.version} · canales activos: ${info.activeChannels}",
                            "LND ${info.version} · canais ativos: ${info.activeChannels}",
                            "LND ${info.version} · canali attivi: ${info.activeChannels}",
                            "LND ${info.version} · aktywne kanały: ${info.activeChannels}",
                            "LND ${info.version} · canaux actifs : ${info.activeChannels}"
                        ) +
                            if (!info.syncedToChain) L(" · ⚠ nesynchronizováno", " · ⚠ not synced", " · ⚠ nicht synchronisiert", " · ⚠ no sincronizado", " · ⚠ não sincronizado", " · ⚠ non sincronizzato", " · ⚠ niezsynchronizowany", " · ⚠ non synchronisé") else "",
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    @Suppress("UNUSED_VARIABLE") val pv = vm.pinVersion
                    Text(
                        L("Certifikát uzlu (SHA-256) – připnutý:", "Node certificate (SHA-256) – pinned:", "Zertifikat der Node (SHA-256) – gepinnt:", "Certificado del nodo (SHA-256), fijado:", "Certificado do nó (SHA-256), fixado:", "Certificato del nodo (SHA-256) – fissato:", "Certyfikat węzła (SHA-256) – przypięty:", "Certificat du nœud (SHA-256) – épinglé :"),
                        fontSize = 12.sp
                    )
                    Text(
                        (vm.pins.get("ln:${cfg.hostPort}") ?: "").chunked(24).joinToString("\n"),
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp
                    )
                    Text(
                        L(
                            "Pro kontrolu na uzlu: openssl x509 -in /mnt/hdd/lnd/tls.cert -noout -fingerprint -sha256",
                            "To check on the node: openssl x509 -in /mnt/hdd/lnd/tls.cert -noout -fingerprint -sha256",
                            "Zur Kontrolle auf der Node: openssl x509 -in /mnt/hdd/lnd/tls.cert -noout -fingerprint -sha256",
                            "Para comprobarlo en el nodo: openssl x509 -in /mnt/hdd/lnd/tls.cert -noout -fingerprint -sha256",
                            "Para conferir no nó: openssl x509 -in /mnt/hdd/lnd/tls.cert -noout -fingerprint -sha256",
                            "Per verificare sul nodo: openssl x509 -in /mnt/hdd/lnd/tls.cert -noout -fingerprint -sha256",
                            "Do sprawdzenia na węźle: openssl x509 -in /mnt/hdd/lnd/tls.cert -noout -fingerprint -sha256",
                            "Pour vérifier sur le nœud : openssl x509 -in /mnt/hdd/lnd/tls.cert -noout -fingerprint -sha256"
                        ),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    HayekButton(
                        onClick = {
                            act.auth(
                                vm, L("Uložit připojení k Lightning uzlu", "Save the Lightning node connection", "Verbindung zur Lightning-Node speichern", "Guardar la conexión con el nodo Lightning", "Salvar a conexão com o nó Lightning", "Salva la connessione al nodo Lightning", "Zapisz połączenie z węzłem Lightning", "Enregistrer la connexion au nœud Lightning"),
                                strong = true
                            ) {
                                vm.lnSave(cfg)
                            }
                        },
                        enabled = !vm.busy, modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Fingerprint, null)
                        Spacer(Modifier.width(6.dp))
                        Text(L("Uložit a používat", "Save and use", "Speichern und verwenden", "Guardar y usar", "Salvar e usar", "Salva e usa", "Zapisz i użyj", "Enregistrer et utiliser"))
                    }
                }
            }
        }
    }
}

/** Sekce v Nastavení. */
@Composable
fun LnSettingsSection(vm: WalletViewModel, act: FragmentActivity) {
    var confirm by remember { mutableStateOf(false) }
    var limit by remember { mutableStateOf(vm.lnLimit.toString()) }
    Text(
        L("⚡ Lightning (váš LND uzel)", "⚡ Lightning (your LND node)", "⚡ Lightning (deine LND-Node)", "⚡ Lightning (tu nodo LND)", "⚡ Lightning (seu nó LND)", "⚡ Lightning (il tuo nodo LND)", "⚡ Lightning (twój węzeł LND)", "⚡ Lightning (votre nœud LND)"),
        fontSize = 20.sp, fontWeight = FontWeight.Bold
    )
    if (!vm.lnConfigured) {
        Text(
            L(
                "Platby přes Lightning z vašeho RaspiBlitzu. Telefon dostane omezený klíč – nemůže poslat bitcoiny z uzlu na blockchain ani zavírat kanály.",
                "Lightning payments from your RaspiBlitz. The phone gets a restricted key – it can't send bitcoin from the node on-chain or close channels.",
                "Lightning-Zahlungen von deinem RaspiBlitz. Das Telefon bekommt einen eingeschränkten Schlüssel – es kann keine Bitcoin on-chain von der Node senden und keine Kanäle schließen.",
                "Pagos Lightning desde tu RaspiBlitz. El teléfono recibe una clave restringida: no puede enviar bitcoin on-chain desde el nodo ni cerrar canales.",
                "Pagamentos Lightning a partir do seu RaspiBlitz. O telefone recebe uma chave restrita: ela não pode enviar bitcoin on-chain a partir do nó nem fechar canais.",
                "Pagamenti Lightning dal tuo RaspiBlitz. Il telefono riceve una chiave limitata – non può inviare bitcoin on-chain dal nodo né chiudere canali.",
                "Płatności Lightning z twojego RaspiBlitz. Telefon dostaje ograniczony klucz – nie może wysyłać bitcoinów z węzła on-chain ani zamykać kanałów.",
                "Paiements Lightning depuis votre RaspiBlitz. Le téléphone reçoit une clé restreinte – il ne peut pas envoyer de bitcoins on-chain depuis le nœud ni fermer des canaux."
            ),
            fontSize = 14.sp
        )
        Spacer(Modifier.height(8.dp))
        HayekButton(onClick = { vm.screen = Screen.LnSetup }, Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Bolt, null)
            Spacer(Modifier.width(6.dp))
            Text(L("Připojit Lightning", "Connect Lightning", "Lightning verbinden", "Conectar Lightning", "Conectar Lightning", "Collega Lightning", "Połącz Lightning", "Connecter Lightning"))
        }
        return
    }
    Text(
        L(
            "Připojeno: ${vm.lnConfig?.hostPort ?: "(odemkněte peněženku)"}",
            "Connected: ${vm.lnConfig?.hostPort ?: "(unlock the wallet)"}",
            "Verbunden: ${vm.lnConfig?.hostPort ?: "(Wallet entsperren)"}",
            "Conectado: ${vm.lnConfig?.hostPort ?: "(desbloquea la billetera)"}",
            "Conectado: ${vm.lnConfig?.hostPort ?: "(desbloqueie a carteira)"}",
            "Collegato: ${vm.lnConfig?.hostPort ?: "(sblocca il portafoglio)"}",
            "Połączono: ${vm.lnConfig?.hostPort ?: "(odblokuj portfel)"}",
            "Connecté : ${vm.lnConfig?.hostPort ?: "(déverrouillez le portefeuille)"}"
        ) + (vm.lnInfo?.let { " · ${it.alias}" } ?: ""),
        fontSize = 14.sp
    )
    vm.lnPinned()?.let {
        Text(
            L("Certifikát: ${it.take(23)}…", "Certificate: ${it.take(23)}…", "Zertifikat: ${it.take(23)}…", "Certificado: ${it.take(23)}…", "Certificado: ${it.take(23)}…", "Certificato: ${it.take(23)}…", "Certyfikat: ${it.take(23)}…", "Certificat : ${it.take(23)}…"),
            fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = limit, onValueChange = { wholeNumberInput(it)?.let { v -> limit = v } ?: run { vm.message = WHOLE_NUMBER_HINT } },
        label = { Text(L("Limit na jednu platbu (sat)", "Limit per payment (sat)", "Limit pro Zahlung (sat)", "Límite por pago (sat)", "Limite por pagamento (sat)", "Limite per pagamento (sat)", "Limit na płatność (sat)", "Limite par paiement (sat)")) },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = {
            Text(
                L(
                    "Pojistka pro případ, že by vám někdo vzal odemčený telefon. Klíč v telefonu umí utratit vše, co je v kanálech – limit hlídá aplikace. Zvýšení limitu vyžaduje otisk prstu.",
                    "A safeguard in case someone takes your unlocked phone. The key in the phone can spend everything in the channels – the app enforces the limit. Raising it requires your fingerprint.",
                    "Eine Absicherung für den Fall, dass jemand dein entsperrtes Telefon nimmt. Der Schlüssel im Telefon kann alles in den Kanälen ausgeben – das Limit setzt die App durch. Zum Erhöhen ist dein Fingerabdruck nötig.",
                    "Una protección por si alguien se lleva tu teléfono desbloqueado. La clave del teléfono puede gastar todo lo que hay en los canales; la app hace cumplir el límite. Subirlo requiere tu huella dactilar.",
                    "Uma proteção caso alguém pegue o seu telefone desbloqueado. A chave no telefone pode gastar tudo o que está nos canais; o app faz valer o limite. Aumentá-lo exige a sua impressão digital.",
                    "Una protezione nel caso qualcuno prenda il tuo telefono sbloccato. La chiave nel telefono può spendere tutto ciò che è nei canali – l'app impone il limite. Per alzarlo serve l'impronta digitale.",
                    "Zabezpieczenie na wypadek, gdyby ktoś wziął twój odblokowany telefon. Klucz w telefonie może wydać wszystko w kanałach – aplikacja pilnuje limitu. Podniesienie go wymaga odcisku palca.",
                    "Une protection au cas où quelqu'un prendrait votre téléphone déverrouillé. La clé du téléphone peut dépenser tout ce qui est dans les canaux – l'appli impose la limite. L'augmenter demande votre empreinte digitale."
                )
            )
        }
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassButton(onClick = { confirm = true }, Modifier.weight(1f)) { Text(L("Odpojit", "Disconnect", "Trennen", "Desconectar", "Desconectar", "Scollega", "Rozłącz", "Déconnecter")) }
        HayekButton(onClick = {
            limit.toLongOrNull()?.let { l ->
                val save = {
                    vm.saveLnLimit(l)
                    vm.message = L("Limit uložen: ${formatSat(l)}.", "Limit saved: ${formatSat(l)}.", "Limit gespeichert: ${formatSat(l)}.", "Límite guardado: ${formatSat(l)}.", "Limite salvo: ${formatSat(l)}.", "Limite salvato: ${formatSat(l)}.", "Zapisano limit: ${formatSat(l)}.", "Limite enregistrée : ${formatSat(l)}.")
                }
                if (l > vm.lnLimit) act.auth(
                    vm, L("Zvýšit limit Lightning plateb", "Raise the Lightning payment limit", "Limit für Lightning-Zahlungen erhöhen", "Subir el límite de pago Lightning", "Aumentar o limite de pagamento Lightning", "Alza il limite dei pagamenti Lightning", "Podnieś limit płatności Lightning", "Augmenter la limite des paiements Lightning"),
                    strong = true
                ) {
                    save()
                } else save()
            }
        },
            enabled = limit.toLongOrNull() != null, modifier = Modifier.weight(1f)
        ) { Text(L("Uložit limit", "Save limit", "Limit speichern", "Guardar límite", "Salvar limite", "Salva il limite", "Zapisz limit", "Enregistrer la limite")) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(L("Odpojit Lightning?", "Disconnect Lightning?", "Lightning trennen?", "¿Desconectar Lightning?", "Desconectar a Lightning?", "Scollegare Lightning?", "Rozłączyć Lightning?", "Déconnecter Lightning ?")) },
        text = {
            Text(
                L(
                    "Telefon zapomene přístupový klíč a certifikát uzlu. Peníze v kanálech zůstávají na uzlu. Klíč úplně zneplatníte na uzlu příkazem: lncli deletemacaroonid $LND_ROOT_KEY_ID",
                    "The phone forgets the access key and the node certificate. The money in the channels stays on the node. To fully revoke the key, run on the node: lncli deletemacaroonid $LND_ROOT_KEY_ID",
                    "Das Telefon vergisst den Zugangsschlüssel und das Zertifikat der Node. Das Geld in den Kanälen bleibt auf der Node. Um den Schlüssel vollständig zu widerrufen, führe auf der Node aus: lncli deletemacaroonid $LND_ROOT_KEY_ID",
                    "El teléfono olvida la clave de acceso y el certificado del nodo. El dinero de los canales se queda en el nodo. Para revocar del todo la clave, ejecuta en el nodo: lncli deletemacaroonid $LND_ROOT_KEY_ID",
                    "O telefone esquece a chave de acesso e o certificado do nó. O dinheiro nos canais continua no nó. Para revogar a chave por completo, execute no nó: lncli deletemacaroonid $LND_ROOT_KEY_ID",
                    "Il telefono dimentica la chiave di accesso e il certificato del nodo. Il denaro nei canali resta sul nodo. Per revocare del tutto la chiave, esegui sul nodo: lncli deletemacaroonid $LND_ROOT_KEY_ID",
                    "Telefon zapomni klucz dostępu i certyfikat węzła. Pieniądze w kanałach zostają na węźle. Aby całkowicie unieważnić klucz, uruchom na węźle: lncli deletemacaroonid $LND_ROOT_KEY_ID",
                    "Le téléphone oublie la clé d'accès et le certificat du nœud. L'argent des canaux reste sur le nœud. Pour révoquer complètement la clé, lancez sur le nœud : lncli deletemacaroonid $LND_ROOT_KEY_ID"
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    confirm = false
                    act.auth(vm, L("Odpojit Lightning", "Disconnect Lightning", "Lightning trennen", "Desconectar Lightning", "Desconectar Lightning", "Scollega Lightning", "Rozłącz Lightning", "Déconnecter Lightning")) { vm.lnRemove() }
                }
            ) { Text(L("Odpojit", "Disconnect", "Trennen", "Desconectar", "Desconectar", "Scollega", "Rozłącz", "Déconnecter")) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler")) } }
    )
}

/** Záloha kanálů (Static Channel Backup) – stav a tlačítko. */
@Composable
fun LnBackupCard(vm: WalletViewModel) {
    @Suppress("UNUSED_VARIABLE") val bv = vm.lnBackupVersion
    var info by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) vm.lnExportBackup(uri)
    }
    val need = vm.lnBackupNeeded
    val last = vm.lnLastBackup
    GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (need) Icons.Default.Warning else Icons.Default.Shield, null,
                tint = if (need) HayekOrange else Color(0xFF2E9E5B)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clickable { info = true }) {
                Text(L("Záloha kanálů", "Channel backup", "Kanal-Backup", "Copia de seguridad de canales", "Backup dos canais", "Backup dei canali", "Kopia kanałów", "Sauvegarde des canaux"), fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        need && last == 0L -> L("Zatím nezálohováno", "Not backed up yet", "Noch nicht gesichert", "Aún sin copia de seguridad", "Ainda sem backup", "Backup non ancora fatto", "Jeszcze bez kopii", "Pas encore sauvegardé")
                        need -> L("Kanály se od poslední zálohy změnily", "Channels changed since the last backup", "Kanäle seit dem letzten Backup geändert", "Los canales han cambiado desde la última copia", "Os canais mudaram desde o último backup", "I canali sono cambiati dall'ultimo backup", "Kanały zmieniły się od ostatniej kopii", "Les canaux ont changé depuis la dernière sauvegarde")
                        last > 0 -> L("Aktuální · ", "Up to date · ", "Aktuell · ", "Al día · ", "Em dia · ", "Aggiornato · ", "Aktualna · ", "À jour · ") + fmtDate(last)
                        else -> L("Bez kanálů – není co zálohovat", "No channels – nothing to back up", "Keine Kanäle – nichts zu sichern", "Sin canales: nada que respaldar", "Sem canais: nada para fazer backup", "Nessun canale – niente da salvare", "Brak kanałów – nie ma czego kopiować", "Aucun canal – rien à sauvegarder")
                    },
                    fontSize = 13.sp, color = if (need) HayekOrange else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = {
                val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                vm.pickerOpen = true
                launcher.launch("channel-backup-$day.backup")
            }, enabled = !vm.busy && vm.lnChannels != null) { Text(L("Zálohovat", "Back up", "Sichern", "Hacer copia", "Fazer backup", "Fai il backup", "Zrób kopię", "Sauvegarder")) }
        }
    }
    if (info) AlertDialog(
        onDismissRequest = { info = false },
        title = { Text(L("Záloha kanálů", "Channel backup", "Kanal-Backup", "Copia de seguridad de canales", "Backup dos canais", "Backup dei canali", "Kopia kanałów", "Sauvegarde des canaux")) },
        text = {
            Text(
                L(
                    "Peníze v Lightning kanálech jsou na vašem uzlu. Kdyby uzel odešel (vadný disk), obnovíte je z 24 slov LND a tohoto souboru: ",
                    "The money in your Lightning channels is on your node. If the node died (bad disk), you'd restore it from the 24 LND words and this file: ",
                    "Das Geld in deinen Lightning-Kanälen liegt auf deiner Node. Fällt die Node aus (defekte Festplatte), stellst du sie aus den 24 LND-Wörtern und dieser Datei wieder her: ",
                    "El dinero de tus canales Lightning está en tu nodo. Si el nodo muriera (disco estropeado), lo restaurarías con las 24 palabras de LND y este archivo: ",
                    "O dinheiro dos seus canais Lightning está no seu nó. Se o nó morresse (disco com defeito), você o restauraria com as 24 palavras do LND e este arquivo: ",
                    "Il denaro nei tuoi canali Lightning è sul tuo nodo. Se il nodo si guastasse (disco rotto), lo ripristineresti dalle 24 parole LND e da questo file: ",
                    "Pieniądze w twoich kanałach Lightning są na twoim węźle. Gdyby węzeł padł (zepsuty dysk), odtworzysz go z 24 słów LND i tego pliku: ",
                    "L'argent de vos canaux Lightning est sur votre nœud. Si le nœud tombait en panne (disque défectueux), vous le restaureriez à partir des 24 mots LND et de ce fichier : "
                ) +
                    L(
                        "uzel požádá protistrany o zavření kanálů a peníze se vrátí jako běžné bitcoiny.\n\n",
                        "the node asks the peers to close the channels and the money comes back as regular bitcoin.\n\n",
                        "Die Node bittet die Gegenstellen, die Kanäle zu schließen, und das Geld kommt als normale Bitcoin zurück.\n\n",
                        "el nodo pide a los pares que cierren los canales y el dinero vuelve como bitcoin normal.\n\n",
                        "o nó pede aos pares que fechem os canais e o dinheiro volta como bitcoin normal.\n\n",
                        "il nodo chiede ai peer di chiudere i canali e il denaro torna come normali bitcoin.\n\n",
                        "węzeł poprosi partnerów o zamknięcie kanałów, a pieniądze wrócą jako zwykłe bitcoiny.\n\n",
                        "le nœud demande aux pairs de fermer les canaux et l'argent revient sous forme de bitcoins ordinaires.\n\n"
                    ) +
                    L(
                        "• Zálohujte po každém otevření nebo zavření kanálu – aplikace vám to připomene.\n",
                        "• Back up after every channel open or close – the app will remind you.\n",
                        "• Sichere nach jedem Öffnen oder Schließen eines Kanals – die App erinnert dich daran.\n",
                        "• Haz una copia después de cada apertura o cierre de canal; la app te lo recordará.\n",
                        "• Faça backup depois de cada abertura ou fechamento de canal; o app vai lembrar você.\n",
                        "• Fai il backup dopo ogni apertura o chiusura di un canale – l'app te lo ricorderà.\n",
                        "• Rób kopię po każdym otwarciu lub zamknięciu kanału – aplikacja ci przypomni.\n",
                        "• Sauvegardez après chaque ouverture ou fermeture de canal – l'appli vous le rappellera.\n"
                    ) +
                    L(
                        "• Soubor je zašifrovaný slovy LND, bez nich je k ničemu.\n",
                        "• The file is encrypted with the LND words, useless without them.\n",
                        "• Die Datei ist mit den LND-Wörtern verschlüsselt und ohne sie nutzlos.\n",
                        "• El archivo está cifrado con las palabras de LND; sin ellas no sirve de nada.\n",
                        "• O arquivo é criptografado com as palavras do LND; sem elas não serve para nada.\n",
                        "• Il file è cifrato con le parole LND, inutile senza di esse.\n",
                        "• Plik jest zaszyfrowany słowami LND, bez nich bezużyteczny.\n",
                        "• Le fichier est chiffré avec les mots LND, inutile sans eux.\n"
                    ) +
                    L(
                        "• Nikdy neobnovujte uzel ze staré kopie celé databáze LND – můžete přijít o peníze v kanálech.",
                        "• Never restore the node from an old copy of the whole LND database – you could lose the money in your channels.",
                        "• Stelle die Node nie aus einer alten Kopie der gesamten LND-Datenbank wieder her – du könntest das Geld in deinen Kanälen verlieren.",
                        "• Nunca restaures el nodo desde una copia antigua de toda la base de datos de LND: podrías perder el dinero de tus canales.",
                        "• Nunca restaure o nó a partir de uma cópia antiga de todo o banco de dados do LND: você pode perder o dinheiro dos seus canais.",
                        "• Non ripristinare mai il nodo da una vecchia copia dell'intero database LND – potresti perdere il denaro nei canali.",
                        "• Nigdy nie odtwarzaj węzła ze starej kopii całej bazy danych LND – możesz stracić pieniądze w kanałach.",
                        "• Ne restaurez jamais le nœud à partir d'une ancienne copie de toute la base de données LND – vous pourriez perdre l'argent de vos canaux."
                    ),
                fontSize = 14.sp
            )
        },
        confirmButton = { TextButton(onClick = { info = false }) { Text(L("Rozumím", "Got it", "Verstanden", "Entendido", "Entendi", "Ho capito", "Rozumiem", "Compris")) } },
    )
}
