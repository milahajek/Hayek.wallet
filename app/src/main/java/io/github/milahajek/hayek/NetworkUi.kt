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
    fun ago(sec: Long): String = L("před ", "", "vor ") + dur(sec.coerceAtLeast(0), short = true) + L("", " ago", "")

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

    fun difficulty(d: Double): String = dec(d / 1e12, 2) + L(" bil.", " T", " T")

    fun btc(sat: Long, digits: Int = 2) = dec(sat / 1e8, digits) + " BTC"

    fun signedPct(x: Double) = (if (x >= 0) "+" else "−") + dec(kotlin.math.abs(x) * 100, 1) + L(" %", "%", " %")

    /** Přibližné datum: „květen 2028“ / „May 2028“. */
    fun monthYear(epochMs: Long): String = SimpleDateFormat("LLLL yyyy", loc).format(Date(epochMs))
    fun date(epochMs: Long): String =
        SimpleDateFormat(if (Lang.code == "en") "d MMM yyyy" else "d. M. yyyy", loc).format(Date(epochMs))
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
                Text(L("Stav sítě", "Network status", "Netzwerkstatus"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        vm.netLoading && s == null -> L("Načítám z vašeho uzlu…", "Loading from your node…", "Lade von deiner Node…")
                        s != null -> L("Aktualizováno ", "Updated ", "Aktualisiert ") + NetFmt.ago((now - s.fetchedAt) / 1000)
                        else -> ""
                    },
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (vm.netLoading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = HayekOrange)
            else IconButton(onClick = { vm.refreshNetwork() }) {
                Icon(Icons.Default.Refresh, L("Obnovit", "Refresh", "Aktualisieren"), tint = HayekOrange)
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
                "Alles auf dieser Seite stammt von ${if (public) "dem öffentlichen Server" else "deiner Node"} und sind öffentliche Netzwerkdaten. Die App kontaktiert dafür nichts anderes und verrät nichts über deine Wallet."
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
    StatCard(L("Připojení", "Connection", "Verbindung"), color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(12.dp).clip(CircleShape)
                    .background(if (vm.connected == false) MaterialTheme.colorScheme.error else color)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (public) L("Veřejný server", "Public server", "Öffentlicher Server") else L("Váš vlastní uzel", "Your own node", "Deine eigene Node"),
                fontSize = 18.sp, fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(6.dp))
        InfoRow(L("Software", "Software", "Software"), s.serverVersion)
        InfoRow(L("Protokol Electrum", "Electrum protocol", "Electrum-Protokoll"), s.protocol)
        InfoRow(L("Šifrování", "Encryption", "Verschlüsselung"), when {
            addr?.ssl != true -> L("žádné (tcp)", "none (tcp)", "keine (tcp)")
            public -> L("TLS · ověřeno autoritou", "TLS · verified by CA", "TLS · von CA geprüft")
            else -> L("TLS · otisk certifikátu ověřen", "TLS · certificate pinned", "TLS · Zertifikat gepinnt")
        }, if (addr?.ssl == true) Green else MaterialTheme.colorScheme.error)
        InfoRow(
            L("Odezva", "Latency", "Latenz"), "${s.latencyMs} ms",
            when {
                s.latencyMs < 150 -> Green
                s.latencyMs < 600 -> HayekOrange
                else -> MaterialTheme.colorScheme.error
            }
        )
        s.pruning?.let {
            InfoRow(
                L("Prořezaný uzel", "Pruned node", "Pruned Node"),
                L("drží posledních ${NetFmt.num(it)} bloků", "keeps last ${NetFmt.num(it)} blocks", "behält die letzten ${NetFmt.num(it)} Blöcke")
            )
        }
        if (public) Text(
            L(
                "Veřejný server vidí adresy vaší peněženky, zůstatek a IP adresu. Pro plné soukromí si připojte vlastní uzel.",
                "A public server sees your wallet's addresses, balance and IP address. Connect your own node for full privacy.",
                "Ein öffentlicher Server sieht die Adressen deiner Wallet, das Guthaben und deine IP-Adresse. Verbinde deine eigene Node für volle Privatsphäre."
            ),
            fontSize = 12.sp, color = HayekOrange, modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun BlocksCard(s: NetworkStats, now: Long) {
    val since = (now / 1000 - s.tipTime).coerceAtLeast(0)
    val avg = (s.tipTime - s.dayAgoTime) / 144.0
    StatCard(L("Bloky", "Blocks", "Blöcke")) {
        Big(NetFmt.num(s.tipHeight))
        Text(
            L("Poslední blok ", "Latest block ", "Letzter Block ") + NetFmt.ago(since), fontSize = 13.sp,
            color = if (since > 3600) HayekOrange else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        // Mezery mezi posledními bloky jako sloupce; poslední sloupec „teď“ roste v reálném čase.
        val gaps = s.recentTimes.zipWithNext { a, b -> (a - b).coerceAtLeast(0) }.reversed() + since
        val labels = (s.recentTimes.size - 1 downTo 1).map { "${s.tipHeight - it + 1}".takeLast(3) } + L("teď", "now", "jetzt")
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
        InfoRow(L("Průměrná doba bloku (24 h)", "Average block time (24 h)", "Durchschnittliche Blockzeit (24 h)"), NetFmt.dur(avg.roundToLong()))
        InfoRow(
            L("Posledních 144 bloků trvalo", "The last 144 blocks took", "Die letzten 144 Blöcke dauerten"),
            NetFmt.dur(s.tipTime - s.dayAgoTime, short = true) + L(" (cíl 24 h)", " (target 24 h)", " (Ziel 24 h)")
        )
    }
}

@Composable
private fun MiningCard(s: NetworkStats) {
    val diff = ChainMath.difficulty(s.bits)
    val avg = (s.tipTime - s.dayAgoTime) / 144.0
    StatCard(L("Těžba", "Mining", "Mining")) {
        Text(
            L("Výkon sítě (odhad za 24 h)", "Network hashrate (24 h estimate)", "Hashrate des Netzwerks (24-h-Schätzung)"),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Big(NetFmt.hashrate(ChainMath.hashrate(diff, avg)))
        InfoRow(L("Obtížnost", "Difficulty", "Schwierigkeit"), NetFmt.difficulty(diff))
        InfoRow(L("Odměna za blok", "Block subsidy", "Block-Subsidy"), NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3))
        Text(
            L(
                "Výkon se odhaduje z obtížnosti a skutečných časů bloků – žádný server ho přímo nezná.",
                "Hashrate is estimated from difficulty and actual block times – no server knows it directly.",
                "Die Hashrate wird aus Schwierigkeit und tatsächlichen Blockzeiten geschätzt – kein Server kennt sie direkt."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun RetargetCard(s: NetworkStats, now: Long) {
    val r = ChainMath.retarget(s.tipHeight, s.tipTime, s.epochStartTime)
    StatCard(L("Úprava obtížnosti", "Difficulty adjustment", "Schwierigkeitsanpassung")) {
        Row(verticalAlignment = Alignment.Bottom) {
            r.change?.let { Big(NetFmt.signedPct(it), color = if (it >= 0) HayekOrange else Green) } ?: Big("—")
            Spacer(Modifier.width(8.dp))
            Text(
                L("odhad", "estimate", "Schätzung"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Progress(
            r.blocksDone.toFloat() / ChainMath.RETARGET, HayekOrange,
            L(
                "${NetFmt.num(r.blocksDone)} z 2 016 bloků · zbývá ${NetFmt.num(r.blocksLeft)}",
                "${NetFmt.num(r.blocksDone)} of 2,016 blocks · ${NetFmt.num(r.blocksLeft)} left",
                "${NetFmt.num(r.blocksDone)} von 2.016 Blöcken · noch ${NetFmt.num(r.blocksLeft)}"
            )
        )
        InfoRow(
            L("Přepočet přibližně", "Expected around", "Erwartet um den"),
            NetFmt.date(now + r.etaSec * 1000) + L(" (za ", " (in ", " (in ") + NetFmt.dur(r.etaSec, short = true) + ")"
        )
        r.avgSec?.let {
            InfoRow(L("Průměrný blok v tomto období", "Average block this period", "Durchschnittlicher Block in dieser Periode"), NetFmt.dur(it.roundToLong()))
        }
        Text(
            L(
                "Každých 2 016 bloků síť upraví obtížnost tak, aby blok vznikal v průměru za 10 minut.",
                "Every 2,016 blocks the network adjusts difficulty so a block comes every 10 minutes on average.",
                "Alle 2.016 Blöcke passt das Netzwerk die Schwierigkeit an, damit im Schnitt alle 10 Minuten ein Block kommt."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun HalvingCard(s: NetworkStats, now: Long) {
    val h = ChainMath.halving(s.tipHeight)
    StatCard(L("Halving", "Halving", "Halving")) {
        Big(NetFmt.num(h.blocksLeft), L("bloků", "blocks", "Blöcke"))
        Progress(
            h.progress, HayekOrange,
            L(
                "blok ${NetFmt.num(h.nextHeight)} · přibližně ${NetFmt.monthYear(now + h.etaSec * 1000)}",
                "block ${NetFmt.num(h.nextHeight)} · around ${NetFmt.monthYear(now + h.etaSec * 1000)}",
                "Block ${NetFmt.num(h.nextHeight)} · etwa ${NetFmt.monthYear(now + h.etaSec * 1000)}"
            )
        )
        InfoRow(
            L("Odměna teď → potom", "Subsidy now → after", "Subsidy jetzt → danach"),
            NetFmt.btc(h.subsidyNow, 4) + " → " + NetFmt.btc(h.subsidyNext, 5)
        )
    }
}

@Composable
private fun SupplyCard(s: NetworkStats) {
    val mined = ChainMath.supply(s.tipHeight)
    val frac = mined.toDouble() / ChainMath.MAX_SUPPLY_SAT
    StatCard(L("Vytěženo", "Mined so far", "Bisher geschürft")) {
        Big(NetFmt.dec(mined / 1e8, 0), "BTC")
        Progress(
            frac.toFloat(), HayekOrange,
            NetFmt.dec(frac * 100, 3) + L(" % z 21 000 000 BTC", "% of 21,000,000 BTC", " % von 21.000.000 BTC")
        )
        InfoRow(L("Zbývá vytěžit", "Left to mine", "Noch zu schürfen"), NetFmt.dec((ChainMath.MAX_SUPPLY_SAT - mined) / 1e8, 0) + " BTC")
        Text(
            L(
                "Spočítáno přesně z výšky bloku. Část mincí je navždy ztracená, skutečně dostupných je méně.",
                "Calculated exactly from block height. Some coins are lost forever, so fewer are actually available.",
                "Exakt aus der Blockhöhe berechnet. Einige Coins sind für immer verloren, tatsächlich verfügbar sind also weniger."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun FeesCard(s: NetworkStats) {
    StatCard(L("Poplatky", "Fees", "Gebühren")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(L("Rychle", "Fast", "Schnell"), "~20 min", s.fastFee),
                Triple(L("Běžně", "Normal", "Normal"), L("~1 h", "~1 h", "~1 Std."), s.normalFee),
                Triple(L("Pomalu", "Slow", "Langsam"), L("~1 den", "~1 day", "~1 Tag"), s.slowFee)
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
            L("Nejnižší poplatek, který uzel přijme", "Lowest fee the node accepts", "Niedrigste Gebühr, die die Node annimmt"),
            NetFmt.dec(s.relayFee, if (s.relayFee < 1) 2 else 1) + " sat/vB"
        )
        Text(
            L(
                "Částka „≈“ je cena běžné platby (1 vstup, 2 výstupy, 141 vB).",
                "The „≈“ amount is the cost of a typical payment (1 input, 2 outputs, 141 vB).",
                "Der Betrag mit „≈“ ist der Preis einer typischen Zahlung (1 Eingang, 2 Ausgänge, 141 vB)."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Moje těžba: domácí těžaři z Nastavení, šance na blok a nejlepší podíl vůči obtížnosti sítě. */
@Composable
private fun MyMiningCard(vm: WalletViewModel, s: NetworkStats) {
    val hosts = vm.minerHosts
    StatCard(L("Moje těžba", "My mining", "Mein Mining")) {
        if (hosts.isEmpty()) {
            Text(
                L(
                    "Máte doma těžaře (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Přidejte je v Nastavení → Těžaři a uvidíte tady jejich výkon a šanci na blok.",
                    "Mining at home (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Add your miners in Settings → Miners to see their hashrate and your odds of a block.",
                    "Schürfst du zu Hause (Bitaxe, NerdAxe, NerdQAxe, Avalon)? Füge deine Miner unter Einstellungen → Miner hinzu und sieh ihre Hashrate und deine Chance auf einen Block."
                ),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { vm.screen = Screen.Settings }) {
                Text(L("Přidat těžaře ›", "Add miners ›", "Miner hinzufügen ›"))
            }
            return@StatCard
        }
        val list = vm.miners
        if (list == null) {
            Text(
                if (vm.minersLoading) L("Ptám se těžařů…", "Asking your miners…", "Frage deine Miner ab…") else "—",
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
                L("${on.size} z ${list.size} těží", "${on.size} of ${list.size} mining", "${on.size} von ${list.size} schürfen"), fontSize = 12.sp,
                color = if (on.size == list.size) Green else HayekOrange, modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        on.sumOf { it.powerW ?: 0.0 }.takeIf { it > 0 }?.let { w ->
            InfoRow(
                L("Příkon celkem", "Total power", "Gesamtleistung"),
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
                        if (!m.online) L("nedostupný", "unreachable", "nicht erreichbar")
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
                L("Šance najít blok", "Odds of finding a block", "Chance, einen Block zu finden"), fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            InfoRow(L("Za den", "Per day", "Pro Tag"), "1 : " + NetFmt.num((1 / perDay).roundToLong()))
            InfoRow(L("Za rok", "Per year", "Pro Jahr"), NetFmt.dec(MinerMath.chance(perDay, 365.0) * 100, 3) + L(" %", "%", " %"))
            InfoRow(
                L("Průměrně jednou za", "On average once every", "Im Schnitt einmal alle"),
                (1 / perDay / 365).let { y -> if (y >= 10) NetFmt.num(y.roundToLong()) else NetFmt.dec(y, 1) } +
                    L(" let", " years", " Jahre")
            )
            Text(
                L(
                    "Pokud blok najdete, celá odměna (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + poplatky) je vaše.",
                    "If you find a block, the whole reward (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + fees) is yours.",
                    "Findest du einen Block, gehört die ganze Belohnung (${NetFmt.btc(ChainMath.subsidy(s.tipHeight), 3)} + Gebühren) dir."
                ),
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val best = list.maxOfOrNull { it.bestDiff } ?: 0.0
        if (best > 0 && diff > 0) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                L("Nejlepší podíl", "Best share", "Bester Share"), fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Big(MinerMath.diff(best))
            val frac = (best / diff)
            Progress(
                kotlin.math.sqrt(frac.coerceIn(0.0, 1.0)).toFloat(), HayekOrange,
                L(
                    "Na blok je potřeba ${MinerMath.diff(diff)} · máte ${fracText(frac)} cesty",
                    "A block needs ${MinerMath.diff(diff)} · you are ${fracText(frac)} of the way",
                    "Ein Block braucht ${MinerMath.diff(diff)} · du bist bei ${fracText(frac)} des Wegs"
                )
            )
        }
        Text(
            L(
                "Údaje čte Hayek přímo z těžařů v domácí síti. Nic jim neposílá a nic nemění.",
                "Hayek reads this directly from the miners on your home network. It never sends them anything or changes anything.",
                "Hayek liest das direkt von den Minern in deinem Heimnetz. Es sendet ihnen nie etwas und ändert nichts."
            ),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

private fun fracText(f: Double): String = when {
    f >= 0.01 -> NetFmt.dec(f * 100, 1) + L(" %", "%", " %")
    f >= 1e-6 -> NetFmt.dec(f * 100, 4) + L(" %", "%", " %")
    else -> "1 : " + NetFmt.num((1 / f).roundToLong())
}
