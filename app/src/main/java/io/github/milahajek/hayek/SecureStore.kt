package io.github.milahajek.hayek

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.StrongBoxUnavailableException
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

const val AUTHENTICATORS =
    BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL

/**
 * Zapíše hodnoty do nastavení. Android při commit() nejdřív změní hodnoty v paměti a až pak zapisuje na disk;
 * když zápis selže, paměť nevrátí. Aplikace by pak do restartu viděla „uložená“ slova, která na disku nejsou
 * (kontrola 18, N-1). Proto se při selhání hodnoty v paměti vrátí do původního stavu. Vrací false při selhání.
 */
fun commitOrRollback(prefs: android.content.SharedPreferences, values: Map<String, String>): Boolean {
    val old = values.keys.associateWith { prefs.getString(it, null) }
    val e = prefs.edit()
    values.forEach { (k, v) -> e.putString(k, v) }
    if (e.commit()) return true
    val back = prefs.edit()
    old.forEach { (k, v) -> if (v == null) back.remove(k) else back.putString(k, v) }
    back.apply()
    return false
}

/** Úložiště telefonu odmítlo zápis (plný nebo poškozený disk). Nic se nesmí tvářit jako uložené. */
class StorageWriteException : java.io.IOException(
    L(
        "Uložení do telefonu selhalo (plné nebo poškozené úložiště). Peněženka NEBYLA uložena – nepřijímejte na ni platby. Uvolněte místo a zkuste to znovu.",
        "Saving to the phone failed (storage full or damaged). The wallet was NOT saved – don't receive payments to it. Free up space and try again.",
        "Das Speichern auf dem Telefon ist fehlgeschlagen (Speicher voll oder beschädigt). Die Wallet wurde NICHT gespeichert – empfange keine Zahlungen darauf. Schaffe Platz und versuche es erneut.",
        "No se pudo guardar en el teléfono (almacenamiento lleno o dañado). La billetera NO se guardó: no recibas pagos en ella. Libera espacio e inténtalo de nuevo.",
        "Falha ao salvar no telefone (armazenamento cheio ou danificado). A carteira NÃO foi salva: não receba pagamentos nela. Libere espaço e tente de novo.",
        "Salvataggio nel telefono non riuscito (memoria piena o danneggiata). Il portafoglio NON è stato salvato – non ricevere pagamenti su di esso. Libera spazio e riprova.",
        "Zapis w telefonie nie powiódł się (pamięć pełna lub uszkodzona). Portfel NIE został zapisany – nie przyjmuj na niego płatności. Zwolnij miejsce i spróbuj ponownie.",
        "L'enregistrement sur le téléphone a échoué (mémoire pleine ou endommagée). Le portefeuille n'a PAS été enregistré – n'y recevez pas de paiements. Libérez de l'espace et réessayez."
    )
)

/**
 * Obnovovací fráze je zašifrovaná klíčem uloženým v bezpečném čipu telefonu (Android Keystore).
 * Klíč nejde z telefonu vytáhnout a použít ho jde jen do 60 s po ověření otiskem / PINem.
 */
// commit() místo apply() je záměrné: zašifrované tajemství musí být na disku dřív, než se pokračuje.
@android.annotation.SuppressLint("ApplySharedPref")
class SecureStore(context: Context) {
    companion object {
        /** Hodiny (v testech jdou posunout). */
        internal var clock: () -> Long = { System.currentTimeMillis() }
        /** Za jak dlouho po nepovedeném pokusu o přesun klíče se smí uklidit jeho zbytek a zkusit to znovu. */
        internal const val RETRY_AFTER_MS = 60 * 60 * 1000L
        /**
         * Klíče vytvořené v tomto běhu aplikace – viz [migrateToStrongBox]. Společné pro všechny objekty úložiště:
         * v jednom běhu jich může vzniknout víc a pravidlo se nesmí dát obejít novým objektem (kontrola 26, N1).
         */
        internal val createdHere: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    }
    private val prefs = context.getSharedPreferences("secure", Context.MODE_PRIVATE)
    /** Alias klíče: starší instalace „seed_key_v1“ (TEE), nové a přesunuté klíče ve StrongBoxu „seed_key_sb…“. */
    private var alias: String = prefs.getString("key_alias", null) ?: detectAlias()

