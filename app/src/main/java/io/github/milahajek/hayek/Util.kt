package io.github.milahajek.hayek

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.util.Locale

/** Částka v satoshi s oddělovači tisíců podle jazyka (1 234 567 sat / 1,234,567 sat). */
fun formatSat(sat: Long): String =
    String.format(Lang.locale, "%,d sat", sat)
fun formatBtc(sat: Long): String = String.format(Locale.US, "%.8f BTC", sat / 100_000_000.0)

fun qrBitmap(text: String, size: Int = 640): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val px = IntArray(size * size) { i ->
        if (m[i % size, i / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
}

/** Hláška, když není nastavený vlastní Mempool. Dialog zpráv podle ní pozná, že má nabídnout „Otevřít nastavení“. */
fun explorerOffMessage(): String = L(
    "Odkazy na transakce jsou vypnuté. Adresu Mempoolu nastavíte v ⚙ Nastavení.",
    "Transaction links are off. Set the Mempool address in ⚙ Settings.",
    "Transaktionslinks sind aus. Stelle die Mempool-Adresse unter ⚙ Einstellungen ein.",
    "Los enlaces de transacciones están desactivados. Configura la dirección de Mempool en ⚙ Ajustes.",
    "Os links de transações estão desativados. Defina o endereço do Mempool em ⚙ Configurações.",
    "I link alle transazioni sono disattivati. Imposta l'indirizzo di Mempool in ⚙ Impostazioni.",
    "Linki do transakcji są wyłączone. Ustaw adres Mempool w ⚙ Ustawieniach.",
    "Les liens des transactions sont désactivés. Définissez l'adresse de Mempool dans ⚙ Réglages."
)

fun openTx(ctx: Context, vm: WalletViewModel, link: String?) {
    if (link == null) vm.showExplorerOff()
    else openUrl(ctx, link)
}

/** Otevře webovou adresu v prohlížeči. Jen http(s) – jiné schéma (tel:, intent:, file:…) by spustilo cizí akci. */
fun openUrl(ctx: Context, url: String) {
    val u = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return
    if (u.scheme?.lowercase() !in setOf("http", "https") || u.host.isNullOrBlank()) return
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {}
}

/** Adresa průzkumníku bloků je v pořádku jen jako http(s)://host… */
fun isWebUrl(url: String): Boolean = runCatching { Uri.parse(url.trim()) }.getOrNull()
    ?.let { it.scheme?.lowercase() in setOf("http", "https") && !it.host.isNullOrBlank() } == true

/**
 * Hlídá, co aplikace naposledy zkopírovala do schránky, aby to při zamčení zase zmizelo.
 *
 * Každý zápis nese v popisu náhodnou značku a štítek, podle kterých ho poznáme; teprve když chybí obojí,
 * porovná se i text (některé telefony si schránku ukládají po svém). Pravidla, ověřená na Galaxy S10 (12/2026):
 *  1. Při zamčení se maže vždy. Aplikace v tu chvíli většinou už není v popředí a Android jí schránku
 *     nedovolí přečíst – maže se tedy naslepo (zápis povolený je).
 *  2. Po návratu do popředí se už NASLEPO NEMAŽE: uživatel si mezitím mohl jinde zkopírovat třeba adresu
 *     příjemce. Počká se, až má okno fokus a schránku jde číst; náš text se smaže, cizí zůstane.
 *  3. Na disk se ukládá jen náhodná značka (nikdy zkopírovaný text), aby schránku po sobě uklidil i nový
 *     proces, když systém nebo uživatel aplikaci ukončí dřív, než se stihla zamknout.
 */
object ClipGuard {
    const val ID_KEY = "io.github.milahajek.hayek.CLIP_ID"
    const val LABEL = "Hayek Wallet"
    private const val KEEP_MS = 24 * 60 * 60 * 1000L     // starší uloženou značku už neřešit
    @Volatile private var id: String? = null
    @Volatile private var text: String? = null            // jen v paměti, pro porovnání
    /** Čeká se na návrat do popředí, kde se ověří, jestli ve schránce nezůstal náš text. */
    @Volatile var pending = false
        private set
    private var prefs: android.content.SharedPreferences? = null

    /** Volat při startu aplikace: načte značku, kterou po sobě nechal předchozí (ukončený) proces. */
    fun init(ctx: Context) {
        if (prefs != null) return
        val app = ctx.applicationContext
        runCatching { app.deleteSharedPreferences("clipdiag") }   // zbytek po zkušebních verzích 1.29.7–1.29.12
        val p = app.getSharedPreferences("clipguard", Context.MODE_PRIVATE)
        prefs = p
        val saved = p.getString("id", null) ?: return
        if (System.currentTimeMillis() - p.getLong("at", 0L) > KEEP_MS) { p.edit().clear().apply(); return }
        if (id == null) { id = saved; pending = true }
    }

    /** Zapamatuje si novou kopii a vrátí její náhodnou značku (z textu se nepočítá). */
    fun remember(copied: String): String = java.util.UUID.randomUUID().toString().also {
        id = it; text = copied; pending = false
        prefs?.edit()?.putString("id", it)?.putLong("at", System.currentTimeMillis())?.commit()
    }

    private fun forget() { id = null; text = null; pending = false; prefs?.edit()?.clear()?.apply() }

    /** Jen pro testy: vrátí hlídač do výchozího stavu. */
    internal fun resetForTest() { forget(); prefs = null }
    /** Jen pro testy: napodobí ukončení procesu – paměť zmizí, uložená značka zůstane. */
    internal fun killForTest() { id = null; text = null; pending = false; prefs = null }

    /** Je ve schránce náš zápis? null = nejde zjistit (okno nemá fokus), nebo je schránka prázdná. */
    private fun isOurs(cm: ClipboardManager): Boolean? {
        val desc = runCatching { cm.primaryClipDescription }.getOrNull() ?: return null
        if (desc.extras?.getString(ID_KEY) == id) return true
        if (desc.label?.toString() == LABEL) return true
        return runCatching { cm.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()?.let { text != null && it == text } ?: false
    }

    /** Při zamčení (a po minutě u citlivé kopie): smaže schránku, pokud v ní není prokazatelně cizí obsah. */
    fun clearIfOurs(ctx: Context): Boolean {
        if (id == null) return false
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return clearIfOurs(isOurs(cm)) { wipe(cm) }
    }

    internal fun clearIfOurs(ours: Boolean?, clear: () -> Unit): Boolean {
        if (id == null) return false
        if (ours == null) { clear(); pending = true; return true }   // nejde zkontrolovat → naslepo, ověří se po návratu
        forget()
        if (!ours) return false
        clear()
        return true
    }

    /** Smazání dvěma způsoby: některé telefony na samotné clearPrimaryClip nereagují. */
    private fun wipe(cm: ClipboardManager) {
        runCatching { cm.setPrimaryClip(ClipData.newPlainText("", "")) }
        runCatching { cm.clearPrimaryClip() }
    }

    /**
     * Volat, když okno aplikace dostane fokus. Vrací true, když schránku ještě nešlo přečíst a má se to
     * za chvíli zkusit znovu. [lastTry]: poslední pokus – co nejde přečíst ani teď, je prázdná schránka.
     */
    fun onForeground(ctx: Context, lastTry: Boolean = false): Boolean {
        if (id == null) return false
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return onForeground(isOurs(cm), lastTry) { wipe(cm) }
    }

    internal fun onForeground(ours: Boolean?, lastTry: Boolean, clear: () -> Unit): Boolean {
        if (id == null) return false
        when (ours) {
            null -> { if (!pending) return false; if (!lastTry) return true; forget() }   // prázdná: hotovo
            false -> forget()                                                              // cizí obsah: nesahat
            true -> if (pending) { forget(); clear() }                                     // zůstal tam náš text
        }
        return false
    }
}

/**
 * Zkopíruje text do schránky a označí ho jako náš (viz [ClipGuard]).
 * @param sensitive true = schránka obsah neukáže v náhledu klávesnice/systému a po 60 s ho smaže.
 */
fun copy(ctx: Context, text: String, sensitive: Boolean = false) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(ClipGuard.LABEL, text)
    val myId = ClipGuard.remember(text)
    clip.description.extras = android.os.PersistableBundle().apply {
        putString(ClipGuard.ID_KEY, myId)
        if (sensitive) putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    cm.setPrimaryClip(clip)
    // Krátké zavibrování jako potvrzení (bez oprávnění, přes okno aplikace).
    (ctx as? android.app.Activity ?: (ctx as? android.content.ContextWrapper)?.baseContext as? android.app.Activity)
        ?.window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
    if (sensitive) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        // Stejné pravidlo jako při zamčení: na pozadí se maže naslepo (deskriptor je citlivý).
        ClipGuard.clearIfOurs(ctx)
    }, 60_000)
}

fun paste(ctx: Context): String? {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    return cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
}

/**
 * Text, který přišel zvenku (chybová hláška serveru, jméno zařízení v síti). Zlý server by do něj mohl napsat
 * cokoli – třeba „peněženku opravíte zadáním slov na adrese …“. Proto: jeden řádek, bez řídicích znaků,
 * bez odkazů a krátce.
 */
fun untrusted(text: String?, max: Int = 160): String {
    // Neviditelné znaky a znaky pro směr textu (U+202E apod.) pryč: uměly by na obrazovce přeházet pořadí znaků.
    val oneLine = text.orEmpty().filterNot { Character.getType(it) == Character.FORMAT.toInt() }
        .map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }.joinToString("")
    val noLinks = oneLine
        .replace(Regex("""\S+://\S+"""), "[…]")
        .replace(Regex("""(?i)\b(?:www\.)?[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:[a-z]{2,10})(?:/\S*)?"""), "[…]")
    return noLinks.replace(Regex("\\s+"), " ").trim().let {
        if (it.length <= max) it
        // Nezkracovat uprostřed znaku složeného ze dvou UTF-16 jednotek (emoji): z půlky by byl rozbitý znak.
        else it.take(if (max > 0 && it[max - 1].isHighSurrogate() && it[max].isLowSurrogate()) max - 1 else max) + "…"
    }
}

