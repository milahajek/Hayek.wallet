package io.github.milahajek.hayek

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Kolik stojí utratit minci: každá mince je ve transakci jeden vstup.
 * Peněženka používá adresy P2WPKH (bc1q…), jejichž vstup má 67,75 vB → počítáme 68 vB.
 * Cena = 68 × sazba (sat/vB). Mince, u které cena dosáhne hodnoty, se utratit nevyplatí.
 */
object SpendCost {
    const val INPUT_VB = 68L

    enum class Level(
        private val cs: String, private val en: String, private val de: String,
        private val es: String, private val pt: String, private val it: String, private val pl: String,
        private val fr: String, val color: Color,
    ) {
        CHEAP("Levná", "Cheap", "Günstig", "Barata", "Barata", "Economica", "Tania", "Bon marché", Color(0xFF2E9E5B)),
        FAIR("Dražší", "Pricier", "Teurer", "Algo cara", "Meio cara", "Più cara", "Droższa", "Plus chère", Color(0xFFE0A100)),
        COSTLY("Drahá", "Costly", "Teuer", "Cara", "Cara", "Cara", "Droga", "Chère", Color(0xFFE0612B)),
        DUST("Nevyplatí se", "Not worth it", "Lohnt sich nicht", "No compensa", "Não compensa", "Non conviene", "Nie opłaca się", "Ne vaut pas la peine", Color(0xFFB03A3A));
        val label get() = L(cs, en, de, es, pt, it, pl, fr)
    }

    fun cost(rate: Long) = INPUT_VB * rate
    /** Podíl poplatku na hodnotě mince (1.0 = poplatek sní celou minci). */
    fun share(valueSat: Long, rate: Long) =
        if (valueSat <= 0) Double.POSITIVE_INFINITY else cost(rate).toDouble() / valueSat
    /** Sazba, od které poplatek za vstup sní celou minci. */
    fun breakEven(valueSat: Long) = valueSat / INPUT_VB
    fun level(valueSat: Long, rate: Long): Level = share(valueSat, rate).let {
        when {
            it < 0.01 -> Level.CHEAP
            it < 0.10 -> Level.FAIR
            it < 1.0 -> Level.COSTLY
            else -> Level.DUST
        }
    }

    fun pct(share: Double): String = when {
        share.isInfinite() || share >= 10 -> ">999 %"
        share < 0.001 -> L("<0,1 %", "<0.1%", "<0,1 %", "<0,1 %", "<0,1%", "<0,1%", "<0,1%", "<0,1 %")
        share < 0.1 -> String.format(Locale.US, "%.1f", share * 100)
            .let { L("${it.replace('.', ',')} %", "$it%", "${it.replace('.', ',')} %", "${it.replace('.', ',')} %", "${it.replace('.', ',')}%", "${it.replace('.', ',')}%", "${it.replace('.', ',')}%", "${it.replace('.', ',')} %") }
        else -> "${(share * 100).roundToLong()}" + L(" %", "%", " %", " %", "%", "%", "%", " %")
    }
}

/** Sazba, se kterou počítá obrazovka Mince: vlastní volba, jinak běžný odhad, jinak 5 sat/vB. */
fun WalletViewModel.spendRate(): Long = spendRateChoice ?: feeEstimates?.normal ?: 5L

private fun fmtNum(n: Long) =
    String.format(Lang.locale, "%,d", n)

private fun coinsWord(n: Int) = when {
    Lang.german -> if (n == 1) "Coin" else "Coins"
    Lang.code == "es" -> if (n == 1) "moneda" else "monedas"
    Lang.code == "pt" -> if (n == 1) "moeda" else "moedas"
    Lang.code == "it" -> if (n == 1) "moneta" else "monete"
    Lang.code == "fr" -> if (n == 1) "pièce" else "pièces"
    // Polština: 1 moneta, 2–4 (kromě 12–14) monety, jinak monet.
    Lang.code == "pl" -> when {
        n == 1 -> "moneta"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "monety"
        else -> "monet"
    }
    Lang.english -> if (n == 1) "coin" else "coins"
    n == 1 -> "mince"
    n in 2..4 -> "mince"
    else -> "mincí"
}

