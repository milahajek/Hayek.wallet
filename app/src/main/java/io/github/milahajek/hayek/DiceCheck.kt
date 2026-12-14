package io.github.milahajek.hayek

/**
 * Kontrola, jestli hody vypadají jako skutečná kostka.
 *
 * Slova vznikají ze SHA-256 textu hodů, takže i „1111…“ dá platně vypadající slova –
 * jenže taková peněženka je pro útočníka snadno uhodnutelná. Proto před vytvořením slov
 * odmítneme hody, které náhodné být téměř jistě nemohou:
 *  - padla jen 1–2 různá čísla,
 *  - stejné číslo padlo 8× a víckrát za sebou (u 99 poctivých hodů zhruba 1 : 3000),
 *  - hody se opakují ve vzorci (1212…, 123456123456…, 112233…), perioda do 12.
 *
 * Nerovnoměrné rozložení čísel (chí-kvadrát) jen varuje – viz [unevenWarning].
 *
 * Poctivé hody tím neprojdou jen výjimečně (dlouhá série zhruba 1 : 3000); pak stačí hodit znovu.
 */
object DiceCheck {
    const val MAX_RUN = 8
    const val MAX_PERIOD = 12
    /** Podíl shod s hodem o periodu dřív, od kterého jde o vzorec (náhodně je to kolem 1/6). */
    const val PATTERN_RATIO = 0.6
    /** Kritická hodnota chí-kvadrátu pro 5 stupňů volnosti a p = 0,001. */
    const val CHI2_LIMIT = 20.515
    /**
     * Nad touto hodnotou chí-kvadrátu hody tvrdě odmítáme (kontrola č. 21). Ani hodně vadná skutečná kostka se při
     * 99 hodech prakticky nedostane nad ~42; tak vysoko jsou jen vymyšlené hody (např. střídání dvou čísel a jednou třetí).
     */
    const val CHI2_HARD = 60.0

    data class Stats(val counts: IntArray, val longestRun: Int, val runFace: Int, val period: Int?, val chi2: Double)

    fun stats(rolls: String): Stats {
        val counts = IntArray(6)
        rolls.forEach { c -> if (c in '1'..'6') counts[c - '1']++ }
        var longest = 0; var face = 0; var cur = 0
        for (i in rolls.indices) {
            cur = if (i > 0 && rolls[i] == rolls[i - 1]) cur + 1 else 1
            if (cur > longest) { longest = cur; face = rolls[i] - '0' }
        }
        var period: Int? = null
        for (p in 1..MAX_PERIOD) {
            val n = rolls.length - p
            if (n < 2 * p || n < 12) break
            val same = (p until rolls.length).count { rolls[it] == rolls[it - p] }
            if (same >= PATTERN_RATIO * n) { period = p; break }
        }
        val expected = rolls.length / 6.0
        val chi2 = if (rolls.isEmpty()) 0.0 else counts.sumOf { (it - expected) * (it - expected) / expected }
        return Stats(counts, longest, face, period, chi2)
    }

