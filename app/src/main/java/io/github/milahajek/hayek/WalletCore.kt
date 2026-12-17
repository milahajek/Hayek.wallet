package io.github.milahajek.hayek

import org.bitcoindevkit.Address
import org.bitcoindevkit.AddressData
import org.bitcoindevkit.Amount
import org.bitcoindevkit.ChainPosition
import org.bitcoindevkit.Descriptor
import org.bitcoindevkit.DescriptorSecretKey
import org.bitcoindevkit.ElectrumClient
import org.bitcoindevkit.ElectrumException
import org.bitcoindevkit.FeeRate
import org.bitcoindevkit.KeychainKind
import org.bitcoindevkit.Mnemonic
import org.bitcoindevkit.Network
import org.bitcoindevkit.NetworkKind
import org.bitcoindevkit.OutPoint
import org.bitcoindevkit.Txid
import org.bitcoindevkit.Persister
import org.bitcoindevkit.Psbt
import org.bitcoindevkit.Script
import org.bitcoindevkit.TxBuilder
import org.bitcoindevkit.UnconfirmedTx
import org.bitcoindevkit.CreateTxException
import org.bitcoindevkit.BumpFeeTxBuilder
import org.bitcoindevkit.Wallet
import java.io.File
import java.security.MessageDigest

/** SKUTEČNÝ Bitcoin (mainnet). */
val NETWORK = Network.BITCOIN
/**
 * Veřejné Electrum servery pro ty, kdo nemají vlastní uzel (seznam převzatý z peněženky Sparrow).
 * Volitelné – peněženka je nikdy nepoužije sama od sebe. Server vidí adresy, zůstatek a IP adresu.
 */
val PUBLIC_SERVERS = listOf(
    "Blockstream" to "ssl://electrum.blockstream.info:50002",
    "Blockstream (port 700)" to "ssl://blockstream.info:700",
    "Luke Childs" to "ssl://bitcoin.lu.ke:50002",
    "Emzy" to "ssl://electrum.emzy.de:50002",
    "Bitaroo" to "ssl://electrum.bitaroo.net:50002",
    "DIY Nodes" to "ssl://electrum.diynodes.com:50022",
    "Seth For Privacy" to "ssl://fulcrum.sethforprivacy.com:50002",
)

fun isPublicServer(url: String) = PUBLIC_SERVERS.any { it.second == normalizeServerUrl(url) }

/** Adresa pro dobrovolné příspěvky na vývoj (zobrazena v Nastavení). */
const val DONATION_ADDRESS = "bc1qwnqafccacrx0cnfuqdr5sr0scjzeacpw8srt8a"

/** Žádný výchozí server – každý uživatel zadá svůj vlastní uzel (nebo si vědomě vybere veřejný). */
const val DEFAULT_SERVER = ""
/** Zásady ochrany soukromí (stejný odkaz je v záznamu na Google Play). Otevírá se v prohlížeči jen na klepnutí. */
const val PRIVACY_URL = "https://github.com/milahajek/Hayek.wallet/blob/main/PRIVACY.md"
const val NO_SERVER = "NO_SERVER"
/** Mempool na vlastním RaspiBlitzu (HTTP 4080, HTTPS 4081). */
const val DEFAULT_EXPLORER = ""
private const val MAINNET_GENESIS = "000000000019d6689c085ae165831e934ff763ae46a2a6c172b3f1b60a8ce26f"

/** Kolik hodů šestistěnnou kostkou je potřeba na 256 bitů (log2(6) ≈ 2,585 bitu na hod). */
const val MIN_ROLLS = 99

data class TxItem(
    val txid: String,
    val deltaSat: Long,
    val feeSat: Long?,
    val confirmed: Boolean,
    val height: Int?,
    val time: Long?,
    /** Poplatek v sat/vB (pokud je známý). */
    val feeRate: Long? = null,
    /** Odeslaná nepotvrzená transakce s RBF, kterou odeslala tahle peněženka – jde urychlit vyšším poplatkem. */
    val canBump: Boolean = false,
    /** Na tuhle nepotvrzenou platbu už navazuje další naše platba (utrácí její drobné). Urychlení by tu pozdější zrušilo. */
    val hasChild: Boolean = false,
    /**
     * Odchozí nepotvrzená transakce s RBF, kterou ale tahle peněženka sama neodeslala (jiný telefon, obnova ze slov –
     * nebo ji podstrčil server). Urychlit ji nejde: podepsali bychom náhradu s výstupy, které nikdo neověřil.
     */
    val bumpForeign: Boolean = false,
    /** Vlastní výstupy transakce (i už utracené) – z jejich značek se pozná, kam transakce patří (KYC / bez KYC). */
    val outs: List<OwnOut> = emptyList(),
    /** Vlastní mince, které transakce utratila (txid:vout). */
    val ins: List<String> = emptyList(),
)

/** Vlastní výstup transakce: stačí k dohledání značky mince, i když je už utracená. */
data class OwnOut(val txid: String, val vout: Int, val address: String, val change: Boolean) {
    val id get() = "$txid:$vout"
    fun asCoin() = CoinItem(txid, vout, 0, address, confirmed = true, height = null, frozen = false, change = change)
}

/** Doporučené poplatky v sat/vB. */
/**
 * Odhad poplatku ze serveru (BTC za 1000 vB) → celé sat/vB, zaokrouhleno nahoru. Nesmysl (NaN, nekonečno, nula,
 * záporné číslo) vrací null. Počítá se v celých satoshi: desetinné číslo 0,00001 není v počítači uložené přesně
 * a přímé zaokrouhlení nahoru z něj dělalo 2 sat/vB místo 1 (u 0,00002 pak 3 místo 2) – zbytečně dražší platby.
 */
fun btcPerKbToSatVb(btcPerKb: Double): Long? = when {
    btcPerKb.isNaN() || btcPerKb.isInfinite() || btcPerKb <= 0 -> null
    btcPerKb >= 1.0 -> 100_000L                                   // strop, ať se dál nepočítá s obřími čísly
    else -> ((Math.round(btcPerKb * 100_000_000) + 999) / 1000).coerceAtLeast(1)
}

data class FeeEstimates(val fast: Long, val normal: Long, val slow: Long) {
    fun rate(choice: FeeChoice) = when (choice) {
        FeeChoice.FAST -> fast
        FeeChoice.NORMAL -> normal
        FeeChoice.SLOW -> slow
        FeeChoice.CUSTOM -> null
    }
}

/** Texty v pořadí cs, en, de, es, pt, it, pl, fr. */
enum class FeeChoice(private val t: List<String>, private val e: List<String>) {
    FAST(listOf("Rychle", "Fast", "Schnell", "Rápida", "Rápida", "Veloce", "Szybko", "Rapide"),
        listOf("~20 min", "~20 min", "~20 Min.", "~20 min", "~20 min", "~20 min", "~20 min", "~20 min")),
    NORMAL(listOf("Normálně", "Normal", "Normal", "Normal", "Normal", "Normale", "Normalnie", "Normal"),
        listOf("~1 hodina", "~1 hour", "~1 Stunde", "~1 hora", "~1 hora", "~1 ora", "~1 godzina", "~1 heure")),
    SLOW(listOf("Levně", "Cheap", "Günstig", "Barata", "Barata", "Economica", "Tanio", "Économique"),
        listOf("~1 den", "~1 day", "~1 Tag", "~1 día", "~1 dia", "~1 giorno", "~1 dzień", "~1 jour")),
    CUSTOM(listOf("Vlastní", "Custom", "Eigene", "Personalizada", "Personalizada", "Personalizzata", "Własna", "Personnalisés"),
        listOf("", "", "", "", "", "", "", ""));

    init { require(t.size == 8 && e.size == 8) }

    val title: String get() = L(t[0], t[1], t[2], t[3], t[4], t[5], t[6], t[7])
    val eta: String get() = L(e[0], e[1], e[2], e[3], e[4], e[5], e[6], e[7])
}

/** Velikost běžné platby (1 vstup, 2 výstupy, SegWit) ve vB – pro orientační odhad poplatku. */
const val TYPICAL_TX_VBYTES = 141

/** Připravené urychlení (RBF): nová transakce nahrazující původní. */
data class PreparedBump(
    val psbt: Psbt, val oldTxid: String, val oldFeeSat: Long, val newFeeSat: Long, val feeRate: Long,
    val recipientSat: Long,
    /** Mince z jiné skupiny (KYC / bez KYC), které bylo nutné přibrat, protože na vyšší poplatek jinak nebylo dost. */
    val mixedInputIds: List<String> = emptyList(),
    /** Cizí výstupy náhrady (adresa → částka), aby je šlo před podpisem zkontrolovat. */
    val recipients: List<Pair<String, Long>> = emptyList(),
    /** Kolik dostával příjemce v původní transakci (u „poslat vše“ se poplatek navíc strhne z jeho částky). */
    val oldRecipientSat: Long = recipientSat,
) {
    /** Poplatek navíc je nezvykle vysoký (víc než 10 % platby nebo víc než 100 000 sat). */
    val highFee: Boolean get() = newFeeSat - oldFeeSat > 100_000 || newFeeSat * 10 > recipientSat || feeRate > 100
}

val COIN_CONTROL_REQUIRED get() = L(
    "Máte zapnuté „Vždy vybírat mince ručně“. Nejdřív v Mincích vyberte, ze kterých mincí chcete platit.",
    "“Always choose coins manually” is on. First choose in Coins which coins to pay from.",
    "„Coins immer manuell wählen“ ist an. Wähle zuerst unter Coins, mit welchen Coins du bezahlen willst.",
    "“Elegir siempre las monedas a mano” está activado. Primero elige en Monedas con qué monedas pagar.",
    "“Sempre escolher as moedas manualmente” está ativado. Primeiro escolha em Moedas com quais moedas pagar.",
    "«Scegli sempre le monete a mano» è attivo. Prima scegli in Monete da quali monete pagare.",
    "„Zawsze wybieraj monety ręcznie” jest włączone. Najpierw wybierz w Monetach, z których monet zapłacić.",
    "« Toujours choisir les pièces à la main » est activé. Choisissez d'abord dans Pièces avec quelles pièces payer.")

/** Co o potvrzení platby víme: jen tvrzení serveru, vlastní ověření bloku, nebo odmítnutý blok. */
enum class ConfirmState { PENDING, CHECKING, CONFIRMED, SERVER_ONLY, REJECTED }

/**
 * [proof]: true = blok ověřila peněženka, false = blok neodpovídá řetězu, null = výsledek není.
 * Stejný výsledek se používá v řádku historie, v detailu i na obrazovce Mince, u příchozích i odchozích plateb.
 */
fun confirmStateOf(confirmed: Boolean, proof: Boolean?, proofDone: Boolean): ConfirmState = when {
    !confirmed -> ConfirmState.PENDING
    proof == false -> ConfirmState.REJECTED
    proof == true -> ConfirmState.CONFIRMED
    // Kontrola ještě běží (zlý server ji umí zdržovat): do té doby se netvrdí prosté „Potvrzeno“ (kontrola 18, N-3).
    !proofDone -> ConfirmState.CHECKING
    else -> ConfirmState.SERVER_ONLY
}

val BUMP_NEEDS_COINS get() = L(
    "Na vyšší poplatek nestačí drobné z této platby a máte zapnuté „Vždy vybírat mince ručně“, takže peněženka žádnou další minci nepřibere. Zvolte nižší poplatek, nebo volbu v Nastavení vypněte.",
    "The change from this payment isn't enough for the higher fee, and “Always choose coins manually” is on, so the wallet won't add any other coin. Choose a lower fee, or turn the option off in Settings.",
    "Das Wechselgeld dieser Zahlung reicht nicht für die höhere Gebühr, und „Coins immer manuell wählen“ ist an, die Wallet nimmt also keinen weiteren Coin hinzu. Wähle eine niedrigere Gebühr oder schalte die Option in den Einstellungen aus.",
    "El cambio de este pago no basta para la comisión más alta y “Elegir siempre las monedas a mano” está activado, así que la billetera no añadirá ninguna otra moneda. Elige una comisión más baja o desactiva la opción en Ajustes.",
    "O troco deste pagamento não basta para a taxa mais alta e “Sempre escolher as moedas manualmente” está ativado, então a carteira não vai adicionar nenhuma outra moeda. Escolha uma taxa menor ou desative a opção em Configurações.",
    "Il resto di questo pagamento non basta per la commissione più alta e «Scegli sempre le monete a mano» è attivo, quindi il portafoglio non aggiungerà altre monete. Scegli una commissione più bassa oppure disattiva l'opzione nelle Impostazioni.",
    "Reszta z tej płatności nie wystarcza na wyższą opłatę, a „Zawsze wybieraj monety ręcznie” jest włączone, więc portfel nie doda innej monety. Wybierz niższą opłatę albo wyłącz tę opcję w Ustawieniach.",
    "La monnaie rendue de ce paiement ne suffit pas pour les frais plus élevés, et « Toujours choisir les pièces à la main » est activé, donc le portefeuille n'ajoutera aucune autre pièce. Choisissez des frais plus bas, ou désactivez l'option dans les Réglages.")

