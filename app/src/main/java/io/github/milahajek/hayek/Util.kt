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
    String.format(if (Lang.english) Locale.US else Locale.forLanguageTag("cs"), "%,d sat", sat)
fun formatBtc(sat: Long): String = String.format(Locale.US, "%.8f BTC", sat / 100_000_000.0)

fun qrBitmap(text: String, size: Int = 640): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val px = IntArray(size * size) { i ->
        if (m[i % size, i / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
}

fun openTx(ctx: Context, vm: WalletViewModel, link: String?) {
    if (link == null) vm.message = L(
        "Odkazy na transakce jsou vypnuté. Adresu Mempoolu nastavíte v ⚙ Nastavení.",
        "Transaction links are off. Set the Mempool address in ⚙ Settings."
    )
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
 * Co aplikace naposledy zkopírovala do schránky. Každý zápis nese v popisu vlastní náhodnou značku,
 * takže se maže jen to, co je opravdu naše – cizí obsah zůstane. Čte se jen popis schránky (ne obsah),
 * proto Android nehlásí „aplikace vložila ze schránky“.
 *
 * Na pozadí Android aplikaci nedovolí schránku zkontrolovat ani podle popisu. Naslepo nemažeme (smazali bychom
 * třeba heslo zkopírované v jiné aplikaci); místo toho si zapamatujeme, že mazání čeká, a provedeme ho hned,
 * jak se okno aplikace znovu dostane do popředí – pokud tam pořád je náš text.
 */
/**
 * Záznam o mazání schránky pro hledání chyb na konkrétních telefonech. Zapisuje jen, co aplikace ve schránce
 * viděla (náš text / jiný / prázdná), nikdy obsah. Ve vydané verzi je vypnutý ([ENABLED] = false).
 */
object ClipDiag {
    const val ENABLED = false
    val lines = mutableStateListOf<String>()
    @Volatile var last: String? = null
    private var prefs: android.content.SharedPreferences? = null
    fun init(ctx: Context) {
        if (!ENABLED || prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("clipdiag", Context.MODE_PRIVATE)
        prefs = p
        runCatching { p.getString("log", "")!!.split("\n").filter { it.isNotBlank() }.let { lines.addAll(0, it) } }
        log("=== aplikace spuštěna (nový proces) ===")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            log("PÁD APLIKACE: ${e.javaClass.simpleName}: ${e.message?.take(80)} @ ${e.stackTrace.firstOrNull { it.className.contains("hayek") } ?: e.stackTrace.firstOrNull()}")
            prev?.uncaughtException(t, e)
        }
    }
    fun clear() { lines.clear(); prefs?.edit()?.remove("log")?.apply() }
    fun log(msg: String) {
        if (!ENABLED) return
        val t = java.text.SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(java.util.Date())
        runCatching { lines.add("$t $msg"); while (lines.size > 60) lines.removeAt(0) }
        runCatching { prefs?.edit()?.putString("log", lines.toList().joinToString("\n"))?.commit() }
    }
    fun see(cm: ClipboardManager): String {
        if (!ENABLED) return ""
        val desc = runCatching { cm.primaryClipDescription }.getOrNull()
            ?: return if (runCatching { cm.hasPrimaryClip() }.getOrDefault(false)) "nejde číst (něco tam je)" else "prázdná nebo nejde číst"
        val t = runCatching { cm.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()
        return when { t == null -> "text nejde číst"; t.isEmpty() -> "prázdný text"; t == last -> "NÁŠ TEXT"; else -> "jiný text" }
    }
}

object ClipGuard {
    const val ID_KEY = "io.github.milahajek.hayek.CLIP_ID"
    const val LABEL = "Hayek Wallet"
    @Volatile private var id: String? = null
    @Volatile private var text: String? = null
    @Volatile var pending = false
        private set

    private var prefs: android.content.SharedPreferences? = null

    /**
     * Volat při startu. Značka poslední kopie (náhodné číslo, ne zkopírovaný text) se ukládá, aby přežila
     * ukončení aplikace systémem: nový proces pak ví, že má po sobě schránku při prvním zobrazení uklidit.
     */
    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("clipguard", Context.MODE_PRIVATE)
        prefs = p
        val saved = p.getString("id", null)
        if (id == null && saved != null) { id = saved; pending = true; ClipDiag.log("po startu: zůstala neuklizená kopie, smažu ji při zobrazení") }
    }

    fun newId(copied: String): String = java.util.UUID.randomUUID().toString()
        .also { id = it; text = copied; pending = false; prefs?.edit()?.putString("id", it)?.commit() }

    /**
     * Je ve schránce náš zápis? null = nejde zjistit (aplikace je na pozadí). Někteří výrobci (Samsung) si
     * schránku ukládají po svém a naši značku zahodí, proto se zkouší postupně: značka, štítek, a nakonec text.
     */
    private fun isOurs(cm: ClipboardManager): Boolean? {
        val desc = runCatching { cm.primaryClipDescription }.getOrNull() ?: return null
        if (desc.extras?.getString(ID_KEY) == id) return true
        if (desc.label?.toString() == LABEL) return true
        return runCatching { cm.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()?.let { it == text } ?: false
    }

    /**
     * Smaže schránku, pokud v ní je náš zápis. Vrací true, když mazala. Když ji Android nedovolí zkontrolovat
     * (aplikace už není v popředí – typicky při zhasnutí displeje), smaže ji i tak: při zamčení má zkopírovaná
     * adresa zmizet vždy. Ověřeno na Galaxy S10 (12/2026); dřívější odkládání na návrat tam adresu nechávalo.
     */
    fun clearIfOurs(ctx: Context): Boolean {
        if (id == null) { ClipDiag.log("mazání: žádnou kopii si nepamatuji"); return false }
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val ours = isOurs(cm)
        ClipDiag.log("mazání: vidím „${ClipDiag.see(cm)}“, naše=${ours ?: "nelze zjistit"}")
        return clearIfOurs(ours) { wipe(cm) }.also { ClipDiag.log(if (it) "→ smazáno, vidím „${ClipDiag.see(cm)}“" else "→ nemazáno (cizí obsah)") }
    }

    internal fun clearIfOurs(ours: Boolean?, clear: () -> Unit): Boolean {
        if (id == null) return false
        if (ours == null) {
            // Nejde zkontrolovat: smazat naslepo a po návratu do popředí pro jistotu ještě jednou ([onForeground]).
            clear(); pending = true; return true
        }
        forget()
        if (!ours) return false                                   // mezitím tam je něco cizího
        clear()
        return true
    }

    private fun forget() { id = null; text = null; pending = false; prefs?.edit()?.remove("id")?.apply() }

    /** Smazání dvěma způsoby: některé telefony na samotné clearPrimaryClip nereagují. */
    private fun wipe(cm: ClipboardManager) {
        runCatching { cm.setPrimaryClip(ClipData.newPlainText("", "")) }
        runCatching { cm.clearPrimaryClip() }
    }

    /**
     * Volat, když se aplikace dostane do popředí: zopakuje mazání provedené naslepo a zapomene zápis, který
     * ve schránce přepsal někdo jiný. „Nic nevidím“ se NEBERE jako prázdná schránka – těsně po návratu může
     * Android čtení ještě odmítat (na Galaxy S10 to vedlo k zapomenutí kopie a adresa pak zůstala).
     */
    fun onForeground(ctx: Context) {
        if (id == null) return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val ours = isOurs(cm)
        when {
            ours == null -> if (pending) { wipe(cm); ClipDiag.log("návrat: nejde číst, mažu znovu naslepo, vidím „${ClipDiag.see(cm)}“") }
            !ours -> { ClipDiag.log("návrat: vidím „${ClipDiag.see(cm)}“ – cizí, zapomínám"); forget() }
            pending -> { forget(); wipe(cm); ClipDiag.log("návrat: byl tam náš text, smazáno, vidím „${ClipDiag.see(cm)}“") }
        }
    }
}

/**
 * Zkopíruje text do schránky a označí ho jako náš (viz [ClipGuard]).
 * @param sensitive true = schránka obsah neukáže v náhledu klávesnice/systému a po 60 s ho smaže.
 */
fun copy(ctx: Context, text: String, sensitive: Boolean = false) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(ClipGuard.LABEL, text)
    val myId = ClipGuard.newId(text)
    clip.description.extras = android.os.PersistableBundle().apply {
        putString(ClipGuard.ID_KEY, myId)
        if (sensitive) putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    cm.setPrimaryClip(clip)
    ClipDiag.last = text; ClipDiag.log("zkopírováno, vidím „${ClipDiag.see(cm)}“")
    // Krátké zavibrování jako potvrzení (bez oprávnění, přes okno aplikace).
    (ctx as? android.app.Activity ?: (ctx as? android.content.ContextWrapper)?.baseContext as? android.app.Activity)
        ?.window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
    if (sensitive) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        // Stejné pravidlo jako při zamčení: jen náš zápis, na pozadí až po návratu.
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
    return noLinks.replace(Regex("\\s+"), " ").trim().let { if (it.length > max) it.take(max) + "…" else it }
}

/** Hláška serveru uvozená varováním, aby ji nešlo splést s textem aplikace. */
fun serverSays(text: String?): String =
    L(
        "Hlášení serveru (není od aplikace – nikdy podle něj nikam nezadávejte svá slova): ",
        "Message from the server (not from the app – never enter your words anywhere because of it): "
    ) + "„" + untrusted(text) + "“"