    /** Vrací srozumitelný popis problému, nebo null, když hody vypadají v pořádku. */
    fun problem(rolls: String): String? {
        if (rolls.length < 12) return null
        val s = stats(rolls)
        val distinct = s.counts.count { it > 0 }
        return when {
            distinct <= 2 -> L(
                "Padla jen ${if (distinct == 1) "jedna hodnota" else "dvě různé hodnoty"}. Tohle skutečná kostka neudělá.",
                "Only ${if (distinct == 1) "one value" else "two different values"} came up. A real die doesn't do that.",
                "Es ${if (distinct == 1) "kam nur ein Wert" else "kamen nur zwei verschiedene Werte"} vor. Das macht ein echter Würfel nicht.",
                "Solo ${if (distinct == 1) "ha salido un valor" else "han salido dos valores distintos"}. Un dado real no hace eso.",
                "Só ${if (distinct == 1) "saiu um valor" else "saíram dois valores diferentes"}. Um dado de verdade não faz isso.",
                "È uscit${if (distinct == 1) "o un solo valore" else "i solo due valori diversi"}. Un dado vero non fa così.",
                "Wypadł${if (distinct == 1) "a tylko jedna wartość" else "y tylko dwie różne wartości"}. Prawdziwa kostka tak nie robi.",
                "Seule${if (distinct == 1) " une valeur est sortie" else "s deux valeurs différentes sont sorties"}. Un vrai dé ne fait pas ça."
            )
            s.period != null -> L(
                "Hody se opakují ve vzorci (každý ${s.period}. hod je skoro vždy stejný). Házejte opravdu kostkou, nevymýšlejte si.",
                "The rolls repeat in a pattern (every ${s.period}th roll is almost always the same). Really roll a die, don't make the numbers up.",
                "Die Würfe wiederholen sich in einem Muster (jeder ${s.period}. Wurf ist fast immer gleich). Würfle wirklich, denk dir die Zahlen nicht aus.",
                "Las tiradas se repiten siguiendo un patrón (cada ${s.period}.ª tirada es casi siempre igual). Tira un dado de verdad, no te inventes los números.",
                "As jogadas se repetem em um padrão (a cada ${s.period} jogadas o resultado é quase sempre o mesmo). Jogue um dado de verdade, não invente os números.",
                "I lanci si ripetono secondo uno schema (ogni ${s.period}° lancio è quasi sempre uguale). Lancia davvero un dado, non inventare i numeri.",
                "Rzuty powtarzają się według wzoru (co ${s.period}. rzut jest prawie zawsze taki sam). Naprawdę rzucaj kostką, nie wymyślaj liczb.",
                "Les lancers se répètent selon un motif (un lancer sur ${s.period} est presque toujours identique). Lancez vraiment un dé, n'inventez pas les nombres."
            )
            s.longestRun >= MAX_RUN -> L(
                "Číslo ${s.runFace} padlo ${s.longestRun}× za sebou. U skutečné kostky je to krajně nepravděpodobné.",
                "The number ${s.runFace} came up ${s.longestRun} times in a row. With a real die that is extremely unlikely.",
                "Die Zahl ${s.runFace} kam ${s.longestRun}-mal hintereinander. Mit einem echten Würfel ist das extrem unwahrscheinlich.",
                "El número ${s.runFace} ha salido ${s.longestRun} veces seguidas. Con un dado real eso es extremadamente improbable.",
                "O número ${s.runFace} saiu ${s.longestRun} vezes seguidas. Com um dado de verdade isso é extremamente improvável.",
                "Il numero ${s.runFace} è uscito ${s.longestRun} volte di fila. Con un dado vero è estremamente improbabile.",
                "Liczba ${s.runFace} wypadła ${s.longestRun} razy z rzędu. Przy prawdziwej kostce to skrajnie mało prawdopodobne.",
                "Le nombre ${s.runFace} est sorti ${s.longestRun} fois de suite. Avec un vrai dé, c'est extrêmement improbable."
            )
            rolls.length >= MIN_ROLLS && s.chi2 > CHI2_HARD -> L(
                "Rozložení čísel je tak nerovnoměrné (${countsText(s.counts)}), že nejde o skutečnou kostku.",
                "The numbers are so uneven (${countsText(s.counts)}) that this can't be a real die.",
                "Die Zahlen sind so ungleichmäßig verteilt (${countsText(s.counts)}), dass das kein echter Würfel sein kann.",
                "Los números están tan desequilibrados (${countsText(s.counts)}) que esto no puede ser un dado real.",
                "Os números estão tão desequilibrados (${countsText(s.counts)}) que isso não pode ser um dado de verdade.",
                "I numeri sono così squilibrati (${countsText(s.counts)}) che non può essere un vero dado.",
                "Liczby są tak nierówne (${countsText(s.counts)}), że to nie może być prawdziwa kostka.",
                "Les nombres sont si déséquilibrés (${countsText(s.counts)}) que ce ne peut pas être un vrai dé."
            )
            else -> null
        }
    }

    /**
     * Nerovnoměrné rozložení čísel (chí-kvadrát, p < 0,001). Na rozdíl od [problem] jen varuje: poctivé hody
     * sem spadnou zhruba 1× z 1000 a uživatel je může vědomě ponechat. Null, když je rozložení v pořádku
     * nebo když hody už odmítá [problem].
     */
    fun unevenWarning(rolls: String): String? {
        if (rolls.length < MIN_ROLLS || problem(rolls) != null) return null
        val s = stats(rolls)
        if (s.chi2 <= CHI2_LIMIT) return null
        return L(
            "Některá čísla padají výrazně častěji než jiná (${countsText(s.counts)}). Kostka je možná nevyvážená, nebo hody nejsou náhodné.",
            "Some numbers come up much more often than others (${countsText(s.counts)}). The die may be unbalanced, or the rolls aren't random.",
            "Einige Zahlen kommen viel häufiger vor als andere (${countsText(s.counts)}). Der Würfel ist vielleicht unausgewogen, oder die Würfe sind nicht zufällig.",
            "Algunos números salen mucho más que otros (${countsText(s.counts)}). Puede que el dado esté desequilibrado o que las tiradas no sean aleatorias.",
            "Alguns números saem muito mais do que outros (${countsText(s.counts)}). O dado pode estar desbalanceado, ou as jogadas não são aleatórias.",
            "Alcuni numeri escono molto più spesso di altri (${countsText(s.counts)}). Il dado potrebbe essere sbilanciato, oppure i lanci non sono casuali.",
            "Niektóre liczby wypadają dużo częściej niż inne (${countsText(s.counts)}). Kostka może być niewyważona albo rzuty nie są losowe.",
            "Certains nombres sortent bien plus souvent que d'autres (${countsText(s.counts)}). Le dé est peut-être déséquilibré, ou les lancers ne sont pas aléatoires."
        )
    }

    private fun countsText(c: IntArray) = c.withIndex().joinToString(", ") { (i, n) -> "${i + 1}: $n×" }
}