val BUMP_UNVERIFIED_ONLY get() = L(
    "Na vyšší poplatek nestačí drobné z této platby a zbylé mince mají neověřené potvrzení, takže je peněženka nepřibere. Zvolte nižší poplatek, nebo počkejte a obnovte (stáhnout dolů).",
    "The change from this payment isn't enough for the higher fee, and the remaining coins have an unverified confirmation, so the wallet won't add them. Choose a lower fee, or wait and refresh (pull down).",
    "Das Wechselgeld dieser Zahlung reicht nicht für die höhere Gebühr, und die übrigen Coins haben eine ungeprüfte Bestätigung, die Wallet nimmt sie also nicht hinzu. Wähle eine niedrigere Gebühr oder warte und aktualisiere (nach unten ziehen).",
    "El cambio de este pago no basta para la comisión más alta y las monedas restantes tienen una confirmación sin verificar, así que la billetera no las añadirá. Elige una comisión más baja, o espera y actualiza (desliza hacia abajo).",
    "O troco deste pagamento não basta para a taxa mais alta e as moedas restantes têm confirmação não verificada, então a carteira não vai adicioná-las. Escolha uma taxa menor, ou aguarde e atualize (deslize para baixo).",
    "Il resto di questo pagamento non basta per la commissione più alta e le monete rimanenti hanno una conferma non verificata, quindi il portafoglio non le aggiungerà. Scegli una commissione più bassa oppure attendi e aggiorna (trascina in basso).",
    "Reszta z tej płatności nie wystarcza na wyższą opłatę, a pozostałe monety mają niezweryfikowane potwierdzenie, więc portfel ich nie doda. Wybierz niższą opłatę albo poczekaj i odśwież (przeciągnij w dół).",
    "La monnaie rendue de ce paiement ne suffit pas pour les frais plus élevés, et les pièces restantes ont une confirmation non vérifiée, donc le portefeuille ne les ajoutera pas. Choisissez des frais plus bas, ou attendez et actualisez (tirer vers le bas).")

val UNVERIFIED_WAIT get() = L(
    "U části mincí ještě není ověřené potvrzení proti řetězu bitcoinových bloků (ověření běží, nebo se nepodařilo). Takové mince peněženka sama neutratí. Chvíli počkejte a obnovte (stáhnout dolů), nebo je vyberte ručně v Mincích.",
    "For some coins the confirmation hasn't been verified against the Bitcoin block chain yet (verification is running, or failed). The wallet won't spend such coins on its own. Wait a moment and refresh (pull down), or select them manually in Coins.",
    "Bei einigen Coins wurde die Bestätigung noch nicht gegen die Bitcoin-Blockkette geprüft (die Prüfung läuft oder ist fehlgeschlagen). Solche Coins gibt die Wallet nicht von selbst aus. Warte kurz und aktualisiere (nach unten ziehen) oder wähle sie manuell unter Coins.",
    "La confirmación de algunas monedas aún no se ha verificado con la cadena de bloques de Bitcoin (la verificación está en curso o ha fallado). La billetera no gastará esas monedas por su cuenta. Espera un momento y actualiza (desliza hacia abajo), o selecciónalas a mano en Monedas.",
    "A confirmação de algumas moedas ainda não foi verificada com a cadeia de blocos do Bitcoin (a verificação está em andamento ou falhou). A carteira não gasta essas moedas por conta própria. Aguarde um momento e atualize (deslize para baixo), ou selecione-as manualmente em Moedas.",
    "Per alcune monete la conferma non è ancora stata verificata rispetto alla catena di blocchi Bitcoin (la verifica è in corso o non è riuscita). Il portafoglio non spenderà da sé tali monete. Attendi un attimo e aggiorna (trascina in basso), oppure selezionale a mano in Monete.",
    "Dla niektórych monet potwierdzenie nie zostało jeszcze zweryfikowane względem łańcucha bloków Bitcoina (weryfikacja trwa albo się nie powiodła). Portfel sam takich monet nie wyda. Poczekaj chwilę i odśwież (przeciągnij w dół) albo zaznacz je ręcznie w Monetach.",
    "Pour certaines pièces, la confirmation n'a pas encore été vérifiée par rapport à la chaîne de blocs Bitcoin (vérification en cours ou échouée). Le portefeuille ne dépensera pas de lui-même de telles pièces. Attendez un instant et actualisez (tirer vers le bas), ou sélectionnez-les à la main dans Pièces.")

val CHILD_BUMP get() = L(
    "Na tuto platbu navazuje vaše pozdější platba (platila se z jejích drobných). Urychlením by ta pozdější zanikla. Urychlete tu poslední – těžaři pak vezmou obě najednou.",
    "A later payment of yours builds on this one (it was paid from its change). Speeding this one up would cancel the later one. Speed up the last one instead – miners will then take both together.",
    "Eine spätere Zahlung von dir baut auf dieser auf (sie wurde aus ihrem Wechselgeld bezahlt). Diese zu beschleunigen würde die spätere aufheben. Beschleunige stattdessen die letzte – die Miner nehmen dann beide zusammen.",
    "Un pago tuyo posterior se apoya en este (se pagó con su cambio). Acelerar este cancelaría el posterior. Acelera mejor el último: los mineros incluirán entonces los dos juntos.",
    "Um pagamento seu posterior depende deste (foi pago com o troco dele). Acelerar este cancelaria o posterior. Acelere o último: os mineradores vão incluir os dois juntos.",
    "Un tuo pagamento successivo si basa su questo (è stato pagato dal suo resto). Accelerare questo annullerebbe quello successivo. Accelera invece l'ultimo – i miner prenderanno poi entrambi insieme.",
    "Twoja późniejsza płatność opiera się na tej (została opłacona z jej reszty). Przyspieszenie tej anulowałoby późniejszą. Przyspiesz zamiast tego ostatnią – górnicy wezmą wtedy obie razem.",
    "Un de vos paiements ultérieurs s'appuie sur celui-ci (il a été payé avec sa monnaie rendue). Accélérer celui-ci annulerait l'ultérieur. Accélérez plutôt le dernier – les mineurs prendront alors les deux ensemble.")

val UNCONFIRMED_WAIT get() = L(
    "Část zůstatku je zatím nepotvrzená příchozí platba. Tu peněženka sama neutratí – odesílatel ji ještě může zrušit. Počkejte na potvrzení, nebo ji vyberte ručně v Mincích.",
    "Part of the balance is a still unconfirmed incoming payment. The wallet won't spend it automatically – the sender can still cancel it. Wait for confirmation, or pick it manually in Coins.",
    "Ein Teil des Guthabens ist eine noch unbestätigte eingehende Zahlung. Die Wallet gibt sie nicht automatisch aus – der Absender kann sie noch zurückziehen. Warte auf die Bestätigung oder wähle sie manuell unter Coins.",
    "Parte del saldo es un pago entrante aún sin confirmar. La billetera no lo gastará automáticamente: el remitente todavía puede cancelarlo. Espera a la confirmación o elígelo a mano en Monedas.",
    "Parte do saldo é um pagamento recebido ainda não confirmado. A carteira não o gasta automaticamente: o remetente ainda pode cancelá-lo. Aguarde a confirmação ou escolha-o manualmente em Moedas.",
    "Parte del saldo è un pagamento in arrivo ancora non confermato. Il portafoglio non lo spenderà automaticamente – il mittente può ancora annullarlo. Attendi la conferma oppure sceglilo a mano in Monete.",
    "Część salda to jeszcze niepotwierdzona płatność przychodząca. Portfel nie wyda jej automatycznie – nadawca może ją jeszcze anulować. Poczekaj na potwierdzenie albo wybierz ją ręcznie w Monetach.",
    "Une partie du solde est un paiement entrant encore non confirmé. Le portefeuille ne le dépensera pas automatiquement – l'expéditeur peut encore l'annuler. Attendez la confirmation, ou choisissez-le à la main dans Pièces.")

/**
 * Adresa segwit verze 2–16 (bc1z…, bc1r…, BC1S… apod.) nebo verze 1 s programem jiné délky než 32 bajtů. Pro ně zatím
 * síť nemá žádná pravidla (taproot platí jen pro verzi 1 s 32 bajty): výstup na ně by mohl utratit kdokoli (hlavně
 * těžař), dokud je nezavede budoucí soft fork. BIP350 je sice uvádí jako platné adresy, ale peněženka na ně platit
 * nebude. Verze 0 (bc1q) a taproot (verze 1, 32 bajtů, bc1p…) zůstávají.
 */
val UNSUPPORTED_ADDRESS get() = L("Nepodporovaný typ adresy", "Unsupported address type", "Nicht unterstützter Adresstyp", "Tipo de dirección no admitido", "Tipo de endereço não suportado", "Tipo di indirizzo non supportato", "Nieobsługiwany typ adresu", "Type d'adresse non pris en charge")

val FOREIGN_BUMP get() = L(
    "Tuto platbu neodeslal tento telefon (nebo peněženka), proto ji z bezpečnostních důvodů nelze urychlit.",
    "This payment wasn't sent from this phone (wallet), so for security reasons it can't be sped up.",
    "Diese Zahlung wurde nicht von diesem Telefon (dieser Wallet) gesendet und kann daher aus Sicherheitsgründen nicht beschleunigt werden.",
    "Este pago no se envió desde este teléfono (billetera), así que por seguridad no se puede acelerar.",
    "Este pagamento não foi enviado deste telefone (carteira), então, por segurança, não pode ser acelerado.",
    "Questo pagamento non è stato inviato da questo telefono (portafoglio), quindi per motivi di sicurezza non si può accelerare.",
    "Ta płatność nie została wysłana z tego telefonu (portfela), więc ze względów bezpieczeństwa nie można jej przyspieszyć.",
    "Ce paiement n'a pas été envoyé depuis ce téléphone (portefeuille), il ne peut donc pas être accéléré pour des raisons de sécurité.")

/** Nejvíc nepoužitých adres za sebou. Víc by peněženka po obnově ze slov nenašla (hledá s mezerou 20). */
const val ADDRESS_GAP = 20

data class WalletState(
    val confirmedSat: Long,
    val pendingSat: Long,
    val totalSat: Long,
    val address: String,
    val txs: List<TxItem>,
)

data class PreparedTx(
    val psbt: Psbt, val amountSat: Long, val feeSat: Long, val to: String, val feeRate: Long, val inputs: Int,
    /** Použité mince (txid:vout) – pro značky KYC / bez KYC. */
    val inputIds: List<String> = emptyList(),
    /** Kolik použitých mincí je nepotvrzených a nepochází z vlastní platby (ručně vybrané). */
    val untrustedInputs: Int = 0,
    /** Výdavek zpět do vlastní peněženky (součet vlastních výstupů kromě příjemce); Coldcard ho ukazuje jako „Change back“. */
    val changeSat: Long = 0,
    /** Platba na adresu téže peněženky – Coldcard pak ukáže všechno jako výdavek zpět. */
    val toSelf: Boolean = false,
) {
    /** Poplatek je nezvykle vysoký (může ho nadiktovat i server odhadem) – uživatel ho musí výslovně odkliknout. */
    val highFee: Boolean get() = feeSat > amountSat / 10 || feeSat > 100_000 || feeRate > 100
}

data class CoinItem(
    val txid: String,
    val vout: Int,
    val valueSat: Long,
    val address: String,
    val confirmed: Boolean,
    val height: Int?,
    val frozen: Boolean,
    /** Drobné (vrácené zpět do peněženky z vlastní platby). */
    val change: Boolean = false,
) {
    val id get() = "$txid:$vout"
}

/**
 * Sledovací (watch-only) peněženka: z veřejného klíče zpub/ypub/xpub nebo z deskriptoru.
 * Vrací dvojici deskriptorů (přijímací, change). Soukromé klíče odmítá.
 */
/**
 * Kontrola výstupů platby před podpisem (nezávislá na tom, jak transakci složil BDK).
 * Smí v ní být PŘESNĚ jeden výstup na adresu příjemce a nejvýš jeden další výstup – výdavek,
 * který peněženka pozná jako svůj. Jakýkoli jiný výstup (cizí adresa vydávaná za výdavek,
 * druhý příjemce, chybějící příjemce) platbu zastaví.
 */
object OutputCheck {
    class Out(val script: ByteArray, val sat: Long)

    /** Vrací null, když je vše v pořádku, jinak důvod (pro testy); [require] z něj dělá výjimku. */
    fun problem(outs: List<Out>, target: ByteArray, isMine: (ByteArray) -> Boolean, expectedAmount: Long? = null): String? {
        val toTarget = outs.filter { it.script.contentEquals(target) }
        val others = outs.filter { !it.script.contentEquals(target) }
        return when {
            toTarget.size != 1 -> "target outputs: ${toTarget.size}"
            others.size > 1 -> "extra outputs: ${others.size}"
            others.any { !isMine(it.script) } -> "foreign output"
            outs.any { it.sat <= 0 } -> "zero output"
            expectedAmount != null && toTarget[0].sat != expectedAmount -> "amount ${toTarget[0].sat} != $expectedAmount"
            else -> null
        }
    }

    fun require(outs: List<Out>, target: ByteArray, isMine: (ByteArray) -> Boolean, expectedAmount: Long? = null) {
        val why = problem(outs, target, isMine, expectedAmount) ?: return
        // Výdavek šel na tutéž adresu jako platba (příjemce = vlastní adresa výdavku): srozumitelná hláška.
        if (outs.count { it.script.contentEquals(target) } > 1 && isMine(target)) throw IllegalStateException(
            L(
                "Tato adresa patří k výdavkům této peněženky – plaťte na novou přijímací adresu. Nepodepsáno.",
                "This address is one of this wallet's change addresses – pay to a fresh receive address. Not signed.",
                "Diese Adresse ist eine Wechselgeldadresse dieser Wallet – zahle an eine neue Empfangsadresse. Nicht signiert.",
                "Esta dirección es una dirección de cambio de esta billetera: paga a una nueva dirección de recepción. No se ha firmado.",
                "Este endereço é um endereço de troco desta carteira: pague para um novo endereço de recebimento. Não foi assinada.",
                "Questo indirizzo è un indirizzo di resto di questo portafoglio – paga a un nuovo indirizzo di ricezione. Non firmata.",
                "Ten adres jest adresem reszty tego portfela – zapłać na nowy adres odbiorczy. Nie podpisano.",
                "Cette adresse est une adresse de monnaie de ce portefeuille – payez vers une nouvelle adresse de réception. Non signée."
            ) + " ($why)"
        )
        throw IllegalStateException(
            L(
                "Transakce obsahuje neočekávaný výstup – nepodepsáno. ($why)",
                "The transaction contains an unexpected output – not signed. ($why)",
                "Die Transaktion enthält eine unerwartete Ausgabe – nicht signiert. ($why)",
                "La transacción contiene una salida inesperada: no se ha firmado. ($why)",
                "A transação contém uma saída inesperada: não foi assinada. ($why)",
                "La transazione contiene un output inatteso – non firmata. ($why)",
                "Transakcja zawiera nieoczekiwane wyjście – nie podpisano. ($why)",
                "La transaction contient une sortie inattendue – non signée. ($why)"
            )
        )
    }
}

