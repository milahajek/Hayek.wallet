package io.github.milahajek.hayek

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity

const val IDLE_LOCK_MS = 5 * 60_000L
/** Jak dlouho smí být odemčená appka na pozadí, než se sama zamkne. */
const val BACKGROUND_LOCK_MS = 30_000L

class MainActivity : FragmentActivity() {
    private val vm: WalletViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        Lang.init(this)
        super.onCreate(savedInstanceState)
        ClipGuard.init(this)
        // Žádné snímky obrazovky a žádný náhled v přepínači aplikací.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        // Cizí překryvná okna (falešná tlačítka přes appku) se nad peněženkou nezobrazí.
        if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { window.setHideOverlayWindows(true) }
        // Zhasnutí displeje = okamžité zamčení.
        androidx.core.content.ContextCompat.registerReceiver(
            this, screenOff, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        enableEdgeToEdge()
        setContent {
            val dark = when (vm.theme) {
                1 -> false
                2, 3 -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            val black = vm.theme == 3
            val scheme = if (black)
                // Černý režim: čistá černá (na AMOLED displeji body úplně zhasnou), plochy jen o kousek světlejší.
                darkColorScheme(
                    primary = HayekOrange, onPrimary = Color.Black,
                    background = Color.Black, surface = Color(0xFF0B0B0C),
                    surfaceVariant = Color(0xFF1C1D20), surfaceContainerHigh = Color(0xFF141416),
                )
            else if (dark)
                darkColorScheme(
                    primary = HayekOrange, onPrimary = Color.Black,
                    background = Color(0xFF0D0F14), surface = Color(0xFF171A21),
                    surfaceVariant = Color(0xFF232733), surfaceContainerHigh = Color(0xFF1E222B),
                )
            else lightColorScheme(
                primary = HayekOrange, onPrimary = Color.Black,
                background = Color(0xFFFCF8F3), surface = Color(0xFFFFFBF6),
                surfaceVariant = Color(0xFFF1E9DF), surfaceContainerHigh = Color(0xFFFFF8F0),
            )
            MaterialTheme(colorScheme = scheme) {
                HayekBackground(black) { GuardedClipboard(this@MainActivity) { App(vm, this@MainActivity) } }
            }
        }
    }

    // Zamčení při nečinnosti: když se 5 minut nikdo nedotkne obrazovky, peněženka se zamkne.
    private var lastTouch = SystemClock.elapsedRealtime()
    private val idleHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val idleCheck = object : Runnable {
        override fun run() {
            // Platí i při zakládání první peněženky: hody a slova nesmí zůstat na obrazovce bez dozoru.
            // Opisování 24 slov trvá a obrazovky se při něm nikdo nedotýká, proto má zakládání delší lhůtu.
            val limit = if (vm.isOpen) IDLE_LOCK_MS else 3 * IDLE_LOCK_MS
            if ((vm.isOpen || vm.inSecretSetup) && !vm.busy &&
                SystemClock.elapsedRealtime() - lastTouch > limit) vm.lockApp()
            idleHandler.postDelayed(this, 15_000)
        }
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean {
        lastTouch = SystemClock.elapsedRealtime()
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        lastTouch = SystemClock.elapsedRealtime()
        idleHandler.post(idleCheck)
        if (hasWindowFocus()) clipReturn()
    }

    override fun onPause() {
        super.onPause()
        idleHandler.removeCallbacks(idleCheck)
    }

    // Zamčení na pozadí: neodkládá se až na návrat do appky (seed by mezitím zůstal v paměti klidně hodiny).
    // 30 s rezervy kvůli výběru souboru, fotoaparátu a podobně, kdy appka na chvíli „odejde“ do jiné obrazovky.
    /** Výběr souboru (záloha, PSBT pro Coldcard) a podpis na Coldcardu trvají déle – tam je lhůta 5 minut. */
    private fun backgroundLimit() =
        if (vm.pickerOpen || (vm.watchOnly && vm.prepared != null)) 5 * 60_000L else BACKGROUND_LOCK_MS
    private val backgroundLock = Runnable { if ((vm.isOpen || vm.inSecretSetup) && !vm.busy) vm.lockApp() }
    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context?, i: android.content.Intent?) {
            // Rozpracovaný podpis na Coldcardu (sledovací peněženka, v telefonu nejsou klíče)
            // zhasnutí displeje nepřeruší.
            // „hasWallet && busy“: displej zhasl přímo během odemykání – peněženka ještě není otevřená, ale za
            // chvíli by byla (kontrola 22, nález 4). Zamčení zvýší počítadlo a rozběhnuté odemykání se zahodí.
            if ((vm.isOpen || vm.inSecretSetup || (vm.hasWallet && vm.busy)) &&
                !(vm.watchOnly && vm.prepared != null)) vm.lockApp()
        }
    }