    /**
     * Verze do 1.13.0 jméno klíče neukládaly. Nesmí se proto odvozovat z toho, jestli existuje záznam „seed“
     * (ten zmizí smazáním první peněženky), ale z toho, který klíč v Keystore skutečně je. Nalezené jméno se hned uloží.
     */
    private fun detectAlias(): String {
        val found = try {
            val ks = keyStore()
            listOf("seed_key_v1", "seed_key_sb1", "seed_key_sb2").firstOrNull { ks.containsAlias(it) }
        } catch (_: Exception) { null }
        if (found != null && hasAnySecret()) prefs.edit().putString("key_alias", found).commit()
        return found ?: if (prefs.contains("seed")) "seed_key_v1" else "seed_key_sb1"
    }

    private fun hasAnySecret() =
        prefs.contains("seed") || prefs.all.keys.any { it.startsWith("x_") || it.startsWith("s2_") }

    /** Názvy doplňkových zašifrovaných záznamů (další peněženky, Lightning). */
    fun extraNames(): List<String> =
        prefs.all.keys.filter { it.startsWith("x_") && !it.endsWith("_iv") }.map { it.removePrefix("x_") }

    fun hasSeed() = prefs.contains("seed") || prefs.contains("s2_seed")
    private fun hasLegacySeed() = prefs.contains("seed")

    /** Odstraní hlavní slot (když se maže peněženka, která v něm byla, a jiné zůstávají). */
    /** Vrací false, když úložiště smazání odmítlo – plán smazání pak zůstává a úklid to při odemčení zkusí znovu. */
    fun removeSeed(): Boolean {
        val ok = prefs.edit().remove("seed").remove("iv").remove("s2_seed").remove("x_pub_seed").remove("x_pub_seed_iv")
            .commit()
        if (ok) cancelRemoval("seed")
        return ok
    }

    // Mazání peněženky ve dvou krocích (záměr → smazání), aby se po pádu uprostřed dalo bezpečně dokončit.
    fun pendingRemovals(): Set<String> = prefs.getStringSet("pending_removal", emptySet())!!.toSet()
    /** Vrací false, když se záměr smazání nepodařilo zapsat – pak se mazat vůbec nezačne. */
    fun planRemoval(slot: String): Boolean =
        prefs.edit().putStringSet("pending_removal", pendingRemovals() + slot).commit()
    fun cancelRemoval(slot: String) {
        if (slot in pendingRemovals()) prefs.edit().putStringSet("pending_removal", pendingRemovals() - slot).commit()
    }