object WatchOnly {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)

    private fun b58decode(s: String): ByteArray {
        var n = java.math.BigInteger.ZERO
        for (c in s) {
            val i = ALPHABET.indexOf(c)
            require(i >= 0) { L("Neplatný znak v klíči", "Invalid character in the key", "Ungültiges Zeichen im Schlüssel", "Carácter no válido en la clave", "Caractere inválido na chave", "Carattere non valido nella chiave", "Nieprawidłowy znak w kluczu", "Caractère invalide dans la clé") }
            n = n.multiply(java.math.BigInteger.valueOf(58)).add(java.math.BigInteger.valueOf(i.toLong()))
        }
        val raw = n.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        val zeros = s.takeWhile { it == '1' }.length
        val full = ByteArray(zeros) + raw
        val data = full.copyOfRange(0, full.size - 4)
        val check = sha256(sha256(data)).copyOfRange(0, 4)
        require(check.contentEquals(full.copyOfRange(full.size - 4, full.size))) {
            L(
                "Klíč má chybný kontrolní součet – je opsaný správně?",
                "The key has a wrong checksum – is it copied correctly?",
                "Der Schlüssel hat eine falsche Prüfsumme – ist er richtig kopiert?",
                "La clave tiene una suma de comprobación incorrecta. ¿Está bien copiada?",
                "A chave tem uma soma de verificação incorreta. Ela foi copiada corretamente?",
                "La chiave ha una checksum errata – è copiata correttamente?",
                "Klucz ma złą sumę kontrolną – czy jest poprawnie skopiowany?",
                "La clé a une somme de contrôle incorrecte – est-elle bien copiée ?"
            )
        }
        return data
    }

    private fun b58encode(data: ByteArray): String {
        val full = data + sha256(sha256(data)).copyOfRange(0, 4)
        var n = java.math.BigInteger(1, full)
        val sb = StringBuilder()
        val b58 = java.math.BigInteger.valueOf(58)
        while (n > java.math.BigInteger.ZERO) {
            val qr = n.divideAndRemainder(b58)
            sb.append(ALPHABET[qr[1].toInt()]); n = qr[0]
        }
        repeat(full.takeWhile { it == 0.toByte() }.size) { sb.append('1') }
        return sb.reverse().toString()
    }

    /** zpub/ypub → xpub (jen přepis hlavičky, klíč se nemění). */
    fun toXpub(key: String): String {
        val d = b58decode(key)
        require(d.size == 78) { L("Neplatný rozšířený veřejný klíč", "Invalid extended public key", "Ungültiger erweiterter öffentlicher Schlüssel", "Clave pública extendida no válida", "Chave pública estendida inválida", "Chiave pubblica estesa non valida", "Nieprawidłowy rozszerzony klucz publiczny", "Clé publique étendue invalide") }
        val xpubVersion = byteArrayOf(0x04, 0x88.toByte(), 0xB2.toByte(), 0x1E)
        return b58encode(xpubVersion + d.copyOfRange(4, 78))
    }

    /** Deskriptor nesmí obsahovat žádný soukromý klíč (ani WIF uvnitř multisigu). */
    fun requirePublic(d: Descriptor) {
        require(d.toStringWithSecret() == d.toString()) {
            L(
                "Deskriptor obsahuje SOUKROMÝ klíč. Pro sledování použijte jen veřejné klíče.",
                "The descriptor contains a PRIVATE key. For watching use only public keys.",
                "Der Deskriptor enthält einen PRIVATEN Schlüssel. Verwende zum Beobachten nur öffentliche Schlüssel.",
                "El descriptor contiene una clave PRIVADA. Para solo lectura usa únicamente claves públicas.",
                "O descritor contém uma chave PRIVADA. Para somente leitura use apenas chaves públicas.",
                "Il descrittore contiene una chiave PRIVATA. Per la sola lettura usa solo chiavi pubbliche.",
                "Deskryptor zawiera klucz PRYWATNY. Do podglądu używaj tylko kluczy publicznych.",
                "Le descripteur contient une clé PRIVÉE. Pour la lecture seule, utilisez uniquement des clés publiques."
            )
        }
    }

    /**
     * Jen jeden klíč: wpkh(...), sh(wpkh(...)) nebo tr(klíč) bez skriptového stromu.
     * Multisig, legacy pkh a skripty peněženka nepodepisuje ani neodesílá (kontrola SIGHASH
     * u odeslání počítá s jedním podpisem). Při přidání je odmítneme; už uložené se dál otevřou
     * (ať jde vidět zůstatek a peněženku odebrat) a zastaví se až příprava platby.
     */
    fun isSingleKey(descriptor: String): Boolean {
        val d = descriptor.trim().substringBefore("#")
        return Regex("^(wpkh\\(|sh\\(wpkh\\(|tr\\()").containsMatchIn(d) &&
            !d.contains("multi") && !(d.startsWith("tr(") && d.contains(","))
    }

    val SINGLE_KEY_ONLY: String get() =
        L(
            "Podporujeme jen peněženky s jedním klíčem: wpkh(...), sh(wpkh(...)) nebo tr(...). Multisig zatím ne.",
            "Only single-key wallets are supported: wpkh(...), sh(wpkh(...)) or tr(...). No multisig yet.",
            "Unterstützt werden nur Wallets mit einem Schlüssel: wpkh(...), sh(wpkh(...)) oder tr(...). Noch kein Multisig.",
            "Solo se admiten billeteras de una clave: wpkh(...), sh(wpkh(...)) o tr(...). Aún sin multisig.",
            "Só são suportadas carteiras de uma chave: wpkh(...), sh(wpkh(...)) ou tr(...). Ainda sem multisig.",
            "Sono supportati solo portafogli a chiave singola: wpkh(...), sh(wpkh(...)) o tr(...). Niente multisig per ora.",
            "Obsługiwane są tylko portfele z jednym kluczem: wpkh(...), sh(wpkh(...)) lub tr(...). Na razie bez multisig.",
            "Seuls les portefeuilles à clé unique sont pris en charge\u00A0: wpkh(...), sh(wpkh(...)) ou tr(...). Pas encore de multisig."
        )

    fun requireSingleKey(descriptor: String) = require(isSingleKey(descriptor)) { SINGLE_KEY_ONLY }

    /** Ověří vstup ještě před uložením (aby se soukromý klíč nikdy neuložil). */
    fun validate(input: String) {
        val (e, i) = descriptors(input)
        requireSingleKey(e)
        requirePublic(Descriptor(e, NetworkKind.MAIN))
        requirePublic(Descriptor(i, NetworkKind.MAIN))
    }

    fun descriptors(input: String): Pair<String, String> {
        val t = input.trim().replace(Regex("\\s+"), "")
        require(!t.contains("prv")) {
            L(
                "Toto je SOUKROMÝ klíč. Pro sledování použijte veřejný klíč (zpub/xpub).",
                "This is a PRIVATE key. For watching use a public key (zpub/xpub).",
                "Das ist ein PRIVATER Schlüssel. Verwende zum Beobachten einen öffentlichen Schlüssel (zpub/xpub).",
                "Esta es una clave PRIVADA. Para solo lectura usa una clave pública (zpub/xpub).",
                "Esta é uma chave PRIVADA. Para somente leitura use uma chave pública (zpub/xpub).",
                "Questa è una chiave PRIVATA. Per la sola lettura usa una chiave pubblica (zpub/xpub).",
                "To jest klucz PRYWATNY. Do podglądu użyj klucza publicznego (zpub/xpub).",
                "C'est une clé PRIVÉE. Pour la lecture seule, utilisez une clé publique (zpub/xpub)."
            )
        }
        require(!Regex("(^|[^a-z])[tuv]pub").containsMatchIn(t)) {
            L(
                "Toto je klíč pro testnet, peněženka je pro mainnet.",
                "This is a testnet key, the wallet is for mainnet.",
                "Das ist ein Testnet-Schlüssel, die Wallet ist für Mainnet.",
                "Esta es una clave de testnet; la billetera es para mainnet.",
                "Esta é uma chave de testnet; a carteira é para mainnet.",
                "Questa è una chiave testnet, il portafoglio è per mainnet.",
                "To klucz testnet, a portfel jest dla mainnet.",
                "C'est une clé testnet, le portefeuille est pour le mainnet."
            )
        }
        return when {
            t.startsWith("zpub") || t.startsWith("xpub") -> {
                val x = toXpub(t); "wpkh($x/0/*)" to "wpkh($x/1/*)"
            }
            t.startsWith("ypub") -> {
                val x = toXpub(t); "sh(wpkh($x/0/*))" to "sh(wpkh($x/1/*))"
            }
            t.contains("(") -> {
                // Kontrolní součet za # se neověřuje: počítá se z přesného textu
                // a různé programy zapisují cestu různě (84h / 84'), takže by se odmítaly i správné deskriptory.
                // Samotný klíč má vlastní kontrolní součet;
                // typ skriptu a cestu si uživatel ověří porovnáním první adresy s Coldcardem.
                val d = t.substringBefore("#")
                when {
                    d.contains("<0;1>") -> d.replace("<0;1>", "0") to d.replace("<0;1>", "1")
                    d.contains("/0/*") -> d to d.replace("/0/*", "/1/*")
                    else -> throw IllegalArgumentException(
                        L("Deskriptor musí obsahovat /0/* nebo <0;1>", "The descriptor must contain /0/* or <0;1>", "Der Deskriptor muss /0/* oder <0;1> enthalten", "El descriptor debe contener /0/* o <0;1>", "O descritor deve conter /0/* ou <0;1>", "Il descrittore deve contenere /0/* o <0;1>", "Deskryptor musi zawierać /0/* lub <0;1>", "Le descripteur doit contenir /0/* ou <0;1>")
                    )
                }
            }
            else -> throw IllegalArgumentException(
                L(
                    "Vložte zpub, ypub, xpub nebo deskriptor (wpkh(...), tr(...))",
                    "Paste a zpub, ypub, xpub or a descriptor (wpkh(...), tr(...))",
                    "Füge einen zpub, ypub, xpub oder einen Deskriptor ein (wpkh(...), tr(...))",
                    "Pega un zpub, ypub, xpub o un descriptor (wpkh(...), tr(...))",
                    "Cole um zpub, ypub, xpub ou um descritor (wpkh(...), tr(...))",
                    "Incolla uno zpub, ypub, xpub o un descrittore (wpkh(...), tr(...))",
                    "Wklej zpub, ypub, xpub lub deskryptor (wpkh(...), tr(...))",
                    "Collez un zpub, ypub, xpub ou un descripteur (wpkh(...), tr(...))"
                )
            )
        }
    }
}

object Seed {
    /**
     * 24 slov z hodů kostkou. Stejná metoda jako Coldcard / SeedSigner:
     * entropie = SHA-256 z textu hodů (znaky '1'–'6'), z ní BIP39 24 slov.
     * Dá se tedy nezávisle ověřit na jiném zařízení.
     */
    fun fromDice(rolls: String): String {
        require(rolls.all { it in '1'..'6' }) {
            L("Hody smí obsahovat jen čísla 1–6", "Rolls may only contain the numbers 1–6", "Würfe dürfen nur die Zahlen 1–6 enthalten", "Las tiradas solo pueden contener los números 1–6", "As jogadas só podem conter os números 1–6", "I lanci possono contenere solo i numeri 1–6", "Rzuty mogą zawierać tylko liczby 1–6", "Les lancers ne peuvent contenir que les nombres 1–6")
        }
        require(rolls.length >= MIN_ROLLS) {
            L("Potřeba alespoň $MIN_ROLLS hodů", "At least $MIN_ROLLS rolls are needed", "Es sind mindestens $MIN_ROLLS Würfe nötig", "Se necesitan al menos $MIN_ROLLS tiradas", "São necessárias pelo menos $MIN_ROLLS jogadas", "Servono almeno $MIN_ROLLS lanci", "Potrzeba co najmniej $MIN_ROLLS rzutów", "Au moins $MIN_ROLLS lancers sont nécessaires")
        }
        return wordsFromRolls(rolls)
    }

    /** Samotný převod hodů na slova, bez kontroly počtu – hlídají ho testy proti známým vektorům (SeedVectorsTest). */
    internal fun wordsFromRolls(rolls: String): String {
        val entropy = MessageDigest.getInstance("SHA-256").digest(rolls.toByteArray(Charsets.US_ASCII))
        return Mnemonic.fromEntropy(entropy).toString()
    }

    fun normalize(words: String): String {
        val clean = words.trim().lowercase().split(Regex("\\s+")).joinToString(" ")
        Mnemonic.fromString(clean)
        return clean
    }
}

/**
 * Připojení k vlastnímu Electrum serveru (Fulcrum / ElectRS).
 * U ssl:// se certifikát uzlu kontroluje proti uloženému otisku (viz CertPinning.kt).
 */