/** Karta nad seznamem mincí: volba sazby, souhrn a rozložení mincí podle ceny utracení. */
@Composable
fun SpendCostCard(vm: WalletViewModel) {
    val coins = vm.coins.filter { !it.frozen }
    if (coins.isEmpty()) return
    val rate = vm.spendRate()
    val est = vm.feeEstimates
    val levels = coins.groupingBy { SpendCost.level(it.valueSat, rate) }.eachCount()
    val total = coins.sumOf { it.valueSat }
    val allCost = SpendCost.cost(rate) * coins.size
    GlassCard(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    L("Cena utracení", "Spending cost", "Kosten des Ausgebens", "Coste de gastar", "Custo para gastar", "Costo di spesa", "Koszt wydania", "Coût de dépense"), fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                Text("$rate sat/vB", fontWeight = FontWeight.Bold, color = HayekOrange)
            }
            Text(
                L(
                    "Každá mince stojí při platbě ${SpendCost.INPUT_VB} vB poplatku navíc.",
                    "Each coin adds ${SpendCost.INPUT_VB} vB of fee to a payment.",
                    "Jeder Coin erhöht die Gebühr einer Zahlung um ${SpendCost.INPUT_VB} vB.",
                    "Cada moneda añade ${SpendCost.INPUT_VB} vB de comisión a un pago.",
                    "Cada moeda acrescenta ${SpendCost.INPUT_VB} vB de taxa a um pagamento.",
                    "Ogni moneta aggiunge ${SpendCost.INPUT_VB} vB di commissione a un pagamento.",
                    "Każda moneta dodaje do płatności ${SpendCost.INPUT_VB} vB opłaty.",
                    "Chaque pièce ajoute ${SpendCost.INPUT_VB} vB de frais à un paiement."
                ),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))

            // Rychlá volba podle aktuálních odhadů + posuvník „co kdyby“.
            if (est != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    L("Pomalu", "Slow", "Langsam", "Lenta", "Lenta", "Lenta", "Wolno", "Lent") to est.slow, L("Běžně", "Normal", "Normal", "Normal", "Normal", "Normale", "Normalnie", "Normal") to est.normal, L("Rychle", "Fast", "Schnell", "Rápida", "Rápida", "Veloce", "Szybko", "Rapide") to est.fast
                ).forEach { (name, r) ->
                    FilterChip(
                        selected = rate == r, onClick = { vm.spendRateChoice = r },
                        label = { Text("$name · $r", fontSize = 12.sp) }, modifier = Modifier.weight(1f)
                    )
                }
            }
            Slider(
                value = rateToSlider(rate), onValueChange = { vm.spendRateChoice = sliderToRate(it) },
                colors = SliderDefaults.colors(thumbColor = HayekOrange, activeTrackColor = HayekOrange),
            )
            Text(
                L(
                    "Posuňte a zjistěte, co by mince stály při vysokých poplatcích (1–500 sat/vB).",
                    "Slide to see what your coins would cost at high fees (1–500 sat/vB).",
                    "Schiebe den Regler und sieh, was deine Coins bei hohen Gebühren kosten würden (1–500 sat/vB).",
                    "Desliza para ver cuánto costarían tus monedas con comisiones altas (1–500 sat/vB).",
                    "Deslize para ver quanto as suas moedas custariam com taxas altas (1–500 sat/vB).",
                    "Scorri per vedere quanto costerebbero le tue monete con commissioni alte (1–500 sat/vB).",
                    "Przesuń, aby zobaczyć, ile kosztowałyby twoje monety przy wysokich opłatach (1–500 sat/vB).",
                    "Faites glisser pour voir ce que coûteraient vos pièces avec des frais élevés (1–500 sat/vB)."
                ),
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            // Rozložení mincí: barevný pruh + legenda.
            Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
                SpendCost.Level.entries.forEach { l ->
                    val n = levels[l] ?: 0
                    if (n > 0) Box(Modifier.weight(n.toFloat()).fillMaxHeight().background(l.color))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SpendCost.Level.entries.forEach { l ->
                    val n = levels[l] ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(8.dp).clip(CircleShape)
                                .background(if (n > 0) l.color else l.color.copy(alpha = 0.3f))
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "${l.label} $n", fontSize = 11.sp,
                            color = if (n > 0) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                L(
                    "Utratit všechny ${coins.size} ${coinsWord(coins.size)} najednou: ${formatSat(allCost)} (${SpendCost.pct(allCost.toDouble() / total)} hodnoty)",
                    "Spending all ${coins.size} ${coinsWord(coins.size)} at once: ${formatSat(allCost)} (${SpendCost.pct(allCost.toDouble() / total)} of value)",
                    "Alle ${coins.size} ${coinsWord(coins.size)} auf einmal ausgeben: ${formatSat(allCost)} (${SpendCost.pct(allCost.toDouble() / total)} des Werts)",
                    "Gastar las ${coins.size} ${coinsWord(coins.size)} a la vez: ${formatSat(allCost)} (${SpendCost.pct(allCost.toDouble() / total)} del valor)",
                    "Gastar todas as ${coins.size} ${coinsWord(coins.size)} de uma vez: ${formatSat(allCost)} (${SpendCost.pct(allCost.toDouble() / total)} do valor)",
                    "Spendere tutte le ${coins.size} ${coinsWord(coins.size)} insieme: ${formatSat(allCost)} (${SpendCost.pct(allCost.toDouble() / total)} del valore)",
                    "Wydanie wszystkich (${coins.size} ${coinsWord(coins.size)}) naraz: ${formatSat(allCost)} (${SpendCost.pct(allCost.toDouble() / total)} wartości)",
                    "Dépenser les ${coins.size} ${coinsWord(coins.size)} d'un coup : ${formatSat(allCost)} (${SpendCost.pct(allCost.toDouble() / total)} de la valeur)"
                ),
                fontSize = 13.sp, fontWeight = FontWeight.Medium
            )
            val dust = levels[SpendCost.Level.DUST] ?: 0
            if (dust > 0) Text(
                L(
                    "$dust ${coinsWord(dust)} by při této sazbě ${when (dust) { 1 -> "stála"; in 2..4 -> "stály"; else -> "stálo" }} víc, než je ${if (dust == 1) "její" else "jejich"} hodnota.",
                    "$dust ${coinsWord(dust)} would cost more than ${if (dust == 1) "its" else "their"} value at this rate.",
                    "$dust ${coinsWord(dust)} ${if (dust == 1) "würde bei diesem Satz mehr kosten, als er wert ist" else "würden bei diesem Satz mehr kosten, als sie wert sind"}.",
                    "A esta tarifa, gastar $dust ${coinsWord(dust)} costaría más de lo que ${if (dust == 1) "vale" else "valen"}.",
                    "Com esta taxa, gastar $dust ${coinsWord(dust)} custaria mais do que ${if (dust == 1) "ela vale" else "elas valem"}.",
                    "$dust ${coinsWord(dust)} costerebbe${if (dust == 1) " più del suo" else "ro più del loro"} valore con questa tariffa.",
                    "$dust ${coinsWord(dust)} przy tej stawce ${when { dust == 1 -> "kosztowałaby"; dust % 10 in 2..4 && dust % 100 !in 12..14 -> "kosztowałyby"; else -> "kosztowałoby" }} więcej, niż wynosi ${if (dust == 1) "jej" else "ich"} wartość.",
                    "$dust ${coinsWord(dust)} coûterai${if (dust == 1) "t plus que sa" else "ent plus que leur"} valeur à ce taux."
                ),
                fontSize = 12.sp, color = SpendCost.Level.DUST.color
            )
            // Tip na slučování: jen když jsou poplatky opravdu nízko a je co slučovat.
            val small = coins.count { SpendCost.share(it.valueSat, est?.normal ?: rate) >= 0.01 }
            if (est != null && est.normal <= 3 && small >= 2) {
                Spacer(Modifier.height(8.dp))
                Text(
                    L(
                        "💡 Poplatky jsou teď nízko – dobrá chvíle sloučit $small ${coinsWord(small)}, které jsou za běžných poplatků drahé. Vyberte je (vždy jen ze stejné skupiny KYC) a pošlete na vlastní adresu.",
                        "💡 Fees are low right now – a good moment to consolidate $small ${coinsWord(small)} that are costly at normal fees. Select them (only from the same KYC group) and send them to your own address.",
                        "💡 Die Gebühren sind gerade niedrig – ein guter Moment, um $small ${coinsWord(small)} zusammenzulegen, die bei normalen Gebühren teuer sind. Wähle sie aus (nur aus derselben KYC-Gruppe) und sende sie an deine eigene Adresse.",
                        "💡 Ahora las comisiones están bajas: buen momento para consolidar $small ${coinsWord(small)} que salen caras con comisiones normales. Selecciónalas (solo del mismo grupo KYC) y envíalas a tu propia dirección.",
                        "💡 As taxas estão baixas agora: um bom momento para consolidar $small ${coinsWord(small)} que saem caras com taxas normais. Selecione-as (apenas do mesmo grupo KYC) e envie-as para o seu próprio endereço.",
                        "💡 Le commissioni ora sono basse – un buon momento per consolidare $small ${coinsWord(small)} costose con le commissioni normali. Selezionale (solo dallo stesso gruppo KYC) e inviale a un tuo indirizzo.",
                        "💡 Opłaty są teraz niskie – dobry moment, żeby scalić $small ${coinsWord(small)} drogich przy zwykłych opłatach. Zaznacz je (tylko z tej samej grupy KYC) i wyślij na własny adres.",
                        "💡 Les frais sont bas en ce moment – un bon moment pour consolider $small ${coinsWord(small)} coûteuses avec des frais normaux. Sélectionnez-les (uniquement du même groupe KYC) et envoyez-les à votre propre adresse."
                    ),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Řádek u mince: tenký pruh podílu poplatku a jedna věta. */
@Composable
fun CoinSpendCost(valueSat: Long, rate: Long) {
    val share = SpendCost.share(valueSat, rate)
    val level = SpendCost.level(valueSat, rate)
    val color by animateColorAsState(level.color, label = "spendColor")
    // Odmocnina, aby byl rozdíl mezi 0,1 % a 5 % na pruhu vidět.
    val fill by animateFloatAsState(
        kotlin.math.sqrt(share.coerceIn(0.0, 1.0)).toFloat(), label = "spendFill"
    )
    Column(Modifier.padding(top = 4.dp)) {
        Box(
            Modifier.width(140.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                .background(color.copy(alpha = 0.18f))
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fill.coerceAtLeast(0.03f)).background(color))
        }
        Text(
            if (level == SpendCost.Level.DUST) L(
                "Utracení stojí ${formatSat(SpendCost.cost(rate))} – víc než mince",
                "Spending costs ${formatSat(SpendCost.cost(rate))} – more than the coin",
                "Ausgeben kostet ${formatSat(SpendCost.cost(rate))} – mehr als der Coin",
                "Gastarla cuesta ${formatSat(SpendCost.cost(rate))}: más que la moneda",
                "Gastar custa ${formatSat(SpendCost.cost(rate))}: mais do que a moeda",
                "Spenderla costa ${formatSat(SpendCost.cost(rate))} – più della moneta",
                "Wydanie kosztuje ${formatSat(SpendCost.cost(rate))} – więcej niż moneta",
                "La dépenser coûte ${formatSat(SpendCost.cost(rate))} – plus que la pièce"
            )
            else L(
                "Poplatek ${formatSat(SpendCost.cost(rate))} · ${SpendCost.pct(share)}",
                "Fee ${formatSat(SpendCost.cost(rate))} · ${SpendCost.pct(share)}",
                "Gebühr ${formatSat(SpendCost.cost(rate))} · ${SpendCost.pct(share)}",
                "Comisión ${formatSat(SpendCost.cost(rate))} · ${SpendCost.pct(share)}",
                "Taxa ${formatSat(SpendCost.cost(rate))} · ${SpendCost.pct(share)}",
                "Commissione ${formatSat(SpendCost.cost(rate))} · ${SpendCost.pct(share)}",
                "Opłata ${formatSat(SpendCost.cost(rate))} · ${SpendCost.pct(share)}",
                "Frais ${formatSat(SpendCost.cost(rate))} · ${SpendCost.pct(share)}"
            ) +
                // Hranice má smysl jen u dražších mincí; u velkých by to bylo nesmyslně vysoké číslo.
                if (level != SpendCost.Level.CHEAP) L(
                    " · nevyplatí se nad ${fmtNum(SpendCost.breakEven(valueSat))} sat/vB",
                    " · not worth it above ${fmtNum(SpendCost.breakEven(valueSat))} sat/vB",
                    " · lohnt sich nicht über ${fmtNum(SpendCost.breakEven(valueSat))} sat/vB",
                    " · no compensa por encima de ${fmtNum(SpendCost.breakEven(valueSat))} sat/vB",
                    " · não compensa acima de ${fmtNum(SpendCost.breakEven(valueSat))} sat/vB",
                    " · non conviene sopra ${fmtNum(SpendCost.breakEven(valueSat))} sat/vB",
                    " · nie opłaca się powyżej ${fmtNum(SpendCost.breakEven(valueSat))} sat/vB",
                    " · ne vaut pas la peine au-delà de ${fmtNum(SpendCost.breakEven(valueSat))} sat/vB"
                ) else "",
            fontSize = 11.sp, color = color
        )
    }
}

// Posuvník je logaritmický: jemně v nízkých sazbách, které jsou běžné,
// a pořád dosáhne na 500 sat/vB.
private const val MAX_RATE = 500.0
internal fun rateToSlider(rate: Long) =
    (kotlin.math.ln(rate.coerceIn(1, 500).toDouble()) / kotlin.math.ln(MAX_RATE)).toFloat()
internal fun sliderToRate(v: Float) =
    Math.exp(v.coerceIn(0f, 1f) * kotlin.math.ln(MAX_RATE)).roundToLong().coerceIn(1, 500)