    override fun onStop() {
        super.onStop()
        // Čas uložený ve ViewModelu přežije i otočení telefonu / změnu tmavého režimu (nové Activity).
        if (!isChangingConfigurations) {
            vm.backgroundSince = SystemClock.elapsedRealtime()
            idleHandler.removeCallbacks(backgroundLock)
            idleHandler.postDelayed(backgroundLock, backgroundLimit())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) clipReturn()
    }

    /**
     * Návrat do popředí: zkontroluje, jestli ve schránce nezůstala kopie z peněženky. Těsně po získání fokusu
     * Android čtení schránky ještě chvíli odmítá, proto pár krátkých pokusů. Naslepo se tu nemaže nikdy.
     */
    private fun clipReturn(attempt: Int = 0) {
        if (!vm.clearClipboard || !hasWindowFocus()) return
        if (ClipGuard.onForeground(this, lastTry = attempt >= 3)) idleHandler.postDelayed({ clipReturn(attempt + 1) }, 300)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOff) }
        idleHandler.removeCallbacks(backgroundLock)
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        idleHandler.removeCallbacks(backgroundLock)
        // Po 30 s na pozadí se peněženka zamkne.
        val since = vm.backgroundSince
        val away = if (since != 0L) SystemClock.elapsedRealtime() - since else 0L
        val limit = backgroundLimit(); vm.pickerOpen = false
        if ((vm.isOpen && away > limit) || (!vm.isOpen && vm.inSecretSetup && away > 600_000)) vm.lockApp()
        vm.backgroundSince = 0L
    }
}

fun FragmentActivity.auth(vm: WalletViewModel, title: String, strong: Boolean = false, ok: () -> Unit) {
    if (!canAuthenticate(this)) {
        vm.message = L(
            "Nejdřív si v telefonu nastavte zámek obrazovky (PIN nebo otisk prstu). Bez něj peněženka nemůže bezpečně uložit klíče.",
            "First set a screen lock on your phone (PIN or fingerprint). Without it the wallet can't store the keys securely.",
            "Richte zuerst eine Bildschirmsperre auf deinem Telefon ein (PIN oder Fingerabdruck). Ohne sie kann die Wallet die Schlüssel nicht sicher speichern.",
            "Primero configura un bloqueo de pantalla en tu teléfono (PIN o huella). Sin él la billetera no puede guardar las claves de forma segura.",
            "Primeiro configure um bloqueio de tela no telefone (PIN ou impressão digital). Sem ele a carteira não consegue guardar as chaves com segurança.",
            "Imposta prima un blocco schermo sul telefono (PIN o impronta). Senza di esso il portafoglio non può conservare le chiavi in modo sicuro.",
            "Najpierw ustaw blokadę ekranu telefonu (PIN lub odcisk palca). Bez niej portfel nie może bezpiecznie przechowywać kluczy.",
            "Définissez d'abord un verrouillage d'écran sur votre téléphone (PIN ou empreinte). Sans lui, le portefeuille ne peut pas conserver les clés de façon sûre."
        )
        return
    }
    // Otisky se změnily, nebo úplně zmizely (peněženka přitom otiskem chráněná byla):
    // obojí jde udělat jen se znalostí PINu.
    val tampered = if (hasStrongBiometric(this)) vm.store.fingerprintsChanged() else vm.store.bioSeen()
    if (strong && tampered) {
        // Než otisku (nebo samotnému PINu) znovu uvěříme, ověříme slova ze zálohy.
        startFingerprintCheck(vm) {
            authenticate(this, title, strong, ok) { err ->
                vm.message = L("Ověření se nezdařilo: $err", "Verification failed: $err", "Prüfung fehlgeschlagen: $err", "La verificación ha fallado: $err", "A verificação falhou: $err", "Verifica non riuscita: $err", "Weryfikacja nie powiodła się: $err", "Vérification échouée : $err")
            }
        }
        return
    }
    authenticate(this, title, strong, ok) { err ->
        vm.message = L("Ověření se nezdařilo: $err", "Verification failed: $err", "Prüfung fehlgeschlagen: $err", "La verificación ha fallado: $err", "A verificação falhou: $err", "Verifica non riuscita: $err", "Weryfikacja nie powiodła się: $err", "Vérification échouée : $err")
    }
}