fun connect(url: String, pins: PinStore): ElectrumClient {
    if (url.isBlank()) throw IllegalStateException(NO_SERVER)
    val addr = ServerAddr.parse(url)
    val public = isPublicServer(url)
    // Vlastní uzel (certifikát podepsaný sám sebou): ověříme ho proti uloženému otisku.
        // Veřejný server: certifikát ověří certifikační autorita
        // (připínání by se rozbíjelo při každé obnově).
    val client = if (addr.ssl && !public) {
        // 1) ověř / připni certifikát (při neshodě srozumitelná výjimka pro uživatele),
        // 2) BDK pusť jen přes relay, který certifikát kontroluje u KAŽDÉHO spojení.
        verifyServerCert(addr.host, addr.port, pins)
        val relay = PinnedRelay.forServer(addr.host, addr.port, pins)
        try {
            ElectrumClient("tcp://127.0.0.1:${relay.localPort}", null, 20.toUByte(), 2.toUByte(), false)
        } catch (e: Exception) {
            relay.lastMismatch?.let { throw it }
            throw e
        }
    } else {
        ElectrumClient(normalizeServerUrl(url), null, 20.toUByte(), 2.toUByte(), public)
    }
    val genesis = client.serverFeatures().genesisHash.toString()
    check(genesis == MAINNET_GENESIS) {
        L(
            "Server není Bitcoin mainnet – odmítám se připojit.",
            "The server is not Bitcoin mainnet – refusing to connect.",
            "Der Server ist nicht Bitcoin Mainnet – Verbindung verweigert.",
            "El servidor no es de Bitcoin mainnet: se rechaza la conexión.",
            "O servidor não é da Bitcoin mainnet: conexão recusada.",
            "Il server non è Bitcoin mainnet – connessione rifiutata.",
            "Serwer nie jest Bitcoin mainnet – odmowa połączenia.",
            "Le serveur n'est pas Bitcoin mainnet – connexion refusée."
        )
    }
    return client
}

/** Ověří spojení a vrátí popis pro uživatele. */
fun testServer(url: String, pins: PinStore): String {
    val c = connect(url, pins)
    val tip = c.blockHeadersSubscribe().height
    val ver = untrusted(c.serverFeatures().serverVersion, 60)   // text od serveru: bez odkazů a nových řádků
    val addr = ServerAddr.parse(url)
    val sec = when {
        isPublicServer(url) -> L(
            "Šifrováno, certifikát ověřen certifikační autoritou.\n⚠ Veřejný server vidí vaše adresy, zůstatek a IP adresu.",
            "Encrypted, certificate verified by a certificate authority.\n⚠ A public server sees your addresses, balance and IP address.",
            "Verschlüsselt, Zertifikat von einer Zertifizierungsstelle geprüft.\n⚠ Ein öffentlicher Server sieht deine Adressen, dein Guthaben und deine IP-Adresse.",
            "Cifrado, certificado verificado por una autoridad de certificación.\n⚠ Un servidor público ve tus direcciones, tu saldo y tu dirección IP.",
            "Criptografado, certificado verificado por uma autoridade certificadora.\n⚠ Um servidor público vê os seus endereços, o saldo e o seu endereço IP.",
            "Cifrato, certificato verificato da un'autorità di certificazione.\n⚠ Un server pubblico vede i tuoi indirizzi, il saldo e l'indirizzo IP.",
            "Szyfrowane, certyfikat zweryfikowany przez urząd certyfikacji.\n⚠ Serwer publiczny widzi twoje adresy, saldo i adres IP.",
            "Chiffré, certificat vérifié par une autorité de certification.\n⚠ Un serveur public voit vos adresses, votre solde et votre adresse IP."
        )
        addr.ssl -> L(
            "Šifrováno, certifikát ověřen:\n${pins.get(addr.hostPort)?.take(23)}…",
            "Encrypted, certificate verified:\n${pins.get(addr.hostPort)?.take(23)}…",
            "Verschlüsselt, Zertifikat geprüft:\n${pins.get(addr.hostPort)?.take(23)}…",
            "Cifrado, certificado verificado:\n${pins.get(addr.hostPort)?.take(23)}…",
            "Criptografado, certificado verificado:\n${pins.get(addr.hostPort)?.take(23)}…",
            "Cifrato, certificato verificato:\n${pins.get(addr.hostPort)?.take(23)}…",
            "Szyfrowane, certyfikat zweryfikowany:\n${pins.get(addr.hostPort)?.take(23)}…",
            "Chiffré, certificat vérifié :\n${pins.get(addr.hostPort)?.take(23)}…"
        )
        else -> L(
            "⚠ Nešifrované spojení (tcp). Doporučujeme ssl://.",
            "⚠ Unencrypted connection (tcp). We recommend ssl://.",
            "⚠ Unverschlüsselte Verbindung (tcp). Wir empfehlen ssl://.",
            "⚠ Conexión sin cifrar (tcp). Recomendamos ssl://.",
            "⚠ Conexão sem criptografia (tcp). Recomendamos ssl://.",
            "⚠ Connessione non cifrata (tcp). Consigliamo ssl://.",
            "⚠ Połączenie nieszyfrowane (tcp). Zalecamy ssl://.",
            "⚠ Connexion non chiffrée (tcp). Nous recommandons ssl://."
        )
    }
    return L("Spojeno ✔\n$ver\nPoslední blok: $tip\n\n$sec", "Connected ✔\n$ver\nLatest block: $tip\n\n$sec", "Verbunden ✔\n$ver\nLetzter Block: $tip\n\n$sec", "Conectado ✔\n$ver\nÚltimo bloque: $tip\n\n$sec", "Conectado ✔\n$ver\nÚltimo bloco: $tip\n\n$sec", "Connesso ✔\n$ver\nUltimo blocco: $tip\n\n$sec", "Połączono ✔\n$ver\nOstatni blok: $tip\n\n$sec", "Connecté ✔\n$ver\nDernier bloc : $tip\n\n$sec")
}

/**
 * Veškerá práce s BDK. Nevolat z hlavního vlákna (síť i disk).
 */
class WalletCore(private val dbFile: File, val secret: String, var serverUrl: String, private val pins: PinStore) {

    companion object {
        const val WATCH_PREFIX = "watch:"
        /**
         * Kapesní peněženka otevřená jen z veřejných klíčů („hot:<vnější deskriptor>\n<vnitřní deskriptor>“).
         * Slova v paměti nejsou; k podpisu se předají jednorázově (viz [signAndBroadcast]).
         */
        const val HOT_PREFIX = "hot:"

        /** Všechny soubory jedné peněženky (databáze BDK + seznam vlastních odeslaných transakcí) – pro mazání. */
        fun files(db: File) =
            listOf(db, File(db.path + "-wal"), File(db.path + "-shm"), sentFile(db), unsureFile(db))
        private fun sentFile(db: File) = File(db.path + ".sent")
        private fun unsureFile(db: File) = File(db.path + ".unsure")
        private val OUTPOINT = Regex("[0-9a-f]{64}:\\d{1,10}")
    }

    /**
     * TXID transakcí, které tahle peněženka sama podepsala a odeslala. Urychlit (RBF) jde jen ty: o všem ostatním
     * ví peněženka jen od serveru, a ten by mohl podstrčit vymyšlenou „vaši“ platbu na cizí adresu.
     * Soubor se při poškození databáze nemaže – nejsou v něm data ze serveru.
     */
    private val sentFile = sentFile(dbFile)
    private val sent: MutableSet<String> = runCatching {
        sentFile.readLines().map { it.trim() }.filter { it.length == 64 }
    }
        .getOrDefault(emptyList()).toMutableSet()

    @Synchronized private fun markSent(txid: String) {
        if (sent.add(txid)) runCatching { sentFile.appendText(txid + "\n") }
    }

    /**
     * Pojistka proti dvojí platbě (kontroly 24 a 25, nález G). Každý řádek souboru = mince (txid:vout) jedné
     * transakce, kterou jsme podepsali a předali serveru, ale nemáme potvrzeno, že ji přijal. Zapisuje se PŘED
     * odesláním (aplikace může skončit dřív, než server odpoví) a po potvrzeném odeslání se zase smaže.
     * Taková transakce může být v síti, i když ji server zapírá. Dokud peněženka některou z jejích mincí vidí jako
     * neutracenou, musí každá další platba použít aspoň jednu minci z KAŽDÉ takové transakce – pak se s ní navzájem
     * vylučuje a příjemce nemůže dostat peníze dvakrát.
     * Soubor se při poškození databáze nemaže – nejsou v něm data ze serveru.
     */
    private val unsureFile = unsureFile(dbFile)
    private val unsure: MutableList<Set<String>> = runCatching {
        unsureFile.readLines().map { line -> line.split(',').map { it.trim() }.filter { OUTPOINT.matches(it) }.toSet() }
            .filter { it.isNotEmpty() }.distinct()
    }.getOrDefault(emptyList()).toMutableList()

    /**
     * Vrací false, když se záznam nepodařilo uložit do souboru. V paměti pak nezůstane: jinak by ho další pokus
     * našel, na disk už nic nepsal a transakce by odešla bez uloženého záznamu (kontrola 27, N3b). Volající při
     * false transakci neodešle, takže není co hlídat.
     */
    @Synchronized private fun markUnsure(ids: List<String>): Boolean {
        val group = ids.filter { OUTPOINT.matches(it) }.toSet()
        if (group.isEmpty() || group in unsure) return true
        if (runCatching { unsureFile.appendText(group.joinToString(",") + "\n") }.isFailure) return false
        unsure += group
        return true
    }

    @Synchronized private fun clearUnsure(ids: List<String>) {
        if (!unsure.remove(ids.toSet())) return
        runCatching {
            if (unsure.isEmpty()) unsureFile.delete()
            else unsureFile.writeText(unsure.joinToString("") { it.joinToString(",") + "\n" })
        }
    }

    /**
     * Nejistá odeslání, ze kterých peněženka aspoň jednu minci stále vidí jako neutracenou – vždy jen s těmi
     * viditelnými mincemi. Záznam se kvůli zmizelé minci nemaže: seznam mincí bývá neúplný i z jiných důvodů
     * (čerstvě otevřená nebo znovu načítaná databáze) a utracená mince se po nahrazení transakce může vrátit.
     */
    @Synchronized private fun unsureGroups(all: List<CoinItem>): List<Set<String>> {
        if (unsure.isEmpty()) return emptyList()
        val live = all.map { it.id }.toSet()
        return unsure.map { g -> g.filter { it in live }.toSet() }.filter { it.isNotEmpty() }.distinct()
    }

    fun sentHere(txid: String): Boolean = txid in sent

    /** true = jen sledování, nemá soukromé klíče, nemůže podepisovat. */
    val watchOnly = secret.startsWith(WATCH_PREFIX)
    /** true = kapesní peněženka bez slov v paměti; podpis potřebuje slova předaná zvenku. */
    val sealed = secret.startsWith(HOT_PREFIX)
    val mnemonicWords: String? = if (watchOnly || sealed) null else Passphrase.words(secret)
    /** Heslo navíc (passphrase), nebo null. */
    val passphrase: String? = if (watchOnly || sealed) null else Passphrase.of(secret)

    private val external: Descriptor
    private val internal: Descriptor

    init {
        if (watchOnly) {
            val (e, i) = WatchOnly.descriptors(secret.removePrefix(WATCH_PREFIX))
            external = Descriptor(e, NetworkKind.MAIN)
            internal = Descriptor(i, NetworkKind.MAIN)
            WatchOnly.requirePublic(external); WatchOnly.requirePublic(internal)
        } else if (sealed) {
            val d = secret.removePrefix(HOT_PREFIX).split("\n")
            require(d.size == 2) { "Poškozený záznam peněženky" }
            external = Descriptor(d[0], NetworkKind.MAIN)
            internal = Descriptor(d[1], NetworkKind.MAIN)
            WatchOnly.requirePublic(external); WatchOnly.requirePublic(internal)
        } else {
            val secretKey = DescriptorSecretKey(NetworkKind.MAIN, Mnemonic.fromString(mnemonicWords!!), passphrase)
            external = Descriptor.newBip84(secretKey, KeychainKind.EXTERNAL, NetworkKind.MAIN)
            internal = Descriptor.newBip84(secretKey, KeychainKind.INTERNAL, NetworkKind.MAIN)
        }
    }
    private var client: ElectrumClient? = null
    private var clientUrl: String? = null

    private val persister: Persister
    private val wallet: Wallet
    /** true = místní databáze byla nečitelná a založila se znovu (zmrazení mincí se tím ztratilo). */
    val dbReset: Boolean

    init {
        // Databáze drží jen veřejná data z uzlu (transakce, adresy). Když je poškozená nebo patří jinému klíči,
        // smaže se a načte znovu z uzlu – slova ani klíče v ní nejsou, takže se nic neztratí.
        var reset = false
        val opened = try { open() } catch (e: Exception) {
            // Mohla to být jen chvilková kolize (dobíhající zápis po zamčení): nejdřív zkusit znovu, mazat až potom.
            try { Thread.sleep(400); open() } catch (e2: Exception) {
                listOf(dbFile, File(dbFile.path + "-wal"), File(dbFile.path + "-shm")).forEach { it.delete() }
                reset = true
                open()
            }
        }
        persister = opened.first; wallet = opened.second; dbReset = reset
    }

    private fun open(): Pair<Persister, Wallet> {
        val p = Persister.newSqlite(dbFile.absolutePath)
        val w = try { Wallet.load(external, internal, p) } catch (e: Exception) {
            Wallet(external, internal, NETWORK, p)
        }
        return p to w
    }

    private fun client(): ElectrumClient {
        val c = client
        if (c != null && clientUrl == serverUrl) return c
        val n = connect(serverUrl, pins)
        client = n; clientUrl = serverUrl
        return n
    }

    /** Zahodí otevřené spojení s uzlem; další dotaz se připojí (a ověří certifikát) znovu. */
    fun disconnect() { client = null; clientUrl = null }

    private fun <T> withClient(block: (ElectrumClient) -> T): T = try {
        block(client())
    } catch (e: Exception) {
        // Spojení mohlo spadnout (změna Wi-Fi apod.) – jeden pokus znovu.
        client = null
        block(client())
    }