    // ---------- Údaje pro práci na pozadí (upozornění na platby) ----------
    // Jen VEŘEJNÝ deskriptor (adresy, ne klíče). Šifrovaný klíčem bez ověření otiskem, aby ho šlo
    // přečíst i bez odemčení – chrání před vynesením souboru, ne před aplikací samotnou.
    private val bgAlias = "bg_key_v1"
    private fun bgKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(bgAlias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            bgAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }
            .generateKey()
    }
    fun saveBg(name: String, value: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, bgKey()) }
        val ct = c.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(
            "bg_$name", Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
        ).apply()
    }
    fun loadBg(name: String): String? {
        val v = prefs.getString("bg_$name", null) ?: return null
        val (iv, ct) = v.split(":").let {
            Base64.decode(it[0], Base64.NO_WRAP) to Base64.decode(it[1], Base64.NO_WRAP)
        }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, bgKey(), GCMParameterSpec(128, iv))
        }
        return String(c.doFinal(ct), Charsets.UTF_8)
    }
    fun removeBg(name: String) = prefs.edit().remove("bg_$name").apply()

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    /** Jméno klíče, který byl do StrongBoxu přesunut touto aplikací (viz [keyLevel]). */
    private val SB_DONE = "sb_alias"
    /** Pomocný záznam: jeho zápisem se před přesunem klíče ověří, že disk odpovídá paměti (viz [migrateToStrongBox]). */
    private val MIG_CHECK = "mig_check"
    /** Čas, od kterého se počítá hodina do úklidu zbylého klíče po pokusu o přesun (viz [migrateToStrongBox]). */
    private val MIG_SINCE = "mig_since"

    /** Vytvoří klíč; se strongBox = true v samostatném bezpečnostním čipu (StrongBox), jinak v TEE. */
    private fun generate(a: String, strongBox: Boolean): SecretKey {
        createdHere += a
        val spec = KeyGenParameterSpec.Builder(a, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(
                60, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
            )
            // Přidání nového otisku nesmí peněženku zamknout navždy.
            .setInvalidatedByBiometricEnrollment(false)
            .setIsStrongBoxBacked(strongBox)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }
            .generateKey()
    }

    private fun key(): SecretKey {
        (keyStore().getKey(alias, null) as? SecretKey)?.let { return it }
        // Klíč, kterým jsou zašifrovaná existující data, zmizel
        // (Android ho smaže např. po zrušení zámku obrazovky).
        // Nový klíč by data stejně neotevřel – jen by chybu zamaskoval nesrozumitelnou hláškou.
        if (hasAnySecret()) throw KeyLostException()
        // Nový klíč: nejdřív zkusit StrongBox, když ho telefon nemá, běžné chráněné úložiště.
        // Některé telefony hlásí potíž StrongBoxu jinou výjimkou než StrongBoxUnavailableException. Tady ještě není
        // co ztratit (žádná data klíčem zašifrovaná nejsou), proto se náhradní cesta zkusí po jakékoli chybě
        // (kontrola 24, nález C). Zbytek po nepovedeném pokusu se nejdřív uklidí.
        return try { generate(alias, true) } catch (_: Exception) {
            runCatching { keyStore().deleteEntry(alias) }
            generate(alias, false)
        }
    }

    /**
     * true = uložená data už nejde nikdy dešifrovat: klíč chybí nebo ho Android trvale zneplatnil (zrušený zámek obrazovky).
     * Jediná cesta je smazat peněženky z telefonu a obnovit je ze slov.
     */
    fun keyUnusable(): Boolean {
        if (!hasAnySecret()) return false
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").init(Cipher.ENCRYPT_MODE, key()); false
        } catch (e: KeyLostException) { true
        } catch (e: KeyPermanentlyInvalidatedException) { true
        } catch (e: Exception) { false }
    }

    /** Kde je klíč uložen: STRONGBOX, TEE, SOFTWARE, nebo null (zatím žádný). */
    fun keyLevel(): String? = try {
        val k = keyStore().getKey(alias, null) as? SecretKey ?: return null
        val info = SecretKeyFactory.getInstance(k.algorithm, "AndroidKeyStore")
            .getKeySpec(k, KeyInfo::class.java) as KeyInfo
        if (Build.VERSION.SDK_INT >= 31) when (info.securityLevel) {
            KeyProperties.SECURITY_LEVEL_STRONGBOX -> "STRONGBOX"
            KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "TEE"
            else -> "SOFTWARE"
        } else if (prefs.getString(SB_DONE, null) == alias) "STRONGBOX"
        // Android 11 úroveň „StrongBox“ zjistit neumí; že tam klíč je, víme z vlastního záznamu o přesunu.
        // Bez něj by se klíč přesouval při každém odemčení (kontrola 24, nález B).
        else @Suppress("DEPRECATION") if (info.isInsideSecureHardware) "TEE" else "SOFTWARE"
    } catch (_: Exception) { null }

    /**
     * Přesune šifrovací klíč do StrongBoxu (samostatný bezpečnostní čip), pokud ho telefon má a klíč tam ještě není.
     * Volat jen do 60 s po ověření. Bezpečné: nový klíč se použije až po úspěšném zašifrování všeho,
     * starý klíč v telefonu zůstává jako pojistka. Vrací true, pokud se přesunulo.
     */
    fun migrateToStrongBox(hasStrongBox: Boolean): Boolean {
        val names = prefs.all.keys.filter { it.startsWith("x_") && !it.endsWith("_iv") }.map { it.removePrefix("x_") }
        if (!hasStrongBox || (!hasLegacySeed() && names.isEmpty()) || keyLevel() == "STRONGBOX") return false
        val seed = if (hasLegacySeed()) loadSeed() else null
        val extras = names.associateWith { loadExtra(it) }
        val newAlias = if (alias == "seed_key_sb1") "seed_key_sb2" else "seed_key_sb1"
        // Klíč jménem newAlias může být zbytek po minulém pokusu, jehož návrat se nepodařilo zapsat – pak je na
        // disku generace zašifrovaná právě jím a v paměti ta stará. Smazat ho smíme až ve chvíli, kdy disk
        // prokazatelně odpovídá paměti (ta vždy ukazuje na [alias]). Android zapisuje soubor celý, takže úspěšný
        // zápis čehokoli to zaručí; když neprojde, přesun se tentokrát nekoná a nic se nemaže (kontrola 24, nález A).
        val now = clock()
        val leftover = keyStore().containsAlias(newAlias)
        // Ani úspěšný zápis není hned „navždy“: při náhlém výpadku napájení krátce po něm může telefon vrátit
        // předchozí podobu souboru (kontrola 25, nález P1). Zbytek po minulém pokusu se proto maže jen tehdy, když
        // ho nevytvořil tento běh aplikace a od chvíle, kdy vznikl (nebo kdy jsme ho poprvé uviděli), uplynula
        // aspoň hodina; jinak se přesun odloží. Ten čas (MIG_SINCE) se při odkladu nepřepisuje – jinak by častým
        // odemykáním hodina nikdy neuplynula (kontrola 26, N2). Čas z budoucnosti (posunuté hodiny) se nepočítá.
        val since = prefs.getLong(MIG_SINCE, 0L)
        val sinceValid = since in 1..now
        val settled = leftover && newAlias !in createdHere && sinceValid && now - since >= RETRY_AFTER_MS
        // Kontrolní zápis (počítadlo MIG_CHECK se vždy změní, takže se soubor opravdu zapíše): po něm disk
        // odpovídá paměti, a ta vždy ukazuje na [alias] (kontrola 24, nález A). Týmž zápisem se uloží čas.
        if (!prefs.edit().putLong(MIG_CHECK, prefs.getLong(MIG_CHECK, 0L) + 1)
                .putLong(MIG_SINCE, if (leftover && !settled && sinceValid) since else now).commit()) return false
        if (leftover) {
            if (!settled) return false
            keyStore().deleteEntry(newAlias)
        }
        val nk = try { generate(newAlias, true) } catch (_: StrongBoxUnavailableException) { return false }
        fun enc(v: String): Pair<String, String> {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, nk) }
            return Base64.encodeToString(
                c.doFinal(v.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP
            ) to Base64.encodeToString(c.iv, Base64.NO_WRAP)
        }
        val changed = LinkedHashMap<String, String>()
        seed?.let { enc(it).let { (ct, iv) -> changed["seed"] = ct; changed["iv"] = iv } }
        extras.forEach { (n, v) ->
            if (v != null) enc(v).let { (ct, iv) -> changed["x_$n"] = ct; changed["x_${n}_iv"] = iv }
        }
        changed["key_alias"] = newAlias
        changed[SB_DONE] = newAlias
        val before = changed.keys.associateWith { prefs.getString(it, null) }
        // Selhání zápisu: hodnoty v paměti se vrátí na původní (šifrované starým klíčem), teprve pak smí zmizet
        // nový klíč. Dřív zůstala v paměti nová šifra a jméno smazaného klíče (kontrola 19, A1).
        // Nový klíč se při neúspěchu nemaže hned (stejné pravidlo jako níže) – uklidí ho až pozdější pokus.
        if (!commitOrRollback(prefs, changed)) return false
        val old = alias
        alias = newAlias
        // Starý klíč se smaže až poté, co se nová generace opravdu podaří otevřít.
        val readable = runCatching {
            (seed == null || loadSeed() == seed) && extras.all { (n, v) -> v == null || loadExtra(n) == v }
        }.getOrDefault(false)
        if (!readable) {
            // Návrat jedním zápisem (staré šifry i původní jméno klíče, případně jeho odstranění). Android mění
            // hodnoty v paměti hned, takže v běžícím procesu platí stará generace vždy – proto alias = starý.
            // Nový klíč se tady nemaže, ani když se návrat zapsal: na disku může být (nebo se po výpadku napájení
            // vrátit) nová generace a po restartu by byl potřeba on. Uklidí ho až některý z příštích pokusů o přesun,
            // nejdřív za hodinu a v jiném běhu aplikace. Starý klíč se nemaže nikdy (kontroly 22 a 25).
            val back = prefs.edit()
            before.forEach { (k, v) -> if (v == null) back.remove(k) else back.putString(k, v) }
            back.commit()
            alias = old
            return false
        }
        // Starý klíč se po úspěšném přesunu záměrně NEMAŽE (kontrola 25, nález P1): kdyby telefon krátce po zápisu
        // natvrdo ztratil napájení, může se vrátit předchozí podoba souboru, a tu otevře jen on. Nic nestojí,
        // nic jím zašifrováno nezůstává a „smazat vše“ ho odstraní (viz [wipe]).
        return true
    }

    /** Musí se volat do 60 s po úspěšném ověření. Selhání zápisu hlásí výjimkou [StorageWriteException]. */
    fun saveSeed(words: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(words.toByteArray(Charsets.UTF_8))
        if (!commitOrRollback(prefs, mapOf(
                "seed" to Base64.encodeToString(ct, Base64.NO_WRAP),
                "iv" to Base64.encodeToString(c.iv, Base64.NO_WRAP),
                "key_alias" to alias,
            ))) throw StorageWriteException()
        // Hlídač otisků musí existovat od chvíle, kdy je co hlídat – ne až od příštího odemčení. Jinak by se otisk
        // přidaný mezitím stal součástí výchozího stavu (kontrola 24, nález E). Volání je bezpečné opakovat.
        ensureBioCanary()
    }

    /** Musí se volat do 60 s po úspěšném ověření. */
    fun loadSeed(): String {
        val ct = Base64.decode(prefs.getString("seed", null), Base64.NO_WRAP)
        val iv = Base64.decode(prefs.getString("iv", null), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(c.doFinal(ct), Charsets.UTF_8)
    }

    /** Další tajný údaj (např. přístupový klíč k Lightning uzlu), šifrovaný stejným klíčem. Do 60 s po ověření. */
    fun saveExtra(name: String, value: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(value.toByteArray(Charsets.UTF_8))
        if (!commitOrRollback(prefs, mapOf(
                "x_$name" to Base64.encodeToString(ct, Base64.NO_WRAP),
                "x_${name}_iv" to Base64.encodeToString(c.iv, Base64.NO_WRAP),
                "key_alias" to alias,
            ))) throw StorageWriteException()
        ensureBioCanary()   // viz saveSeed
    }

    fun hasExtra(name: String) = prefs.contains("x_$name")

    /** Do 60 s po ověření. */
    fun loadExtra(name: String): String? {
        val ct = prefs.getString("x_$name", null) ?: return null
        val iv = prefs.getString("x_${name}_iv", null) ?: return null
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return String(c.doFinal(Base64.decode(ct, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    /** Vrací false, když úložiště smazání odmítlo – plán smazání pak zůstává (viz [removeSeed]). */
    fun removeExtra(name: String): Boolean {
        val ok = prefs.edit().remove("x_$name").remove("x_${name}_iv").remove("s2_$name").remove("x_pub_$name")
            .remove("x_pub_${name}_iv").commit()
        if (ok) cancelRemoval(name)
        return ok
    }

    // ---- Zapečetěná slova: rozšifrují se jen přímo při ověření, na jeden podpis ----
    // Slova šifruje datový klíč (viz SealBox). Ten je zabalený klíčem „sign_key_v1“ v čipu telefonu,
    // který nemá žádné časové okno: každé použití musí projít ověřením přímo v systémovém dialogu (CryptoObject).
    // Po odemčení aplikace tak slova v paměti nejsou –
    // peněženka se otevře jen z veřejných klíčů (záznam „pub_<slot>“).
    private val signAlias = "sign_key_v1"

    fun hasDek() = prefs.contains("s2_dek")
    fun isSealed(slot: String) = prefs.contains("s2_$slot")
    fun pubName(slot: String) = "pub_$slot"

    private fun signKey(create: Boolean): SecretKey {
        (keyStore().getKey(signAlias, null) as? SecretKey)?.let { return it }
        if (!create) throw KeyLostException()
        fun gen(strongBox: Boolean): SecretKey {
            val spec = KeyGenParameterSpec.Builder(
                signAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                // 0 = bez časového okna: ověření platí jen pro tu jednu operaci.
                .setUserAuthenticationParameters(
                    0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
                )
                // Přidání otisku peněženku nezamkne navždy;
                // změnu otisků hlídá zvlášť „hlídač“ a kontrola slov.
                .setInvalidatedByBiometricEnrollment(false)
                .setIsStrongBoxBacked(strongBox)
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }
                .generateKey()
        }
        // Náhradní cesta mimo StrongBox jen když ho telefon opravdu nemá. Při jiné (třeba chvilkové) chybě čipu
        // zapečetění raději selže – je dobrovolné a jde zopakovat – než aby klíč slov potichu skončil ve slabším
        // úložišti, odkud se už nepřesouvá (kontrola 25, nález C2).
        return try { gen(true) } catch (_: StrongBoxUnavailableException) { gen(false) }
    }

    /** Šifra pro první zabalení datového klíče (použije se až po ověření v dialogu). */
    fun wrapCipher(): Cipher {
        // Zbytek po nedokončeném pokusu: klíč, kterým ještě není nic zabaleno, se založí znovu.
        if (!hasDek()) runCatching { keyStore().deleteEntry(signAlias) }
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, signKey(true)) }
    }

    /** Uloží zabalený datový klíč zatím jen „na zkoušku“ – platit začne až po ověření, že jde zase rozbalit. */
    fun storePendingDek(c: Cipher, dek: ByteArray) {
        val ct = c.doFinal(dek)
        check(prefs.edit().putString("s2_dek_p", Base64.encodeToString(ct, Base64.NO_WRAP))
            .putString("s2_dek_p_iv", Base64.encodeToString(c.iv, Base64.NO_WRAP)).commit())
    }

    private fun dekKey(pending: Boolean) = if (pending) "s2_dek_p" else "s2_dek"

    /** Šifra pro rozbalení datového klíče (použije se až po ověření v dialogu). */
    fun unwrapCipher(pending: Boolean = false): Cipher {
        val iv = Base64.decode(
            prefs.getString(dekKey(pending) + "_iv", null) ?: throw KeyLostException(), Base64.NO_WRAP
        )
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, signKey(false), GCMParameterSpec(128, iv))
        }
    }

    fun unwrapDek(c: Cipher, pending: Boolean = false): ByteArray =
        c.doFinal(Base64.decode(prefs.getString(dekKey(pending), null) ?: throw KeyLostException(), Base64.NO_WRAP))

    fun clearPendingDek() { prefs.edit().remove("s2_dek_p").remove("s2_dek_p_iv").commit() }

    /**
     * Zapečetí slova datovým klíčem a teprve potom smaže jejich starý záznam – vše jedním zápisem.
     * Každý záznam se před zápisem zkusí znovu otevřít. [promote] = datový klíč „na zkoušku“ začne platit.
     */
    fun sealSeeds(dek: ByteArray, seeds: Map<String, String>, promote: Boolean) {
        val e = prefs.edit()
        seeds.forEach { (slot, seed) ->
            val rec = SealBox.encrypt(dek, slot, seed)
            check(SealBox.decrypt(dek, slot, rec) == seed)
            e.putString("s2_$slot", Base64.encodeToString(rec, Base64.NO_WRAP))
            if (slot == "seed") e.remove("seed").remove("iv") else e.remove("x_$slot").remove("x_${slot}_iv")
        }
        if (promote) {
            e.putString("s2_dek", prefs.getString("s2_dek_p", null) ?: throw KeyLostException())
                .putString("s2_dek_iv", prefs.getString("s2_dek_p_iv", null) ?: throw KeyLostException())
                .remove("s2_dek_p").remove("s2_dek_p_iv")
        }
        check(e.commit())
    }

    fun openSealed(dek: ByteArray, slot: String): String =
        SealBox.decrypt(
            dek, slot, Base64.decode(prefs.getString("s2_$slot", null) ?: throw KeyLostException(), Base64.NO_WRAP)
        )

    /** Kde je klíč ke slovům: STRONGBOX, TEE, SOFTWARE, nebo null. */
    fun signKeyLevel(): String? = try {
        val k = keyStore().getKey(signAlias, null) as? SecretKey ?: return null
        val info = SecretKeyFactory.getInstance(k.algorithm, "AndroidKeyStore")
            .getKeySpec(k, KeyInfo::class.java) as KeyInfo
        if (Build.VERSION.SDK_INT >= 31) when (info.securityLevel) {
            KeyProperties.SECURITY_LEVEL_STRONGBOX -> "STRONGBOX"
            KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "TEE"
            else -> "SOFTWARE"
        } else @Suppress("DEPRECATION") if (info.isInsideSecureHardware) "TEE" else "SOFTWARE"
    } catch (_: Exception) { null }

    /** Poslední chyba při zapínání ochrany slov (zobrazí se v Nastavení), nebo null. */
    var sealError: String?
        get() = prefs.getString("seal_error", null)
        set(v) {
            prefs.edit().apply { if (v == null) remove("seal_error") else putString("seal_error", v.take(200)) }.apply()
        }

    // ---- Hlídač otisků: pozná, že do telefonu někdo přidal nový otisk prstu ----
    private val canaryAlias = "bio_canary_v1"

    /** Vytvoří hlídací klíč, který Android zneplatní, jakmile se změní otisky prstů. */
    fun ensureBioCanary() {
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(canaryAlias)) { markBioSeen(); return }
            // Hlídač už jednou existoval a teď chybí: nový se smí vytvořit až po ověření slov
            // (resetBioCanary),
            // jinak by si útočník po smazání otisků přidal vlastní a dostal čistý štít.
            if (bioSeen()) return
            val spec = KeyGenParameterSpec.Builder(canaryAlias, KeyProperties.PURPOSE_ENCRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .build()
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }
                .generateKey()
            markBioSeen()
            // Hlídač dřív vytvořit nešel a teď ano: mezitím mohl někdo přidat otisk
            // a nový hlídač by ho už zahrnul.
            // Varování proto nezmizí potichu – nejdřív kontrola slov (resetBioCanary příznak smaže).
            if (prefs.contains("canary_error")) prefs.edit().putBoolean("canary_recheck", true).remove("canary_error")
                .commit()
        } catch (e: java.security.InvalidAlgorithmParameterException) {
            // telefon bez otisku – hlídač nejde vytvořit, silné ověření pak stejně používá PIN
            prefs.edit().remove("canary_error").apply()
        } catch (e: Exception) {
            prefs.edit().putString(
                "canary_error", e.javaClass.simpleName + (e.message?.let { ": " + it.take(120) } ?: "")
            ).apply()
        }
    }

    /**
     * true = peněženka už někdy byla chráněná otiskem. Když pak v telefonu žádný otisk není, někdo je smazal
     * (stačí k tomu PIN) – a než se spokojíme s PINem, musí uživatel prokázat, že zná svá slova.
     */
    fun bioSeen() = prefs.getBoolean("bio_seen", false)
    private fun markBioSeen() { if (!bioSeen()) prefs.edit().putBoolean("bio_seen", true).commit() }

    /** true = od posledního ověření se změnily otisky prstů (někdo přidal / odebral otisk). */
    fun fingerprintsChanged(): Boolean = try {
        if (prefs.getBoolean("canary_recheck", false)) return true
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val k = ks.getKey(canaryAlias, null) as? SecretKey
        if (k == null) bioSeen() else { Cipher.getInstance("AES/GCM/NoPadding").init(Cipher.ENCRYPT_MODE, k); false }
    } catch (e: KeyPermanentlyInvalidatedException) {
        true
    } catch (e: java.security.UnrecoverableKeyException) {
        true   // některé verze Androidu hlásí zneplatněný klíč už při načtení
    } catch (e: Exception) {
        // Zneplatněný klíč hlásí různé telefony různě (InvalidKeyException, ProviderException…).
        // Neznámá chyba = raději „změněno“: horší je pustit cizí otisk než jednou navíc ověřit slova.
        true
    }

    /** Hlídač otisků se nepodařilo vytvořit z jiného důvodu než „telefon nemá otisk“ – ochrana pak neběží. */
    fun canaryProblem(): String? = prefs.getString("canary_error", null)

    fun resetBioCanary() {
        try {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(canaryAlias)
        } catch (_: Exception) {}
        // Majitel se prokázal slovy: stav bereme jako nový výchozí
        // (bez otisku = PIN, s otiskem = nový hlídač).
        // canary_error se maže taky:
        // jinak by čerstvě vytvořený hlídač hned znovu vyžádal kontrolu slov.
        prefs.edit().putBoolean("bio_seen", false).remove("canary_recheck").remove("canary_error").commit()
        ensureBioCanary()
    }

    fun wipe() {
        prefs.edit().clear().commit()
        try {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.apply {
                deleteEntry(alias)
                deleteEntry("seed_key_v1")
                deleteEntry("seed_key_sb1")
                deleteEntry("seed_key_sb2")
                deleteEntry(canaryAlias)
                deleteEntry(bgAlias)
                deleteEntry(signAlias)
            }
        } catch (_: Exception) {}
    }
}

