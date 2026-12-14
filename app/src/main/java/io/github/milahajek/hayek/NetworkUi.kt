package io.github.milahajek.hayek

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

/** Formátování pro Stav sítě i widget. */
object NetFmt {
    private val loc get() = Lang.locale
    fun num(n: Long) = String.format(loc, "%,d", n)
    fun dec(d: Double, digits: Int) = String.format(loc, "%,.${digits}f", d)

    /** „před 4 min“, „před 1 h 12 min“. */
    fun ago(sec: Long): String = L("před ", "", "vor ", "hace ", "há ", "", "", "il y a ") + dur(sec.coerceAtLeast(0), short = true) + L("", " ago", "", "", "", " fa", " temu", "")

    /** Doba: „9 min 41 s“, „2 h 10 min“, „5 d 3 h“. */
    fun dur(sec: Long, short: Boolean = false): String {
        val d = sec / 86_400
        val h = sec % 86_400 / 3600
        val m = sec % 3600 / 60
        val s = sec % 60
        return when {
            d > 0 -> "$d d" + if (h > 0) " $h h" else ""
            h > 0 -> "$h h" + if (m > 0) " $m min" else ""
            m > 0 -> "$m min" + if (!short && s > 0) " $s s" else ""
            else -> "$s s"
        }
    }

    fun hashrate(hs: Double): String = when {
        hs >= 1e21 -> dec(hs / 1e21, 2) + " ZH/s"
        hs >= 1e18 -> dec(hs / 1e18, 0) + " EH/s"
        else -> dec(hs / 1e15, 0) + " PH/s"
    }

    fun difficulty(d: Double): String = dec(d / 1e12, 2) + L(" bil.", " T", " T", " T", " T", " T", " bln", " T")

    fun btc(sat: Long, digits: Int = 2) = dec(sat / 1e8, digits) + " BTC"

    fun signedPct(x: Double) = (if (x >= 0) "+" else "−") + dec(kotlin.math.abs(x) * 100, 1) + L(" %", "%", " %", " %", "%", "%", "%", " %")

    /** Přibližné datum: „květen 2028“ / „May 2028“. */
    fun monthYear(epochMs: Long): String = SimpleDateFormat("LLLL yyyy", loc).format(Date(epochMs))
    fun date(epochMs: Long): String =
        SimpleDateFormat(if (Lang.code == "cs" || Lang.code == "de") "d. M. yyyy" else "d MMM yyyy", loc).format(Date(epochMs))
}

private val Green = Color(0xFF2E9E5B)

@Composable
fun NetworkScreen(vm: WalletViewModel) {
    val s = vm.netStats
    val public = isPublicServer(vm.serverUrl)
    // Živé hodiny pro „před X min“ a automatická obnova každou minutu, dokud je obrazovka otevřená.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            vm.refreshNetwork()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(L("Stav sítě", "Network status", "Netzwerkstatus", "Estado de la red", "Estado da rede", "Stato della rete", "Stan sieci", "État du réseau"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        vm.netLoading && s == null -> L("Načítám z vašeho uzlu…", "Loading from your node…", "Lade von deiner Node…", "Cargando desde tu nodo…", "Carregando do seu nó…", "Caricamento dal tuo nodo…", "Wczytywanie z twojego węzła…", "Chargement depuis votre nœud…")
                        s != null -> L("Aktualizováno ", "Updated ", "Aktualisiert ", "Actualizado ", "Atualizado ", "Aggiornato ", "Aktualizacja ", "Mis à jour ") + NetFmt.ago((now - s.fetchedAt) / 1000)
                        else -> ""
                    },
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (vm.netLoading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = HayekOrange)
            else IconButton(onClick = { vm.refreshNetwork() }) {
                Icon(Icons.Default.Refresh, L("Obnovit", "Refresh", "Aktualisieren", "Actualizar", "Atualizar", "Aggiorna", "Odśwież", "Actualiser"), tint = HayekOrange)
            }
        }
        vm.netError?.let {
            Text(
                it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
        if (s == null) return@Column
        Spacer(Modifier.height(8.dp))

        ConnectionCard(vm, s, public)
        BlocksCard(s, now)
        MiningCard(s)
        MyMiningCard(vm, s)
        RetargetCard(s, now)
        HalvingCard(s, now)
        SupplyCard(s)
        FeesCard(s)

        Text(
            L(
                "Všechno na této stránce pochází z ${if (public) "veřejného serveru" else "vašeho uzlu"} a jsou to veřejné údaje o síti. Aplikace kvůli nim nikam jinam nechodí a nic o vaší peněžence neprozrazuje.",
                "Everything on this page comes from ${if (public) "the public server" else "your node"} and is public network data. The app contacts nothing else for it and reveals nothing about your wallet.",
                "Alles auf dieser Seite stammt von ${if (public) "dem öffentlichen Server" else "deiner Node"} und sind öffentliche Netzwerkdaten. Die App kontaktiert dafür nichts anderes und verrät nichts über deine Wallet.",
                "Todo lo que hay en esta página procede ${if (public) "del servidor público" else "de tu nodo"} y son datos públicos de la red. La app no contacta con nada más para obtenerlo y no revela nada sobre tu billetera.",
                "Tudo nesta página vem ${if (public) "do servidor público" else "do seu nó"} e são dados públicos da rede. O app não contata mais nada para obtê-los e não revela nada sobre a sua carteira.",
                "Tutto in questa pagina proviene ${if (public) "dal server pubblico" else "dal tuo nodo"} ed è un dato pubblico della rete. L'app non contatta nient'altro per questo e non rivela nulla del tuo portafoglio.",
                "Wszystko na tej stronie pochodzi ${if (public) "z serwera publicznego" else "z twojego węzła"} i jest publicznymi danymi sieci. Aplikacja nie kontaktuje się w tym celu z niczym innym i nie zdradza nic o twoim portfelu.",
                "Tout ce qui figure sur cette page provient ${if (public) "du serveur public" else "de votre nœud"} et constitue des données publiques du réseau. L'appli ne contacte rien d'autre pour cela et ne révèle rien de votre portefeuille."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )
    }
}

@Composable
private fun StatCard(title: String, accent: Color = HayekOrange, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(
                title.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = valueColor)
    }
}