    /**
     * Načte stav peněženky z uzlu. Volání se nepřekrývají (@Synchronized): druhé počká, až první doběhne.
     * FullScanRequest jde použít jen jednou, proto se vytváří nový pro každý pokus, i pro opakování
     * ve [withClient]. Kdyby BDK přesto hlásil RequestAlreadyConsumed, nejde o chybu uzlu: zkusí se to
     * potichu ještě jednou a pak se jen zapíše do logu (uživatel nedostane hlášku „uzel nedostupný“).
     */
    @Synchronized
    fun sync() {
        val update = try {
            withClient { it.fullScan(wallet.startFullScan().build(), 20uL, 10uL, true) }
        } catch (e: ElectrumException.RequestAlreadyConsumed) {
            try {
                withClient { it.fullScan(wallet.startFullScan().build(), 20uL, 10uL, true) }
            } catch (e2: ElectrumException.RequestAlreadyConsumed) {
                logWarn("sync přeskočen: RequestAlreadyConsumed i po opakování")
                return
            }
        }
        wallet.applyUpdate(update)
        wallet.persist(persister)
    }

    private fun logWarn(msg: String) {
        // V testech na JVM android.util.Log není – tam stačí standardní chybový výstup.
        runCatching { android.util.Log.w("WalletCore", msg) }.onFailure { System.err.println("WalletCore: $msg") }
    }

    /** Veřejný deskriptor – lze vložit do jiné peněženky (Sparrow…) nebo sem jako sledovací. */
    fun publicDescriptor(): String = wallet.publicDescriptor(KeychainKind.EXTERNAL)

    /** Záznam, ze kterého jde tutéž peněženku otevřít bez slov (jen veřejné klíče). */
    fun sealedSecret(): String = HOT_PREFIX + wallet.publicDescriptor(KeychainKind.EXTERNAL) + "\n" +
        wallet.publicDescriptor(KeychainKind.INTERNAL)

    /**
     * Podepíše transakci. Peněženka se slovy v paměti podepisuje sama; zapečetěná dostane slova [seed] jen na tento
     * jeden podpis: vytvoří se z nich dočasný podpisovač a ověří se, že patří k téhle peněžence.
     */
    private fun signPsbt(psbt: Psbt, seed: String?) {
        check(!watchOnly) { L("Sledovací peněženka nemůže podepisovat.", "A watch-only wallet can't sign.", "Eine Watch-only-Wallet kann nicht signieren.", "Una billetera de solo lectura no puede firmar.", "Uma carteira somente leitura não pode assinar.", "Un portafoglio in sola lettura non può firmare.", "Portfel tylko do podglądu nie może podpisywać.", "Un portefeuille en lecture seule ne peut pas signer.") }
        val failed = L("Transakci se nepodařilo podepsat", "Couldn't sign the transaction", "Die Transaktion konnte nicht signiert werden", "No se pudo firmar la transacción", "Não foi possível assinar a transação", "Impossibile firmare la transazione", "Nie udało się podpisać transakcji", "Impossible de signer la transaction")
        if (!sealed) { check(wallet.sign(psbt)) { failed }; return }
        requireNotNull(seed) { failed }
        val key = DescriptorSecretKey(
            NetworkKind.MAIN, Mnemonic.fromString(Passphrase.words(seed)), Passphrase.of(seed)
        )
        val signer = Wallet(
            Descriptor.newBip84(key, KeychainKind.EXTERNAL, NetworkKind.MAIN),
            Descriptor.newBip84(key, KeychainKind.INTERNAL, NetworkKind.MAIN),
            NETWORK, Persister.newInMemory())
        check(signer.publicDescriptor(KeychainKind.EXTERNAL) == wallet.publicDescriptor(KeychainKind.EXTERNAL)) {
            L("Slova nepatří k této peněžence.", "The words don't belong to this wallet.", "Die Wörter gehören nicht zu dieser Wallet.", "Las palabras no pertenecen a esta billetera.", "As palavras não pertencem a esta carteira.", "Le parole non appartengono a questo portafoglio.", "Słowa nie należą do tego portfela.", "Les mots n'appartiennent pas à ce portefeuille.")
        }
        check(signer.sign(psbt)) { failed }
    }

    /** Patří slova [seed] k téhle peněžence? */
    fun matchesSeed(seed: String): Boolean = runCatching {
        val key = DescriptorSecretKey(
            NetworkKind.MAIN, Mnemonic.fromString(Passphrase.words(seed)), Passphrase.of(seed)
        )
        val w = Wallet(
            Descriptor.newBip84(key, KeychainKind.EXTERNAL, NetworkKind.MAIN),
            Descriptor.newBip84(key, KeychainKind.INTERNAL, NetworkKind.MAIN), NETWORK, Persister.newInMemory()
        )
        w.publicDescriptor(KeychainKind.EXTERNAL) == wallet.publicDescriptor(KeychainKind.EXTERNAL)
    }.getOrDefault(false)

    /** Potvrzené transakce: txid → (výška, hash bloku, jak ho uvedl server) – pro vlastní ověření řetězu bloků. */
    fun confirmedBlocks(): Map<String, Pair<Int, String>> = wallet.transactions().mapNotNull { ctx ->
        (ctx.chainPosition as? ChainPosition.Confirmed)?.confirmationBlockTime?.blockId?.let {
            ctx.transaction.computeTxid().toString() to (it.height.toInt() to it.hash.toString())
        }
    }.toMap()

    /** Vlastní spojení se serverem pro stahování hlaviček (stejné ověření certifikátu jako u běžného spojení). */
    fun openRaw(): ElectrumRaw = ElectrumRaw.open(serverUrl, pins)

    fun coins(): List<CoinItem> = wallet.listUnspent().map { u ->
        val pos = u.chainPosition
        CoinItem(
            txid = u.outpoint.txid.toString(),
            vout = u.outpoint.vout.toInt(),
            valueSat = u.txout.value.toSat().toLong(),
            address = try { Address.fromScript(u.txout.scriptPubkey, NETWORK).toString() } catch (e: Exception) { "?" },
            confirmed = pos is ChainPosition.Confirmed,
            height = (pos as? ChainPosition.Confirmed)?.confirmationBlockTime?.blockId?.height?.toInt(),
            frozen = wallet.isOutpointLocked(u.outpoint),
            change = u.keychain == KeychainKind.INTERNAL,
        )
    }.sortedByDescending { it.valueSat }

    fun setFrozen(txid: String, vout: Int, frozen: Boolean) {
        val op = OutPoint(Txid.fromString(txid), vout.toUInt())
        if (frozen) wallet.lockOutpoint(op) else wallet.unlockOutpoint(op)
        wallet.persist(persister)
    }

    fun state(): WalletState {
        val b = wallet.balance()
        // Ukazuje se naposledy vydaná adresa, pokud je ještě nepoužitá (jinak by „Vygenerovat novou adresu“
        // novou adresu vydalo, ale na obrazovce by zůstala ta stará – nejnižší nepoužitá).
        val lastIndex = wallet.derivationIndex(KeychainKind.EXTERNAL)
        val addr = (wallet.listUnusedAddresses(KeychainKind.EXTERNAL)
            .firstOrNull { lastIndex != null && it.index == lastIndex }
            ?: wallet.nextUnusedAddress(KeychainKind.EXTERNAL)).address.toString()
        wallet.persist(persister)
        val own = wallet.listOutput().map { o ->
            OwnOut(o.outpoint.txid.toString(), o.outpoint.vout.toInt(),
                try { Address.fromScript(o.txout.scriptPubkey, NETWORK).toString() } catch (e: Exception) { "?" },
                o.keychain == KeychainKind.INTERNAL)
        }
        val outsByTx = own.groupBy { it.txid }
        val ownIds = own.mapTo(HashSet()) { it.id }
        val all = wallet.transactions()
        val parents = unconfirmedParents(all)
        val txs = all.mapNotNull { ctx ->
            val txid = ctx.transaction.computeTxid()
            val d = wallet.txDetails(txid) ?: return@mapNotNull null
            val outs = outsByTx[txid.toString()].orEmpty()
            val ins = ctx.transaction.input().map { "${it.previousOutput.txid}:${it.previousOutput.vout}" }
                .filter { it in ownIds }
            when (val pos = ctx.chainPosition) {
                is ChainPosition.Confirmed -> TxItem(
                    txid.toString(), d.balanceDelta, d.fee?.toSat()?.toLong(), true,
                    pos.confirmationBlockTime.blockId.height.toInt(),
                    pos.confirmationBlockTime.confirmationTime.toLong(),
                    feeRate = d.feeRate?.toSatPerVbCeil()?.toLong(), outs = outs, ins = ins,
                )
                is ChainPosition.Unconfirmed -> TxItem(
                    txid.toString(), d.balanceDelta, d.fee?.toSat()?.toLong(), false,
                    null, pos.timestamp?.toLong(),
                    feeRate = d.feeRate?.toSatPerVbCeil()?.toLong(),
                    canBump = !watchOnly && d.balanceDelta < 0 && d.fee != null &&
                        ctx.transaction.isExplicitlyRbf() && sentHere(txid.toString()) && txid.toString() !in parents,
                    hasChild = !watchOnly && d.balanceDelta < 0 && d.fee != null &&
                        ctx.transaction.isExplicitlyRbf() && sentHere(txid.toString()) && txid.toString() in parents,
                    bumpForeign = !watchOnly && d.balanceDelta < 0 && d.fee != null &&
                        ctx.transaction.isExplicitlyRbf() && !sentHere(txid.toString()),
                    outs = outs, ins = ins,
                )
            }
        }.sortedWith(compareBy<TxItem> { it.confirmed }.thenByDescending { it.height ?: 0 })
        return WalletState(
            confirmedSat = b.confirmed.toSat().toLong(),
            pendingSat = (b.trustedPending.toSat() + b.untrustedPending.toSat()).toLong(),
            totalSat = b.total.toSat().toLong(),
            address = addr,
            txs = txs,
        )
    }

    fun firstAddress(): String = wallet.peekAddress(KeychainKind.EXTERNAL, 0u).address.toString()

    /** Kolik posledních vydaných přijímacích adres je za sebou nepoužitých. */
    private fun unusedRun(): Int {
        val last = wallet.derivationIndex(KeychainKind.EXTERNAL)?.toLong() ?: return 0
        val unused = wallet.listUnusedAddresses(KeychainKind.EXTERNAL).map { it.index.toLong() }.toSet()
        var n = 0
        while (last - n >= 0 && (last - n) in unused) n++
        return n
    }

    fun newAddress(): String {
        check(unusedRun() < ADDRESS_GAP) {
            L(
                "Máte už $ADDRESS_GAP nepoužitých adres za sebou. Další adresu by peněženka po obnově ze slov nemusela najít – nejdřív použijte některou z vydaných.",
                "You already have $ADDRESS_GAP unused addresses in a row. A wallet restored from the words might not find a further one – use one of the issued addresses first.",
                "Du hast bereits $ADDRESS_GAP unbenutzte Adressen in Folge. Eine aus den Wörtern wiederhergestellte Wallet würde eine weitere womöglich nicht finden – verwende zuerst eine der ausgegebenen Adressen.",
                "Ya tienes $ADDRESS_GAP direcciones sin usar seguidas. Una billetera restaurada con las palabras podría no encontrar una más: usa antes alguna de las direcciones ya emitidas.",
                "Você já tem $ADDRESS_GAP endereços não usados em sequência. Uma carteira restaurada com as palavras pode não encontrar mais um: use antes um dos endereços já emitidos.",
                "Hai già $ADDRESS_GAP indirizzi inutilizzati di fila. Un portafoglio ripristinato dalle parole potrebbe non trovarne un altro – usa prima uno degli indirizzi già creati.",
                "Masz już $ADDRESS_GAP nieużytych adresów z rzędu. Portfel odtworzony ze słów mógłby nie znaleźć kolejnego – najpierw użyj jednego z wydanych adresów.",
                "Vous avez déjà $ADDRESS_GAP adresses inutilisées d'affilée. Un portefeuille restauré à partir des mots pourrait ne pas en trouver une suivante – utilisez d'abord l'une des adresses déjà émises."
            )
        }
        val a = wallet.revealNextAddress(KeychainKind.EXTERNAL).address.toString()
        wallet.persist(persister)
        return a
    }

    /**
     * Coins that "send all" spends: the manual selection, or every coin the automatic choice may use
     * (not frozen, not from another tag group, not an unconfirmed incoming payment, not from an unverified block).
     * [prepare] takes its inputs from here and the Send screen shows the sum, so the two cannot disagree.
     */
    fun sendAllCoins(
        all: List<CoinItem>, selected: Set<String> = emptySet(), avoid: Set<String> = emptySet(),
        distrusted: Set<String> = emptySet(), unverified: Set<String> = emptySet()
    ): List<CoinItem> {
        val untrusted = all.filter { !it.confirmed && it.txid !in sent }.map { it.id }
        val fake = all.filter { it.txid in distrusted }.map { it.id }
        val pending = all.filter { it.txid in unverified }.map { it.id }
        val autoAvoid = avoid + untrusted + fake + pending
        val available = all.filter { !it.frozen && (selected.isNotEmpty() || it.id !in autoAvoid) }
        return if (selected.isNotEmpty()) available.filter { it.id in selected } else available
    }