private fun failed(err: String) = L("Ověření se nezdařilo: $err", "Verification failed: $err", "Prüfung fehlgeschlagen: $err", "La verificación ha fallado: $err", "A verificação falhou: $err", "Verifica non riuscita: $err", "Weryfikacja nie powiodła się: $err", "Vérification échouée : $err")

private fun sealProblem(e: Exception): String =
    if (e is KeyLostException || e is android.security.keystore.KeyPermanentlyInvalidatedException)
        L(
            "Klíč ke slovům v čipu telefonu už neplatí (obvykle po zrušení zámku obrazovky). Slova v telefonu nejdou přečíst – peněženku odeberte v ⚙ Nastavení a obnovte ji ze svých slov. Peníze jsou v pořádku.",
            "The key to the words in the phone's chip is no longer valid (usually after the screen lock was removed). The words can't be read on this phone – remove the wallet in ⚙ Settings and restore it from your words. Your money is safe.",
            "Der Schlüssel zu den Wörtern im Chip des Telefons ist nicht mehr gültig (meist nach dem Entfernen der Bildschirmsperre). Die Wörter lassen sich auf diesem Telefon nicht mehr lesen – entferne die Wallet unter ⚙ Einstellungen und stelle sie aus deinen Wörtern wieder her. Dein Geld ist sicher.",
            "La clave de las palabras en el chip del teléfono ya no es válida (normalmente tras quitar el bloqueo de pantalla). Las palabras no se pueden leer en este teléfono: elimina la billetera en ⚙ Ajustes y restáurala con tus palabras. Tu dinero está a salvo.",
            "A chave das palavras no chip do telefone não é mais válida (normalmente depois que o bloqueio de tela foi removido). As palavras não podem ser lidas neste telefone: remova a carteira em ⚙ Configurações e restaure-a com as suas palavras. Seu dinheiro está seguro.",
            "La chiave delle parole nel chip del telefono non è più valida (di solito dopo aver rimosso il blocco schermo). Le parole non si possono leggere su questo telefono – rimuovi il portafoglio in ⚙ Impostazioni e ripristinalo dalle tue parole. Il tuo denaro è al sicuro.",
            "Klucz do słów w chipie telefonu stracił ważność (zwykle po usunięciu blokady ekranu). Słów nie da się odczytać w tym telefonie – usuń portfel w ⚙ Ustawieniach i odtwórz go ze swoich słów. Twoje pieniądze są bezpieczne.",
            "La clé des mots dans la puce du téléphone n'est plus valide (généralement après la suppression du verrouillage d'écran). Les mots ne peuvent pas être lus sur ce téléphone – supprimez le portefeuille dans ⚙ Réglages et restaurez-le à partir de vos mots. Votre argent est en sécurité."
        )
    else failed(e.message ?: e.javaClass.simpleName)

/** Kontrola slov po změně otisků. U zapečetěné peněženky se slova pro kontrolu nejdřív rozšifrují (čip to dovolí i PINem). */
private fun FragmentActivity.startFingerprintCheck(vm: WalletViewModel, next: () -> Unit) {
    val id = vm.checkWalletId
    if (id != null && vm.isSealed(id)) unseal(
        vm, L("Kontrola po změně otisků", "Check after a fingerprint change", "Kontrolle nach Änderung der Fingerabdrücke", "Comprobación tras un cambio de huella", "Verificação após mudança de impressão digital", "Verifica dopo il cambio dell'impronta", "Sprawdzenie po zmianie odcisku palca", "Vérification après un changement d'empreinte"), strong = false, listOf(id)
    ) { m ->
        vm.checkSeedTemp = m[id]?.let { Passphrase.words(it) }
        vm.fingerprintCheck = next
    } else vm.fingerprintCheck = next
}

