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
 * @param sensitive true = schránka obsah neukáže v náhledu klávesnice/systému a po 60 s ho smaže.
 */
/**
 * Co aplikace naposledy zkopírovala do schránky (jen v paměti). Při zamčení se podle toho schránka smaže,
 * aby v ní adresa, TXID nebo faktura nezůstaly pro jiné aplikace.
 */
object ClipGuard {
    @Volatile private var last: String? = null
    fun mark(text: String) { last = text }
    /** Smaže schránku, pokud v ní je to, co zkopírovala aplikace. Vrací true, když mazala. */
    fun clearIfOurs(ctx: Context): Boolean {
        val ours = last ?: return false
        last = null
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return runCatching {
            // Na pozadí Android schránku číst nedovolí (vrátí null). Pak mažeme podle štítku „Hayek Wallet“,
            // a když ani ten není vidět, raději smažeme: aplikace v tomhle sezení něco kopírovala.
            val clip = cm.primaryClip
            val same = when {
                clip != null -> clip.getItemAt(0)?.text?.toString() == ours
                else -> cm.primaryClipDescription?.label?.toString()?.let { it == "Hayek Wallet" } ?: true
            }
            if (same) cm.clearPrimaryClip()
            same
        }.getOrDefault(false)
    }
}

fun copy(ctx: Context, text: String, sensitive: Boolean = false) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    ClipGuard.mark(text)
    val clip = ClipData.newPlainText("Hayek Wallet", text)
    if (sensitive) clip.description.extras = android.os.PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    cm.setPrimaryClip(clip)
    // Krátké zavibrování jako potvrzení (bez oprávnění, přes okno aplikace).
    (ctx as? android.app.Activity ?: (ctx as? android.content.ContextWrapper)?.baseContext as? android.app.Activity)
        ?.window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
    if (sensitive) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        runCatching { if (cm.primaryClip?.getItemAt(0)?.text?.toString() == text) cm.clearPrimaryClip() }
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