    /**
     * @param selected vybrané mince (txid:vout). Prázdné = automatický výběr (bez zmrazených mincí).
     * @param avoid mince, které automatický výběr nesmí použít (jiná skupina KYC / bez KYC).
     */
    fun prepare(
        to: String, amountSat: Long, feeRateSatVb: Long, sendAll: Boolean, selected: Set<String> = emptySet(),
        avoid: Set<String> = emptySet(), distrusted: Set<String> = emptySet(), unverified: Set<String> = emptySet()
    ): PreparedTx {
        // Sledovací peněženka platbu připravit může – podepíše ji hardwarová peněženka (Coldcard).
        check(!watchOnly || WatchOnly.isSingleKey(external.toString())) { WatchOnly.SINGLE_KEY_ONLY }
        val address = try {
            Address(to.filterNot { it.isWhitespace() }, NETWORK)
        } catch (e: Exception) {
            throw IllegalArgumentException(L("Neplatná bitcoinová adresa", "Invalid bitcoin address", "Ungültige Bitcoin-Adresse", "Dirección de bitcoin no válida", "Endereço de bitcoin inválido", "Indirizzo bitcoin non valido", "Nieprawidłowy adres bitcoin", "Adresse bitcoin invalide"))
        }
        val witness = (address.toAddressData() as? AddressData.Segwit)?.witnessProgram
        require(witness == null || witness.version.toInt() == 0 || (witness.version.toInt() == 1 && witness.program.size == 32)) {
            UNSUPPORTED_ADDRESS
        }
        require(feeRateSatVb in 1..500) { L("Poplatek musí být 1–500 sat/vB", "The fee must be 1–500 sat/vB", "Die Gebühr muss 1–500 sat/vB betragen", "La comisión debe ser de 1–500 sat/vB", "A taxa deve ser de 1–500 sat/vB", "La commissione deve essere 1–500 sat/vB", "Opłata musi wynosić 1–500 sat/vB", "Les frais doivent être de 1–500 sat/vB") }
        var builder = TxBuilder().feeRate(FeeRate.fromSatPerVb(feeRateSatVb.toULong()))
        val all = coins()
        // Nepotvrzené mince, které nevznikly z naší vlastní platby, automaticky neutrácíme: odesílatel je může
        // ještě zrušit (RBF) a zlý server je může i vymyslet. Ručně vybrat je jde (Mince), s varováním.
        val untrusted = all.filter { !it.confirmed && it.txid !in sent }.map { it.id }.toSet()
        // Mince z „potvrzené“ platby v bloku, který neprošel naším ověřením řetězu, se nepoužije vůbec –
        // ani při ručním výběru. Server si ji nejspíš vymyslel.
        val fake = all.filter { it.txid in distrusted }.map { it.id }.toSet()
        require(selected.none { it in fake }) {
            L(
                "Vybraná mince je z platby v bloku, který neodpovídá skutečnému řetězu bloků. Nejde použít – připojte se k jinému serveru.",
                "A selected coin comes from a payment in a block that doesn't match the real block chain. It can't be used – connect to another server.",
                "Ein gewählter Coin stammt aus einer Zahlung in einem Block, der nicht zur echten Blockkette passt. Er kann nicht verwendet werden – verbinde dich mit einem anderen Server.",
                "Una moneda seleccionada procede de un pago en un bloque que no coincide con la cadena de bloques real. No se puede usar: conéctate a otro servidor.",
                "Uma moeda selecionada vem de um pagamento em um bloco que não confere com a cadeia de blocos real. Ela não pode ser usada: conecte-se a outro servidor.",
                "Una moneta selezionata proviene da un pagamento in un blocco che non corrisponde alla vera catena di blocchi. Non si può usare – connettiti a un altro server.",
                "Wybrana moneta pochodzi z płatności w bloku, który nie zgadza się z prawdziwym łańcuchem bloków. Nie można jej użyć – połącz się z innym serwerem.",
                "Une pièce sélectionnée provient d'un paiement dans un bloc qui ne correspond pas à la vraie chaîne de blocs. Elle ne peut pas être utilisée – connectez-vous à un autre serveur."
            )
        }
        // Potvrzené mince, u kterých ověření bloku (zatím) nedoběhlo: samy se nepoužijí, ručně vybrat jdou.
        // Jinak by zlý server ochranu vypnul tím, že ověření prostě znemožní.
        val pending = all.filter { it.txid in unverified }.map { it.id }.toSet()
        val autoAvoid = avoid + untrusted + fake + pending
        val available = all.filter { !it.frozen && (selected.isNotEmpty() || it.id !in autoAvoid) }
        val chosen = if (selected.isNotEmpty()) available.filter { it.id in selected } else emptyList()
        require(selected.isEmpty() || chosen.size == selected.size) {
            L(
                "Některá vybraná mince už není k dispozici nebo je zmrazená.",
                "A selected coin is no longer available or is frozen.",
                "Ein gewählter Coin ist nicht mehr verfügbar oder eingefroren.",
                "Una moneda seleccionada ya no está disponible o está congelada.",
                "Uma moeda selecionada não está mais disponível ou está congelada.",
                "Una moneta selezionata non è più disponibile oppure è congelata.",
                "Wybrana moneta nie jest już dostępna albo jest zamrożona.",
                "Une pièce sélectionnée n'est plus disponible ou est gelée."
            )
        }
        // Předchozí odeslání s nejistým výsledkem: nová platba musí mít společnou minci s každým z nich (viz [unsure]).
        val groups = unsureGroups(all)
        val pool = if (chosen.isNotEmpty()) chosen else available
        groups.forEach { g -> require(pool.any { it.id in g }) { unsureMessage(g) } }
        // Automatický výběr: za každé nejisté odeslání se přidá jedna mince (největší), ne všechny – jinak by malá
        // platba zbytečně spojila mnoho mincí. Ruční výběr a „poslat vše“ už je obsahují.
        val forced = ArrayList<CoinItem>()
        if (chosen.isEmpty() && !sendAll) groups.forEach { g ->
            if (forced.none { it.id in g }) forced += pool.filter { it.id in g }.maxByOrNull { it.valueSat }!!
        }
        if (chosen.isNotEmpty()) {
            builder = builder.addUtxos(chosen.map { OutPoint(Txid.fromString(it.txid), it.vout.toUInt()) })
                .manuallySelectedOnly()
        } else {
            if (autoAvoid.isNotEmpty()) builder = builder.unspendable(autoAvoid.map { id ->
                OutPoint(Txid.fromString(id.substringBefore(':')), id.substringAfter(':').toUInt())
            })
            // Povinné mince se přidají, zbytek doplní automatický výběr.
            if (forced.isNotEmpty()) builder = builder.addUtxos(
                forced.map { OutPoint(Txid.fromString(it.txid), it.vout.toUInt()) }
            )
        }
        builder = if (sendAll) {
            val spend = sendAllCoins(all, selected, avoid, distrusted, unverified)
            require(spend.isNotEmpty()) {
                if (pending.isNotEmpty()) UNVERIFIED_WAIT
                else if (untrusted.isNotEmpty()) UNCONFIRMED_WAIT
                else if (avoid.isNotEmpty()) L(
                    "Ve zvolené skupině nejsou žádné mince.", "There are no coins in the chosen group.",
                    "In der gewählten Gruppe gibt es keine Coins.",
                    "No hay monedas en el grupo elegido.",
                    "Não há moedas no grupo escolhido.",
                    "Nel gruppo scelto non ci sono monete.",
                    "W wybranej grupie nie ma monet.",
                    "Il n'y a aucune pièce dans le groupe choisi."
                )
                else L("Nemáte žádné nezmrazené mince.", "You have no unfrozen coins.", "Du hast keine nicht eingefrorenen Coins.", "No tienes monedas sin congelar.", "Você não tem moedas descongeladas.", "Non hai monete non congelate.", "Nie masz niezamrożonych monet.", "Vous n'avez aucune pièce non gelée.")
            }
            if (chosen.isEmpty()) builder = builder.addUtxos(
                spend.map { OutPoint(Txid.fromString(it.txid), it.vout.toUInt()) }
            ).manuallySelectedOnly()
            builder.drainTo(address.scriptPubkey())
        } else {
            require(amountSat > 0) { L("Zadejte částku", "Enter an amount", "Gib einen Betrag ein", "Introduce un importe", "Digite um valor", "Inserisci un importo", "Wpisz kwotę", "Saisissez un montant") }
            builder.addRecipient(address.scriptPubkey(), Amount.fromSat(amountSat.toULong()))
        }
        val psbt = try { builder.finish(wallet) } catch (e: CreateTxException) {
            if (pending.isNotEmpty() && selected.isEmpty() &&
                (e is CreateTxException.InsufficientFunds || e is CreateTxException.CoinSelection))
                throw IllegalArgumentException(UNVERIFIED_WAIT)
            if (untrusted.isNotEmpty() && selected.isEmpty() &&
                (e is CreateTxException.InsufficientFunds || e is CreateTxException.CoinSelection))
                throw IllegalArgumentException(UNCONFIRMED_WAIT)
            throw e
        }
        val fee = psbt.fee().toLong()
        val tx = psbt.extractTxUncheckedFeeRate()
        val target = address.scriptPubkey().toBytes()
        val amount = tx.output()
            .filter { it.scriptPubkey.toBytes().contentEquals(target) }
            .sumOf { it.value.toSat().toLong() }
        val inputIds = tx.input().map { "${it.previousOutput.txid}:${it.previousOutput.vout}" }
        // Pojistka: ať výběr dopadl jakkoli, bez společné mince s nejistou platbou transakce nevznikne.
        groups.forEach { g -> check(inputIds.any { it in g }) { unsureMessage(g) } }
        // Nezávislá kontrola: jen příjemce a nejvýš jeden vlastní výdavek; u běžné platby přesně zadaná částka.
        OutputCheck.require(outsOf(tx), target, ::isMineScript, expectedAmount = if (sendAll) null else amountSat)
        val change = tx.output()
            .filter { !it.scriptPubkey.toBytes().contentEquals(target) && wallet.isMine(it.scriptPubkey) }
            .sumOf { it.value.toSat().toLong() }
        return PreparedTx(
            psbt, amount, fee, to.trim(), feeRateSatVb, tx.input().size, inputIds,
            untrustedInputs = inputIds.count { it in untrusted },
            changeSat = change,
            toSelf = wallet.isMine(address.scriptPubkey())
        )
    }

    private fun unsureMessage(must: Set<String>) = L(
        "Jedno z předchozích odeslání z této peněženky mělo nejistý výsledek – server ho nepotvrdil, ale transakce mohla odejít. " +
            "Aby příjemce nemohl dostat peníze dvakrát, musí nová platba použít stejnou minci jako ta nejistá. " +
            "Ta teď není k dispozici (jiná skupina, ruční výběr bez ní, je zmrazená, nebo čeká na ověření bloku).\n\n" +
            "Co s tím: v Mincích ji přidejte do výběru, případně rozmrazte, nebo plaťte ze skupiny, do které patří. " +
            "Omezení zmizí samo, jakmile se mince utratí. Peněženku kvůli tomu z telefonu nemažte – pojistka by se " +
            "smazala s ní.\n\nMince: ",
        "An earlier send from this wallet had an uncertain result – the server didn't confirm it, but the transaction " +
            "may have gone out. So that the recipient can't be paid twice, a new payment must use the same coin as the " +
            "uncertain one. It isn't available now (another group, a manual selection without it, frozen, or waiting for block verification).\n\n" +
            "What to do: add it to the selection in Coins, unfreeze it if needed, or pay from the group it belongs to. " +
            "The restriction disappears by itself once the coin is spent. Don't delete the wallet from the phone because " +
            "of this – the safeguard would be deleted with it.\n\nCoin: ",
        "Ein früherer Sendevorgang dieser Wallet hatte ein unklares Ergebnis – der Server hat ihn nicht bestätigt, aber die Transaktion " +
            "ist möglicherweise hinausgegangen. Damit der Empfänger nicht doppelt bezahlt wird, muss eine neue Zahlung denselben Coin verwenden wie die " +
            "unklare. Er ist gerade nicht verfügbar (andere Gruppe, manuelle Auswahl ohne ihn, eingefroren oder wartet auf die Blockprüfung).\n\n" +
            "Was tun: Füge ihn unter Coins zur Auswahl hinzu, taue ihn bei Bedarf auf oder bezahle aus der Gruppe, zu der er gehört. " +
            "Die Einschränkung verschwindet von selbst, sobald der Coin ausgegeben ist. Lösche die Wallet deswegen nicht vom Telefon – " +
            "die Absicherung würde mitgelöscht.\n\nCoin: ",
        "Un envío anterior desde esta billetera tuvo un resultado incierto: el servidor no lo confirmó, pero puede que la transacción haya salido. Para que el destinatario no pueda cobrar dos veces, un pago nuevo debe usar la misma moneda que el incierto. Ahora no está disponible (otro grupo, una selección manual sin ella, congelada o esperando la verificación del bloque).\n\nQué hacer: añádela a la selección en Monedas, descongélala si hace falta, o paga desde el grupo al que pertenece. La restricción desaparece sola cuando la moneda se gasta. No elimines la billetera del teléfono por esto: la protección se eliminaría con ella.\n\nMoneda: ",
        "Um envio anterior desta carteira teve um resultado incerto: o servidor não o confirmou, mas a transação pode ter saído. Para que o destinatário não receba duas vezes, um novo pagamento precisa usar a mesma moeda do envio incerto. Ela não está disponível agora (outro grupo, uma seleção manual sem ela, congelada ou aguardando a verificação do bloco).\n\nO que fazer: adicione-a à seleção em Moedas, descongele-a se for preciso, ou pague a partir do grupo a que ela pertence. A restrição desaparece sozinha quando a moeda for gasta. Não exclua a carteira do telefone por causa disso: a proteção seria excluída junto.\n\nMoeda: ",
        "Un invio precedente da questo portafoglio ha avuto un esito incerto – il server non l'ha confermato, ma la transazione potrebbe essere partita. Perché il destinatario non possa essere pagato due volte, un nuovo pagamento deve usare la stessa moneta di quello incerto. Ora non è disponibile (altro gruppo, selezione manuale senza di essa, congelata, oppure in attesa della verifica del blocco).\n\nCosa fare: aggiungila alla selezione in Monete, scongelala se serve, oppure paga dal gruppo a cui appartiene. La restrizione scompare da sola quando la moneta viene spesa. Non eliminare per questo il portafoglio dal telefono – la protezione verrebbe eliminata con esso.\n\nMoneta: ",
        "Wcześniejsza wysyłka z tego portfela miała niepewny wynik – serwer jej nie potwierdził, ale transakcja mogła wyjść. Aby odbiorca nie dostał zapłaty dwa razy, nowa płatność musi użyć tej samej monety co niepewna. Teraz nie jest dostępna (inna grupa, ręczny wybór bez niej, zamrożona albo czeka na weryfikację bloku).\n\nCo zrobić: dodaj ją do wyboru w Monetach, w razie potrzeby odmroź, albo zapłać z grupy, do której należy. Ograniczenie zniknie samo, gdy moneta zostanie wydana. Nie usuwaj z tego powodu portfela z telefonu – zabezpieczenie zostałoby usunięte razem z nim.\n\nMoneta: ",
        "Un envoi précédent depuis ce portefeuille a eu un résultat incertain – le serveur ne l'a pas confirmé, mais la transaction est peut-être partie. Pour que le destinataire ne puisse pas être payé deux fois, un nouveau paiement doit utiliser la même pièce que l'envoi incertain. Elle n'est pas disponible pour le moment (autre groupe, sélection manuelle sans elle, gelée, ou en attente de vérification du bloc).\n\nQue faire : ajoutez-la à la sélection dans Pièces, dégelez-la si nécessaire, ou payez depuis le groupe auquel elle appartient. La restriction disparaît d'elle-même une fois la pièce dépensée. Ne supprimez pas le portefeuille du téléphone pour cette raison – la protection serait supprimée avec lui.\n\nPièce : "
    ) + must.joinToString { it.take(12) + "…:" + it.substringAfter(':') }