/** Je na telefonu nastavený zámek obrazovky / otisk? */
fun canAuthenticate(activity: FragmentActivity): Boolean =
    BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

/** Má telefon nastavený otisk prstu (nebo jinou silnou biometrii)? */
fun hasStrongBiometric(activity: FragmentActivity): Boolean =
    BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

/**
 * @param strong true = jen otisk prstu (PIN nestačí). Používá se pro odeslání platby, zobrazení
 *  slov a smazání peněženky – PIN může někdo odkoukat, otisk ne. Když telefon otisk nemá, použije se PIN.
 */
fun authenticate(
    activity: FragmentActivity, title: String, strong: Boolean, onOk: () -> Unit, onFail: (String) -> Unit
) {
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    errorCode != BiometricPrompt.ERROR_USER_CANCELED)
                    onFail(errString.toString())
            }
        })
    val fingerprintOnly = strong && hasStrongBiometric(activity)
    val b = BiometricPrompt.PromptInfo.Builder().setTitle(title)
    if (fingerprintOnly) {
        b.setSubtitle(L("Potvrďte otiskem prstu", "Confirm with your fingerprint", "Mit deinem Fingerabdruck bestätigen", "Confirma con tu huella dactilar", "Confirme com a sua impressão digital", "Conferma con l'impronta digitale", "Potwierdź odciskiem palca", "Confirmez avec votre empreinte digitale"))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler"))
    } else {
        b.setSubtitle(L("Ověřte se otiskem prstu nebo PINem", "Verify with fingerprint or PIN", "Mit Fingerabdruck oder PIN bestätigen", "Verifica con huella o PIN", "Verifique com impressão digital ou PIN", "Verifica con impronta o PIN", "Zweryfikuj odciskiem palca lub PIN-em", "Vérifier par empreinte ou PIN"))
            .setAllowedAuthenticators(AUTHENTICATORS)
    }
    prompt.authenticate(b.build())
}