/** Jedno ověření = jedno rozbalení klíče: vrátí slova žádaných zapečetěných peněženek. */
private fun FragmentActivity.unseal(
    vm: WalletViewModel, title: String, strong: Boolean, ids: List<String>, ok: (Map<String, String>) -> Unit
) {
    val cipher = try { vm.store.unwrapCipher() } catch (e: Exception) { vm.message = sealProblem(e); return }
    authenticateCrypto(this, title, strong, cipher,
        onOk = { c -> try { ok(vm.unsealSeeds(c, ids)) } catch (e: Exception) { vm.message = sealProblem(e) } },
        onFail = { vm.message = failed(it) })
}

/**
 * Akce, která potřebuje slova zobrazené peněženky (podpis platby, zobrazení slov). Vždy jen otiskem (má-li ho telefon).
 * Zapečetěná peněženka: slova vydá čip až po ověření a [block] je dostane jen pro tuto jednu akci.
 * Peněženka uložená postaru: [block] dostane null (slova má peněženka v paměti sama).
 */
fun FragmentActivity.withSeed(vm: WalletViewModel, title: String, block: (String?) -> Unit) {
    val id = vm.activeId
    if (!vm.isSealed(id)) { auth(vm, title, strong = true) { block(null) }; return }
    if (!canAuthenticate(this)) {
        vm.message = L(
            "Nejdřív si v telefonu nastavte zámek obrazovky (PIN nebo otisk prstu). Bez něj peněženka nemůže bezpečně uložit klíče.",
            "First set a screen lock on your phone (PIN or fingerprint). Without it the wallet can't store the keys securely.",
            "Richte zuerst eine Bildschirmsperre auf deinem Telefon ein (PIN oder Fingerabdruck). Ohne sie kann die Wallet die Schlüssel nicht sicher speichern.",
            "Primero configura un bloqueo de pantalla en tu teléfono (PIN o huella). Sin él la billetera no puede guardar las claves de forma segura.",
            "Primeiro configure um bloqueio de tela no telefone (PIN ou impressão digital). Sem ele a carteira não consegue guardar as chaves com segurança.",
            "Imposta prima un blocco schermo sul telefono (PIN o impronta). Senza di esso il portafoglio non può conservare le chiavi in modo sicuro.",
            "Najpierw ustaw blokadę ekranu telefonu (PIN lub odcisk palca). Bez niej portfel nie może bezpiecznie przechowywać kluczy.",
            "Définissez d'abord un verrouillage d'écran sur votre téléphone (PIN ou empreinte). Sans lui, le portefeuille ne peut pas conserver les clés de façon sûre."
        )
        return
    }
    val go = { unseal(vm, title, strong = true, listOf(id)) { m -> block(m[id] ?: error("seed")) } }
    val tampered = if (hasStrongBiometric(this)) vm.store.fingerprintsChanged() else vm.store.bioSeen()
    if (tampered) startFingerprintCheck(vm) { go() } else go()
}

/**
 * Zapne ochranu slov čipem: slova se zapečetí klíčem, který jde použít jen přímo při ověření.
 * Poprvé dvě ověření (zabalení klíče a hned kontrola, že jde rozbalit – teprve pak se starý záznam smaže), příště jedno.
 */