    private fun outsOf(tx: org.bitcoindevkit.Transaction) =
        tx.output().map { OutputCheck.Out(it.scriptPubkey.toBytes(), it.value.toSat().toLong()) }

    private fun isMineScript(b: ByteArray): Boolean = wallet.isMine(Script(b))

    fun signAndBroadcast(p: PreparedTx, seed: String? = null): String {
        // Ještě jednou těsně před podpisem – kdyby se připravená platba mezitím jakkoli změnila.
        OutputCheck.require(
            outsOf(p.psbt.extractTxUncheckedFeeRate()), Address(p.to.filterNot { it.isWhitespace() }, NETWORK).scriptPubkey().toBytes(), ::isMineScript,
            expectedAmount = p.amountSat
        )
        signPsbt(p.psbt, seed)
        val tx = p.psbt.extractTx()
        return broadcastAndApply(tx)
    }

    /** Nepodepsaná transakce pro hardwarovou peněženku (PSBT, binárně podle BIP-174). */
    fun psbtBytes(p: PreparedTx): ByteArray = java.util.Base64.getDecoder().decode(p.psbt.serialize())

    /**
     * Je [signed] přesně transakce [prepared], jen s podpisy? Porovnává se všechno kromě podpisů: verze, locktime,
     * vstupy (včetně sequence) a výstupy (částky a adresy). Samotné TXID nestačí – u adres začínajících 3
     * (ypub, zabalený SegWit) ho podpis mění, takže by se tam shoda nikdy nenašla.
     */
    private fun sameUnsigned(prepared: org.bitcoindevkit.Transaction, signed: org.bitcoindevkit.Transaction): Boolean {
        val a = prepared.input(); val b = signed.input()
        val x = prepared.output(); val y = signed.output()
        return prepared.version() == signed.version() && prepared.lockTime() == signed.lockTime() &&
            a.size == b.size && a.indices.all { i ->
                a[i].previousOutput.txid.toString() == b[i].previousOutput.txid.toString() &&
                    a[i].previousOutput.vout == b[i].previousOutput.vout && a[i].sequence == b[i].sequence
            } &&
            x.size == y.size && x.indices.all { i ->
                x[i].value.toSat() == y[i].value.toSat() &&
                    x[i].scriptPubkey.toBytes().contentEquals(y[i].scriptPubkey.toBytes())
            }
    }

    /**
     * Přijme podepsanou transakci z hardwarové peněženky (hotová transakce .txn, nebo podepsané PSBT –
     * binárně, base64 i hex), ověří, že je to PŘESNĚ připravená platba, a odešle ji přes váš uzel.
     */
    fun broadcastSigned(p: PreparedTx, data: ByteArray): String {
        val tx = Bip174.parseSigned(data) { b64 ->
            val signed = Psbt(b64)
            val r = signed.finalize()
            check(r.couldFinalize) {
                L(
                    "Podepsaná transakce není kompletní (chybí podpis).",
                    "The signed transaction is incomplete (a signature is missing).",
                    "Die signierte Transaktion ist unvollständig (eine Signatur fehlt).",
                    "La transacción firmada está incompleta (falta una firma).",
                    "A transação assinada está incompleta (falta uma assinatura).",
                    "La transazione firmata è incompleta (manca una firma).",
                    "Podpisana transakcja jest niekompletna (brakuje podpisu).",
                    "La transaction signée est incomplète (une signature manque)."
                )
            }
            r.psbt.extractTx()
        }
        check(sameUnsigned(p.psbt.extractTxUncheckedFeeRate(), tx)) {
            L("Podepsaná transakce NEODPOVÍDÁ připravené platbě – neodesláno. Zkuste podepsat znovu.",
                "The signed transaction DOES NOT match the prepared payment – not sent. Try signing again.",
                "Die signierte Transaktion stimmt NICHT mit der vorbereiteten Zahlung überein – nicht gesendet. Versuche, erneut zu signieren.",
                "La transacción firmada NO coincide con el pago preparado: no se ha enviado. Intenta firmar de nuevo.",
                "A transação assinada NÃO confere com o pagamento preparado: não foi enviada. Tente assinar de novo.",
                "La transazione firmata NON corrisponde al pagamento preparato – non inviata. Prova a firmare di nuovo.",
                "Podpisana transakcja NIE zgadza się z przygotowaną płatnością – nie wysłano. Spróbuj podpisać ponownie.",
                "La transaction signée NE correspond PAS au paiement préparé – non envoyée. Essayez de signer à nouveau.")
        }
        // Podpis musí krýt celou transakci (SIGHASH_ALL). Jiný typ by komukoli dovolil přepsat příjemce.
        // Taproot (utracení klíčem) má jediný 64bajtový podpis, který kryje vše implicitně (BIP 341).
        check(tx.input().all { i ->
            val sig = i.witness.firstOrNull()
            sig != null && ((i.witness.size == 1 && sig.size == 64) || sig.lastOrNull() == 0x01.toByte())
        }) {
            L(
                "Podpis nemá očekávaný typ (SIGHASH_ALL) – neodesláno. Zkontrolujte firmware hardwarové peněženky.",
                "The signature isn't of the expected type (SIGHASH_ALL) – not sent. Check the hardware wallet's firmware.",
                "Die Signatur hat nicht den erwarteten Typ (SIGHASH_ALL) – nicht gesendet. Prüfe die Firmware der Hardware-Wallet.",
                "La firma no es del tipo esperado (SIGHASH_ALL): no se ha enviado. Revisa el firmware de la billetera de hardware.",
                "A assinatura não é do tipo esperado (SIGHASH_ALL): não foi enviada. Verifique o firmware da carteira de hardware.",
                "La firma non è del tipo previsto (SIGHASH_ALL) – non inviata. Controlla il firmware del portafoglio hardware.",
                "Podpis nie jest oczekiwanego typu (SIGHASH_ALL) – nie wysłano. Sprawdź oprogramowanie portfela sprzętowego.",
                "La signature n'est pas du type attendu (SIGHASH_ALL) – non envoyée. Vérifiez le firmware du portefeuille matériel."
            )
        }
        return broadcastAndApply(tx)
    }

    /**
     * Odešle transakci a hned ji zapíše do peněženky jako nepotvrzenou (použité mince se už nenabídnou znovu).
     * Pokud uzel odpoví „už ji znám“ (první pokus prošel, jen se ztratila odpověď), bere se to jako úspěch.
     */
    private fun broadcastAndApply(tx: org.bitcoindevkit.Transaction): String {
        val txid = tx.computeTxid().toString()
        val spent = tx.input().map { "${it.previousOutput.txid}:${it.previousOutput.vout}" }
        // Mince se do pojistky zapíšou dřív, než transakce opustí telefon: kdyby aplikace skončila během čekání
        // na odpověď, peněženka by jinak o platbě nevěděla (kontrola 25, nález G3).
        // Když záznam nejde uložit (plné úložiště), transakce telefon neopustí: bez záznamu by po ukončení
        // aplikace pojistka neplatila (kontrola 26, N3).
        check(markUnsure(spent)) {
            L(
                "Platbu se nepodařilo bezpečně zaznamenat do úložiště telefonu, proto nebyla odeslána. Uvolněte v telefonu místo a zkuste to znovu.",
                "The payment couldn't be safely recorded in the phone's storage, so it was not sent. Free up some space on the phone and try again.",
                "Die Zahlung ließ sich nicht sicher im Speicher des Telefons vermerken und wurde daher nicht gesendet. Schaffe etwas Platz auf dem Telefon und versuche es erneut.",
                "El pago no se pudo registrar de forma segura en el almacenamiento del teléfono, así que no se envió. Libera algo de espacio en el teléfono e inténtalo de nuevo.",
                "Não foi possível registrar o pagamento com segurança no armazenamento do telefone, então ele não foi enviado. Libere um pouco de espaço no telefone e tente de novo.",
                "Non è stato possibile registrare in modo sicuro il pagamento nella memoria del telefono, quindi non è stato inviato. Libera un po' di spazio sul telefono e riprova.",
                "Nie udało się bezpiecznie zapisać płatności w pamięci telefonu, więc nie została wysłana. Zwolnij trochę miejsca w telefonie i spróbuj ponownie.",
                "Le paiement n'a pas pu être enregistré de façon sûre dans la mémoire du téléphone, il n'a donc pas été envoyé. Libérez un peu d'espace sur le téléphone et réessayez."
            )
        }
        try {
            // Server musí vrátit TXID právě naší transakce – jiná odpověď není potvrzení odeslání.
            val echoed = withClient { it.transactionBroadcast(tx) }.toString()
            check(echoed.equals(txid, ignoreCase = true)) { "txid mismatch" }
        } catch (e: Exception) {
            // Odpověď se mohla jen ztratit (nebo „už ji znám“): zeptáme se uzlu, jestli transakci má.
            if (!isOwnTxKnown(txid)) {
                // Server transakci dostal a zapírá ji, nebo opravdu neodešla – nevíme. Záznam v pojistce zůstává,
                // aby další platba nemohla vzniknout nezávisle na ní.
                throw IllegalStateException(
                    L(
                        "Transakci se nepodařilo odeslat, nebo to nejde ověřit. Nic znovu neposílejte, dokud se peněženka nenačte z uzlu.\n",
                        "The transaction couldn't be sent, or it can't be verified. Don't send anything again until the wallet has reloaded from the node.\n",
                        "Die Transaktion konnte nicht gesendet werden, oder es lässt sich nicht prüfen. Sende nichts erneut, bis die Wallet neu von der Node geladen hat.\n",
                        "La transacción no se pudo enviar o no se puede verificar. No vuelvas a enviar nada hasta que la billetera se haya recargado desde el nodo.\n",
                        "A transação não pôde ser enviada ou não pode ser verificada. Não envie nada de novo até a carteira recarregar a partir do nó.\n",
                        "Non è stato possibile inviare la transazione, oppure non si può verificare. Non inviare nulla di nuovo finché il portafoglio non si è ricaricato dal nodo.\n",
                        "Nie udało się wysłać transakcji albo nie da się tego zweryfikować. Nie wysyłaj niczego ponownie, dopóki portfel nie wczyta się na nowo z węzła.\n",
                        "La transaction n'a pas pu être envoyée, ou cela ne peut pas être vérifié. N'envoyez rien à nouveau tant que le portefeuille n'a pas été rechargé depuis le nœud.\n"
                    ) +
                        L("Zkontrolujte ji v Mempoolu.\nTXID: $txid\n\n", "Check it in Mempool.\nTXID: $txid\n\n", "Prüfe sie in Mempool.\nTXID: $txid\n\n", "Compruébalo en Mempool.\nTXID: $txid\n\n", "Confira no Mempool.\nTXID: $txid\n\n", "Controlla in Mempool.\nTXID: $txid\n\n", "Sprawdź w Mempool.\nTXID: $txid\n\n", "Vérifiez dans Mempool.\nTXID : $txid\n\n") +
                        serverSays(e.message)
                )
            }
        }
        markSent(txid)
        wallet.applyUnconfirmedTxs(listOf(UnconfirmedTx(tx, (System.currentTimeMillis() / 1000).toULong())))
        wallet.persist(persister)
        // Odeslání je potvrzené a transakce zapsaná v peněžence – pojistka už není potřeba.
        clearUnsure(spent)
        return txid
    }

    /** Jen pro testy (SendCheckTest): vloží transakci, jako by ji peněženka viděla v mempoolu – bez uzlu. */
    internal fun injectUnconfirmed(raw: ByteArray, sentByUs: Boolean = false) {
        if (sentByUs) markSent(org.bitcoindevkit.Transaction(raw).computeTxid().toString())
        wallet.applyUnconfirmedTxs(
            listOf(UnconfirmedTx(org.bitcoindevkit.Transaction(raw), (System.currentTimeMillis() / 1000).toULong()))
        )
        wallet.persist(persister)
    }

    /** Zná server naši transakci? Nestačí „nějaká odpověď“: vrácená data musí být právě tato transakce. */
    private fun isOwnTxKnown(txid: String): Boolean = try {
        org.bitcoindevkit.Transaction(withClient { it.transactionGetRaw(Txid.fromString(txid)) }).computeTxid()
            .toString().equals(txid, ignoreCase = true)
    } catch (_: Exception) { false }