/**
 * Ověření svázané s jednou kryptografickou operací: [cipher] začne fungovat jen pro tento jeden úspěšný dialog.
 * @param strong true = jen otisk prstu, má-li ho telefon (jako u [authenticate]).
 */
fun authenticateCrypto(
    activity: FragmentActivity, title: String, strong: Boolean, cipher: Cipher, onOk: (Cipher) -> Unit,
    onFail: (String) -> Unit
) {
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val c = result.cryptoObject?.cipher
                if (c == null) onFail(L("telefon nevrátil ověřenou šifru", "the phone returned no verified cipher", "das Telefon hat keine geprüfte Chiffre zurückgegeben", "el teléfono no devolvió un cifrado verificado", "o telefone não retornou uma cifra verificada", "il telefono non ha restituito una cifratura verificata", "telefon nie zwrócił zweryfikowanego szyfru", "le téléphone n'a renvoyé aucun chiffrement vérifié"))
                else onOk(c)
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    errorCode != BiometricPrompt.ERROR_USER_CANCELED)
                    onFail(errString.toString())
            }
        })
    val fingerprintOnly = strong && hasStrongBiometric(activity)
    val b = BiometricPrompt.PromptInfo.Builder().setTitle(title)
    if (fingerprintOnly) {
        b.setSubtitle(L("Potvrďte otiskem prstu", "Confirm with your fingerprint", "Mit deinem Fingerabdruck bestätigen", "Confirma con tu huella dactilar", "Confirme com a sua impressão digital", "Conferma con l'impronta digitale", "Potwierdź odciskiem palca", "Confirmez avec votre empreinte digitale"))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText(L("Zrušit", "Cancel", "Abbrechen", "Cancelar", "Cancelar", "Annulla", "Anuluj", "Annuler"))
    } else {
        b.setSubtitle(L("Ověřte se otiskem prstu nebo PINem", "Verify with fingerprint or PIN", "Mit Fingerabdruck oder PIN bestätigen", "Verifica con huella o PIN", "Verifique com impressão digital ou PIN", "Verifica con impronta o PIN", "Zweryfikuj odciskiem palca lub PIN-em", "Vérifier par empreinte ou PIN"))
            .setAllowedAuthenticators(AUTHENTICATORS)
    }
    try { prompt.authenticate(b.build(), BiometricPrompt.CryptoObject(cipher)) } catch (e: Exception) {
        onFail(e.message ?: e.javaClass.simpleName)
    }
}

/** Šifrovací klíč peněženky v telefonu chybí, ačkoli jsou jím zašifrovaná uložená data. */
class KeyLostException : Exception("KEY_LOST")