/** Hláška serveru uvozená varováním, aby ji nešlo splést s textem aplikace. */
fun serverSays(text: String?): String =
    L(
        "Hlášení serveru (není od aplikace – nikdy podle něj nikam nezadávejte svá slova): ",
        "Message from the server (not from the app – never enter your words anywhere because of it): ",
        "Nachricht vom Server (nicht von der App – gib deswegen nie irgendwo deine Wörter ein): ",
        "Mensaje del servidor (no de la app; nunca introduzcas tus palabras en ningún sitio por su causa): ",
        "Mensagem do servidor (não do app; nunca digite as suas palavras em lugar nenhum por causa dela): ",
        "Messaggio dal server (non dall'app – non inserire mai le tue parole da nessuna parte per questo): ",
        "Wiadomość od serwera (nie od aplikacji – nigdy nie wpisuj nigdzie swoich słów z jej powodu): ",
        "Message du serveur (pas de l'appli – ne saisissez jamais vos mots nulle part à cause de lui) : "
    ) + "„" + untrusted(text) + "“"

/** Přečte nejvýš [max] bajtů; delší odpověď je chyba (server nesmí zahltit paměť telefonu). */
fun readBounded(inp: java.io.InputStream, max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (true) {
        val n = inp.read(buf)
        if (n < 0) break
        if (out.size() + n > max) throw java.io.IOException(L("Odpověď serveru je příliš dlouhá.", "The server response is too long.", "Die Antwort des Servers ist zu lang.", "La respuesta del servidor es demasiado larga.", "A resposta do servidor é longa demais.", "La risposta del server è troppo lunga.", "Odpowiedź serwera jest za długa.", "La réponse du serveur est trop longue."))
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

/** Jeden řádek o nejvýš [max] bajtech (bez konce řádku); null, když spojení skončilo bez dat. */
fun readLineBounded(inp: java.io.InputStream, max: Int): String? {
    val out = java.io.ByteArrayOutputStream()
    while (true) {
        val ch = inp.read()
        if (ch < 0) { if (out.size() == 0) return null; break }
        if (ch == '\n'.code) break
        if (out.size() >= max) throw java.io.IOException(L("Odpověď serveru je příliš dlouhá.", "The server response is too long.", "Die Antwort des Servers ist zu lang.", "La respuesta del servidor es demasiado larga.", "A resposta do servidor é longa demais.", "La risposta del server è troppo lunga.", "Odpowiedź serwera jest za długa.", "La réponse du serveur est trop longue."))
        out.write(ch)
    }
    return out.toString(Charsets.UTF_8.name()).trimEnd('\r')
}