    /**
     * Urychlení nepotvrzené odeslané transakce (Replace-By-Fee): stejná platba, vyšší poplatek.
     * Příjemce dostane stejnou částku, poplatek navíc se vezme z drobných (u „poslat vše“ z odesílané částky).
     */
    /** Důvod, proč urychlení nešlo sestavit jen z povolených mincí. */
    private class NotEnough(message: String) : IllegalArgumentException(message)

    /**
     * @param avoid mince jiné skupiny (KYC / bez KYC), které se na vyšší poplatek nemají přibírat. Když bez nich
     *  prostředky nestačí, sestaví se urychlení i s nimi a vrátí se v [PreparedBump.mixedInputIds] – aby na to šlo upozornit.
     */
    /** TXID transakcí, jejichž výstup utrácí jiná nepotvrzená transakce v peněžence. */
    private fun unconfirmedParents(all: List<org.bitcoindevkit.CanonicalTx> = wallet.transactions()): Set<String> =
        all.filter { it.chainPosition is ChainPosition.Unconfirmed }
            .flatMapTo(HashSet()) { ctx -> ctx.transaction.input().map { it.previousOutput.txid.toString() } }

    /**
     * [avoid]: mince, které se mají vynechat, pokud to jde (jiná skupina KYC) – když bez nich nestačí prostředky,
     * přiberou se a vrátí se v [PreparedBump.mixedInputIds] k výslovnému potvrzení.
     * [never]: mince, které se nepřiberou nikdy (blok neprošel ověřením). [strict]: nepřibírat vůbec nic z [avoid].
     */
    fun prepareBump(
        txid: String, feeRateSatVb: Long, avoid: Set<String> = emptySet(), strict: Boolean = false,
        never: Set<String> = emptySet(),
    ): PreparedBump {
        if (avoid.isEmpty() && never.isEmpty()) return buildBump(txid, feeRateSatVb)
        // BDK při urychlení neumí mince zakázat jinak než zmrazením:
        // dočasně je zmrazíme (bez uložení) a hned zase uvolníme.
        fun <T> withLocked(ids: Set<String>, block: () -> T): T {
            val temp = ids.map { OutPoint(Txid.fromString(it.substringBefore(':')), it.substringAfter(':').toUInt()) }
                .filter { !wallet.isOutpointLocked(it) }
            return try {
                temp.forEach { wallet.lockOutpoint(it) }
                block()
            } finally { temp.forEach { runCatching { wallet.unlockOutpoint(it) } } }
        }
        // Pojistka nezávislá na knihovně: hotová náhrada nesmí utrácet nic ze seznamu [never] (kontrola 18, N-5).
        fun PreparedBump.checked(): PreparedBump = also { b ->
            val used = b.psbt.extractTxUncheckedFeeRate().input().map { "${it.previousOutput.txid}:${it.previousOutput.vout}" }
            if (used.any { it in never }) throw IllegalArgumentException(BUMP_UNVERIFIED_ONLY)
        }
        val clean = try { withLocked(avoid + never) { buildBump(txid, feeRateSatVb) } } catch (e: NotEnough) { null }
        if (clean != null) return clean.checked()
        // Přísný režim (ruční výběr mincí): žádné přibírání zakázaných mincí, ani s varováním.
        if (strict) throw IllegalArgumentException(BUMP_NEEDS_COINS)
        val b = try { withLocked(never) { buildBump(txid, feeRateSatVb) } }
        catch (e: NotEnough) { if (never.isEmpty()) throw e else throw IllegalArgumentException(BUMP_UNVERIFIED_ONLY) }
        val used = b.psbt.extractTxUncheckedFeeRate().input()
            .map { "${it.previousOutput.txid}:${it.previousOutput.vout}" }
        return b.checked().copy(mixedInputIds = used.filter { it in avoid })
    }

    private fun buildBump(txid: String, feeRateSatVb: Long): PreparedBump {
        check(!watchOnly) { L("Sledovací peněženka nemůže odesílat.", "A watch-only wallet can't send.", "Eine Watch-only-Wallet kann nicht senden.", "Una billetera de solo lectura no puede enviar.", "Uma carteira somente leitura não pode enviar.", "Un portafoglio in sola lettura non può inviare.", "Portfel tylko do podglądu nie może wysyłać.", "Un portefeuille en lecture seule ne peut pas envoyer.") }
        require(feeRateSatVb in 1..500) { L("Poplatek musí být 1–500 sat/vB", "The fee must be 1–500 sat/vB", "Die Gebühr muss 1–500 sat/vB betragen", "La comisión debe ser de 1–500 sat/vB", "A taxa deve ser de 1–500 sat/vB", "La commissione deve essere 1–500 sat/vB", "Opłata musi wynosić 1–500 sat/vB", "Les frais doivent être de 1–500 sat/vB") }
        // Bezpečnost: náhradu podepíšeme jen za transakci, kterou jsme sami podepsali a odeslali. Jinak by stačilo,
        // aby server ukázal vymyšlenou „vaši“ nepotvrzenou platbu na cizí adresu,
        // a urychlení by ji podepsalo doopravdy.
        require(sentHere(txid)) { FOREIGN_BUMP }
        // Náhrada by ze sítě vyhodila i pozdější platbu, která utrácí drobné z této – a ta by tiše zanikla.
        require(txid !in unconfirmedParents()) { CHILD_BUMP }
        val id = Txid.fromString(txid)
        val old = wallet.txDetails(id) ?: throw IllegalArgumentException(
            L("Transakce v peněžence není.", "The transaction is not in the wallet.", "Die Transaktion ist nicht in der Wallet.", "La transacción no está en la billetera.", "A transação não está na carteira.", "La transazione non è nel portafoglio.", "Transakcji nie ma w portfelu.", "La transaction n'est pas dans le portefeuille.")
        )
        val psbt = try {
            BumpFeeTxBuilder(id, FeeRate.fromSatPerVb(feeRateSatVb.toULong())).finish(wallet)
        } catch (e: CreateTxException.FeeRateTooLow) {
            val req = Regex("\\d+").find(e.message.orEmpty())?.value?.toLongOrNull()
            val vb = req?.let { kotlin.math.ceil(it * 4 / 1000.0).toLong() }
            throw IllegalArgumentException(
                L("Nový poplatek je příliš nízký.", "The new fee is too low.", "Die neue Gebühr ist zu niedrig.", "La nueva comisión es demasiado baja.", "A nova taxa é baixa demais.", "La nuova commissione è troppo bassa.", "Nowa opłata jest za niska.", "Les nouveaux frais sont trop bas.") +
                    (vb?.let { L(" Musí být aspoň $it sat/vB.", " It must be at least $it sat/vB.", " Sie muss mindestens $it sat/vB betragen.", " Debe ser al menos $it sat/vB.", " Ela deve ser de pelo menos $it sat/vB.", " Deve essere almeno $it sat/vB.", " Musi wynosić co najmniej $it sat/vB.", " Ils doivent être d'au moins $it sat/vB.") } ?: "")
            )
        } catch (e: CreateTxException.FeeTooLow) {
            throw IllegalArgumentException(
                L("Nový poplatek je příliš nízký – zvyšte ho.", "The new fee is too low – raise it.", "Die neue Gebühr ist zu niedrig – erhöhe sie.", "La nueva comisión es demasiado baja: súbela.", "A nova taxa é baixa demais: aumente-a.", "La nuova commissione è troppo bassa – alzala.", "Nowa opłata jest za niska – podnieś ją.", "Les nouveaux frais sont trop bas – augmentez-les.")
            )
        } catch (e: CreateTxException.CoinSelection) {
            throw NotEnough(
                L(
                    "Na vyšší poplatek nemáte v peněžence dost prostředků.",
                    "There aren't enough funds in the wallet for a higher fee.",
                    "In der Wallet ist nicht genug Guthaben für eine höhere Gebühr.",
                    "No hay fondos suficientes en la billetera para una comisión más alta.",
                    "Não há fundos suficientes na carteira para uma taxa mais alta.",
                    "Nel portafoglio non ci sono fondi sufficienti per una commissione più alta.",
                    "W portfelu nie ma wystarczających środków na wyższą opłatę.",
                    "Les fonds du portefeuille ne suffisent pas pour des frais plus élevés."
                )
            )
        } catch (e: CreateTxException.InsufficientFunds) {
            throw NotEnough(
                L(
                    "Na vyšší poplatek nemáte v peněžence dost prostředků.",
                    "There aren't enough funds in the wallet for a higher fee.",
                    "In der Wallet ist nicht genug Guthaben für eine höhere Gebühr.",
                    "No hay fondos suficientes en la billetera para una comisión más alta.",
                    "Não há fundos suficientes na carteira para uma taxa mais alta.",
                    "Nel portafoglio non ci sono fondi sufficienti per una commissione più alta.",
                    "W portfelu nie ma wystarczających środków na wyższą opłatę.",
                    "Les fonds du portefeuille ne suffisent pas pour des frais plus élevés."
                )
            )
        } catch (e: CreateTxException) {
            throw IllegalArgumentException(
                L(
                    "Transakci nelze urychlit (${e::class.simpleName}). Možná už je potvrzená – obnovte peněženku.",
                    "The transaction can't be sped up (${e::class.simpleName}). Maybe it's already confirmed – refresh the wallet.",
                    "Die Transaktion lässt sich nicht beschleunigen (${e::class.simpleName}). Vielleicht ist sie schon bestätigt – aktualisiere die Wallet.",
                    "La transacción no se puede acelerar (${e::class.simpleName}). Quizá ya esté confirmada: actualiza la billetera.",
                    "A transação não pode ser acelerada (${e::class.simpleName}). Talvez ela já esteja confirmada: atualize a carteira.",
                    "La transazione non si può accelerare (${e::class.simpleName}). Forse è già confermata – aggiorna il portafoglio.",
                    "Transakcji nie można przyspieszyć (${e::class.simpleName}). Może jest już potwierdzona – odśwież portfel.",
                    "La transaction ne peut pas être accélérée (${e::class.simpleName}). Elle est peut-être déjà confirmée – actualisez le portefeuille."
                )
            )
        }
        val tx = psbt.extractTxUncheckedFeeRate()
        val foreign = tx.output().filter { !wallet.isMine(it.scriptPubkey) }
        val oldForeign = old.tx.output().filter { !wallet.isMine(it.scriptPubkey) }
        // Náhrada smí platit jen tam, kam platila původní transakce – žádná nová cizí adresa.
        val oldScripts = oldForeign.map { it.scriptPubkey.toBytes().toList() }.toSet()
        check(foreign.all { it.scriptPubkey.toBytes().toList() in oldScripts }) {
            L(
                "Náhrada by platila na jinou adresu než původní transakce – zastaveno.",
                "The replacement would pay a different address than the original transaction – stopped.",
                "Der Ersatz würde eine andere Adresse bezahlen als die ursprüngliche Transaktion – gestoppt.",
                "El reemplazo pagaría a una dirección distinta de la de la transacción original: detenido.",
                "A substituição pagaria um endereço diferente do da transação original: interrompido.",
                "La sostituzione pagherebbe un indirizzo diverso dalla transazione originale – interrotta.",
                "Zastąpienie zapłaciłoby na inny adres niż pierwotna transakcja – zatrzymano.",
                "Le remplacement paierait une autre adresse que la transaction d'origine – arrêté."
            )
        }
        val recipients = foreign.map { o ->
            (runCatching { Address.fromScript(o.scriptPubkey, NETWORK).toString() }
                .getOrDefault("?")) to o.value.toSat().toLong()
        }
        return PreparedBump(
            psbt, txid, old.fee?.toSat()?.toLong() ?: 0, psbt.fee().toLong(), feeRateSatVb,
            recipients.sumOf { it.second },
            recipients = recipients, oldRecipientSat = oldForeign.sumOf { it.value.toSat().toLong() },
        )
    }

    fun signAndBroadcastBump(b: PreparedBump, seed: String? = null): String {
        check(!watchOnly) { L("Sledovací peněženka nemůže podepisovat.", "A watch-only wallet can't sign.", "Eine Watch-only-Wallet kann nicht signieren.", "Una billetera de solo lectura no puede firmar.", "Uma carteira somente leitura não pode assinar.", "Un portafoglio in sola lettura non può firmare.", "Portfel tylko do podglądu nie może podpisywać.", "Un portefeuille en lecture seule ne peut pas signer.") }
        require(sentHere(b.oldTxid)) { FOREIGN_BUMP }
        signPsbt(b.psbt, seed)
        // Peněženka hned uvidí náhradu (původní transakce zmizí, nečeká se na další synchronizaci).
        return broadcastAndApply(b.psbt.extractTx())
    }

    /**
     * Odhady poplatků z vlastního uzlu (Bitcoin Core estimatesmartfee přes Electrum server).
     * Rychle = do 2 bloků (~20 min), Normálně = do 6 bloků (~1 h), Levně = do 144 bloků (~1 den).
     */
    /** Veřejné statistiky sítě ze serveru (hlavičky bloků, poplatky) – viz Network.kt. */
    fun networkStats(): NetworkStats = withClient { readNetworkStats(it) }

    fun feeEstimates(): FeeEstimates {
        fun est(blocks: Long): Long? = try {
            val btcPerKb = withClient { it.estimateFee(blocks.toULong()) }
            // Odhad posílá server: nesmysl (NaN, nekonečno) se zahodí a horní mez je stejná jako u ručního zadání.
            btcPerKbToSatVb(btcPerKb)?.coerceAtMost(500)
        } catch (e: Exception) { null }
        val slow = est(144) ?: 1
        val normal = maxOf(est(6) ?: slow, slow)
        val fast = maxOf(est(2) ?: normal, normal)
        return FeeEstimates(fast, normal, slow)
    }
}