@Composable
private fun Big(value: String, unit: String = "", color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = color)
        if (unit.isNotEmpty()) Text(
            " $unit", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 5.dp)
        )
    }
}

@Composable
private fun Progress(fraction: Float, color: Color, label: String? = null) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "progress")
    Column(Modifier.padding(vertical = 6.dp)) {
        Box(
            Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                .background(color.copy(alpha = 0.15f))
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(RoundedCornerShape(5.dp)).background(color))
        }
        label?.let {
            Text(
                it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}

@Composable
private fun ConnectionCard(vm: WalletViewModel, s: NetworkStats, public: Boolean) {
    val addr = runCatching { ServerAddr.parse(vm.serverUrl) }.getOrNull()
    val color = if (public) HayekOrange else Green
    StatCard(L("Připojení", "Connection", "Verbindung", "Conexión", "Conexão", "Connessione", "Połączenie", "Connexion"), color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(12.dp).clip(CircleShape)
                    .background(if (vm.connected == false) MaterialTheme.colorScheme.error else color)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (public) L("Veřejný server", "Public server", "Öffentlicher Server", "Servidor público", "Servidor público", "Server pubblico", "Serwer publiczny", "Serveur public") else L("Váš vlastní uzel", "Your own node", "Deine eigene Node", "Tu propio nodo", "Seu próprio nó", "Il tuo nodo", "Własny węzeł", "Votre propre nœud"),
                fontSize = 18.sp, fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(6.dp))
        InfoRow(L("Software", "Software", "Software", "Software", "Software", "Software", "Oprogramowanie", "Logiciel"), s.serverVersion)
        InfoRow(L("Protokol Electrum", "Electrum protocol", "Electrum-Protokoll", "Protocolo Electrum", "Protocolo Electrum", "Protocollo Electrum", "Protokół Electrum", "Protocole Electrum"), s.protocol)
        InfoRow(L("Šifrování", "Encryption", "Verschlüsselung", "Cifrado", "Criptografia", "Cifratura", "Szyfrowanie", "Chiffrement"), when {
            addr?.ssl != true -> L("žádné (tcp)", "none (tcp)", "keine (tcp)", "ninguno (tcp)", "nenhuma (tcp)", "nessuna (tcp)", "brak (tcp)", "aucun (tcp)")
            public -> L("TLS · ověřeno autoritou", "TLS · verified by CA", "TLS · von CA geprüft", "TLS · verificado por CA", "TLS · verificado por CA", "TLS · verificato dalla CA", "TLS · zweryfikowany przez CA", "TLS · vérifié par une AC")
            else -> L("TLS · otisk certifikátu ověřen", "TLS · certificate pinned", "TLS · Zertifikat gepinnt", "TLS · certificado fijado", "TLS · certificado fixado", "TLS · certificato fissato", "TLS · certyfikat przypięty", "TLS · certificat épinglé")
        }, if (addr?.ssl == true) Green else MaterialTheme.colorScheme.error)
        InfoRow(
            L("Odezva", "Latency", "Latenz", "Latencia", "Latência", "Latenza", "Opóźnienie", "Latence"), "${s.latencyMs} ms",
            when {
                s.latencyMs < 150 -> Green
                s.latencyMs < 600 -> HayekOrange
                else -> MaterialTheme.colorScheme.error
            }
        )
        s.pruning?.let {
            InfoRow(
                L("Prořezaný uzel", "Pruned node", "Pruned Node", "Nodo podado", "Nó podado", "Nodo pruned", "Węzeł przycięty (pruned)", "Nœud élagué (pruned)"),
                L("drží posledních ${NetFmt.num(it)} bloků", "keeps last ${NetFmt.num(it)} blocks", "behält die letzten ${NetFmt.num(it)} Blöcke", "conserva los últimos ${NetFmt.num(it)} bloques", "mantém os últimos ${NetFmt.num(it)} blocos", "conserva gli ultimi ${NetFmt.num(it)} blocchi", "przechowuje ostatnie ${NetFmt.num(it)} bloków", "conserve les ${NetFmt.num(it)} derniers blocs")
            )
        }
        if (public) Text(
            L(
                "Veřejný server vidí adresy vaší peněženky, zůstatek a IP adresu. Pro plné soukromí si připojte vlastní uzel.",
                "A public server sees your wallet's addresses, balance and IP address. Connect your own node for full privacy.",
                "Ein öffentlicher Server sieht die Adressen deiner Wallet, das Guthaben und deine IP-Adresse. Verbinde deine eigene Node für volle Privatsphäre.",
                "Un servidor público ve las direcciones de tu billetera, el saldo y tu dirección IP. Conecta tu propio nodo para tener privacidad total.",
                "Um servidor público vê os endereços da sua carteira, o saldo e o seu endereço IP. Conecte o seu próprio nó para ter privacidade total.",
                "Un server pubblico vede gli indirizzi del portafoglio, il saldo e l'indirizzo IP. Collega il tuo nodo per la piena privacy.",
                "Serwer publiczny widzi adresy portfela, saldo i adres IP. Podłącz własny węzeł, aby mieć pełną prywatność.",
                "Un serveur public voit les adresses de votre portefeuille, votre solde et votre adresse IP. Connectez votre propre nœud pour une confidentialité totale."
            ),
            fontSize = 12.sp, color = HayekOrange, modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun BlocksCard(s: NetworkStats, now: Long) {
    val since = (now / 1000 - s.tipTime).coerceAtLeast(0)
    val avg = (s.tipTime - s.dayAgoTime) / 144.0
    StatCard(L("Bloky", "Blocks", "Blöcke", "Bloques", "Blocos", "Blocchi", "Bloki", "Blocs")) {
        Big(NetFmt.num(s.tipHeight))
        Text(
            L("Poslední blok ", "Latest block ", "Letzter Block ", "Último bloque ", "Último bloco ", "Ultimo blocco ", "Ostatni blok ", "Dernier bloc ") + NetFmt.ago(since), fontSize = 13.sp,
            color = if (since > 3600) HayekOrange else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        // Mezery mezi posledními bloky jako sloupce; poslední sloupec „teď“ roste v reálném čase.
        val gaps = s.recentTimes.zipWithNext { a, b -> (a - b).coerceAtLeast(0) }.reversed() + since
        val labels = (s.recentTimes.size - 1 downTo 1).map { "${s.tipHeight - it + 1}".takeLast(3) } + L("teď", "now", "jetzt", "ahora", "agora", "ora", "teraz", "maintenant")
        val max = maxOf(1200L, gaps.maxOrNull() ?: 0)
        Row(
            Modifier.fillMaxWidth().height(86.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            gaps.forEachIndexed { i, g ->
                val live = i == gaps.lastIndex
                val c = when {
                    live -> HayekOrange.copy(alpha = 0.45f)
                    g <= 900 -> Green
                    g <= 1800 -> HayekOrange
                    else -> MaterialTheme.colorScheme.error
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${(g / 60.0).roundToLong()}′", fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val h by animateFloatAsState((g.toFloat() / max).coerceIn(0.04f, 1f), label = "bar")
                    Box(
                        Modifier.fillMaxWidth().fillMaxHeight(h * 0.78f)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(c)
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEach {
                Text(
                    it, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        InfoRow(L("Průměrná doba bloku (24 h)", "Average block time (24 h)", "Durchschnittliche Blockzeit (24 h)", "Tiempo medio entre bloques (24 h)", "Tempo médio entre blocos (24 h)", "Tempo medio di blocco (24 h)", "Średni czas bloku (24 h)", "Temps de bloc moyen (24 h)"), NetFmt.dur(avg.roundToLong()))
        InfoRow(
            L("Posledních 144 bloků trvalo", "The last 144 blocks took", "Die letzten 144 Blöcke dauerten", "Los últimos 144 bloques tardaron", "Os últimos 144 blocos levaram", "Gli ultimi 144 blocchi hanno richiesto", "Ostatnie 144 bloki zajęły", "Les 144 derniers blocs ont pris"),
            NetFmt.dur(s.tipTime - s.dayAgoTime, short = true) + L(" (cíl 24 h)", " (target 24 h)", " (Ziel 24 h)", " (objetivo 24 h)", " (meta 24 h)", " (obiettivo 24 h)", " (cel 24 h)", " (objectif 24 h)")
        )
    }
}

@Composable
private fun MiningCard(s: NetworkStats) {
    val diff = ChainMath.difficulty(s.bits)
    val avg = (s.tipTime - s.dayAgoTime) / 144.0
    StatCard(L("Těžba", "Mining", "Mining", "Minería", "Mineração", "Mining", "Kopanie", "Minage")) {
        Text(
            L("Výkon sítě (odhad za 24 h)", "Network hashrate (24 h estimate)", "Hashrate des Netzwerks (24-h-Schätzung)", "Hashrate de la red (estimación de 24 h)", "Hashrate da rede (estimativa de 24 h)", "Hashrate della rete (stima 24 h)", "Hashrate sieci (szacunek 24 h)", "Hashrate du réseau (estimation 24 h)"),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Big(NetFmt.hashrate(ChainMath.hashrate(diff, avg)))
        InfoRow(L("Obtížnost", "Difficulty", "Schwierigkeit", "Dificultad", "Dificuldade", "Difficoltà", "Trudność", "Difficulté"), NetFmt.difficulty(diff))
        InfoRow(L("Odměna za blok", "Block subsidy", "Block-Subsidy", "Subsidio del bloque", "Subsídio do bloco", "Ricompensa del blocco", "Nagroda za blok", "Subvention de bloc"), NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3))
        Text(
            L(
                "Výkon se odhaduje z obtížnosti a skutečných časů bloků – žádný server ho přímo nezná.",
                "Hashrate is estimated from difficulty and actual block times – no server knows it directly.",
                "Die Hashrate wird aus Schwierigkeit und tatsächlichen Blockzeiten geschätzt – kein Server kennt sie direkt.",
                "El hashrate se estima a partir de la dificultad y de los tiempos reales de los bloques; ningún servidor lo conoce directamente.",
                "O hashrate é estimado a partir da dificuldade e dos tempos reais dos blocos; nenhum servidor o conhece diretamente.",
                "L'hashrate è stimato dalla difficoltà e dai tempi reali dei blocchi – nessun server lo conosce direttamente.",
                "Hashrate szacuje się z trudności i rzeczywistych czasów bloków – żaden serwer nie zna go bezpośrednio.",
                "Le hashrate est estimé à partir de la difficulté et des temps de bloc réels – aucun serveur ne le connaît directement."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun RetargetCard(s: NetworkStats, now: Long) {
    val r = ChainMath.retarget(s.tipHeight, s.tipTime, s.epochStartTime)
    StatCard(L("Úprava obtížnosti", "Difficulty adjustment", "Schwierigkeitsanpassung", "Ajuste de dificultad", "Ajuste de dificuldade", "Aggiustamento della difficoltà", "Korekta trudności", "Ajustement de la difficulté")) {
        Row(verticalAlignment = Alignment.Bottom) {
            r.change?.let { Big(NetFmt.signedPct(it), color = if (it >= 0) HayekOrange else Green) } ?: Big("—")
            Spacer(Modifier.width(8.dp))
            Text(
                L("odhad", "estimate", "Schätzung", "estimación", "estimativa", "stima", "szacunek", "estimation"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Progress(
            r.blocksDone.toFloat() / ChainMath.RETARGET, HayekOrange,
            L(
                "${NetFmt.num(r.blocksDone)} z 2 016 bloků · zbývá ${NetFmt.num(r.blocksLeft)}",
                "${NetFmt.num(r.blocksDone)} of 2,016 blocks · ${NetFmt.num(r.blocksLeft)} left",
                "${NetFmt.num(r.blocksDone)} von 2.016 Blöcken · noch ${NetFmt.num(r.blocksLeft)}",
                "${NetFmt.num(r.blocksDone)} de 2.016 bloques · faltan ${NetFmt.num(r.blocksLeft)}",
                "${NetFmt.num(r.blocksDone)} de 2.016 blocos · faltam ${NetFmt.num(r.blocksLeft)}",
                "${NetFmt.num(r.blocksDone)} di 2.016 blocchi · ne mancano ${NetFmt.num(r.blocksLeft)}",
                "${NetFmt.num(r.blocksDone)} z 2 016 bloków · zostało ${NetFmt.num(r.blocksLeft)}",
                "${NetFmt.num(r.blocksDone)} sur 2 016 blocs · reste ${NetFmt.num(r.blocksLeft)}"
            )
        )
        InfoRow(
            L("Přepočet přibližně", "Expected around", "Erwartet um den", "Previsto hacia", "Previsto para cerca de", "Previsto intorno a", "Spodziewana około", "Prévu vers le"),
            NetFmt.date(now + r.etaSec * 1000) + L(" (za ", " (in ", " (in ", " (en ", " (em ", " (tra ", " (za ", " (dans ") + NetFmt.dur(r.etaSec, short = true) + ")"
        )
        r.avgSec?.let {
            InfoRow(L("Průměrný blok v tomto období", "Average block this period", "Durchschnittlicher Block in dieser Periode", "Bloque medio en este periodo", "Bloco médio neste período", "Blocco medio in questo periodo", "Średni blok w tym okresie", "Bloc moyen sur cette période"), NetFmt.dur(it.roundToLong()))
        }
        Text(
            L(
                "Každých 2 016 bloků síť upraví obtížnost tak, aby blok vznikal v průměru za 10 minut.",
                "Every 2,016 blocks the network adjusts difficulty so a block comes every 10 minutes on average.",
                "Alle 2.016 Blöcke passt das Netzwerk die Schwierigkeit an, damit im Schnitt alle 10 Minuten ein Block kommt.",
                "Cada 2.016 bloques la red ajusta la dificultad para que llegue un bloque cada 10 minutos de media.",
                "A cada 2.016 blocos a rede ajusta a dificuldade para que chegue um bloco a cada 10 minutos, em média.",
                "Ogni 2.016 blocchi la rete regola la difficoltà in modo che arrivi in media un blocco ogni 10 minuti.",
                "Co 2 016 bloków sieć koryguje trudność tak, aby blok pojawiał się średnio co 10 minut.",
                "Tous les 2 016 blocs, le réseau ajuste la difficulté pour qu'un bloc arrive en moyenne toutes les 10 minutes."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun HalvingCard(s: NetworkStats, now: Long) {
    val h = ChainMath.halving(s.tipHeight)
    StatCard(L("Halving", "Halving", "Halving", "Halving", "Halving", "Halving", "Halving", "Halving")) {
        Big(NetFmt.num(h.blocksLeft), L("bloků", "blocks", "Blöcke", "bloques", "blocos", "blocchi", "bloków", "blocs"))
        Progress(
            h.progress, HayekOrange,
            L(
                "blok ${NetFmt.num(h.nextHeight)} · přibližně ${NetFmt.monthYear(now + h.etaSec * 1000)}",
                "block ${NetFmt.num(h.nextHeight)} · around ${NetFmt.monthYear(now + h.etaSec * 1000)}",
                "Block ${NetFmt.num(h.nextHeight)} · etwa ${NetFmt.monthYear(now + h.etaSec * 1000)}",
                "bloque ${NetFmt.num(h.nextHeight)} · hacia ${NetFmt.monthYear(now + h.etaSec * 1000)}",
                "bloco ${NetFmt.num(h.nextHeight)} · por volta de ${NetFmt.monthYear(now + h.etaSec * 1000)}",
                "blocco ${NetFmt.num(h.nextHeight)} · intorno a ${NetFmt.monthYear(now + h.etaSec * 1000)}",
                "blok ${NetFmt.num(h.nextHeight)} · około ${NetFmt.monthYear(now + h.etaSec * 1000)}",
                "bloc ${NetFmt.num(h.nextHeight)} · vers ${NetFmt.monthYear(now + h.etaSec * 1000)}"
            )
        )
        InfoRow(
            L("Odměna teď → potom", "Subsidy now → after", "Subsidy jetzt → danach", "Subsidio ahora → después", "Subsídio agora → depois", "Ricompensa ora → dopo", "Nagroda teraz → potem", "Subvention maintenant → après"),
            NetFmt.btc(h.subsidyNow, 4) + " → " + NetFmt.btc(h.subsidyNext, 5)
        )
    }
}

@Composable
private fun SupplyCard(s: NetworkStats) {
    val mined = ChainMath.supply(s.tipHeight)
    val frac = mined.toDouble() / ChainMath.MAX_SUPPLY_SAT
    StatCard(L("Vytěženo", "Mined so far", "Bisher geschürft", "Minado hasta ahora", "Minerado até agora", "Estratti finora", "Wykopano dotąd", "Minés jusqu'ici")) {
        Big(NetFmt.dec(mined / 1e8, 0), "BTC")
        Progress(
            frac.toFloat(), HayekOrange,
            NetFmt.dec(frac * 100, 3) + L(" % z 21 000 000 BTC", "% of 21,000,000 BTC", " % von 21.000.000 BTC", "% de 21.000.000 BTC", "% de 21.000.000 BTC", "% di 21.000.000 BTC", "% z 21 000 000 BTC", "% de 21 000 000 BTC")
        )
        InfoRow(L("Zbývá vytěžit", "Left to mine", "Noch zu schürfen", "Queda por minar", "Falta minerar", "Restano da estrarre", "Zostało do wykopania", "Reste à miner"), NetFmt.dec((ChainMath.MAX_SUPPLY_SAT - mined) / 1e8, 0) + " BTC")
        Text(
            L(
                "Spočítáno přesně z výšky bloku. Část mincí je navždy ztracená, skutečně dostupných je méně.",
                "Calculated exactly from block height. Some coins are lost forever, so fewer are actually available.",
                "Exakt aus der Blockhöhe berechnet. Einige Coins sind für immer verloren, tatsächlich verfügbar sind also weniger.",
                "Calculado exactamente a partir de la altura del bloque. Algunas monedas se han perdido para siempre, así que en realidad hay menos disponibles.",
                "Calculado exatamente a partir da altura do bloco. Algumas moedas foram perdidas para sempre, então na prática há menos disponíveis.",
                "Calcolato esattamente dall'altezza del blocco. Alcune monete sono perse per sempre, quindi in realtà ne sono disponibili meno.",
                "Obliczone dokładnie z wysokości bloku. Część monet jest stracona na zawsze, więc faktycznie dostępnych jest mniej.",
                "Calculé exactement à partir de la hauteur de bloc. Certaines pièces sont perdues à jamais, il y en a donc moins réellement disponibles."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun FeesCard(s: NetworkStats) {
    StatCard(L("Poplatky", "Fees", "Gebühren", "Comisiones", "Taxas", "Commissioni", "Opłaty", "Frais")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(L("Rychle", "Fast", "Schnell", "Rápida", "Rápida", "Veloce", "Szybko", "Rapide"), "~20 min", s.fastFee),
                Triple(L("Běžně", "Normal", "Normal", "Normal", "Normal", "Normale", "Normalnie", "Normal"), L("~1 h", "~1 h", "~1 Std.", "~1 h", "~1 h", "~1 h", "~1 h", "~1 h"), s.normalFee),
                Triple(L("Pomalu", "Slow", "Langsam", "Lenta", "Lenta", "Lenta", "Wolno", "Lent"), L("~1 den", "~1 day", "~1 Tag", "~1 día", "~1 dia", "~1 giorno", "~1 dzień", "~1 jour"), s.slowFee)
            )
                .forEachIndexed { i, (name, eta, rate) ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(HayekOrange.copy(alpha = if (i == 0) 0.16f else 0.07f))
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "$rate", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            color = if (i == 0) HayekOrange else MaterialTheme.colorScheme.onSurface
                        )
                        Text("sat/vB", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$name · $eta", fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                        Text(
                            "≈ " + formatSat(rate * ChainMath.TYPICAL_TX_VB), fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
        }
        Spacer(Modifier.height(6.dp))
        InfoRow(
            L("Nejnižší poplatek, který uzel přijme", "Lowest fee the node accepts", "Niedrigste Gebühr, die die Node annimmt", "Comisión mínima que acepta el nodo", "Menor taxa que o nó aceita", "Commissione minima accettata dal nodo", "Najniższa opłata akceptowana przez węzeł", "Frais minimum acceptés par le nœud"),
            NetFmt.dec(s.relayFee, if (s.relayFee < 1) 2 else 1) + " sat/vB"
        )
        Text(
            L(
                "Částka „≈“ je cena běžné platby (1 vstup, 2 výstupy, 141 vB).",
                "The „≈“ amount is the cost of a typical payment (1 input, 2 outputs, 141 vB).",
                "Der Betrag mit „≈“ ist der Preis einer typischen Zahlung (1 Eingang, 2 Ausgänge, 141 vB).",
                "El importe „≈“ es el coste de un pago típico (1 entrada, 2 salidas, 141 vB).",
                "O valor „≈“ é o custo de um pagamento típico (1 entrada, 2 saídas, 141 vB).",
                "L'importo «≈» è il costo di un pagamento tipico (1 input, 2 output, 141 vB).",
                "Kwota „≈” to koszt typowej płatności (1 wejście, 2 wyjścia, 141 vB).",
                "Le montant « ≈ » est le coût d'un paiement typique (1 entrée, 2 sorties, 141 vB)."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Moje těžba: domácí těžaři z Nastavení, šance na blok a nejlepší podíl vůči obtížnosti sítě. */
@Composable
private fun MyMiningCard(vm: WalletViewModel, s: NetworkStats) {
    val hosts = vm.minerHosts
    StatCard(L("Moje těžba", "My mining", "Mein Mining", "Mi minería", "Minha mineração", "Il mio mining", "Moje kopanie", "Mon minage")) {
        if (hosts.isEmpty()) {
            Text(
                L(
                    "Máte doma těžaře (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Přidejte je v Nastavení → Těžaři a uvidíte tady jejich výkon a šanci na blok.",
                    "Mining at home (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Add your miners in Settings → Miners to see their hashrate and your odds of a block.",
                    "Schürfst du zu Hause (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Füge deine Miner unter Einstellungen → Miner hinzu und sieh ihre Hashrate und deine Chance auf einen Block.",
                    "¿Minas en casa (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Añade tus mineros en Ajustes → Mineros para ver su hashrate y tus probabilidades de encontrar un bloque.",
                    "Minera em casa (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Adicione seus mineradores em Configurações → Mineradores para ver o hashrate deles e as suas chances de achar um bloco.",
                    "Fai mining a casa (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Aggiungi i tuoi miner in Impostazioni → Miner per vedere il loro hashrate e le tue probabilità di trovare un blocco.",
                    "Kopiesz w domu (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Dodaj swoje koparki w Ustawienia → Koparki, żeby widzieć ich hashrate i swoje szanse na blok.",
                    "Vous minez chez vous (Bitaxe, NerdAxe, NerdQAxe, Avalon) ? Ajoutez vos mineurs dans Réglages → Mineurs pour voir leur hashrate et vos chances de trouver un bloc."
                ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { vm.screen = Screen.Settings }) {
                Text(L("Přidat těžaře ›", "Add miners ›", "Miner hinzufügen ›", "Añadir mineros ›", "Adicionar mineradores ›", "Aggiungi miner ›", "Dodaj koparki ›", "Ajouter des mineurs ›"))
            }
            return@StatCard
        }
        val list = vm.miners
        if (list == null) {
            Text(
                if (vm.minersLoading) L("Ptám se těžařů…", "Asking your miners…", "Frage deine Miner ab…", "Consultando tus mineros…", "Consultando seus mineradores…", "Interrogo i tuoi miner…", "Pytam twoje koparki…", "Interrogation de vos mineurs…") else "—",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@StatCard
        }
        val on = list.filter { it.online }
        val total = on.sumOf { it.hashrateGh }
        val diff = ChainMath.difficulty(s.bits)
        Row(verticalAlignment = Alignment.Bottom) {
            Big(MinerMath.rate(total))
            Spacer(Modifier.width(8.dp))
            Text(
                L("${on.size} z ${list.size} těží", "${on.size} of ${list.size} mining", "${on.size} von ${list.size} schürfen", "${on.size} de ${list.size} minando", "${on.size} de ${list.size} minerando", "${on.size} su ${list.size} in mining", "Kopie ${on.size} z ${list.size}", "${on.size} sur ${list.size} en minage"), fontSize = 12.sp,
                color = if (on.size == list.size) Green else HayekOrange, modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        on.sumOf { it.powerW ?: 0.0 }.takeIf { it > 0 }?.let { w ->
            InfoRow(
                L("Příkon celkem", "Total power", "Gesamtleistung", "Potencia total", "Potência total", "Potenza totale", "Łączna moc", "Puissance totale"),
                NetFmt.dec(w, 0) + " W" +
                    if (total > 0) " · " + NetFmt.dec(w / (total / 1000), 1) + " J/TH" else ""
            )
        }
        // Jednotliví těžaři.
        Spacer(Modifier.height(6.dp))
        list.forEach { m ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(8.dp).clip(CircleShape).background(
                        if (m.online && m.hashrateGh > 0) Green
                        else if (m.online) HayekOrange
                        else MaterialTheme.colorScheme.error
                    )
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.name.ifBlank { m.host }, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(
                        if (!m.online) L("nedostupný", "unreachable", "nicht erreichbar", "inaccesible", "inacessível", "irraggiungibile", "nieosiągalna", "injoignable")
                        else listOfNotNull(
                            m.model.takeIf { it.isNotBlank() },
                            m.tempC?.let { NetFmt.dec(it, 0) + " °C" },
                            m.powerW?.let { NetFmt.dec(it, 0) + " W" }
                        ).joinToString(" · "),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1
                    )
                }
                Text(
                    if (m.online) MinerMath.rate(m.hashrateGh) else "—",
                    fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
            }
        }
        if (total > 0 && diff > 0) {
            val perDay = MinerMath.blocksPerDay(total, diff)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                L("Šance najít blok", "Odds of finding a block", "Chance, einen Block zu finden", "Probabilidad de encontrar un bloque", "Chance de encontrar um bloco", "Probabilità di trovare un blocco", "Szansa na znalezienie bloku", "Chances de trouver un bloc"), fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            InfoRow(L("Za den", "Per day", "Pro Tag", "Por día", "Por dia", "Al giorno", "Na dzień", "Par jour"), "1 : " + NetFmt.num((1 / perDay).roundToLong()))
            InfoRow(L("Za rok", "Per year", "Pro Jahr", "Por año", "Por ano", "All'anno", "Na rok", "Par an"), NetFmt.dec(MinerMath.chance(perDay, 365.0) * 100, 3) + L(" %", "%", " %", " %", "%", "%", "%", " %"))
            InfoRow(
                L("Průměrně jednou za", "On average once every", "Im Schnitt einmal alle", "De media una vez cada", "Em média uma vez a cada", "In media una volta ogni", "Średnio raz na", "En moyenne une fois tous les"),
                (1 / perDay / 365).let { y -> if (y >= 10) NetFmt.num(y.roundToLong()) else NetFmt.dec(y, 1) } +
                    L(" let", " years", " Jahre", " años", " anos", " anni", " lat", " ans")
            )
            Text(
                L(
                    "Pokud blok najdete, celá odměna (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + poplatky) je vaše.",
                    "If you find a block, the whole reward (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + fees) is yours.",
                    "Findest du einen Block, gehört die ganze Belohnung (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + Gebühren) dir.",
                    "Si encuentras un bloque, toda la recompensa (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + comisiones) es tuya.",
                    "Se você encontrar um bloco, toda a recompensa (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + taxas) é sua.",
                    "Se trovi un blocco, l'intera ricompensa (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + commissioni) è tua.",
                    "Jeśli znajdziesz blok, cała nagroda (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + opłaty) jest twoja.",
                    "Si vous trouvez un bloc, toute la récompense (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + frais) est à vous."
                ),
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val best = list.maxOfOrNull { it.bestDiff } ?: 0.0
        if (best > 0 && diff > 0) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                L("Nejlepší podíl", "Best share", "Bester Share", "Mejor share", "Melhor share", "Miglior share", "Najlepszy share", "Meilleure share"), fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Big(MinerMath.diff(best))
            val frac = (best / diff)
            Progress(
                kotlin.math.sqrt(frac.coerceIn(0.0, 1.0)).toFloat(), HayekOrange,
                L(
                    "Na blok je potřeba ${MinerMath.diff(diff)} · máte ${fracText(frac)} cesty",
                    "A block needs ${MinerMath.diff(diff)} · you are ${fracText(frac)} of the way",
                    "Ein Block braucht ${MinerMath.diff(diff)} · du bist bei ${fracText(frac)} des Wegs",
                    "Un bloque necesita ${MinerMath.diff(diff)} · llevas ${fracText(frac)} del camino",
                    "Um bloco precisa de ${MinerMath.diff(diff)} · você está a ${fracText(frac)} do caminho",
                    "Un blocco richiede ${MinerMath.diff(diff)} · sei a ${fracText(frac)} del cammino",
                    "Blok wymaga ${MinerMath.diff(diff)} · jesteś w ${fracText(frac)} drogi",
                    "Un bloc demande ${MinerMath.diff(diff)} · vous êtes à ${fracText(frac)} du chemin"
                )
            )
        }
        Text(
            L(
                "Údaje čte Hayek přímo z těžařů v domácí síti. Nic jim neposílá a nic nemění.",
                "Hayek reads this directly from the miners on your home network. It never sends them anything or changes anything.",
                "Hayek liest das direkt von den Minern in deinem Heimnetz. Es sendet ihnen nie etwas und ändert nichts.",
                "Hayek lee esto directamente de los mineros de tu red doméstica. Nunca les envía nada ni cambia nada.",
                "A Hayek lê isso diretamente dos mineradores na sua rede doméstica. Ela nunca envia nada a eles nem altera nada.",
                "Hayek legge questi dati direttamente dai miner nella tua rete di casa. Non invia loro mai nulla e non cambia nulla.",
                "Hayek odczytuje to bezpośrednio z koparek w twojej sieci domowej. Nigdy nic im nie wysyła ani niczego nie zmienia.",
                "Hayek lit ces données directement sur les mineurs de votre réseau domestique. Il ne leur envoie jamais rien et ne change rien."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

private fun fracText(f: Double): String = when {
    f >= 0.01 -> NetFmt.dec(f * 100, 1) + L(" %", "%", " %", " %", "%", "%", "%", " %")
    f >= 1e-6 -> NetFmt.dec(f * 100, 4) + L(" %", "%", " %", " %", "%", "%", "%", " %")
    else -> "1 : " + NetFmt.num((1 / f).roundToLong())
}