fun FragmentActivity.sealWallets(vm: WalletViewModel) {
    val fail = { err: String -> vm.sealFailed(err) }
    try {
        if (vm.store.hasDek()) {
            authenticateCrypto(
                this, L("Zamknout slova do čipu", "Lock the words in the chip", "Wörter im Chip einschließen", "Bloquear las palabras en el chip", "Trancar as palavras no chip", "Blocca le parole nel chip", "Zablokuj słowa w chipie", "Verrouiller les mots dans la puce"), true, vm.store.unwrapCipher(),
                onOk = { c ->
                    try {
                        vm.finishSeal(vm.store.unwrapDek(c), promote = false)
                    } catch (e: Exception) {
                        fail(e.message ?: e.javaClass.simpleName)
                    }
                },
                onFail = fail
            )
            return
        }
        val dek = SealBox.newKey()
        authenticateCrypto(
            this, L("Zamknout slova do čipu (1/2)", "Lock the words in the chip (1/2)", "Wörter im Chip einschließen (1/2)", "Bloquear las palabras en el chip (1/2)", "Trancar as palavras no chip (1/2)", "Blocca le parole nel chip (1/2)", "Zablokuj słowa w chipie (1/2)", "Verrouiller les mots dans la puce (1/2)"), true, vm.store.wrapCipher(),
            onOk = { c1 ->
            try {
                vm.store.storePendingDek(c1, dek)
                val c2 = vm.store.unwrapCipher(pending = true)
                // Druhý dialog až poté, co první zmizí.
                android.os.Handler(mainLooper).postDelayed({
                    authenticateCrypto(
                        this, L("Kontrola zámku (2/2)", "Checking the lock (2/2)", "Kontrolle des Schlosses (2/2)", "Comprobando el bloqueo (2/2)", "Conferindo a tranca (2/2)", "Verifica del blocco (2/2)", "Sprawdzanie blokady (2/2)", "Vérification du verrouillage (2/2)"), true, c2,
                        onOk = { c ->
                        try {
                            check(vm.store.unwrapDek(c, pending = true).contentEquals(dek)) { "round trip" }
                            vm.finishSeal(dek, promote = true)
                        } catch (e: Exception) { dek.fill(0); fail(e.message ?: e.javaClass.simpleName) }
                    }, onFail = { dek.fill(0); fail(it) })
                }, 500)
            } catch (e: Exception) { dek.fill(0); fail(e.message ?: e.javaClass.simpleName) }
        }, onFail = { dek.fill(0); fail(it) })
    } catch (e: Exception) { fail(e.message ?: e.javaClass.simpleName) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: WalletViewModel, act: FragmentActivity) {
    val ctx = LocalContext.current
    val screen = vm.screen
    // Zákaz snímků obrazovky: vždy na obrazovkách se slovy a klíči, jinde podle volby uživatele.
    val protect = vm.screenProtected
    // Zapíná se hned, vypíná až po doběhnutí přechodu: odcházející obrazovka se slovy je ještě zlomek sekundy vidět
    // a ochrana při tom nesmí chybět (kontrola 24, nález K).
    SideEffect { if (protect) act.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    LaunchedEffect(protect) {
        if (!protect) { kotlinx.coroutines.delay(600); act.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val inWallet = listOf(Screen.Receive, Screen.Send, Screen.Seed, Screen.Settings, Screen.Coins, Screen.Export,
        Screen.Lightning, Screen.LnPay, Screen.LnReceive, Screen.LnSetup)
    val setup = screen == Screen.Dice || screen == Screen.Restore || screen == Screen.WatchImport ||
        screen is Screen.ShowSeed || screen is Screen.Verify

    fun back() {
        when {
            screen is Screen.Intro -> vm.finishIntro(screen.back)
            screen == Screen.Welcome && vm.adding -> vm.cancelAddWallet()
            screen == Screen.Coins -> vm.screen = vm.coinsReturn
            screen is Screen.History -> vm.screen = Screen.Home
            screen == Screen.Network -> vm.screen = vm.networkReturn
            screen == Screen.Export || screen == Screen.Seed || screen == Screen.LnSetup -> {
                vm.hideSeed()
                vm.screen = Screen.Settings
            }
            screen == Screen.LnPay || screen == Screen.LnReceive -> vm.openLightning()
            screen in inWallet -> {
                vm.hideSeed()
                vm.screen = if (vm.isOpen) Screen.Home else if (vm.hasWallet) Screen.Locked else Screen.Welcome
            }
            screen is Screen.Verify -> vm.screen = Screen.ShowSeed(screen.words)
            screen == Screen.ServerSetup -> vm.skipServerSetup()
            setup -> vm.screen = Screen.Welcome
        }
    }
    if (screen in inWallet || screen is Screen.History || screen == Screen.Network || setup || screen is Screen.Intro ||
        screen == Screen.ServerSetup || (screen == Screen.Welcome && vm.adding)) BackHandler { back() }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = {
                    // Klepnutí na název aplikace otevře průvodce „proč a jak“ (návrat na stejné místo).
                    Column(
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .clickable(
                                // Z kroků se slovy nebo hody se průvodce neotevírá (nesl by je s sebou).
                                enabled = screen !is Screen.Intro && !vm.inSecretSetup,
                                onClickLabel = L("O aplikaci", "About the app", "Über die App", "Acerca de la app", "Sobre o app", "Informazioni sull'app", "O aplikacji", "À propos de l'appli")
                            ) { vm.openIntro() }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Logo a název v jedné rovině, stav připojení vycentrovaný pod nimi.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Kde je velké logo uprostřed obrazovky (průvodce, úvod, zámek), malé v liště nedáváme.
                            if (screen !is Screen.Intro && screen != Screen.Welcome && screen != Screen.Locked) {
                                Image(painterResource(R.drawable.ic_logo), "Logo Hayek Wallet", Modifier.size(24.dp))
                                Spacer(Modifier.width(7.dp))
                            }
                            Text(buildAnnotatedString {
                                withStyle(SpanStyle(color = HayekOrange, fontWeight = FontWeight.ExtraBold)) {
                                    append("Hayek")
                                }
                                withStyle(SpanStyle(fontWeight = FontWeight.Light)) { append(" Wallet") }
                            })
                        }
                        val wName = if (vm.wallets.size > 1 && vm.isOpen && screen != Screen.Welcome) vm.activeWallet
                            ?.let { vm.walletName(it) + " · " } ?: "" else ""
                        // Veřejný server vidí adresy a zůstatek – proto se odlišuje od vlastního uzlu i barvou.
                        // Nešifrované tcp:// se nedá ověřit – ani zelená barva, ani „váš uzel“.
                        val public = isPublicServer(vm.serverUrl) || vm.serverUrl.startsWith("tcp://")
                        val sub = wName + when (vm.connected) {
                            true -> if (vm.serverUrl.startsWith("tcp://")) L(
                                "● připojeno nešifrovaně (tcp)",
                                "● connected unencrypted (tcp)",
                                "● unverschlüsselt verbunden (tcp)",
                                "● conectado sin cifrar (tcp)",
                                "● conectado sem criptografia (tcp)",
                                "● connesso senza cifratura (tcp)",
                                "● połączono bez szyfrowania (tcp)",
                                "● connecté sans chiffrement (tcp)"
                            )
                                else if (public) L("● připojeno k veřejnému serveru", "● connected to a public server", "● mit einem öffentlichen Server verbunden", "● conectado a un servidor público", "● conectado a um servidor público", "● connesso a un server pubblico", "● połączono z serwerem publicznym", "● connecté à un serveur public")
                                else L("● připojeno k vašemu uzlu", "● connected to your node", "● mit deiner Node verbunden", "● conectado a tu nodo", "● conectado ao seu nó", "● connesso al tuo nodo", "● połączono z twoim węzłem", "● connecté à votre nœud")
                            false -> if (public) L("● veřejný server nedostupný", "● public server unreachable", "● öffentlicher Server nicht erreichbar", "● servidor público inaccesible", "● servidor público inacessível", "● server pubblico irraggiungibile", "● serwer publiczny nieosiągalny", "● serveur public injoignable")
                                else L("● uzel nedostupný", "● node unreachable", "● Node nicht erreichbar", "● nodo inaccesible", "● nó inacessível", "● nodo irraggiungibile", "● węzeł nieosiągalny", "● nœud injoignable")
                            null -> L("Bitcoin mainnet · skutečné peníze", "Bitcoin mainnet · real money", "Bitcoin Mainnet · echtes Geld", "Bitcoin mainnet · dinero real", "Bitcoin mainnet · dinheiro de verdade", "Bitcoin mainnet · denaro reale", "Bitcoin mainnet · prawdziwe pieniądze", "Bitcoin mainnet · argent réel")
                        } + if (vm.watchOnly && wName.isEmpty()) L(" · jen sledování", " · watch-only", " · Watch-only", " · solo lectura", " · somente leitura", " · solo lettura", " · tylko podgląd", " · lecture seule") else ""
                        // Klepnutím na stav připojení se otevře Stav sítě (jen v odemčené peněžence).
                        val canOpenNet = vm.isOpen && vm.connected != null && !setup && screen != Screen.Locked &&
                            screen != Screen.Network
                        Text(sub + if (canOpenNet) " ›" else "", fontSize = 12.sp, color = when (vm.connected) {
                            true -> if (public) HayekOrange else Color(0xFF2E9E4F)
                            false -> MaterialTheme.colorScheme.error
                            null -> HayekOrange
                        }, modifier = if (canOpenNet) Modifier.clickable { vm.openNetwork() } else Modifier)
                    }
                },
                navigationIcon = {
                    if (screen in inWallet || screen is Screen.History || screen == Screen.Network ||
                        setup) IconButton(onClick = { back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, L("Zpět", "Back", "Zurück", "Atrás", "Voltar", "Indietro", "Wstecz", "Retour"))
                    }
                },
                actions = {
                    if (screen == Screen.Home) {
                        IconButton(onClick = { vm.screen = Screen.Settings }) {
                            BadgedBox(badge = { if (vm.labelChanges > 0) Badge(containerColor = HayekOrange) }) {
                                Icon(
                                    Icons.Default.Settings,
                                    if (vm.labelChanges > 0) L(
                                        "Nastavení – štítky nejsou zálohované",
                                        "Settings – labels not backed up",
                                        "Einstellungen – Labels nicht gesichert",
                                        "Ajustes: etiquetas sin copia de seguridad",
                                        "Configurações: etiquetas sem backup",
                                        "Impostazioni – etichette senza backup",
                                        "Ustawienia – etykiety bez kopii",
                                        "Réglages – étiquettes non sauvegardées"
                                    ) else L("Nastavení", "Settings", "Einstellungen", "Ajustes", "Configurações", "Impostazioni", "Ustawienia", "Réglages")
                                )
                            }
                        }
                    }
                    if (screen == Screen.Welcome) {
                        IconButton(onClick = { vm.screen = Screen.Settings }) {
                            Icon(Icons.Default.Settings, L("Nastavení", "Settings", "Einstellungen", "Ajustes", "Configurações", "Impostazioni", "Ustawienia", "Réglages"))
                        }
                    }
                }
            )
        }
    ) { pad ->
        ScreenArea(pad) {
            ScreenTransition(screen) { s ->
            when (s) {
                Screen.Locked -> LockedScreen(vm, act)
                Screen.Welcome -> WelcomeScreen(vm)
                Screen.ServerSetup -> ServerSetupScreen(vm)
                is Screen.Intro -> IntroScreen(vm, s.back)
                Screen.Dice -> DiceScreen(vm)
                is Screen.ShowSeed -> IncognitoKeyboard { ShowSeedScreen(s.words, vm) }
                is Screen.Verify -> IncognitoKeyboard { VerifyScreen(s, vm, act) }
                Screen.Restore -> IncognitoKeyboard { RestoreScreen(vm, act) }
                Screen.WatchImport -> IncognitoKeyboard { WatchImportScreen(vm, act) }
                Screen.Coins -> CoinsScreen(vm)
                Screen.Export -> ExportScreen(vm)
                Screen.Home -> HomeScreen(vm, act)
                Screen.Receive -> ReceiveScreen(vm)
                Screen.Send -> SendScreen(vm, act)
                Screen.Settings -> SettingsScreen(vm, act)
                Screen.Lightning -> LightningScreen(vm)
                Screen.LnPay -> LnPayScreen(vm, act)
                Screen.LnReceive -> LnReceiveScreen(vm)
                Screen.LnSetup -> IncognitoKeyboard { LnSetupScreen(vm, act) }
                Screen.Seed -> SeedScreen(vm, act)
                is Screen.History -> HistoryScreen(vm, act, s.filter)
                Screen.Network -> NetworkScreen(vm)
            }
            }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }

    // Při opisování slov a házení kostkou nesmí displej zhasnout (a peněženka mezitím zahodit rozpracované založení).
    val view = androidx.compose.ui.platform.LocalView.current
    val keepOn = vm.inSecretSetup
    DisposableEffect(keepOn) { view.keepScreenOn = keepOn; onDispose { view.keepScreenOn = false } }

    vm.fingerprintCheck?.let { FingerprintCheckDialog(vm, act) }
    if (vm.sealPending && vm.message == null && vm.success == null && vm.fingerprintCheck == null &&
        vm.pinNotice == null && vm.screen == Screen.Home) SealOfferDialog(vm, act)

    if (vm.message == null && vm.success == null && vm.fingerprintCheck == null) vm.pinNotice?.let { (hostPort, fp) ->
        PinNoticeDialog(vm, hostPort, fp)
    }

    vm.success?.let { SuccessOverlay(it) { vm.success = null } }

    if (vm.success == null) vm.message?.let { msg ->
        // Jen skutečné TXID (64 hex znaků) – za ním v hlášce může být text chyby ze serveru, ten do odkazu nesmí.
        val txid = Regex("TXID: ([0-9a-fA-F]{64})").find(msg)?.groupValues?.get(1).orEmpty()
        AlertDialog(
            onDismissRequest = { vm.message = null },
            confirmButton = { TextButton(onClick = { vm.message = null }) { Text("OK") } },
            dismissButton = when {
                vm.explorerOffShown && msg == explorerOffMessage() -> {
                    { TextButton(onClick = { vm.requestExplorerSettings() }) { Text(L("Otevřít nastavení", "Open settings", "Einstellungen öffnen", "Abrir ajustes", "Abrir configurações", "Apri impostazioni", "Otwórz ustawienia", "Ouvrir les réglages")) } }
                }
                txid.isNotEmpty() -> {
                    {
                        TextButton(onClick = { openTx(ctx, vm, vm.txLink(txid)) }) {
                            Text(L("Zobrazit v Mempoolu", "Show in Mempool", "In Mempool anzeigen", "Ver en Mempool", "Ver no Mempool", "Mostra in Mempool", "Pokaż w Mempool", "Afficher dans Mempool"))
                        }
                    }
                }
                isDiagnosticsText(msg) -> {
                    { TextButton(onClick = { copy(ctx, msg) }) { Text(L("Kopírovat", "Copy", "Kopieren", "Copiar", "Copiar", "Copia", "Kopiuj", "Copier")) } }
                }
                else -> null
            },
            text = {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                        Text(
                            msg,
                            fontSize = if (isDiagnosticsText(msg)) 13.sp else 14.sp
                        )
                    }
                }
            }
        )
    }
}

/**
 * Kopírování přes podržení textu („Kopírovat“ v nabídce výběru) jde přes [copy], aby i takový zápis nesl
 * naši značku a při zamčení se smazal.
 */
@Suppress("DEPRECATION")
@Composable
private fun GuardedClipboard(ctx: android.content.Context, content: @Composable () -> Unit) {
    val baseOld = androidx.compose.ui.platform.LocalClipboardManager.current
    val baseNew = androidx.compose.ui.platform.LocalClipboard.current
    val old = androidx.compose.runtime.remember(baseOld) {
        object : androidx.compose.ui.platform.ClipboardManager by baseOld {
            override fun setText(annotatedString: androidx.compose.ui.text.AnnotatedString) = copy(ctx, annotatedString.text)
        }
    }
    val new = androidx.compose.runtime.remember(baseNew) {
        object : androidx.compose.ui.platform.Clipboard by baseNew {
            override suspend fun setClipEntry(clipEntry: androidx.compose.ui.platform.ClipEntry?) {
                val text = clipEntry?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
                if (text != null) copy(ctx, text) else baseNew.setClipEntry(clipEntry)
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalClipboardManager provides old,
        androidx.compose.ui.platform.LocalClipboard provides new,
    ) { content() }
}

/**
 * Plocha obrazovek pod horní lištou. Kvůli enableEdgeToEdge() Android okno při otevření klávesnice nezmenší
 * (adjustResize v manifestu se pak neuplatní), takže klávesnice by překryla spodek obrazovky – třeba pole
 * „Vlastní poplatek“ nebo částku. imePadding() plochu o klávesnici zmenší a rolovací obrazovky pak zaměřené
 * pole samy posunou nad ni. consumeWindowInsets(pad): spodní systémová lišta se neodečte dvakrát.
 */
@Composable
fun ScreenArea(pad: PaddingValues, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize(), content = content)
}
